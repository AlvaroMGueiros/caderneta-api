package br.com.caderneta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Conversa com o servidor por HTTP, com o Postgres de verdade. Cada teste cria os próprios negócios. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("teste")
class ApiTest {

    private static final LocalDate HOJE = LocalDate.now(ZoneId.of("America/Recife"));
    private static final LocalDate DEPOIS = HOJE.plusDays(3);
    private static final List<Integer> TODO_DIA = List.of(0, 1, 2, 3, 4, 5, 6);
    private static final AtomicInteger N = new AtomicInteger();

    @LocalServerPort
    int porta;
    @Autowired
    ObjectMapper json;
    @Autowired
    Banco banco;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping rotas;

    record Resposta(int codigo, JsonNode corpo, HttpResponse<String> crua) {
        String erro() {
            return corpo.path("erro").asString();
        }

        String id() {
            return corpo.path("id").asString();
        }
    }

    /** Uma pessoa com o navegador dela. */
    class Pessoa {
        final HttpClient http = HttpClient.newHttpClient();
        String cookie;

        Resposta manda(String metodo, String rota, Object corpo) {
            return envia(metodo, rota, corpo == null ? BodyPublishers.noBody() : BodyPublishers.ofString(corpo instanceof String s ? s : json.writeValueAsString(corpo)));
        }

        Resposta envia(String metodo, String rota, BodyPublisher corpo) {
            try {
                var p = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + porta + "/api" + rota))
                        .method(metodo, corpo)
                        .header("Content-Type", "application/json");
                if (cookie != null) p.header("Cookie", cookie);
                var r = http.send(p.build(), BodyHandlers.ofString());
                r.headers().firstValue("Set-Cookie").ifPresent(c -> cookie = c.split(";")[0]);
                return new Resposta(r.statusCode(), json.readTree(r.body().isEmpty() ? "{}" : r.body()), r);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        Resposta le(String rota) {
            return manda("GET", rota, null);
        }

        Resposta cria(String rota, Object corpo) {
            return manda("POST", rota, corpo);
        }

        Resposta muda(String rota, Object corpo) {
            return manda("PUT", rota, corpo);
        }
    }

    /** Barbearia pronta: um serviço de 30 min, um profissional todo dia e uma pessoa cadastrada. */
    class Loja extends Pessoa {
        final String email = "dono" + N.incrementAndGet() + "-" + UUID.randomUUID() + "@teste.local";
        final String link;
        final String servico;
        final String prof;
        final String cliente;

        Loja() {
            assertThat(cria("/conta", Map.of("negocio", "Barbearia do Zé", "ramo", "barbearia", "email", email, "senha", "senha-de-teste")).codigo).isEqualTo(201);
            link = le("/base").corpo.path("link").asString();
            servico = cria("/servicos", Map.of("nome", "Corte", "min", 30, "preco", 40)).id();
            prof = cria("/profissionais", Map.of("nome", "Tiago Mendes", "papel", "Corte", "comissao", 0.4, "dias", TODO_DIA)).id();
            cliente = cria("/clientes", Map.of("nome", "Ana Lima", "tel", "(87) 90000-0001")).id();
        }

        /** Mesma conta em outro aparelho. */
        Pessoa novaAba() {
            var p = new Pessoa();
            p.cookie = cookie;
            return p;
        }

        Map<String, Object> hora(LocalDate dia, int ini) {
            return new LinkedHashMap<>(Map.of("clienteId", cliente, "servicoId", servico, "profId", prof, "dia", dia.toString(), "ini", ini));
        }

        Map<String, Object> pedido(LocalDate dia, int ini, String tel) {
            return new LinkedHashMap<>(Map.of("servicoId", servico, "dia", dia.toString(), "ini", ini, "nome", "Visita " + tel, "tel", tel));
        }

