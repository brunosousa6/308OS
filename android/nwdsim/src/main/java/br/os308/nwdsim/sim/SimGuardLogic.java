package br.os308.nwdsim.sim;

import java.util.Locale;

/**
 * Trava de segurança PURA (testada na JVM): o simulador só pode funcionar em EMULADOR e nunca na central.
 *
 * Bloqueia se (qualquer um): Build.DEVICE ou ro.product.device contém "k2001" ou "t3"; Build.HARDWARE contém "sun8i".
 * Além disso exige evidência POSITIVA de emulador (hardware ranchu/goldfish, ro.kernel.qemu=1 ou fingerprint "generic"):
 * dispositivo desconhecido também é bloqueado (padrão = recusar).
 * A central real ainda recusaria a instalação por assinatura diferente dos pacotes NWD já instalados (defesa em profundidade;
 * ver docs/testing/NWD_SIMULATOR.md).
 */
public final class SimGuardLogic {
    private SimGuardLogic() {}

    /** Identifica a central pelos marcadores conhecidos (sun8iw11p1 = R40 = "T3"; K2001N = modelo da NWD). */
    public static boolean looksLikeCentral(String device, String productDevice, String hardware) {
        return has(device, "k2001") || has(device, "t3") || has(productDevice, "k2001") || has(productDevice, "t3")
                || has(hardware, "sun8i");
    }

    /** Evidência positiva de emulador do SDK. */
    public static boolean looksLikeEmulator(String hardware, String qemuProp, String fingerprint) {
        return has(hardware, "ranchu") || has(hardware, "goldfish") || "1".equals(qemuProp == null ? null : qemuProp.trim())
                || (fingerprint != null && fingerprint.toLowerCase(Locale.ROOT).startsWith("generic")
                && has(fingerprint, "sdk"));
    }

    /** true = o simulador DEVE recusar-se a funcionar (sem registrar serviço, receiver nem escrever Settings). */
    public static boolean blocked(String device, String productDevice, String hardware, String qemuProp, String fingerprint) {
        if (looksLikeCentral(device, productDevice, hardware)) return true;
        return !looksLikeEmulator(hardware, qemuProp, fingerprint);
    }

    /** Motivo legível do bloqueio (null se liberado). */
    public static String reason(String device, String productDevice, String hardware, String qemuProp, String fingerprint) {
        if (looksLikeCentral(device, productDevice, hardware)) return "dispositivo parece a central NWD (k2001/t3/sun8i)";
        if (!looksLikeEmulator(hardware, qemuProp, fingerprint)) return "dispositivo não é um emulador reconhecido";
        return null;
    }

    private static boolean has(String s, String part) {
        return s != null && s.toLowerCase(Locale.ROOT).contains(part);
    }
}
