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
        /** Recusa "ocupado" do {@code claim()}: outro comando em curso = o usuário está mexendo (AUTO_BOOT aborta, sem retentativa). */
        public final boolean busy;
        public final String detail;

        public SendResult(boolean accepted, boolean fatal, String detail) { this(accepted, fatal, false, detail); }

        public SendResult(boolean accepted, boolean fatal, boolean busy, String detail) {
            this.accepted = accepted;
            this.fatal = fatal;
            this.busy = busy;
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
    private final Sender sender, bootSender;
    private final NwdEqBaselineStore mineStore, prevStore, effectStore, attestStore, bootBeforeStore;
    private final String build;
    private final Clock clock;
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile Report last;
    private volatile BootResult lastBoot;

    /** Sem caminho de boot: o atestado e a cópia pré-boot ficam só em memória e {@link #applyAfterBoot} recusa (fail-closed). */
    public NativeAudioStateRepository(Reader reader, Sender sender, NwdEqBaselineStore mineStore, NwdEqBaselineStore prevStore,
                                      NwdEqBaselineStore effectStore, String build, Clock clock) {
        this(reader, sender, null, mineStore, prevStore, effectStore, new MemoryStore(), new MemoryStore(), build, clock);
    }

    /**
     * @param bootSender envio do caminho AUTOMÁTICO (em produção {@code NwdMediaControl#eqSendAndWaitBoot}: não marca intervenção manual
     *                   e não captura a referência "como estava"); null = o boot não envia
     * @param attestStore atestado do usuário (arquivo próprio {@code nwd_native_attest})
     * @param bootBeforeStore cópia do som antes de um envio automático ({@code nwd_native_boot_before}); nunca o {@code prevStore}
     */
    public NativeAudioStateRepository(Reader reader, Sender sender, Sender bootSender, NwdEqBaselineStore mineStore,
                                      NwdEqBaselineStore prevStore, NwdEqBaselineStore effectStore, NwdEqBaselineStore attestStore,
                                      NwdEqBaselineStore bootBeforeStore, String build, Clock clock) {
        this.reader = reader;
        this.sender = sender;
        this.bootSender = bootSender;
        this.mineStore = mineStore;
        this.prevStore = prevStore;
        this.effectStore = effectStore;
        this.attestStore = attestStore;
        this.bootBeforeStore = bootBeforeStore;
        this.build = build == null ? "" : build;
        this.clock = clock;
    }

    private static final class MemoryStore implements NwdEqBaselineStore {
        private String rec;
        @Override public synchronized String load() { return rec; }
        @Override public synchronized boolean save(String r) { rec = r; return true; }
        @Override public synchronized void clear() { rec = null; }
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

    public static final String RESET_SIGNATURE_MESSAGE = "preset 1 da central com loudness desligado é igual ao reset que a NWD faz ao ligar "
            + "e confundiria a restauração. Use Graves/Agudos (ajuste personalizado) ou ligue o loudness (com confirmação) e salve de novo.";
    public static final String UNREAD_SIGNATURE_MESSAGE = "preset ou loudness da central não foi lido agora; a proteção do boot exige leitura nova "
            + "(não dá para saber se é a assinatura do reset). Tente de novo.";

    /**
     * Guarda do que o boot restaura (fail-closed): leitura ausente, preset ou loudness não lido, ou a assinatura do reset da NWD
     * (preset 1 + loudness 0, {@link NativeAudioBootPolicy#resetSeen}) bloqueiam a gravação.
     * @return null se pode gravar; senão o motivo.
     */
    public static String signatureBlock(NwdEqBaseline cur) {
        if (cur == null || cur.eq == null || cur.loudness == null) return UNREAD_SIGNATURE_MESSAGE;
        if (NativeAudioBootPolicy.resetSeen(cur)) return RESET_SIGNATURE_MESSAGE;
        return null;
    }

    /**
     * Captura o ajuste real da central como "Meu som — Peugeot 308" (substitui o anterior; ação explícita). Recusa leitura vazia
     * e falha de gravação. Limpa a confirmação de efeito (outro instantâneo).
     * @return null se gravou; senão o motivo.
     */
    public String capture() { return capture(reader.baseline()); }

    /**
     * Como {@link #capture()}, mas grava EXATAMENTE a leitura {@code cur} que o chamador já validou (AU02: sem segunda leitura, logo
     * sem corrida entre o que a tela salvou e o que o boot restaura) e confere, relendo o arquivo, que os valores gravados são os de
     * {@code cur}. @return null se gravou e releu igual; senão o motivo.
     */
    public String capture(NwdEqBaseline cur) {
        if (cur == null || cur.isEmpty()) return "a NWD não publica o ajuste atual (leitura vazia); nada capturado";
        String sig = signatureBlock(cur);                                // guarda sobre a MESMA leitura que será gravada (sem corrida)
        if (sig != null) return sig;
        if (!mineStore.save(record(cur, clock.now()))) return "não foi possível gravar o perfil";
        NwdEqBaseline.Saved back = loadSaved(mineStore);
        if (back == null) return "o perfil gravado não pôde ser relido";
        if (!sameValues(back.baseline, cur)) return "o perfil relido difere do gravado";
        effectStore.clear();
        return null;
    }

    /** Registro cru do "Meu som" (null = nenhum); para o diário de gravação AU02 poder devolver o perfil anterior. */
    public String profileRecord() { return mineStore.load(); }

    /** Devolve o registro cru anterior ({@code null} = sem perfil). Só para reverter uma gravação não concluída; não toca atestado. */
    public boolean restoreProfileRecord(String raw) {
        if (raw == null) { mineStore.clear(); return mineStore.load() == null; }
        return mineStore.save(raw) && raw.equals(mineStore.load());
    }

    /** Hash (SHA-256 hex) dos valores do "Meu som" gravado; "" se não há perfil utilizável. */
    public String profileHash() {
        NwdEqBaseline.Saved m = loadSaved(mineStore);
        return m == null ? "" : profileHash(m.baseline, build);
    }

    /** Hash canônico de um perfil (mesma função do atestado). */
    public String hashOf(NwdEqBaseline b) { return profileHash(b, build); }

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
            int[] rb = readBack(order, ops);                              // 7. ler de volta
            int applied = rb[0], unconfirmed = rb[1], refused = rb[2];
            String head = (restore ? "Restauração: " : "Aplicação: ") + applied + " publicado(s), " + unconfirmed
                    + " não confirmado(s), " + refused + " recusado(s) — efeito sonoro NÃO verificado";
            Report rep = new Report(restore, clock.now(), head, true, ops);
            last = rep;
            return rep;
        } finally {
            busy.set(false);
        }
    }

    /** Espera {@link #READBACK_MS}, relê a central e preenche publicado/valor em cada op aceita. @return {publicados, não confirmados, recusados}. */
    private int[] readBack(List<Control> order, EnumMap<Control, Op> ops) {
        clock.sleep(READBACK_MS);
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
        return new int[] {applied, unconfirmed, refused};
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
        boolean ok = n > 0 && effectStore.save(sb.toString());
        if (ok && !r.restore) attestIfWholeProfilePublished();   // perfil inteiro publicado + o usuário ouviu = atestado
        return ok;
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

    // ---- vc48: restauração opt-in ao ligar (origem AUTO_BOOT) e atestado do usuário

    /** Por que uma aplicação de boot parou (NONE = executou o plano inteiro). */
    public enum BootStop { NONE, NO_GATE, NO_PROFILE, UNSUPPORTED, NO_CHANGE, NO_REFERENCE, BACKUP_FAILED, MANUAL, INTERRUPTED, REFUSED, FAILED }

    public enum ProfileStatus { NONE, OTHER_BUILD, OK }

    /** Travas do boot, injetadas pelo coordenador. */
    public interface BootGate {
        /** null = a referência "como estava" JÁ gravada cobre o tipo (consulta, sem capturar nada); senão o motivo. */
        String referenceBlock(int type);

        /** Conferência imediatamente ANTES de cada tx 6 (inclusive o primeiro). NONE/null = pode enviar. */
        BootStop beforeSend();
    }

    /** Resultado de uma aplicação de boot. {@code report} guarda o que foi pedido/aceito/publicado (null se nada foi planejado). */
    public static final class BootResult {
        public final BootStop stop;
        public final String detail;
        public final Report report;
        public final int planned, sent, published;

        BootResult(BootStop stop, String detail, Report report, int planned, int sent, int published) {
            this.stop = stop;
            this.detail = detail == null ? "" : detail;
            this.report = report;
            this.planned = planned;
            this.sent = sent;
            this.published = published;
        }
    }

    /** Fail-closed: sem trava injetada o boot não envia. */
    public BootResult applyAfterBoot() { return applyAfterBoot(null); }

    /** Último resultado de boot desta execução (não é {@link #lastReport()}: o botão "Confirmei no som" nunca vê um envio automático). */
    public BootResult lastBoot() { return lastBoot; }

    private BootResult bootResult(BootStop stop, String detail, Report report, int planned, int sent, int published) {
        BootResult r = new BootResult(stop, detail, report, planned, sent, published);
        lastBoot = r;
        return r;
    }

    private static final class Prep {
        BootStop stop = BootStop.NONE;
        String detail = "";
        NwdEqBaseline.Saved target;
        NwdEqBaseline cur;
        List<Control> order;
        EnumMap<Control, Op> ops = new EnumMap<>(Control.class);
    }

    /** Leitura + plano + referência, SEM escrever nada. Boot é tudo-ou-nada quanto ao suporte: controle do perfil sem suporte = nada enviado. */
    private Prep bootPrep(BootGate gate) {
        Prep p = new Prep();
        if (gate == null) { p.stop = BootStop.NO_GATE; p.detail = "sem trava de boot (nada enviado)"; return p; }
        p.target = loadSaved(mineStore);
        if (p.target == null) { p.stop = BootStop.NO_PROFILE; p.detail = "sem perfil capturado desta compilação"; return p; }
        NwdMediaGuard.Snapshot s = reader.snapshot();
        p.cur = reader.baseline();
        String arm = NwdMediaGuard.eqBlockReason(s);
        if (arm != null) { p.stop = BootStop.UNSUPPORTED; p.detail = arm; return p; }
        if (p.cur == null || p.cur.isEmpty()) { p.stop = BootStop.UNSUPPORTED; p.detail = "a NWD não publica o ajuste atual (leitura vazia)"; return p; }
        p.order = buildPlan(p.target.baseline, p.cur, s, p.ops);
        // o grave pesado fica em Settings, mas a NWD não o reenvia ao hardware no boot (initVolume só manda 5, 17, 12 e 13)
        Op heavy = p.ops.get(Control.HEAVY);
        if (heavy != null && heavy.noChange && !p.order.isEmpty()) {
            heavy.noChange = false;
            heavy.detail = "";
            p.order.add(Control.HEAVY);
        }
        int unsup = 0;
        for (Op o : p.ops.values()) if (o.accepted != null && !o.accepted) unsup++;
        if (unsup > 0) { p.stop = BootStop.UNSUPPORTED; p.detail = unsup + " controle(s) do perfil sem suporte agora; nada enviado"; return p; }
        if (p.order.isEmpty()) { p.stop = BootStop.NO_CHANGE; p.detail = "o som atual já é o perfil"; return p; }
        for (Control c : p.order) {
            String why = gate.referenceBlock(c.type);
            if (why != null) { p.stop = BootStop.NO_REFERENCE; p.detail = why; return p; }
        }
        return p;
    }

    /** Só leitura: null = uma aplicação de boot agora PROSSEGUIRIA (plano não vazio, suporte e referência ok); senão o motivo. */
    public String bootDryRun(BootGate gate) {
        Prep p = bootPrep(gate);
        return p.stop == BootStop.NONE ? null : p.detail;
    }

    /**
     * Aplica o perfil do usuário depois de o coordenador provar que é seguro (origem AUTO_BOOT). Diferenças em relação a
     * {@link #apply()}: NUNCA grava {@code nwd_native_prev} (cópia manual do usuário), nunca altera {@code mine}, nunca limpa nem
     * grava o efeito/atestado e não preenche {@link #lastReport()}. Guarda a cópia do som atual em {@code nwd_native_boot_before}
     * (save + releitura; falhou = zero envios). Antes de CADA tx 6 chama {@code gate.beforeSend()}; qualquer recusa, "ocupado" ou
     * falha aborta os restantes (sem retentativa). Envia só pelo {@code bootSender}.
     */
    public BootResult applyAfterBoot(BootGate gate) {
        if (!busy.compareAndSet(false, true)) return bootResult(BootStop.MANUAL, "ocupado: o usuário está aplicando agora", null, 0, 0, 0);
        try {
            if (bootSender == null) return bootResult(BootStop.NO_GATE, "sem remetente de boot (nada enviado)", null, 0, 0, 0);
            Prep p = bootPrep(gate);
            if (p.stop != BootStop.NONE) {
                Report rep = p.ops.isEmpty() ? null : new Report(false, clock.now(), "Boot: " + p.detail, false, p.ops);
                return bootResult(p.stop, p.detail, rep, p.order == null ? 0 : p.order.size(), 0, 0);
            }
            List<Control> order = p.order;
            if (!bootBeforeStore.save(record(p.cur, clock.now())) || loadSaved(bootBeforeStore) == null) {
                return bootResult(BootStop.BACKUP_FAILED, "não foi possível guardar o som anterior ao boot; nada enviado", null, order.size(), 0, 0);
            }
            BootStop stop = BootStop.NONE;
            String detail = "";
            int sentN = 0;
            for (int i = 0; i < order.size(); i++) {
                Control c = order.get(i);
                Op op = p.ops.get(c);
                if (stop != BootStop.NONE) { op.notSent = true; op.detail = "não enviado (" + detail + ")"; continue; }
                if (sentN > 0) clock.sleep(GAP_MS);
                BootStop g = gate.beforeSend();                           // ré/chamada/NWD/intervenção: logo antes de CADA tx 6
                if (g != null && g != BootStop.NONE) {
                    stop = g;
                    detail = "interrompido antes de enviar " + c.label;
                    op.notSent = true;
                    op.detail = "não enviado (" + detail + ")";
                    continue;
                }
                SendResult r = bootSender.send(NwdMediaGuard.Command.eqSetAudioParam(c.type, op.requested.intValue()));
                sentN++;
                op.accepted = r.accepted;
                op.detail = r.detail;
                if (!r.accepted) {
                    stop = r.busy ? BootStop.MANUAL : r.fatal ? BootStop.FAILED : BootStop.REFUSED;
                    detail = r.detail;
                }
            }
            int applied = 0, unconfirmed = 0, refused = 0;
            if (sentN > 0) {
                int[] rb = readBack(order, p.ops);
                applied = rb[0]; unconfirmed = rb[1]; refused = rb[2];
            }
            String head = "Boot: " + applied + " publicado(s), " + unconfirmed + " não confirmado(s), " + refused
                    + " recusado(s) — efeito sonoro NÃO verificado";
            return bootResult(stop, detail, new Report(false, clock.now(), head, sentN > 0, p.ops), order.size(), sentN, applied);
        } finally {
            busy.set(false);
        }
    }

    // ---- atestado do usuário (nwd_native_attest)

    /** Origem do atestado: o usuário ajustou no app NWD, ouviu e confirmou (nada enviado pelo 308OS). */
    public static final String ORIGIN_HEARD_NATIVE = "USER_HEARD_NATIVE";
    /** Origem: o 308OS aplicou o perfil inteiro e o usuário confirmou depois de ouvir. */
    public static final String ORIGIN_APPLIED_308OS = "USER_APPLIED_308OS";

    /** Atestado válido: hash dos valores do perfil, compilação e quando/como o usuário confirmou. */
    public static final class Attestation {
        public final long atMs;
        public final String origin, hash;

        Attestation(long atMs, String origin, String hash) {
            this.atMs = atMs;
            this.origin = origin;
            this.hash = hash;
        }
    }

    private static String cleanBuild(String b) { return b == null ? "" : b.replace(';', '_').replace('=', '_'); }

    private static boolean sameValues(NwdEqBaseline a, NwdEqBaseline b) {
        return java.util.Objects.equals(a.eq, b.eq) && java.util.Objects.equals(a.treble, b.treble) && java.util.Objects.equals(a.tenor, b.tenor)
                && java.util.Objects.equals(a.bass, b.bass) && java.util.Objects.equals(a.heavy, b.heavy)
                && java.util.Objects.equals(a.fader, b.fader) && java.util.Objects.equals(a.balance, b.balance)
                && java.util.Objects.equals(a.loudness, b.loudness);
    }

    /**
     * SHA-256 (hex) dos valores normalizados do perfil (as 8 chaves dos controles, em ordem fixa, "null" se ausente) mais a
     * compilação. SEM horário e SEM bandas DSP: recapturar os mesmos valores mantém o hash; outro valor o invalida. "" se indisponível.
     */
    static String profileHash(NwdEqBaseline b, String build) {
        if (b == null) return "";
        StringBuilder sb = new StringBuilder("308os-audio-profile-v1|").append(cleanBuild(build));
        Integer[] v = {b.eq, b.treble, b.tenor, b.bass, b.heavy, b.fader, b.balance, b.loudness};
        for (int i = 0; i < v.length; i++) sb.append('|').append(NwdEqBaseline.VALUE_KEYS[i]).append('=').append(v[i] == null ? "null" : String.valueOf(v[i].intValue()));
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(java.nio.charset.Charset.forName("UTF-8")));
            StringBuilder hex = new StringBuilder();
            for (byte x : d) hex.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
        }
    }

    private Attestation parseAttest() {
        String rec = attestStore.load();
        if (rec == null) return null;
        String bd = null, hash = null, origin = "";
        long at = 0;
        boolean ver = false;
        for (String part : rec.split(";")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            String k = part.substring(0, i), val = part.substring(i + 1);
            try {
                switch (k) {
                    case "v": ver = Integer.parseInt(val) == 1; break;
                    case "build": bd = val; break;
                    case "hash": hash = val; break;
                    case "at": at = Long.parseLong(val); break;
                    case "origin": origin = val; break;
                    default: break;
                }
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (!ver || hash == null || hash.isEmpty() || !cleanBuild(build).equals(bd)) return null;
        return new Attestation(at, origin, hash);
    }

    /** O atestado de hoje, ou null se não há, é de outra compilação ou já não bate com o perfil capturado (recaptura diferente invalida). */
    public Attestation attestation() {
        Attestation a = parseAttest();
        if (a == null) return null;
        NwdEqBaseline.Saved mine = loadSaved(mineStore);
        if (mine == null) return null;
        String h = profileHash(mine.baseline, build);
        return !h.isEmpty() && h.equals(a.hash) ? a : null;
    }

    public boolean attestValid() { return attestation() != null; }

    /** Revogação explícita. */
    public void revokeAttestation() { attestStore.clear(); }

    private boolean saveAttest(NwdEqBaseline profile, String origin) {
        String h = profileHash(profile, build);
        if (h.isEmpty()) return false;
        String rec = "v=1;build=" + cleanBuild(build) + ";hash=" + h + ";at=" + clock.now() + ";origin=" + origin;
        return attestStore.save(rec) && attestation() != null;
    }

    /**
     * "Ouvi e confirmei este perfil": o usuário configurou o som no app da NWD, capturou e confirma que o que ouve é o perfil.
     * Relê a central (SOMENTE leitura) e recusa se os valores diferem do perfil capturado. Não envia nada.
     * @return null se gravou o atestado; senão o motivo.
     */
    public String confirmCapturedProfile() {
        NwdEqBaseline.Saved mine = loadSaved(mineStore);
        if (mine == null) {
            return mineStore.load() == null ? "sem perfil capturado" : "o perfil capturado é de outra compilação da central; capture de novo";
        }
        NwdEqBaseline cur = reader.baseline();
        if (cur == null || cur.isEmpty()) return "a NWD não publica o ajuste atual (leitura vazia); nada confirmado";
        if (!sameValues(mine.baseline, cur)) return "a central mudou desde a captura; capture de novo o som que você ouviu";
        return saveAttest(mine.baseline, ORIGIN_HEARD_NATIVE) ? null : "não foi possível gravar a confirmação";
    }

    private void attestIfWholeProfilePublished() {
        NwdEqBaseline.Saved mine = loadSaved(mineStore);
        NwdEqBaseline cur = reader.baseline();
        if (mine != null && cur != null && !cur.isEmpty() && sameValues(mine.baseline, cur)) saveAttest(mine.baseline, ORIGIN_APPLIED_308OS);
    }

    /** Estado do perfil capturado: ausente, de outra compilação ou utilizável. */
    public ProfileStatus profileStatus() {
        if (mineStore.load() == null) return ProfileStatus.NONE;
        return loadSaved(mineStore) == null ? ProfileStatus.OTHER_BUILD : ProfileStatus.OK;
    }

    /** Valores do perfil capturado (null = sem perfil utilizável). */
    public NwdEqBaseline profileBaseline() {
        NwdEqBaseline.Saved s = loadSaved(mineStore);
        return s == null ? null : s.baseline;
    }
}
