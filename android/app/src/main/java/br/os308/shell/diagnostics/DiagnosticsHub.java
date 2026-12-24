package br.os308.shell.diagnostics;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import br.os308.shell.diagnostics.IncidentTriggers.Kind;
import br.os308.shell.vehicle.SettingsMcuState;

/** Barramento limitado, com um único worker para persistência, coleta e operações da tela. */
public final class DiagnosticsHub {
    private static final String CONSENT = "consent";
    private static DiagnosticsHub instance;
    private static int refs;

    private final BlackBoxRing ring;
    private final BlackBoxBus bus;
    private final IncidentRecorder recorder;
    private final Storage storage;
    private final SharedPreferences prefs;
    private final ScheduledThreadPoolExecutor worker;
    private final IncidentTriggers triggers;
    private final ArrayBlockingQueue<Runnable> signals = new ArrayBlockingQueue<>(32);
    private final IncidentManager manager;
    private volatile boolean reversing;
    private Boolean centralOn;
    private long normalFrom;
    private long normalNext;

    /** Caminho JVM dos consumidores legados do barramento. */
    DiagnosticsHub(boolean startWorker) {
        BlackBoxRing.Clock clock = () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
        ring = new BlackBoxRing(BlackBoxRing.DEFAULT_MAX_BYTES, IncidentManager.PRE_MS, clock);
        recorder = new IncidentRecorder(ring, IncidentManager.PRE_MS, IncidentManager.POST_MS, null);
        bus = new BlackBoxBus(ring, recorder, clock, System::currentTimeMillis, BlackBoxBus.DEFAULT_CAPACITY, startWorker);
        storage = null;
        manager = null;
        prefs = null;
        worker = null;
        triggers = null;
    }

    private DiagnosticsHub(Context app, File root, String version) {
        prefs = app.getSharedPreferences("blackbox", Context.MODE_PRIVATE);
        storage = new Storage(root);
        worker = new ScheduledThreadPoolExecutor(1, task -> {
            Thread thread = new Thread(task, "blackbox-io");
            thread.setDaemon(true);
            return thread;
        });
        worker.setRemoveOnCancelPolicy(true);

        BlackBoxRing.Clock clock = SystemClock::elapsedRealtime;
        ring = new BlackBoxRing(BlackBoxRing.DEFAULT_MAX_BYTES, IncidentManager.PRE_MS, clock);
        // O barramento pode receber eventos durante o boot. Só o worker drena a fila, após a recuperação.
        IncidentManager.Scheduler scheduler = (task, delay) -> {
            java.util.concurrent.Future<?> timeout = worker.schedule(task, delay, TimeUnit.MILLISECONDS);
            return () -> timeout.cancel(false);
        };
        manager = new IncidentManager(ring, storage, System::currentTimeMillis, scheduler, version, this::consent);
        recorder = new IncidentRecorder(manager);
        bus = new BlackBoxBus(ring, recorder, clock, System::currentTimeMillis, BlackBoxBus.DEFAULT_CAPACITY, false);
        triggers = new IncidentTriggers(this::capture);
        SettingsMcuState power = new SettingsMcuState(app);
        worker.execute(() -> {
            storage.recoverOnBoot();
            bus.publish("shell", "APP_BOOT", "");
            bus.drain();
            if (storage.recoveredOpen) triggers.fire(Kind.UNEXPECTED_REBOOT, "recuperacao", clock.monoMs());
        });
        worker.scheduleWithFixedDelay(() -> tick(app, power), 0, 500, TimeUnit.MILLISECONDS);
    }

    public static synchronized DiagnosticsHub acquire(Context context, File root, String version) {
        if (instance == null) instance = new DiagnosticsHub(context.getApplicationContext(), root, version);
        refs++;
        return instance;
    }

    public static synchronized DiagnosticsHub create() {
        if (instance == null) instance = new DiagnosticsHub(true);
        return instance;
    }

    public static synchronized DiagnosticsHub acquire() { refs++; return create(); }
    public static synchronized DiagnosticsHub peek() { return instance; }

