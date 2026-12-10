package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Estado que a NWD publica em Settings.System (volume, mudo, fonte, ré, ACC, chamada), só para exibição no diagnóstico.
 * Contrato e evidência: docs/research/NWD_AUDIO_KEYS_CONTRACT.md §3 e §5. Nada aqui comanda a NWD: volume e mudo dela terminam em
 * escrita no MCU e ficam fora do 308 OS.
 *
 * <p>Nenhuma chave lida traz número, nome de contato ou endereço. Chave ausente = "sem dado", nunca zero.
 */
public final class NwdSystemState {
    /** Leitura crua de uma chave (null = ausente/ilegível). */
    public interface Source { String get(String key); }

    static final String VOLUME = "mcu_system_volume", BT_VOLUME = "mcu_bt_volume", MUTE = "mcu_mute_state", SOURCE = "mcu_current_source",
            REVERSE = "mcu_backcar_state", MCU = "mcu_state", CALL = "key_bt_state", ARM_CTRL = "arm_ctrl_ic", ARM_DSP = "arm_ctrl_dsp";
    /** Faixa aceita pela própria NWD; fora dela o valor não é mostrado como volume. */
    static final int VOLUME_MAX = 40;

    private NwdSystemState() { }

    static Integer num(String v) {
        if (v == null) return null;
        try {
            return Integer.valueOf(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String volume(Integer v) {
        if (v == null) return "sem dado";
        return v < 0 || v > VOLUME_MAX ? "valor fora da faixa (" + v + ")" : v + " de " + VOLUME_MAX;
    }

    static String mute(Integer v) { return v == null ? "sem dado" : v == 0 ? "não" : v == 1 ? "sim" : "valor desconhecido (" + v + ")"; }

    /** O valor é um byte com sinal guardado como inteiro. 0 cobre todo o lado Android (AA, música local e música Bluetooth). */
    static String source(Integer v) {
        if (v == null) return "sem dado";
        switch (v) {
            case 0: return "Android (AA, player ou Bluetooth)";
            case 4: return "Rádio";
            case 5: return "TV";
            case 7: return "AUX";
            case 8: return "DVR";
            case -128: return "Música NWD";
            case -127: return "Vídeo NWD";
            case -125: return "Bluetooth NWD";
            case -48: return "primeiro boot";
            case -1: return "outra";
            default: return "código " + v;
        }
    }

    static String mcu(Integer v) {
        if (v == null) return "sem dado";
        switch (v) {
            case 0: return "espera (ACC desligado)";
            case 1: return "ativo";
            case 2: return "standby (provável; nunca visto em campo)";
            case 3: return "entrando em sono (nunca visto em campo)";
            default: return "código " + v;
        }
    }

    static String call(Integer v) {
        if (v == null) return "sem dado";
        return v >= 3 && v <= 5 ? "em chamada" : v >= 0 && v <= 2 ? "sem chamada" : "código " + v;
    }

    private static String flag(Integer v, String on, String off) {
        return v == null ? "sem dado" : v == 1 ? on : v == 0 ? off : String.format(Locale.ROOT, "código %d", v);
    }

    public static String text(Source s) {
        return "Volume: " + volume(num(s.get(VOLUME))) + " · Bluetooth: " + volume(num(s.get(BT_VOLUME))) + "\n"
                + "Mudo: " + mute(num(s.get(MUTE))) + "\n"
                + "Fonte: " + source(num(s.get(SOURCE))) + "\n"
                + "Ré: " + flag(num(s.get(REVERSE)), "engatada", "não") + " · Chamada: " + call(num(s.get(CALL))) + "\n"
                + "Energia (MCU): " + mcu(num(s.get(MCU))) + "\n"
                + "Ajuste de som pela NWD: " + flag(num(s.get(ARM_CTRL)), "disponível", "indisponível")
                + " · chip DSP dedicado: " + flag(num(s.get(ARM_DSP)), "presente", "ausente") + "\n"
                + "O volume mostrado não reflete a redução feita em ré nem o mudo temporário da navegação.";
    }
}
