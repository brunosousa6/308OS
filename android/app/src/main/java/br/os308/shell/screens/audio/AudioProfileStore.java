package br.os308.shell.screens.audio;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.media.NwdEqBaseline;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Perfis do 308 Audio ("Meu Som"): perfil NATIVO (tx 6) e perfil DSP gravados SEPARADOS, cada um com versão, hash e uma geração
 * anterior para reversão. Prefs PRÓPRIAS (nunca {@code core/Prefs}); aqui só há texto e uma porta {@link Storage}, então roda em JVM.
 *
 * <p>NÃO é um restaurador: nada aqui envia à central nem reaplica no boot. A restauração ao ligar continua sendo só a do
 * {@code NativeAudioBootCoordinator}, que lê o "Meu som" do {@code NativeAudioStateRepository}; a tela grava os dois (este e o do
 * repositório via capture). O perfil nativo guarda só o que o 308 Audio controla (graves, agudos, fader, balanço, loudness, preset).
 */
public final class AudioProfileStore {
    /** Versão do formato do registro. */
    public static final int FORMAT = 1;

    /** Porta de armazenamento (SharedPreferences em produção). */
    public interface Storage {
        String get(String key);

        boolean put(String key, String value);

        void remove(String key);
    }

    /** Resultado de uma gravação. */
    public static final class Result {
        public final boolean ok;
        public final int version;
        public final String message;

        Result(boolean ok, int version, String message) {
            this.ok = ok;
            this.version = version;
            this.message = message;
        }
    }

    /** Registro lido (valor + metadados). */
    public static final class Record<T> {
        public final T value;
        public final int version;
        public final long savedAtMs;
        public final String hash;

        Record(T value, int version, long savedAtMs, String hash) {
            this.value = value;
            this.version = version;
            this.savedAtMs = savedAtMs;
            this.hash = hash;
        }
    }

    static final String K_NATIVE = "native.cur", K_NATIVE_PREV = "native.prev", K_NATIVE_VER = "native.ver";
    static final String K_DSP = "dsp.cur", K_DSP_PREV = "dsp.prev", K_DSP_VER = "dsp.ver";
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private final Storage st;
    private final String build;

    public AudioProfileStore(Storage storage, String build) {
        this.st = storage;
        this.build = build == null ? "" : build;
    }

    // ---- nativo

    /** Só os campos que o 308 Audio controla: os demais (médios, grave pesado) ficam de fora de propósito. */
    public static NwdEqBaseline nativeOf(NwdEqBaseline from) {
        NwdEqBaseline n = new NwdEqBaseline();
        if (from == null) return n;
        n.eq = from.eq;
        n.treble = from.treble;
        n.bass = from.bass;
        n.fader = from.fader;
        n.balance = from.balance;
        n.loudness = from.loudness;
        return n;
    }

    /** Grava o perfil nativo (a atual vira "anterior"). Recusa a assinatura do reset do boot e perfil sem valores. */
    public Result saveNative(NwdEqBaseline profile, long nowMs) {
        NwdEqBaseline n = nativeOf(profile);
        if (n.isEmpty()) return new Result(false, 0, "Não salvo: nenhum valor lido da central.");
        String why = BootSignatureGuard.rejectReason(n);
        if (why != null) return new Result(false, 0, why);
        int ver = nextVersion(K_NATIVE_VER);
        String payload = n.serialize(build, nowMs);
        if (!write(K_NATIVE, K_NATIVE_PREV, payload, ver)) return new Result(false, 0, "Não salvo: falha ao gravar o armazenamento do app.");
        st.put(K_NATIVE_VER, String.valueOf(ver));
        return new Result(true, ver, "Perfil nativo salvo (versão " + ver + ").");
    }

    public Record<NwdEqBaseline> loadNative() { return readNative(K_NATIVE); }

    public Record<NwdEqBaseline> loadPreviousNative() { return readNative(K_NATIVE_PREV); }

