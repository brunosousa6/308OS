package br.os308.shell.media;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import br.os308.shell.core.KeyValueStore;

/**
 * Favoritas do rádio FM (puro, onda 4a): lista ordenada de (frequência, nome), sem limite fixo (máx. {@link #MAX}).
 * Frequência em unidades de 10 kHz, como {@link RadioMath}. Persistência em texto "9850|Nome;10230|;..." na chave
 * pessoal {@link #KEY} (por perfil, via Prefs). Parse tolerante: item inválido ou duplicado é descartado.
 * Migração: sem a chave nova, importa as 6 favoritas do formato antigo ("radio_presets": "9850,,10230,...").
 */
public final class RadioFavorites {
    public static final String KEY = "radio_favs", LEGACY_KEY = "radio_presets";
    public static final int MAX = 30, NAME_MAX = 18;

    public static final class Fav {
        public final int freq;
        public final String name;   // "" = sem nome

        public Fav(int freq, String name) { this.freq = freq; this.name = clean(name); }

        @Override public boolean equals(Object o) { return o instanceof Fav && ((Fav) o).freq == freq && ((Fav) o).name.equals(name); }

        @Override public int hashCode() { return freq * 31 + name.hashCode(); }
    }

    private final List<Fav> list = new ArrayList<>();

    public RadioFavorites() { }

    /** Remove separadores, quebras e excesso; nunca null. */
    static String clean(String s) {
        if (s == null) return "";
        String t = s.replaceAll("[|;\\r\\n\\t]", " ").trim().replaceAll(" {2,}", " ");
        return t.length() > NAME_MAX ? t.substring(0, NAME_MAX).trim() : t;
    }

    public int size() { return list.size(); }

    public Fav get(int i) { return list.get(i); }

    public List<Fav> all() { return Collections.unmodifiableList(list); }

    public int indexOf(int freq) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).freq == freq) return i;
        return -1;
    }

    public boolean contains(int freq) { return indexOf(freq) >= 0; }

    /** Frequências na ordem (marcadores do dial). */
    public Integer[] freqs() {
        Integer[] o = new Integer[list.size()];
        for (int i = 0; i < o.length; i++) o[i] = list.get(i).freq;
        return o;
    }

    /** Adiciona no fim; false se fora da faixa FM, repetida ou lista cheia. */
    public boolean add(int freq, String name) {
        if (!RadioMath.inFm(freq) || contains(freq) || list.size() >= MAX) return false;
        list.add(new Fav(freq, name));
        return true;
    }

    /** Alterna: remove se já existe, senão adiciona. Devolve true se agora é favorita. */
    public boolean toggle(int freq) {
        int i = indexOf(freq);
        if (i >= 0) { list.remove(i); return false; }
        return add(freq, "");
    }

    public boolean rename(int index, String name) {
        if (index < 0 || index >= list.size()) return false;
        list.set(index, new Fav(list.get(index).freq, name));
        return true;
    }

    public boolean remove(int index) {
        if (index < 0 || index >= list.size()) return false;
        list.remove(index);
        return true;
    }

    /** Move uma posição (dir = -1 esquerda, +1 direita). Devolve o novo índice, ou o mesmo se não moveu. */
    public int move(int index, int dir) {
        int j = index + (dir < 0 ? -1 : 1);
        if (index < 0 || index >= list.size() || j < 0 || j >= list.size()) return index;
        Collections.swap(list, index, j);
        return j;
    }

    public String format() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) b.append(';');
            b.append(list.get(i).freq).append('|').append(list.get(i).name);
        }
        return b.toString();
    }

    public static RadioFavorites parse(String s) {
        RadioFavorites r = new RadioFavorites();
        if (s == null || s.isEmpty()) return r;
        for (String item : s.split(";", -1)) {
            int bar = item.indexOf('|');
            String f = (bar < 0 ? item : item.substring(0, bar)).trim();
            String n = bar < 0 ? "" : item.substring(bar + 1);
            try {
                r.add(Integer.parseInt(f), n);
            } catch (NumberFormatException ignored) { /* vazio/inválido = descartado */ }
        }
        return r;
    }

    /** Importa o formato antigo de 6 slots (vazios descartados). */
    public static RadioFavorites fromLegacy(String legacy) {
        RadioFavorites r = new RadioFavorites();
        for (Integer f : RadioMath.parsePresets(legacy)) if (f != null) r.add(f, "");
        return r;
    }

    /** Lê a chave nova; se ausente (null), migra a antiga. */
    public static RadioFavorites load(KeyValueStore kv) {
        String v = kv.getString(KEY, null);
        return v != null ? parse(v) : fromLegacy(kv.getString(LEGACY_KEY, ""));
    }

    public void save(KeyValueStore.Writable kv) { kv.putString(KEY, format()); }
}