    public static synchronized void shutdown() {
        DiagnosticsHub h = instance;
        instance = null;
        refs = 0;
        if (h == null) return;
        if (h.worker == null) {
            if (h.bus.stopAndJoin(200)) h.bus.flush();
        } else {
            h.worker.execute(h.bus::flush);
            h.worker.shutdown();
        }
    }

    public static synchronized void release(boolean finishing) {
        if (refs > 0) refs--;
        // A captura da BlackBox continua se o Shell fechar ou recriar a janela no mesmo processo.
        if (refs == 0 && finishing && instance != null && instance.worker == null) shutdown();
    }

    public BlackBoxBus bus() { return bus; }
    public BlackBoxRing ring() { return ring; }
    public IncidentRecorder recorder() { return recorder; }
    public boolean reversing() { return reversing; }
    public File root() { return storage.root; }
    public BlackBoxStorage storage() { return storage; }

    public boolean consent() { return prefs != null && prefs.getBoolean(CONSENT, false); }

    public void setConsent(boolean enabled) {
        if (prefs != null) prefs.edit().putBoolean(CONSENT, enabled).apply();
    }

    public void onIo(Runnable task) {
        if (worker != null) worker.execute(task);
    }

    public static boolean registerFailure(Consumer<Boolean> completion) {
        DiagnosticsHub h = peek();
        return h != null && h.worker != null && !h.reversing && h.signals.offer(() ->
                completion.accept(h.triggers.fire(Kind.MANUAL, "shell", h.ring.clock().monoMs())));
    }

    public static void publish(String source, String type, String payload) {
        DiagnosticsHub h = peek();
        if (h == null) return;
        if (h.worker != null && "saude_eletrica".equals(source)) {
            Kind kind = "TENSAO_BAIXA".equals(type) ? Kind.LOW_VOLTAGE
                    : "TENSAO_ALTA".equals(type) ? Kind.HIGH_VOLTAGE : null;
            if (kind != null) {
                h.signals.offer(() -> h.triggers.fire(kind, source, h.ring.clock().monoMs()));
                return;
            }
        }
        if (h.worker != null && "obd".equals(source) && "BT_STACK_RESTART".equals(type)) {
            // Detecção já existente (BtStackRestartDetector): abre o incidente e o evento segue para o ring.
            h.signals.offer(() -> h.triggers.fire(Kind.BT_STACK_RESTART, source, h.ring.clock().monoMs()));
        }
        h.bus.publish(source, type, payload);
    }

    public static void trigger(IncidentTrigger trigger, String source, String payload) {
        DiagnosticsHub h = peek();
        if (h == null || trigger == null) return;
        // O evento OBD_AGE original também vem de replay. O coletor persistente usa o enlace real.
        if (h.worker != null && trigger == IncidentTrigger.OBD_AGE) return;
        h.bus.trigger(trigger, source, payload);
    }

    public static void setReversing(boolean reversing) {
        DiagnosticsHub h = peek();
        if (h != null) {
            h.reversing = reversing;
            h.bus.setReversing(reversing);
        }
    }

    /** Uma exceção aqui cancelaria o agendamento e a caixa-preta pararia em silêncio. */
    private void tick(Context app, SettingsMcuState power) {
        try {
            step(app, power);
        } catch (RuntimeException e) {
            android.util.Log.w("DiagnosticsHub", "passo falhou: " + e.getClass().getSimpleName());
        }
    }

    private void step(Context app, SettingsMcuState power) {
        long now = ring.clock().monoMs();
        Boolean on = IncidentTriggers.centralActive(power);
        if (on != null && !on.equals(centralOn)) {
            centralOn = on;
            // O estado 0 da NWD é espera por ACC. Não se deduz baixa energia de tensão OBD.
            manager.setLowPower(!on);
            manager.setAccOn(on);
        }
        bus.drain();
        for (int i = 0; i < 32; i++) {
            Runnable signal = signals.poll();
            if (signal == null) break;
            signal.run();
        }
        try {
            triggers.sample(app, now);
        } catch (RuntimeException ignored) {
            // Fonte Android temporariamente indisponível. O barramento e a gravação continuam.
        }
        if (now >= normalNext) {
            persistNormal(now);
            normalNext = now + 15_000L;
        }
    }

