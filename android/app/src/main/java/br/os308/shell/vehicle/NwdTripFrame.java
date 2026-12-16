package br.os308.shell.vehicle;

/**
 * Quadros de viagem da caixa CAN Raise (peugeot_3008), decodificados como a própria NWD faz
 * (CanProtocalUtil.responseTripInfo, RaiseCanProtocal2E): 2E tipo tamanho dados checksum, big-endian.
 * <ul>
 *   <li>0x33 FD com len 0x0E: consumo instantâneo (bytes 3–4, décimos de L/100 km),
 *       autonomia (bytes 5–6, km); o restante do payload é desconhecido;</li>
 *   <li>0x34 / 0x35: Trip A / B: consumo médio /10, velocidade média, distância.</li>
 * </ul>
 * A UNIDADE do consumo não está no quadro: conferir com o painel antes de exibir. Leitura pura, sem escrita na caixa.
 * Formato FD (confirmado em campo 2026-12-06): FD len tipo payload checksum; consumo bruto = L/100 km x 10 (km/L = 1000/bruto).
 */
public final class NwdTripFrame {
    public static final int INSTANT = 0x33, TRIP_A = 0x34, TRIP_B = 0x35;
    private static final String MARK = "distribution--";
    private static final int PAYLOAD = 6;

    /** Fonte exibida ao usuário para os quadros FD (computador de bordo original do carro). */
    public static final String SOURCE = "Carro (original)";

    public final int type;
    /** true = formato FD confirmado em campo (2026-12-06): oil em L/100 km (bruto/10), unidade conhecida; false = formato 2E antigo (unidade a confirmar). */
    public final boolean fd;
    /** Quadro em hexadecimal (maiúsculas), para persistir/restaurar. */
    public final String hex;
    /** FD: checksum conferiu (soma dos bytes len..payload, byte baixo). Sempre true no 2E (rejeitado se falhar). */
    public final boolean checksumOk;
    /** Consumo: 2E = unidade a confirmar; FD = L/100 km (bruto/10). null se inválido (0, 0xFFFF). */
    public final Float oil;
    /** 0x33: autonomia; 0x34/0x35: velocidade média. */
    public final Float second;
    /** Distância nos layouts legados e no Trip A/B. Desconhecido no 0x33 FD com len 0x0E. */
    public final Float third;
    /** Consumo instantâneo do 0x33 FD em L/100 km, nulo quando indisponível. */
    public final Double instantaneousLPer100;
    /** Autonomia do 0x33 FD em km, nula quando indisponível. */
    public final Integer rangeKm;

    private NwdTripFrame(int type, Float oil, Float second, Float third, boolean fd, String hex,
                         Double instantaneousLPer100, Integer rangeKm) {
        this.type = type;
        this.fd = fd;
        this.hex = hex;
        this.checksumOk = true;
        this.oil = oil;
        this.second = second;
        this.third = third;
        this.instantaneousLPer100 = instantaneousLPer100;
        this.rangeKm = rangeKm;
    }

    /** Grau de confiança da variável {@code slot} (0 = consumo, 1 = autonomia/velocidade média, 2 = distância) deste quadro. */
    public RaiseConfidence.Grade grade(int slot) { return RaiseConfidence.grade(RaiseConfidence.fieldOf(type, slot), fd); }

    /** Valores de painel distintos que sustentam {@link #grade(int)}. */
    public int samples(int slot) { return RaiseConfidence.samples(RaiseConfidence.fieldOf(type, slot), fd); }

    private static Float upTo(float v, float max) { return v > max ? null : Float.valueOf(v); }

    /**
     * Linha do logcat (-v brief ou time). Formato FD (campo): {@code ...SourceFile--distribution--1------FD<len><tipo><payload><ck>};
     * formato 2E antigo só com "DataHandler.java" na linha. null se não for um quadro de viagem íntegro.
     */
    public static NwdTripFrame fromLog(String line) {
        if (line == null) return null;
        int m = line.indexOf(MARK), at = m < 0 ? -1 : line.indexOf("------", m);
        if (at < 0) return null;
        String hex = line.substring(at + 6).trim();
        if (hex.regionMatches(true, 0, "FD", 0, 2)) return parse(hex);
        return line.contains("DataHandler.java") ? parse(hex) : null;
    }

