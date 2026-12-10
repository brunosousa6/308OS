package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.ObdPipeline.Input;
import br.os308.shell.vehicle.ObdPipeline.Level;
import br.os308.shell.vehicle.ObdPipeline.Stage;
import br.os308.shell.vehicle.ObdPipeline.View;

/** Cada falha do plano 06 (GOC/RFCOMM/ELM/ECU/PID/chamada/ACC/trava) cai na camada certa, sem promover o que não foi provado. */
public class ObdPipelineTest {
    private static Input bt(ObdLinkState l, ObdCause c) {
        Input in = new Input();
        in.configured = true;
        in.bluetooth = true;
        in.gocReady = true;
        in.link = l;
        in.cause = c;
        return in;
    }

    private static Input open(ObdCause c, boolean elm, String proto, int pids, long age) {
        Input in = bt(elm ? ObdLinkState.CONNECTED : ObdLinkState.VERIFYING_ELM, c);
        in.layers = new ObdLayers(true, elm, proto, pids, age);
        return in;
    }

    private static void at(Input in, Stage s, Level l) {
        View v = ObdPipeline.classify(in, -1);
        assertEquals(s, v.at);
        assertEquals(l, v.level);
        for (int i = s.ordinal() + 1; i < Stage.values().length; i++) assertEquals(Level.PENDING, v.levels[i]);
    }

    @Test public void semAdaptador() { at(new Input(), Stage.ADAPTER, Level.FAILED); }

    @Test public void travaFailClosed() {
        for (ObdCause c : new ObdCause[]{ObdCause.OTHER_INSTANCE, ObdCause.OWNER_LOCK_UNAVAILABLE, ObdCause.LEGACY_PROCESS})
            at(bt(ObdLinkState.OTHER_INSTANCE, c), Stage.OWNER, Level.FAILED);
    }

    @Test public void centralEGoc() {
        at(bt(ObdLinkState.STANDBY, ObdCause.STANDBY), Stage.GOC, Level.WAITING);
        at(bt(ObdLinkState.WAITING_GOC, ObdCause.WAITING_GOC), Stage.GOC, Level.WAITING);
        at(bt(ObdLinkState.RECOVERING, ObdCause.SLOT_STUCK), Stage.GOC, Level.FAILED);
        Input g = bt(ObdLinkState.STANDBY, ObdCause.UNKNOWN);
        g.gocReady = false;
        at(g, Stage.GOC, Level.WAITING);
    }

    @Test public void rfcomm() {
        for (ObdCause c : new ObdCause[]{ObdCause.CONNECT_TIMEOUT, ObdCause.WRITE_TIMEOUT, ObdCause.PEER_CLOSED, ObdCause.EOF, ObdCause.PENDING_BLOCKED})
            at(bt(ObdLinkState.RECOVERING, c), Stage.RFCOMM, Level.FAILED);
        for (ObdCause c : new ObdCause[]{ObdCause.SETTLING, ObdCause.QUARANTINE, ObdCause.CALL_ACTIVE})
            at(bt(ObdLinkState.RECOVERING, c), Stage.RFCOMM, Level.WAITING);
        at(bt(ObdLinkState.CONNECTING, ObdCause.UNKNOWN), Stage.RFCOMM, Level.RUNNING);
        at(bt(ObdLinkState.RECOVERING, ObdCause.UNKNOWN), Stage.RFCOMM, Level.FAILED);
    }

    @Test public void mcuDesconhecidoNaoViraGocOk() {
        Input in = bt(ObdLinkState.RECOVERING, ObdCause.CONNECT_TIMEOUT);
        in.gocReady = null;
        assertEquals(Level.UNKNOWN, ObdPipeline.classify(in, -1).of(Stage.GOC));
        in = open(ObdCause.UNKNOWN, false, null, 0, -1);
        in.gocReady = null;
        assertEquals("canal aberto prova a pilha", Level.OK, ObdPipeline.classify(in, -1).of(Stage.GOC));
    }

    @Test public void elm() {
        at(open(ObdCause.UNKNOWN, false, null, 0, -1), Stage.ELM, Level.RUNNING);
        at(open(ObdCause.ADAPTER_NOT_VERIFIED, false, null, 0, -1), Stage.ELM, Level.FAILED);
        at(bt(ObdLinkState.RECOVERING, ObdCause.ADAPTER_TIMEOUT), Stage.ELM, Level.FAILED);
        at(open(ObdCause.CALL_ACTIVE, true, null, 0, -1), Stage.ELM, Level.WAITING);
    }

    @Test public void ecu() {
        at(open(ObdCause.UNKNOWN, true, null, 0, -1), Stage.ECU, Level.RUNNING);
        at(open(ObdCause.ECU_NO_DATA, true, null, 0, -1), Stage.ECU, Level.FAILED);
        at(open(ObdCause.ECU_UNABLE_TO_CONNECT, true, null, 0, -1), Stage.ECU, Level.FAILED);
        at(open(ObdCause.UNKNOWN, true, "5", 3, ObdScheduler.ALIVE_WINDOW_MS + 1), Stage.ECU, Level.RUNNING);   // dado velho não é ao vivo
    }

