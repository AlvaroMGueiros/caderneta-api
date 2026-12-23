package br.com.caderneta;

import org.springframework.http.HttpStatus;

/** Recusa esperada, com um texto que a tela pode mostrar como está. */
public class Erro extends RuntimeException {

    private final HttpStatus status;

    public Erro(HttpStatus status, String texto) {
        super(texto, null, false, false);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    public static Erro invalido(String texto) {
        return new Erro(HttpStatus.BAD_REQUEST, texto);
    }

    public static Erro naoAchei(String texto) {
        return new Erro(HttpStatus.NOT_FOUND, texto);
    }

    public static Erro conflito(String texto) {
        return new Erro(HttpStatus.CONFLICT, texto);
    }
}
