package br.os308.shell.media;

import java.util.ArrayList;
import java.util.List;

/**
 * Estado do EQ da central guardado ANTES do primeiro ajuste (ADR-008), para "Restaurar como estava". Sem android.*.
 * Chaves de Settings.System (SettingTableKey.java:11-58 do audioset; escritas em McuAudioManager.saveAudioParamArm,
 * McuAudioManager.java:364-466). Chave ausente (null) é omitida na restauração.
 *
 * Ordem do plano (McuAudioManager.java:369-398): os tipos 0/1/2 forçam mcu_eq=0 e o preset 0 carrega a tabela padrão, então:
 * se o preset salvo é 0 reaplicam-se agudos/médios/graves salvos; se é 1..5 reaplica-se o preset (que recarrega a tabela);
 * depois grave pesado, fader, balanço e loudness.
 */
public final class NwdEqBaseline {
    public static final String K_EQ = "mcu_eq", K_TREBLE = "mcu_treble", K_TENOR = "mcu_tenor", K_BASS = "mcu_bass",
            K_HEAVY = "mcu_heavy_bass", K_FADER = "mcu_fader", K_BALANCE = "mcu_balance", K_LOUDNESS = "mcu_state_equal";
    public static final String K_MAX_TTB = "mcu_max_treble_tenor_bass_volume", K_MAX_BF = "mcu_max_balance_fader",
            K_DSP_MAX_EQ = "dsp_max_eq", K_ARM_IC = "arm_ctrl_ic";
    public static final String[] VALUE_KEYS = {K_EQ, K_TREBLE, K_TENOR, K_BASS, K_HEAVY, K_FADER, K_BALANCE, K_LOUDNESS};

    public Integer eq, treble, tenor, bass, heavy, fader, balance, loudness;

    /** Chave de Settings que reflete o tipo de tx 6 (null se o tipo não é do escopo). */
    public static String keyOfType(int type) {
        switch (type) {
            case 0: return K_TREBLE;
            case 1: return K_TENOR;
            case 2: return K_BASS;
            case 5: return K_EQ;
            case 7: return K_HEAVY;
            case 12: return K_FADER;
            case 13: return K_BALANCE;
            case 17: return K_LOUDNESS;
            default: return null;
        }
    }

    public boolean isEmpty() {
        return eq == null && treble == null && tenor == null && bass == null && heavy == null && fader == null
                && balance == null && loudness == null;
    }

    /** Comandos (ainda sujeitos ao guarda, um a um) que devolvem o EQ ao estado salvo, na ordem correta. */
    public List<NwdMediaGuard.Command> restorePlan() {
        List<NwdMediaGuard.Command> p = new ArrayList<>();
        if (eq != null && eq.intValue() != 0) {
            p.add(NwdMediaGuard.Command.eqSetAudioParam(5, eq.intValue()));
        } else {
            if (treble != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(0, treble.intValue()));
            if (tenor != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(1, tenor.intValue()));
            if (bass != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(2, bass.intValue()));
        }
        if (heavy != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(7, heavy.intValue()));
        if (fader != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(12, fader.intValue()));
        if (balance != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(13, balance.intValue()));
        if (loudness != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(17, loudness.intValue()));
        return p;
    }
}