    private Record<NwdEqBaseline> readNative(String key) {
        String[] r = unwrap(st.get(key));
        if (r == null) return null;
        NwdEqBaseline.Saved s = NwdEqBaseline.parse(r[2], null);
        if (s == null) return null;
        // defesa em profundidade: um registro adulterado fora da UI com a assinatura do reset também é recusado na leitura
        if (BootSignatureGuard.matchesResetSignature(s.baseline)) return null;
        return new Record<>(s.baseline, Integer.parseInt(r[0]), s.savedAtMs, r[1]);
    }

    /** Volta ao perfil nativo anterior (troca atual e anterior). false se não há anterior válido. */
    public boolean revertNative() {
        // valida o anterior ANTES de trocar: se for inválido (hash ruim ou assinatura do reset), cur/prev ficam intactos
        if (loadPreviousNative() == null) return false;
        return swap(K_NATIVE, K_NATIVE_PREV);
    }

    // ---- DSP

    public Result saveDsp(DspConfig cfg, long nowMs) {
        if (cfg == null) return new Result(false, 0, "Não salvo: sem configuração do DSP.");
        int ver = nextVersion(K_DSP_VER);
        String payload = "at=" + nowMs + "|" + cfg.toJson();
        if (!write(K_DSP, K_DSP_PREV, payload, ver)) return new Result(false, 0, "Não salvo: falha ao gravar o armazenamento do app.");
        st.put(K_DSP_VER, String.valueOf(ver));
        return new Result(true, ver, "Perfil DSP salvo (versão " + ver + ").");
    }

    public Record<DspConfig> loadDsp() { return readDsp(K_DSP); }

    public Record<DspConfig> loadPreviousDsp() { return readDsp(K_DSP_PREV); }

