package br.os308.shell.vehicle.command;

import android.content.Context;
import android.content.SharedPreferences;

import br.os308.shell.core.RomFeatures;
import br.os308.shell.core.RomInfo;

/**
 * Modo real desligado por padrão. A exceção para consultas TripInfo exige ROM nativeexp, consentimento local e identidade NWD.
 */
public final class RealModeGate {
    private RealModeGate() {}

    /** Flag geral de build. A exceção nativeexp é avaliada em separado. */
    public static final boolean BUILD_ALLOWS_REAL = false;

    private static final String CONSENT_PREFS = "308os_raise_trip_query";
    private static final String CONSENT_KEY = "real_consent";

    /** Permissão local explícita (ex.: chave guardada nas preferências por ação confirmada do usuário). Padrão: negada. */
    public interface LocalPermission {
        boolean explicitlyGranted();
    }

    public static final LocalPermission DENIED = new LocalPermission() {
        @Override public boolean explicitlyGranted() { return false; }
    };

    /**
     * Permissão local da consulta TripInfo: concedida só se a ROM declara {@code raise_trip_query = "pilot"} E o usuário consentiu.
     * Reavaliada a cada pergunta (revogar o consentimento fecha na hora). Sem arquivo da ROM: negada.
     */
    public static LocalPermission tripQueryPermission(final RomFeatures rom, final LocalPermission user) {
        final boolean romAllows = rom != null && "pilot".equals(rom.value(RomFeatures.Feature.RAISE_TRIP_QUERY));
        return new LocalPermission() {
            @Override public boolean explicitlyGranted() { return romAllows && user != null && user.explicitlyGranted(); }
        };
    }

    /** Usa as flags de /system e reavalia o consentimento e a identidade a cada decisão. */
    public static LocalPermission nativeExpTripQueryPermission(Context context, VehicleFacts facts) {
        if (context == null) return DENIED;
        RomInfo rom = RomInfo.get(context);
        return nativeExpTripQueryPermission(rom.features, rom.propRom, consentPrefs(context), facts);
    }

    /** Registra concessão ou revogação após ação explícita do usuário. */
    public static boolean setNativeExpTripQueryConsent(Context context, boolean granted) {
        return consentPrefs(context).edit().putBoolean(CONSENT_KEY, granted).commit();
    }

    private static SharedPreferences consentPrefs(Context context) {
        return context.getSharedPreferences(CONSENT_PREFS, Context.MODE_PRIVATE);
    }

    static LocalPermission nativeExpTripQueryPermission(RomFeatures rom, String propRom, SharedPreferences prefs, VehicleFacts facts) {
        if (rom == null || !rom.enabled(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL) || rom.mismatch(propRom) != null
                || prefs == null || facts == null) return DENIED;
        return new NativeExpTripQueryPermission(prefs, facts);
    }

    private static final class NativeExpTripQueryPermission implements LocalPermission {
        private final SharedPreferences prefs;
        private final VehicleFacts facts;

        NativeExpTripQueryPermission(SharedPreferences prefs, VehicleFacts facts) {
            this.prefs = prefs;
            this.facts = facts;
        }

        @Override public boolean explicitlyGranted() {
            try {
                return prefs.getBoolean(CONSENT_KEY, false) && facts.nwdApkIdentityVerified() == Tri.TRUE;
            } catch (ClassCastException e) {
                return false;
            }
        }
    }

    static boolean open(boolean buildFlag, LocalPermission p) {
        return (buildFlag || p instanceof NativeExpTripQueryPermission) && p != null && p.explicitlyGranted();
    }
}
