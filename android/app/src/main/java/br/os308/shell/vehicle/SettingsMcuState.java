package br.os308.shell.vehicle;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;

/** Produção: lê Settings.System "mcu_state" (leitura barata, sem escrita). Qualquer falha vira "desconhecido". */
public final class SettingsMcuState implements McuStateSource {
    public static final String KEY = "mcu_state";
    private final Context app;

    public SettingsMcuState(Context ctx) { this.app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx; }

    @Override public Integer mcuState() {
        try {
            return Settings.System.getInt(app.getContentResolver(), KEY);
        } catch (Settings.SettingNotFoundException | RuntimeException ex) {
            return null;
        }
    }

    @Override public long uptimeMs() { return SystemClock.elapsedRealtime(); }
}
