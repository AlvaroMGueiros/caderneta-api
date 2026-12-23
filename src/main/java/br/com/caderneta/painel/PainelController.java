package br.com.caderneta.painel;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.com.caderneta.Agenda;
import br.com.caderneta.Banco;
import br.com.caderneta.Dados.Base;
import br.com.caderneta.Dados.Cliente;
import br.com.caderneta.Dados.Gasto;
import br.com.caderneta.Dados.Hora;
import br.com.caderneta.Dados.Negocio;
import br.com.caderneta.Dados.Profissional;
import br.com.caderneta.Dados.Servico;
import br.com.caderneta.Dados.Status;
import br.com.caderneta.Erro;
import br.com.caderneta.Leitura;
import br.com.caderneta.Textos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** O que o dono do negócio faz no painel. O negócio vem sempre da sessão, nunca do que a tela manda. */
@RestController
@RequestMapping("/api")
class PainelController {

    private static final String VALOR = "Confira o valor.";

    record NegocioIn(@Size(min = 1, max = 80, message = "Escreva o nome do negócio.") String nome,
            @Min(value = 0, message = "Confira o horário.") @Max(value = 1440, message = "Confira o horário.") Integer abre,
            @Min(value = 0, message = "Confira o horário.") @Max(value = 1440, message = "Confira o horário.") Integer fecha,
            @Positive(message = VALOR) @Digits(integer = 10, fraction = 2, message = VALOR) BigDecimal meta) {
    }

    record ServicoIn(@NotBlank(message = "Dê um nome.") @Size(max = 80, message = "Use um nome mais curto.") String nome,
            @Min(value = 5, message = "A duração vai de 5 minutos a 12 horas.") @Max(value = 720, message = "A duração vai de 5 minutos a 12 horas.") int min,
            @NotNull(message = "Escreva o preço.") @DecimalMin(value = "0", message = "Escreva o preço.") @Digits(integer = 8, fraction = 2, message = VALOR) BigDecimal preco) {
    }

    record ProfIn(@NotBlank(message = "Escreva o nome.") @Size(max = 80, message = "Use um nome mais curto.") String nome,
            @Size(max = 80, message = "Use um texto mais curto.") String papel,
            @NotNull(message = "A comissão vai de 0 a 100.") @DecimalMin(value = "0", message = "A comissão vai de 0 a 100.") @DecimalMax(value = "1", message = "A comissão vai de 0 a 100.") @Digits(integer = 1, fraction = 4, message = "A comissão vai de 0 a 100.") BigDecimal comissao,
            @NotEmpty(message = "Marque pelo menos um dia de trabalho.") List<@NotNull(message = "Confira os dias.") @Min(value = 0, message = "Confira os dias.") @Max(value = 6, message = "Confira os dias.") Integer> dias) {
    }

    record ClienteIn(@NotBlank(message = "Escreva o nome.") @Size(max = 80, message = "Use um nome mais curto.") String nome,
            @Size(max = 25, message = "Confira o WhatsApp, com DDD.") String tel,
            @Size(max = 1000, message = "A anotação ficou longa demais.") String nota,
            @Size(max = 80, message = "Use um nome mais curto.") String extra) {
    }

    record HoraIn(@NotNull(message = "Escolha ou cadastre quem vai ser atendido.") UUID clienteId,
            @NotNull(message = "Escolha o que vai ser feito.") UUID servicoId,
            @NotNull(message = "Escolha com quem vai ser.") UUID profId,
            @NotNull(message = "Escolha o dia.") LocalDate dia,
            @NotNull(message = "Escolha um horário livre.") @Min(value = 0, message = "Confira o horário.") @Max(value = 1435, message = "Confira o horário.") Integer ini) {
    }

    record StatusIn(@NotNull(message = "Diga a situação.") Status status,
            @Pattern(regexp = "Pix|Cartão|Dinheiro", message = "Diga como a pessoa pagou.") String pag) {
    }

    record GastoIn(@NotNull(message = "Escolha o dia.") LocalDate dia,
            @NotBlank(message = "Diga com o que foi o gasto.") @Size(max = 120, message = "Use um texto mais curto.") String desc,
            @NotNull(message = "Escreva o valor.") @Positive(message = "Escreva o valor.") @Digits(integer = 8, fraction = 2, message = VALOR) BigDecimal valor) {
    }

