package br.os308.shell.vehicle;

/**
 * Estado da chamada HFP da NWD, lido de {@code Settings.System key_bt_state}. A escrita é da própria NWD
 * ({@code SettingTableKey.writeDataToTable} = {@code Settings.System.putInt}, HFPManager.java:475; a NWD também observa a chave
 * com ContentObserver, HFPManager.java:191), então um ContentObserver nosso é notificado (CONFIRMADO por código).
 *
 * <p>Mapeamento do valor bruto (grau):
 * <ul>
 *   <li>0 = IDLE: CONFIRMADO (observado em campo; o HFPManager grava 0 ao iniciar, HFPManager.java:187);</li>
 *   <li>1, 2 = IDLE: PROVÁVEL (observados em campo 2026-12-06, mas só o código os trata como "sem chamada":
 *       {@code hfpState <= 2}, A2DPManager.java:143-148);</li>
 *   <li>3 = RINGING (chamada entrando), 4 = DIALING (chamada saindo), 5 = ACTIVE (em chamada): PROVÁVEIS, só por código
 *       (BtBroadcastReceiver.java:487-519; AtPoundBC03Feature.java:219-221); nenhuma chamada foi observada em campo;</li>
 *   <li>qualquer outro valor, ausência da chave ou falha de leitura = UNKNOWN (não verificado).</li>
 * </ul>
 */
public enum CallState {
    IDLE, RINGING, DIALING, ACTIVE, UNKNOWN;

    /** Valor bruto de {@code key_bt_state}; {@code null} = chave ausente ou leitura falhou. */
    public static CallState fromRaw(Integer raw) {
        if (raw == null) return UNKNOWN;
        switch (raw) {
            case 0: case 1: case 2: return IDLE;
            case 3: return RINGING;
            case 4: return DIALING;
            case 5: return ACTIVE;
            default: return UNKNOWN;
        }
    }

    /** RINGING, DIALING ou ACTIVE: há chamada (o OBD precisa soltar o SPP). */
    public boolean isCall() { return this == RINGING || this == DIALING || this == ACTIVE; }
}