    private void persistNormal(long now) {
        StringBuilder jsonl = new StringBuilder();
        for (BlackBoxEvent event : ring.snapshot(normalFrom, now - 1)) {
            // Segmentos de operação normal guardam somente metadados dos eventos técnicos.
            BlackBoxEvent technical = "technical".equals(event.source) ? event : IncidentManager.forRecording(event, false);
            if (technical != null) jsonl.append(IncidentManager.jsonLine(technical));
        }
        if (jsonl.length() == 0 || storage.writeNormalSegment(jsonl.toString())) normalFrom = now;
    }

    private boolean capture(Kind kind, String source) {
        if (reversing || Boolean.FALSE.equals(centralOn)) return false;
        if (kind.event != null) {
            manager.record(event(source, kind.event));
        }
        if (manager.pendingCount() != 0) {
            return storage.openId != null && storage.appendPost(storage.openId,
                    IncidentManager.jsonLine(event(source, kind.name())));
        }

        IncidentTrigger trigger = kind.existing;
        if (trigger == null) {
            try {
                trigger = IncidentTrigger.valueOf(kind.name());
            } catch (IllegalArgumentException missing) {
                trigger = IncidentTrigger.INTENT_GUARDED;
            }
        }
        storage.nextKind = kind;
        storage.nextSource = source;
        try {
            String id = manager.trigger(trigger, "");
            return id != null && id.equals(storage.openId);
        } finally {
            storage.nextKind = null;
            storage.nextSource = null;
        }
    }

    private BlackBoxEvent event(String source, String type) {
        return new BlackBoxEvent(System.currentTimeMillis(), ring.clock().monoMs(), source, type, "");
    }

    /**
     * Adaptador para nomes do cartão que ainda não são membros de IncidentTrigger.
     * Conserva o gatilho canônico no manifesto durante abertura, fechamento e recuperação.
     */
    private static final class Storage extends BlackBoxStorage {
        final File root;
        boolean recoveredOpen;
        private boolean deferRecovery = true;
        String openId;
        Kind nextKind;
        String nextSource;
        private String managedId;
        private String managedTrigger;
        private String managedSource;

        Storage(File root) {
            super(root);
            this.root = root;
        }

        @Override public synchronized boolean recoverOnBoot() {
            // A primeira chamada vem do construtor do gerente, ainda na thread da Activity.
            if (deferRecovery) {
                deferRecovery = false;
                return true;
            }
            Set<String> open = new HashSet<>();
            for (IncidentSummary item : listIncidents()) {
                if ("open".equals(item.status)) open.add(item.id);
            }
            boolean ok = super.recoverOnBoot();
            for (IncidentSummary item : listIncidents()) {
                if ("INTERRUPTED".equals(item.status) && open.contains(item.id)) recoveredOpen = true;
            }
            return ok;
        }

        @Override synchronized boolean beginIncident(String id, String pre, String fields) {
            if (nextKind == null) {
                boolean stored = super.beginIncident(id, pre, fields);
                if (stored) openId = id;
                return stored;
            }
            String trigger = nextKind.name();
            boolean stored = super.beginIncident(id, pre, withTrigger(fields, trigger, nextSource));
            if (stored) {
                openId = id;
                managedId = id;
                managedTrigger = trigger;
                managedSource = nextSource;
            }
            return stored;
        }

        @Override synchronized boolean finishManagedIncident(String id, String fields) {
            if (id.equals(openId)) openId = null;
            if (fields == null || !id.equals(managedId)) return super.finishManagedIncident(id, fields);
            return super.finishManagedIncident(id, withTrigger(fields, managedTrigger, managedSource));
        }

        private static String withTrigger(String fields, String trigger, String source) {
            return ",\"trigger\":\"" + trigger + "\",\"triggerSource\":\"" + source + "\""
                    + fields.substring(fields.indexOf(",\"triggerWallMs\":"));
        }
    }
}
