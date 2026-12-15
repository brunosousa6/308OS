package br.os308.shell.screens.audio;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.media.NativeAudioStateRepository;
import br.os308.shell.media.NwdEqBaseline;

import java.nio.charset.Charset;

/**
 * AU02: gravação ÚNICA e versionada do "Meu Som": {@link AudioProfileStore} (o que a tela mostra) + o perfil que o
 * {@code NativeAudioBootCoordinator} restaura ao ligar ({@link NativeAudioStateRepository}, via a porta {@link Boot}). Puro (JVM).
 *
 * <p>Não é um segundo aplicador de boot: aqui nada é enviado à central; só se grava e se confere o que foi gravado.
 *
 * <p>Fases (cada uma persistida antes da seguinte; a morte do processo em qualquer ponto é recuperável por {@link #recover()}):
 * <ol>
 *   <li><b>STAGE</b>: diário {@code save.txn} com o perfil novo, o registro anterior do boot e as versões esperadas. NADA vivo muda.</li>
 *   <li><b>STORE</b>: grava o nativo e o DSP no {@link AudioProfileStore} (versão nova).</li>
 *   <li><b>COMMIT</b>: grava o perfil do boot (único ponto em que o boot passa a ver o perfil novo) e RELÊ para conferir.</li>
 *   <li><b>DONE</b>: ponteiro {@code save.committed} (id, hash, versão) e só então o diário é apagado.</li>
 * </ol>
 * Antes do COMMIT o boot continua vendo o perfil anterior. {@link #recover()} é idempotente: se o hash do perfil do boot já é o do
 * diário, avança (completa o que faltar e confirma); senão volta tudo ao anterior. Falha de gravação em qualquer fase = volta ao anterior.
 */
public final class SaveProfileCoordinator {
    static final String K_TXN = "save.txn", K_COMMITTED = "save.committed";
    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** Perfil que o boot restaura (em produção, um {@link NativeAudioStateRepository}). */
    public interface Boot {
        /** Registro cru do "Meu som" do boot (null = nenhum). */
        String mineRecord();

        /** Hash dos valores do perfil do boot; "" = nenhum. */
        String mineHash();

        /** Hash canônico de um perfil (o mesmo do atestado). */
        String hashOf(NwdEqBaseline b);

        /** Grava EXATAMENTE {@code b} e relê para conferir. @return null se ok; senão o motivo. */
        String commit(NwdEqBaseline b);

        /** Devolve o registro cru anterior (null = limpar). */
        boolean restore(String raw);
    }

    /** Adaptador de produção. */
    public static Boot bootOf(final NativeAudioStateRepository repo) {
        return new Boot() {
            @Override public String mineRecord() { return repo.profileRecord(); }

            @Override public String mineHash() { return repo.profileHash(); }

            @Override public String hashOf(NwdEqBaseline b) { return repo.hashOf(b); }

            @Override public String commit(NwdEqBaseline b) { return repo.capture(b); }

            @Override public boolean restore(String raw) { return repo.restoreProfileRecord(raw); }
        };
    }

    public enum Recovery { NONE, ROLLED_FORWARD, ROLLED_BACK, FAILED }

    /** Resultado de {@link #save}. */
    public static final class Outcome {
        public final boolean ok;
        public final int version;
        public final int dspVersion;
        public final String hash;
        public final String message;

        Outcome(boolean ok, int version, int dspVersion, String hash, String message) {
            this.ok = ok;
            this.version = version;
            this.dspVersion = dspVersion;
            this.hash = hash == null ? "" : hash;
            this.message = message;
        }
    }

    private final AudioProfileStore store;
    private final AudioProfileStore.Storage st;
    private final Boot boot;

    public SaveProfileCoordinator(AudioProfileStore store, AudioProfileStore.Storage storage, Boot boot) {
        this.store = store;
        this.st = storage;
        this.boot = boot;
    }

    // ---- gravação

