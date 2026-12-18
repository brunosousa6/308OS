package br.os308.shell.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.vehicle.TwinException;
import br.os308.shell.vehicle.TwinJson;

/**
 * Flags de integração da ROM 308 OS, lidas de um arquivo SOMENTE LEITURA em /system (gravado pela imagem, nunca pelo app).
 * Puro, sem Android. Falha fechada: arquivo ausente, grande demais, ilegível ou de outro esquema =&gt; padrões conservadores.
 *
 * <p>Duas classes de recurso, de propósito:
 * <ul>
 *   <li>{@link Feature}: tem efeito real no código e aceita só os valores listados (o primeiro é o padrão);</li>
 *   <li>{@link Locked}: NÃO existe implementação validada na central. Nenhum valor do arquivo liga; um pedido para ligar é
 *       recusado e aparece no diagnóstico.</li>
 * </ul>
 */
public final class RomFeatures {
    /** Na raiz de /system/etc porque o injetor da ROM não cria diretórios novos para add_file. */
    public static final String PATH = "/system/etc/308os_rom_features.json";
    public static final int SCHEMA = 1;
    public static final int MAX_BYTES = 16 * 1024;
    public static final String NATIVEEXP_ROM = "7.1-0.9-nativeexp";
    /** ROM 1.0.0: mesmo patch GOC da nativeexp (rom/overlay100/native). */
    public static final String NATIVE100_ROM = "7.1-1.0.0-native";
    /** ROM 1.1.0: nenhum binário de sistema muda nesta versão (rom/overlay110/conectada). */
    public static final String NATIVE110_ROM = "7.1-1.1.0-conectada";

    /** ROMs com o gocsdk nativo aprovado, onde a consulta real da Trip pode ser liberada. */
    public static boolean isNativeGocRom(String rom) {
        return NATIVEEXP_ROM.equals(rom) || NATIVE100_ROM.equals(rom) || NATIVE110_ROM.equals(rom);
    }

    public enum Feature {
        /** Linha do tempo por camadas do OBD (GOC, RFCOMM, ELM, ECU, PIDs). Só observa estado já calculado. */
        OBD_PIPELINE("obd_pipeline", "observe", "off"),
        /** Quadros Raise do log da NWD, em observação (nunca alimenta o cockpit). */
        RAISE_MODE("raise_mode", "observe", "off"),
        /** Leitura do perfil CAN ativo (Config Info Car) nas configurações do sistema. Sem escrita. */
        CAN_PROFILE("can_profile", "read_only", "off"),
        /** Observação de volume, fonte, ré e ACC publicados pela NWD. Sem comando. */
        NWD_STATE("nwd_state", "observe", "off"),
        /** ROM 0.6: consulta manual TripInfo da Raise (0x8F 33/34/35, emenda ADR-018). "off" por padrão; "pilot" só libera
         *  a permissão local junto com o consentimento do usuário; o build ainda precisa de RealModeGate.BUILD_ALLOWS_REAL. */
        RAISE_TRIP_QUERY(true, "raise_trip_query", "off", "pilot"),
        /** Exceção de modo real para as três consultas Raise na imagem nativeexp. */
        RAISE_TRIP_QUERY_REAL(true, "raise_trip_query_real", "off", "on");

        public final String key;
        /** Chave introduzida a partir da ROM 0.6, ausente no arquivo congelado da 0.5. */
        public final boolean since06;
        private final String[] allowed;

        Feature(String key, String... allowed) {
            this(false, key, allowed);
        }

        Feature(boolean since06, String key, String... allowed) {
            this.key = key;
            this.since06 = since06;
            this.allowed = allowed;
        }

        public String defaultValue() { return allowed[0]; }

        boolean accepts(String v) {
            for (String a : allowed) if (a.equals(v)) return true;
            return false;
        }
    }

    public enum Locked {
        BT_PAIRING("bt_pairing", "pareamento pelo 308 OS: contrato da GOC não validado na central"),
        CAN_CONFIG_WRITE("can_config_write", "alterar protocolo/perfil CAN: proibido nesta ROM"),
        PT2313_I2C("audio_pt2313_i2c", "escrita direta no PT2313: proibida"),
        NWD_VOLUME_SET("nwd_volume_set", "comandar volume/mute da NWD: semântica não validada na central"),
        STEERING_REMAP("steering_remap", "remapear o volante: a NWD já atende as teclas"),
        RAISE_TX("raise_tx", "transmitir à caixa Raise/CAN: proibido");

        public final String key, why;

        Locked(String key, String why) {
            this.key = key;
            this.why = why;
        }
    }

    public enum Origin { ROM_FILE, DEFAULTS_NO_FILE, DEFAULTS_INVALID }

    public final Origin origin;
    /** Rótulo da ROM declarado no arquivo (null sem arquivo válido). */
    public final String rom;
    /** Recusas e avisos, em ordem; nunca traz conteúdo livre do arquivo além da chave. */
    public final List<String> notes;
    private final Map<Feature, String> values;

