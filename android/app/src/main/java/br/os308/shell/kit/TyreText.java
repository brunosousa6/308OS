package br.os308.shell.kit;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;

/** Textos e decisões puras da tela "Pneus" (K13). Sem Android. Sem dado nunca vira "certo". */
public final class TyreText {
    private TyreText() {}

    public static final String HOT = "quente, meça a frio";
    public static final String PAIR_HELP = "Solte e aperte de novo a tampinha desta roda.";

    /** Estado do livro corrigido pelo que ele não sabe: módulo religado, carro que andou com o sensor mudo, velocidade
     *  desconhecida. {@code moving} e {@code movedAt} no mesmo relógio de {@code heardAt}; MIN_VALUE = nunca. */
    public static TyreBook.State effective(TyreBook.State s, long heardAt, long now, Boolean moving, long movedAt) {
        if (s == TyreBook.State.NO_SENSOR || s == TyreBook.State.NO_SIGNAL) return s;
        if (heardAt == Long.MIN_VALUE) return TyreBook.State.NO_SIGNAL;
        if (movedAt != Long.MIN_VALUE && movedAt - heardAt > TyreBook.SILENT_MS) return TyreBook.State.NO_SIGNAL;
        if (moving == null && now - heardAt > TyreBook.SILENT_MS) return TyreBook.State.NO_SIGNAL;
        return s;
    }

    /** Carro andado há menos de 3 h. -1 (não sei) não é quente nem frio. */
    public static boolean hot(long parkedMs) { return parkedMs >= 0 && parkedMs < TyreBook.COLD_AFTER_MS; }

    /** A leitura tem pressão de pneu (e não tampinha solta ou vazio)? */
    public static boolean pressured(Double psi) { return psi != null && psi >= TyreBook.CAP_OFF_PSI; }

    public static String psi(Double psi) {
        return psi == null ? "— psi" : String.format(Locale.US, "%d psi", Math.round(psi));
    }

    /** "faltam 3 psi", "sobram 13 psi" ou "no certo"; null sem leitura ou sem alvo. */
    public static String difference(Double missing) {
        if (missing == null) return null;
        long n = Math.round(Math.abs(missing));
        if (Math.abs(missing) < 0.5) return "no certo";
        return (missing > 0 ? (n == 1 ? "falta " : "faltam ") : (n == 1 ? "sobra " : "sobram ")) + n + " psi";
    }

    /** Frase do cartão. {@code lastMissing} = o que faltava na última leitura com a tampinha (para o CAP_OFF). */
    public static String verdict(TyreBook.State s, Double psi, Double missing, Double lastMissing, long parkedMs) {
        boolean hot = hot(parkedMs);
        switch (s) {
            case NO_SENSOR: return "sem sensor pareado";
            case NO_SIGNAL: return "sem sinal";
            case CAP_OFF: return "tampinha solta ou pneu vazio"
                    + (lastMissing != null && lastMissing >= 0.5 ? " · antes: " + difference(lastMissing) : "");
            case NO_TARGET: return hot ? HOT : "sem a pressão certa: sem julgar";
            default:
        }
        if (s == TyreBook.State.CRITICAL && !pressured(psi)) return "sem pressão: pare assim que for seguro";
        String warn = s == TyreBook.State.LEAKING ? "vazando: pare assim que for seguro"
                : s == TyreBook.State.CRITICAL ? "muito baixo: pare assim que for seguro"
                : s == TyreBook.State.LOW ? "baixo: calibre" : "";
        String rest = hot ? HOT : difference(missing);
        if (!hot && parkedMs < 0 && rest != null) rest += " · meça a frio";   // não sei se está frio
        if (rest == null) return warn.isEmpty() ? "sem leitura" : warn;
        return warn.isEmpty() ? rest : warn + " · " + rest;
    }

    public static String detail(Double tempC, Double batteryPct) {
        return "tampinha " + (tempC == null ? "—" : String.format(Locale.US, "%d", Math.round(tempC))) + " °C · pilha "
                + (batteryPct == null ? "—" : String.format(Locale.US, "%d", Math.round(batteryPct))) + "%";
    }

