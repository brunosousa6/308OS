package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * Memória do enlace OBD, pura e sincronizada: estado, geração e PRAZOS monotônicos. Os prazos (graça de 20 s pós-ACC,
 * 15 s pós-Broken pipe, backoff de vaga presa) vivem aqui e não em campos soltos do provedor, para sobreviver a
 * transições de estado e à recriação do provedor ({@link #inheritFrom}; reloadObd cria um provedor novo com o antigo
 * ainda fechando). Relógio = o monotônico do chamador.
 */
public final class ObdLink {
    public static final long NONE = Long.MIN_VALUE;
    private static final int HISTORY = 24;

    private ObdLinkState state = ObdLinkState.STANDBY;
    private ObdCause cause = ObdCause.UNKNOWN;
    private long generation;
    private long holdUntil = NONE;
    private ObdCause holdCause = ObdCause.UNKNOWN;
    private long blockedGen = NONE;
    private final GocSppGate gate = new GocSppGate();
    private final List<String> history = new ArrayList<>();
    private int transitions;

    public synchronized ObdLinkState state() { return state; }

    public synchronized ObdCause cause() { return cause; }

    public synchronized long generation() { return generation; }

    public GocSppGate gate() { return gate; }

    /** Muda o estado (e a causa); registra só mudanças de estado. true = o estado mudou. */
    public synchronized boolean to(ObdLinkState s, ObdCause c, long now) {
        boolean changed = s != state;
        state = s;
        cause = c == null ? ObdCause.UNKNOWN : c;
        if (changed) {
            transitions++;
            if (history.size() >= HISTORY) history.remove(0);
            history.add(now + " " + s + (cause == ObdCause.UNKNOWN ? "" : " " + cause));
        }
        return changed;
    }

    /** Nova geração (ciclo de ACC, reinício da GOC): resultados de gerações antigas serão descartados. */
    public synchronized long newGeneration() { return ++generation; }

    /** Proíbe connect até {@code until} (só estende; nunca encurta um prazo já existente). */
    public synchronized void holdConnectUntil(long until, ObdCause why) {
        if (holdUntil == NONE || until > holdUntil) {
            holdUntil = until;
            holdCause = why == null ? ObdCause.UNKNOWN : why;
        }
    }

    /** ms restantes de espera obrigatória em {@code now} (0 = livre). */
    public synchronized long holdRemaining(long now) {
        if (holdUntil == NONE) return 0;
        long r = holdUntil - now;
        if (r <= 0) {
            holdUntil = NONE;
            return 0;
        }
        return r;
    }

    public synchronized ObdCause holdCause() { return holdCause; }

    /**
     * Operação de socket ABANDONADA ainda viva (prazo esgotou): BLOCKED até uma NOVA geração (ACC / reinício da GOC) e a
     * pendente ter voltado. Guardado aqui (herdado na recriação do provedor), não no transporte.
     */
    public synchronized void blockUntilNewGeneration() { if (blockedGen == NONE) blockedGen = generation; }

    /**
     * Ainda bloqueado? Sai de BLOCKED só se a geração avançou desde que bloqueou E a operação pendente voltou
     * ({@code pendingAlive}=false). Sem fonte de geração (mcu_state desconhecido) só um Broken pipe avança: pode ficar
     * bloqueado até o processo reiniciar (decisão para o arquiteto).
     */
    public synchronized boolean blockedNow(boolean pendingAlive) {
        if (blockedGen == NONE) return false;
        if (generation > blockedGen && !pendingAlive) {
            blockedGen = NONE;
            return false;
        }
        return true;
    }

    /** Cancela a espera se ela tiver esta causa (ex.: vaga SPP presa some quando a GOC reinicia numa nova geração). */
    public synchronized void clearHold(ObdCause why) {
        if (holdUntil != NONE && holdCause == why) holdUntil = NONE;
    }

    public synchronized int transitionCount() { return transitions; }

    /** Últimas transições, sem dados sensíveis (só tempo monotônico, estado e causa). */
    public synchronized List<String> history() { return new ArrayList<>(history); }

    /**
     * O provedor novo herda do antigo: prazos, geração e porta da GOC (graça pós-ACC). O estado recomeça em STANDBY
     * (nenhum socket é herdado).
     */
    public void inheritFrom(ObdLink from) {
        if (from == null || from == this) return;
        long g, hu, bg;
        ObdCause hc;
        synchronized (from) {
            g = from.generation;
            hu = from.holdUntil;
            hc = from.holdCause;
            bg = from.blockedGen;
        }
        synchronized (this) {
            if (g > generation) generation = g;
            if (bg != NONE && blockedGen == NONE) blockedGen = bg;
            if (hu != NONE && (holdUntil == NONE || hu > holdUntil)) {
                holdUntil = hu;
                holdCause = hc;
            }
        }
        gate.inheritFrom(from.gate);
    }
}
