package br.os308.nwdsim.sim;

/**
 * Tabelas de contrato com o Shell (cópias, conferidas nos testes JVM contra as classes do Shell): chaves de
 * Settings.System, mapa tipo-de-EQ -> chave e faixas SINTÉTICAS.
 */
public final class SimMaps {
    private SimMaps() {}

    public static final String K_SOURCE = "mcu_current_source", K_MCU_STATE = "mcu_state", K_BACKCAR = "mcu_backcar_state",
            K_NO_SOURCE = "mcu_no_source_device_state", K_DOOR_NOTICE = "can_door_show_state", K_BT_STATE = "key_bt_state",
            K_BT_A2DP = "key_bt_a2dp_state", K_ARM_IC = "arm_ctrl_ic", K_MAX_TTB = "mcu_max_treble_tenor_bass_volume",
            K_MAX_BF = "mcu_max_balance_fader", K_DSP_MAX_EQ = "dsp_max_eq";

    /** Chave que reflete o tipo de tx 6 do SettingFeature (espelho de NwdEqBaseline.keyOfType); null = fora do escopo. */
    public static String eqKeyOfType(int type) {
        switch (type) {
            case 0: return "mcu_treble";
            case 1: return "mcu_tenor";
            case 2: return "mcu_bass";
            case 5: return "mcu_eq";
            case 7: return "mcu_heavy_bass";
            case 12: return "mcu_fader";
            case 13: return "mcu_balance";
            case 17: return "mcu_state_equal";
            default: return null;
        }
    }

    /** Faixa máxima SINTÉTICA do tipo (0..max), como o Shell a lê de mcu_max_*; -1 = sem faixa. */
    public static int eqMax(int type) {
        switch (type) {
            case 0: case 1: case 2: case 7: case 12: case 13: return 14;
            case 5: return 5;
            case 17: return 1;
            default: return -1;
        }
    }

    /** Valores iniciais SINTÉTICOS de Settings.System (chave, valor), escritos pelo hub ao iniciar. */
    public static String[][] seeds() {
        return new String[][] {
            {K_MCU_STATE, "1"}, {K_SOURCE, "0"}, {K_BACKCAR, "0"}, {K_NO_SOURCE, "0"}, {K_DOOR_NOTICE, "0"},
            {K_BT_STATE, "0"}, {K_BT_A2DP, "2"}, {K_ARM_IC, "1"},
            {K_MAX_TTB, "14"}, {K_MAX_BF, "14"}, {K_DSP_MAX_EQ, "14"},
            {"mcu_eq", "0"}, {"mcu_treble", "7"}, {"mcu_tenor", "7"}, {"mcu_bass", "7"}, {"mcu_heavy_bass", "0"},
            {"mcu_fader", "7"}, {"mcu_balance", "7"}, {"mcu_state_equal", "0"},
        };
    }

    /** Todas as chaves que o simulador escreve (para o roteiro de limpeza do AVD). */
    public static String[] allKeys() {
        String[][] s = seeds();
        String[] k = new String[s.length];
        for (int i = 0; i < s.length; i++) k[i] = s[i][0];
        return k;
    }
}
