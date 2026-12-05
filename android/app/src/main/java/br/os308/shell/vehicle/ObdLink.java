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
    private boolean blocked;
    private long returnedAt = NONE;
    private int abandons;
    private boolean pendingSeen;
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

    /** Quarentena inicial depois de uma operação abandonada que voltou; dobra a cada novo abandono (teto {@link #QUARANTINE_MAX_MS}). */
    public static final long QUARANTINE_BASE_MS = 30_000;
    public static final long QUARANTINE_MAX_MS = 600_000;

    /**
     * Operação de socket ABANDONADA (prazo esgotou, thread viva): BLOCKED até a pendente VOLTAR e passar a quarentena
     * ({@link #quarantineMs()}, contada do retorno). Uma nova geração (ACC / reinício da GOC) é só um atalho para a
     * quarentena (a graça do {@link GocSppGate} continua valendo). Guardado aqui (herdado na recriação do provedor).
     */
    public synchronized void abandoned() {
        if (blocked) return;                  // já bloqueado: a mesma quarentena
        blocked = true;
        blockedGen = generation;
        returnedAt = NONE;
        abandons++;
    }

    /** Quarentena desta série de abandonos: 30 s, 60 s, 120 s ... até 10 min; {@link #connectVerified} zera a série. */
    public synchronized long quarantineMs() {
        int n = Math.max(abandons, 1) - 1;
        return n >= 5 ? QUARANTINE_MAX_MS : Math.min(QUARANTINE_BASE_MS << n, QUARANTINE_MAX_MS);
    }

    /**
     * Observa a operação de socket pendente a cada passada. Uma pendente que NÃO foi abandonada por prazo (ex.: cancelada por
     * reloadObd/close) e volta tarde fecha o socket naquele instante: a vaga SPP da GOC precisa de {@code settleMs} a partir
     * dele, senão a passada seguinte reconectaria na hora. Com abandono por prazo vale a quarentena ({@link #blockedNow}).
     */
    public synchronized void observePending(boolean pendingAlive, long now, long settleMs) {
        if (pendingAlive) {
            pendingSeen = true;
        } else if (pendingSeen) {
            pendingSeen = false;
            if (!blocked) holdConnectUntil(now + settleMs, ObdCause.SETTLING);
        }
    }

    /** CONNECTED verificado: a série de abandonos recomeça em 30 s. */
    public synchronized void connectVerified() { abandons = 0; }

    /** Há abandono em quarentena (BLOCKED por operação de socket)? */
    public synchronized boolean isBlocked() { return blocked; }

    /**
     * Ainda bloqueado? Pré-condição DURA: a pendente voltou ({@code pendingAlive}=false). Ao primeiro retorno registra
     * {@code returnedAt} e arma a quarentena como espera com causa própria ({@link ObdCause#QUARANTINE}, até
     * returnedAt+Q). Sai de BLOCKED quando now-returnedAt &gt;= Q, ou antes, se a geração avançou (atalho: limpa a espera).
     * Pendente que nunca volta: continua BLOCKED (sem reinício automático do processo).
     */
    public synchronized boolean blockedNow(boolean pendingAlive, long now) {
        if (!blocked) return false;
        if (pendingAlive) {
            returnedAt = NONE;                // voltou a existir pendente: recomeça a contagem
            if (holdCause == ObdCause.QUARANTINE) holdUntil = NONE;
            return true;
        }
        if (returnedAt == NONE) {
            returnedAt = now;
            holdConnectUntil(now + quarantineMs(), ObdCause.QUARANTINE);
        }
        if (generation > blockedGen || now - returnedAt >= quarantineMs()) {
            if (generation > blockedGen) clearHold(ObdCause.QUARANTINE);
            blocked = false;
            returnedAt = NONE;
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
        long g, hu, bg, ra;
        ObdCause hc;
        boolean bl, ps;
        int ab;
        synchronized (from) {
            g = from.generation;
            hu = from.holdUntil;
            hc = from.holdCause;
            bg = from.blockedGen;
            bl = from.blocked;
            ra = from.returnedAt;
            ab = from.abandons;
            ps = from.pendingSeen;
        }
        synchronized (this) {
            if (g > generation) generation = g;
            if (bl && !blocked) {
                blocked = true;
                blockedGen = bg;
                returnedAt = ra;
            }
            if (ab > abandons) abandons = ab;
            if (ps) pendingSeen = true;
            if (hu != NONE && (holdUntil == NONE || hu > holdUntil)) {
                holdUntil = hu;
                holdCause = hc;
            }
        }
        gate.inheritFrom(from.gate);
    }
}
