package br.os308.shell.vehicle;

import java.util.EnumSet;
import java.util.Set;

import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Quality;
import br.os308.shell.vehicle.VehicleBodyState.Status;

/**
 * Controlador PURO (sem Android) do alerta de portas/aberturas. Desacoplado do renderer e do popup.
 *
 * Entrada: {@link VehicleBodyState} + {@link UiContext} + relógio (nowMs, sempre injetado pelo chamador).
 * Saída: {@link Result} imutável (estado visual, aberturas abertas, flags). {@code result.version} só cresce
 * quando muda algo relevante ao aviso (estado, aberturas, indisponibilidade...): a UI reage a mudança de versão,
 * nunca a cada snapshot (sem alerta repetido por quadro). Flags derivadas (allClosedConfirmed/unknownPresent)
 * podem trocar a instância sem trocar a versão.
 *
 * Avaliação por NÍVEL, nunca por borda: toda chamada recalcula a partir do snapshot atual, então a retomada
 * (voltar ao Shell, trocar de tela) reavalia o estado real. Os temporizadores (debounce de abertura e
 * confirmação de fechamento) vencem em {@link #tick(long)}; o chamador agenda UM único
 * {@code postDelayed(nextWakeMs() - nowMs)} (não há loop por quadro; -1 = nada pendente).
 * RELÓGIO: todo {@code nowMs} deve estar no MESMO domínio de {@code VehicleSnapshot.timestampMs}; hoje os
 * providers usam System.currentTimeMillis() (parede), nunca SystemClock.uptimeMillis(). Por isso o agendamento
 * usa delta (wake - now), não postAtTime (que é uptime).
 *
 * Prioridade do estado visual (episódio ativo = há aberturas que acionaram o aviso e ainda não confirmadas
 * fechadas): Shell em segundo plano / app externo -> DEFERRED; ré ativa, câmera ativa ou ré desconhecida ->
 * DEFERRED; movimento ou velocidade desconhecida -> COMPACT; recolhimento manual -> COMPACT; senão EXPANDED.
 * Dados indisponíveis rebaixam EXPANDED para COMPACT e ligam {@code unavailable} (nunca "tudo fechado").
 */
public final class VehicleAlertController {

    public enum State { HIDDEN, EXPANDED, COMPACT, DEFERRED }

    public enum Motion { STOPPED, MOVING, UNKNOWN }

    public enum Reverse { INACTIVE, ACTIVE, UNKNOWN }

    /** Motivo do estado atual (diagnóstico e testes). */
    public enum Reason {
        NONE, SHELL_BACKGROUND, EXTERNAL_APP, REVERSE_ACTIVE, CAMERA_ACTIVE, REVERSE_UNKNOWN,
        MOVING, SPEED_UNKNOWN, MANUAL_COLLAPSE, DATA_UNAVAILABLE
    }

    public static final long DEFAULT_OPEN_DEBOUNCE_MS = 200;
    public static final long DEFAULT_CLOSE_CONFIRM_MS = 500;
    /** Idade máxima do snapshot (now - timestampMs) antes de ser tratado como perdido/stale. */
    public static final long DEFAULT_STALE_AFTER_MS = 5000;

    /** Contexto de UI imutável. "Parado" = velocidade conhecida e ~0; "ré inativa" = confirmada. */
    public static final class UiContext {
        public final boolean shellForeground;
        public final Motion motion;
        public final Reverse reverse;
        public final boolean cameraActive;
        public final boolean externalAppForeground;
        public final String providerId;

        public UiContext(boolean shellForeground, Motion motion, Reverse reverse, boolean cameraActive,
                         boolean externalAppForeground, String providerId) {
            this.shellForeground = shellForeground;
            this.motion = motion == null ? Motion.UNKNOWN : motion;
            this.reverse = reverse == null ? Reverse.UNKNOWN : reverse;
            this.cameraActive = cameraActive;
            this.externalAppForeground = externalAppForeground;
            this.providerId = providerId == null ? "" : providerId;
        }

        /** Derivação conservadora do snapshot: sinal nulo/stale/indisponível = UNKNOWN; parado = |v| <= 0,5 km/h. */
        public static UiContext fromSnapshot(VehicleSnapshot s, boolean shellForeground, boolean cameraActive,
                                             boolean externalAppForeground, String providerId) {
            Motion m = Motion.UNKNOWN;
            if (known(s, "speed_kmh") && s.speedKmh != null) m = s.speedKmh <= 0.5f ? Motion.STOPPED : Motion.MOVING;
            Reverse r = Reverse.UNKNOWN;
            if (known(s, "reverse") && s.reverse != null) r = s.reverse ? Reverse.ACTIVE : Reverse.INACTIVE;
            return new UiContext(shellForeground, m, r, cameraActive, externalAppForeground, providerId);
        }

