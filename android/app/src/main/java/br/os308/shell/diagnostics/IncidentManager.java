package br.os308.shell.diagnostics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Captura um incidente por vez. Chamadas que gravam em disco pertencem à thread de I/O. */
public final class IncidentManager {
    public static final long PRE_MS = BlackBoxRing.DEFAULT_MAX_AGE_MS;
    public static final long POST_MS = 60_000L;
    private static final long NEAR_TRIGGER_MS = 10_000L;
    private static final int POST_MAX_BYTES = BlackBoxRing.DEFAULT_MAX_BYTES;

    public interface Scheduler {
        /** Executa a tarefa após o atraso indicado, em um executor de trabalho. */
        Cancellation schedule(Runnable task, long delayMs);
    }

    public interface Cancellation { void cancel(); }

    private enum Signal {
        BT_LOST("queda de Bluetooth"),
        NWD_BT_RESTART("reinício de nwdbt_main"),
        OBD_TIMEOUT("timeout de OBD"),
        AA_DISCONNECTED("desconexão de Android Auto"),
        LOW_VOLTAGE("tensão baixa");

        final String label;

        Signal(String label) { this.label = label; }

        static Signal fromType(String type) {
            switch (type) {
                case "BT_DISCONNECTED": case "BT_LOST": case "SPP_LOST": return BT_LOST;
                case "NWD_BT_RESTART": case "NWDBT_MAIN_RESTART": return NWD_BT_RESTART;
                case "OBD_TIMEOUT": case "OBD_AGE": return OBD_TIMEOUT;
                case "AA_DISCONNECTED": return AA_DISCONNECTED;
                case "LOW_VOLTAGE": return LOW_VOLTAGE;
                default: return null;
            }
        }
    }

    private static final class Capture {
        final String id = UUID.randomUUID().toString();
        final IncidentTrigger trigger;
        final long mono;
        final long wall;
        final String note;
        final boolean consent;
        final List<BlackBoxEvent> events;
        final EnumSet<Signal> signals = EnumSet.noneOf(Signal.class);
        Cancellation timeout;
        boolean stored;
        int postBytes;
        long postDropped;

        Capture(IncidentTrigger trigger, long mono, long wall, String note, boolean consent,
                List<BlackBoxEvent> pre) {
            this.trigger = trigger;
            this.mono = mono;
            this.wall = wall;
            this.note = note;
            this.consent = consent;
            this.events = pre;
        }

        void observe(BlackBoxEvent event) {
            if (event.monoMs < mono - NEAR_TRIGGER_MS || event.monoMs > mono + NEAR_TRIGGER_MS) return;
            Signal signal = Signal.fromType(event.type);
            if (signal != null) signals.add(signal);
        }
    }

    private final BlackBoxRing ring;
    private final BlackBoxStorage storage;
    private final BlackBoxBus.WallClock wallClock;
    private final Scheduler scheduler;
    private final BooleanSupplier savedConsent;
    private final String appVersion;
    private final long beforeMs;
    private final long afterMs;
    private final IncidentRecorder.Sink sink;
    private final List<IncidentRecorder.Incident> kept = new ArrayList<IncidentRecorder.Incident>();
    private Capture active;
    private boolean lowPower;
    private boolean paused;
    private boolean reversing;
    private long droppedTriggers;

    public IncidentManager(BlackBoxRing ring, BlackBoxStorage storage, BlackBoxBus.WallClock wallClock,
                           Scheduler scheduler, String appVersion, BooleanSupplier savedConsent) {
        this(ring, requireStorage(storage), wallClock, scheduler, appVersion, savedConsent, PRE_MS, POST_MS, null);
    }

    IncidentManager(BlackBoxRing ring, long beforeMs, long afterMs, IncidentRecorder.Sink sink) {
        this(ring, null, System::currentTimeMillis, null, "", () -> true, beforeMs, afterMs, sink);
    }

    private IncidentManager(BlackBoxRing ring, BlackBoxStorage storage, BlackBoxBus.WallClock wallClock,
                            Scheduler scheduler, String appVersion, BooleanSupplier savedConsent,
                            long beforeMs, long afterMs, IncidentRecorder.Sink sink) {
        if (ring == null || wallClock == null || beforeMs < 0 || afterMs < 0
                || (storage != null && scheduler == null)) {
            throw new IllegalArgumentException("Configuração inválida da BlackBox");
        }
        this.ring = ring;
        this.storage = storage;
        this.wallClock = wallClock;
        this.scheduler = scheduler;
        this.savedConsent = savedConsent;
        String version = appVersion == null ? "" : appVersion;
        this.appVersion = version.substring(0, Math.min(version.length(), 48)).replaceAll("[^a-zA-Z0-9.+_-]", "_");
        this.beforeMs = beforeMs;
        this.afterMs = afterMs;
        this.sink = sink;
        if (storage != null) storage.recoverOnBoot();
        ring.attach(this);
    }

