package br.os308.shell.diagnostics;

import java.util.List;

/** Adaptador do barramento e das telas para o gerente de incidentes. */
public final class IncidentRecorder {
    public static final int MAX_PENDING = 1;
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

    private final IncidentManager manager;

    public IncidentRecorder(BlackBoxRing ring, long beforeMs, long afterMs, Sink sink) {
        this(new IncidentManager(ring, beforeMs, afterMs, sink));
    }

    public IncidentRecorder(IncidentManager manager) {
        if (manager == null) throw new IllegalArgumentException("Gerente obrigatório");
        this.manager = manager;
    }

    void open(IncidentTrigger t, long mono, long wall, String detail) {
        manager.open(t, mono, wall, detail);
    }

    void tick(long nowMono, boolean reversing, boolean force) {
        manager.tick(nowMono, reversing, force);
    }

    public List<Incident> incidents() { return manager.incidents(); }
    public int pendingCount() { return manager.pendingCount(); }
    public long droppedPendingCount() { return manager.droppedPendingCount(); }
}
