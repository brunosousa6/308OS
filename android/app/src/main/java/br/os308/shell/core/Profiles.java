package br.os308.shell.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Perfis de usuário (puro, sem android.*): nome, celular vinculado (MAC + nome) e perfil ativo.
 * Guardado nas preferências globais: "profiles" = "p1,p2", "profile.<id>.name|phone|phone_name", "profile_active".
 * As configurações PESSOAIS (tema, endereços, equalizador, rádios favoritas) são separadas por perfil via
 * {@link #scoped}: {@link Prefs} prefixa essas chaves com "u.<id>." — as do carro (fonte de dados, OBD) ficam globais.
 * O MAC do celular é dado pessoal: fica só nas preferências privadas do app, nunca em log.
 */
public final class Profiles {
    /** Leitura + escrita de texto (Prefs implementa; testes usam um mapa). */
    public interface Store extends KeyValueStore {
        void putString(String key, String value);
    }

    public static final class Profile {
        public final String id, name, phone, phoneName;

        Profile(String id, String name, String phone, String phoneName) {
            this.id = id;
            this.name = name;
            this.phone = phone;
            this.phoneName = phoneName;
        }

        @Override public boolean equals(Object o) { return o instanceof Profile && ((Profile) o).id.equals(id); }

        @Override public int hashCode() { return id.hashCode(); }
    }

    /** Prefixos das chaves pessoais (por perfil). */
    private static final String[] PERSONAL = {"theme", "addr_", "eq_", "bass", "radio_", "home_"};
    public static final String DEFAULT_NAME = "Motorista";

    private final Store st;

    public Profiles(Store store) {
        this.st = store;
        if (ids().isEmpty()) {
            write(new Profile("p1", DEFAULT_NAME, null, null));
            st.putString("profiles", "p1");
            st.putString("profile_active", "p1");
        }
    }

    /** Chave efetiva: pessoais ganham "u.<id>."; as demais (do carro) ficam como estão. */
    public static String scoped(String key, String profileId) {
        if (profileId == null || key == null || key.startsWith("u.")) return key;
        for (String p : PERSONAL) if (key.startsWith(p)) return "u." + profileId + "." + key;
        return key;
    }

    private List<String> ids() {
        List<String> out = new ArrayList<>();
        for (String s : st.getString("profiles", "").split(",")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    private void write(Profile p) {
        String k = "profile." + p.id + ".";
        st.putString(k + "name", p.name);
        st.putString(k + "phone", p.phone == null ? "" : p.phone);
        st.putString(k + "phone_name", p.phoneName == null ? "" : p.phoneName);
    }

    public Profile get(String id) {
        if (id == null || !ids().contains(id)) return null;
        String k = "profile." + id + ".";
        String phone = st.getString(k + "phone", "");
        String pn = st.getString(k + "phone_name", "");
        return new Profile(id, st.getString(k + "name", DEFAULT_NAME), phone.isEmpty() ? null : phone, pn.isEmpty() ? null : pn);
    }

    public List<Profile> all() {
        List<Profile> out = new ArrayList<>();
        for (String id : ids()) out.add(get(id));
        return out;
    }

    public Profile active() {
        Profile p = get(st.getString("profile_active", ""));
        return p != null ? p : all().get(0);
    }

    public void setActive(String id) { if (get(id) != null) st.putString("profile_active", id); }

    /**
     * IDs nunca são reutilizados (contador "profile_next"): as chaves pessoais "u.<id>.*" de um perfil apagado não
     * podem vazar para um perfil novo (endereços, favoritas de outra pessoa).
     */
    public Profile create(String name) {
        List<String> ids = ids();
        int n = 1;
        try { n = Integer.parseInt(st.getString("profile_next", "0")); } catch (NumberFormatException ignored) { n = 0; }
        for (String i : ids) {
            try { n = Math.max(n, Integer.parseInt(i.substring(1)) + 1); } catch (RuntimeException ignored) { /* id estranho */ }
        }
        if (n < 1) n = 1;
        String id = "p" + n;
        st.putString("profile_next", String.valueOf(n + 1));
        String nm = name == null || name.trim().isEmpty() ? "Perfil " + (ids.size() + 1) : name.trim();
        Profile p = new Profile(id, nm, null, null);
        write(p);
        ids.add(id);
        st.putString("profiles", join(ids));
        return p;
    }

    public void rename(String id, String name) {
        Profile p = get(id);
        if (p == null || name == null || name.trim().isEmpty()) return;
        write(new Profile(id, name.trim(), p.phone, p.phoneName));
    }

    /** Vincula (ou desvincula, com null) o celular; o mesmo celular sai de qualquer outro perfil. */
    public void linkPhone(String id, String mac, String phoneName) {
        Profile p = get(id);
        if (p == null) return;
        String m = BtAddr.canonical(mac);
        if (m != null) for (Profile o : all()) if (!o.id.equals(id) && m.equals(o.phone)) write(new Profile(o.id, o.name, null, null));
        write(new Profile(id, p.name, m, m == null ? null : phoneName));
    }

    public Profile findByPhone(String mac) {
        String m = BtAddr.canonical(mac);
        if (m == null) return null;
        for (Profile p : all()) if (m.equals(p.phone)) return p;
        return null;
    }

    /** Apaga (nunca o último). Se era o ativo, ativa o primeiro restante. */
    public boolean delete(String id) {
        List<String> ids = ids();
        if (ids.size() <= 1 || !ids.remove(id)) return false;
        st.putString("profiles", join(ids));
        if (id.equals(st.getString("profile_active", ""))) st.putString("profile_active", ids.get(0));
        return true;
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) { if (b.length() > 0) b.append(','); b.append(s); }
        return b.toString();
    }
}