    /** Vazamento lento: só a queda de 0,5 psi por semana ou mais, medida a frio; o resto é ruído e fica vazio. */
    public static String trend(Double psiPerWeek) {
        return psiPerWeek == null || psiPerWeek > -0.5 ? "" : "\nperdendo " + String.format(new Locale("pt", "BR"), "%.1f", -psiPerWeek) + " psi por semana";
    }

    public static String age(long heardAt, long now) {
        if (heardAt == Long.MIN_VALUE) return "sem hora da última fala";
        long s = Math.max(0, now - heardAt) / 1000;
        if (s < 60) return "falou há " + s + " s";
        if (s < 3600) return "falou há " + s / 60 + " min";
        if (s < 48 * 3600) return "falou há " + s / 3600 + " h";
        return "falou há " + s / 86400 + " dias";
    }

    public static String where(TyreBook.Wheel w) { return w.label.toLowerCase(new Locale("pt", "BR")); }

    /** "Antes de tirar as tampinhas": o que falta ou sobra por roda (índice = ordinal); null = nada a dizer. */
    public static String calibration(Double[] missing, boolean hot, boolean coldUnknown) {
        if (hot) return "Calibrar: pneu " + HOT + ".";
        StringBuilder b = new StringBuilder();
        int known = 0;
        for (TyreBook.Wheel w : TyreBook.Wheel.values()) {
            Double m = missing[w.ordinal()];
            if (m == null) continue;
            known++;
            if (Math.abs(m) < 0.5) continue;
            b.append(b.length() == 0 ? "Calibrar: " : "; ").append(difference(m)).append(" na ").append(where(w));
        }
        if (b.length() > 0) return coldUnknown ? b + " (não sei se está frio)" : b.toString();
        if (known != missing.length) return null;
        return coldUnknown ? "Calibrar: sem diferença, mas não sei se está frio." : "Calibrar: as quatro no certo.";
    }

    /** Linha da Home (índice = ordinal): só vazando, muito baixo e, parado, baixo. null = sem aviso (não é "ok"). */
    public static String homeLine(TyreBook.State[] states, boolean moving, boolean simulated) {
        StringBuilder b = new StringBuilder();
        add(b, states, TyreBook.State.LEAKING, "Pneu vazando: ");
        add(b, states, TyreBook.State.CRITICAL, "Pneu muito baixo: ");
        if (!moving) add(b, states, TyreBook.State.LOW, "Pneu baixo: ");
        if (b.length() == 0) return null;
        return simulated ? "SIMULADO · " + b : b.toString();
    }

    private static void add(StringBuilder out, TyreBook.State[] states, TyreBook.State want, String head) {
        boolean first = true;
        for (TyreBook.Wheel w : TyreBook.Wheel.values()) {
            if (states[w.ordinal()] != want) continue;
            if (first) out.append(out.length() == 0 ? "" : " · ").append(head);
            else out.append(", ");
            out.append(where(w));
            first = false;
        }
    }

    /** Pareamento: candidato é o sensor cuja pressão caiu a zero depois do início e que também foi visto com pressão. */
    public static final class Pairing {
        private final long startedAt;
        private final Set<String> seen = new LinkedHashSet<>(), pressured = new LinkedHashSet<>(),
                fell = new LinkedHashSet<>(), excluded = new LinkedHashSet<>();

        public Pairing(long startedAt) { this.startedAt = startedAt; }

        public void observe(String id, Double kpa, long heardAt) {
            if (id == null || kpa == null || heardAt == Long.MIN_VALUE) return;   // sem número não é zero
            boolean first = seen.add(id);
            if (kpa / TyreBook.KPA_PER_PSI >= TyreBook.CAP_OFF_PSI) { pressured.add(id); excluded.remove(id); }
            else if (heardAt > startedAt) { if (!excluded.contains(id)) fell.add(id); }
            else if (first) excluded.add(id);                                     // já estava em zero antes
        }

        public List<String> candidates() {
            List<String> out = new ArrayList<>();
            for (String id : fell) if (pressured.contains(id)) out.add(id);
            return out;
        }
    }
}
