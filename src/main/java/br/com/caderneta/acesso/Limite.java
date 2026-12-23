package br.com.caderneta.acesso;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import br.com.caderneta.Ajustes;
import br.com.caderneta.Erro;

/** Freio contra quem tenta senha ou enche a agenda. Fica na memória: vale por servidor e zera ao reiniciar. */
@Component
public class Limite {

    private record Janela(long fim, int vezes) {
    }

    private final ConcurrentHashMap<String, Janela> janelas = new ConcurrentHashMap<>();
    private final Clock relogio;
    private final boolean ligado;

    Limite(Clock relogio, Ajustes ajustes) {
        this.relogio = relogio;
        this.ligado = ajustes.limites();
    }

    public void conta(String chave, int maximo, Duration tempo) {
        if (!ligado) return;
        long agora = relogio.millis();
        if (janelas.size() > 10_000) janelas.values().removeIf(j -> j.fim <= agora);
        var j = janelas.compute(chave, (k, v) -> v == null || v.fim <= agora
                ? new Janela(agora + tempo.toMillis(), 1)
                : new Janela(v.fim, v.vezes + 1));
        if (j.vezes > maximo) throw new Erro(HttpStatus.TOO_MANY_REQUESTS, "Muitas tentativas. Espere um pouco e tente de novo.");
    }
}
