package br.os308.nwdsim;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/**
 * Settings.System do emulador: o Shell lê estas chaves (mcu_*, key_bt_*, arm_ctrl_ic ...). Só o HUB (app CAN) escreve; os
 * outros simuladores pedem por {@link SimBus}. Sem permissão WRITE_SETTINGS a escrita falha e o motivo vai para o log.
 */
public final class SettingsBridge {
    private SettingsBridge() {}

    private static volatile boolean warned;

    /** Escreve (no hub) ou encaminha ao hub (nos demais simuladores). */
    public static void put(Context ctx, boolean isHub, String key, String value) {
        if (!isHub) {
            SimBus.toHub(ctx.getApplicationContext(), new Intent().putExtra(SimBus.X_CMD, "put").putExtra(SimBus.X_KEY, key)
                    .putExtra(SimBus.X_VALUE, value));
            return;
        }
        try {
            if (!Settings.System.putString(ctx.getContentResolver(), key, value)) {
                SimLog.post(ctx, SimLog.WARN, "settings", "putString recusado: " + key + "=" + value);
            }
        } catch (RuntimeException e) {
            if (!warned) {
                warned = true;
                SimLog.post(ctx, SimLog.WARN, "settings", "sem escrita em Settings.System (" + e.getClass().getSimpleName()
                        + "). Alternativa: adb -s emulator-5554 shell settings put system " + key + " " + value);
            }
        }
    }

    public static String get(Context ctx, String key) {
        try {
            return Settings.System.getString(ctx.getContentResolver(), key);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static int getInt(Context ctx, String key, int def) {
        String s = get(ctx, key);
        if (s == null) return def;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
