package br.com.caderneta;

import java.text.Normalizer;

public final class Textos {

    private Textos() {
    }

    /** Guarda o telefone só com números, com DDD e sem o 55. */
    public static String telefone(String cru, boolean obrigatorio) {
        String d = cru == null ? "" : cru.replaceAll("\\D", "");
        if (d.length() > 11 && d.startsWith("55")) d = d.substring(2);
        if (d.isEmpty() && !obrigatorio) return "";
        if (d.length() < 10 || d.length() > 11) throw Erro.invalido("Confira o WhatsApp, com DDD.");
        return d;
    }

    public static String limpo(String s) {
        return s == null ? "" : s.strip();
    }

    /** "Barbearia do Zé" vira "barbearia-do-ze". */
    public static String link(String nome) {
        String s = Normalizer.normalize(nome, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase()
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (s.length() > 40) s = s.substring(0, 40).replaceAll("-$", "");
        return s.length() < 3 ? "negocio" + (s.isEmpty() ? "" : "-" + s) : s;
    }
}