        private static boolean known(VehicleSnapshot s, String id) {
            return !s.noData.contains(VehicleSnapshot.ALL_SIGNALS) && !s.noData.contains(id)
                    && !s.stale.contains(id) && !s.unavailable.contains(id);
        }
    }

    /** Saída imutável. Mesma instância enquanto nada visível mudar. */
    public static final class Result {
        public final State state;
        public final Reason reason;
        /** Aberturas confirmadas abertas (inclui as em confirmação de fechamento enquanto o aviso está visível). */
        public final int openMask;
        /** Aberturas sem estado confiável agora. */
        public final int unknownMask;
        /** Aberturas que acionaram o aviso e ainda não foram confirmadas fechadas. */
        public final int latchedMask;
        /** Dado indisponível/perdido: aberturas do aviso desconhecidas, ou nenhuma abertura com dado válido. */
        public final boolean unavailable;
        public final boolean stale;
        public final boolean unknownPresent;
        /** Todas as seis aberturas confirmadas fechadas com dado atual. Só então a UI pode dizer "tudo fechado". */
        public final boolean allClosedConfirmed;
        /** Banner compacto permitido (Shell em primeiro plano, sem app externo). */
        public final boolean bannerAllowed;
        /** Com ré/câmera/ré desconhecida: banner só em área segura, nunca sobre a imagem da câmera. */
        public final boolean safeAreaOnly;
        public final boolean simulated;
        /**
         * A NWD exibe o aviso de portas (nwd_can) com dado atual: ALGUMA abertura mudou, qual NÃO é identificada. Não é
         * "porta aberta" por abertura e não altera masks/state (o aviso por abertura continua dependendo de aberturas
         * conhecidas). Mudança aqui troca a instância mas NÃO a versão (nada a re-animar).
         */
        public final boolean doorNotice;
        public final int version;
        /** Estado para o renderer: aberturas conforme confirmadas pelo controlador; luzes/sensores como entraram. */
        public final VehicleBodyState display;

        private Result(State state, Reason reason, int openMask, int unknownMask, int latchedMask, boolean unavailable,
                       boolean stale, boolean unknownPresent, boolean allClosed, boolean banner, boolean safe,
                       boolean simulated, boolean doorNotice, int version, VehicleBodyState display) {
            this.state = state;
            this.reason = reason;
            this.openMask = openMask;
            this.unknownMask = unknownMask;
            this.latchedMask = latchedMask;
            this.unavailable = unavailable;
            this.stale = stale;
            this.unknownPresent = unknownPresent;
            this.allClosedConfirmed = allClosed;
            this.bannerAllowed = banner;
            this.safeAreaOnly = safe;
            this.simulated = simulated;
            this.doorNotice = doorNotice;
            this.version = version;
            this.display = display;
        }

        public Set<Opening> openings() {
            EnumSet<Opening> s = EnumSet.noneOf(Opening.class);
            for (Opening o : Opening.values()) if ((openMask & o.bit()) != 0) s.add(o);
            return s;
        }

        public boolean isOpen(Opening o) { return (openMask & o.bit()) != 0; }

        public String title() { return VehicleBodyState.title(openMask); }

        public boolean visible() { return state == State.EXPANDED || state == State.COMPACT; }

        private boolean sameAs(Result r) {
            return r != null && state == r.state && reason == r.reason && openMask == r.openMask
                    && unknownMask == r.unknownMask && latchedMask == r.latchedMask && unavailable == r.unavailable
                    && stale == r.stale && bannerAllowed == r.bannerAllowed && safeAreaOnly == r.safeAreaOnly && simulated == r.simulated
                    && display.sameVisual(r.display);
        }
    }

    private static final Opening[] OPS = Opening.values();
    private static final int N = OPS.length;

    private final long openDebounceMs;
    private final long closeConfirmMs;
    private final long staleAfterMs;

    // estado interno
    private final Status[] raw = new Status[N];
    private final long[] since = new long[N];
    private int latch;
    private boolean manualCollapsed;
    private boolean haveProvider;
    private String providerId = "";
    private boolean lastSimulated;
    private VehicleBodyState lastBody;
    private UiContext lastUi;
    private State shown = State.HIDDEN;
    private long wakeMs = -1;
    private int version;
    private Result result;

    public VehicleAlertController() {
        this(DEFAULT_OPEN_DEBOUNCE_MS, DEFAULT_CLOSE_CONFIRM_MS, DEFAULT_STALE_AFTER_MS);
    }

