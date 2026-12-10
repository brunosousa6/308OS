package br.os308.shell.vehicle.command;

/**
 * Política de taxa/falha INDEPENDENTE do transporte (thread-safe; tempo injetado na base do observador de RX).
 * Regras (ADR-018 §3.3/§3.4): 1 operação em voo; no máximo 3 quadros por janela deslizante de 10 s (operação sem vagas para todos os
 * quadros é recusada INTEIRA); backoff 10/30/60 s depois de cada falha; 3 falhas seguidas desligam até o usuário religar;
 * kill switch do usuário. Padrão: DESLIGADA (o usuário precisa habilitar). Sem agendador e sem polling automático aqui.
 */
public final class CommandPolicy {
    public static final int MAX_FRAMES = 3;
    public static final long WINDOW_MS = 10_000L;
    public static final long TIMEOUT_MS = 1_000L;
    public static final int MAX_FAILURES = 3;
    private static final long[] BACKOFF_MS = {10_000L, 30_000L, 60_000L};

    public enum Refusal {
        NONE, DISABLED_BY_USER, STOPPED_AFTER_FAILURES, IN_FLIGHT, BACKOFF, RATE_BUDGET, SESSION_LIMIT
    }

    static final class Admission {
        final Refusal refusal;
        final long retryAfterMs;

        Admission(Refusal r, long retryAfterMs) {
            this.refusal = r;
            this.retryAfterMs = retryAfterMs;
        }

        boolean ok() { return refusal == Refusal.NONE; }
    }

    private final int sessionLimit;
    private final long[] stamps = new long[MAX_FRAMES];
    private int nStamps;
    private boolean enabled, inFlight, stoppedAfterFailures;
    private int failures, admitted;
    private long notBefore = Long.MIN_VALUE;

    /** @param sessionLimit máximo de operações admitidas por sessão do processo; -1 = sem limite. */
    CommandPolicy(int sessionLimit) { this.sessionLimit = sessionLimit; }

    public static CommandPolicy forRaiseTrio() { return new CommandPolicy(-1); }

    public synchronized boolean userEnabled() { return enabled; }

    /** Ação explícita do usuário (UI avançada). */
    public synchronized void enableByUser() { enabled = true; }

    /** Kill switch local: nega tudo imediatamente (operação em voo continua só até o timeout e não conta como sucesso novo). */
    public synchronized void killSwitch() { enabled = false; }

    /** Reativação pelo usuário depois de 3 falhas: zera falhas e recuo; mantém o desligamento manual. */
    public synchronized void reenableAfterFailures() {
        failures = 0;
        stoppedAfterFailures = false;
        notBefore = Long.MIN_VALUE;
    }

    public synchronized int failures() { return failures; }

    public synchronized boolean stoppedAfterFailures() { return stoppedAfterFailures; }

    synchronized Admission tryAdmit(long now, int frames) {
        if (!enabled) return new Admission(Refusal.DISABLED_BY_USER, 0);
        if (stoppedAfterFailures) return new Admission(Refusal.STOPPED_AFTER_FAILURES, 0);
        if (inFlight) return new Admission(Refusal.IN_FLIGHT, 0);
        if (now < notBefore) return new Admission(Refusal.BACKOFF, notBefore - now);
        if (sessionLimit >= 0 && admitted >= sessionLimit) return new Admission(Refusal.SESSION_LIMIT, 0);
        purge(now);
        if (frames > MAX_FRAMES || nStamps + frames > MAX_FRAMES) {
            long free = nStamps > 0 ? stamps[0] + WINDOW_MS - now : 0;
            return new Admission(Refusal.RATE_BUDGET, Math.max(free, 0));
        }
        for (int i = 0; i < frames; i++) stamps[nStamps++] = now;
        inFlight = true;
        admitted++;
        return new Admission(Refusal.NONE, 0);
    }

    private void purge(long now) {
        int k = 0;
        for (int i = 0; i < nStamps; i++) if (stamps[i] > now - WINDOW_MS) stamps[k++] = stamps[i];
        nStamps = k;
    }

    /** Fecha a operação em voo. Falha: recuo 10/30/60 s; a 3ª desliga até {@link #reenableAfterFailures()}. */
    synchronized void complete(long now, boolean success) {
        inFlight = false;
        if (success) {
            failures = 0;
            notBefore = Long.MIN_VALUE;
            return;
        }
        failures++;
        if (failures >= MAX_FAILURES) stoppedAfterFailures = true;
        notBefore = now + BACKOFF_MS[Math.min(failures, BACKOFF_MS.length) - 1];
    }

    /** Fecha sem contar falha (morte do Binder, parada de emergência): a causa não é a caixa. Mantém o orçamento já gasto. */
    synchronized void abort() { inFlight = false; }
}