    private static int[] bytes(String hex) {
        if ((hex.length() & 1) != 0) return null;
        int n = hex.length() / 2;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16), lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            b[i] = hi << 4 | lo;
        }
        return b;
    }

    private static int u16(int[] b, int off) { return b[off] << 8 | b[off + 1]; }

    private static Float validKm(int v, int max) { return v == 0xFFFF || v == 0x1999 || v > max ? null : Float.valueOf(v); }

    /** Por que um quadro foi recusado (diagnóstico da ponte passiva; {@link #parse} devolve null em todos os casos). */
    public enum Reject { NONE, MALFORMED, NOT_FD, LENGTH, TYPE, CHECKSUM }

    /**
     * Classifica o quadro FD em hexadecimal sem decodificá-lo: NONE = íntegro; MALFORMED = não é hexadecimal/curto; NOT_FD = não começa
     * por FD (o formato 2E antigo segue só em {@link #parse}); LENGTH = truncado ou com sobra (len != bytes após o FD, ou menos que
     * tipo+6+soma); TYPE = fora de 0x33..0x35; CHECKSUM = soma errada. Mesma regra de {@link #parseFd} (teste de paridade).
     */
    public static Reject reject(String hex) {
        if (hex == null) return Reject.MALFORMED;
        int[] b = bytes(hex);
        if (b == null || b.length < 4) return Reject.MALFORMED;
        if (b[0] != 0xFD) return Reject.NOT_FD;
        if (b[1] != b.length - 1 || b.length < 4 + PAYLOAD) return Reject.LENGTH;
        if (b[2] < INSTANT || b[2] > TRIP_B) return Reject.TYPE;
        int sum = 0;
        for (int i = 1; i < b.length - 1; i++) sum += b[i];
        return (sum & 255) == b[b.length - 1] ? Reject.NONE : Reject.CHECKSUM;
    }

    /** Decodifica o quadro em hexadecimal (FD confirmado; 2E experimental); null se recusado (ver {@link #reject}). */
    public static NwdTripFrame parse(String hex) {
        if (hex == null) return null;
        int[] b = bytes(hex);
        if (b == null || b.length < 4) return null;
        String up = hex.toUpperCase(java.util.Locale.ROOT);
        if (b[0] == 0xFD) return parseFd(b, up);
        return parse2e(b, up);
    }

    /** FD len tipo payload ck; len = bytes após o FD (tipo+payload+ck); ck = soma(len..payload) &amp; 0xFF (confirmado nos 3 quadros de campo). */
    private static NwdTripFrame parseFd(int[] b, String hex) {
        int type = b[2];
        if (type < INSTANT || type > TRIP_B || b[1] != b.length - 1 || b.length < 4 + PAYLOAD) return null;
        int sum = 0;
        for (int i = 1; i < b.length - 1; i++) sum += b[i];
        boolean ok = (sum & 255) == b[b.length - 1];
        if (!ok) return null;   // regra fechou nos 3 quadros reais; quadro com soma errada é lixo/truncado
        int raw = u16(b, 3), x = u16(b, 5);
        Float oil = raw == 0 || raw == 0xFFFF || raw == 0x1999 ? null : upTo(raw / 10f, 300f);   // mesmo teto do 2E; 0x1999 = sentinela PROVÁVEL (só inferido), faixa (0, 300] L/100 km   // L/100 km; km/L = 1000/bruto
        boolean inst = type == INSTANT;
        Float second = validKm(x, inst ? 2000 : 250);
        Float third = inst && b[1] == 0x0E ? null : validKm(u16(b, 7), inst ? 6000 : 9999);
        return new NwdTripFrame(type, oil, second, third, true, hex,
                inst && oil != null ? raw / 10.0 : null, inst && second != null ? x : null);
    }

    private static NwdTripFrame parse2e(int[] b, String hex) {
        int n = b.length;
        if (n != (PAYLOAD + 4)) return null;
        if (b[0] != 0x2E || b[1] < INSTANT || b[1] > TRIP_B || b[2] != PAYLOAD) return null;
        int sum = 0;
        for (int i = 1; i < n - 1; i++) sum += b[i];
        if (((sum & 255) ^ 255) != b[n - 1]) return null;
        boolean inst = b[1] == INSTANT;
        return new NwdTripFrame(b[1], upTo((b[3] << 8 | b[4]) / 10f, 300f),
                upTo(b[5] << 8 | b[6], inst ? 2000f : 250f), upTo(b[7] << 8 | b[8], inst ? 6000f : 9999f),
                false, hex, null, null);
    }
}