    private Record<DspConfig> readDsp(String key) {
        String[] r = unwrap(st.get(key));
        if (r == null) return null;
        int bar = r[2].indexOf('|');
        if (bar < 0 || !r[2].startsWith("at=")) return null;
        try {
            long at = Long.parseLong(r[2].substring(3, bar));
            DspConfig c = DspConfig.fromJson(r[2].substring(bar + 1));
            return new Record<>(c, Integer.parseInt(r[0]), at, r[1]);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public boolean revertDsp() { return swap(K_DSP, K_DSP_PREV) && loadDsp() != null; }

    // ---- confirmação de efeito (só o usuário; vale enquanto o valor publicado continuar o mesmo)

    static final String K_EFFECT = "effect.cur";

    /** O usuário OUVIU e confirma o efeito destes valores (chave de Settings.System -> valor publicado). Substitui chaves iguais. */
    public boolean confirmEffect(java.util.Map<String, Integer> keyToValue, long nowMs) {
        if (keyToValue == null || keyToValue.isEmpty()) return false;
        java.util.Map<String, Integer> all = new java.util.LinkedHashMap<>(confirmedValues());
        all.putAll(keyToValue);
        StringBuilder b = new StringBuilder("v=1;build=").append(build.replace(';', '_').replace('=', '_')).append(";at=").append(nowMs);
        for (java.util.Map.Entry<String, Integer> e : all.entrySet()) b.append(';').append(e.getKey()).append('=').append(e.getValue().intValue());
        return st.put(K_EFFECT, b.toString());
    }

    /** Valores com efeito confirmado pelo usuário nesta compilação. */
    public java.util.Map<String, Integer> confirmedValues() {
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
        String rec = st.get(K_EFFECT);
        if (rec == null) return m;
        boolean ok = false;
        String bld = null;
        java.util.Map<String, Integer> tmp = new java.util.LinkedHashMap<>();
        for (String part : rec.split(";")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            String k = part.substring(0, i), v = part.substring(i + 1);
            if (k.equals("v")) ok = v.equals("1");
            else if (k.equals("build")) bld = v;
            else if (k.equals("at")) continue;
            else {
                try { tmp.put(k, Integer.valueOf(v)); } catch (NumberFormatException e) { return new java.util.LinkedHashMap<>(); }
            }
        }
        if (!ok || bld == null || !bld.equals(build.replace(';', '_').replace('=', '_'))) return m;
        return tmp;
    }

    // ---- armazenamento: "f=1;ver=N;h=<hash12>|<payload>"

    private int nextVersion(String key) {
        int base = 0;
        try { base = Integer.parseInt(st.get(key)); } catch (RuntimeException e) { base = 0; }
        // AU02: um registro gravado cujo contador não chegou a ser atualizado (morte do processo) não pode ser reaproveitado
        Record<?> cur = key.equals(K_NATIVE_VER) ? loadNative() : key.equals(K_DSP_VER) ? loadDsp() : null;
        if (cur != null && cur.version > base) base = cur.version;
        return base + 1;
    }

    /** Versão que a PRÓXIMA gravação nativa receberá (para o diário AU02). */
    public int nextNativeVersion() { return nextVersion(K_NATIVE_VER); }

    /** Versão que a PRÓXIMA gravação do DSP receberá. */
    public int nextDspVersion() { return nextVersion(K_DSP_VER); }

    /**
     * Desfaz a gravação nativa de versão {@code ver} (AU02): se a atual é essa, volta a anterior (ou apaga se não havia) e acerta o
     * contador. Idempotente: se a atual já não é essa versão, não faz nada.
     */
    public boolean rollbackNative(int ver) { return rollback(K_NATIVE, K_NATIVE_PREV, K_NATIVE_VER, ver); }

    public boolean rollbackDsp(int ver) { return rollback(K_DSP, K_DSP_PREV, K_DSP_VER, ver); }

    private boolean rollback(String cur, String prev, String verKey, int ver) {
        String[] c = unwrap(st.get(cur));
        if (c == null || Integer.parseInt(c[0]) != ver) return false;
        String[] p = unwrap(st.get(prev));
        if (p == null) {
            st.remove(cur);
            st.remove(verKey);
            return true;
        }
        if (!st.put(cur, st.get(prev))) return false;
        st.put(verKey, p[0]);
        st.remove(prev);
        return true;
    }

    /** Mesmos valores nos campos que o 308 Audio guarda no perfil nativo (ignora hora). */
    public static boolean sameNative(NwdEqBaseline a, NwdEqBaseline b) {
        if (a == null || b == null) return a == b;
        return java.util.Objects.equals(a.eq, b.eq) && java.util.Objects.equals(a.treble, b.treble) && java.util.Objects.equals(a.bass, b.bass)
                && java.util.Objects.equals(a.fader, b.fader) && java.util.Objects.equals(a.balance, b.balance)
                && java.util.Objects.equals(a.loudness, b.loudness);
    }

    private boolean write(String cur, String prev, String payload, int ver) {
        String old = st.get(cur);
        if (old != null && unwrap(old) != null) st.put(prev, old);
        String rec = "f=" + FORMAT + ";ver=" + ver + ";h=" + hash(payload) + "|" + payload;
        return st.put(cur, rec);
    }

    private boolean swap(String cur, String prev) {
        String a = st.get(cur), b = st.get(prev);
        if (b == null || unwrap(b) == null) return false;
        if (!st.put(cur, b)) return false;
        if (a == null) st.remove(prev); else st.put(prev, a);
        return true;
    }

    /** {versão, hash, payload}; null se ausente, de outro formato ou com hash que não confere (adulterado/corrompido). */
    private static String[] unwrap(String rec) {
        if (rec == null) return null;
        int bar = rec.indexOf('|');
        if (bar < 0) return null;
        String head = rec.substring(0, bar), payload = rec.substring(bar + 1);
        String ver = null, h = null;
        boolean fmt = false;
        for (String part : head.split(";")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            String k = part.substring(0, i), v = part.substring(i + 1);
            if (k.equals("f")) fmt = v.equals(String.valueOf(FORMAT));
            else if (k.equals("ver")) ver = v;
            else if (k.equals("h")) h = v;
        }
        if (!fmt || ver == null || h == null || !h.equals(hash(payload))) return null;
        try { Integer.parseInt(ver); } catch (NumberFormatException e) { return null; }
        return new String[] {ver, h, payload};
    }

    static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(UTF8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 6; i++) b.append(String.format("%02x", d[i] & 0xFF));
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            return "nohash";
        }
    }
}
