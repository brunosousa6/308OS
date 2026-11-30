package br.os308.shell.core;

/** Leitura de preferências sem depender de Context (permite testar fábricas na JVM). {@link Prefs} implementa. */
public interface KeyValueStore {
    String getString(String key, String def);

    int getInt(String key, int def);

    boolean getBool(String key, boolean def);
}
