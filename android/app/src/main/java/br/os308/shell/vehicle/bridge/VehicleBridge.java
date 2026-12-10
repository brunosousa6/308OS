package br.os308.shell.vehicle.bridge;

import java.util.EnumMap;
import java.util.Map;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdTripFrame;
import br.os308.shell.vehicle.NwdTripStore;
import br.os308.shell.vehicle.RaiseConfidence;

/**
 * Vehicle Bridge v1 PASSIVA, replay-first (O-07). Recebe quadros FD da Raise já lidos (hexadecimal ou linha de logcat gravada) com
 * seus instantes, valida, e devolve {@link BridgeSignal}s tipados. ZERO TX: esta classe não tem nenhum caminho de escrita (nem em
 * serial, nem na caixa CAN); o teste {@code VehicleBridgeNoTxTest} varre o código-fonte deste pacote e falha se aparecer um.
 * Não abre dispositivo algum: quem lê (logcat, replay de arquivo) é de fora e entrega o quadro por {@link #ingestHex}.
 *
 * <p>Decodificação, grau e sentinelas vêm de {@link NwdTripFrame} e {@link RaiseConfidence} (não duplicados); a janela de validade é
 * {@link NwdTripStore#TTL_MS} no relógio MONOTÔNICO (hora civil mudando nunca rejuvenesce nem envelhece dado). Regras:
 * <ul>
 *   <li>checksum inválido, quadro truncado/com sobra, tipo fora de 0x33..0x35 e formato não FD: recusados e contados;</li>
 *   <li>ordem invertida (quadro do mesmo tipo mais antigo que o já aceito): recusado; duplicado idêntico renova a chegada;</li>
 *   <li>sessão antiga (leitor reiniciado) recusada; {@link #onAccRestart()} abre sessão nova e zera os valores até novo quadro;</li>
 *   <li>sentinela (0xFFFF, 0x1999) e campo fora da faixa = indisponível; ausente nunca vira 0;</li>
 *   <li>campo cujo grau é NÃO VERIFICADO (RaiseConfidence) sai indisponível: ver os TODO abaixo;</li>
 *   <li>fonte marcada fora do ar ({@link #setSourceDown}) = tudo daquela origem indisponível até chegar quadro novo.</li>
 * </ul>
 * Thread-safe (métodos sincronizados). O comportamento no carro é NÃO_TESTADO_CARRO / NÃO_TESTADO_AVD.
 */
public final class VehicleBridge {
    /** Resultado de uma tentativa de ingestão. */
    public enum Result {
        ACCEPTED, DUPLICATE, REJECT_MALFORMED, REJECT_NOT_FD, REJECT_LENGTH, REJECT_TYPE, REJECT_CHECKSUM, REJECT_STALE_SESSION,
        REJECT_REORDERED
    }

    private final MonoClock clock;
    private final NwdTripStore store;
    private final int[] counts = new int[Result.values().length];
    private final long[] lastAt = new long[3];
    private final Map<BridgeSignal.Origin, String> down = new EnumMap<>(BridgeSignal.Origin.class);
    private long session, minSession;
    private int accRestarts;
    private boolean afterAccRestart;

    public VehicleBridge(MonoClock clock) {
        this.clock = clock == null ? MonoClock.ELAPSED : clock;
        this.store = new NwdTripStore(this.clock);   // instância própria: a ponte não toca o repositório do app
        java.util.Arrays.fill(lastAt, Long.MIN_VALUE);
        session = minSession = store.beginSession();
    }

    /** Agora, na base monotônica da ponte (a mesma de {@code atMonoMs}). */
    public long nowMs() { return clock.nowMs(); }

    public synchronized long session() { return session; }

    // ------------------------------------------------------------------ entrada

    /** Quadro em hexadecimal chegando AGORA na sessão vigente (leitura ao vivo). */
    public synchronized Result ingestHex(String hex, long wallMs) { return ingestHex(hex, nowMs(), wallMs, session, false); }

