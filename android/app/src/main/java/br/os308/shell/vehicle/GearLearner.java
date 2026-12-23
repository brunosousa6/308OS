package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Descobre a marcha pela relação km/h por 1000 rpm, APRENDENDO as relações deste carro: nada de tabela de câmbio inventada. Só
 * amostra firme ensina (três leituras seguidas com a mesma relação). A marcha só ganha número quando o total aprendido é igual ao
 * número de marchas informado pelo dono.
 */
public final class GearLearner {
    static final double SAME = 0.05, STEADY = 0.03, MIN_KMH = 8, MIN_RPM = 1100;
    static final int ENOUGH = 25, MAX_RATIOS = 12;

    private static final class Ratio { double k; int n; Ratio(double k, int n) { this.k = k; this.n = n; } }

    private final int gears;
    private final List<Ratio> ratios = new ArrayList<>();
    private double k1, k2;

    /** @param gears marchas à frente do câmbio deste carro (4 a 6), informado em Ajustes. */
    public GearLearner(int gears) {
        if (gears < 4 || gears > 6) throw new IllegalArgumentException("marchas");
        this.gears = gears;
    }

    /** As duas leituras têm de ser de agora e do mesmo instante (até 600 ms de diferença). Null zera a sequência. */
    public void learn(Double kmh, Double rpm) {
        double k = kmh == null || rpm == null || kmh < MIN_KMH || rpm < MIN_RPM ? 0 : kmh / (rpm / 1000);
        boolean steady = k > 0 && k1 > 0 && k2 > 0 && Math.abs(k - k1) <= STEADY * k && Math.abs(k - k2) <= STEADY * k;
        k2 = k1;
        k1 = k;
        if (!steady) return;
        Ratio r = near(k);
        if (r == null) {
            if (ratios.size() >= MAX_RATIOS) { Ratio weak = Collections.min(ratios, (a, b) -> a.n - b.n); ratios.remove(weak); }
            ratios.add(new Ratio(k, 1));
        } else { r.n = Math.min(100_000, r.n + 1); r.k += (k - r.k) / Math.min(r.n, 200); }
    }

    private Ratio near(double k) {
        Ratio best = null;
        for (Ratio r : ratios) if (Math.abs(k - r.k) <= SAME * r.k && (best == null || Math.abs(k - r.k) < Math.abs(k - best.k))) best = r;
        return best;
    }

    private List<Double> known() {
        List<Double> l = new ArrayList<>();
        for (Ratio r : ratios) if (r.n >= ENOUGH) l.add(r.k);
        Collections.sort(l);
        return l;
    }

    public int learned() { return known().size(); }

    public boolean ready() { return learned() == gears; }

    /** 1..n; 0 = não sei (aprendendo, embreagem apertada, ponto morto, parado). Nunca chuta. */
    public int gear(Double kmh, Double rpm) {
        if (!ready() || kmh == null || rpm == null || kmh < MIN_KMH || rpm < 700) return 0;
        double k = kmh / (rpm / 1000);
        List<Double> l = known();
        for (int i = 0; i < l.size(); i++) if (Math.abs(k - l.get(i)) <= SAME * l.get(i)) return i + 1;
        return 0;
    }

    /** Relações aprendidas, para gravar: "k:n;k:n". */
    public String save() {
        StringBuilder b = new StringBuilder();
        for (Ratio r : ratios) b.append(b.length() == 0 ? "" : ";").append(String.format(Locale.US, "%.3f:%d", r.k, r.n));
        return b.toString();
    }

    public void restore(String s) {
        ratios.clear();
        if (s == null || s.isEmpty()) return;
        try {
            for (String p : s.split(";")) {
                String[] f = p.split(":");
                double k = Double.parseDouble(f[0]);
                int n = Integer.parseInt(f[1]);
                if (k > 0 && k < 100 && n > 0 && ratios.size() < MAX_RATIOS) ratios.add(new Ratio(k, n));
            }
        } catch (RuntimeException bad) { ratios.clear(); }
    }
}
