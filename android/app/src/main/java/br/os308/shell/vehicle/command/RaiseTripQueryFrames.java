package br.os308.shell.vehicle.command;

/**
 * Tabela imutável das 3 consultas Raise (ADR-018 §1.2/§1.5; RAISE_ACTIVE_CONTRACT.json). Classe PURA, só do pacote (nenhum
 * byte[] público).
 *
 * <ul>
 *   <li>{@code binderPayload}: o que o Binder da NWD (tx 5, escrita com soma de verificação) RECEBE: 5 bytes
 *       {@code FD 04 8F <id> 00}. A NWD reescreve o ÚLTIMO byte com o checksum; um array de 4 bytes destruiria o id.</li>
 *   <li>{@code wire}: o quadro que sai na UART: {@code FD 04 8F 33 C6 / 34 C7 / 35 C8}. Os valores abaixo são LITERAIS
 *       capturados do carro (raise_logcat.txt 2026-12-06 :16339-16341, confirmado); o checksum NÃO é a fonte da verdade:
 *       é só conferido contra eles no carregamento. Divergência recusa a tabela inteira ({@link #TABLE_OK}).</li>
 * </ul>
 */
final class RaiseTripQueryFrames {
    private RaiseTripQueryFrames() {}

    static final int SIZE = 5;
    static final int FD = 0xFD, LEN = 0x04, KIND = 0x8F, RESERVED = 0x00;

    private static byte[] b(int... v) {
        byte[] o = new byte[v.length];
        for (int i = 0; i < v.length; i++) o[i] = (byte) v[i];
        return o;
    }

    /** Capturado (literal): índice = ordem de {@link RaiseTripQuery#trio()}. */
    private static final byte[][] WIRE = {
            b(0xFD, 0x04, 0x8F, 0x33, 0xC6), b(0xFD, 0x04, 0x8F, 0x34, 0xC7), b(0xFD, 0x04, 0x8F, 0x35, 0xC8)};
    private static final byte[][] BINDER = {
            b(0xFD, 0x04, 0x8F, 0x33, 0x00), b(0xFD, 0x04, 0x8F, 0x34, 0x00), b(0xFD, 0x04, 0x8F, 0x35, 0x00)};

    /** true somente se a tabela confere (formato, ids, último byte reservado e checksum recalculado = literal capturado). */
    static final boolean TABLE_OK = verifyTable(BINDER, WIRE);

    /** Soma dos bytes 1..len-2 (byte baixo) escrita no último byte, como RaiseCanProtocalFD.calCheckSumAndWrite (ADR-018 §1.5). */
    static byte[] nwdRewrite(byte[] five) {
        byte[] o = five.clone();
        int s = 0;
        for (int i = 1; i < o.length - 1; i++) s += o[i] & 0xFF;
        o[o.length - 1] = (byte) s;
        return o;
    }

    static boolean verifyTable(byte[][] binder, byte[][] wire) {
        if (binder == null || wire == null || binder.length != 3 || wire.length != 3) return false;
        RaiseTripQuery[] q = RaiseTripQuery.trio();
        for (int i = 0; i < 3; i++) {
            byte[] p = binder[i], w = wire[i];
            if (p == null || w == null || p.length != SIZE || w.length != SIZE) return false;
            if ((p[0] & 0xFF) != FD || (p[1] & 0xFF) != LEN || (p[2] & 0xFF) != KIND) return false;
            if ((p[3] & 0xFF) != q[i].type() || (p[4] & 0xFF) != RESERVED) return false;
            if (!java.util.Arrays.equals(nwdRewrite(p), w)) return false;
        }
        return true;
    }

    private static void require() {
        if (!TABLE_OK) throw new IllegalStateException("tabela de consultas Raise inválida: recusa total");
    }

    /** Cópia dos 5 bytes que o Binder tx 5 recebe. */
    static byte[] binderPayload(RaiseTripQuery q) {
        require();
        return BINDER[q.ordinal()].clone();
    }

    /** Cópia do quadro esperado na UART (literal capturado). */
    static byte[] wire(RaiseTripQuery q) {
        require();
        return WIRE[q.ordinal()].clone();
    }

    static String hex(byte[] v) {
        StringBuilder s = new StringBuilder();
        for (byte x : v) s.append(String.format(java.util.Locale.ROOT, "%02X", x & 0xFF));
        return s.toString();
    }

    static String binderHex(RaiseTripQuery q) { return hex(binderPayload(q)); }

    static String wireHex(RaiseTripQuery q) { return hex(wire(q)); }
}
