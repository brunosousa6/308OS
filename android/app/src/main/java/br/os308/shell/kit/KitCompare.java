package br.os308.shell.kit;

import java.util.Arrays;

/**
 * Compara UM sinal do kit com a fonte que o app já usa, sem mudar nada na tela. Só depois de "CONFERE" o Bruno pode ligar o sinal.
 * Numérico: 60 pares ou mais, em faixa variada, com 90% dentro da tolerância. Sim/não: 3 trocas vistas pelas duas fontes e
 * nenhuma contradição por mais de 3 s. Par só conta quando as duas leituras são de agora.
 */
public final class KitCompare {
    public enum Verdict { NO_REFERENCE, COLLECTING, MATCH, DIVERGES }

    static final int MIN_PAIRS = 60, KEEP = 300, MIN_TOGGLES = 3;
    static final long SETTLE_MS = 3000;
    private final KitSignal signal;
    private final double[] err = new double[KEEP];
    private int n, at, toggles;
    private double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
    private Double lastKit, lastRef;
    private long disagreeSince = Long.MIN_VALUE;
    private boolean contradicted;

    public KitCompare(KitSignal signal) { this.signal = signal; }

    /** Quanto a leitura precisa variar para a comparação valer: um valor parado não prova escala. */
    double minSpread() { return (signal.fast ? 10 : 3) * signal.tolerance; }

    /** @param kit leitura do kit, null = sem dado agora; {@code ref} = leitura da fonte atual, null = sem dado agora. */
    public synchronized void add(Double kit, Double ref, long nowMs) {
        if (kit == null || ref == null) { disagreeSince = Long.MIN_VALUE; lastKit = lastRef = null; return; }
        if (signal.bool()) {
            boolean same = kit.equals(ref);
            if (same) {
                if (lastKit != null && !lastKit.equals(kit)) toggles++;
                lastKit = kit;
                disagreeSince = Long.MIN_VALUE;
            } else if (disagreeSince == Long.MIN_VALUE) disagreeSince = nowMs;
            else if (nowMs - disagreeSince > SETTLE_MS) contradicted = true;
            n++;
            return;
        }
        // valor mudando depressa (freada): as fontes chegam em instantes diferentes, então o par não prova nada
        boolean steady = lastRef != null && Math.abs(ref - lastRef) <= signal.tolerance && Math.abs(kit - lastKit) <= signal.tolerance;
        lastKit = kit;
        lastRef = ref;
        if (!steady) return;
        err[at] = Math.abs(kit - ref);
        at = (at + 1) % KEEP;
        n = Math.min(KEEP, n + 1);
        lo = Math.min(lo, ref);
        hi = Math.max(hi, ref);
    }

    /** Erro que 90% dos pares não passam; -1 sem pares. */
    public synchronized double p90() {
        if (signal.bool() || n == 0) return -1;
        double[] s = Arrays.copyOf(err, n);
        Arrays.sort(s);
        return s[Math.min(n - 1, (int) Math.ceil(n * 0.9) - 1)];
    }

    public synchronized int pairs() { return n; }

    public synchronized int toggles() { return toggles; }

    public synchronized double spread() { return n == 0 || signal.bool() ? 0 : hi - lo; }

    public synchronized Verdict verdict() {
        if (signal.target == null || (!signal.bool() && signal.tolerance <= 0)) return Verdict.NO_REFERENCE;
        if (signal.bool()) return contradicted ? Verdict.DIVERGES : toggles >= MIN_TOGGLES ? Verdict.MATCH : Verdict.COLLECTING;
        if (n < MIN_PAIRS) return Verdict.COLLECTING;
        if (p90() > signal.tolerance) return Verdict.DIVERGES;
        return spread() >= minSpread() ? Verdict.MATCH : Verdict.COLLECTING;
    }

    public synchronized void reset() {
        n = at = toggles = 0;
        lo = Double.MAX_VALUE;
        hi = -Double.MAX_VALUE;
        lastKit = lastRef = null;
        disagreeSince = Long.MIN_VALUE;
        contradicted = false;
    }
}
