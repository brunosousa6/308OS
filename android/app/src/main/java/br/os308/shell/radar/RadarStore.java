package br.os308.shell.radar;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * C22 (D3): lê a base de radares preparada no PC por tools/radar_pack.py (radares.csv + radares.meta) de
 * {@code <cartão>/308os/radares}, recusa SHA-256 errado e entrega o índice. A central não baixa nada.
 * {@link #load} é síncrono e puro (testável); na tela use {@link #loadAsync}, que roda fora da thread da UI.
 * Ausente = função some, sem erro. A base NUNCA vai para o Git.
 */
public final class RadarStore {
    public static final String SUBDIR = "308os/radares";
    public static final String CSV = "radares.csv", META = "radares.meta";
    public static final long STALE_DAYS = 180;
    /** Atribuição obrigatória (ODbL, ADR-025): sempre visível onde a base é usada. */
    public static final String ATTRIBUTION = "Radares: Projeto Pardal (DNIT, ANTT, Inmetro, prefeituras, OpenStreetMap), licença ODbL";
    private static final long MS_DAY = 86400000L;
    private static final long MAX_BYTES = 32L * 1024 * 1024;   // base do país inteiro cabe com folga; acima disso é arquivo errado

    public enum Status { ABSENT, OK, HASH_MISMATCH, INVALID }

    public static final class Base {
        public final Status status;
        public final RadarIndex index;      // só com OK
        public final String baseDate;       // AAAA-MM-DD (meta), só com OK
        public final String originCommit;
        public final int count;
        public final long ageDays;          // dias entre a data da base e agora (>= 0), só com OK
        public final String reason;         // motivo curto da recusa (sem dados pessoais)
        Base(Status s, RadarIndex i, String d, String c, int n, long age, String why) {
            status = s; index = i; baseDate = d; originCommit = c; count = n; ageDays = age; reason = why;
        }
        public boolean usable() { return status == Status.OK && index != null; }
        public boolean stale() { return usable() && ageDays > STALE_DAYS; }
    }

    public interface Callback { void onLoaded(Base base); }

    private static final Base ABSENT = new Base(Status.ABSENT, null, null, null, 0, 0, "sem base");

    private RadarStore() { }

    /** Pastas candidatas, na ordem: armazenamento interno, depois cada volume em /storage (SD/USB). */
    public static List<File> candidateDirs(File external, File[] volumes) {
        List<File> d = new ArrayList<>();
        if (external != null) d.add(new File(external, SUBDIR));
        if (volumes != null) {
            for (File v : volumes) {
                String n = v.getName();
                if (!"emulated".equals(n) && !"self".equals(n)) d.add(new File(v, SUBDIR));
            }
        }
        return d;
    }

    /** Primeira pasta com radares.csv; senão ABSENT. Um volume com base recusada NÃO esconde outro volume com base boa. */
    public static Base loadFirst(List<File> dirs, long nowMs) {
        Base refused = null;
        for (File d : dirs) {
            Base b = load(d, nowMs);
            if (b.usable()) return b;
            if (b.status != Status.ABSENT && refused == null) refused = b;
        }
        return refused != null ? refused : ABSENT;
    }

    /** Carrega uma pasta: ABSENT se não há radares.csv; INVALID/HASH_MISMATCH se a meta ou o hash não conferem. */
    public static Base load(File dir, long nowMs) {
        File csv = new File(dir, CSV);
        if (!csv.isFile()) return ABSENT;
        try {
            Properties meta = readMeta(new File(dir, META));
            if (meta == null) return bad(Status.INVALID, "sem radares.meta");
            String want = meta.getProperty("sha256", "").trim().toLowerCase(Locale.ROOT);
            String date = meta.getProperty("base_date", "").trim();
            long baseDays = daysFromIso(date);
            if (want.length() != 64 || baseDays == Long.MIN_VALUE) return bad(Status.INVALID, "meta incompleta");
            byte[] data = readAll(csv);
            if (data == null) return bad(Status.INVALID, "arquivo grande demais");
            if (!want.equals(sha256(data))) return bad(Status.HASH_MISMATCH, "SHA-256 não confere");
            RadarIndex idx = RadarIndex.read(new StringReader(new String(data, "UTF-8")));
            int declared = parseInt(meta.getProperty("count", ""), -1);
            if (declared != idx.size() || idx.size() == 0) return bad(Status.INVALID, "quantidade não confere");
            long age = Math.max(0, nowMs / MS_DAY - baseDays);
            return new Base(Status.OK, idx, date, meta.getProperty("origin_commit", ""), idx.size(), age, "");
        } catch (IOException | java.security.NoSuchAlgorithmException | RuntimeException e) {
            return bad(Status.INVALID, "base ilegível");
        }
    }

    /** Lê a base numa thread própria e entrega o resultado em {@code cb} (nessa thread: quem chama posta na UI). */
    public static Thread loadAsync(final List<File> dirs, final Callback cb) {
        Thread t = new Thread(new Runnable() {
            @Override public void run() { cb.onLoaded(loadFirst(dirs, System.currentTimeMillis())); }
        }, "radar-load");
        t.setDaemon(true);
        t.start();
        return t;
    }

    /** Texto de uma linha para a tela de mapas. Vazio com ABSENT (a função some). Sem nome/número/mensagem de ninguém. */
    public static String statusLine(Base b) {
        if (b == null || b.status == Status.ABSENT) return "";
        if (!b.usable()) return "Radares: base recusada (" + b.reason + "). " + ATTRIBUTION;
        String stale = b.stale() ? "ATENÇÃO: base com " + b.ageDays + " dias, atualize no PC. " : "";
        return stale + ATTRIBUTION + " · base de " + brDate(b.baseDate) + " · " + b.count + " radares";
    }

    static String brDate(String iso) { return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4); }

    private static Base bad(Status s, String why) { return new Base(s, null, null, null, 0, 0, why); }

    private static Properties readMeta(File f) throws IOException {
        if (!f.isFile() || f.length() > 64 * 1024) return null;
        byte[] raw = readAll(f);
        Properties p = new Properties();
        p.load(new InputStreamReader(new ByteArrayInputStream(raw), "UTF-8"));
        return p;
    }

    private static byte[] readAll(File f) throws IOException {
        if (f.length() > MAX_BYTES) return null;
        InputStream in = new FileInputStream(f);
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream((int) Math.max(f.length(), 16));
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    static String sha256(byte[] data) throws java.security.NoSuchAlgorithmException {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder(64);
        for (byte x : h) sb.append(String.format(Locale.ROOT, "%02x", x & 0xff));
        return sb.toString();
    }

    private static int parseInt(String s, int d) {
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return d; }
    }

    /** AAAA-MM-DD para dias desde 1970-01-01 (sem java.time, indisponível na API 25); Long.MIN_VALUE se inválida. */
    static long daysFromIso(String s) {
        if (s == null || s.length() != 10 || s.charAt(4) != '-' || s.charAt(7) != '-') return Long.MIN_VALUE;
        try {
            long y = Long.parseLong(s.substring(0, 4)), m = Long.parseLong(s.substring(5, 7)), d = Long.parseLong(s.substring(8, 10));
            if (y < 1970 || y > 2200 || m < 1 || m > 12 || d < 1 || d > 31) return Long.MIN_VALUE;
            long yy = m <= 2 ? y - 1 : y;
            long era = yy / 400, yoe = yy - era * 400;
            long doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
            long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
            return era * 146097 + doe - 719468;
        } catch (NumberFormatException e) {
            return Long.MIN_VALUE;
        }
    }
}