    public VehicleAlertController(long openDebounceMs, long closeConfirmMs, long staleAfterMs) {
        this.openDebounceMs = openDebounceMs;
        this.closeConfirmMs = closeConfirmMs;
        this.staleAfterMs = staleAfterMs;
        clearEpisode();
        result = new Result(State.HIDDEN, Reason.NONE, 0, VehicleBodyState.ALL_OPENINGS_MASK, 0, true, false, true, false,
                false, false, false, false, 0, VehicleBodyState.unknown());
    }

    /** Resultado mais recente (nunca nulo). */
    public Result result() { return result; }

    /** Instante em que {@link #tick(long)} precisa rodar de novo; -1 se nada pendente (nada contínuo em repouso). */
    public long nextWakeMs() { return wakeMs; }

    /** Novo snapshot e/ou contexto. Troca de provider (ou de simulado/real) limpa todo o estado anterior. */
    public Result update(VehicleBodyState body, UiContext ui, long nowMs) {
        if (body == null || ui == null) return result;
        boolean providerChanged = haveProvider && !ui.providerId.equals(providerId);
        boolean simChanged = lastBody != null && body.simulated != lastSimulated;
        if (providerChanged || simChanged) clearEpisode();
        haveProvider = true;
        providerId = ui.providerId;
        lastSimulated = body.simulated;
        lastBody = body;
        lastUi = ui;
        return evaluate(nowMs);
    }

    /** Faz vencer os temporizadores com o último snapshot/contexto. */
    public Result tick(long nowMs) {
        if (lastBody == null) return result;
        return evaluate(nowMs);
    }

    /** Recolhimento manual: COMPACT persistente até o episódio terminar. */
    public Result collapse(long nowMs) {
        manualCollapsed = true;
        return lastBody == null ? result : evaluate(nowMs);
    }

    /** Expansão manual a partir do banner (ainda sujeita às regras de contexto). */
    public Result expand(long nowMs) {
        manualCollapsed = false;
        return lastBody == null ? result : evaluate(nowMs);
    }

    /** Limpa tudo (episódio, timers, último snapshot). A versão continua crescendo. */
    public Result reset() {
        clearEpisode();
        haveProvider = false;
        lastBody = null;
        lastUi = null;
        result = new Result(State.HIDDEN, Reason.NONE, 0, VehicleBodyState.ALL_OPENINGS_MASK, 0, true, false, true,
                false, false, false, false, false, ++version, VehicleBodyState.unknown());
        return result;
    }

    private void clearEpisode() {
        for (int i = 0; i < N; i++) {
            raw[i] = Status.UNKNOWN;
            since[i] = 0;
        }
        latch = 0;
        manualCollapsed = false;
        shown = State.HIDDEN;
        wakeMs = -1;
    }

