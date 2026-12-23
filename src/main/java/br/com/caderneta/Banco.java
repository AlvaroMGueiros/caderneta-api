package br.com.caderneta;

import java.util.UUID;
import java.util.function.Function;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Única porta de entrada do banco. Os cadastros só aparecem dentro de {@link #no}. */
@Component
public class Banco {

    private final JdbcClient sql;
    private final TransactionTemplate tx;

    Banco(JdbcClient sql, PlatformTransactionManager tm) {
        this.sql = sql;
        this.tx = new TransactionTemplate(tm);
    }

    /** Roda tudo numa transação só, enxergando apenas os dados desse negócio. */
    public <T> T no(UUID negocio, Function<JdbcClient, T> f) {
        return tx.execute(s -> {
            // "true" = vale só até o fim da transação, então a conexão volta limpa pro próximo
            sql.sql("select set_config('app.negocio', :n, true)").param("n", negocio.toString()).query(String.class).single();
            return f.apply(sql);
        });
    }

    /** Contas, sessões e busca pelo link, que acontecem antes de saber de qual negócio se trata. */
    public <T> T semNegocio(Function<JdbcClient, T> f) {
        return tx.execute(s -> f.apply(sql));
    }
}
