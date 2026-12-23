package br.com.caderneta.acesso;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import br.com.caderneta.Ajustes;
import br.com.caderneta.Erro;
import jakarta.servlet.http.HttpServletRequest;

/** Freio contra quem tenta senha ou enche a agenda. Fica na memória: vale por servidor e zera ao reiniciar. */
@Component
public class Limite {

    private static final int LOTADO = 50_000;
    private static final long FAXINA = Duration.ofMinutes(1).toMillis();

    private record Janela(long fim, int vezes) {
    }

    private final ConcurrentHashMap<String, Janela> janelas = new ConcurrentHashMap<>();
    private final AtomicLong proximaFaxina = new AtomicLong();
    private final Clock relogio;
    private final boolean ligado;

    Limite(Clock relogio, Ajustes ajustes) {
        this.relogio = relogio;
        this.ligado = ajustes.limites();
    }

    public void conta(String chave, int maximo, Duration tempo) {
        if (!ligado) return;
        long agora = relogio.millis();
        faxina(agora);
        // lotado mesmo depois da faxina é ataque: recusa gente nova em vez de comer a memória toda
        if (janelas.size() >= LOTADO && !janelas.containsKey(chave)) throw cheio();
        var j = janelas.compute(chave, (k, v) -> v == null || v.fim <= agora
                ? new Janela(agora + tempo.toMillis(), 1)
                : new Janela(v.fim, v.vezes + 1));
        if (j.vezes > maximo) throw cheio();
    }

    /** No máximo uma por minuto, pra limpeza não virar ela mesma o peso. */
    private void faxina(long agora) {
        long marcada = proximaFaxina.get();
        if (agora >= marcada && proximaFaxina.compareAndSet(marcada, agora + FAXINA)) janelas.values().removeIf(j -> j.fim <= agora);
    }

    private static Erro cheio() {
        return new Erro(HttpStatus.TOO_MANY_REQUESTS, "Muitas tentativas. Espere um pouco e tente de novo.");
    }

    /** Quem está pedindo. No IPv6 uma pessoa só tem bilhões de endereços, então conta a rede dela (/64). */
    public static String origem(HttpServletRequest pedido) {
        return rede(pedido.getRemoteAddr());
    }

    static String rede(String ip) {
        if (ip == null || ip.indexOf(':') < 0) return ip;
        try {
            byte[] b = InetAddress.getByName(ip).getAddress(); // já é um número: não consulta DNS
            return b.length == 16 ? HexFormat.of().formatHex(Arrays.copyOf(b, 8)) : InetAddress.getByAddress(b).getHostAddress();
        } catch (UnknownHostException e) {
            return ip;
        }
    }
}
