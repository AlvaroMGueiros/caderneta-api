package br.com.caderneta;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("caderneta")
public record Ajustes(boolean cadastroAberto, boolean cookieSeguro, boolean limites, int sessaoDias) {
}
