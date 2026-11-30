package br.os308.shell.core;

import android.os.Build;

/**
 * Detecta o emulador Android (AVD) para a regra 3 do projeto ("simulado nunca é real"): no emulador, os dados que
 * chegam pelos pacotes "NWD" só podem vir do simulador {@code android/nwdsim}, então o provider NWD marca o snapshot
 * como {@code simulated} e a UI mostra o selo SIMULADO.
 *
 * <p>Usa só {@link Build} (sem reflexão). Na central: HARDWARE = sun8iw11p1, FINGERPRINT = Allwinner/t3_k2001_nwd/…
 * (confirmado em diagnostics/session_20261127_121524_full) → nunca é considerada emulador.
 */
public final class Emulator {
    private Emulator() {}

    private static final boolean IS = detect(Build.HARDWARE, Build.FINGERPRINT, Build.PRODUCT);

    public static boolean is() { return IS; }

    /** Lógica pura (testável na JVM). */
    public static boolean detect(String hardware, String fingerprint, String product) {
        String hw = hardware == null ? "" : hardware;
        String fp = fingerprint == null ? "" : fingerprint;
        String pr = product == null ? "" : product;
        if (hw.startsWith("sun8i") || fp.contains("k2001")) return false;   // a central nunca é emulador
        return hw.equals("ranchu") || hw.equals("goldfish")
                || fp.startsWith("generic") || fp.contains("/sdk_") || pr.startsWith("sdk_") || pr.contains("_sdk");
    }
}
