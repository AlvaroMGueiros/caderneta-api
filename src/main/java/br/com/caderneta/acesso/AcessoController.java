package br.com.caderneta.acesso;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.caderneta.Ajustes;
import br.com.caderneta.Banco;
import br.com.caderneta.Dados.Ramo;
import br.com.caderneta.Erro;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api")
class AcessoController {

    record NovaConta(
            @NotBlank(message = "Escreva o nome do negócio.") @Size(max = 80, message = "Use um nome mais curto.") String negocio,
            @NotNull(message = "Escolha o ramo.") Ramo ramo,
            @NotBlank(message = "Escreva o e-mail.") @Email(message = "Confira o e-mail.") @Size(max = 200, message = "Confira o e-mail.") String email,
            @NotNull(message = "Crie uma senha.") @Size(min = 10, max = 72, message = "A senha precisa de 10 a 72 caracteres.") String senha) {
    }

    record Entrada(@NotBlank(message = "Escreva o e-mail.") @Size(max = 200, message = "Confira o e-mail.") String email,
            @NotBlank(message = "Escreva a senha.") @Size(max = 200, message = "E-mail ou senha não conferem.") String senha) {
    }

    record TrocaSenha(@NotBlank(message = "Escreva a senha atual.") @Size(max = 200, message = "A senha atual não confere.") String atual,
            @NotNull(message = "Crie uma senha.") @Size(min = 10, max = 72, message = "A senha precisa de 10 a 72 caracteres.") String nova) {
    }

    private final Acesso acesso;
    private final Ajustes ajustes;
    private final Limite limite;
    private final Banco banco;

    AcessoController(Acesso acesso, Ajustes ajustes, Limite limite, Banco banco) {
        this.acesso = acesso;
        this.ajustes = ajustes;
        this.limite = limite;
        this.banco = banco;
    }

    @PostMapping("/conta")
    ResponseEntity<Void> conta(@Valid @RequestBody NovaConta c, HttpServletRequest pedido) {
        if (!ajustes.cadastroAberto()) throw new Erro(HttpStatus.FORBIDDEN, "O cadastro está fechado no momento.");
        limite.conta("conta " + Limite.origem(pedido), 5, Duration.ofHours(1));
        return comCookie(HttpStatus.CREATED, acesso.criarConta(c.negocio, c.ramo, c.email, c.senha), Duration.ofDays(ajustes.sessaoDias()));
    }

    @PostMapping("/entrar")
    ResponseEntity<Void> entrar(@Valid @RequestBody Entrada e, HttpServletRequest pedido) {
        limite.conta("ip " + Limite.origem(pedido), 50, Duration.ofMinutes(15));
        limite.conta("login " + Limite.origem(pedido) + " " + e.email.strip().toLowerCase(), 10, Duration.ofMinutes(15));
        return comCookie(HttpStatus.NO_CONTENT, acesso.entrar(e.email, e.senha), Duration.ofDays(ajustes.sessaoDias()));
    }

    @PostMapping("/senha")
    ResponseEntity<Void> senha(@RequestAttribute("usuario") UUID usuario, @Valid @RequestBody TrocaSenha s) {
        limite.conta("senha " + usuario, 10, Duration.ofMinutes(15));
        return comCookie(HttpStatus.NO_CONTENT, acesso.trocarSenha(usuario, s.atual, s.nova), Duration.ofDays(ajustes.sessaoDias()));
    }

    @PostMapping("/sair")
    ResponseEntity<Void> sair(HttpServletRequest pedido) {
        String codigo = Porteiro.codigo(pedido);
        if (codigo != null) acesso.sair(codigo);
        return comCookie(HttpStatus.NO_CONTENT, "", Duration.ZERO);
    }

    /** Pra hospedagem saber se o servidor e o banco estão de pé. */
    @GetMapping("/saude")
    Map<String, Boolean> saude() {
        return Map.of("ok", banco.semNegocio(sql -> sql.sql("select 1").query(Integer.class).single()) == 1);
    }

    /** Lax: outro site não consegue mandar gravações usando a sessão de quem está logado. */
    private ResponseEntity<Void> comCookie(HttpStatus status, String codigo, Duration vida) {
        var c = ResponseCookie.from(Porteiro.COOKIE, codigo).httpOnly(true).secure(ajustes.cookieSeguro()).sameSite("Lax").path("/api").maxAge(vida).build();
        return ResponseEntity.status(status).header(HttpHeaders.SET_COOKIE, c.toString()).build();
    }
}
