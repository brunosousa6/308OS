package br.os308.shell.vehicle;

import android.content.Context;
import android.provider.Settings;

/**
 * Produção: estado de chamada HFP da NWD lido de Settings.System "key_bt_state" (3 = chamando, 4 = tocando, 5 = em chamada;
 * a mesma fonte do cartão de mídia "Em chamada" e do {@code btInCall}). Somente leitura, barata, só em thread de fundo.
 * Qualquer falha ou valor ausente = sem chamada.
 */
public final class SettingsCallState implements Obd2VehicleProvider.CallStateSource {
    public static final String KEY = "key_bt_state";
    private final Context app;

    public SettingsCallState(Context ctx) { this.app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx; }

    /** 3/4/5 = em chamada (mesma regra do NwdMediaControl.btInCall). */
    static boolean isCallValue(int v) { return v == 3 || v == 4 || v == 5; }

    @Override public boolean inCall() {
        try {
            return isCallValue(Settings.System.getInt(app.getContentResolver(), KEY));
        } catch (Settings.SettingNotFoundException | RuntimeException ex) {
            return false;
        }
    }
}
