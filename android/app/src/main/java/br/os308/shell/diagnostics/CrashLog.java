package br.os308.shell.diagnostics;

import android.content.Context;
import android.content.pm.PackageInfo;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Registro local de fechamentos do app. Dois casos:
 * <ul>
 *   <li>erro do próprio app: hora, processo, versão, tela e pilha (a mensagem passa pelo {@link BlackBoxRedactor});</li>
 *   <li>processo encerrado sem erro Java (falta de memória, falha nativa, ANR): descoberto na abertura seguinte pela marca de
 *       sessão que ficou. Reinício da central e atualização do app não contam.</li>
 * </ul>
 * Fica na pasta externa do app ({@code files/crash}), no máximo {@link #KEEP} arquivos. Nada é enviado.
 */
public final class CrashLog {
    static final int KEEP = 20;
    private static final int MAX_STACK = 12_000;
    private static volatile String screen = "";
    private static volatile boolean foreground;
    private static File dir, marker;
    private static String session = "";

    private CrashLog() {}

    /** Um fechamento registrado; {@code title} é a primeira linha do arquivo. */
    public static final class Entry {
        public final long atMs;
        public final String title, text;
        Entry(long atMs, String title, String text) { this.atMs = atMs; this.title = title; this.text = text; }
    }

    public static void install(Context c) {
        final String process = processName();
        final boolean main = process.indexOf(':') < 0;
        try {
            File base = c.getExternalFilesDir(null);
            dir = new File(base != null ? base : c.getFilesDir(), "crash");
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            final String version = pi.versionName + " (" + pi.versionCode + ")";
            session = bootId() + "|" + pi.lastUpdateTime + "|" + android.os.Process.myPid();
            if (main) {
                marker = new File(c.getFilesDir(), "session.mark");
                noteLastSession(version);
                mark();
            }
            final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                try {
                    write(System.currentTimeMillis(), crashText(process, version, main ? screen : "", t.getName(), e));
                    if (main && marker != null) marker.delete();   // já registrado: a próxima abertura não conta de novo
                } catch (Throwable ignored) { /* registrar nunca pode atrapalhar o encerramento */ }
                if (previous != null) previous.uncaughtException(t, e);
                else android.os.Process.killProcess(android.os.Process.myPid());
            });
        } catch (Exception e) {
            android.util.Log.w("308os.crash", "registro de fechamentos indisponível: " + e.getClass().getSimpleName());
        }
    }

    /** Tela à frente; só o nome interno (nunca conteúdo). A marca é regravada: num encerramento sem erro Java, só ela diz a tela. */
    public static void screen(String key) {
        String k = key == null ? "" : key;
        if (k.equals(screen)) return;
        screen = k;
        mark();
    }

    /** O Shell entrou ou saiu da frente: separa "fechou na minha cara" de "o Android recolheu em segundo plano". */
    public static void foreground(boolean on) {
        foreground = on;
        mark();
    }

    private static void mark() {
        File m = marker;
        if (m == null) return;
        try { put(m, session + "|" + (foreground ? "1" : "0") + "|" + screen); } catch (IOException ignored) { }
    }

    private static void noteLastSession(String version) {
        if (!marker.exists()) return;
        try {
            String was = read(marker);
            long at = marker.lastModified();
            String text = killedText(was, session, version);
            if (text != null) write(at, text);
        } catch (IOException ignored) { }
    }

    /** null = não é fechamento (central reiniciada, app atualizado ou marca ilegível). Puro. */
    static String killedText(String was, String now, String version) {
        String[] a = was.trim().split("\\|", -1), b = now.split("\\|", -1);
        if (a.length < 5 || b.length < 3 || a[0].isEmpty() || !a[0].equals(b[0]) || !a[1].equals(b[1]) || a[2].equals(b[2])) return null;
        boolean front = "1".equals(a[3]);
        return (front ? "Fechou com o app aberto, causa não identificada" : "Encerrado em segundo plano")
                + "\nversão " + version + "\ntela " + (a[4].isEmpty() ? "?" : a[4])
                + "\ncausas possíveis: falta de memória, falha nativa ou travamento\n";
    }

    /** Puro, exceto pela redação: classe, mensagem redigida e pilha com as causas. */
    static String crashText(String process, String version, String screen, String thread, Throwable e) {
        StringBuilder s = new StringBuilder();
        s.append(e.getClass().getSimpleName()).append(process.indexOf(':') >= 0 ? " no Android Auto" : "").append('\n');
        s.append("versão ").append(version).append("\nprocesso ").append(process).append("\nthread ").append(thread);
        if (!screen.isEmpty()) s.append("\ntela ").append(screen);
        s.append('\n');
        Throwable t = e;
        for (int depth = 0; t != null && depth < 5 && s.length() < MAX_STACK; depth++, t = t.getCause()) {
            s.append(depth == 0 ? "" : "causa: ").append(t.getClass().getName());
            if (t.getMessage() != null) s.append(": ").append(BlackBoxRedactor.redact(t.getMessage()));
            s.append('\n');
            for (StackTraceElement f : t.getStackTrace()) {
                if (s.length() >= MAX_STACK) break;
                s.append("  ").append(f).append('\n');
            }
        }
        return s.toString();
    }

    /** Mais recentes primeiro. Lê arquivo: chamar fora da thread principal. */
    public static List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        File d = dir;
        File[] fs = d == null ? null : d.listFiles();
        if (fs == null) return out;
        Arrays.sort(fs, Collections.reverseOrder());
        for (File f : fs) {
            try {
                String text = read(f);
                int nl = text.indexOf('\n');
                out.add(new Entry(f.lastModified(), nl < 0 ? text : text.substring(0, nl), text));
            } catch (IOException ignored) { }
        }
        return out;
    }

    private static synchronized void write(long atMs, String text) throws IOException {
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) return;
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date(atMs));
        File f = new File(dir, stamp + ".txt");
        put(f, text);
        f.setLastModified(atMs);
        File[] all = dir.listFiles();
        if (all == null || all.length <= KEEP) return;
        Arrays.sort(all);
        for (int i = 0; i < all.length - KEEP; i++) all[i].delete();
    }

    private static void put(File f, String text) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) { w.write(text); }
    }

    private static String read(File f) throws IOException {
        StringBuilder s = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null && s.length() < 2 * MAX_STACK; ) s.append(l).append('\n');
        }
        return s.toString();
    }

    private static String bootId() {
        try { return read(new File("/proc/sys/kernel/random/boot_id")).trim(); } catch (IOException e) { return ""; }
    }

    private static String processName() {
        try { return read(new File("/proc/self/cmdline")).replace("\0", "").trim(); } catch (IOException e) { return "?"; }
    }
}