    /**
     * Quadro com instantes explícitos (replay): {@code atMonoMs} = publicação estimada na base da ponte; {@code wallMs} só para exibir;
     * {@code sessionId} = sessão do leitor que o produziu (0 = legado, sempre aceita); {@code simulated} = fonte simulada.
     */
    public synchronized Result ingestHex(String hex, long atMonoMs, long wallMs, long sessionId, boolean simulated) {
        NwdTripFrame.Reject why = NwdTripFrame.reject(hex);
        if (why != NwdTripFrame.Reject.NONE) return count(rejectOf(why));
        NwdTripFrame f = NwdTripFrame.parse(hex);
        return f == null ? count(Result.REJECT_MALFORMED) : accept(f, atMonoMs, wallMs, sessionId, simulated);
    }

    /** Linha de logcat gravada ({@code ...distribution--1------FD...}); só quadros FD íntegros entram. */
    public synchronized Result ingestLogLine(String line, long atMonoMs, long wallMs, long sessionId, boolean simulated) {
        NwdTripFrame f = NwdTripFrame.fromLog(line);
        if (f == null) return count(Result.REJECT_MALFORMED);
        return f.fd ? accept(f, atMonoMs, wallMs, sessionId, simulated) : count(Result.REJECT_NOT_FD);
    }

    private Result accept(NwdTripFrame f, long atMono, long wallMs, long sessionId, boolean simulated) {
        if (sessionId != 0 && sessionId < minSession) return count(Result.REJECT_STALE_SESSION);
        int i = f.type - NwdTripFrame.INSTANT;
        if (atMono < lastAt[i]) return count(Result.REJECT_REORDERED);   // o store sobrescreveria com o mais velho
        Result r = store.latest(f.type) != null && store.latest(f.type).frame.hex.equals(f.hex) ? Result.DUPLICATE : Result.ACCEPTED;
        if (!store.put(f, atMono, nowMs(), wallMs, sessionId, simulated)) return count(Result.REJECT_STALE_SESSION);
        lastAt[i] = atMono;
        afterAccRestart = false;
        down.remove(BridgeSignal.Origin.RAISE_LOGCAT);   // chegou quadro: a fonte está viva
        return count(r);
    }

    private Result count(Result r) {
        counts[r.ordinal()]++;
        return r;
    }

    private static Result rejectOf(NwdTripFrame.Reject w) {
        switch (w) {
            case NOT_FD: return Result.REJECT_NOT_FD;
            case LENGTH: return Result.REJECT_LENGTH;
            case TYPE: return Result.REJECT_TYPE;
            case CHECKSUM: return Result.REJECT_CHECKSUM;
            default: return Result.REJECT_MALFORMED;
        }
    }

    // ------------------------------------------------------------------ ciclo de vida

    /**
     * Reinício da ignição/ACC (a caixa reinicia): sessão nova, valores zerados (só um quadro NOVO os devolve) e quadros da sessão
     * anterior recusados. Devolve a nova sessão para o leitor etiquetar o que entregar daqui em diante.
     */
    public synchronized long onAccRestart() {
        store.clear();
        session = minSession = store.beginSession();
        java.util.Arrays.fill(lastAt, Long.MIN_VALUE);
        accRestarts++;
        afterAccRestart = true;
        return session;
    }

    /** A origem não está entregando (ex.: serviço NWD/gocsdk indisponível): todo sinal dela fica indisponível, com o motivo. */
    public synchronized void setSourceDown(BridgeSignal.Origin origin, String reason) {
        down.put(origin, reason == null || reason.isEmpty() ? "fonte indisponível" : reason);
    }

    public synchronized void setSourceUp(BridgeSignal.Origin origin) { down.remove(origin); }

    // ------------------------------------------------------------------ saída

    /** Quantas vezes este resultado ocorreu desde o início. */
    public synchronized int countOf(Result r) { return counts[r.ordinal()]; }

    public synchronized int accRestarts() { return accRestarts; }

    /** Algum quadro íntegro chegou (nesta sessão). */
    public synchronized boolean everReceived() { return store.count() > 0; }