        List<Integer> vagas(LocalDate dia) {
            var l = new ArrayList<Integer>();
            for (var d : new Pessoa().le("/publico/" + link + "/vagas?servico=" + servico).corpo) {
                if (d.path("dia").asString().equals(dia.toString())) d.path("vagas").forEach(v -> l.add(v.asInt()));
            }
            return l;
        }
    }

    /* ---------- entrar ---------- */

    @Test
    void contaNovaEntraSaiEVolta() {
        var l = new Loja();
        var base = l.le("/base").corpo;
        assertThat(base.path("negocio").asString()).isEqualTo("Barbearia do Zé");
        assertThat(base.path("link").asString()).startsWith("barbearia-do-ze");
        assertThat(base.path("servicos")).hasSize(1);

        String velho = l.cookie;
        assertThat(l.cria("/sair", null).codigo).isEqualTo(204);
        l.cookie = velho;
        assertThat(l.le("/base").codigo).as("sair derruba a sessão no servidor").isEqualTo(401);

        assertThat(l.cria("/entrar", Map.of("email", " " + l.email.toUpperCase(), "senha", "senha-de-teste")).codigo).isEqualTo(204);
        assertThat(l.le("/base").codigo).isEqualTo(200);
    }

    @Test
    void cookieNaoFicaAoAlcanceDaPagina() {
        var r = new Pessoa().cria("/conta", Map.of("negocio", "Pet da Praça", "ramo", "pet", "email", UUID.randomUUID() + "@teste.local", "senha", "senha-de-teste"));
        assertThat(r.crua.headers().firstValue("Set-Cookie").orElseThrow()).contains("HttpOnly", "SameSite=Lax", "Path=/api");
    }

    @Test
    void senhaErradaEEmailInexistenteRespondemIgual() {
        var l = new Loja();
        var errada = new Pessoa().cria("/entrar", Map.of("email", l.email, "senha", "outra-senha-aqui"));
        var ninguem = new Pessoa().cria("/entrar", Map.of("email", "ninguem@teste.local", "senha", "outra-senha-aqui"));
        assertThat(errada.codigo).isEqualTo(401);
        assertThat(ninguem.codigo).isEqualTo(401);
        assertThat(errada.erro()).isEqualTo(ninguem.erro());
    }

    @Test
    void semLoginNadaAbre() {
        var p = new Pessoa();
        var abertas = List.of("/api/saude", "/api/conta", "/api/entrar", "/api/sair");
        int fechadas = 0;
        // percorre as rotas que existem de verdade: uma nova que esqueça o login quebra aqui
        for (var rota : rotas.getHandlerMethods().keySet()) {
            for (String caminho : rota.getPatternValues()) {
                if (!caminho.startsWith("/api") || caminho.startsWith("/api/publico/") || abertas.contains(caminho)) continue;
                for (var metodo : rota.getMethodsCondition().getMethods()) {
                    String real = caminho.substring(4).replace("{id}", UUID.randomUUID().toString());
                    assertThat(p.manda(metodo.name(), real, metodo.name().equals("GET") ? null : Map.of()).codigo).as(metodo + " " + caminho).isEqualTo(401);
                    fechadas++;
                }
            }
        }
        assertThat(fechadas).isGreaterThanOrEqualTo(15);
        assertThat(p.le("/rota-que-nao-existe").codigo).isEqualTo(401);
        p.cookie = "caderneta=inventado";
        assertThat(p.le("/base").codigo).isEqualTo(401);
        assertThat(p.le("/saude").codigo).isEqualTo(200);
    }

    @Test
    void emailRepetidoESenhaCurtaSaoRecusados() {
        var l = new Loja();
        assertThat(new Pessoa().cria("/conta", Map.of("negocio", "Outra", "ramo", "pet", "email", l.email, "senha", "senha-de-teste")).erro()).isEqualTo("Esse e-mail já tem conta.");
        assertThat(new Pessoa().cria("/conta", Map.of("negocio", "Outra", "ramo", "pet", "email", "a@teste.local", "senha", "curta")).codigo).isEqualTo(400);
    }

