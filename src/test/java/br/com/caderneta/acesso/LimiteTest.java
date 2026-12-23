package br.com.caderneta.acesso;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import br.com.caderneta.Ajustes;
import br.com.caderneta.Erro;

class LimiteTest {

    @Test
    void seguraDepoisDoMaximoESoltaQuandoPassaOTempo() {
        var agora = new Instant[] { Instant.parse("2026-12-22T12:00:00Z") };
        Clock relogio = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId z) { return this; }
            @Override public Instant instant() { return agora[0]; }
        };
        var limite = new Limite(relogio, new Ajustes(false, true, true, 30));
        for (int i = 0; i < 3; i++) limite.conta("a", 3, Duration.ofMinutes(15));
        assertThatThrownBy(() -> limite.conta("a", 3, Duration.ofMinutes(15))).isInstanceOf(Erro.class);
        assertThatCode(() -> limite.conta("b", 3, Duration.ofMinutes(15))).doesNotThrowAnyException();
        agora[0] = agora[0].plus(Duration.ofMinutes(16));
        assertThatCode(() -> limite.conta("a", 3, Duration.ofMinutes(15))).doesNotThrowAnyException();
    }

    @Test
    void trocarOFimDoIpv6NaoRendeTentativaNova() {
        assertThat(Limite.rede("2001:db8:1:1::1")).isEqualTo(Limite.rede("2001:db8:1:1:ffff::9")).isNotEqualTo(Limite.rede("2001:db8:1:2::1"));
        assertThat(Limite.rede("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(Limite.rede("::ffff:203.0.113.7")).isEqualTo("203.0.113.7");
    }
}
