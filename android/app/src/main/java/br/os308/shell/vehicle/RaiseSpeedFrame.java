package br.os308.shell.vehicle;

/**
 * Quadro Raise 0x7D (subtipo 0x03) com a velocidade candidata: {@code FD 08 7D 03 LL HH xx xx CS}, little-endian, km/h = (HH&lt;&lt;8|LL)/100.
 * Classificação: PROVÁVEL (forte; casa com OBD 010D em log de campo ROM 0.8, 93 pares), NÃO confirmado. Só aceita sub=0x03 e len=8
 * (o antigo {@code FD 07 7D 09 ...} é outro subtipo: recusado). Checksum = soma(len..último payload) &amp; 0xFF. Leitura pura.
 */
public final class RaiseSpeedFrame {
    public static final int TYPE = 0x7D, SUB = 0x03, LEN = 8;
    private static final String MARK = "distribution--";

    public final String hex;
    /** km/h candidato (raw/100). */
    public final float kmh;

    private RaiseSpeedFrame(String hex, float kmh) {
        this.hex = hex;
        this.kmh = kmh;
    }

    /** Linha do logcat (tag Can ou CAN, -v time/brief); null se não é um 0x7D/0x03 íntegro. */
    public static RaiseSpeedFrame fromLog(String line) {
        if (line == null) return null;
        int m = line.indexOf(MARK), at = m < 0 ? -1 : line.indexOf("------", m);
        if (at < 0) return null;
        return parse(line.substring(at + 6).trim());
    }

    public static RaiseSpeedFrame parse(String hex) {
        if (hex == null || (hex.length() & 1) != 0 || hex.length() != (LEN + 1) * 2) return null;
        int n = hex.length() / 2;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16), lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            b[i] = hi << 4 | lo;
        }
        if (b[0] != 0xFD || b[1] != LEN || b[2] != TYPE || b[3] != SUB) return null;
        int sum = 0;
        for (int i = 1; i < n - 1; i++) sum += b[i];
        if ((sum & 255) != b[n - 1]) return null;
        int raw = b[5] << 8 | b[4];
        return new RaiseSpeedFrame(hex.toUpperCase(java.util.Locale.ROOT), raw / 100f);
    }
}
