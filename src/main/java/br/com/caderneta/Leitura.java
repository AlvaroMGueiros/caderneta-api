package br.com.caderneta;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

import br.com.caderneta.Dados.Cliente;
import br.com.caderneta.Dados.Gasto;
import br.com.caderneta.Dados.Hora;
import br.com.caderneta.Dados.Negocio;
import br.com.caderneta.Dados.Profissional;
import br.com.caderneta.Dados.Ramo;
import br.com.caderneta.Dados.Servico;
import br.com.caderneta.Dados.Status;

/** Consultas usadas em mais de um lugar. Fora de negocios, o filtro por negócio é do próprio banco. */
public final class Leitura {

    private Leitura() {
    }

    public static Negocio negocio(JdbcClient sql, UUID id) {
        return sql.sql("select * from negocios where id = :id").param("id", id).query(Leitura::negocio).single();
    }

    public static Optional<Negocio> negocioDoLink(JdbcClient sql, String link) {
        return sql.sql("select * from negocios where link = :l").param("l", link).query(Leitura::negocio).optional();
    }

    public static List<Servico> servicos(JdbcClient sql) {
        return sql.sql("select * from servicos order by criado_em").query(Leitura::servico).list();
    }

    public static Servico servico(JdbcClient sql, UUID id) {
        return sql.sql("select * from servicos where id = :id").param("id", id).query(Leitura::servico).optional()
                .orElseThrow(() -> Erro.invalido("Escolha o que vai ser feito."));
    }

    public static List<Profissional> profissionais(JdbcClient sql) {
        return sql.sql("select * from profissionais order by criado_em").query(Leitura::profissional).list();
    }

    public static Profissional profissional(JdbcClient sql, UUID id) {
        return sql.sql("select * from profissionais where id = :id").param("id", id).query(Leitura::profissional).optional()
                .orElseThrow(() -> Erro.invalido("Escolha com quem vai ser."));
    }

    public static List<Cliente> clientes(JdbcClient sql) {
        return sql.sql("select * from clientes order by criado_em").query(Leitura::cliente).list();
    }

    public static List<Hora> horas(JdbcClient sql) {
        return sql.sql("select * from horas order by dia, ini").query(Leitura::hora).list();
    }

    /** Só o que de fato ocupa a agenda no período. */
    public static List<Hora> ocupadas(JdbcClient sql, LocalDate de, LocalDate ate) {
        return sql.sql("select * from horas where dia between :de and :ate and status not in ('cancelado', 'faltou')")
                .param("de", de).param("ate", ate).query(Leitura::hora).list();
    }

    public static Hora hora(JdbcClient sql, UUID id) {
        return sql.sql("select * from horas where id = :id for update").param("id", id).query(Leitura::hora).optional()
                .orElseThrow(() -> Erro.naoAchei("Esse horário não existe mais."));
    }

    public static List<Gasto> gastos(JdbcClient sql) {
        return sql.sql("select * from gastos order by dia, criado_em").query(Leitura::gasto).list();
    }

    private static Negocio negocio(ResultSet r, int n) throws SQLException {
        return new Negocio(uuid(r, "id"), r.getString("nome"), Ramo.valueOf(r.getString("ramo")), r.getString("link"),
                r.getInt("abre"), r.getInt("fecha"), r.getBigDecimal("meta"), r.getString("fuso"));
    }

    static Servico servico(ResultSet r, int n) throws SQLException {
        return new Servico(uuid(r, "id"), r.getString("nome"), r.getInt("min"), r.getBigDecimal("preco"));
    }

    static Profissional profissional(ResultSet r, int n) throws SQLException {
        var dias = Arrays.stream((Object[]) r.getArray("dias").getArray()).map(d -> ((Number) d).intValue()).toList();
        return new Profissional(uuid(r, "id"), r.getString("nome"), r.getString("papel"), r.getBigDecimal("comissao"), dias);
    }

    public static Cliente cliente(ResultSet r, int n) throws SQLException {
        return new Cliente(uuid(r, "id"), r.getString("nome"), r.getString("tel"), r.getString("nota"), r.getString("extra"));
    }

    public static Hora hora(ResultSet r, int n) throws SQLException {
        return new Hora(uuid(r, "id"), uuid(r, "cliente_id"), uuid(r, "servico_id"), uuid(r, "prof_id"),
                r.getObject("dia", LocalDate.class), r.getInt("ini"), r.getInt("min"), r.getBigDecimal("preco"),
                r.getBigDecimal("comissao"), Status.valueOf(r.getString("status")), r.getString("pag"), r.getBoolean("pelo_link"));
    }

    static Gasto gasto(ResultSet r, int n) throws SQLException {
        return new Gasto(uuid(r, "id"), r.getObject("dia", LocalDate.class), r.getString("descricao"), r.getBigDecimal("valor"));
    }

    private static UUID uuid(ResultSet r, String coluna) throws SQLException {
        return r.getObject(coluna, UUID.class);
    }
}