    private static BlackBoxStorage requireStorage(BlackBoxStorage storage) {
        if (storage == null) throw new IllegalArgumentException("Armazenamento obrigatório");
        return storage;
    }

    public synchronized String trigger(IncidentTrigger trigger, String note) {
        return open(trigger, ring.clock().monoMs(), wallClock.wallMs(), note);
    }

    synchronized String open(IncidentTrigger trigger, long mono, long wall, String note) {
        if (trigger == null || paused) {
            droppedTriggers++;
            return null;
        }
        if (active != null && mono > active.mono + afterMs && !reversing) finish("window");
        if (active != null) {
            if (mono >= active.mono && mono <= active.mono + afterMs) {
                String detail = trigger.name();
                if (active.consent && hasConsent()) detail += " " + cleanNote(note);
                appendPost(active, new BlackBoxEvent(wall, mono, "blackbox", "INCIDENT_NOTE", detail));
            } else {
                droppedTriggers++;
            }
            return active.id;
        }

        boolean consent = hasConsent();
        List<BlackBoxEvent> pre = new ArrayList<BlackBoxEvent>();
        StringBuilder jsonl = new StringBuilder();
        for (BlackBoxEvent event : ring.snapshot(mono - beforeMs, mono)) {
            BlackBoxEvent safe = forRecording(event, consent);
            if (safe == null) continue;
            pre.add(safe);
            if (storage != null) jsonl.append(jsonLine(safe));
        }
        Capture capture = new Capture(trigger, mono, wall, consent ? cleanNote(note) : "", consent, pre);
        for (BlackBoxEvent event : pre) capture.observe(event);
        if (storage != null) {
            capture.stored = storage.beginIncident(capture.id, jsonl.toString(), manifestFields(capture, ""));
        }
        active = capture;
        if (scheduler != null) {
            capture.timeout = scheduler.schedule(() -> expire(capture),
                    Math.max(0, mono + afterMs - ring.clock().monoMs()));
        }
        return capture.id;
    }

    public synchronized boolean record(BlackBoxEvent event) {
        if (paused || event == null) return false;
        BlackBoxEvent safe = forRecording(event, hasConsent());
        if (safe == null) return false;
        boolean accepted = ring.appendBuffered(safe);
        if (active != null && event.monoMs >= active.mono && event.monoMs <= active.mono + afterMs) {
            BlackBoxEvent post = active.consent ? safe : forRecording(safe, false);
            if (post != null) appendPost(active, post);
        }
        return accepted;
    }

    public synchronized void setAccOn(boolean on) {
        if (!on) {
            paused = true;
            finish("acc_off");
        } else if (!lowPower) {
            paused = false;
        }
    }

    public synchronized void setLowPower(boolean low) {
        lowPower = low;
        if (!low) return;
        paused = true;
        if (active != null) {
            long now = ring.clock().monoMs();
            if (now >= active.mono && now <= active.mono + afterMs) {
                appendPost(active, new BlackBoxEvent(wallClock.wallMs(), now, "blackbox", "LOW_POWER", ""));
            }
            finish("low_power");
        }
    }

    public synchronized List<BlackBoxStorage.IncidentSummary> listIncidents() {
        return storage == null ? Collections.emptyList() : storage.listIncidents();
    }

    synchronized List<IncidentRecorder.Incident> incidents() {
        return Collections.unmodifiableList(new ArrayList<IncidentRecorder.Incident>(kept));
    }

    synchronized int pendingCount() { return active == null ? 0 : 1; }
    synchronized long droppedPendingCount() { return droppedTriggers; }

    synchronized void tick(long now, boolean reversing, boolean force) {
        this.reversing = reversing;
        if (active != null && !reversing && (force || (scheduler == null && now >= active.mono + afterMs))) {
            finish(force ? "shutdown" : "window");
        }
    }

    private synchronized void expire(Capture expected) {
        if (active == expected) finish("window");
    }