    /** Todos os sinais do catálogo na hora de agora. */
    public synchronized Map<BridgeSignal.Id, BridgeSignal> snapshot() {
        long now = nowMs();
        Map<BridgeSignal.Id, BridgeSignal> m = new EnumMap<>(BridgeSignal.Id.class);
        for (BridgeSignal.Id id : BridgeSignal.Id.values()) m.put(id, signal(id, now));
        return m;
    }

    public synchronized BridgeSignal signal(BridgeSignal.Id id) { return signal(id, nowMs()); }

    private BridgeSignal signal(BridgeSignal.Id id, long now) {
        final BridgeSignal.Origin o = BridgeSignal.Origin.RAISE_LOGCAT;
        final long ttl = NwdTripStore.TTL_MS;
        String dn = down.get(o);
        if (dn != null) return none(id, o, ttl, dn);
        NwdTripStore.Stamped s = store.latest(id.frameType);
        if (s == null) {
            String m = afterAccRestart ? "aguardando quadro após reinício da ACC"
                    : store.count() == 0 ? "sem resposta: nenhum quadro Raise" : "sem quadro 0x" + Integer.toHexString(id.frameType);
            return none(id, o, ttl, m);
        }
        long age = now - s.atMs;
        if (age < 0) return none(id, o, ttl, "relógio inconsistente");
        if (age > ttl) return new BridgeSignal(id, null, o, s.atMs, s.wallMs, ttl, false, BridgeSignal.Confidence.NAO_VERIFICADO, age,
                BoardModel.staleText(age), s.simulated);
        RaiseConfidence.Grade g = s.frame.grade(id.slot);
        // TODO(O-07, evidência): INST_CONSUMPTION_L100 e INST_DISTANCE_KM não têm amostra VÁLIDA (só as sentinelas 0xFFFF e 0x1999):
        // docs/research/RAISE_CAPTURE_ANALYSIS.md:128-130 e RaiseConfidence.java (grade: INST_OIL/INST_DIST = UNVERIFIED). Ficam
        // indisponíveis até haver amostra de painel (a regra abaixo promove sozinha quando RaiseConfidence mudar).
        // TODO(O-07, 2E): o formato 2E antigo nunca passou de NÃO VERIFICADO (NwdTripFrame.grade devolve UNVERIFIED): indisponível.
        if (g == RaiseConfidence.Grade.UNVERIFIED) {
            return new BridgeSignal(id, null, o, s.atMs, s.wallMs, ttl, false, BridgeSignal.Confidence.NAO_VERIFICADO, age,
                    "sem amostra válida (não verificado)", s.simulated);
        }
        Float raw = id.slot == 0 ? s.frame.oil : id.slot == 1 ? s.frame.second : s.frame.third;
        if (raw == null || raw.isNaN() || raw.isInfinite()) {
            return new BridgeSignal(id, null, o, s.atMs, s.wallMs, ttl, false, BridgeSignal.Confidence.NAO_VERIFICADO, age,
                    "campo inválido no quadro (sentinela ou fora da faixa)", s.simulated);
        }
        return new BridgeSignal(id, Double.valueOf(raw), o, s.atMs, s.wallMs, ttl, true, BridgeSignal.of(g), age, null, s.simulated);
    }

    private static BridgeSignal none(BridgeSignal.Id id, BridgeSignal.Origin o, long ttl, String why) {
        return new BridgeSignal(id, null, o, Long.MIN_VALUE, Long.MIN_VALUE, ttl, false, BridgeSignal.Confidence.NAO_VERIFICADO, -1, why, false);
    }

    /**
     * AIDL_CARINFO: NÃO existe caminho só-leitura por AIDL/broadcast/Settings para TripInfo (docs/research/NWD_TRIPINFO_RE.md:20-30,
     * confirmado no código); portanto nenhum sinal desta origem é produzido. TODO(O-07): só mudar se um doc novo mostrar um campo.
     */
    public static String aidlCarInfoStatus() {
        return "indisponível: sem caminho AIDL para TripInfo (NWD_TRIPINFO_RE.md:20)";
    }
}
