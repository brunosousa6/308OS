package br.os308.shell.core;

import java.util.Locale;

/**
 * Endereço Bluetooth em forma canônica (puro). A pilha GOC da NWD usa 12 dígitos hexadecimais SEM separador
 * ("02A135000DC5": AtPoundProtocalUtil lê substring(0, 12) e conecta com "MI" + endereço; confirmado no jadx e no log
 * `connect_spp <endereço>` de 2026-12-01; o endereço deste texto é sintético). O Android devolve "02:A1:35:00:0D:C5". Toda comparação e todo envio à
 * NWD passam por {@link #canonical}.
 */
public final class BtAddr {
    private BtAddr() { }

    /** 12 hexadecimais maiúsculos, sem separador; null se não for um endereço válido. */
    public static String canonical(String s) {
        if (s == null) return null;
        String h = s.replaceAll("[:\\-\\s]", "").toUpperCase(Locale.ROOT);
        return h.matches("[0-9A-F]{12}") ? h : null;
    }

    /** "02:A1:35:00:0D:C5" (só para exibir); null se inválido. */
    public static String colon(String s) {
        String c = canonical(s);
        if (c == null) return null;
        StringBuilder b = new StringBuilder(17);
        for (int i = 0; i < 12; i += 2) { if (i > 0) b.append(':'); b.append(c, i, i + 2); }
        return b.toString();
    }

    public static boolean same(String a, String b) {
        String x = canonical(a);
        return x != null && x.equals(canonical(b));
    }
}