    private Result evaluate(long now) {
        final VehicleBodyState body = lastBody;
        final UiContext ui = lastUi;
        final boolean timeStale = body.timestampMs > 0 && now - body.timestampMs > staleAfterMs;
        final boolean visibleBefore = shown == State.EXPANDED || shown == State.COMPACT;

        // 1) estado efetivo por abertura e reinício do relógio de cada mudança
        int unknownRaw = 0, openRaw = 0, closedRaw = 0;
        for (int i = 0; i < N; i++) {
            Status e = timeStale ? Status.UNKNOWN : body.effective(OPS[i]);
            if (e != raw[i]) {
                raw[i] = e;
                since[i] = now;
            }
            int bit = OPS[i].bit();
            if (e == Status.UNKNOWN) unknownRaw |= bit;
            else if (e == Status.OPEN) openRaw |= bit;
            else closedRaw |= bit;
        }

        // 2) debounce de abertura (entra no conjunto que acionou) e confirmação de fechamento (sai)
        boolean pendingOpen = false;
        long wake = -1;
        for (int i = 0; i < N; i++) {
            int bit = OPS[i].bit();
            if ((latch & bit) == 0 && (openRaw & bit) != 0) {
                if (now - since[i] >= openDebounceMs) latch |= bit;
                else {
                    pendingOpen = true;
                    wake = minWake(wake, since[i] + openDebounceMs);
                }
            }
        }
        int release = 0;
        for (int i = 0; i < N; i++) {
            int bit = OPS[i].bit();
            if ((latch & bit) != 0 && (closedRaw & bit) != 0) {
                if (now - since[i] >= closeConfirmMs) release |= bit;
                else wake = minWake(wake, since[i] + closeConfirmMs);
            }
        }
        // nova abertura ainda em debounce: não encerra o aviso visível no meio da janela
        if (release == latch && release != 0 && pendingOpen && visibleBefore) release = 0;
        latch &= ~release;
        if (latch == 0) manualCollapsed = false;

        // 3) o aviso está ativo? (fechamento só pendente, sem estar visível, não acorda o aviso)
        boolean active = latch != 0 && ((latch & ~closedRaw) != 0 || visibleBefore);

        final int latchedUnknown = latch & unknownRaw;
        final boolean noValidData = unknownRaw == VehicleBodyState.ALL_OPENINGS_MASK;
        final boolean unavailable = latchedUnknown != 0 || (latch == 0 && noValidData);
        final boolean stale = timeStale || body.anyStale();

        // 4) estado visual
        State st = State.HIDDEN;
        Reason why = Reason.NONE;
        if (active) {
            if (!ui.shellForeground) { st = State.DEFERRED; why = Reason.SHELL_BACKGROUND; }
            else if (ui.externalAppForeground) { st = State.DEFERRED; why = Reason.EXTERNAL_APP; }
            else if (ui.reverse == Reverse.ACTIVE) { st = State.DEFERRED; why = Reason.REVERSE_ACTIVE; }
            else if (ui.cameraActive) { st = State.DEFERRED; why = Reason.CAMERA_ACTIVE; }
            else if (ui.reverse == Reverse.UNKNOWN) { st = State.DEFERRED; why = Reason.REVERSE_UNKNOWN; }
            else if (ui.motion == Motion.MOVING) { st = State.COMPACT; why = Reason.MOVING; }
            else if (ui.motion == Motion.UNKNOWN) { st = State.COMPACT; why = Reason.SPEED_UNKNOWN; }
            else if (manualCollapsed) { st = State.COMPACT; why = Reason.MANUAL_COLLAPSE; }
            else { st = State.EXPANDED; }
            if (unavailable && st == State.EXPANDED) { st = State.COMPACT; why = Reason.DATA_UNAVAILABLE; }
            // só falta confirmar o fechamento: nunca escalar de banner para modal por causa disso
            if ((latch & ~closedRaw) == 0 && shown == State.COMPACT && st == State.EXPANDED) { st = State.COMPACT; why = Reason.NONE; }
        }
        shown = st;
        final boolean visible = st == State.EXPANDED || st == State.COMPACT;

        // 5) agendamento: stale do snapshot só importa com algo latched/visível
        if (!timeStale && body.timestampMs > 0 && (latch != 0 || visible)) {
            wake = minWake(wake, body.timestampMs + staleAfterMs + 1);
        }
        wakeMs = wake;

        // 6) saída
        int openShown = 0;
        for (int i = 0; i < N; i++) {
            int bit = OPS[i].bit();
            if ((latch & bit) == 0 || (unknownRaw & bit) != 0) continue;
            if ((openRaw & bit) != 0 || visible) openShown |= bit;
        }
        final boolean banner = ui.shellForeground && !ui.externalAppForeground;
        final boolean safe = ui.reverse != Reverse.INACTIVE || ui.cameraActive;
        final int confirmable = body.confirmableMask();       // sem o capô quando a fonte o declara indisponível (ADR-007)
        final boolean allClosed = !timeStale && (closedRaw & confirmable) == confirmable;
        VehicleBodyState display = buildDisplay(body, openShown, unknownRaw, timeStale);
        final boolean notice = !timeStale && body.doorNotice() == VehicleBodyState.OnOff.ON;
        Result r = new Result(st, why, openShown, unknownRaw, latch, unavailable, stale, (unknownRaw & confirmable) != 0, allClosed,
                banner, safe, body.simulated, notice, version, display);
        if (!r.sameAs(result)) {
            result = new Result(st, why, openShown, unknownRaw, latch, unavailable, stale, (unknownRaw & confirmable) != 0, allClosed,
                    banner, safe, body.simulated, notice, ++version, display);
        } else if (r.allClosedConfirmed != result.allClosedConfirmed || r.unknownPresent != result.unknownPresent
                || r.doorNotice != result.doorNotice) {
            result = r; // só flags derivadas mudaram: nova instância, mesma versão (nada a re-animar)
        }
        return result;
    }

    private static VehicleBodyState buildDisplay(VehicleBodyState body, int openShown, int unknownRaw, boolean timeStale) {
        VehicleBodyState.Builder b = body.toBuilder();
        for (Opening o : OPS) {
            int bit = o.bit();
            if ((openShown & bit) != 0) b.opening(o, Status.OPEN, Quality.OK);
            else if ((unknownRaw & bit) != 0) {
                Quality q = body.quality(o);
                if (q == Quality.OK) q = timeStale ? Quality.STALE : Quality.NO_DATA;
                b.opening(o, Status.UNKNOWN, q);
            } else b.opening(o, Status.CLOSED, Quality.OK); // fechada confirmada, ou aberta ainda em debounce
        }
        return b.build();
    }

    private static long minWake(long cur, long t) { return cur < 0 || t < cur ? t : cur; }
}
