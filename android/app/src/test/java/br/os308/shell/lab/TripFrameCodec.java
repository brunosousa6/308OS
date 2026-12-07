package br.os308.shell.lab;

/**
 * PoC A6b (SOMENTE TESTE). Quadro de entrada = quadro FINAL de 5 bytes {@code FD 04 8F q ck} com ck já correto. Checksum = soma dos
 * bytes [1..len-2] em byte (como {@code calCheckSumAndWrite} do APK: P2_15 §7.2). Auto-verificação no carregamento: divergência
 * entre o ck declarado e o calculado desabilita o codificador por completo.
 */
public final class TripFrameCodec {
    private TripFrameCodec() {}

    static final boolean SELF_CHECK_OK;

    static {
        boolean ok = true;
        for (TripQueryKind k : TripQueryKind.values()) ok &= checksum(build(k)) == k.ck;
        SELF_CHECK_OK = ok;
    }

    private static byte[] build(TripQueryKind k) {
        return new byte[]{(byte) 0xFD, 0x04, (byte) 0x8F, (byte) k.wire, (byte) k.ck};
    }

    public static int checksum(byte[] frame) {
        int s = 0;
        for (int i = 1; i <= frame.length - 2; i++) s += frame[i];
        return s & 0xFF;
    }

    /** Quadro final de 5 bytes. Lança se a auto-verificação falhou (recusa total). */
    public static byte[] entry(TripQueryKind k) {
        if (!SELF_CHECK_OK) throw new IllegalStateException("auto-verificacao do checksum falhou");
        return build(k);
    }

    /** Modelo do transformador nativo: sobrescreve o ÚLTIMO byte com o checksum dos anteriores. */
    public static byte[] nativeOverwrite(byte[] in) {
        byte[] out = in.clone();
        out[out.length - 1] = (byte) checksum(out);
        return out;
    }
}
