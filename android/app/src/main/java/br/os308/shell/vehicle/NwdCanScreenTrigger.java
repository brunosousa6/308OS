package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * C46 (item 2): detecta, nos quadros da caixa CAN que o leitor JÁ lê, os dois que fazem a NWD abrir a tela
 * {@code com.nwd.can.setting} — só para EXIBIR na tela Caixa CAN. Somente leitura: nada é enviado, nada vai para log,
 * caixa-preta ou exportação (o quadro é só hex de tecla/aviso; sem nome, número nem texto de mensagem).
 *
 * <p>Classificação (docs/research/C46_NWD_TELA_CAN_SPOTIFY.md §2):
 * <ul>
 * <li>{@link Kind#KEY_0X20}: {@code FD 04 02 20 26} (tipo 0x02, dado 0x20) — CONFIRMADO em log que chega 4–8 ms antes de a NWD
 * abrir a tela CAN (3 de 3 ocorrências com quadro registrado); origem física = haste do computador de bordo é PROVÁVEL
 * (não verificada).</li>
 * <li>{@link Kind#PANEL_WARNING_0X3F}: tipo 0x3F (aviso do painel). O CÓDIGO da NWD abre a tela CAN por este caminho
 * (bit 7 ou 6 do dado), mas NÃO foi visto no log de campo (0 quadros): PROVÁVEL pelo código. Aqui qualquer 0x3F íntegro é
 * mostrado como "pode abrir" — os bits não são decodificados.</li>
 * </ul>
 * Quadro truncado, sem moldura FD ou com soma errada nunca é evento (e nunca lança exceção).
 */
public final class NwdCanScreenTrigger {
    private NwdCanScreenTrigger() {}

    public enum Kind { KEY_0X20, PANEL_WARNING_0X3F }

    /** Quantos eventos a lista da tela guarda. */
    public static final int KEEP = 10;

    private static final String MARK = "distribution--";

    /** Texto mostrado na tela (aceite do C46: redação fixa, com a ressalva de "provável"). */
    public static String text(Kind k) {
        return k == Kind.KEY_0X20
                ? "Tecla 0x20 — a NWD costuma abrir a tela CAN; provável haste do computador de bordo"
                : "Aviso do painel (0x3F) — pode abrir a tela CAN";
    }

    /** Hex do quadro numa linha do logcat da tag CAN (mesmo marcador do {@link NwdTripFrame}); null se a linha não tem. */
    public static String hexFromLog(String line) {
        if (line == null) return null;
        int m = line.indexOf(MARK), at = m < 0 ? -1 : line.indexOf("------", m);
        if (at < 0) return null;
        String hex = line.substring(at + 6).trim();
        return hex.isEmpty() ? null : hex;
    }

    /** Classifica o hex do quadro; null = não é gatilho (inclui truncado, hex inválido e checksum ruim). */
    public static Kind classify(String hex) {
        int[] b = bytes(hex);
        if (b == null || b.length < 5 || b[0] != 0xFD || b[1] != b.length - 1) return null;
        int sum = 0;
        for (int i = 1; i < b.length - 1; i++) sum += b[i];
        if ((sum & 255) != b[b.length - 1]) return null;
        if (b[2] == 0x02 && b.length == 5 && b[3] == 0x20) return Kind.KEY_0X20;
        if (b[2] == 0x3F) return Kind.PANEL_WARNING_0X3F;
        return null;
    }

    private static int[] bytes(String hex) {
        if (hex == null) return null;
        String h = hex.trim();
        if ((h.length() & 1) != 0 || h.isEmpty()) return null;
        int n = h.length() / 2;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) {
            int hi = Character.digit(h.charAt(i * 2), 16), lo = Character.digit(h.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            b[i] = hi << 4 | lo;
        }
        return b;
    }

    /** "hh:mm:ss.SSS" na hora civil do fuso dado (a tela usa o fuso do aparelho). */
    public static String formatWall(long wallMs, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(wallMs);
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE),
                c.get(Calendar.SECOND), c.get(Calendar.MILLISECOND));
    }

    /** Um evento exibido: sequência global (contador), hora civil da linha do log e se veio de replay/simulador. */
    public static final class Event {
        public final int seq;
        public final Kind kind;
        public final long wallMs;
        public final boolean simulated;

        Event(int seq, Kind kind, long wallMs, boolean simulated) {
            this.seq = seq;
            this.kind = kind;
            this.wallMs = wallMs;
            this.simulated = simulated;
        }

        public String line(TimeZone tz) {
            return "#" + seq + " · " + formatWall(wallMs, tz) + " · " + text(kind) + (simulated ? " · SIMULADO" : "");
        }
    }

    /**
     * Lista curta (últimos {@link #KEEP}) + contadores por tipo. Instância única do app ({@link #shared()}) alimentada pelo
     * leitor do logcat e lida pela tela; gravar só com a chave "Caixa CAN" ligada (desligada = nada é guardado). Memória
     * limitada (10 eventos); só RAM, nunca persistida.
     */
    public static final class Log {
        private static final Log SHARED = new Log();

        private final Event[] ring = new Event[KEEP];
        private int next, size, seq, keyCount, warnCount;
        private long version;
        private volatile boolean enabled;

        public static Log shared() { return SHARED; }

        /** Chave "Caixa CAN": desligar para de gravar e esvazia (nenhuma memória extra, nenhum rastro). */
        public void setEnabled(boolean on) {
            boolean was = enabled;
            enabled = on;
            if (was && !on) clear();   // só na transição: o 1 Hz da tela chama isto toda vez
        }

        public boolean enabled() { return enabled; }

        public synchronized void clear() {
            for (int i = 0; i < ring.length; i++) ring[i] = null;
            next = 0;
            size = 0;
            seq = 0;
            keyCount = 0;
            warnCount = 0;
            version++;
        }

        /** Quadro (hex) com a hora civil da linha. Devolve o evento gravado ou null (desligado ou não é gatilho). */
        public Event onHex(String hex, long wallMs, boolean simulated) {
            if (!enabled) return null;
            Kind k;
            try {
                k = classify(hex);
            } catch (RuntimeException e) {
                return null;   // observação: nunca derruba o leitor
            }
            if (k == null) return null;
            synchronized (this) {
                Event e = new Event(++seq, k, wallMs, simulated);
                ring[next] = e;
                next = (next + 1) % KEEP;
                if (size < KEEP) size++;
                if (k == Kind.KEY_0X20) keyCount++; else warnCount++;
                version++;
                return e;
            }
        }

        /** Muda a cada evento/limpeza: a tela só remonta o texto quando isto muda (sem alocação no tique de 1 Hz). */
        public synchronized long version() { return version; }

        public synchronized int keyCount() { return keyCount; }

        public synchronized int warnCount() { return warnCount; }

        /** Do mais recente para o mais antigo. */
        public synchronized List<Event> recent() {
            List<Event> out = new ArrayList<>(size);
            for (int i = 1; i <= size; i++) out.add(ring[(next - i + KEEP) % KEEP]);
            return out;
        }
    }
}
