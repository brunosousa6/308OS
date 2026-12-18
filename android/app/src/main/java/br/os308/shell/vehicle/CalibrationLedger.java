package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import br.os308.shell.core.KeyValueStore;

/**
 * Livro-razão VERSIONADO do coeficiente de calibração da VE (fator aplicado a TODAS as estimativas FUTURAS). Cada aplicação do
 * fator (ou a volta ao padrão) acrescenta uma entrada {@code versão;quando;fator;trechos}; a versão atual vai em {@code fuelParams}
 * ("calib=N") de cada viagem gravada, de modo que se sabe com qual coeficiente os litros foram estimados. Os litros JÁ gravados nas
 * viagens nunca são alterados por uma nova calibração (sem recálculo retroativo silencioso). Versão 0 = sem calibração (fábrica).
 * Lógica pura; persistida em uma chave das Prefs (no máximo {@link #MAX} entradas, as mais recentes; a versão continua crescendo).
 */
public final class CalibrationLedger {
    public static final String KEY = "calib_ledger";
    public static final int MAX = 24;
    /** Valor de {@code intervals} que marca uma entrada de "Desfazer" (C09). */
    public static final int UNDO = -1;

    public static final class Entry {
        public final int version;
        public final long atMs;
        public final double factor;
        /** Trechos cheio-a-cheio válidos que originaram o fator (0 = informado sem trechos, p.ex. volta ao padrão). */
        public final int intervals;
        /** Entrada gravada por "Desfazer" (gravada como trechos = {@link #UNDO}); leitores antigos a veem como 0 trechos. */
        public final boolean undo;

        Entry(int version, long atMs, double factor, int intervals) {
            this(version, atMs, factor, intervals, false);
        }

        Entry(int version, long atMs, double factor, int intervals, boolean undo) {
            this.version = version;
            this.atMs = atMs;
            this.factor = factor;
            this.intervals = Math.max(0, intervals);
            this.undo = undo;
        }
    }

    private CalibrationLedger() { }

    public static List<Entry> entries(KeyValueStore p) {
        List<Entry> out = new ArrayList<>();
        String s = p == null ? null : p.getString(KEY, "");
        if (s == null || s.isEmpty()) return out;
        for (String line : s.split("\n")) {
            String[] f = line.split(";", -1);
            if (f.length != 4) continue;
            try {
                int v = Integer.parseInt(f[0]);
                long at = Long.parseLong(f[1]);
                double fac = Double.parseDouble(f[2]);
                int n = Integer.parseInt(f[3]);
                if (v > 0 && fac > 0 && !Double.isNaN(fac) && !Double.isInfinite(fac)) out.add(new Entry(v, at, fac, n, n == UNDO));
            } catch (NumberFormatException e) {
                // linha corrompida: ignorada, as demais continuam valendo
            }
        }
        return out;
    }

    /** Versão atual do coeficiente (0 = nunca calibrado). */
    public static int version(KeyValueStore p) {
        List<Entry> es = entries(p);
        return es.isEmpty() ? 0 : es.get(es.size() - 1).version;
    }

    /**
     * Fator da versão anterior à atual, para o botão Desfazer (C09): null quando não há versão anterior (nunca
     * calibrado ou primeira versão — o estado anterior era o padrão 1,0) ou quando a anterior era exatamente o
     * padrão; nesses casos desfazer volta ao fator base do perfil, sem calibração.
     */
    public static Double previousFactor(KeyValueStore p) {
        List<Double> s = undoStack(p);
        if (s.size() < 2) return null;
        double f = s.get(s.size() - 2);
        return f == 1.0 ? null : Double.valueOf(f);
    }

    /** Há aplicação ainda não desfeita (dentro das {@link #MAX} entradas guardadas). */
    public static boolean canUndo(KeyValueStore p) { return undoStack(p).size() > 1; }

    /**
     * Pilha dos fatores em vigor, reproduzindo o histórico: aplicar empilha, desfazer desempilha. Assim desfazeres
     * seguidos andam para trás (C→B→A) em vez de alternar entre os dois últimos. Base = padrão 1,0.
     */
    private static List<Double> undoStack(KeyValueStore p) {
        List<Double> s = new ArrayList<>();
        s.add(1.0);
        for (Entry e : entries(p)) {
            if (e.undo) { if (s.size() > 1) s.remove(s.size() - 1); }
            else s.add(e.factor);
        }
        return s;
    }

    /** Registra o fator aplicado (null/inválido = volta ao padrão 1,0) e devolve a nova versão. */
    public static synchronized int append(KeyValueStore.Writable p, long atMs, Double factor, int intervals) {
        List<Entry> es = entries(p);
        int next = (es.isEmpty() ? 0 : es.get(es.size() - 1).version) + 1;
        double f = factor == null || factor.isNaN() || factor.isInfinite() || factor <= 0 ? 1.0 : factor;
        es.add(new Entry(next, atMs, f, intervals, intervals == UNDO));
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, es.size() - MAX); i < es.size(); i++) {
            Entry e = es.get(i);
            if (b.length() > 0) b.append('\n');
            b.append(e.version).append(';').append(e.atMs).append(';').append(String.format(Locale.ROOT, "%.4f", e.factor)).append(';').append(e.undo ? UNDO : e.intervals);
        }
        p.putString(KEY, b.toString());
        return next;
    }
}
