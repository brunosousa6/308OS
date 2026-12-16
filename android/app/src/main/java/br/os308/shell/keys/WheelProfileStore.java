package br.os308.shell.keys;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.TwinException;
import br.os308.shell.vehicle.TwinJson;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

interface WheelActionResolver {
    String resolve(WheelEvent.LogicalKey key, String gesture, WheelEvent.Role role);
}

/**
 * Armazenamento versionado de perfis do volante (WH-16):
 * mapeia (logicalKey, gesto SHORT|DOUBLE|MULTI|LONG, fonte AA|FM|BT_NATIVE|LOCAL) -> ação (String).
 *
 * <p>Persistência pura (sem {@code android.*}) via {@link KeyValueStore.Writable}, formato JSON
 * {@code "schema":"wheel_profile/1"} com {@code "version"} incremental, histórico das últimas 5
 * versões anteriores ({@link #rollback(int)}) e restauração de fábrica ({@link #restoreFactory()})
 * equivalente ao comportamento vc102. Volume, mudo e telefone não podem ser remapeados.
 */
public final class WheelProfileStore implements WheelActionResolver {

    public interface Resolver extends WheelActionResolver {
    }

    public static final String SCHEMA = "wheel_profile/1";
    public static final int MAX_HISTORY = 5;

    public static final String GESTURE_SHORT = "SHORT";
    public static final String GESTURE_DOUBLE = "DOUBLE";
    public static final String GESTURE_MULTI = "MULTI";
    public static final String GESTURE_LONG = "LONG";

    public static final String ACTION_NONE = "NONE";
    public static final String ACTION_MUTE_NATIVE = "MUTE_NATIVE";

    private static final String KEY_CURRENT = "wheel_profile.current";
    private static final String KEY_HISTORY = "wheel_profile.history";
    private static final String KEY_MAX_VERSION = "wheel_profile.max_version";

    private static final Set<String> VALID_GESTURES;
    private static final Set<WheelEvent.Role> VALID_ROLES = EnumSet.of(
            WheelEvent.Role.AA,
            WheelEvent.Role.FM,
            WheelEvent.Role.BT_NATIVE,
            WheelEvent.Role.LOCAL
    );

    static {
        Set<String> g = new java.util.LinkedHashSet<>();
        g.add(GESTURE_SHORT);
        g.add(GESTURE_DOUBLE);
        g.add(GESTURE_MULTI);
        g.add(GESTURE_LONG);
        VALID_GESTURES = Collections.unmodifiableSet(g);
    }

    /** Chave imutável de um binding: (tecla lógica, gesto, fonte). */
    public static final class BindingKey {
        public final WheelEvent.LogicalKey key;
        public final String gesture;
        public final WheelEvent.Role role;

        public BindingKey(WheelEvent.LogicalKey key, String gesture, WheelEvent.Role role) {
            this.key = Objects.requireNonNull(key, "key");
            this.gesture = Objects.requireNonNull(gesture, "gesture");
            this.role = Objects.requireNonNull(role, "role");
        }

