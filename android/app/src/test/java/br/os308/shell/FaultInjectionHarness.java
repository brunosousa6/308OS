package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Surface;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

import br.os308.aaengine.EngineState;
import br.os308.shell.projection.AaUpdateHold;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.projection.UnavailableProjection;
import br.os308.shell.vehicle.McuStateSource;
import br.os308.shell.vehicle.NwdCanLink;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdCarInfo;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Harness de injeção de falhas e longa duração SIMULADA (frente A, rumo à 0.9.0). Um único {@link FakeMono} comanda tudo: nada
 * dorme de verdade (8 h virtuais em segundos reais). Tudo é SINTÉTICO (nunca captura real) e prova comportamento do código do
 * Shell, não estabilidade do adaptador/telefone/central físicos.
 *
 * <p>Compõe três bancadas sobre o mesmo relógio:
 * <ul>
 *   <li>{@link ObdRig}: Obd2VehicleProvider sobre {@link FaultCar} (CarSim estendido) + {@link FakeMcu}: ciclo de ignição
 *       mcu_state 1→0→1 (GocSppGate), lixo no enlace, resposta atrasada, Broken pipe e recriação via inheritReleased;</li>
 *   <li>{@link AaRig}: ProjectionHub + EmbeddedAaProjection + {@link FakeEngine}: morte do :aa, callbacks tardios,
 *       religação, troca de projeção;</li>
 *   <li>{@link CanRig}: NwdCanProvider + FakeLink: sem quadros, quadros velhos, queda do vínculo.</li>
 * </ul>
 * Os invariantes são checados a cada passo (não só no fim), e {@link #threadLeaks} compara as threads vivas antes/depois.
 */
final class FaultInjectionHarness {

    // ------------------------------------------------------------------ agenda em tempo virtual

    private static final class Event implements Comparable<Event> {
        final long at;
        final long seq;
        final Runnable run;
        Event(long at, long seq, Runnable run) { this.at = at; this.seq = seq; this.run = run; }
        @Override public int compareTo(Event o) { return at != o.at ? Long.compare(at, o.at) : Long.compare(seq, o.seq); }
    }

    /** Algo que roda em laço (uma passada) e diz quando quer rodar de novo; a passada pode avançar o relógio sozinha. */
    interface Poller { long pollAndNextDelayMs(); }

    private static final class Slot {
        final Poller poller;
        long due;
        Slot(Poller p, long due) { poller = p; this.due = due; }
    }

    final FakeMono clk;
    private final PriorityQueue<Event> events = new PriorityQueue<>();
    private final List<Slot> pollers = new ArrayList<>();
    private long seq;
    long steps;

    FaultInjectionHarness() { this(new FakeMono()); }

    FaultInjectionHarness(FakeMono clk) { this.clk = clk; }

    void at(long absoluteMs, Runnable r) { events.add(new Event(absoluteMs, seq++, r)); }

    void poll(Poller p) { pollers.add(new Slot(p, clk.nowMs())); }

    /** Roda até {@code endMs} (absoluto) no relógio virtual, sem dormir. */
    void runUntil(long endMs) {
        while (clk.nowMs() < endMs) {
            Event e = events.peek();
            Slot best = null;
            for (Slot s : pollers) if (best == null || s.due < best.due) best = s;
            long next = Long.MAX_VALUE;
            if (e != null) next = e.at;
            if (best != null && best.due < next) next = best.due;
            if (next == Long.MAX_VALUE || next >= endMs) { clk.advance(endMs - clk.nowMs()); return; }
            if (next > clk.nowMs()) clk.advance(next - clk.nowMs());
            steps++;
            if (e != null && e.at <= clk.nowMs() && (best == null || e.at <= best.due)) {
                events.poll();
                e.run.run();
            } else {
                long d = best.poller.pollAndNextDelayMs();
                best.due = clk.nowMs() + Math.max(d, 1);
            }
        }
    }

    // ------------------------------------------------------------------ vazamento de threads

    /** Threads vivas agora (nomes + identidade). */
    static Set<Thread> liveThreads() { return new HashSet<>(Thread.getAllStackTraces().keySet()); }

    /**
     * Threads novas e ainda vivas em relação a {@code before}, depois de uma espera real curta (até ~3 s) para o que está
     * terminando. Threads de infraestrutura do JUnit/Gradle/JVM não entram: só as do Shell (obd2-poll, ...) e qualquer thread
     * não-daemon nova.
     */
    static List<String> threadLeaks(Set<Thread> before) {
        List<String> leaks = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            leaks.clear();
            for (Thread t : Thread.getAllStackTraces().keySet()) {
                if (before.contains(t) || !t.isAlive()) continue;
                String n = t.getName();
                boolean shell = n.startsWith("obd") || n.startsWith("aa") || n.startsWith("nwd") || n.startsWith("elm")
                        || n.startsWith("bt") || n.startsWith("308");
                if (shell || !t.isDaemon()) leaks.add(n + (t.isDaemon() ? " (daemon)" : ""));
            }
            if (leaks.isEmpty()) return leaks;
            try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return leaks; }
        }
        return leaks;
    }

    // ================================================================== OBD

    /** mcu_state controlável; o uptime acompanha o relógio virtual (central ligada há 1 h no início). */
    static final class FakeMcu implements McuStateSource {
        private final FakeMono clk;
        private final long bootAt;
        volatile Integer state = 1;
        FakeMcu(FakeMono clk) { this.clk = clk; this.bootAt = clk.nowMs() - 3_600_000L; }
        @Override public Integer mcuState() { return state; }
        @Override public long uptimeMs() { return clk.nowMs() - bootAt; }
    }

    /** CarSim com falhas ligáveis por modo: lixo (respostas ininteligíveis), atraso (sem resposta no prazo), Broken pipe. */
    static final class FaultCar extends CarSim {
        private final java.util.Map<String, String> good = new java.util.HashMap<>();
        FaultCar(FakeMono clk) {
            super(clk);
            answers.putAll(CarSim.car308(clk).answers);
            good.putAll(answers);
        }

        /** Lixo no enlace: bytes de controle e texto que não é resposta de PID; o ELM segue dando prompt. */
        void garbage(boolean on) {
            for (String k : good.keySet()) {
                if (k.equals("0100") || k.equals("0120") || k.equals("0140")) continue;
                answers.put(k, on ? "\u0001\u0002#@! ?? 7F 01 12" : good.get(k));
            }
        }

        /** Resposta atrasada além do prazo: o comando estoura e a resposta chega depois do prompt (drenada pela sessão). */
        void delayed(boolean on) {
            for (String c : new String[] {"010C", "010D", "010B"}) { if (on) timeoutCmds.add(c); else timeoutCmds.remove(c); }
        }

        /** Broken pipe na escrita (a GOC fechou o socket). */
        void brokenPipe(boolean on) { linkDownMsg = "Broken pipe"; linkDown = on; }
    }

    /** Provedor OBD sobre FaultCar, com recriação via inheritReleased e invariantes a cada passada. */
    final class ObdRig implements Poller {
        FaultCar car;
        Obd2VehicleProvider p;
        final FakeMcu mcu;
        /** Até quando (absoluto) nenhuma abertura/escrita é permitida (graça de acordar / de recriação); 0 = livre. */
        long noConnectUntil;
        int carsCreated;
        long passes, liveSamples, samples, recreated;
        int opensAtWindow, sentAtWindow;
        boolean windowArmed, standbyBase;
        int standbyOpens, standbySent;
        /** Quantas passadas foram efetivamente checadas dentro da graça / em espera (prova que o cenário exercitou o gate). */
        long graceChecks, standbyChecks, faultPasses;
        final List<Obd2VehicleProvider> retired = new ArrayList<>();

        ObdRig() {
            mcu = new FakeMcu(clk);
            car = new FaultCar(clk);
            carsCreated = 1;
            p = make(car);
        }

        private Obd2VehicleProvider make(FaultCar c) {
            Obd2VehicleProvider n = new Obd2VehicleProvider(c, 100, 0, clk);
            n.setMcuStateSource(mcu);
            return n;
        }

        /** Reinstalação/recriação do provedor no meio da sessão: o novo herda graça/geração e não reconecta na hora. */
        void recreate() {
            Obd2VehicleProvider old = p;
            FaultCar next = new FaultCar(clk);
            Obd2VehicleProvider n = make(next);
            n.inheritReleased(old);
            old.close();
            retired.add(old);
            car = next;
            p = n;
            carsCreated++;
            recreated++;
            // o antigo tinha socket aberto: o novo não pode abrir antes da graça da GOC (15 s)
            noConnectUntil = Math.max(noConnectUntil, clk.nowMs() + Obd2VehicleProvider.GOC_RESTART_GRACE_MS);
            armWindow();
        }

        /** Ignição: mcu_state 0 (central dormindo). */
        void ignitionOff() { mcu.state = 0; windowArmed = false; }

        /** Ignição: mcu_state volta a 1; durante {@link br.os308.shell.vehicle.GocSppGate#WAKE_GRACE_MS} nada conecta. */
        void ignitionOn() {
            mcu.state = 1;
            noConnectUntil = Math.max(noConnectUntil, clk.nowMs() + br.os308.shell.vehicle.GocSppGate.WAKE_GRACE_MS);
            armWindow();
        }

        private void armWindow() { opensAtWindow = car.opens; sentAtWindow = car.sent.size(); windowArmed = true; }

        @Override public long pollAndNextDelayMs() {
            long before = clk.nowMs();
            boolean inWindow = windowArmed && before < noConnectUntil;
            p.snapshot(0);
            passes++;
            if (inWindow) {
                graceChecks++;
                assertEquals("abriu socket dentro da graça (t=" + (before - (noConnectUntil)) + " ms do fim)", opensAtWindow, car.opens);
                assertEquals("escreveu no adaptador dentro da graça", sentAtWindow, car.sent.size());
            } else if (windowArmed) windowArmed = false;
            if (mcu.state != null && mcu.state != 1) {
                // central em espera: a 1ª passada fecha o transporte; dali em diante nada é aberto nem escrito
                if (!standbyBase) { standbyBase = true; standbyOpens = car.opens; standbySent = car.sent.size(); }
                else {
                    standbyChecks++;
                    assertEquals("abriu socket com a central em espera", standbyOpens, car.opens);
                    assertEquals("escreveu com a central em espera", standbySent, car.sent.size());
                }
            } else standbyBase = false;
            VehicleSnapshot v = p.view(0);
            VehicleSnapshot.Signal sg = v == null ? null : v.signals.get("rpm");
            boolean live = sg != null && sg.state == SignalBank.State.LIVE;
            if (live) assertTrue("LIVE com idade " + sg.ageMs + " > limite " + sg.limitMs, sg.ageMs >= 0 && sg.ageMs <= sg.limitMs);
            samples++;
            if (live) liveSamples++;
            // provedor recém-criado em espera de graça ainda não publicou lastInfo (holdBlocked retorna antes): null é legítimo
            return p.nextWaitMs(p.lastInfo() == null ? null : p.lastInfo().status);
        }

        boolean ok() {
            if (p.lastInfo() == null) return false;
            String s = p.lastInfo().status;
            return s.equals("ok") || s.equals("partial");
        }
    }

    // ================================================================== Android Auto

    /** Costura do :aa falsa: bind/unbind controláveis, registro de chamadas. */
    static final class FakeEngine implements EmbeddedAaProjection.Engine {
        boolean present = true, bound;
        int binds, unbinds, connectUsbs;
        @Override public boolean present() { return present; }
        @Override public boolean bind(EmbeddedAaProjection t) { binds++; bound = true; return true; }
        @Override public void unbind() { unbinds++; bound = false; }
        @Override public boolean bound() { return bound; }
        @Override public void connectUsb() { connectUsbs++; }
        @Override public void releaseUpdateHold() { }
        @Override public void disconnect() { }
        @Override public void suspendForReverse(boolean on) { }
        @Override public void suspendForCall(boolean on) { }
        @Override public void setNightMode(String m) { }
        @Override public void sendKey(int code) { }
        @Override public void attachSurface(Surface s, int w, int h, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { }
    }

    /** Timing que obedece ao relógio virtual: postDelayed vira evento da agenda. */
    private final class VirtualTiming implements EmbeddedAaProjection.Timing {
        private final java.util.IdentityHashMap<Runnable, Boolean> cancelled = new java.util.IdentityHashMap<>();
        @Override public long now() { return clk.nowMs(); }
        @Override public void postDelayed(final Runnable r, long delayMs) {
            cancelled.remove(r);
            at(clk.nowMs() + delayMs, new Runnable() { @Override public void run() { if (cancelled.remove(r) == null) r.run(); } });
        }
        @Override public void cancel(Runnable r) { cancelled.put(r, Boolean.TRUE); }
    }

    final class AaRig {
        final FakeEngine eng = new FakeEngine();
        final EmbeddedAaProjection emb;
        final ProjectionHub hub;
        int homes, raised, deaths, lateCallbacks, invariantChecks;

        AaRig() {
            AaUpdateHold.release();
            emb = new EmbeddedAaProjection(eng, new VirtualTiming());
            emb.setEvents(new EmbeddedAaProjection.Events() {
                @Override public void raiseProjection() { raised++; }
                @Override public void goHome() { homes++; }
            });
            hub = new ProjectionHub(clk::nowMs, new UnavailableProjection(), emb);
        }

        /** Invariante central: CONNECTED/CONNECTING nunca existem sem Binder (nem ligação em curso). */
        void check(String when) {
            invariantChecks++;
            ProjectionBackend.State s = emb.state();
            if (s == ProjectionBackend.State.CONNECTED || s == ProjectionBackend.State.CONNECTING)
                assertTrue(when + ": " + s + " sem motor ligado", eng.bound());
            if (!eng.bound()) assertFalse(when + ": quer Surface sem motor", emb.wantsSurface());
        }

        /** Um ciclo de uso a partir de {@code t0}: seleciona, conecta, roda, morre, recebe callbacks tardios, religa. */
        void scheduleCycle(final long t0) {
            at(t0, new Runnable() { @Override public void run() { hub.select(EmbeddedAaProjection.ID); emb.connect(); check("connect"); } });
            at(t0 + 1_000, new Runnable() { @Override public void run() { emb.onBound(); check("bound"); } });
            at(t0 + 2_000, new Runnable() { @Override public void run() { emb.onEngineState(EngineState.CONNECTING, "Handshake"); check("connecting"); } });
            at(t0 + 5_000, new Runnable() { @Override public void run() { emb.onEngineState(EngineState.RUNNING, ""); check("running"); } });
            at(t0 + 40_000, new Runnable() { @Override public void run() {
                assertEquals(ProjectionBackend.State.CONNECTED, emb.state());
            } });
            // morte do :aa: o callback tardio já estava na fila da main
            at(t0 + 60_000, new Runnable() { @Override public void run() { deaths++; emb.onEngineDied(); check("died"); } });
            at(t0 + 60_001, new Runnable() { @Override public void run() {
                lateCallbacks++;
                emb.onEngineState(EngineState.RUNNING, "");
                check("running tardio");
                assertEquals(ProjectionBackend.State.DISCONNECTED, emb.state());
                emb.onEngineState(EngineState.CONNECTING, "velho");
                check("connecting tardio");
            } });
            at(t0 + 61_000, new Runnable() { @Override public void run() { emb.onEngineDied(); check("morte repetida"); } });
            // religa sob demanda e troca de projeção
            at(t0 + 70_000, new Runnable() { @Override public void run() {
                emb.connect();
                emb.onBound();
                emb.onEngineState(EngineState.RUNNING, "");
                check("religado");
                assertEquals(ProjectionBackend.State.CONNECTED, emb.state());
            } });
            at(t0 + 90_000, new Runnable() { @Override public void run() { hub.select("unavailable"); check("troca"); assertFalse(eng.bound()); } });
        }
    }

    // ================================================================== CAN

    static NwdCarInfo frame(long at) {
        NwdCarInfo c = new NwdCarInfo();
        c.receivedAtMs = at;
        c.instantanSpeed = 70 + (int) ((at / 1000) % 4); // variação observável; média/rotação sozinhas não renovam velocidade
        c.equallySpeed = (int) ((at / 1000) % 100);   // o grupo CAN do sub-tipo 3 muda a cada quadro: evidência de nova observação (DATA-01/P2-01)
        c.engineSpeed = 2100;
        c.coolantTemp = 88f;
        c.batteryVoltage = 13.9f;
        c.accStatus = 1;
        c.gear = 2;
        return c;
    }

    /** NwdCanProvider sobre o FakeLink da suíte (NwdCanProviderTest.FakeLink); chega frame, some frame, vínculo cai, volta. */
    final class CanRig implements Poller {
        final NwdCanProviderTest.FakeLink link = new NwdCanProviderTest.FakeLink();
        final NwdCanProvider p = new NwdCanProvider(link, null, clk);
        long lastFrameAt = Long.MIN_VALUE;
        long reads, freshReads, staleReads;

        CanRig() { p.activate(); }

        void frame() { long n = clk.nowMs(); lastFrameAt = n; link.sink.onCarInfo(FaultInjectionHarness.frame(n)); }

        /** Quadro velho que chega tarde (carimbado antes). */
        void lateOldFrame(long ageMs) { link.sink.onCarInfo(FaultInjectionHarness.frame(clk.nowMs() - ageMs)); }

        void linkLost() { p.onLinkLost(); link.st = NwdCanLink.State.DISCONNECTED; lastFrameAt = Long.MIN_VALUE; }

        void linkBack() { link.st = NwdCanLink.State.CONNECTED; }

        @Override public long pollAndNextDelayMs() {
            VehicleSnapshot s = p.read(clk.nowMs(), clk.nowMs());
            reads++;
            if (s != null && s.speedKmh != null) {
                freshReads++;
                assertTrue("velocidade publicada com quadro velho de " + (clk.nowMs() - lastFrameAt) + " ms",
                        lastFrameAt != Long.MIN_VALUE && clk.nowMs() - lastFrameAt <= NwdCanProvider.STALE_MS);
            } else staleReads++;
            return 1_000;
        }
    }
}
