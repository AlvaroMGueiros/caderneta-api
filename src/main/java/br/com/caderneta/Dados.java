package br.com.caderneta;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** O que vai pra tela, com os mesmos nomes que ela já usa. */
public final class Dados {

    private Dados() {
    }

    public enum Ramo { clinica, barbearia, pet, estudio }

    public enum Status { marcado, chegou, feito, faltou, cancelado }

    public record Servico(UUID id, String nome, int min, BigDecimal preco) {
    }

    /** dias: 0 é domingo. */
    public record Profissional(UUID id, String nome, String papel, BigDecimal comissao, List<Integer> dias) {
    }

    public record Cliente(UUID id, String nome, String tel, String nota, String extra) {
    }

    /** ini: minutos desde a meia-noite. */
    public record Hora(UUID id, UUID clienteId, UUID servicoId, UUID profId, LocalDate dia, int ini, int min,
            BigDecimal preco, BigDecimal comissao, Status status, String pag, boolean peloLink) {
    }

    public record Gasto(UUID id, LocalDate dia, String desc, BigDecimal valor) {
    }

    public record Negocio(UUID id, String nome, Ramo ramo, String link, int abre, int fecha, BigDecimal meta, String fuso) {
    }

    public record Base(String negocio, Ramo ramo, String link, int abre, int fecha, BigDecimal meta, LocalDate hoje,
            List<Servico> servicos, List<Profissional> profs, List<Cliente> clientes, List<Hora> horas, List<Gasto> gastos) {
    }
}