    private final Banco banco;
    private final Clock relogio;

    PainelController(Banco banco, Clock relogio) {
        this.banco = banco;
        this.relogio = relogio;
    }

    @GetMapping("/base")
    Base base(@RequestAttribute("negocio") UUID negocio) {
        return banco.no(negocio, sql -> {
            var n = Leitura.negocio(sql, negocio);
            return new Base(n.nome(), n.ramo(), n.link(), n.abre(), n.fecha(), n.meta(), hoje(n), Leitura.servicos(sql),
                    Leitura.profissionais(sql), Leitura.clientes(sql), Leitura.horas(sql), Leitura.gastos(sql));
        });
    }

    /** Muda só o que veio preenchido. */
    @PatchMapping("/negocio")
    Negocio negocio(@RequestAttribute("negocio") UUID negocio, @Valid @RequestBody NegocioIn d) {
        return banco.no(negocio, sql -> {
            var n = Leitura.negocio(sql, negocio);
            int abre = d.abre == null ? n.abre() : d.abre;
            int fecha = d.fecha == null ? n.fecha() : d.fecha;
            if (abre >= fecha) throw Erro.invalido("O negócio precisa fechar depois de abrir.");
            if (d.nome != null && d.nome.isBlank()) throw Erro.invalido("Escreva o nome do negócio.");
            sql.sql("update negocios set nome = :nome, abre = :abre, fecha = :fecha, meta = :meta where id = :id")
                    .param("nome", d.nome == null ? n.nome() : d.nome.strip()).param("abre", abre).param("fecha", fecha)
                    .param("meta", d.meta == null ? n.meta() : d.meta).param("id", negocio).update();
            return Leitura.negocio(sql, negocio);
        });
    }

    /* ---------- cadastros ---------- */

    @PostMapping("/servicos")
    @ResponseStatus(HttpStatus.CREATED)
    Servico criarServico(@RequestAttribute("negocio") UUID negocio, @Valid @RequestBody ServicoIn d) {
        return salvarServico(negocio, null, d);
    }

    @PutMapping("/servicos/{id}")
    Servico mudarServico(@RequestAttribute("negocio") UUID negocio, @PathVariable UUID id, @Valid @RequestBody ServicoIn d) {
        return salvarServico(negocio, id, d);
    }

    private Servico salvarServico(UUID negocio, UUID id, ServicoIn d) {
        return banco.no(negocio, sql -> {
            UUID salvo = grava(sql, id,
                    "insert into servicos (negocio_id, nome, min, preco) values (negocio_atual(), :nome, :min, :preco) returning id",
                    "update servicos set nome = :nome, min = :min, preco = :preco where id = :id returning id",
                    s -> s.param("nome", d.nome.strip()).param("min", d.min).param("preco", d.preco));
            return Leitura.servico(sql, salvo);
        });
    }

    @PostMapping("/profissionais")
    @ResponseStatus(HttpStatus.CREATED)
    Profissional criarProf(@RequestAttribute("negocio") UUID negocio, @Valid @RequestBody ProfIn d) {
        return salvarProf(negocio, null, d);
    }

    @PutMapping("/profissionais/{id}")
    Profissional mudarProf(@RequestAttribute("negocio") UUID negocio, @PathVariable UUID id, @Valid @RequestBody ProfIn d) {
        return salvarProf(negocio, id, d);
    }

    private Profissional salvarProf(UUID negocio, UUID id, ProfIn d) {
        String dias = d.dias.stream().distinct().sorted().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
        return banco.no(negocio, sql -> {
            UUID salvo = grava(sql, id,
                    "insert into profissionais (negocio_id, nome, papel, comissao, dias) values (negocio_atual(), :nome, :papel, :comissao, cast(:dias as smallint[])) returning id",
                    "update profissionais set nome = :nome, papel = :papel, comissao = :comissao, dias = cast(:dias as smallint[]) where id = :id returning id",
                    s -> s.param("nome", d.nome.strip()).param("papel", Textos.limpo(d.papel)).param("comissao", d.comissao).param("dias", dias));
            return Leitura.profissional(sql, salvo);
        });
    }

    @PostMapping("/clientes")
    @ResponseStatus(HttpStatus.CREATED)
    Cliente criarCliente(@RequestAttribute("negocio") UUID negocio, @Valid @RequestBody ClienteIn d) {
        return salvarCliente(negocio, null, d);
    }