    /**
     * Grava {@code live} (leitura FRESCA já validada pela tela) como "Meu Som". {@code dsp} pode ser null. Nunca declara sucesso sem
     * reler o perfil do boot; em falha deixa o perfil anterior em ambos.
     */
    public Outcome save(NwdEqBaseline live, DspConfig dsp, long now) {
        Recovery rc = recover();
        if (rc == Recovery.FAILED) return fail("Há uma gravação anterior que não pôde ser resolvida; nada foi alterado. Tente de novo.");
        NwdEqBaseline n = AudioProfileStore.nativeOf(live);
        if (n.isEmpty()) return fail("Não salvo: nenhum valor lido da central.");
        String why = BootSignatureGuard.rejectReason(n);
        if (why == null) why = NativeAudioStateRepository.signatureBlock(live);
        if (why != null) return fail(why);
        final String hash = boot.hashOf(live);
        if (hash == null || hash.isEmpty()) return fail("Não salvo: não foi possível calcular o hash do perfil.");
        final int nver = store.nextNativeVersion();
        final int dver = dsp == null ? 0 : store.nextDspVersion();
        final String old = boot.mineRecord();
        Txn t = new Txn(now, hash, now, nver, dver, live, dsp == null ? null : dsp.toJson(), old);

        if (!st.put(K_TXN, wrap(t.encode()))) return fail("Não salvo: não foi possível preparar a gravação (nada foi alterado).");

        AudioProfileStore.Result nr = store.saveNative(n, now);
        if (!nr.ok || nr.version != nver) return abort(t, nr.ok ? "versão inesperada do perfil nativo" : nr.message);
        if (dsp != null) {
            AudioProfileStore.Result dr = store.saveDsp(dsp, now);
            if (!dr.ok || dr.version != dver) return abort(t, dr.ok ? "versão inesperada do perfil DSP" : dr.message);
        }

        String err = boot.commit(live);
        if (err != null) return abort(t, err);
        if (!hash.equals(boot.mineHash())) return abort(t, "o perfil de restauração ao ligar relido não confere com o gravado");
        AudioProfileStore.Record<NwdEqBaseline> shown = store.loadNative();
        if (shown == null || shown.version != nver || !AudioProfileStore.sameNative(shown.value, n)) {
            return abort(t, "o perfil mostrado relido não confere com o gravado");
        }
        if (!markCommitted(t, nver)) return abort(t, "não foi possível confirmar a gravação");
        st.remove(K_TXN);
        return new Outcome(true, nver, dver, hash, "Meu Som gravado: nativo v" + nver + (dver > 0 ? ", DSP v" + dver : "")
                + " (hash " + shortHash(hash) + "), conferido por releitura. O boot só restaura depois da sua confirmação em \"Proteção e recuperação\".");
    }

    private Outcome fail(String m) { return new Outcome(false, 0, 0, "", m); }

    /** Volta tudo ao anterior depois de uma falha viva; se a reversão não terminar, o diário fica para {@link #recover()}. */
    private Outcome abort(Txn t, String reason) {
        boolean clean = rollback(t, true);
        if (clean) st.remove(K_TXN);
        return new Outcome(false, 0, 0, "", "Não salvo: " + reason + (clean ? ". O perfil anterior foi mantido." : ". Reversão incompleta: será refeita ao reabrir."));
    }

    /**
     * @param force true na falha VIVA (fomos nós que gravamos o perfil do boot: devolve o anterior); false na recuperação, que só
     *              devolve o anterior se o registro do boot ficou ilegível: um perfil diferente e legível é uma captura legítima de outra
     *              tela e não é apagado.
     */
    private boolean rollback(Txn t, boolean force) {
        store.rollbackNative(t.nver);
        if (t.dver > 0) store.rollbackDsp(t.dver);
        String cur = boot.mineRecord();
        if (eq(cur, t.old)) return true;
        if (!force && !boot.mineHash().isEmpty()) return true;
        return boot.restore(t.old) && eq(boot.mineRecord(), t.old);
    }

    // ---- recuperação (idempotente)

