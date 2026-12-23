package br.com.caderneta.acesso;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import br.com.caderneta.Ajustes;
import br.com.caderneta.Banco;
import br.com.caderneta.Dados.Ramo;
import br.com.caderneta.Erro;
import br.com.caderneta.Textos;

/** Contas e sessões. A sessão é um código sorteado; no banco fica só o resumo dele. */
@Service
public class Acesso {

    private static final SecureRandom SORTEIO = new SecureRandom();

    private final Banco banco;
    private final Clock relogio;
    private final Duration validade;
    private final BCryptPasswordEncoder senhas = new BCryptPasswordEncoder(11);
    /** Comparado quando o e-mail não existe, pra resposta demorar o mesmo tanto. */
    private final String senhaDeNinguem = senhas.encode(sorteia());

    Acesso(Banco banco, Clock relogio, Ajustes ajustes) {
        this.banco = banco;
        this.relogio = relogio;
        this.validade = Duration.ofDays(ajustes.sessaoDias());
    }

    private record Usuario(UUID id, String senhaHash) {
    }

    String criarConta(String negocio, Ramo ramo, String email, String senha) {
        confereTamanho(senha);
        String hash = senhas.encode(senha);
        return banco.semNegocio(sql -> {
            UUID n = sql.sql("insert into negocios (nome, ramo, link) values (:nome, :ramo, :link) returning id")
                    .param("nome", negocio.strip()).param("ramo", ramo.name()).param("link", linkLivre(sql, negocio))
                    .query(UUID.class).single();
            UUID u = sql.sql("insert into usuarios (negocio_id, email, senha_hash) values (:n, :e, :h) returning id")
                    .param("n", n).param("e", email(email)).param("h", hash).query(UUID.class).single();
            return abreSessao(sql, u);
        });
    }

    String entrar(String email, String senha) {
        var u = banco.semNegocio(sql -> sql.sql("select id, senha_hash from usuarios where email = :e").param("e", email(email))
                .query((r, i) -> new Usuario(r.getObject("id", UUID.class), r.getString("senha_hash"))).optional());
        boolean bate = bate(senha, u.map(Usuario::senhaHash).orElse(senhaDeNinguem));
        if (u.isEmpty() || !bate) throw new Erro(HttpStatus.UNAUTHORIZED, "E-mail ou senha não conferem.");
        return banco.semNegocio(sql -> {
            sql.sql("delete from sessoes where vence_em < :agora").param("agora", agora()).update();
            return abreSessao(sql, u.get().id());
        });
    }

    void sair(String codigo) {
        banco.semNegocio(sql -> sql.sql("delete from sessoes where codigo_hash = :h").param("h", resumo(codigo)).update());
    }

    record Quem(UUID usuario, UUID negocio) {
    }

    /** Troca a senha e derruba todas as sessões, inclusive a de quem tenha entrado sem permissão. */
    String trocarSenha(UUID usuario, String atual, String nova) {
        confereTamanho(nova);
        String hash = banco.semNegocio(sql -> sql.sql("select senha_hash from usuarios where id = :id").param("id", usuario).query(String.class).single());
        if (!bate(atual, hash)) throw Erro.invalido("A senha atual não confere.");
        String novo = senhas.encode(nova);
        return banco.semNegocio(sql -> {
            sql.sql("update usuarios set senha_hash = :h where id = :id").param("h", novo).param("id", usuario).update();
            sql.sql("delete from sessoes where usuario_id = :id").param("id", usuario).update();
            return abreSessao(sql, usuario);
        });
    }

    /** De quem é essa sessão, se ela ainda vale. */
    Optional<Quem> quemE(String codigo) {
        return banco.semNegocio(sql -> sql.sql("""
                select u.id, u.negocio_id from sessoes s join usuarios u on u.id = s.usuario_id
                where s.codigo_hash = :h and s.vence_em > :agora""")
                .param("h", resumo(codigo)).param("agora", agora())
                .query((r, i) -> new Quem(r.getObject("id", UUID.class), r.getObject("negocio_id", UUID.class))).optional());
    }

    /** O BCrypt só lê 72 bytes: acima disso, duas senhas diferentes passariam por iguais. */
    private static void confereTamanho(String senha) {
        if (senha.getBytes(StandardCharsets.UTF_8).length > 72) throw Erro.invalido("Essa senha é longa demais.");
    }

    private boolean bate(String senha, String hash) {
        boolean cabe = senha.getBytes(StandardCharsets.UTF_8).length <= 72;
        return senhas.matches(cabe ? senha : "", hash) && cabe;
    }

    private String abreSessao(JdbcClient sql, UUID usuario) {
        String codigo = sorteia();
        sql.sql("insert into sessoes (codigo_hash, usuario_id, vence_em) values (:h, :u, :v)")
                .param("h", resumo(codigo)).param("u", usuario).param("v", agora().plus(validade)).update();
        return codigo;
    }

    private static String linkLivre(JdbcClient sql, String nome) {
        String base = Textos.link(nome);
        boolean usado = sql.sql("select exists (select from negocios where link = :l)").param("l", base).query(Boolean.class).single();
        return usado ? base + "-" + (1000 + SORTEIO.nextInt(9000)) : base;
    }

    private OffsetDateTime agora() {
        return OffsetDateTime.now(relogio);
    }

    private static String email(String s) {
        return s.strip().toLowerCase(Locale.ROOT);
    }

    private static String sorteia() {
        byte[] b = new byte[32];
        SORTEIO.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static byte[] resumo(String codigo) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(codigo.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