        public String encode() {
            return key.name() + "|" + gesture + "|" + role.name();
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BindingKey)) return false;
            BindingKey other = (BindingKey) o;
            return key == other.key && gesture.equals(other.gesture) && role == other.role;
        }

        @Override
        public int hashCode() {
            return Objects.hash(key, gesture, role);
        }

        @Override
        public String toString() {
            return encode();
        }
    }

    /** Snapshot imutável de um perfil versionado. */
    public static final class Profile {
        public final int version;
        public final Map<BindingKey, String> bindings;

        public Profile(int version, Map<BindingKey, String> bindings) {
            this.version = version;
            this.bindings = Collections.unmodifiableMap(new LinkedHashMap<>(bindings));
        }
    }

    private final KeyValueStore.Writable store;
    private Profile current;
    private final List<Profile> history = new ArrayList<>();
    private int maxVersion;
    private String lastLoadError;

    public WheelProfileStore(KeyValueStore.Writable store) {
        this.store = Objects.requireNonNull(store, "store");
        loadFromStore();
    }

    /** Perfil ativo atual. */
    public synchronized Profile current() {
        return current;
    }

    /** Versão ativa atual. */
    public synchronized int currentVersion() {
        return current.version;
    }

    /** Motivo da última falha de carregamento de JSON, ou {@code null} se carregou sem erro. */
    public synchronized String lastLoadError() {
        return lastLoadError;
    }

    /** Versões anteriores disponíveis para rollback (da mais recente para a mais antiga, até 5). */
    public synchronized List<Integer> availableRollbackVersions() {
        List<Integer> out = new ArrayList<>(history.size());
        for (Profile p : history) {
            out.add(p.version);
        }
        return out;
    }

    @Override
    public synchronized String resolve(WheelEvent.LogicalKey key, String gesture, WheelEvent.Role role) {
        if (key == null || gesture == null || role == null) {
            return ACTION_NONE;
        }
        if (key == WheelEvent.LogicalKey.MUTE) {
            return ACTION_MUTE_NATIVE;
        }
        if (isProtectedKey(key)) {
            return ACTION_NONE;
        }
        String action = current.bindings.get(new BindingKey(key, gesture, role));
        return action == null ? ACTION_NONE : action;
    }

    /**
     * Salva um novo conjunto de bindings, incrementando {@code version} e preservando até 5 versões anteriores.
     * Recusa (lança {@link IllegalArgumentException}) se tentar remapear volume, mudo ou telefone.
     */
    public synchronized Profile save(Map<BindingKey, String> newBindings) {
        Objects.requireNonNull(newBindings, "newBindings");
        Map<BindingKey, String> validated = validateBindings(newBindings);

        int nextVersion = Math.max(maxVersion, current.version) + 1;
        Profile previous = current;
        Profile next = new Profile(nextVersion, validated);

        pushHistory(previous);
        current = next;
        maxVersion = nextVersion;
        lastLoadError = null;
        persist();
        return current;
    }

    /**
     * Volta para uma versão anterior guardada (até 5 versões anteriores).
     *
     * @return {@code true} se a versão existia no histórico e foi restaurada; {@code false} caso contrário.
     */
    public synchronized boolean rollback(int targetVersion) {
        int foundIndex = -1;
        for (int i = 0; i < history.size(); i++) {
            if (history.get(i).version == targetVersion) {
                foundIndex = i;
                break;
            }
        }
        if (foundIndex < 0) {
            return false;
        }
        Profile target = history.remove(foundIndex);
        pushHistory(current);
        current = target;
        lastLoadError = null;
        persist();
        return true;
    }

    /**
     * Restaura o perfil de fábrica (vc102), salvando como nova versão e preservando a anterior no histórico.
     */
    public synchronized Profile restoreFactory() {
        return save(factoryBindings());
    }

    /** Padrão de fábrica (equivalente ao comportamento atual vc102: apenas AA em toque curto). */
    public static Map<BindingKey, String> factoryBindings() {
        Map<BindingKey, String> map = new LinkedHashMap<>();
        map.put(new BindingKey(WheelEvent.LogicalKey.NEXT, GESTURE_SHORT, WheelEvent.Role.AA), "NEXT");
        map.put(new BindingKey(WheelEvent.LogicalKey.PREVIOUS, GESTURE_SHORT, WheelEvent.Role.AA), "PREVIOUS");
        map.put(new BindingKey(WheelEvent.LogicalKey.PLAY_PAUSE, GESTURE_SHORT, WheelEvent.Role.AA), "PLAY_PAUSE");
        map.put(new BindingKey(WheelEvent.LogicalKey.PLAY, GESTURE_SHORT, WheelEvent.Role.AA), "PLAY");
        map.put(new BindingKey(WheelEvent.LogicalKey.PAUSE, GESTURE_SHORT, WheelEvent.Role.AA), "PAUSE");
        return map;
    }

    /** Verifica se a tecla é protegida (volume, mudo ou telefone) e não pode ser remapeada. */
    public static boolean isProtectedKey(WheelEvent.LogicalKey key) {
        return key != null && (key.kind == WheelGesturePolicy.Kind.VOLUME
                || key.kind == WheelGesturePolicy.Kind.CALL);
    }

    private void loadFromStore() {
        loadHistoryFromStore();
        String raw = store.getString(KEY_CURRENT, "");
        if (raw == null || raw.trim().isEmpty()) {
            current = new Profile(1, factoryBindings());
            maxVersion = Math.max(store.getInt(KEY_MAX_VERSION, 1), 1);
            lastLoadError = null;
            return;
        }
        try {
            current = fromJson(raw);
            int storedMax = store.getInt(KEY_MAX_VERSION, current.version);
            maxVersion = Math.max(storedMax, current.version);
            lastLoadError = null;
        } catch (IllegalArgumentException | TwinException e) {
            lastLoadError = e.getMessage();
            int fallbackVersion = Math.max(store.getInt(KEY_MAX_VERSION, 1), 1);
            current = new Profile(fallbackVersion, factoryBindings());
            maxVersion = fallbackVersion;
        }
    }

    @SuppressWarnings("unchecked")
    private void loadHistoryFromStore() {
        history.clear();
        String rawHist = store.getString(KEY_HISTORY, "");
        if (rawHist == null || rawHist.trim().isEmpty()) {
            return;
        }
        try {
            Object parsed = TwinJson.parse(rawHist);
            if (!(parsed instanceof List)) {
                return;
            }
            List<Object> list = (List<Object>) parsed;
            for (Object item : list) {
                if (item instanceof Map) {
                    Profile p = fromMap((Map<String, Object>) item);
                    history.add(p);
                    if (history.size() >= MAX_HISTORY) {
                        break;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            history.clear();
        }
    }

    private void pushHistory(Profile p) {
        if (p == null) return;
        history.add(0, p);
        while (history.size() > MAX_HISTORY) {
            history.remove(history.size() - 1);
        }
    }

    private void persist() {
        store.putString(KEY_CURRENT, toJson(current));
        store.putInt(KEY_MAX_VERSION, maxVersion);
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < history.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(toJson(history.get(i)));
        }
        sb.append(']');
        store.putString(KEY_HISTORY, sb.toString());
    }

    private static Map<BindingKey, String> validateBindings(Map<BindingKey, String> input) {
        Map<BindingKey, String> out = new LinkedHashMap<>();
        for (Map.Entry<BindingKey, String> e : input.entrySet()) {
            BindingKey bk = e.getKey();
            String action = e.getValue();
            if (bk == null) {
                throw new IllegalArgumentException("BindingKey nulo");
            }
            if (isProtectedKey(bk.key)) {
                throw new IllegalArgumentException("Tecla protegida não pode ser remapeada: " + bk.key);
            }
            if (!VALID_GESTURES.contains(bk.gesture)) {
                throw new IllegalArgumentException("Gesto inválido: " + bk.gesture);
            }
            if (!VALID_ROLES.contains(bk.role)) {
                throw new IllegalArgumentException("Fonte inválida para remapeamento: " + bk.role);
            }
            if (action == null || action.trim().isEmpty()) {
                throw new IllegalArgumentException("Ação vazia para " + bk);
            }
            out.put(bk, action.trim());
        }
        return out;
    }

    public static String toJson(Profile profile) {
        StringBuilder sb = new StringBuilder(256);
        sb.append("{\"schema\":\"").append(SCHEMA)
                .append("\",\"version\":").append(profile.version)
                .append(",\"bindings\":{");
        boolean first = true;
        for (Map.Entry<BindingKey, String> e : profile.bindings.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            quote(sb, e.getKey().encode());
            sb.append(':');
            quote(sb, e.getValue());
        }
        sb.append("}}");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    public static Profile fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("JSON vazio");
        }
        Object parsed = TwinJson.parse(json);
        if (!(parsed instanceof Map)) {
            throw new IllegalArgumentException("Raiz JSON não é objeto");
        }
        return fromMap((Map<String, Object>) parsed);
    }

    @SuppressWarnings("unchecked")
    private static Profile fromMap(Map<String, Object> root) {
        Object schemaObj = root.get("schema");
        if (!SCHEMA.equals(schemaObj)) {
            throw new IllegalArgumentException("Schema inválido: " + schemaObj);
        }
        Object verObj = root.get("version");
        if (!(verObj instanceof Long)) {
            throw new IllegalArgumentException("Versão inválida: " + verObj);
        }
        long verLong = (Long) verObj;
        if (verLong < 1 || verLong > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Versão fora do intervalo: " + verLong);
        }
        Object bindingsObj = root.get("bindings");
        if (!(bindingsObj instanceof Map)) {
            throw new IllegalArgumentException("Campo 'bindings' ausente ou inválido");
        }
        Map<String, Object> rawBindings = (Map<String, Object>) bindingsObj;
        Map<BindingKey, String> map = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : rawBindings.entrySet()) {
            BindingKey bk = decodeBindingKey(e.getKey());
            if (!(e.getValue() instanceof String)) {
                throw new IllegalArgumentException("Ação inválida para " + e.getKey());
            }
            map.put(bk, (String) e.getValue());
        }
        return new Profile((int) verLong, validateBindings(map));
    }

    private static BindingKey decodeBindingKey(String encoded) {
        if (encoded == null) {
            throw new IllegalArgumentException("Chave de binding nula");
        }
        String[] parts = encoded.split("\\|", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("Formato de binding inválido: " + encoded);
        }
        WheelEvent.LogicalKey key;
        WheelEvent.Role role;
        try {
            key = WheelEvent.LogicalKey.valueOf(parts[0]);
            role = WheelEvent.Role.valueOf(parts[2]);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Tecla ou fonte desconhecida em: " + encoded, ex);
        }
        return new BindingKey(key, parts[1], role);
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append('"');
    }
}
