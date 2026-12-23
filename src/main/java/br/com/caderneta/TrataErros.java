package br.com.caderneta;

import java.util.Map;

import org.postgresql.util.PSQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class TrataErros {

    private static final Logger log = LoggerFactory.getLogger(TrataErros.class);
    private static final String OCUPADO = "Esse horário acabou de ser ocupado. Escolha outro.";

    @ExceptionHandler(Erro.class)
    ResponseEntity<Map<String, String>> esperado(Erro e) {
        return resposta(e.status(), e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> campo(MethodArgumentNotValidException e) {
        var campo = e.getBindingResult().getFieldError();
        return resposta(HttpStatus.BAD_REQUEST, campo == null ? "Confira os dados." : campo.getDefaultMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> regraDoBanco(DataIntegrityViolationException e) {
        String regra = "";
        if (e.getMostSpecificCause() instanceof PSQLException p && p.getServerErrorMessage() != null) {
            regra = String.valueOf(p.getServerErrorMessage().getConstraint());
        }
        return switch (regra) {
            case "hora_sem_choque" -> resposta(HttpStatus.CONFLICT, OCUPADO);
            case "cliente_tel_unico" -> resposta(HttpStatus.CONFLICT, "Esse telefone já está em outro cadastro.");
            case "usuario_email_unico" -> resposta(HttpStatus.CONFLICT, "Esse e-mail já tem conta.");
            case "negocio_link_unico" -> resposta(HttpStatus.CONFLICT, "Não consegui criar o link agora. Tente de novo.");
            default -> {
                log.warn("O banco recusou uma gravação: regra {}", regra);
                yield resposta(HttpStatus.BAD_REQUEST, "Confira os dados.");
            }
        };
    }

    /** Dois pedidos no mesmo horário podem se travar; o banco derruba um deles. */
    @ExceptionHandler(ConcurrencyFailureException.class)
    ResponseEntity<Map<String, String>> corrida(ConcurrencyFailureException e) {
        return resposta(HttpStatus.CONFLICT, OCUPADO);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> resto(Exception e) {
        // rota que não existe, corpo ilegível, método errado: o Spring já sabe o código
        if (e instanceof ErrorResponse r) {
            return resposta(HttpStatus.valueOf(r.getStatusCode().value()), r.getStatusCode().value() == 404 ? "Não encontrei isso." : "Não entendi o pedido.");
        }
        if (e instanceof org.springframework.http.converter.HttpMessageNotReadableException
                || e instanceof org.springframework.web.method.annotation.MethodArgumentTypeMismatchException) {
            return resposta(HttpStatus.BAD_REQUEST, "Não entendi os dados enviados.");
        }
        log.error("Falha inesperada", e);
        return resposta(HttpStatus.INTERNAL_SERVER_ERROR, "Algo falhou aqui. Tente de novo em instantes.");
    }

    private static ResponseEntity<Map<String, String>> resposta(HttpStatus status, String texto) {
        return ResponseEntity.status(status).body(Map.of("erro", texto));
    }
}