    /** Resolve uma gravação interrompida. Chamar ao abrir a tela e antes de cada gravação; seguro a qualquer momento. */
    public Recovery recover() {
        String raw = st.get(K_TXN);
        if (raw == null) return Recovery.NONE;
        Txn t = Txn.decode(unwrap(raw));
        if (t == null) {
            st.remove(K_TXN);          // diário rasgado: a escrita do diário é a primeira fase, então nada vivo havia mudado
            return Recovery.NONE;
        }
        Committed c = committed();
        if (c != null && c.id == t.id) {                 // morreu entre o ponteiro e a limpeza do diário
            st.remove(K_TXN);
            return Recovery.NONE;
        }
        String mh = boot.mineHash();
        if (!mh.isEmpty() && mh.equals(t.hash)) {         // o COMMIT aconteceu: avança
            NwdEqBaseline n = AudioProfileStore.nativeOf(t.base);
            AudioProfileStore.Record<NwdEqBaseline> shown = store.loadNative();
            if (shown == null || !AudioProfileStore.sameNative(shown.value, n)) {
                AudioProfileStore.Result r = store.saveNative(n, t.at);
                if (!r.ok) return Recovery.FAILED;
            }
            if (t.dsp != null) {
                AudioProfileStore.Record<DspConfig> d = store.loadDsp();
                if (d == null || !d.value.toJson().equals(t.dsp)) {
                    try {
                        if (!store.saveDsp(DspConfig.fromJson(t.dsp), t.at).ok) return Recovery.FAILED;
                    } catch (RuntimeException e) {
                        return Recovery.FAILED;
                    }
                }
            }
            AudioProfileStore.Record<NwdEqBaseline> now = store.loadNative();
            if (now == null || !markCommitted(t, now.version)) return Recovery.FAILED;   // a versão do ponteiro é a RELIDA, não a planejada
            st.remove(K_TXN);
            return Recovery.ROLLED_FORWARD;
        }
        if (!rollback(t, false)) return Recovery.FAILED;         // antes do COMMIT: o boot nunca viu o perfil novo
        st.remove(K_TXN);
        return Recovery.ROLLED_BACK;
    }

    // ---- consulta

    /** Perfil que a tela deve mostrar (já recuperado). null = nenhum. */
    public AudioProfileStore.Record<NwdEqBaseline> shownNative() {
        recover();
        return store.loadNative();
    }

    /**
     * "Meu Som mostrado = gravado = restaura ao ligar": versão e hash do perfil confirmado, ou o motivo da divergência.
     * Gravações anteriores a esta versão (sem ponteiro) são declaradas como não conferidas.
     */
    public String consistency() {
        recover();
        AudioProfileStore.Record<NwdEqBaseline> shown = store.loadNative();
        if (shown == null) return "sem Meu Som gravado";
        Committed c = committed();
        String mh = boot.mineHash();
        if (c == null) return "Meu Som v" + shown.version + ": gravado antes do controle de versão; salve de novo para conferir";
        if (c.nver != shown.version) return "Meu Som v" + shown.version + " diverge do último gravado conferido (v" + c.nver + ")";
        if (mh.isEmpty()) return "Meu Som v" + shown.version + ": o perfil de restauração ao ligar não existe";
        if (!mh.equals(c.hash)) return "Meu Som v" + shown.version + ": o perfil de restauração ao ligar mudou depois (hash " + shortHash(mh) + ")";
        return "Meu Som v" + shown.version + " = restaura ao ligar (hash " + shortHash(c.hash) + ")";
    }

    /** true quando mostrado, gravado e o perfil do boot são o mesmo (mesma versão e hash). */
    public boolean isConsistent() {
        recover();
        AudioProfileStore.Record<NwdEqBaseline> shown = store.loadNative();
        Committed c = committed();
        String mh = boot.mineHash();
        return shown != null && c != null && c.nver == shown.version && !mh.isEmpty() && mh.equals(c.hash);
    }

    // ---- persistência do diário e do ponteiro

    private boolean markCommitted(Txn t, int shownVersion) { return st.put(K_COMMITTED, wrap("id=" + t.id + ";hash=" + t.hash + ";nver=" + shownVersion)); }