    @Test
    void trocarSenhaDerrubaQuemEstavaDentro() {
        var l = new Loja();
        var intruso = l.novaAba();
        assertThat(l.cria("/senha", Map.of("atual", "chute-errado-aqui", "nova", "senha-nova-de-teste")).codigo).isEqualTo(400);
        assertThat(intruso.le("/base").codigo).isEqualTo(200);
        assertThat(l.cria("/senha", Map.of("atual", "senha-de-teste", "nova", "senha-nova-de-teste")).codigo).isEqualTo(204);
        assertThat(l.le("/base").codigo).as("quem trocou continua").isEqualTo(200);
        assertThat(intruso.le("/base").codigo).as("os outros caem").isEqualTo(401);
        assertThat(new Pessoa().cria("/entrar", Map.of("email", l.email, "senha", "senha-de-teste")).codigo).isEqualTo(401);
    }

    /* ---------- pedidos feitos pra derrubar ---------- */

    @Test
    void corpoGiganteEBarradoAntesDeSerLido() {
        String grande = "{\"email\":\"" + "a".repeat(200_000) + "\",\"senha\":\"x\"}";
        assertThat(new Pessoa().cria("/entrar", grande).codigo).isEqualTo(413);
        // sem dizer o tamanho antes
        var semTamanho = BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(grande.getBytes(StandardCharsets.UTF_8)));
        assertThat(new Pessoa().envia("POST", "/entrar", semTamanho).codigo).isEqualTo(413);
    }

    @Test
    void numeroMaliciosoNaoPrendeOServidor() {
        var l = new Loja();
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            String numero = "1".repeat(15_000);
            assertThat(l.cria("/servicos", "{\"nome\":\"x\",\"min\":30,\"preco\":\"" + numero + "x\"}").codigo).isEqualTo(400);
            assertThat(l.cria("/profissionais", "{\"nome\":\"x\",\"comissao\":1e-5000000,\"dias\":[1]}").codigo).isEqualTo(400);
            assertThat(l.cria("/servicos", "{\"nome\":\"x\",\"min\":30,\"preco\":1e900000000}").codigo).isEqualTo(400);
        });
    }

    @Test
    void dataAbsurdaESituacaoPorNumeroSaoRecusadas() {
        var l = new Loja();
        for (String dia : List.of("+5000000-01-01", "0001-01-01", "2100-01-01")) {
            assertThat(l.cria("/gastos", Map.of("dia", dia, "desc", "x", "valor", 1)).codigo).as(dia).isEqualTo(400);
        }
        assertThat(l.cria("/horas", l.hora(LocalDate.of(9999, 12, 31), 600)).codigo).isEqualTo(400);
        String id = l.cria("/horas", l.hora(HOJE, 600)).id();
        assertThat(l.muda("/horas/" + id, l.hora(LocalDate.of(9999, 12, 31), 600)).codigo).isEqualTo(400);
        assertThat(l.muda("/horas/" + id + "/status", "{\"status\":2,\"pag\":\"Pix\"}").codigo).isEqualTo(400);
    }

    @Test
    void todaRespostaSaiComCabecalhosDeProtecao() {
        var l = new Loja();
        for (var r : List.of(l.le("/base"), new Pessoa().le("/base"), new Pessoa().le("/publico/" + l.link), new Pessoa().cria("/entrar", "x".repeat(50_000)))) {
            var h = r.crua.headers();
            assertThat(h.firstValue("X-Content-Type-Options")).contains("nosniff");
            assertThat(h.firstValue("Cache-Control")).contains("no-store");
            assertThat(h.firstValue("Content-Security-Policy").orElse("")).contains("default-src 'none'");
        }
    }

    /* ---------- um negócio não vê o outro ---------- */

    @Test
    void umNegocioNaoVeNemMexeNoOutro() {
        var a = new Loja();
        var b = new Loja();
        String hora = a.cria("/horas", a.hora(DEPOIS, 600)).id();
        String gasto = a.cria("/gastos", Map.of("dia", HOJE.toString(), "desc", "Aluguel", "valor", 1500)).id();

        assertThat(b.le("/base").crua.body()).doesNotContain(a.cliente, a.servico, a.prof, hora, gasto);
        assertThat(b.muda("/clientes/" + a.cliente, Map.of("nome", "Invadido")).codigo).isEqualTo(404);
        assertThat(b.muda("/servicos/" + a.servico, Map.of("nome", "Invadido", "min", 30, "preco", 1)).codigo).isEqualTo(404);
        assertThat(b.muda("/horas/" + hora + "/status", Map.of("status", "cancelado")).codigo).isEqualTo(404);
        assertThat(b.manda("DELETE", "/horas/" + hora, null).codigo).isEqualTo(404);
        assertThat(b.manda("DELETE", "/gastos/" + gasto, null).codigo).isEqualTo(404);
        assertThat(b.manda("DELETE", "/clientes/" + a.cliente, null).codigo).isEqualTo(404);

        var misturada = b.hora(DEPOIS, 600);
        misturada.put("clienteId", a.cliente);
        assertThat(b.cria("/horas", misturada).codigo).isEqualTo(400);

        // mesmo telefone em dois negócios não é duplicado
        assertThat(a.le("/base").corpo.path("clientes").get(0).path("nome").asString()).isEqualTo("Ana Lima");
    }

    @Test
    void oBancoEscondeTudoSeOCodigoEsquecerDeDizerQualNegocio() {
        var a = new Loja();
        var b = new Loja();
        int soltas = banco.semNegocio(sql -> sql.sql("select count(*) from clientes").query(Integer.class).single());
        assertThat(soltas).isZero();

        UUID deB = banco.semNegocio(sql -> Leitura.negocioDoLink(sql, b.link)).orElseThrow().id();
        int mexidos = banco.no(deB, sql -> sql.sql("update clientes set nome = 'x' where id = :id").param("id", UUID.fromString(a.cliente)).update());
        assertThat(mexidos).isZero();
        int nomes = banco.no(deB, sql -> sql.sql("update negocios set nome = 'x' where link = :l").param("l", a.link).update());
        assertThat(nomes).isZero();
    }

    /* ---------- agenda ---------- */

    @Test
    void doisNoMesmoHorarioNaoPassa() {
        var l = new Loja();
        String primeira = l.cria("/horas", l.hora(DEPOIS, 600)).id();
        var batendo = l.cria("/horas", l.hora(DEPOIS, 615));
        assertThat(batendo.codigo).isEqualTo(409);
        assertThat(batendo.erro()).contains("acabou de ser ocupado");
        assertThat(l.cria("/horas", l.hora(DEPOIS, 630)).codigo).as("encostado pode").isEqualTo(201);

        assertThat(l.muda("/horas/" + primeira + "/status", Map.of("status", "cancelado")).codigo).isEqualTo(200);
        assertThat(l.cria("/horas", l.hora(DEPOIS, 600)).codigo).as("cancelar libera a vaga").isEqualTo(201);
        assertThat(l.muda("/horas/" + primeira + "/status", Map.of("status", "marcado")).codigo).as("voltar em cima de outra pessoa").isEqualTo(409);
    }

    @Test
    void remarcarRespeitaAOcupacao() {
        var l = new Loja();
        String id = l.cria("/horas", l.hora(DEPOIS, 600)).id();
        l.cria("/horas", l.hora(DEPOIS, 660));
        assertThat(l.muda("/horas/" + id, l.hora(DEPOIS, 645)).codigo).isEqualTo(409);
        assertThat(l.muda("/horas/" + id, l.hora(DEPOIS, 615)).corpo.path("ini").asInt()).isEqualTo(615);
        assertThat(l.muda("/horas/" + id, l.hora(DEPOIS.plusDays(1), 600)).corpo.path("dia").asString()).isEqualTo(DEPOIS.plusDays(1).toString());
    }

    @Test
    void mudarPrecoEComissaoNaoMexeNoQueJaFoiMarcado() {
        var l = new Loja();
        String id = l.cria("/horas", l.hora(DEPOIS, 600)).id();
        l.muda("/servicos/" + l.servico, Map.of("nome", "Corte", "min", 45, "preco", 99.9));
        l.muda("/profissionais/" + l.prof, Map.of("nome", "Tiago Mendes", "comissao", 0.5, "dias", TODO_DIA));
        var h = l.muda("/horas/" + id, l.hora(DEPOIS, 660)).corpo;
        assertThat(h.path("preco").asDouble()).isEqualTo(40);
        assertThat(h.path("comissao").asDouble()).isEqualTo(0.4);
        assertThat(h.path("min").asInt()).isEqualTo(30);
        assertThat(l.cria("/horas", l.hora(DEPOIS, 720)).corpo.path("preco").asDouble()).isEqualTo(99.9);
    }

    @Test
    void concluirPedePagamentoENaoValeProFuturo() {
        var l = new Loja();
        String hoje = l.cria("/horas", l.hora(HOJE, 600)).id();
        String futura = l.cria("/horas", l.hora(DEPOIS, 600)).id();
        assertThat(l.muda("/horas/" + hoje + "/status", Map.of("status", "feito")).erro()).isEqualTo("Diga como a pessoa pagou.");
        assertThat(l.muda("/horas/" + hoje + "/status", Map.of("status", "feito", "pag", "Fiado")).codigo).isEqualTo(400);
        assertThat(l.muda("/horas/" + futura + "/status", Map.of("status", "feito", "pag", "Pix")).codigo).isEqualTo(400);
        assertThat(l.muda("/horas/" + hoje + "/status", Map.of("status", "feito", "pag", "Cartão")).corpo.path("pag").asString()).isEqualTo("Cartão");
        assertThat(l.muda("/horas/" + hoje, l.hora(DEPOIS, 700)).codigo).as("concluído não se remarca").isEqualTo(409);
        assertThat(l.manda("DELETE", "/horas/" + hoje, null).codigo).isEqualTo(409);
        assertThat(l.muda("/horas/" + hoje + "/status", Map.of("status", "marcado")).corpo.has("pag")).isFalse();
    }

    /* ---------- cadastros e caixa ---------- */

    @Test
    void telefoneRepetidoDizDeQuemE() {
        var l = new Loja();
        assertThat(l.cria("/clientes", Map.of("nome", "Bia", "tel", "+55 87 90000-0001")).erro()).isEqualTo("Esse telefone já é de Ana Lima.");
        assertThat(l.cria("/clientes", Map.of("nome", "Sem telefone")).codigo).isEqualTo(201);
        assertThat(l.cria("/clientes", Map.of("nome", "Também sem")).codigo).isEqualTo(201);
        assertThat(l.muda("/clientes/" + l.cliente, Map.of("nome", "Ana Lima", "tel", "87900000001", "nota", "Chega cedo")).corpo.path("nota").asString()).isEqualTo("Chega cedo");
    }

    @Test
    void clienteComHistoricoNaoSeApaga() {
        var l = new Loja();
        String nova = l.cria("/clientes", Map.of("nome", "Cadastro errado")).id();
        assertThat(l.manda("DELETE", "/clientes/" + nova, null).codigo).isEqualTo(204);
        l.cria("/horas", l.hora(DEPOIS, 600));
        assertThat(l.manda("DELETE", "/clientes/" + l.cliente, null).codigo).isEqualTo(409);
    }

    @Test
    void metaGastosENomeDoNegocio() {
        var l = new Loja();
        String g = l.cria("/gastos", Map.of("dia", HOJE.toString(), "desc", "Lâminas", "valor", 89.9)).id();
        l.manda("PATCH", "/negocio", Map.of("meta", 13500));
        l.manda("PATCH", "/negocio", Map.of("nome", "Barbearia Central"));
        var base = l.le("/base").corpo;
        assertThat(base.path("meta").asDouble()).isEqualTo(13500);
        assertThat(base.path("negocio").asString()).isEqualTo("Barbearia Central");
        assertThat(base.path("link").asString()).as("trocar o nome não quebra o link já divulgado").isEqualTo(l.link);
        assertThat(base.path("gastos").get(0).path("valor").asDouble()).isEqualTo(89.9);
        assertThat(l.manda("DELETE", "/gastos/" + g, null).codigo).isEqualTo(204);
        assertThat(l.le("/base").corpo.path("gastos")).isEmpty();
        assertThat(l.cria("/gastos", Map.of("dia", HOJE.toString(), "desc", "Nada", "valor", 0)).codigo).isEqualTo(400);
        assertThat(l.manda("PATCH", "/negocio", Map.of("abre", 1200, "fecha", 600)).codigo).isEqualTo(400);
    }

    @Test
    void pedidoTortoRecebeRecusaLimpa() {
        var l = new Loja();
        assertThat(l.cria("/clientes", "{isso não é json").codigo).isEqualTo(400);
        assertThat(l.muda("/clientes/abc", Map.of("nome", "Ana")).codigo).isEqualTo(400);
        assertThat(l.le("/nao-existe").codigo).isEqualTo(404);
        assertThat(l.le("/clientes").codigo).isEqualTo(405);
        assertThat(l.cria("/profissionais", Map.of("nome", "Davi", "comissao", 0.4, "dias", List.of(9))).erro()).isEqualTo("Confira os dias.");
        assertThat(l.cria("/clientes", Map.of("nome", "'; drop table clientes; --")).codigo).isEqualTo(201);
        assertThat(l.le("/base").corpo.path("clientes")).hasSize(2);
    }

    /* ---------- página pública ---------- */

    @Test
    void paginaPublicaNaoMostraClientesNemComissao() {
        var l = new Loja();
        l.cria("/horas", l.hora(DEPOIS, 600));
        var p = new Pessoa();
        String tudo = p.le("/publico/" + l.link).crua.body() + p.le("/publico/" + l.link + "/vagas?servico=" + l.servico).crua.body();
        assertThat(tudo).contains("Corte", "Tiago").doesNotContain("Ana", "9000", "comissao", "Mendes", l.email);
        assertThat(p.le("/publico/link-que-nao-existe").codigo).isEqualTo(404);
        assertThat(l.vagas(DEPOIS)).contains(570, 630).doesNotContain(600);
    }

    @Test
    void clienteMarcaPelaPaginaECaiNaAgenda() {
        var l = new Loja();
        var r = new Pessoa().cria("/publico/" + l.link + "/marcar", l.pedido(DEPOIS, 600, "(87) 90000-0002"));
        assertThat(r.codigo).isEqualTo(201);
        assertThat(r.corpo.path("prof").asString()).isEqualTo("Tiago");
        var base = l.le("/base").corpo;
        assertThat(base.path("horas").get(0).path("peloLink").asBoolean()).isTrue();
        assertThat(base.path("clientes")).hasSize(2);

        // telefone conhecido usa o cadastro que já existe, sem trocar o nome
        assertThat(new Pessoa().cria("/publico/" + l.link + "/marcar", l.pedido(DEPOIS, 660, "87 90000-0001")).codigo).isEqualTo(201);
        base = l.le("/base").corpo;
        assertThat(base.path("clientes")).hasSize(2);
        assertThat(base.path("clientes").get(0).path("nome").asString()).isEqualTo("Ana Lima");
    }

    @Test
    void paginaRecusaHorarioForaDaRegra() {
        var l = new Loja();
        String rota = "/publico/" + l.link + "/marcar";
        var p = new Pessoa();
        assertThat(p.cria(rota, l.pedido(HOJE.minusDays(1), 600, "87900000002")).codigo).as("ontem").isEqualTo(400);
        assertThat(p.cria(rota, l.pedido(HOJE.plusDays(14), 600, "87900000002")).codigo).as("longe demais").isEqualTo(400);
        assertThat(p.cria(rota, l.pedido(DEPOIS, 607, "87900000002")).codigo).as("hora quebrada").isEqualTo(409);
        assertThat(p.cria(rota, l.pedido(DEPOIS, 60, "87900000002")).codigo).as("fechado").isEqualTo(409);
        assertThat(p.cria(rota, l.pedido(DEPOIS, 600, "123")).codigo).as("telefone").isEqualTo(400);
        int folga = DEPOIS.getDayOfWeek().getValue() % 7;
        l.muda("/profissionais/" + l.prof, Map.of("nome", "Tiago", "comissao", 0.4, "dias", TODO_DIA.stream().filter(d -> d != folga).toList()));
        assertThat(p.cria(rota, l.pedido(DEPOIS, 600, "87900000002")).codigo).as("folga").isEqualTo(409);
        assertThat(l.le("/base").corpo.path("clientes")).as("recusa não deixa cadastro pra trás").hasSize(1);
    }

    @Test
    void mesmaPessoaNaoEncheAAgenda() {
        var l = new Loja();
        for (int i = 0; i < 5; i++) assertThat(new Pessoa().cria("/publico/" + l.link + "/marcar", l.pedido(DEPOIS, 600 + i * 30, "87900000002")).codigo).isEqualTo(201);
        assertThat(new Pessoa().cria("/publico/" + l.link + "/marcar", l.pedido(DEPOIS, 780, "87900000002")).codigo).isEqualTo(409);
    }

    @Test
    void dozePessoasNoMesmoSegundoSoUmaLeva() throws Exception {
        var l = new Loja();
        assertThat(aoMesmoTempo(12, i -> new Pessoa().cria("/publico/" + l.link + "/marcar", l.pedido(DEPOIS, 600, "8790000%04d".formatted(100 + i))).codigo))
                .containsOnlyOnce(201).containsOnly(201, 409);
        // e pelo painel, disputando com a página
        assertThat(aoMesmoTempo(12, i -> i % 2 == 0
                ? l.novaAba().cria("/horas", l.hora(DEPOIS, 700)).codigo
                : new Pessoa().cria("/publico/" + l.link + "/marcar", l.pedido(DEPOIS, 690, "8790000%04d".formatted(200 + i))).codigo))
                .containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(l.le("/base").corpo.path("horas")).hasSize(2);
    }

    @Test
    void tantoFazVaiPraQuemEstaLivre() throws Exception {
        var l = new Loja();
        l.cria("/profissionais", Map.of("nome", "Davi Rocha", "comissao", 0.4, "dias", TODO_DIA));
        var codigos = aoMesmoTempo(6, i -> new Pessoa().cria("/publico/" + l.link + "/marcar", l.pedido(DEPOIS, 600, "8790000%04d".formatted(300 + i))).codigo);
        assertThat(codigos.stream().filter(c -> c == 201)).as("dois profissionais, duas vagas").hasSize(2);
        assertThat(l.vagas(DEPOIS)).doesNotContain(600);
    }

    private interface Tarefa {
        int faz(int i) throws Exception;
    }

    private static List<Integer> aoMesmoTempo(int n, Tarefa t) throws Exception {
        try (var fila = Executors.newFixedThreadPool(n)) {
            var tarefas = new ArrayList<Callable<Integer>>();
            for (int i = 0; i < n; i++) {
                int k = i;
                tarefas.add(() -> t.faz(k));
            }
            var codigos = new ArrayList<Integer>();
            for (var f : fila.invokeAll(tarefas)) codigos.add(f.get());
            return codigos;
        }
    }
}
