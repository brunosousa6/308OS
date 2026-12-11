package br.os308.shell.media;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Estado e perfil do áudio NATIVO da central (spec Cockpit V3 §5.4-5.6). EMBRULHA o que já existe, sem pilha paralela:
 * leitura = {@link NwdEqBaseline} (chaves de Settings.System, SOMENTE leitura); comandos = {@link NwdMediaGuard.Command#eqSetAudioParam}
 * (tx 6 tipado) que passam, um a um, pelo {@link NwdMediaGuard} e pelo {@link NwdMediaBinderLink} via a porta {@link Sender}.
 * Sem android.* (portas injetadas): testável na JVM. NUNCA grava Settings.System (o Reader não tem método de escrita), nunca
 * envia tx 31 (ver {@link #bandsNote}), nunca age sozinho: só {@link #apply()}/{@link #restorePrevious()} por toque explícito.
 *
 * <p>Quatro níveis por controle (não se misturam; só o último exige o usuário):
 * <ol>
 *   <li><b>solicitado</b>: o comando foi montado e o valor pedido está em {@link ControlStatus#requested};</li>
 *   <li><b>aceito pelo serviço</b>: o transact voltou sem recusa do guarda nem falha (o serviço engole exceções do
 *       {@code Hardware.setAudioParamArm}, então isto NÃO prova nada no hardware);</li>
 *   <li><b>publicado de volta</b>: a leitura de volta (Settings.System) mostra o valor pedido;</li>
 *   <li><b>efeito confirmado</b>: SÓ pelo botão do usuário ({@link #confirmEffect()}), depois de ouvir. Fica "não confirmado" até lá.</li>
 * </ol>
 *
 * <p>Dois perfis, ambos persistidos em arquivos PRÓPRIOS (nunca no da referência "como estava" do {@link NwdEqReference}):
 * "Meu som — Peugeot 308" (instantâneo lido do estado real) e "som anterior" (cópia gravada ANTES de cada aplicação).
 * O perfil de referência acústica de 31 pontos ({@link NwdReferenceProfile}) continua só referência: não entra aqui.
 */
public final class NativeAudioStateRepository {
    public static final String PROFILE_NAME = "Meu som — Peugeot 308";
    /** Intervalo entre comandos (o guarda exige &gt;= {@link NwdMediaGuard#EQ_MIN_INTERVAL_MS}). */
    public static final long GAP_MS = 150;
    /** Espera antes da leitura de volta. */
    public static final long READBACK_MS = 1500;

    /** Controles tx 6 do escopo do guarda (ADR-008), na ordem de exibição. */
    public enum Control {
        PRESET(5, "Preset", NwdEqBaseline.K_EQ), BASS(2, "Graves", NwdEqBaseline.K_BASS), TENOR(1, "Médios", NwdEqBaseline.K_TENOR),
        TREBLE(0, "Agudos", NwdEqBaseline.K_TREBLE), HEAVY(7, "Grave pesado", NwdEqBaseline.K_HEAVY),
        FADER(12, "Fader", NwdEqBaseline.K_FADER), BALANCE(13, "Balanço", NwdEqBaseline.K_BALANCE),
        LOUDNESS(17, "Loudness", NwdEqBaseline.K_LOUDNESS);

        public final int type;
        public final String label, key;

        Control(int type, String label, String key) {
            this.type = type;
            this.label = label;
            this.key = key;
        }

        boolean isTone() { return this == BASS || this == TENOR || this == TREBLE; }
    }

    /** Bandas DSP (tx 31, 11..20) e as chaves de Settings.System que as publicam (SettingTableKey.java:82-94; DspAudioManager.java:37-46). */
    public static final String[] BAND_KEYS = {"dsp_eq_32hz", "dsp_eq_64hz", "dsp_eq_125hz", "dsp_eq_250hz", "dsp_eq_500hz",
            "dsp_eq_1khz", "dsp_eq_2Khz", "dsp_eq_4Khz", "dsp_eq_8Khz", "dsp_eq_16Khz"};
    public static final String[] BAND_HZ = {"32 Hz", "64 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz"};

    // ---- portas

    /** Leitura de Settings.System. Não existe método de escrita de propósito. */
    public interface Reader {
        NwdEqBaseline baseline();

        NwdMediaGuard.Snapshot snapshot();

        /** Chave numérica de Settings.System (null = ausente ou não numérica). */
        Integer setting(String key);
    }

    /** Resultado de UM comando enviado pelo guarda + link. */
    public static final class SendResult {
        public final boolean accepted, fatal;
        public final String detail;

        public SendResult(boolean accepted, boolean fatal, String detail) {
            this.accepted = accepted;
            this.fatal = fatal;
            this.detail = detail == null ? "" : detail;
        }
    }

    /** Envia UM comando (bloqueante, fora da main). Em produção: {@code NwdMediaControl#eqSendAndWait} (só tx 6). */
    public interface Sender {
        SendResult send(NwdMediaGuard.Command c);
    }

    public interface Clock {
        long now();

        void sleep(long ms);
    }

    // ---- modelo

    public enum Result { NONE, APPLIED, REFUSED, UNCONFIRMED, NO_CHANGE, NOT_SENT }

    /** Operação de UM controle numa aplicação. */
    public static final class Op {
        public Integer requested;          // solicitado
        public Boolean accepted;           // aceito pelo serviço (null = não enviado)
        public Boolean published;          // publicado de volta == solicitado (null = não conferido)
        public Integer publishedValue;
        public String detail = "";
        boolean noChange, notSent;

        public Result result() {
            if (requested == null) return Result.NONE;
            if (accepted == null) return notSent ? Result.NOT_SENT : noChange ? Result.NO_CHANGE : Result.NONE;
            if (!accepted) return Result.REFUSED;
            return Boolean.TRUE.equals(published) ? Result.APPLIED : Result.UNCONFIRMED;
        }
    }

    /** Resultado de uma aplicação/restauração (por controle). */
    public static final class Report {
        public final boolean restore;
        public final long atMs;
        public final String headline;
        public final boolean sentAnything;
        private final EnumMap<Control, Op> ops;

        Report(boolean restore, long atMs, String headline, boolean sentAnything, EnumMap<Control, Op> ops) {
            this.restore = restore;
            this.atMs = atMs;
            this.headline = headline;
            this.sentAnything = sentAnything;
            this.ops = ops;
        }

        public Op op(Control c) { return ops.get(c); }
    }

    /** Estado de UM controle para a UI. */
    public static final class ControlStatus {
        public final Control control;
        public final Integer current;           // lido agora (Settings.System)
        public final boolean supported;
        public final String supportNote;        // por que não há suporte (ou nota); "" quando suportado e sem nota
        public final Integer profileValue;      // valor do "Meu som" capturado (null = sem perfil/ausente)
        public final Op op;                     // última aplicação (null = nenhuma)
        public final boolean effectConfirmed;   // só pelo usuário

        ControlStatus(Control control, Integer current, boolean supported, String supportNote, Integer profileValue, Op op,
                      boolean effectConfirmed) {
            this.control = control;
            this.current = current;
            this.supported = supported;
            this.supportNote = supportNote;
            this.profileValue = profileValue;
            this.op = op;
            this.effectConfirmed = effectConfirmed;
        }
    }

    /** Banda DSP: SOMENTE leitura. */
    public static final class BandStatus {
        public final int band;       // 11..20 (argumento da tx 31 que NÃO é enviada)
        public final String hz, key;
        public final Integer value;  // dsp_eq_* lido agora

        BandStatus(int band, String hz, String key, Integer value) {
            this.band = band;
            this.hz = hz;
            this.key = key;
            this.value = value;
        }
    }

    /** Instantâneo completo para a tela. */
    public static final class State {
        public final long readAtMs;
        public final Integer source;
        public final String sourceLabel;
        public final boolean armOk;
        public final String blockReason;           // null = arm_ctrl_ic == 1
        public final List<ControlStatus> controls;
        public final List<BandStatus> bands;
        public final int bandsAvailable;
        public final String bandsNote;
        public final boolean hasMine, hasPrev, mineMatchesCurrent;
        public final long mineAt, prevAt;
        public final String applyBlock;            // null = pode aplicar
        public final Report last;

        State(long readAtMs, Integer source, String sourceLabel, boolean armOk, String blockReason, List<ControlStatus> controls,
              List<BandStatus> bands, int bandsAvailable, String bandsNote, boolean hasMine, boolean hasPrev,
              boolean mineMatchesCurrent, long mineAt, long prevAt, String applyBlock, Report last) {
            this.readAtMs = readAtMs;
            this.source = source;
            this.sourceLabel = sourceLabel;
            this.armOk = armOk;
            this.blockReason = blockReason;
            this.controls = controls;
            this.bands = bands;
            this.bandsAvailable = bandsAvailable;
            this.bandsNote = bandsNote;
            this.hasMine = hasMine;
            this.hasPrev = hasPrev;
            this.mineMatchesCurrent = mineMatchesCurrent;
            this.mineAt = mineAt;
            this.prevAt = prevAt;
            this.applyBlock = applyBlock;
            this.last = last;
        }

        public ControlStatus control(Control c) {
            for (ControlStatus s : controls) if (s.control == c) return s;
            return null;
        }
    }

    private final Reader reader;
    private final Sender sender;
    private final NwdEqBaselineStore mineStore, prevStore, effectStore;
    private final String build;
    private final Clock clock;
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile Report last;

    public NativeAudioStateRepository(Reader reader, Sender sender, NwdEqBaselineStore mineStore, NwdEqBaselineStore prevStore,
                                      NwdEqBaselineStore effectStore, String build, Clock clock) {
        this.reader = reader;
        this.sender = sender;
        this.mineStore = mineStore;
        this.prevStore = prevStore;
        this.effectStore = effectStore;
        this.build = build == null ? "" : build;
        this.clock = clock;
    }

    // ---- leitura

    /** Valor do controle num instantâneo (null = chave ausente). */
    static Integer valueOf(NwdEqBaseline b, Control c) {
        if (b == null) return null;
        switch (c) {
            case PRESET: return b.eq;
            case BASS: return b.bass;
            case TENOR: return b.tenor;
            case TREBLE: return b.treble;
            case HEAVY: return b.heavy;
            case FADER: return b.fader;
            case BALANCE: return b.balance;
            default: return b.loudness;
        }
    }

    /**
     * Motivo pelo qual o controle NÃO é suportado agora; null = suportado. Só usa as funções estáticas do guarda (não chama
     * {@code check}, que registraria o instante de um envio que não houve): tipo na lista, arm_ctrl_ic == 1, faixa lida e chave
     * publicada (sem ela não há leitura de volta).
     */
    static String unsupportedReason(Control c, NwdMediaGuard.Snapshot s, NwdEqBaseline cur) {
        if (!NwdMediaGuard.eqTypeAllowed(c.type)) return "fora da lista do guarda";
        String block = NwdMediaGuard.eqBlockReason(s);
        if (block != null) return block;
        if (NwdMediaGuard.eqMax(c.type, s) < 0) return "faixa não lida (mcu_max_*)";
        if (valueOf(cur, c) == null) return "a NWD não publica " + c.key;
        return null;
    }

    private static String sourceLabel(Integer src) {
        if (src == null) return "não lida";
        if (src == 0) return "Android / Bluetooth";
        if (src == 4) return "Rádio";
        return "fonte " + src;
    }

    private NwdEqBaseline.Saved loadSaved(NwdEqBaselineStore st) { return NwdEqBaseline.parse(st.load(), build); }

    private static Integer[] bandsOf(String record) {
        Integer[] out = new Integer[BAND_KEYS.length];
        if (record == null) return out;
        for (String part : record.split(";")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            String k = part.substring(0, i);
            for (int b = 0; b < BAND_KEYS.length; b++) {
                if (BAND_KEYS[b].equals(k)) {
                    try { out[b] = Integer.valueOf(part.substring(i + 1)); } catch (NumberFormatException ignored) { /* ausente */ }
                }
            }
        }
        return out;
    }

    private String record(NwdEqBaseline b, long at) {
        StringBuilder sb = new StringBuilder(b.serialize(build, at));
        for (int i = 0; i < BAND_KEYS.length; i++) {
            Integer v = reader.setting(BAND_KEYS[i]);
            if (v != null) sb.append(';').append(BAND_KEYS[i]).append('=').append(v.intValue());
        }
        return sb.toString();
    }

    private Map<String, Integer> confirmedPairs() {
        Map<String, Integer> m = new HashMap<>();
        String rec = effectStore.load();
        if (rec == null) return m;
        boolean ok = false;
        for (String part : rec.split(";")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            String k = part.substring(0, i), v = part.substring(i + 1);
            if (k.equals("build")) ok = v.equals(build.replace(';', '_').replace('=', '_'));
            else if (!k.equals("v") && !k.equals("at")) {
                try { m.put(k, Integer.valueOf(v)); } catch (NumberFormatException ignored) { /* ignora */ }
            }
        }
        return ok ? m : new HashMap<String, Integer>();
    }

    /** Instantâneo atual: leitura fresca de Settings.System (somente leitura) + perfis salvos + última aplicação. */
    public State state() {
        NwdMediaGuard.Snapshot s = reader.snapshot();
        NwdEqBaseline cur = reader.baseline();
        NwdEqBaseline.Saved mine = loadSaved(mineStore);
        NwdEqBaseline.Saved prev = loadSaved(prevStore);
        Report rep = last;
        Map<String, Integer> confirmed = confirmedPairs();
        List<ControlStatus> cs = new ArrayList<>();
        for (Control c : Control.values()) {
            String why = unsupportedReason(c, s, cur);
            Integer now = valueOf(cur, c);
            boolean eff = now != null && now.equals(confirmed.get(c.key));
            String note = why == null ? "" : why;
            if (why == null && c.isTone() && cur.eq != null && cur.eq.intValue() != 0) {
                note = "definido pelo preset " + cur.eq + " (o valor lido é do ajuste personalizado)";
            }
            cs.add(new ControlStatus(c, now, why == null, note, mine == null ? null : valueOf(mine.baseline, c),
                    rep == null ? null : rep.op(c), eff));
        }
        List<BandStatus> bs = new ArrayList<>();
        int avail = 0;
        for (int i = 0; i < BAND_KEYS.length; i++) {
            Integer v = reader.setting(BAND_KEYS[i]);
            if (v != null) avail++;
            bs.add(new BandStatus(11 + i, BAND_HZ[i], BAND_KEYS[i], v));
        }
        String arm = NwdMediaGuard.eqBlockReason(s);
        boolean same = mine != null && NwdEqBaseline.mismatches(mine.baseline, cur).isEmpty();
        String block = applyBlockReason(mine, arm, cur);
        return new State(clock.now(), s.currentSource, sourceLabel(s.currentSource), arm == null, arm,
                Collections.unmodifiableList(cs), Collections.unmodifiableList(bs), avail, bandsNote(s, cur, avail),
                mine != null, prev != null, same, mine == null ? 0 : mine.savedAtMs, prev == null ? 0 : prev.savedAtMs, block, rep);
    }

    private static String applyBlockReason(NwdEqBaseline.Saved mine, String arm, NwdEqBaseline cur) {
        if (mine == null) return "sem perfil capturado (capture o som atual primeiro)";
        if (arm != null) return arm;
        if (cur == null || cur.isEmpty()) return "a NWD não publica o ajuste atual (leitura vazia)";
        return null;
    }

    /**
     * Por que as bandas DSP (tx 31, bandas 11..20) são só leitura. NÃO é correspondência com os 31 pontos do perfil de referência
     * nem com o EQ de 32 bandas da tela NWD (docs/research/AUDIO_NATIVE_PATH.md §3): são 10 oitavas (32 Hz..16 kHz); no ramo
     * arm_ctrl_ic a tx 31 força o preset 0 e recalcula agudos/graves pela soma das bandas (DspAudioManager.java:104-144).
     */
    static String bandsNote(NwdMediaGuard.Snapshot s, NwdEqBaseline cur, int available) {
        StringBuilder b = new StringBuilder("Somente leitura (10 bandas, não são os 31 pontos do perfil nem as 32 bandas da tela NWD). ")
                .append("Não enviadas: a tx 31 força o preset personalizado e recalcula agudos/graves, e o guarda não tem como desfazer. ");
        b.append(s.dspMaxEq == null ? "dsp_max_eq não publicado" : "dsp_max_eq=" + s.dspMaxEq).append("; ")
                .append(available).append("/10 bandas publicadas");
        if (cur != null && cur.eq != null && cur.eq.intValue() != 0) b.append("; o preset ").append(cur.eq).append(" está ativo (os valores lidos são do ajuste personalizado)");
        return b.append('.').toString();
    }

    // ---- captura

    /**
     * Captura o ajuste real da central como "Meu som — Peugeot 308" (substitui o anterior; ação explícita). Recusa leitura vazia
     * e falha de gravação. Limpa a confirmação de efeito (outro instantâneo).
     * @return null se gravou; senão o motivo.
     */
    public String capture() {
        NwdEqBaseline cur = reader.baseline();
        if (cur == null || cur.isEmpty()) return "a NWD não publica o ajuste atual (leitura vazia); nada capturado";
        if (!mineStore.save(record(cur, clock.now()))) return "não foi possível gravar o perfil";
        if (loadSaved(mineStore) == null) return "o perfil gravado não pôde ser relido";
        effectStore.clear();
        return null;
    }

    // ---- aplicação

    /** "Aplicar": envia o "Meu som" capturado (só controles suportados), com cópia do som atual guardada antes. */
    public Report apply() { return run(false); }

    /** "Restaurar som anterior": reenvia a cópia gravada antes da última aplicação. Sempre disponível enquanto a cópia existir. */
    public Report restorePrevious() { return run(true); }

    private Report refusedReport(boolean restore, String why) {
        Report r = new Report(restore, clock.now(), "Recusado: " + why, false, new EnumMap<Control, Op>(Control.class));
        last = r;
        return r;
    }

    private Report run(boolean restore) {
        if (!busy.compareAndSet(false, true)) return refusedReport(restore, "ocupado (aguarde a operação anterior)");
        try {
            NwdEqBaselineStore src = restore ? prevStore : mineStore;
            NwdEqBaseline.Saved target = loadSaved(src);
            if (target == null) {
                return refusedReport(restore, restore ? "não há som anterior guardado" : "sem perfil capturado");
            }
            NwdMediaGuard.Snapshot s = reader.snapshot();
            NwdEqBaseline cur = reader.baseline();                       // 1. ler
            String arm = NwdMediaGuard.eqBlockReason(s);                  // 2. compatibilidade
            if (arm != null) return refusedReport(restore, arm);
            if (cur == null || cur.isEmpty()) return refusedReport(restore, "a NWD não publica o ajuste atual (leitura vazia)");

            EnumMap<Control, Op> ops = new EnumMap<>(Control.class);
            List<Control> order = buildPlan(target.baseline, cur, s, ops);   // 4. só controles suportados
            if (order.isEmpty()) {
                int unsup = 0;
                for (Op o : ops.values()) if (o.accepted != null && !o.accepted) unsup++;
                String why = unsup > 0 ? "Nada enviado: " + unsup + " controle(s) sem suporte"
                        : restore ? "Nada a restaurar: o som atual já é o anterior" : "Nada a aplicar: o som atual já é o perfil";
                Report r = new Report(restore, clock.now(), why, false, ops);
                last = r;
                return r;
            }
            if (!restore) {                                               // 3. cópia persistente ANTES de qualquer envio
                String rec = record(cur, clock.now());
                if (!prevStore.save(rec) || loadSaved(prevStore) == null) {
                    return refusedReport(false, "não foi possível guardar o som anterior; nada foi enviado");
                }
            }
            effectStore.clear();                                          // outro estado: o efeito volta a "não confirmado"
            boolean fatal = false;
            boolean sent = false;
            for (int i = 0; i < order.size(); i++) {
                Control c = order.get(i);
                Op op = ops.get(c);
                if (fatal) { op.notSent = true; op.detail = "não enviado (falha anterior)"; continue; }
                if (sent) clock.sleep(GAP_MS);                            // intervalo entre comandos
                SendResult r = sender.send(NwdMediaGuard.Command.eqSetAudioParam(c.type, op.requested.intValue()));
                sent = true;
                op.accepted = r.accepted;
                op.detail = r.detail;
                if (r.fatal) fatal = true;
            }
            clock.sleep(READBACK_MS);                                     // 7. ler de volta
            NwdEqBaseline got = reader.baseline();
            boolean empty = got == null || got.isEmpty();
            int applied = 0, refused = 0, unconfirmed = 0;
            for (Op o : ops.values()) if (o.accepted != null && !o.accepted) refused++;
            for (Control c : order) {
                Op op = ops.get(c);
                if (op.accepted == null || !op.accepted) continue;
                Integer pv = empty ? null : valueOf(got, c);
                op.publishedValue = pv;
                op.published = empty ? null : Boolean.valueOf(pv != null && pv.equals(op.requested));
                if (Boolean.TRUE.equals(op.published)) applied++;
                else unconfirmed++;
            }
            String head = (restore ? "Restauração: " : "Aplicação: ") + applied + " publicado(s), " + unconfirmed
                    + " não confirmado(s), " + refused + " recusado(s) — efeito sonoro NÃO verificado";
            Report rep = new Report(restore, clock.now(), head, true, ops);
            last = rep;
            return rep;
        } finally {
            busy.set(false);
        }
    }

    /**
     * Monta os comandos (ordem do {@link NwdEqBaseline#restorePlan}: preset OU graves/médios/agudos, depois grave pesado, fader,
     * balanço, loudness) só para controles suportados cujo valor difere do atual. Preenche {@code ops} para TODOS os controles do
     * perfil (recusado por falta de suporte, "definido pelo preset", "já igual"). Com preset != 0 as três tonalidades não são enviadas
     * (o preset recarrega a tabela). Com preset 0 e preset atual != 0 as três são enviadas mesmo se o Settings já tiver o mesmo valor
     * (o valor lido é do ajuste personalizado, não o ativo).
     */
    static List<Control> buildPlan(NwdEqBaseline t, NwdEqBaseline cur, NwdMediaGuard.Snapshot s, EnumMap<Control, Op> ops) {
        List<Control> plan = new ArrayList<>();
        boolean presetOn = t.eq != null && t.eq.intValue() != 0;
        boolean customTarget = t.eq != null && t.eq.intValue() == 0;
        boolean curCustom = cur.eq != null && cur.eq.intValue() == 0;
        Control[] seq = {Control.PRESET, Control.TREBLE, Control.TENOR, Control.BASS, Control.HEAVY, Control.FADER, Control.BALANCE,
                Control.LOUDNESS};
        for (Control c : seq) {
            Integer tv = valueOf(t, c);
            if (tv == null) continue;
            Op op = new Op();
            op.requested = tv;
            ops.put(c, op);
            String why = unsupportedReason(c, s, cur);
            if (why == null) {
                int max = NwdMediaGuard.eqMax(c.type, s);
                if (tv.intValue() < 0 || tv.intValue() > max) why = "valor " + tv + " fora de 0.." + max;
            }
            if (why != null) { op.accepted = Boolean.FALSE; op.detail = "sem suporte: " + why; continue; }
            if (c == Control.PRESET) {
                if (!presetOn) { op.noChange = true; op.detail = "preset personalizado: definido pelas tonalidades"; continue; }
                if (cur.eq != null && cur.eq.equals(tv)) { op.noChange = true; op.detail = "já estava assim"; continue; }
            } else if (c.isTone()) {
                if (presetOn) { op.notSent = true; op.detail = "definido pelo preset " + t.eq; continue; }
                if (!customTarget) { op.notSent = true; op.detail = "preset do perfil desconhecido: tonalidades não enviadas"; continue; }
                if (curCustom && tv.equals(valueOf(cur, c))) { op.noChange = true; op.detail = "já estava assim"; continue; }
            } else if (tv.equals(valueOf(cur, c))) {
                op.noChange = true;
                op.detail = "já estava assim";
                continue;
            }
            plan.add(c);
        }
        return plan;
    }

    // ---- efeito confirmado (só o usuário)

    /**
     * O usuário OUVIU e confirma que o som mudou como esperado. Registra, para cada controle da última aplicação publicado de
     * volta, o valor confirmado (persistido; só vale enquanto o valor publicado continuar o mesmo). Antes disso o efeito é "não
     * confirmado". @return false se não há nada aplicado e publicado para confirmar.
     */
    public boolean confirmEffect() {
        Report r = last;
        if (r == null || !r.sentAnything) return false;
        StringBuilder sb = new StringBuilder("v=1;build=").append(build.replace(';', '_').replace('=', '_')).append(";at=").append(clock.now());
        int n = 0;
        for (Control c : Control.values()) {
            Op op = r.op(c);
            if (op != null && op.result() == Result.APPLIED) {
                sb.append(';').append(c.key).append('=').append(op.requested.intValue());
                n++;
            }
        }
        return n > 0 && effectStore.save(sb.toString());
    }

    /** Esquece a confirmação de efeito. */
    public void clearEffectConfirmation() { effectStore.clear(); }

    /** Há perfil capturado e válido (mesma compilação). */
    public boolean hasProfile() { return loadSaved(mineStore) != null; }

    /** Há cópia do som anterior. */
    public boolean hasPrevious() { return loadSaved(prevStore) != null; }

    /** Última aplicação/restauração desta execução (null = nenhuma). */
    public Report lastReport() { return last; }

    /** Valores das bandas gravados no "Meu som" (null por banda ausente) — só leitura, para exibição. */
    public Integer[] profileBands() {
        return bandsOf(mineStore.load());
    }
}
