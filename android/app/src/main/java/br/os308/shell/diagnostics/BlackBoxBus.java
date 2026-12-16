package br.os308.shell.diagnostics;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Barramento de eventos limitado e assíncrono. Produtores chamam {@link #publish}/{@link #trigger}, que nunca bloqueiam:
 * fila cheia descarta e conta ({@link #overflowCount()}). Um único consumidor (daemon) redige o payload (MAC mascarado),
 * grava no {@link BlackBoxRing} e avança o {@link IncidentRecorder}. Timestamps são carimbados na thread produtora.
 */
public final class BlackBoxBus {
    public static final int DEFAULT_CAPACITY = 256;

    private static final class Item {
        final long wall, mono; final String source, type, payload; final IncidentTrigger trigger;
        Item(long w, long m, String s, String t, String p, IncidentTrigger tr) { wall = w; mono = m; source = s; type = t; payload = p; trigger = tr; }
    }

    public interface WallClock { long wallMs(); }

    private final ArrayBlockingQueue<Item> queue;
    private final BlackBoxRing ring;
    private final IncidentRecorder recorder;
    private final BlackBoxRing.Clock clock;
    private final WallClock wall;
    private final AtomicLong overflow = new AtomicLong();
    private volatile boolean reversing;
    private volatile boolean running = true;
    private Thread worker;

    public BlackBoxBus(BlackBoxRing ring, IncidentRecorder recorder, BlackBoxRing.Clock clock, WallClock wall,
                       int capacity, boolean startWorker) {
        if (ring == null || recorder == null || clock == null || wall == null || capacity < 1) throw new IllegalArgumentException("invalid");
        this.ring = ring; this.recorder = recorder; this.clock = clock; this.wall = wall;
        this.queue = new ArrayBlockingQueue<Item>(capacity);
        if (startWorker) {
            worker = new Thread(new Runnable() { @Override public void run() { loop(); } }, "blackbox-bus");
            worker.setDaemon(true);
            worker.start();
        }
    }

    /** Proteção ACC/ré: em ré só grava no ring, sem fechar/entregar incidentes. */
    public void setReversing(boolean reversing) { this.reversing = reversing; }

    public boolean publish(String source, String type, String payload) { return offer(source, type, payload, null); }

    public boolean trigger(IncidentTrigger t, String source, String payload) {
        return t != null && offer(source, t.name(), payload, t);
    }

    private boolean offer(String source, String type, String payload, IncidentTrigger t) {
        try {
            Item it = new Item(wall.wallMs(), clock.monoMs(), source, type, payload, t);
            if (queue.offer(it)) return true;
        } catch (Throwable ignored) { }
        overflow.incrementAndGet();
        return false;
    }

    public long overflowCount() { return overflow.get(); }
    public int queued() { return queue.size(); }

    /** Processa tudo que está na fila (worker ou teste). Retorna quantos itens. */
    public int drain() {
        int n = 0; Item it;
        while ((it = queue.poll()) != null) { process(it); n++; }
        recorder.tick(clock.monoMs(), reversing, false);
        return n;
    }

    /** Fecha incidentes pendentes agora (ex.: shutdown), exceto em ré. */
    public void flush() { drain(); recorder.tick(clock.monoMs(), reversing, true); }

    public void stop() { running = false; if (worker != null) worker.interrupt(); }

    /** Para o worker e espera até joinMs; true se não há mais worker vivo (então drenar/flush na thread do chamador é seguro). */
    public boolean stopAndJoin(long joinMs) {
        stop();
        Thread w = worker;
        if (w == null || w == Thread.currentThread()) return w == null;
        try { w.join(joinMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return !w.isAlive();
    }

    private void process(Item it) {
        try {
            ring.append(new BlackBoxEvent(it.wall, it.mono, it.source, it.type, BlackBoxRedactor.redact(it.payload)));
            if (it.trigger != null) recorder.open(it.trigger, it.mono, it.wall, it.payload);
            recorder.tick(it.mono, reversing, false);
        } catch (Throwable ignored) { }
    }

    private void loop() {
        while (running) {
            try {
                Item it = queue.poll(500, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (it != null) process(it); else recorder.tick(clock.monoMs(), reversing, false);
            } catch (InterruptedException e) { return; } catch (Throwable ignored) { }
        }
    }
}
