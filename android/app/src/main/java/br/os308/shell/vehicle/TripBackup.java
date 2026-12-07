package br.os308.shell.vehicle;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parte pura (sem Android, testável na JVM) do backup consistente do banco de viagens (P2-10): hash, cópia durável,
 * manifesto {@code chave=valor} e a linha de resposta do PREPARE_UPDATE lida POR CAMPOS.
 *
 * <p>Por que não substring: a linha {@code aa=prepared;hold=on;...;obd=released} muda de ordem/campos entre versões; quem
 * exige "uma substring em ordem fixa" aceita ou rejeita por acidente. {@link #parse} devolve um mapa e {@link #confirmed}
 * decide por campo: ausente, {@code timeout}, {@code pending} ou qualquer valor diferente do esperado = NÃO confirmado.
 */
public final class TripBackup {
    private TripBackup() { }

    /** Campos que o PC exige confirmados antes de copiar/instalar (valor esperado exato por campo). */
    public static final String[][] REQUIRED = {
        {"aa", "prepared"}, {"usb", "released"}, {"audio", "released"}, {"obd", "released"}, {"trip_backup", "ok"},
        {"trip_integrity", "ok"}, {"trip_queue", "drained"}, {"trip_coherent", "true"}};

    /** Lê {@code k=v;k=v}, tolerando o invólucro do {@code am broadcast} ({@code data="..."}), ordem livre e campos extras. */
    public static Map<String, String> parse(String raw) {
        Map<String, String> m = new LinkedHashMap<>();
        if (raw == null) return m;
        String s = raw;
        int d = s.indexOf("data=\"");
        if (d >= 0) {
            s = s.substring(d + 6);
            int q = s.lastIndexOf('"');
            if (q >= 0) s = s.substring(0, q);
        }
        for (String part : s.split("[;\\r\\n]")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = part.substring(0, eq).trim();
            String v = part.substring(eq + 1).trim();
            if (!k.isEmpty() && !m.containsKey(k)) m.put(k, v);   // primeira ocorrência vence (sem sobrescrita silenciosa)
        }
        return m;
    }

    /** Campos exigidos que NÃO estão confirmados (vazio = tudo confirmado). Nunca trata ausência/timeout como liberado. */
    public static String missing(Map<String, String> f) {
        StringBuilder b = new StringBuilder();
        for (String[] r : REQUIRED) {
            String v = f.get(r[0]);
            if (v == null || !v.equals(r[1])) {
                if (b.length() > 0) b.append(',');
                b.append(r[0]).append('=').append(v == null ? "ausente" : v);
            }
        }
        return b.toString();
    }

    public static boolean confirmed(Map<String, String> f) { return missing(f).isEmpty(); }

    /** Monta {@code k=v;k=v} (valores sem ';', '=' ou quebra de linha). */
    public static String line(Map<String, String> f) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : f.entrySet()) {
            if (b.length() > 0) b.append(';');
            b.append(e.getKey()).append('=').append(clean(e.getValue()));
        }
        return b.toString();
    }

    static String clean(String v) {
        if (v == null) return "";
        return v.replace(';', ',').replace('=', ':').replace('\n', ' ').replace('\r', ' ');
    }

    /** Manifesto em texto: uma chave por linha. */
    public static String manifest(Map<String, String> f) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : f.entrySet()) b.append(e.getKey()).append('=').append(clean(e.getValue())).append('\n');
        return b.toString();
    }

    public static String sha256(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) { return sha256(in); }
    }

    public static String sha256(InputStream in) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            return hex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /** SHA-256 da lista de IDs ordenada (contagens iguais com IDs diferentes não passam). */
    public static String idsHash(List<String> ids) {
        java.util.List<String> s = new java.util.ArrayList<>(ids);
        java.util.Collections.sort(s);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String id : s) { md.update(id.getBytes(StandardCharsets.UTF_8)); md.update((byte) '\n'); }
            return hex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] b) {
        char[] d = "0123456789abcdef".toCharArray();
        char[] o = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) { o[2 * i] = d[(b[i] >> 4) & 15]; o[2 * i + 1] = d[b[i] & 15]; }
        return new String(o);
    }

    /** Copia com fsync para um temporário e renomeia (nunca deixa arquivo parcial com o nome final). */
    public static void copyDurable(File src, File dst) throws IOException {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".part");
        try (InputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            out.getFD().sync();
        }
        if (dst.exists() && !dst.delete()) throw new IOException("destino existente não removível: " + dst.getName());
        if (!tmp.renameTo(dst)) throw new IOException("rename falhou: " + tmp.getName());
    }

    public static void writeText(File dst, String text) throws IOException {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".part");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
            ((FileOutputStream) out).getFD().sync();
        }
        if (dst.exists() && !dst.delete()) throw new IOException("manifesto existente não removível");
        if (!tmp.renameTo(dst)) throw new IOException("rename do manifesto falhou");
    }
}
