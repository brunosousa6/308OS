package br.os308.shell.vehicle;

import android.content.Context;
import android.provider.Settings;

/**
 * Produção: estado de chamada HFP da NWD lido de Settings.System "key_bt_state" (mapeamento e graus em {@link CallState}:
 * 3 = entrando, 4 = saindo, 5 = em chamada, prováveis por código; a mesma fonte do cartão de mídia "Em chamada" e do
 * {@code btInCall}). Somente leitura, barata, só em thread de fundo. Chave ausente ou falha de leitura = UNKNOWN (a política
 * conservadora/permissiva é do {@link CallGuard}, não daqui).
 */
public final class SettingsCallState implements Obd2VehicleProvider.CallStateSource {
    public static final String KEY = "key_bt_state";
    private final Context app;

    public SettingsCallState(Context ctx) { this.app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx; }

    /** 3/4/5 = em chamada (mesma regra do NwdMediaControl.btInCall). */
    static boolean isCallValue(int v) { return CallState.fromRaw(v).isCall(); }

    /** Valor bruto de key_bt_state; null = ausente ou leitura falhou. */
    Integer readRaw() {
        try {
            return Settings.System.getInt(app.getContentResolver(), KEY);
        } catch (Settings.SettingNotFoundException | RuntimeException ex) {
            return null;
        }
    }

    @Override public CallState callState() { return CallState.fromRaw(readRaw()); }

    @Override public boolean inCall() { return callState().isCall(); }
}
