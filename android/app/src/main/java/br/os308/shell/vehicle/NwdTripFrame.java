package br.os308.shell.vehicle;

/**
 * Quadros de viagem da caixa CAN Raise (peugeot_3008), decodificados como a própria NWD faz
 * (CanProtocalUtil.responseTripInfo, RaiseCanProtocal2E): 2E tipo tamanho dados checksum, big-endian.
 * <ul>
 *   <li>0x33: consumo instantâneo /10, autonomia, distância;</li>
 *   <li>0x34 / 0x35: Trip A / B: consumo médio /10, velocidade média, distância.</li>
 * </ul>
 * A UNIDADE do consumo não está no quadro: conferir com o painel antes de exibir. Leitura pura, sem escrita na caixa.
 * Ainda não ligado à Vehicle API: falta confirmar em campo que a caixa envia estes quadros.
 */
public final class NwdTripFrame {
    public static final int INSTANT = 0x33, TRIP_A = 0x34, TRIP_B = 0x35;
    private static final String MARK = "distribution--";
    private static final int PAYLOAD = 6;

    public final int type;
    /** Consumo (unidade a confirmar), null se inválido pela regra da NWD. */
    public final Float oil;
    /** 0x33: autonomia; 0x34/0x35: velocidade média. */
    public final Float second;
    /** Distância. */
    public final Float third;

    private NwdTripFrame(int type, Float oil, Float second, Float third) {
        this.type = type;
        this.oil = oil;
        this.second = second;
        this.third = third;
    }

    private static Float upTo(float v, float max) { return v > max ? null : Float.valueOf(v); }

    /** Linha do logcat da NWD (CanLog.print em DataHandler.distribution); null se não for um quadro de viagem íntegro. */
    public static NwdTripFrame fromLog(String line) {
        if (line == null) return null;
        int m = line.indexOf(MARK), at = m < 0 ? -1 : line.indexOf("------", m);
        if (at < 0 || !line.contains("DataHandler.java")) return null;
        return parse(line.substring(at + 6).trim());
    }

    static NwdTripFrame parse(String hex) {
        int n = hex.length() / 2;
        if (hex.length() != (PAYLOAD + 4) * 2) return null;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16), lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            b[i] = hi << 4 | lo;
        }
        if (b[0] != 0x2E || b[1] < INSTANT || b[1] > TRIP_B || b[2] != PAYLOAD) return null;
        int sum = 0;
        for (int i = 1; i < n - 1; i++) sum += b[i];
        if (((sum & 255) ^ 255) != b[n - 1]) return null;
        boolean inst = b[1] == INSTANT;
        return new NwdTripFrame(b[1], upTo((b[3] << 8 | b[4]) / 10f, 300f),
                upTo(b[5] << 8 | b[6], inst ? 2000f : 250f), upTo(b[7] << 8 | b[8], inst ? 6000f : 9999f));
    }
}
