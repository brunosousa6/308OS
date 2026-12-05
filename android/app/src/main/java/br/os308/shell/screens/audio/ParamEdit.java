package br.os308.shell.screens.audio;

import br.os308.audiodsp.DspConfig;

/** Edição imutável das bandas paramétricas (a DspConfig é imutável): trocar, adicionar e remover. Pura (testada em JVM). */
public final class ParamEdit {
    private ParamEdit() { }

    public static final String CUSTOM = "Personalizado";
    /** Frequências sugeridas para novas bandas, na ordem de preferência. */
    private static final double[] SUGGEST = {1000, 250, 4000, 125, 8000, 500, 2000, 63};

    private static DspConfig.Builder copyWithout(DspConfig c, int skip, int replace, double f, double g, double q) {
        DspConfig.Builder b = c.toBuilder().clearParametric().setName(CUSTOM);
        for (int i = 0; i < c.parametricCount(); i++) {
            if (i == skip) continue;
            if (i == replace) b.addParametric(f, g, q);
            else b.addParametric(c.parametricFreq(i), c.parametricGainDb(i), c.parametricQ(i));
        }
        return b;
    }

    public static DspConfig set(DspConfig c, int i, double f, double g, double q) {
        if (i < 0 || i >= c.parametricCount()) return c;
        return copyWithout(c, -1, i, f, g, q).build();
    }

    public static DspConfig remove(DspConfig c, int i) {
        if (i < 0 || i >= c.parametricCount()) return c;
        return copyWithout(c, i, -1, 0, 0, 0).build();
    }

    /** Adiciona uma banda (+3 dB, Q 1,0) numa frequência ainda livre; sem efeito com 8 bandas. */
    public static DspConfig add(DspConfig c) {
        if (c.parametricCount() >= DspConfig.MAX_PARAMETRIC) return c;
        double f = SUGGEST[SUGGEST.length - 1];
        for (double cand : SUGGEST) {
            boolean free = true;
            for (int i = 0; i < c.parametricCount(); i++) {
                double r = c.parametricFreq(i) / cand;
                if (r > 0.9 && r < 1.1) { free = false; break; }
            }
            if (free) { f = cand; break; }
        }
        return copyWithout(c, -1, -1, 0, 0, 0).addParametric(f, 3.0, 1.0).build();
    }
}