    @Test public void todaCausaTemCamadaEExplicacao() {
        for (ObdCause c : ObdCause.values()) {
            for (ObdLinkState l : ObdLinkState.values()) {
                View v = ObdPipeline.classify(bt(l, c), -1);
                assertFalse(c + "/" + l + " sem canal não pode dar PIDs OK", v.of(Stage.PIDS) == Level.OK || v.of(Stage.STABLE) == Level.OK);
            }
            if (c != ObdCause.UNKNOWN) assertFalse(c.name(), "sem causa informada".equals(ObdPipeline.explain(c)));
        }
    }

    @Test public void falhaDeCanalNaoAcusaPin() {
        assertFalse(ObdPipeline.explain(ObdCause.CONNECT_TIMEOUT).toLowerCase(java.util.Locale.ROOT).contains("pin errado"));
    }

    @Test public void estavelSoDepoisDe60sEQuedaZera() {
        ObdPipeline p = new ObdPipeline();
        p.observe(open(ObdCause.UNKNOWN, false, null, 0, -1), 1_000);
        p.observe(open(ObdCause.UNKNOWN, true, null, 0, -1), 4_000);
        Input live = open(ObdCause.UNKNOWN, true, "5", 4, 100);
        assertEquals(Level.RUNNING, p.observe(live, 9_000).of(Stage.STABLE));
        assertEquals(3_000, p.elmMs());
        assertEquals(8_000, p.firstDataMs());
        assertEquals(Level.RUNNING, p.observe(live, 9_000 + ObdPipeline.STABLE_MS - 1).level);
        assertEquals(Level.OK, p.observe(live, 9_000 + ObdPipeline.STABLE_MS).level);
        assertEquals(0, p.liveDrops());
        p.observe(bt(ObdLinkState.RECOVERING, ObdCause.PEER_CLOSED), 80_000);
        assertEquals(1, p.liveDrops());
        assertEquals(Level.RUNNING, p.observe(live, 81_000).of(Stage.STABLE));
        assertEquals("nova conexão mede de novo", 0, p.firstDataMs());
    }

    @Test public void chamadaContaUmaVezEAnelELimitado() {
        ObdPipeline p = new ObdPipeline();
        Input call = open(ObdCause.CALL_ACTIVE, true, "5", 0, -1);
        p.observe(call, 1);
        p.observe(call, 2);
        assertEquals(1, p.callPauses());
        assertEquals(1, p.events().size());
        for (int i = 0; i < 200; i++)
            p.observe(bt(ObdLinkState.RECOVERING, i % 2 == 0 ? ObdCause.EOF : ObdCause.SETTLING), 10 + i);
        assertEquals(ObdPipeline.CAP, p.events().size());
        assertEquals(201 - ObdPipeline.CAP, p.dropped());
    }

    @Test public void tcpNaoTemGocESimuladoTemRotulo() {
        Input in = open(ObdCause.UNKNOWN, true, "5", 2, 10);
        in.bluetooth = false;
        in.simulated = true;
        ObdPipeline p = new ObdPipeline();
        assertEquals(Level.NOT_APPLICABLE, p.observe(in, 5).of(Stage.GOC));
        assertTrue(p.text(6).startsWith("SIMULADO"));
    }

    @Test public void fotografiaDoProvedorSemAdaptador() {
        Input in = SystemObserver.input(new Obd2VehicleProvider(), 0);
        assertFalse(in.configured);
        assertFalse(SystemObserver.input(null, 0).configured);
    }

    @Test public void fotografiaDoProvedorBluetoothEmEspera() {
        Obd2VehicleProvider p = new Obd2VehicleProvider(new BluetoothTransport("00:11:22:33:44:55"));
        Input in = SystemObserver.input(p, 0);
        assertTrue(in.configured && in.bluetooth);
        assertEquals("mcu_state nunca lido", null, in.gocReady);
        p.link().gate().onMcuState(0, 10, 100_000);
        assertEquals(Boolean.FALSE, SystemObserver.input(p, 20).gocReady);
        p.link().gate().onMcuState(1, 1_000, 101_000);
        assertEquals("graça pós-ACC", Boolean.FALSE, SystemObserver.input(p, 2_000).gocReady);
        assertEquals(Boolean.TRUE, SystemObserver.input(p, 1_000 + GocSppGate.WAKE_GRACE_MS).gocReady);
        ObdPipeline pl = new ObdPipeline();
        pl.observe(in, 1);
        assertFalse("nenhum endereço no texto", pl.text(2).contains("44:55"));
    }
}
