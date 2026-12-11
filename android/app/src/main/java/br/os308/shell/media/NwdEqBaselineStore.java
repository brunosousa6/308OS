package br.os308.shell.media;

import android.content.Context;
import android.content.SharedPreferences;

/** Armazenamento da referência do EQ da central ({@link NwdEqReference}). Injetável para testes JVM. */
public interface NwdEqBaselineStore {
    /** Texto salvo ou null. */
    String load();

    /** Grava de forma SÍNCRONA. @return true se gravou. */
    boolean save(String record);

    void clear();

    /** Produção: arquivo próprio de SharedPreferences (não usa o Prefs do app). */
    final class Prefs implements NwdEqBaselineStore {
        static final String FILE = "nwd_eq_reference", KEY = "record";
        private final SharedPreferences sp;

        public Prefs(Context ctx) { this(ctx, FILE); }

        /** Arquivo próprio por finalidade (ex.: "Meu som"/som anterior); nunca reutilizar o arquivo da referência "como estava". */
        public Prefs(Context ctx, String file) { sp = ctx.getApplicationContext().getSharedPreferences(file, Context.MODE_PRIVATE); }

        @Override public String load() { return sp.getString(KEY, null); }

        @Override public boolean save(String record) { return sp.edit().putString(KEY, record).commit(); }

        @Override public void clear() { sp.edit().remove(KEY).commit(); }
    }
}
