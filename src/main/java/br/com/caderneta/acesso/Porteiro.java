package br.com.caderneta.acesso;

import java.util.Arrays;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import br.com.caderneta.Erro;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Tudo em /api pede login, menos o que está na lista de fora. Rota nova já nasce fechada. */
@Configuration
class Porteiro implements WebMvcConfigurer, HandlerInterceptor {

    static final String COOKIE = "caderneta";

    private final Acesso acesso;

    Porteiro(Acesso acesso) {
        this.acesso = acesso;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registro) {
        registro.addInterceptor(this).addPathPatterns("/api/**")
                .excludePathPatterns("/api/saude", "/api/conta", "/api/entrar", "/api/sair", "/api/publico/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest pedido, HttpServletResponse resposta, Object alvo) {
        resposta.setHeader("Cache-Control", "no-store");
        String codigo = codigo(pedido);
        var negocio = codigo == null ? java.util.Optional.<java.util.UUID>empty() : acesso.negocioDa(codigo);
        pedido.setAttribute("negocio", negocio.orElseThrow(() -> new Erro(HttpStatus.UNAUTHORIZED, "Entre na sua conta.")));
        return true;
    }

    static String codigo(HttpServletRequest pedido) {
        return pedido.getCookies() == null ? null : Arrays.stream(pedido.getCookies())
                .filter(c -> COOKIE.equals(c.getName())).map(Cookie::getValue).findFirst().orElse(null);
    }
}