    @PutMapping("/clientes/{id}")
    Cliente mudarCliente(@RequestAttribute("negocio") UUID negocio, @PathVariable UUID id, @Valid @RequestBody ClienteIn d) {
        return salvarCliente(negocio, id, d);
    }

    private Cliente salvarCliente(UUID negocio, UUID id, ClienteIn d) {
        String tel = Textos.telefone(d.tel, false);
        return banco.no(negocio, sql -> {
            if (!tel.isEmpty()) {
                sql.sql("select * from clientes where tel = :tel").param("tel", tel).query(Leitura::cliente).optional()
                        .filter(c -> !c.id().equals(id))
                        .ifPresent(c -> { throw Erro.conflito("Esse telefone já é de " + c.nome() + "."); });
            }
            UUID salvo = grava(sql, id,
                    "insert into clientes (negocio_id, nome, tel, nota, extra) values (negocio_atual(), :nome, :tel, :nota, :extra) returning id",
                    "update clientes set nome = :nome, tel = :tel, nota = :nota, extra = :extra where id = :id returning id",
                    s -> s.param("nome", d.nome.strip()).param("tel", tel).param("nota", Textos.limpo(d.nota)).param("extra", d.extra == null ? null : d.extra.strip()));
            return sql.sql("select * from clientes where id = :id").param("id", salvo).query(Leitura::cliente).single();
        });
    }

    /** Serve pra desfazer um cadastro. Quem já tem histórico fica. */
    @DeleteMapping("/clientes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void apagarCliente(@RequestAttribute("negocio") UUID negocio, @PathVariable UUID id) {
        banco.no(negocio, sql -> {
            if (sql.sql("select exists (select from horas where cliente_id = :id)").param("id", id).query(Boolean.class).single()) {
                throw Erro.conflito("Essa pessoa já tem horários. Não dá pra apagar.");
            }
            return apaga(sql, "delete from clientes where id = :id", id);
        });
    }

    /* ---------- agenda ---------- */

    @PostMapping("/horas")
    @ResponseStatus(HttpStatus.CREATED)
    Hora marcar(@RequestAttribute("negocio") UUID negocio, @Valid @RequestBody HoraIn d) {
        Agenda.diaPossivel(d.dia);
        return banco.no(negocio, sql -> {
            var s = Leitura.servico(sql, d.servicoId);
            var p = Leitura.profissional(sql, d.profId);
            confereCliente(sql, d.clienteId);
            cabeNoDia(d.ini, s.min());
            Agenda.reserva(sql, negocio, d.dia);
            return sql.sql("""
                    insert into horas (negocio_id, cliente_id, servico_id, prof_id, dia, ini, min, preco, comissao)
                    values (negocio_atual(), :c, :s, :p, :dia, :ini, :min, :preco, :comissao) returning *""")
                    .param("c", d.clienteId).param("s", s.id()).param("p", p.id()).param("dia", d.dia).param("ini", d.ini)
                    .param("min", s.min()).param("preco", s.preco()).param("comissao", p.comissao()).query(Leitura::hora).single();
        });
    }

    /** Remarcar ou arrastar. Preço e comissão combinados só mudam se mudar o serviço ou a pessoa. */
    @PutMapping("/horas/{id}")
    Hora remarcar(@RequestAttribute("negocio") UUID negocio, @PathVariable UUID id, @Valid @RequestBody HoraIn d) {
        Agenda.diaPossivel(d.dia);
        return banco.no(negocio, sql -> {
            var antes = Leitura.hora(sql, id);
            if (antes.status() != Status.marcado && antes.status() != Status.chegou) {
                throw Erro.conflito("Esse horário já foi fechado. Volte ele pra agenda antes de mudar.");
            }
            var s = Leitura.servico(sql, d.servicoId);
            var p = Leitura.profissional(sql, d.profId);
            confereCliente(sql, d.clienteId);
            boolean outroServico = !antes.servicoId().equals(s.id());
            int min = outroServico ? s.min() : antes.min();
            cabeNoDia(d.ini, min);
            Agenda.reserva(sql, negocio, d.dia);
            return sql.sql("""
                    update horas set cliente_id = :c, servico_id = :s, prof_id = :p, dia = :dia, ini = :ini, min = :min,
                      preco = :preco, comissao = :comissao, status = :status where id = :id returning *""")
                    .param("c", d.clienteId).param("s", s.id()).param("p", p.id()).param("dia", d.dia).param("ini", d.ini).param("min", min)
                    .param("preco", outroServico ? s.preco() : antes.preco())
                    .param("comissao", antes.profId().equals(p.id()) ? antes.comissao() : p.comissao())
                    .param("status", (antes.dia().equals(d.dia) ? antes.status() : Status.marcado).name())
                    .param("id", id).query(Leitura::hora).single();
        });
    }

