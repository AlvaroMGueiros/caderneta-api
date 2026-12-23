package br.com.caderneta.publico;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.IntStream;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.com.caderneta.Agenda;
import br.com.caderneta.Banco;
import br.com.caderneta.Dados.Negocio;
import br.com.caderneta.Dados.Profissional;
import br.com.caderneta.Dados.Ramo;
import br.com.caderneta.Dados.Servico;
import br.com.caderneta.Erro;
import br.com.caderneta.Leitura;
import br.com.caderneta.Textos;
import br.com.caderneta.acesso.Limite;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A página que o cliente abre pelo link. Nada aqui mostra quem já é cliente nem quem ocupa um horário. */
@RestController
@RequestMapping("/api/publico/{link}")
class PublicoController {

    private static final int DIAS = 14;
    private static final int ANTECEDENCIA = 60;
    private static final int MAXIMO_POR_PESSOA = 5;

    record Pessoa(UUID id, String nome) {
    }

    record Pagina(String negocio, Ramo ramo, List<Servico> servicos, List<Pessoa> profs) {
    }

    record Vagas(LocalDate dia, List<Integer> vagas) {
    }

    record Pedido(@NotNull(message = "Escolha o que quer marcar.") UUID servicoId, UUID profId,
            @NotNull(message = "Escolha o dia.") LocalDate dia, @NotNull(message = "Escolha a hora.") Integer ini,
            @NotNull(message = "Escreva seu nome.") @Size(min = 2, max = 80, message = "Escreva seu nome.") String nome,
            @NotNull(message = "Confira o WhatsApp, com DDD.") @Size(max = 25, message = "Confira o WhatsApp, com DDD.") String tel,
            @Size(max = 80, message = "Use um nome mais curto.") String extra) {
    }

    record Marcado(String servico, String prof, LocalDate dia, int ini) {
    }

    private final Banco banco;
    private final Clock relogio;
    private final Limite limite;

    PublicoController(Banco banco, Clock relogio, Limite limite) {
        this.banco = banco;
        this.relogio = relogio;
        this.limite = limite;
    }

    @GetMapping
    Pagina pagina(@PathVariable String link, HttpServletRequest pedido) {
        freio(pedido);
        var n = negocio(link);
        return banco.no(n.id(), sql -> new Pagina(n.nome(), n.ramo(), Leitura.servicos(sql),
                Leitura.profissionais(sql).stream().map(p -> new Pessoa(p.id(), primeiroNome(p))).toList()));
    }

    /** Sem profissional, junta os horários de todos. */
    @GetMapping("/vagas")
    List<Vagas> vagas(@PathVariable String link, @RequestParam UUID servico, @RequestParam(required = false) UUID prof, HttpServletRequest pedido) {
        freio(pedido);
        var n = negocio(link);
        var agora = agora(n);
        return banco.no(n.id(), sql -> {
            int min = Leitura.servico(sql, servico).min();
            var quem = candidatos(sql, prof);
            var hoje = agora.toLocalDate();
            var ocupadas = Leitura.ocupadas(sql, hoje, hoje.plusDays(DIAS - 1));
            return IntStream.range(0, DIAS).mapToObj(hoje::plusDays).map(dia -> {
                var juntas = new TreeSet<Integer>();
                for (var p : quem) juntas.addAll(Agenda.livres(n, p, dia, min, cedo(dia, agora), ocupadas));
                return new Vagas(dia, List.copyOf(juntas));
            }).toList();
        });
    }

    @PostMapping("/marcar")
    @ResponseStatus(HttpStatus.CREATED)
    Marcado marcar(@PathVariable String link, @Valid @RequestBody Pedido d, HttpServletRequest pedido) {
        limite.conta("marcar " + Limite.origem(pedido), 20, Duration.ofHours(1));
        String tel = Textos.telefone(d.tel, true);
        String nome = d.nome.strip();
        if (nome.length() < 2) throw Erro.invalido("Escreva seu nome.");
        var n = negocio(link);
        var agora = agora(n);
        var hoje = agora.toLocalDate();
        if (d.dia.isBefore(hoje) || !d.dia.isBefore(hoje.plusDays(DIAS))) throw Erro.invalido("Escolha um dia das próximas duas semanas.");

        return banco.no(n.id(), sql -> {
            var s = Leitura.servico(sql, d.servicoId);
            var quem = candidatos(sql, d.profId);
            Agenda.reserva(sql, n.id(), d.dia);
            var ocupadas = Leitura.ocupadas(sql, d.dia, d.dia);
            Profissional p = quem.stream().filter(x -> Agenda.livres(n, x, d.dia, s.min(), cedo(d.dia, agora), ocupadas).contains(d.ini)).findFirst()
                    .orElseThrow(() -> Erro.conflito("Esse horário acabou de ser ocupado. Escolha outro."));

            UUID cliente = cliente(sql, nome, tel, d.extra);
            int marcados = sql.sql("select count(*) from horas where cliente_id = :c and pelo_link and status = 'marcado' and dia >= :hoje")
                    .param("c", cliente).param("hoje", hoje).query(Integer.class).single();
            if (marcados >= MAXIMO_POR_PESSOA) throw Erro.conflito("Você já tem vários horários marcados. Fale com a gente pra marcar mais.");

            sql.sql("""
                    insert into horas (negocio_id, cliente_id, servico_id, prof_id, dia, ini, min, preco, comissao, pelo_link)
                    values (negocio_atual(), :c, :s, :p, :dia, :ini, :min, :preco, :comissao, true)""")
                    .param("c", cliente).param("s", s.id()).param("p", p.id()).param("dia", d.dia).param("ini", d.ini)
                    .param("min", s.min()).param("preco", s.preco()).param("comissao", p.comissao()).update();
            return new Marcado(s.nome(), primeiroNome(p), d.dia, d.ini);
        });
    }

    /** Folgado pra quem está escolhendo horário, curto pra quem está copiando a agenda. */
    private void freio(HttpServletRequest pedido) {
        limite.conta("ler " + Limite.origem(pedido), 120, Duration.ofMinutes(1));
    }

    /** Quem já tem cadastro continua como está: um desconhecido com o telefone não muda o nome de ninguém. */
    private static UUID cliente(JdbcClient sql, String nome, String tel, String extra) {
        sql.sql("""
                insert into clientes (negocio_id, nome, tel, extra) values (negocio_atual(), :nome, :tel, :extra)
                on conflict (negocio_id, tel) where tel <> '' do nothing""")
                .param("nome", nome).param("tel", tel).param("extra", extra == null || extra.isBlank() ? null : extra.strip()).update();
        return sql.sql("select id from clientes where tel = :tel").param("tel", tel).query(UUID.class).single();
    }

    private static List<Profissional> candidatos(JdbcClient sql, UUID prof) {
        return prof == null ? Leitura.profissionais(sql) : List.of(Leitura.profissional(sql, prof));
    }

    private Negocio negocio(String link) {
        return banco.semNegocio(sql -> Leitura.negocioDoLink(sql, link)).orElseThrow(() -> Erro.naoAchei("Não encontrei essa página."));
    }

    private LocalDateTime agora(Negocio n) {
        return LocalDateTime.now(relogio.withZone(ZoneId.of(n.fuso())));
    }

    /** Hoje, só com uma hora de antecedência. */
    private static int cedo(LocalDate dia, LocalDateTime agora) {
        return dia.equals(agora.toLocalDate()) ? agora.getHour() * 60 + agora.getMinute() + ANTECEDENCIA : -1;
    }

    private static String primeiroNome(Profissional p) {
        return p.nome().split(" ")[0];
    }
}