    private static final class Committed {
        long id;
        String hash = "";
        int nver;
    }

    private Committed committed() {
        String p = unwrap(st.get(K_COMMITTED));
        if (p == null) return null;
        Committed c = new Committed();
        boolean ok = false;
        try {
            for (String part : p.split(";")) {
                int i = part.indexOf('=');
                if (i <= 0) continue;
                String k = part.substring(0, i), v = part.substring(i + 1);
                if (k.equals("id")) { c.id = Long.parseLong(v); ok = true; }
                else if (k.equals("hash")) c.hash = v;
                else if (k.equals("nver")) c.nver = Integer.parseInt(v);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return ok ? c : null;
    }

    private static final class Txn {
        final long id, at;
        final String hash;
        final int nver, dver;
        final NwdEqBaseline base;
        final String dsp, old;

        Txn(long id, String hash, long at, int nver, int dver, NwdEqBaseline base, String dsp, String old) {
            this.id = id;
            this.hash = hash;
            this.at = at;
            this.nver = nver;
            this.dver = dver;
            this.base = base;
            this.dsp = dsp;
            this.old = old;
        }

        String encode() {
            return "id=" + id + ";hash=" + hash + ";at=" + at + ";nver=" + nver + ";dver=" + dver + ";base=" + hex(base.serialize("txn", at))
                    + ";dsp=" + (dsp == null ? "-" : "+" + hex(dsp)) + ";old=" + (old == null ? "-" : "+" + hex(old));
        }

        static Txn decode(String p) {
            if (p == null) return null;
            long id = -1, at = 0;
            String hash = null, dsp = null, old = null;
            int nver = -1, dver = 0;
            NwdEqBaseline base = null;
            try {
                for (String part : p.split(";")) {
                    int i = part.indexOf('=');
                    if (i <= 0) continue;
                    String k = part.substring(0, i), v = part.substring(i + 1);
                    switch (k) {
                        case "id": id = Long.parseLong(v); break;
                        case "hash": hash = v; break;
                        case "at": at = Long.parseLong(v); break;
                        case "nver": nver = Integer.parseInt(v); break;
                        case "dver": dver = Integer.parseInt(v); break;
                        case "base": {
                            NwdEqBaseline.Saved s = NwdEqBaseline.parse(unhex(v), null);
                            base = s == null ? null : s.baseline;
                            break;
                        }
                        case "dsp": dsp = v.equals("-") ? null : unhex(v.substring(1)); break;
                        case "old": old = v.equals("-") ? null : unhex(v.substring(1)); break;
                        default: break;
                    }
                }
            } catch (RuntimeException e) {
                return null;
            }
            if (id < 0 || hash == null || hash.isEmpty() || nver < 0 || base == null) return null;
            return new Txn(id, hash, at, nver, dver, base, dsp, old);
        }
    }

    // ---- utilidades

    private static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }

    static String shortHash(String h) { return h == null ? "" : h.length() > 8 ? h.substring(0, 8) : h; }

    private static String wrap(String payload) { return "h=" + AudioProfileStore.hash(payload) + "|" + payload; }

    private static String unwrap(String rec) {
        if (rec == null) return null;
        int bar = rec.indexOf('|');
        if (bar < 0 || !rec.startsWith("h=")) return null;
        String payload = rec.substring(bar + 1);
        return rec.substring(2, bar).equals(AudioProfileStore.hash(payload)) ? payload : null;
    }

    static String hex(String s) {
        byte[] b = s.getBytes(UTF8);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
        return sb.toString();
    }

    static String unhex(String h) {
        if (h.length() % 2 != 0) throw new IllegalArgumentException("hex");
        byte[] b = new byte[h.length() / 2];
        for (int i = 0; i < b.length; i++) {
            int hi = Character.digit(h.charAt(2 * i), 16), lo = Character.digit(h.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("hex");
            b[i] = (byte) (hi * 16 + lo);
        }
        return new String(b, UTF8);
    }
}
