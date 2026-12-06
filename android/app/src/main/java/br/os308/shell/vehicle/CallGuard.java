package br.os308.shell.vehicle;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Política de chamada HFP, pura (sem Android, sem relógio próprio: o chamador passa instantes MONOTÔNICOS na mesma base).
 * Uma única instância por processo ({@link #shared()}) sobrevive à recriação do provedor OBD (reloadObd); os provedores só
 * se inscrevem como {@link Listener}. Recebe estados de DUAS origens (observer/polling assíncronos e a consulta síncrona de
 * cada passada) e as ordena pelo instante de leitura, que é o do chamador, em ms MONOTÔNICOS (no app, {@code MonoClock.SYSTEM} =
 * nanoTime, que NÃO conta o sono; só diferenças importam, e os prazos de reabertura vivem na mesma base do ObdLink). Um carimbo
 * mais novo não prova leitura mais nova (carimbo antes da leitura): leitura de CHAMADA um pouco mais velha que a aplicada
 * ({@link #LATE_CALL_WINDOW_MS}) ainda vale (conservador: pausa até o próximo IDLE); IDLE/UNKNOWN velhos são ignorados.
 * O teto de UNKNOWN usa relógio PRÓPRIO ({@code MonoClock.ELAPSED}, conta o sono; injetável).
 *
 * <p>Política (P0: o OBD nunca pode tocar a chamada):
 * <ul>
 *   <li>RINGING/DIALING/ACTIVE: pausa (ACTIVE não tem teto: chamada longa é legítima);</li>
 *   <li>IDLE confirmado: encerra a pausa e arma o assentamento de {@link #SETTLE_MS} (a GOC devolve a vaga SPP/HFP);</li>
 *   <li>UNKNOWN logo depois de uma chamada detectada: MANTÉM a pausa (conservador) até IDLE confirmado ou até o teto
 *       {@link #UNKNOWN_CEILING_MS}, contado da entrada em UNKNOWN;</li>
 *   <li>UNKNOWN sem chamada prévia (chave ausente / configuração nunca suportada) NÃO bloqueia o OBD.</li>
 * </ul>
 */
public final class CallGuard {
    /** Reabertura só depois deste tempo a partir do IDLE confirmado (comportamento 0.5.6). */
    public static final long SETTLE_MS = 10_000;
    /** Teto de segurança da pausa mantida por UNKNOWN (não vale para ACTIVE). */
    public static final long UNKNOWN_CEILING_MS = 600_000;
    /** Leitura de chamada até este tanto mais velha que a última aplicada ainda é aplicada (preferência conservadora). */
    public static final long LATE_CALL_WINDOW_MS = 2_000;
    private static final long NONE = Long.MIN_VALUE;

    /** Chamadas do guarda, FORA do seu monitor (podem fechar sockets). */
    public interface Listener {
        /** Entrou em pausa (primeira leitura de chamada de um episódio). */
        void onCallStart();

        /** Saiu da pausa (IDLE confirmado ou teto de UNKNOWN). */
        void onCallEnd();
    }

    private static final CallGuard SHARED = new CallGuard(MonoClock.ELAPSED);

    /** Instância única do processo. */
    public static CallGuard shared() { return SHARED; }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final MonoClock ceilingClock;
    private boolean paused;
    private CallState last = CallState.IDLE;
    private long lastObserved = NONE;
    private long unknownSince = NONE;
    private long settleUntil = NONE;
    private int episodes, lateEvents, ceilingReleases;

    /** {@code ceilingClock}: base do teto de UNKNOWN (produção: ELAPSED, que conta o sono; testes: relógio falso). */
    public CallGuard(MonoClock ceilingClock) { this.ceilingClock = ceilingClock == null ? MonoClock.ELAPSED : ceilingClock; }

    public CallGuard() { this(MonoClock.ELAPSED); }

    public boolean hasListeners() { return !listeners.isEmpty(); }

    /**
     * Reanuncia o início da chamada a quem ouve, se ainda há pausa (idempotente no ouvinte, que deduplica por episódio):
     * cobre quem religou a chave "Pausar OBD durante chamadas" no meio da chamada.
     */
    public void renotify() {
        boolean p;
        synchronized (this) { p = paused; }
        if (p) fire(true, false);
    }

    public void addListener(Listener l) { if (l != null) listeners.addIfAbsent(l); }

    public void removeListener(Listener l) { listeners.remove(l); }

    /**
     * Aplica uma leitura feita em {@code observedAtMs}. Leitura mais antiga que a última aplicada é ignorada (evento tardio).
     * @return true se a leitura foi aplicada.
     */
    public boolean onState(CallState s, long observedAtMs) {
        boolean start = false, end = false;
        synchronized (this) {
            CallState st = s == null ? CallState.UNKNOWN : s;
            if (lastObserved != NONE && observedAtMs < lastObserved) {
                lateEvents++;
                // leitura de chamada só um pouco mais velha que a vencedora (ex.: IDLE de carimbo próximo): chamada vence
                if (!(st.isCall() && lastObserved - observedAtMs <= LATE_CALL_WINDOW_MS)) return false;
                observedAtMs = lastObserved;
            }
            lastObserved = observedAtMs;
            last = st;
            if (st.isCall()) {
                unknownSince = NONE;
                settleUntil = NONE;
                if (!paused) {
                    paused = true;
                    episodes++;
                    start = true;
                }
            } else if (st == CallState.IDLE) {
                unknownSince = NONE;
                if (paused) {
                    paused = false;
                    settleUntil = observedAtMs + SETTLE_MS;
                    end = true;
                }
            } else if (paused) {   // UNKNOWN depois de chamada: mantém a pausa até IDLE ou o teto
                if (unknownSince == NONE) unknownSince = ceilingClock.nowMs();
                end = expireLocked(observedAtMs);
            }
        }
        fire(start, end);
        return true;
    }

    private boolean expireLocked(long now) {
        long ce = ceilingClock.nowMs();
        if (paused && unknownSince != NONE && ce - unknownSince >= UNKNOWN_CEILING_MS) {
            paused = false;
            ceilingReleases++;
            settleUntil = now + SETTLE_MS;
            unknownSince = NONE;
            return true;
        }
        return false;
    }

    private void fire(boolean start, boolean end) {
        if (!start && !end) return;
        for (Listener l : listeners) {
            try {
                if (start) l.onCallStart(); else l.onCallEnd();
            } catch (RuntimeException ignored) { /* um ouvinte com defeito não derruba os outros */ }
        }
    }

    /** Há pausa em {@code now}? (avalia também o teto de UNKNOWN, mesmo sem evento novo). */
    public boolean paused(long now) {
        boolean end;
        synchronized (this) {
            if (!paused) return false;
            end = expireLocked(now);
            if (!end) return true;
        }
        fire(false, true);
        return false;
    }

    /** ms que faltam do assentamento pós-chamada em {@code now} (0 = livre). Zero durante a pausa. */
    public synchronized long settleRemainingMs(long now) {
        if (paused || settleUntil == NONE) return 0;
        long r = settleUntil - now;
        if (r <= 0) {
            settleUntil = NONE;
            return 0;
        }
        return r;
    }

    public synchronized CallState lastState() { return last; }

    /** Episódios de chamada já detectados (diagnóstico/testes). */
    public synchronized int episodes() { return episodes; }

    public synchronized int lateEvents() { return lateEvents; }

    public synchronized int ceilingReleases() { return ceilingReleases; }

    /** Só para testes: volta ao estado inicial (sem ouvintes). */
    public synchronized void resetForTest() {
        listeners.clear();
        paused = false;
        last = CallState.IDLE;
        lastObserved = NONE;
        unknownSince = NONE;
        settleUntil = NONE;
        episodes = lateEvents = ceilingReleases = 0;
    }
}
