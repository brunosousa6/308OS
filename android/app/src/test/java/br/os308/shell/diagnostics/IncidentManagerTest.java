package br.os308.shell.diagnostics;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.*;

public class IncidentManagerTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test public void congelaCincoMinutosEFechaAposSessentaSegundosSemNovosEventos() throws Exception {
        Fixture f = new Fixture(true);
        f.at(99_999);
        f.emit("APP_BOOT", "fora da janela");
        f.at(100_000);
        f.emit("APP_BOOT", "limite anterior");
        f.at(395_000);
        f.emit("BT_DISCONNECTED", "perdeu conexão");
        f.at(400_000);
        String id = f.manager.trigger(IncidentTrigger.SPP_STALE, "travou");

        String pre = f.read(id, "pre.jsonl");
        assertTrue(pre.contains("limite anterior"));
        assertFalse(pre.contains("fora da janela"));
        assertTrue(f.read(id, "meta.json").contains("\"status\":\"open\""));
        assertFalse(f.file(id, "post.jsonl").exists());
        f.at(401_000);
        f.emit("OBD_TIMEOUT", "pós-gatilho");
        f.at(459_999);
        assertTrue(f.read(id, "post.jsonl.part").contains("pós-gatilho"));
        f.at(460_000);
        assertFalse(f.file(id, "post.jsonl.part").exists());
        f.emit("APP_BOOT", "depois da janela");
        assertFalse(f.read(id, "post.jsonl").contains("depois da janela"));
        assertEquals(pre, f.read(id, "pre.jsonl"));

