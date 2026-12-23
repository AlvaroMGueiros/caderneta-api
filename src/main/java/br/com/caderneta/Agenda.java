package br.com.caderneta;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

import br.com.caderneta.Dados.Hora;
import br.com.caderneta.Dados.Negocio;
import br.com.caderneta.Dados.Profissional;

/** Regras de horário livre, usadas no painel e na página pública. */
public final class Agenda {

    private static final int PASSO = 30;

    private Agenda() {
    }

    /** Horários que cabem no dia. Mesma conta da tela, que mostra as opções. */
    public static List<Integer> livres(Negocio n, Profissional p, LocalDate dia, int min, int aPartir, List<Hora> ocupadas) {
        var livres = new ArrayList<Integer>();
        if (!p.dias().contains(dia.getDayOfWeek().getValue() % 7)) return livres;
        var doDia = ocupadas.stream().filter(h -> h.profId().equals(p.id()) && h.dia().equals(dia)).toList();
        for (int t = n.abre(); t + min <= n.fecha(); t += PASSO) {
            int ini = t;
            if (ini >= aPartir && doDia.stream().noneMatch(h -> ini < h.ini() + h.min() && h.ini() < ini + min)) livres.add(ini);
        }
        return livres;
    }

    /** Um ano digitado errado não entra na agenda nem no caixa. */
    public static LocalDate diaPossivel(LocalDate dia) {
        if (dia.getYear() < 2000 || dia.getYear() > 2099) throw Erro.invalido("Confira o ano dessa data.");
        return dia;
    }

    /** Uma marcação por vez em cada dia do negócio. Solta sozinho no fim da transação. */
    public static void reserva(JdbcClient sql, UUID negocio, LocalDate dia) {
        sql.sql("select pg_advisory_xact_lock(hashtextextended(:c, 0))").param("c", negocio + " " + dia).query((r, i) -> true).single();
    }
}