    private RomFeatures(Origin origin, String rom, Map<Feature, String> values, List<String> notes) {
        this.origin = origin;
        this.rom = rom;
        this.values = values;
        this.notes = Collections.unmodifiableList(notes);
    }

    public String value(Feature f) { return values.get(f); }

    public boolean enabled(Feature f) { return !"off".equals(values.get(f)); }

    private static Map<Feature, String> defaults() {
        Map<Feature, String> m = new EnumMap<>(Feature.class);
        for (Feature f : Feature.values()) m.put(f, f.defaultValue());
        return m;
    }

    private static RomFeatures invalid(String why) {
        List<String> n = new ArrayList<>();
        n.add(why);
        return new RomFeatures(Origin.DEFAULTS_INVALID, null, defaults(), n);
    }

    /** {@code raw} null = arquivo ausente (ex.: app instalado fora da ROM 0.5). Nunca lança. */
    public static RomFeatures parse(byte[] raw) {
        if (raw == null) return new RomFeatures(Origin.DEFAULTS_NO_FILE, null, defaults(), new ArrayList<String>());
        if (raw.length > MAX_BYTES) return invalid("arquivo maior que " + MAX_BYTES + " bytes");
        Object o;
        try {
            o = TwinJson.parse(new String(raw, StandardCharsets.UTF_8));
        } catch (TwinException | IllegalArgumentException | IndexOutOfBoundsException | StackOverflowError e) {
            return invalid("JSON inválido");
        }
        if (!(o instanceof Map)) return invalid("raiz não é objeto");
        Map<?, ?> m = (Map<?, ?>) o;
        Object sc = m.get("schema");
        if (!(sc instanceof Number) || ((Number) sc).doubleValue() != SCHEMA) return invalid("esquema desconhecido");
        Object r = m.get("rom");
        if (!(r instanceof String) || !((String) r).matches("7\\.1-[0-9.]{1,8}(-[a-z]{1,20})?")) return invalid("rótulo da ROM inválido");
        Object fs = m.get("features");
        if (!(fs instanceof Map)) return invalid("bloco features ausente");
        Map<Feature, String> v = defaults();
        List<String> notes = new ArrayList<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) fs).entrySet()) apply((String) r, String.valueOf(e.getKey()), e.getValue(), v, notes);
        return new RomFeatures(Origin.ROM_FILE, (String) r, v, notes);
    }

    private static void apply(String rom, String key, Object val, Map<Feature, String> v, List<String> notes) {
        for (Feature f : Feature.values()) {
            if (!f.key.equals(key)) continue;
            if (f == Feature.RAISE_TRIP_QUERY_REAL && "on".equals(val) && !isNativeGocRom(rom)) {
                notes.add(key + ": disponível apenas nas ROMs " + NATIVEEXP_ROM + ", " + NATIVE100_ROM + " e " + NATIVE110_ROM);
            } else if (val instanceof String && f.accepts((String) val)) v.put(f, (String) val);
            else {
                v.put(f, "off");   // valor que não entendemos: o recurso fica desligado, não no padrão
                notes.add(key + ": valor desconhecido, desligado");
            }
            return;
        }
        for (Locked l : Locked.values()) {
            if (!l.key.equals(key)) continue;
            if (!"off".equals(val)) notes.add(key + ": pedido para ligar RECUSADO (" + l.why + ")");
            return;
        }
        notes.add("chave desconhecida ignorada: " + safeKey(key));
    }

    private static String safeKey(String k) {
        String s = k.replaceAll("[^A-Za-z0-9_.-]", "?");
        return s.length() > 40 ? s.substring(0, 40) : s;
    }

    /** Confere o rótulo do arquivo contra ro.308os.rom. null = coerente ou nada a comparar. */
    public String mismatch(String propRom) {
        if (origin != Origin.ROM_FILE) return null;
        if (propRom == null || propRom.isEmpty()) return "ro.308os.rom ausente, mas o arquivo declara " + rom;
        return propRom.equals(rom) ? null : "ro.308os.rom=" + propRom + " difere do arquivo (" + rom + ")";
    }

    public String text() {
        StringBuilder b = new StringBuilder();
        switch (origin) {
            case ROM_FILE: b.append("Flags da ROM ").append(rom).append('\n'); break;
            case DEFAULTS_NO_FILE: b.append("Sem arquivo de flags em /system (padrões internos)\n"); break;
            default: b.append("Arquivo de flags RECUSADO (padrões internos)\n"); break;
        }
        for (Feature f : Feature.values()) b.append(f.key).append(": ").append(values.get(f)).append('\n');
        for (Locked l : Locked.values()) b.append(l.key).append(": desligado · ").append(l.why).append('\n');
        for (String n : notes) b.append("aviso: ").append(n).append('\n');
        return b.toString().trim();
    }
}
