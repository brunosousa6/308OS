package br.os308.nwdsim;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import br.os308.nwdsim.sim.SimGuardLogic;

/**
 * Trava de segurança do simulador (ver {@link SimGuardLogic}): chamada no PRIMEIRO passo do onCreate de todo serviço e
 * activity. Bloqueado = não registra nada, não escreve Settings, não responde a bind.
 */
public final class SimGuard {
    private SimGuard() {}

    private static Boolean cached;

    public static synchronized boolean blocked(Context ctx) {
        if (cached != null) return cached.booleanValue();
        String why = SimGuardLogic.reason(Build.DEVICE, prop("ro.product.device"), Build.HARDWARE, prop("ro.kernel.qemu"),
                Build.FINGERPRINT);
        if (why != null) Log.e("nwdsim", "BLOQUEADO: " + why + " (device=" + Build.DEVICE + ", hardware=" + Build.HARDWARE + ")");
        cached = Boolean.valueOf(why != null);
        return cached.booleanValue();
    }

    /** SystemProperties.get via reflexão (API oculta); falha = null. */
    private static String prop(String key) {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            return (String) c.getMethod("get", String.class).invoke(null, key);
        } catch (Exception e) {
            return null;
        }
    }
}