    private void appendPost(Capture capture, BlackBoxEvent event) {
        int bytes = BlackBoxRing.cost(event);
        if (capture.postBytes + bytes > POST_MAX_BYTES) {
            capture.postDropped++;
            return;
        }
        capture.events.add(event);
        capture.postBytes += bytes;
        capture.observe(event);
        if (capture.stored && !storage.appendPost(capture.id, jsonLine(event))) capture.postDropped++;
    }

    private void finish(String reason) {
        Capture capture = active;
        if (capture == null) return;
        active = null;
        if (capture.timeout != null) capture.timeout.cancel();
        if (capture.stored) storage.finishManagedIncident(capture.id, manifestFields(capture, reason));
        capture.events.sort(Comparator.comparingLong(event -> event.monoMs));
        IncidentRecorder.Incident incident = new IncidentRecorder.Incident(capture.trigger, capture.mono,
                capture.wall, capture.note, Collections.unmodifiableList(capture.events));
        if (kept.size() >= IncidentRecorder.MAX_KEPT) kept.remove(0);
        kept.add(incident);
        if (sink != null) {
            try { sink.onIncident(incident); } catch (Throwable ignored) { }
        }
    }

    private boolean hasConsent() {
        try {
            return savedConsent != null && savedConsent.getAsBoolean();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static String cleanNote(String note) {
        if (note == null) return "";
        String safe = BlackBoxRedactor.redact(note);
        return safe.substring(0, Math.min(safe.length(), BlackBoxEvent.MAX_TEXT_CHARS));
    }

    private static BlackBoxEvent forRecording(BlackBoxEvent event, boolean consent) {
        String type = event.type;
        if (!consent) {
            // Sem opt-in, persiste somente tipos técnicos conhecidos e descarta texto livre.
            if (!isTechnical(type)) return null;
            return new BlackBoxEvent(event.wallMs, event.monoMs, "technical", type, "");
        }
        String source = BlackBoxRedactor.redact(event.source);
        String safeType = BlackBoxRedactor.redact(type);
        String payload = BlackBoxRedactor.redact(event.payload);
        if (source.equals(event.source) && safeType.equals(type) && payload.equals(event.payload)) return event;
        return new BlackBoxEvent(event.wallMs, event.monoMs, source, safeType, payload);
    }

    private static boolean isTechnical(String type) {
        switch (type) {
            case "APP_BOOT": case "NWD_READY": case "AA_CONNECTED": case "AUDIO_PROFILE_RESTORE":
            case "WHEEL_RAW": case "WHEEL_DECISION": case "WHEEL_NWD": case "WHEEL_AA_RESULT":
            case "CAN_RX": case "CAN_TX_APPROVED": case "SPP_CONNECTED": case "PID_FRESH": case "GOC_RESTART":
            case "CAMERA_REVERSE": case "DTC_NEW": case "TRIP_START": case "TRIP_RESET":
            case "TRIP_CALIBRATION":
                return true;
            default:
                if (Signal.fromType(type) != null) return true;
                for (IncidentTrigger trigger : IncidentTrigger.values()) {
                    if (trigger.name().equals(type)) return true;
                }
                return false;
        }
    }

    private String manifestFields(Capture capture, String reason) {
        StringBuilder signals = new StringBuilder();
        for (Signal signal : capture.signals) {
            if (signals.length() > 0) signals.append(", ");
            signals.append(signal.label);
        }
        String hypothesis = signals.length() == 0 ? "Sem correlação temporal nas regras avaliadas."
                : "Correlação temporal: " + signals + ". A proximidade não comprova a causa.";
        return ",\"trigger\":" + quote(capture.trigger.name()) + ",\"triggerWallMs\":" + capture.wall
                + ",\"appVersion\":" + quote(appVersion) + ",\"consent\":" + capture.consent
                + ",\"hypothesis\":" + quote(hypothesis) + ",\"closeReason\":" + quote(reason)
                + ",\"note\":" + quote(capture.note.substring(0, Math.min(capture.note.length(), 48)))
                + ",\"postDropped\":" + capture.postDropped;
    }

    static String jsonLine(BlackBoxEvent event) {
        return "{\"wallMs\":" + event.wallMs + ",\"monoMs\":" + event.monoMs
                + ",\"source\":" + quote(event.source) + ",\"type\":" + quote(event.type)
                + ",\"payload\":" + quote(event.payload) + ",\"truncated\":" + event.truncated + "}\n";
    }

    private static String quote(String text) {
        StringBuilder out = new StringBuilder(text.length() + 2).append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) {
                out.append("\\u00").append(Character.forDigit(c >> 4, 16)).append(Character.forDigit(c & 15, 16));
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }
}
