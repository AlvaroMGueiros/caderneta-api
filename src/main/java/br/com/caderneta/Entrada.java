package br.com.caderneta;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/** Primeira parada de todo pedido: põe os cabeçalhos de proteção e barra corpo grande antes de alguém tentar ler. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class Entrada extends OncePerRequestFilter {

    /** O maior pedido legítimo é um cadastro com anotação de mil letras. */
    static final int MAXIMO = 16 * 1024;

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain segue) throws ServletException, IOException {
        resposta.setHeader("Cache-Control", "no-store");
        resposta.setHeader("X-Content-Type-Options", "nosniff");
        resposta.setHeader("Referrer-Policy", "no-referrer");
        // aqui só sai JSON: nada pra executar nem pra pôr dentro de outra página
        resposta.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");

        if (pedido.getContentLengthLong() > MAXIMO) {
            grandeDemais(resposta);
            return;
        }
        // sem tamanho declarado também conta: lê até o limite e para
        byte[] corpo = pedido.getInputStream().readNBytes(MAXIMO + 1);
        if (corpo.length > MAXIMO) {
            grandeDemais(resposta);
            return;
        }
        segue.doFilter(new ComCorpo(pedido, corpo), resposta);
    }

    private static void grandeDemais(HttpServletResponse resposta) throws IOException {
        resposta.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        resposta.setHeader("Connection", "close");
        resposta.setContentType("application/json;charset=UTF-8");
        resposta.getWriter().write("{\"erro\":\"Esse pedido é grande demais.\"}");
    }

    private static final class ComCorpo extends HttpServletRequestWrapper {

        private final byte[] corpo;

        ComCorpo(HttpServletRequest pedido, byte[] corpo) {
            super(pedido);
            this.corpo = corpo;
        }

        @Override
        public ServletInputStream getInputStream() {
            var dentro = new ByteArrayInputStream(corpo);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return dentro.read();
                }

                @Override
                public int read(byte[] b, int de, int n) {
                    return dentro.read(b, de, n);
                }

                @Override
                public boolean isFinished() {
                    return dentro.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener ouvinte) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
