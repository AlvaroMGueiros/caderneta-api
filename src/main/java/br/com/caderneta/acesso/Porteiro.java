package br.com.caderneta.acesso;

import java.util.Arrays;
import java.util.Optional;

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
        var quem = Optional.ofNullable(codigo(pedido)).flatMap(acesso::quemE)
                .orElseThrow(() -> new Erro(HttpStatus.UNAUTHORIZED, "Entre na sua conta."));
        pedido.setAttribute("negocio", quem.negocio());
        pedido.setAttribute("usuario", quem.usuario());
        return true;
    }

    static String codigo(HttpServletRequest pedido) {
        return pedido.getCookies() == null ? null : Arrays.stream(pedido.getCookies())
                .filter(c -> COOKIE.equals(c.getName())).map(Cookie::getValue).findFirst().orElse(null);
    }
}
