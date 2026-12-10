package br.os308.shell.core;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Persistência do tema: SharedPreferences (JSON) + exportar/importar `theme.json`.
 * Sem permissão nova: o destino principal é getExternalFilesDir(null) (sem permissão desde API 19);
 * /sdcard/308os/ só é tentado como cópia extra e falha em silêncio se o sistema negar.
 */
public final class ThemeStore {
    public static final String FILE = "theme.json";
    private static final String PREF = "theme_json";

    private ThemeStore() {}

    /** Tema salvo; JSON ausente → Cockpit V2 (padrão de instalação R2); corrompido → padrão do parse (nunca lança). */
    public static ThemeSpec load(Prefs p) {
        String s = p.getString(PREF, "");
        return ThemeSpec.forStored(s);   // R2 (spec 03): sem tema salvo = Cockpit V2; tema salvo (inclusive Clássico/antigo) é respeitado
    }

    /** Há um JSON explícito salvo no perfil atual (mesmo se inválido/parcial). */
    public static boolean hasSaved(Prefs p) { return !p.getString(PREF, "").isEmpty(); }

    public static void save(Prefs p, ThemeSpec t) { p.putString(PREF, t.toJson()); }

    public static void reset(Prefs p) { p.putString(PREF, ""); }

    /** Diretórios candidatos, o do app primeiro. */
    public static List<File> dirs(Context c) {
        List<File> l = new ArrayList<>();
        File app = c.getExternalFilesDir(null);
        if (app != null) l.add(app);
        l.add(new File(android.os.Environment.getExternalStorageDirectory(), "308os"));
        return l;
    }

    /** Grava o tema; devolve os caminhos escritos (vazio = falhou em todos). */
    public static List<String> export(Context c, ThemeSpec t) {
        List<String> ok = new ArrayList<>();
        for (File d : dirs(c)) {
            try {
                writeUtf8(new File(d, FILE), t.toJson());
                ok.add(new File(d, FILE).getPath());
            } catch (IOException | RuntimeException e) {
                // sem permissão neste diretório: tenta o próximo
            }
        }
        return ok;
    }

    /** Lê o primeiro theme.json válido (o do app tem prioridade). null = nenhum arquivo utilizável. */
    public static ThemeSpec importFrom(Context c) {
        for (File d : dirs(c)) {
            File f = new File(d, FILE);
            try {
                if (!f.isFile()) continue;
                ThemeSpec t = ThemeSpec.parse(readUtf8(f));
                if (!isRejected(t)) return t;
            } catch (IOException | RuntimeException e) {
                // ilegível: tenta o próximo
            }
        }
        return null;
    }

    /** Arquivo que nem é um tema (JSON inválido / schema errado): o parse devolve o padrão com problema registrado. */
    public static boolean isRejected(ThemeSpec t) {
        for (String p : t.problems) if (p.startsWith("json") || p.equals("schema inesperado") || p.equals("raiz não é objeto")) return true;
        return false;
    }

    public static String readUtf8(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) bo.write(b, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Escrita em UTF-8, via arquivo temporário (não deixa tema pela metade). */
    public static void writeUtf8(File f, String s) throws IOException {
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("sem diretório " + dir);
        File tmp = new File(dir, f.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) throw new IOException("não foi possível gravar " + f);
        }
    }
}
