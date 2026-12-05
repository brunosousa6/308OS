package br.os308.shell.screens.audio;

import br.os308.audiodsp.DspConfig;
import br.os308.audiodsp.DspDesign;

/** Curva de forma do EQ (HPF/LPF/bass/gráfico/paramétrico), sem ganho geral nem bypass: é a que casa com os valores dos controles. */
public final class CurveCalc {
    private CurveCalc() { }

    /** Config só com a forma: sem pré-amp, sem pré-amp automática (evita a busca de pico) e sem bypass. */
    public static DspConfig shapeOf(DspConfig c) { return c.toBuilder().setPreampDb(0).setAutoPreamp(false).setBypass(false).build(); }

    /** Preenche {@code out[i]} (dB) em {@code freqs[i]}. Pode alocar (projeto do filtro); chamar fora do onDraw. */
    public static void shape(DspConfig c, double[] freqs, double[] out) {
        DspDesign.of(shapeOf(c), 48000).curveDb(freqs, out);
    }
}