    @PutMapping("/horas/{id}/status")
    Hora status(@RequestAttribute("negocio") UUID negocio, @PathVariable UUID id, @Valid @RequestBody StatusIn d) {
        return banco.no(negocio, sql -> {
            var h = Leitura.hora(sql, id);
            boolean feito = d.status == Status.feito;
            if (feito && d.pag == null) throw Erro.invalido("Diga como a pessoa pagou.");
            boolean precisaTerChegado = feito || d.status == Status.faltou || d.status == Status.chegou;
            if (precisaTerChegado && h.dia().isAfter(hoje(Leitura.negocio(sql, negocio)))) throw Erro.invalido("Esse dia ainda não chegou.");
            Agenda.reserva(sql, negocio, h.dia());
            return sql.sql("update horas set status = :s, pag = :p where id = :id returning *")
                    .param("s", d.status.name()).param("p", feito ? d.pag : null).param("id", id).query(Leitura::hora).single();
        });
    }

    /** Pra desfazer uma marcação feita agora. Atendimento concluído não se apaga. */
    @DeleteMapping("/horas/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void apagarHora(@RequestAttribute("negocio") UUID negocio, @PathVariable UUID id) {
        banco.no(negocio, sql -> {
            if (Leitura.hora(sql, id).status() == Status.feito) throw Erro.conflito("Esse atendimento já foi concluído. Não dá pra apagar.");
            return apaga(sql, "delete from horas where id = :id", id);
        });
    }

    /* ---------- gastos ---------- */

    @PostMapping("/gastos")
    @ResponseStatus(HttpStatus.CREATED)
    Gasto lancar(@RequestAttribute("negocio") UUID negocio, @Valid @RequestBody GastoIn d) {
        Agenda.diaPossivel(d.dia);
        return banco.no(negocio, sql -> {
            UUID id = sql.sql("insert into gastos (negocio_id, dia, descricao, valor) values (negocio_atual(), :dia, :desc, :valor) returning id")
                    .param("dia", d.dia).param("desc", d.desc.strip()).param("valor", d.valor).query(UUID.class).single();
            return new Gasto(id, d.dia, d.desc.strip(), d.valor);
        });
    }

    @DeleteMapping("/gastos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void apagarGasto(@RequestAttribute("negocio") UUID negocio, @PathVariable UUID id) {
        banco.no(negocio, sql -> apaga(sql, "delete from gastos where id = :id", id));
    }

    /* ---------- miudezas ---------- */

    private interface Campos {
        JdbcClient.StatementSpec em(JdbcClient.StatementSpec s);
    }

    private static UUID grava(JdbcClient sql, UUID id, String novo, String muda, Campos campos) {
        if (id == null) return campos.em(sql.sql(novo)).query(UUID.class).single();
        return campos.em(sql.sql(muda)).param("id", id).query(UUID.class).optional()
                .orElseThrow(() -> Erro.naoAchei("Esse cadastro não existe mais."));
    }

    private static int apaga(JdbcClient sql, String comando, UUID id) {
        int n = sql.sql(comando).param("id", id).update();
        if (n == 0) throw Erro.naoAchei("Isso já não existe mais.");
        return n;
    }

    private static void confereCliente(JdbcClient sql, UUID id) {
        if (!sql.sql("select exists (select from clientes where id = :id)").param("id", id).query(Boolean.class).single()) {
            throw Erro.invalido("Escolha ou cadastre quem vai ser atendido.");
        }
    }

    private static void cabeNoDia(int ini, int min) {
        if (ini + min > 1440) throw Erro.invalido("Esse horário passa da meia-noite.");
    }

    private LocalDate hoje(Negocio n) {
        return LocalDate.now(relogio.withZone(ZoneId.of(n.fuso())));
    }
}
