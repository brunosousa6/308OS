package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Política de exibição do consumo (campo 2026-12-06: o usuário quer km/L sempre). Em movimento: km/L instantâneo.
 * Parado (instantâneo inexistente): por padrão a MÉDIA km/L da viagem/sessão, rotulada "média", com o L/h como linha
 * secundária pequena; a preferência "L/h" mantém o L/h como leitura principal (comportamento antigo). Sem dado = "—".
 */
public final class ConsumptionDisplay {
    private ConsumptionDisplay() {}

    /** Chave da preferência (booleana): true = média km/L parado (padrão); false = L/h parado. */
    public static final String KEY_STOPPED_AVG = "consumption_stopped_avg";

    public static final class Result {
        public final String primary;     // texto grande (com unidade)
        public final String tag;         // "", "média" ou "L/h"
        public final String secondary;   // linha pequena ("" = nenhuma)
        public final boolean fromLph;    // a leitura principal veio do L/h
        Result(String primary, String tag, String secondary, boolean fromLph) {
            this.primary = primary; this.tag = tag; this.secondary = secondary; this.fromLph = fromLph;
        }
    }

    private static String fmt(double v) { return String.format(Locale.ROOT, "%.1f", v).replace('.', ','); }

    /** Valores nulos = sem leitura válida. {@code inst} é null quando parado. */
    public static Result choose(boolean stoppedAvgPref, Double inst, Double avg, Double lph) {
        String lphText = lph == null ? "" : fmt(lph) + " L/h";
        if (inst != null) return new Result(fmt(inst) + " km/L", "", lphText, false);
        if (stoppedAvgPref) {
            if (avg != null) return new Result(fmt(avg) + " km/L", "média", lphText, false);
            return new Result(lph != null ? lphText : "—", lph != null ? "L/h" : "", "", lph != null);   // sem média: L/h em vez de nada
        }
        if (lph != null) return new Result(lphText, "L/h", avg == null ? "" : "média " + fmt(avg) + " km/L", true);
        return new Result(avg != null ? fmt(avg) + " km/L" : "—", avg != null ? "média" : "", "", false);
    }
}
