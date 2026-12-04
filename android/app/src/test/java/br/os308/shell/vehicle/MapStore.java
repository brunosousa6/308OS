package br.os308.shell.vehicle;

import java.util.HashMap;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;

/** Armazenamento em memória para testes JVM (no lugar de Prefs). */
final class MapStore implements KeyValueStore.Writable {
    final Map<String, Object> m = new HashMap<>();

    @Override public String getString(String k, String d) { return m.get(k) instanceof String ? (String) m.get(k) : d; }
    @Override public int getInt(String k, int d) { return m.get(k) instanceof Integer ? (Integer) m.get(k) : d; }
    @Override public boolean getBool(String k, boolean d) { return m.get(k) instanceof Boolean ? (Boolean) m.get(k) : d; }
    @Override public void putString(String k, String v) { m.put(k, v); }
    @Override public void putInt(String k, int v) { m.put(k, v); }
    @Override public void putBool(String k, boolean v) { m.put(k, v); }
}
