package br.os308.shell.vehicle;

import android.content.Context;
import android.content.SharedPreferences;

import br.os308.shell.core.RomFeatures;
import br.os308.shell.core.RomInfo;
import br.os308.shell.vehicle.command.RealModeGate;
import br.os308.shell.vehicle.command.VehicleFacts;

import java.util.function.BooleanSupplier;

/** Persiste e compõe o consentimento local para consulta TripInfo em ROM nativeexp. */
public final class TripQueryConsent {
    private static final String CONSENT_PREFS = "308os_raise_trip_query";
    private static final String CONSENT_KEY = "real_consent";

    private TripQueryConsent() {}

    /** Usa as flags de /system e reavalia o consentimento e a identidade a cada decisão. */
    public static RealModeGate.LocalPermission nativeExpTripQueryPermission(Context context, VehicleFacts facts) {
        if (context == null) return RealModeGate.DENIED;
        RomInfo rom = RomInfo.get(context);
        return RealModeGate.nativeExpTripQueryPermission(rom.features, nativeGocPropMatches(rom), consentSupplier(context), facts);
    }

    /** ro.308os.rom é uma ROM nativa GOC e coincide com o rótulo do arquivo de flags. */
    static boolean nativeGocPropMatches(RomInfo rom) {
        return rom != null && rom.features != null && RomFeatures.isNativeGocRom(rom.propRom) && rom.propRom.equals(rom.features.rom);
    }

    /** Registra concessão ou revogação após ação explícita do usuário. */
    public static boolean setNativeExpTripQueryConsent(Context context, boolean granted) {
        return consentPrefs(context).edit().putBoolean(CONSENT_KEY, granted).commit();
    }

    public static RealModeGate.LocalPermission nativeExpTripQueryPermission(RomInfo rom, BooleanSupplier consent,
            VehicleFacts facts) {
        if (rom == null) return RealModeGate.DENIED;
        return RealModeGate.nativeExpTripQueryPermission(rom.features, nativeGocPropMatches(rom), consent, facts);
    }

    private static BooleanSupplier consentSupplier(final Context context) {
        final SharedPreferences prefs = consentPrefs(context);
        return new BooleanSupplier() {
            @Override public boolean getAsBoolean() {
                try {
                    return prefs.getBoolean(CONSENT_KEY, false);
                } catch (ClassCastException e) {
                    return false;
                }
            }
        };
    }

    private static SharedPreferences consentPrefs(Context context) {
        return context.getSharedPreferences(CONSENT_PREFS, Context.MODE_PRIVATE);
    }
}