        String meta = f.read(id, "meta.json");
        assertTrue(meta.contains("\"status\":\"COMPLETE\""));
        assertTrue(meta.contains("\"trigger\":\"SPP_STALE\""));
        assertTrue(meta.contains("\"triggerWallMs\":1700000400000"));
        assertTrue(meta.contains("\"appVersion\":\"1.0.0\""));
        assertTrue(meta.contains("\"consent\":true"));
        assertTrue(meta.contains("travou"));
        assertTrue(meta.contains("Correlação temporal"));
        assertTrue(meta.contains("queda de Bluetooth"));
        assertTrue(meta.contains("timeout de OBD"));
        assertTrue(meta.contains("não comprova a causa"));
        assertTrue(f.storage.recoverOnBoot());
        assertEquals("COMPLETE", f.manager.listIncidents().get(0).status);
    }

    @Test public void barramentoDelegaESegundoGatilhoViraAnotacaoSemEstenderPrazo() throws Exception {
        Fixture f = new Fixture(true);
        IncidentRecorder recorder = new IncidentRecorder(f.manager);
        BlackBoxBus bus = new BlackBoxBus(f.ring, recorder, f.clock, f.clock, 16, false);
        f.at(400_000);
        bus.trigger(IncidentTrigger.SPP_STALE, "bt", "primeiro");
        bus.drain();
        String id = f.manager.listIncidents().get(0).id;
        f.at(445_000);
        assertEquals(id, f.manager.trigger(IncidentTrigger.OBD_AGE, "segundo"));
        assertEquals(1, recorder.pendingCount());
        f.at(460_000);
        assertEquals(0, recorder.pendingCount());
        assertEquals(1, recorder.incidents().size());
        assertEquals(1, f.manager.listIncidents().size());
        String post = f.read(id, "post.jsonl");
        assertTrue(post.contains("\"type\":\"INCIDENT_NOTE\""));
        assertTrue(post.contains("OBD_AGE segundo"));
    }

    @Test public void accOffFechaImediatamenteEPausaAteRetorno() throws Exception {
        Fixture f = new Fixture(true);
        f.at(400_000);
        f.emit("APP_BOOT", "preservado");
        String id = f.manager.trigger(IncidentTrigger.SPP_STALE, null);
        f.at(410_000);
        f.emit("AA_DISCONNECTED", "antes de desligar");
        f.manager.setAccOn(false);
        assertTrue(f.read(id, "meta.json").contains("\"closeReason\":\"acc_off\""));
        assertTrue(f.read(id, "pre.jsonl").contains("preservado"));
        assertTrue(f.read(id, "post.jsonl").contains("antes de desligar"));
        assertFalse(f.emit("APP_BOOT", "durante pausa"));
        assertNull(f.manager.trigger(IncidentTrigger.SPP_STALE, null));

        f.manager.setAccOn(true);
        assertTrue(f.emit("APP_BOOT", "retomado"));
        String next = f.manager.trigger(IncidentTrigger.SPP_STALE, null);
        f.at(460_000);
        assertEquals("open", f.manager.listIncidents().get(1).status);
        assertTrue(f.read(next, "pre.jsonl").contains("retomado"));
        assertFalse(f.read(next, "pre.jsonl").contains("durante pausa"));
    }

    @Test public void energiaBaixaFechaEAguardaAccComEnergiaNormal() throws Exception {
        Fixture f = new Fixture(true);
        f.at(400_000);
        String id = f.manager.trigger(IncidentTrigger.SPP_STALE, null);
        f.manager.setLowPower(true);
        assertTrue(f.read(id, "meta.json").contains("\"closeReason\":\"low_power\""));
        f.manager.setAccOn(true);
        assertFalse(f.emit("APP_BOOT", ""));
        f.manager.setLowPower(false);
        assertFalse(f.emit("APP_BOOT", ""));
        f.manager.setAccOn(true);
        assertTrue(f.emit("APP_BOOT", ""));
    }

    @Test public void semConsentimentoGravaSomenteEventosTecnicosSemTextoLivre() throws Exception {
        Fixture f = new Fixture(false);
        f.at(400_000);
        assertFalse(f.emit("CONTACT_NAME", "Maria Aparecida"));
        assertTrue(f.ring.append(new BlackBoxEvent(f.clock.wallMs(), f.clock.now,
                "telefone da Maria", "BT_DISCONNECTED", "Nome=Maria Aparecida, AA:BB:CC:DD:EE:FF")));
        String id = f.manager.trigger(IncidentTrigger.SPP_STALE, "endereço privado");
        f.at(401_000);
        assertTrue(f.emit("OBD_TIMEOUT", "maria@example.test"));
        f.manager.trigger(IncidentTrigger.OBD_AGE, "nota privada");
        f.at(460_000);

        String pre = f.read(id, "pre.jsonl");
        String post = f.read(id, "post.jsonl");
        String meta = f.read(id, "meta.json");
        assertTrue(pre.contains("BT_DISCONNECTED"));
        assertTrue(post.contains("OBD_TIMEOUT"));
        assertTrue(post.contains("INCIDENT_NOTE"));
        assertTrue(meta.contains("\"consent\":false"));
        String all = pre + post + meta;
        for (String personal : new String[] {"Maria", "AA:BB", "EE:FF", "example", "privad", "CONTACT_NAME"}) {
            assertFalse(personal, all.contains(personal));
        }
    }

    @Test public void rebootRecuperaMesmoIdSemPerderPreNemPostParcial() throws Exception {
        Fixture f = new Fixture(true);
        f.at(400_000);
        f.emit("APP_BOOT", "anterior");
        String id = f.manager.trigger(IncidentTrigger.SPP_STALE, null);
        f.at(402_000);
        f.emit("OBD_TIMEOUT", "posterior");

        IncidentManager rebooted = f.reopen();
        BlackBoxStorage.IncidentSummary recovered = rebooted.listIncidents().get(0);
        assertEquals(id, recovered.id);
        assertEquals("INTERRUPTED", recovered.status);
        assertTrue(f.read(id, "pre.jsonl").contains("anterior"));
        assertTrue(f.read(id, "post.jsonl").contains("posterior"));
        assertTrue(f.read(id, "meta.json").contains("\"trigger\":\"SPP_STALE\""));
        assertFalse(f.file(id, "post.jsonl.part").exists());
        assertEquals(1, f.reopen().listIncidents().size());
    }

    @Test public void rebootRecuperaIncidenteVazio() throws Exception {
        Fixture f = new Fixture(false);
        String id = f.manager.trigger(IncidentTrigger.SPP_STALE, null);
        assertEquals("INTERRUPTED", f.reopen().listIncidents().get(0).status);
        assertEquals("", f.read(id, "pre.jsonl"));
        assertEquals("", f.read(id, "post.jsonl"));
    }

    @Test public void storageFinalizaUltimoLoteSemDuplicarEmNovaTentativa() throws Exception {
        Fixture f = new Fixture(true);
        String id = "avulso";
        assertTrue(f.storage.beginIncident(id, "{}"));
        assertTrue(f.storage.appendPost(id, "{\"parte\":1}"));
        assertTrue(f.storage.finishIncident(id, "{\"parte\":2}"));
        assertTrue(f.storage.finishIncident(id, "{\"parte\":2}"));
        assertEquals("{\"parte\":1}\n{\"parte\":2}\n", f.read(id, "post.jsonl"));
        assertEquals("COMPLETE", f.reopen().listIncidents().get(0).status);
    }

    @Test public void ringLimitaQuatroMiBContandoUtf8EEscapesJsonl() {
        FakeClock clock = new FakeClock();
        int limit = 4 * 1024 * 1024;
        BlackBoxRing ring = new BlackBoxRing(2 * limit, IncidentManager.PRE_MS, clock);
        StringBuilder payload = new StringBuilder();
        for (int i = 0; i < 170; i++) payload.append("é\n\"");
        for (int i = 0; i < 6000; i++) {
            clock.now = i;
            assertTrue(ring.append(new BlackBoxEvent(i, i, "obd", "OBD_TIMEOUT", payload.toString())));
        }
        List<BlackBoxEvent> retained = ring.snapshot(0, clock.now);
        int actualBytes = 0;
        for (BlackBoxEvent event : retained) {
            actualBytes += IncidentManager.jsonLine(event).getBytes(StandardCharsets.UTF_8).length;
        }
        assertEquals(actualBytes, ring.bytesUsed());
        assertTrue(actualBytes <= limit);
        assertTrue(actualBytes + BlackBoxRing.cost(retained.get(0)) > limit);
        assertTrue(ring.discardedCount() > 0);
        assertEquals(clock.now, retained.get(retained.size() - 1).monoMs);
    }

    private static final class FakeClock implements BlackBoxRing.Clock, BlackBoxBus.WallClock,
            IncidentManager.Scheduler {
        long now;
        long deadline;
        Runnable scheduled;

        @Override public long monoMs() { return now; }
        @Override public long wallMs() { return 1_700_000_000_000L + now; }

        @Override public IncidentManager.Cancellation schedule(Runnable task, long delayMs) {
            scheduled = task;
            deadline = now + delayMs;
            return () -> { if (scheduled == task) scheduled = null; };
        }

        void at(long monoMs) {
            now = monoMs;
            if (scheduled != null && now >= deadline) {
                Runnable task = scheduled;
                scheduled = null;
                task.run();
            }
        }
    }

    private final class Fixture {
        final File root = temporary.newFolder();
        final FakeClock clock = new FakeClock();
        final BlackBoxRing ring = new BlackBoxRing(BlackBoxRing.DEFAULT_MAX_BYTES, IncidentManager.PRE_MS, clock);
        final BlackBoxStorage storage = new BlackBoxStorage(root);
        final IncidentManager manager;

        Fixture(boolean consent) throws Exception {
            manager = new IncidentManager(ring, storage, clock, clock, "1.0.0", consent ? () -> true : null);
        }

        void at(long monoMs) { clock.at(monoMs); }

        boolean emit(String type, String payload) {
            return manager.record(new BlackBoxEvent(clock.wallMs(), clock.now, "test", type, payload));
        }

        File file(String id, String name) { return new File(root, "incidents/" + id + "/" + name); }

        String read(String id, String name) throws Exception {
            return new String(Files.readAllBytes(file(id, name).toPath()), StandardCharsets.UTF_8);
        }

        IncidentManager reopen() {
            FakeClock rebootClock = new FakeClock();
            BlackBoxRing rebootRing = new BlackBoxRing(BlackBoxRing.DEFAULT_MAX_BYTES, IncidentManager.PRE_MS, rebootClock);
            return new IncidentManager(rebootRing, new BlackBoxStorage(root), rebootClock, rebootClock, "1.0.0", null);
        }
    }
}
