package br.os308.shell.audio;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Presets do 308 Audio definidos em 10 bandas de referência (31 Hz … 16 kHz, em dB) e reamostrados
 * para as bandas que o Equalizer do dispositivo oferecer. Java puro (testável na JVM).
 */
public final class EqPresets {
    public static final int[] REF_HZ = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    public static final Map<String, float[]> PRESETS = new LinkedHashMap<>();

    static {
        PRESETS.put("Plano", new float[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        PRESETS.put("Graves+", new float[]{6, 5, 4, 2, 0, 0, 0, 0, 0, 0});
        PRESETS.put("Rock", new float[]{4, 3, 2, 0, -1, -1, 1, 2, 3, 3});
        PRESETS.put("Pop", new float[]{-1, 0, 1, 2, 3, 2, 1, 0, -1, -1});
        PRESETS.put("Jazz", new float[]{3, 2, 1, 1, -1, -1, 0, 1, 2, 3});
        PRESETS.put("Voz", new float[]{-2, -2, -1, 1, 3, 4, 3, 1, 0, -1});
        PRESETS.put("Estrada", new float[]{3, 3, 2, 0, 0, 1, 2, 2, 1, 0});   // compensa ruído de rolagem em graves
    }

    private EqPresets() {}

    /** Interpola (log-frequência) o preset para uma frequência central em Hz. */
    public static float gainAt(float[] preset, float hz) {
        if (hz <= REF_HZ[0]) return preset[0];
        if (hz >= REF_HZ[REF_HZ.length - 1]) return preset[preset.length - 1];
        double lh = Math.log(hz);
        for (int i = 0; i < REF_HZ.length - 1; i++) {
            double a = Math.log(REF_HZ[i]), b = Math.log(REF_HZ[i + 1]);
            if (lh >= a && lh <= b) {
                double t = (lh - a) / (b - a);
                return (float) (preset[i] + t * (preset[i + 1] - preset[i]));
            }
        }
        return 0;
    }

    /** Converte para milibels limitados à faixa do dispositivo. */
    public static short[] toDeviceLevels(float[] preset, int[] centerMilliHz, short minMb, short maxMb) {
        short[] out = new short[centerMilliHz.length];
        for (int i = 0; i < out.length; i++) {
            int mb = Math.round(gainAt(preset, centerMilliHz[i] / 1000f) * 100);
            out[i] = (short) Math.max(minMb, Math.min(maxMb, mb));
        }
        return out;
    }

    /** Balance/fader: -10..+10 → ganhos relativos (0..1) dos 4 canais FL, FR, RL, RR. */
    public static float[] speakerGains(int balance, int fader) {
        float b = Math.max(-10, Math.min(10, balance)) / 10f;   // + = direita
        float f = Math.max(-10, Math.min(10, fader)) / 10f;     // + = frente
        float left = b > 0 ? 1 - b : 1, right = b < 0 ? 1 + b : 1;
        float front = f < 0 ? 1 + f : 1, rear = f > 0 ? 1 - f : 1;
        return new float[]{left * front, right * front, left * rear, right * rear};
    }
}
