package br.os308.shell.audio;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Fila de ajustes: um por vez, o valor mais novo de cada tipo substitui o anterior. Java puro, uma thread só. */
public final class EqQueue {
    private final Map<Integer, Integer> pending = new LinkedHashMap<>();

    public void put(int type, int value) { pending.remove(type); pending.put(type, value); }

    /** Próximo {tipo, valor} ou null. */
    public int[] poll() {
        Iterator<Map.Entry<Integer, Integer>> it = pending.entrySet().iterator();
        if (!it.hasNext()) return null;
        Map.Entry<Integer, Integer> e = it.next();
        int[] r = {e.getKey(), e.getValue()};
        it.remove();
        return r;
    }

    public void clear() { pending.clear(); }

    public boolean isEmpty() { return pending.isEmpty(); }
}
