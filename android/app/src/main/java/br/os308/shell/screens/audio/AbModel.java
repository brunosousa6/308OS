package br.os308.shell.screens.audio;

import br.os308.audiodsp.DspConfig;
import br.os308.audiodsp.DspDesign;

/** Comparação A/B (DSP ligado = B, bypass = A): troca só o flag bypass e avisa da mudança de nível (pré-amp automática). */
public final class AbModel {
    private AbModel() { }

    /** Mesma config com o bypass invertido (nada mais muda). */
    public static DspConfig toggle(DspConfig c) { return c.toBuilder().setBypass(!c.bypass()).build(); }

    public static String buttonText(boolean bypass) { return bypass ? "DSP DESLIGADO (A)" : "DSP LIGADO (B)"; }

    /** Ganho total (dB) que a cadeia aplica antes do EQ: pré-amp do usuário + automática. Projeta o filtro: chamar fora da main. */
    public static double totalGainDb(DspConfig c) { return DspDesign.of(c, 48000).totalGainDb(); }

    /** Texto do aviso de nível para a comparação A/B. */
    public static String levelNote(boolean bypass, double totalGainDb) {
        if (Math.abs(totalGainDb) < 0.3) return "A/B: nível parecido nos dois estados";
        String g = StudioMath.db(totalGainDb);
        return bypass ? "A/B: ao ligar o DSP o nível muda " + g + " (pré-amp automática)"
                      : "A/B: o DSP muda o nível em " + g + " (pré-amp automática)";
    }

    /** Aproximação do ganho total a partir da curva já amostrada (sem projetar o filtro): pré-amp + (auto ? -pico positivo : 0). */
    public static double approxTotalGainDb(DspConfig c, double[] shapeDb) {
        double peak = 0;
        if (c.autoPreamp()) for (double v : shapeDb) if (v > peak) peak = v;
        double t = c.preampDb() - peak;
        return Math.max(-36.0, Math.min(DspConfig.PREAMP_MAX_DB, t));
    }
}
