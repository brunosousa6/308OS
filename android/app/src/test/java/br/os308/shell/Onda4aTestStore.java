package br.os308.shell;

import java.util.HashMap;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;

/** KeyValueStore em memória para os testes da onda 4a. */
final class Onda4aTestStore implements KeyValueStore.Writable {
    final Map<String, Object> m = new HashMap<>();

    @Override public String getString(String k, String d) { Object v = m.get(k); return v instanceof String ? (String) v : d; }
    @Override public int getInt(String k, int d) { Object v = m.get(k); return v instanceof Integer ? (Integer) v : d; }
    @Override public boolean getBool(String k, boolean d) { Object v = m.get(k); return v instanceof Boolean ? (Boolean) v : d; }
    @Override public void putString(String k, String v) { m.put(k, v); }
    @Override public void putInt(String k, int v) { m.put(k, v); }
    @Override public void putBool(String k, boolean v) { m.put(k, v); }
}
