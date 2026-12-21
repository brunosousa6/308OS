package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Corrige o custo de viagens ENCERRADAS que usaram um preço digitado antigo depois de um abastecimento com preço (campo
 * 2026-12-21). Só muda preço, origem e custo; litros, distância e tempos ficam como foram medidos. Lógica pura (testada na JVM).
 */
public final class TripReprice {
    /** Prefs: preço novo e, por viagem, o preço anterior ("novo|id=antigo;id=antigo"); vazio = nada a desfazer. */
    public static final String KEY_UNDO = "trip_reprice_undo";
    private static final double SAME = 0.00005;

    private TripReprice() { }

    /** Resumo do que mudaria: quantidade e custo antes/depois (litros contabilizados, inclusive em viagem parcial). */
    public static final class Plan {
        public final List<MyTrip> before = new ArrayList<>(), after = new ArrayList<>();
        public double costBefore, costAfter;
        public int size() { return after.size(); }
    }

    /**
     * Viagens corrigíveis: fechada, real, iniciada a partir do abastecimento, preço único digitado pelo usuário e diferente do novo.
     * Preço que variou durante a viagem fica de fora (não dá para saber que litro custou quanto).
     */
    public static Plan plan(List<MyTrip> trips, long sinceMs, double newPrice) {
        Plan p = new Plan();
        if (sinceMs <= 0 || !(newPrice >= 0.5 && newPrice <= 30)) return p;
        for (MyTrip t : trips) {
            if (!t.closed || t.simulated || t.startMs < sinceMs || t.priceChanges != 0) continue;
            if (t.pricePerL == null || !"usuario".equals(t.priceSrc) || Math.abs(t.pricePerL - newPrice) < SAME) continue;
            MyTrip n = withPrice(t, newPrice, "abastecimento");
            p.before.add(t);
            p.after.add(n);
            Double a = t.costCovered(), b = n.costCovered();   // inclui viagens com combustível parcial, como a tela mostra
            if (a != null && b != null) { p.costBefore += a; p.costAfter += b; }
        }
        return p;
    }

    static MyTrip withPrice(MyTrip t, double price, String src) {
        MyTrip n = t.copy();
        n.pricePerL = price;
        n.priceSrc = src;
        if (n.pricedL >= 0) n.pricedBrl = n.pricedL * price;
        return n;
    }

    /** Registro para desfazer, gravado ANTES da correção. */
    public static String encodeUndo(Plan p, double newPrice) {
        if (p.size() == 0) return "";
        StringBuilder sb = new StringBuilder(String.format(Locale.US, "%.4f|", newPrice));
        for (int i = 0; i < p.before.size(); i++) {
            MyTrip t = p.before.get(i);
            if (i > 0) sb.append(';');
            sb.append(t.id).append('=').append(t.pricePerL);
        }
        return sb.toString();
    }

    /** Viagens do registro que ainda estão com o preço corrigido, já com o preço anterior; texto inválido = lista vazia. */
    public static List<MyTrip> planUndo(String undo, TripRepository repo) {
        List<MyTrip> out = new ArrayList<>();
        int bar = undo == null ? -1 : undo.indexOf('|');
        if (bar <= 0) return out;
        try {
            double corrected = Double.parseDouble(undo.substring(0, bar));
            for (String e : undo.substring(bar + 1).split(";")) {
                int eq = e.lastIndexOf('=');
                if (eq <= 0) continue;
                MyTrip t = repo.get(e.substring(0, eq));
                if (t == null || !t.closed || t.pricePerL == null || !"abastecimento".equals(t.priceSrc)
                        || Math.abs(t.pricePerL - corrected) >= 2 * SAME) continue;
                out.add(withPrice(t, Double.parseDouble(e.substring(eq + 1)), "usuario"));
            }
        } catch (NumberFormatException ex) {
            out.clear();
        }
        return out;
    }

    /** Grava uma a uma; devolve quantas foram gravadas de fato. */
    public static int commitAll(TripRepository repo, List<MyTrip> trips) {
        int ok = 0;
        for (MyTrip t : trips) if (repo.commit(t, null)) ok++;
        return ok;
    }
}
