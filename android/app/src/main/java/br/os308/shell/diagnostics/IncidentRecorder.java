package br.os308.shell.diagnostics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Grava incidentes como snapshot da janela do ring ao redor do gatilho. Chamado só pela thread do {@link BlackBoxBus}.
 * Incidente pendente fecha quando o relógio passa de gatilho+depois; durante ré o fechamento é adiado (sem I/O pesado).
 */
public final class IncidentRecorder {
    public static final int MAX_PENDING = 8;
    public static final int MAX_KEPT = 8;

    public static final class Incident {
        public final IncidentTrigger trigger;
        public final long triggerMonoMs;
        public final long triggerWallMs;
        public final String detail;
        /** Eventos em ordem monotônica não decrescente dentro de [trigger-antes, trigger+depois]. */
        public final List<BlackBoxEvent> events;
        Incident(IncidentTrigger t, long mono, long wall, String detail, List<BlackBoxEvent> ev) {
            trigger = t; triggerMonoMs = mono; triggerWallMs = wall; this.detail = detail; events = ev;
        }
    }

    public interface Sink { void onIncident(Incident incident); }

    private static final class Pending {
        final IncidentTrigger trigger; final long mono; final long wall; final String detail;
        Pending(IncidentTrigger t, long mono, long wall, String d) { trigger = t; this.mono = mono; this.wall = wall; detail = d; }
    }

    private final BlackBoxRing ring;
    private final long beforeMs;
    private final long afterMs;
    private final Sink sink;
    private final List<Pending> pending = new ArrayList<Pending>();
    private final List<Incident> kept = new ArrayList<Incident>();
    private long droppedPending;

    public IncidentRecorder(BlackBoxRing ring, long beforeMs, long afterMs, Sink sink) {
        if (ring == null || beforeMs < 0 || afterMs < 0) throw new IllegalArgumentException("invalid");
        this.ring = ring; this.beforeMs = beforeMs; this.afterMs = afterMs; this.sink = sink;
    }

    synchronized void open(IncidentTrigger t, long mono, long wall, String detail) {
        if (pending.size() >= MAX_PENDING) { droppedPending++; return; }
        pending.add(new Pending(t, mono, wall, BlackBoxRedactor.redact(detail)));
    }

    /** Fecha pendentes vencidos (nowMono). Em ré ou force=false só adia. */
    synchronized void tick(long nowMono, boolean reversing, boolean force) {
        if (reversing) return;
        for (int i = 0; i < pending.size(); ) {
            Pending p = pending.get(i);
            if (force || nowMono >= p.mono + afterMs) {
                pending.remove(i);
                List<BlackBoxEvent> ev = ring.snapshot(p.mono - beforeMs, p.mono + afterMs);
                Incident inc = new Incident(p.trigger, p.mono, p.wall, p.detail, ev);
                if (kept.size() >= MAX_KEPT) kept.remove(0);
                kept.add(inc);
                if (sink != null) { try { sink.onIncident(inc); } catch (Throwable ignored) { } }
            } else i++;
        }
    }

    public synchronized List<Incident> incidents() { return Collections.unmodifiableList(new ArrayList<Incident>(kept)); }
    public synchronized int pendingCount() { return pending.size(); }
    public synchronized long droppedPendingCount() { return droppedPending; }
}
