package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

import br.os308.shell.projection.BodyBridge;
import br.os308.shell.vehicle.BodyInfo;
import br.os308.shell.vehicle.NwdBroadcastDecode;
import br.os308.shell.vehicle.NwdCanLink;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdDoorSubscription;
import br.os308.shell.vehicle.NwdTxGuard;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Carroceria do CAN (P0-B2): estado triplo por item com origem e idade; desconhecido nunca vira fechado; portas mantidas
 * enquanto a ligação estiver viva (sem prazo por idade) e zeradas na queda; inscrições refeitas após rebind; ré e alertas
 * alimentados pela ponte de processo sem Activity resumida; nada é enviado ao veículo.
 */
public class BodyCanStateTest {
    private static byte[] frame(int data) { return new byte[] {0x6E, 0x03, 0x01, (byte) data, (byte) 0xFF}; }

    private static final class FakeLink implements NwdCanLink {
        State st = State.IDLE;
        Sink sink;

        @Override public boolean servicePresent() { return true; }

        @Override public State state() { return st; }

        @Override public String stateDetail() { return ""; }

        @Override public void start(Sink s) { sink = s; st = State.CONNECTED; }

        @Override public void stop() { st = State.IDLE; sink = null; }
    }

    private static BodyInfo.Item item(List<BodyInfo.Item> l, String key) {
        for (BodyInfo.Item i : l) if (i.key.equals(key)) return i;
        throw new AssertionError("item " + key);
    }

    // ---------------------------------------------------------------- triplo / desconhecido

    @Test
    public void snapshotSemNadaMostraTodasAsPortasComoInterrogacaoNuncaFechada() {
        List<BodyInfo.Item> items = BodyInfo.items(new VehicleSnapshot());
        assertEquals(13, items.size());
        for (BodyInfo.Item i : items) {
            assertEquals(i.key, BodyInfo.Tri.DESCONHECIDO, i.state);
            assertEquals(i.key, "?", i.valueText);
            assertFalse(i.key, i.valueText.toLowerCase().contains("fechada"));
            assertEquals(-1, i.ageMs);
            assertFalse(i.known());
        }
    }

    @Test
    public void capoSemSinalNaFonteAparecemNaoMonitoradoENaoComoInterrogacaoNemFechado() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.unavailable.add("doors.hood");
        BodyInfo.Item hood = item(BodyInfo.items(s), "doors.hood");
        assertFalse(hood.monitored);
        assertEquals("não monitorado", hood.valueText);
        assertEquals(BodyInfo.Tri.DESCONHECIDO, hood.state);
        assertTrue(item(BodyInfo.items(s), "doors.front_left").monitored);
    }

    @Test
    public void sinalVencidoOuIndisponivelNuncaViraFechadoMesmoComValorNoCampo() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.doors.frontLeft = Boolean.FALSE;                      // valor segurado no campo...
        s.stale.add("doors.front_left");                        // ...mas marcado desatualizado
        s.doors.frontRight = Boolean.FALSE;
        s.unavailable.add("doors.front_right");
        s.lights.turnLeft = Boolean.FALSE;
        s.stale.add("lights.turn_left");
        List<BodyInfo.Item> l = BodyInfo.items(s);
        assertEquals(BodyInfo.Tri.DESCONHECIDO, item(l, "doors.front_left").state);
        assertEquals(BodyInfo.Tri.DESCONHECIDO, item(l, "doors.front_right").state);
        assertEquals("?", item(l, "doors.front_left").valueText);
        assertEquals(BodyInfo.Tri.DESCONHECIDO, item(l, "lights.turn_left").state);
    }

    @Test
    public void abertoFechadoDesconhecidoCoexistemComOrigemEIdade() {
        FakeMono clock = new FakeMono();
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l, null, clock);
        p.activate();
        l.sink.onDoorFrame(frame(0x80 | 0x08), 1000);           // FL e porta-malas abertas; FR/BL/BR fechadas
        clock.advance(12_000);
        List<BodyInfo.Item> items = BodyInfo.items(p.read(2000, 2000));
        BodyInfo.Item fl = item(items, "doors.front_left");
        assertEquals("ABERTA", fl.valueText);
        assertEquals(BodyInfo.Tri.SIM, fl.state);
        assertEquals(12_000, fl.ageMs);
        assertTrue(fl.detail(), fl.detail().contains("DoorInfo"));
        assertTrue(fl.detail(), fl.detail().contains("há 12 s"));
        assertTrue(fl.detail(), fl.detail().contains("mantido"));
        assertEquals("fechada", item(items, "doors.front_right").valueText);
        assertEquals("ABERTA", item(items, "doors.trunk").valueText);
        assertEquals("não monitorado", item(items, "doors.hood").valueText);
        assertEquals("?", item(items, "reverse").valueText);    // ainda sem evidência de ré
        assertEquals("?", item(items, "lights.turn_left").valueText);
    }

    // ---------------------------------------------------------------- manutenção com ligação viva / queda

    @Test
    public void estadoDePortaVaiAteOProximoEventoSemExpirarPorIdadeEnquantoALigacaoViveEZeraNaQueda() {
        FakeMono clock = new FakeMono();
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l, null, clock);
        p.activate();
        l.sink.onDoorFrame(frame(0x00), 1000);                  // tudo fechado, 1 evento só
        clock.advance(3_600_000L);                              // 1 h depois, nenhum outro quadro (carro parado)
        VehicleSnapshot s = p.read(3_601_000L, 3_601_000L);
        assertEquals(Boolean.FALSE, s.doors.frontLeft);         // continua válido: a ligação está viva
        BodyInfo.Item fl = item(BodyInfo.items(s), "doors.front_left");
        assertEquals("fechada", fl.valueText);
        assertEquals(3_600_000L, fl.ageMs);
        assertTrue(fl.detail(), fl.detail().contains("há 1 h 0 min"));

        l.sink.onLinkLost();                                    // ligação caiu (e reconectou antes do próximo poll)
        l.st = NwdCanLink.State.CONNECTED;
        assertNull(p.read(3_602_000L, 3_602_000L));                         // nada sobrou: sem "fechada" antigo
        assertEquals(-1, p.doorState().ageMs());
        List<BodyInfo.Item> after = BodyInfo.items(new VehicleSnapshot());
        assertEquals("?", item(after, "doors.front_left").valueText);

        l.sink.onDoorFrame(frame(0x40), 3_603_000L);            // só um evento novo recompõe
        assertEquals(Boolean.TRUE, p.read(3_604_000L, 3_604_000L).doors.frontRight);
    }

    @Test
    public void servicoDesconectadoNoPollTambemZeraEAIdadeVoltaADesconhecida() {
        FakeMono clock = new FakeMono();
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l, null, clock);
        p.activate();
        l.sink.onDoorFrame(frame(0x20), 1000);
        assertEquals(Boolean.TRUE, p.read(1100, 1100).doors.rearLeft);
        l.st = NwdCanLink.State.DISCONNECTED;
        VehicleSnapshot s = p.read(1200, 1200);
        assertNull(s.doors.rearLeft);
        assertTrue(s.unavailable.contains("doors.rear_left"));
        assertEquals(-1, p.doorState().ageMs());
        assertTrue(s.evidence.isEmpty() || !s.evidence.containsKey("doors.rear_left"));
    }

    @Test
    public void quadroInvalidoDepoisDeValidoZeraAEvidenciaDeIdade() {
        FakeMono clock = new FakeMono();
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l, null, clock);
        p.activate();
        l.sink.onDoorFrame(frame(0x80), 1000);
        assertTrue(p.doorState().ageMs() >= 0);
        l.sink.onDoorFrame(new byte[] {1, 2, 3}, 1100);
        assertEquals(-1, p.doorState().ageMs());
        assertFalse(p.doorState().anyKnown());
    }

    // ---------------------------------------------------------------- reinscrição após rebind

    private static final class RecOps implements NwdDoorSubscription.Ops {
        final List<Integer> sent = new ArrayList<>();

        @Override public void add() throws Exception {
            NwdTxGuard.require(NwdTxGuard.TX_ADD_DOOR_CALLBACK);
            sent.add(NwdTxGuard.TX_ADD_DOOR_CALLBACK);
        }

        @Override public void remove() throws Exception {
            NwdTxGuard.require(NwdTxGuard.TX_REMOVE_DOOR_CALLBACK);
            sent.add(NwdTxGuard.TX_REMOVE_DOOR_CALLBACK);
        }
    }

    @Test
    public void rebindEsquecaAInscricaoMortaEARefazOAddSemEnviarRemoveAoBinderMorto() {
        NwdDoorSubscription sub = new NwdDoorSubscription();
        RecOps ops = new RecOps();
        assertTrue(sub.subscribe(ops));                         // 1ª ligação: add (11)
        assertTrue(sub.subscribe(ops));                         // chamada repetida: não reenvia
        assertEquals(1, ops.sent.size());
        sub.forget();                                           // binder morreu (linkLost): a inscrição se foi com o serviço
        assertFalse(sub.active());
        assertTrue(sub.subscribe(ops));                         // onServiceConnected de novo: refaz
        assertEquals(2, ops.sent.size());
        assertEquals(Integer.valueOf(NwdTxGuard.TX_ADD_DOOR_CALLBACK), ops.sent.get(1));
        assertTrue(sub.unsubscribe(ops));                       // stop: um único remove (12)
        assertFalse(sub.unsubscribe(ops));
        assertEquals(3, ops.sent.size());
        for (int code : ops.sent) assertTrue(code == 11 || code == 12);
    }

    // ---------------------------------------------------------------- nada é enviado ao veículo

    @Test
    public void somenteInscricoesDeLeituraSaoPermitidasNoGuard() {
        List<Integer> ok = new ArrayList<>();
        for (int c = -2; c < 200; c++) if (NwdTxGuard.isAllowed(c)) ok.add(c);
        assertEquals(java.util.Arrays.asList(11, 12, 17, 18, 27, 28), ok);
        for (int c = 0; c < 200; c++) {
            if (ok.contains(c)) continue;
            try {
                NwdTxGuard.require(c);
                throw new AssertionError("código " + c + " não deveria passar");
            } catch (SecurityException expected) {
                // recusado antes de montar qualquer Parcel
            }
        }
    }

    // ---------------------------------------------------------------- ponte de ré/alertas sem Activity

    private static final Executor DIRECT = new Executor() {
        @Override public void execute(Runnable r) { r.run(); }
    };

    private static VehicleSnapshot obd() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "obd2";
        s.timestampMs = 1000;
        s.speedKmh = 3f;
        return s;                                               // OBD-II nunca traz ré nem portas
    }

    private static VehicleSnapshot can(Boolean reverse) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can";
        s.timestampMs = 1000;
        s.reverse = reverse;
        return s;
    }

    @Test
    public void reAtivaNoCanEscondeOAAMesmoComFonteAtivaOBDESemActivityResumida() {
        final VehicleSnapshot[] body = {can(Boolean.TRUE)};
        final List<Boolean> rev = new ArrayList<>();
        BodyBridge b = new BodyBridge(new BodyBridge.Source() {
            @Override public VehicleSnapshot body() { return body[0]; }
        }, new BodyBridge.ReverseSink() {
            @Override public void onReverse(boolean active) { rev.add(active); }
        }, DIRECT);
        b.onVehicle(obd());                                     // snapshot ATIVO (OBD) não tem ré
        assertEquals(1, rev.size());
        assertEquals(Boolean.TRUE, rev.get(0));
        body[0] = can(Boolean.FALSE);
        b.onVehicle(obd());
        assertEquals(Boolean.FALSE, rev.get(1));
        body[0] = can(null);                                    // ré desconhecida: nunca inventa sinal
        b.onVehicle(obd());
        assertEquals(Boolean.FALSE, rev.get(2));
        assertEquals(3, b.deliveries());
    }

    @Test
    public void semSnapshotDeCarroceriaUsaOAtivoENuncaLancaComSinkNulo() {
        final List<Boolean> rev = new ArrayList<>();
        BodyBridge b = new BodyBridge(new BodyBridge.Source() {
            @Override public VehicleSnapshot body() { return null; }
        }, new BodyBridge.ReverseSink() {
            @Override public void onReverse(boolean active) { rev.add(active); }
        }, DIRECT);
        b.onVehicle(can(Boolean.TRUE));
        assertEquals(Boolean.TRUE, rev.get(0));
    }

    @Test
    public void alertasRecebemOSnapshotDeCarroceriaESoltaOSinkNoDestroySemVazar() {
        final VehicleSnapshot body = can(null);
        final List<VehicleSnapshot> got = new ArrayList<>();
        BodyBridge b = new BodyBridge(new BodyBridge.Source() {
            @Override public VehicleSnapshot body() { return body; }
        }, null, DIRECT);
        BodyBridge.BodySink sinkA = new BodyBridge.BodySink() {
            @Override public void onBody(VehicleSnapshot s) { got.add(s); }
        };
        b.setBodySink(sinkA);
        b.onVehicle(obd());
        assertEquals(1, got.size());
        assertSame(body, got.get(0));                           // o de carroceria, não o do OBD
        BodyBridge.BodySink sinkB = new BodyBridge.BodySink() {
            @Override public void onBody(VehicleSnapshot s) { got.add(s); }
        };
        b.setBodySink(sinkB);                                   // Activity nova registrou antes do onDestroy da antiga
        b.clearBodySink(sinkA);                                 // onDestroy da antiga: não derruba o sink da nova
        b.onVehicle(obd());
        assertEquals(2, got.size());
        b.clearBodySink(sinkB);
        b.onVehicle(obd());
        assertEquals(2, got.size());                            // nada vaza depois de solto
    }

    @Test
    public void reDoBroadcastEIdadePorRelogioMonotonicoComOrigemEvento() {
        FakeMono clock = new FakeMono();
        FakeLink l = new FakeLink();
        final java.util.concurrent.atomic.AtomicReference<br.os308.shell.vehicle.NwdBroadcastLink.Sink> bs =
                new java.util.concurrent.atomic.AtomicReference<>();
        br.os308.shell.vehicle.NwdBroadcastLink bl = new br.os308.shell.vehicle.NwdBroadcastLink() {
            @Override public void start(Sink s) { bs.set(s); }

            @Override public void stop() { bs.set(null); }

            @Override public State state() { return State.ACTIVE; }

            @Override public String detail() { return ""; }
        };
        NwdCanProvider p = new NwdCanProvider(l, bl, clock);
        p.activate();
        bs.get().onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, Byte.valueOf((byte) 1), null, 1000);
        clock.advance(7_000);
        VehicleSnapshot s = p.read(8000, 8000);
        BodyInfo.Item rev = item(BodyInfo.items(s), "reverse");
        assertEquals("engatada", rev.valueText);
        assertEquals(7_000, rev.ageMs);
        assertTrue(rev.detail(), rev.detail().contains("broadcast"));
        assertTrue(VehicleBodyState.fromSnapshot(s).light(VehicleBodyState.Light.REVERSE) == VehicleBodyState.OnOff.ON);
    }

    // ---------------------------------------------------------------- seleção do snapshot de carroceria (o defeito de origem)

    @Test
    public void bodyOfComOBDAtivoECanEmParaleloDevolveOCanNuncaOBD() {
        VehicleSnapshot obd = obd();
        VehicleSnapshot can = can(Boolean.TRUE);
        assertSame(can, br.os308.shell.vehicle.VehicleApi.bodyOf(false, true, obd, can, 5000));   // OBD ativo + CAN em paralelo
        assertSame(can, br.os308.shell.vehicle.VehicleApi.bodyOf(true, true, can, can, 5000));    // CAN ativo: o próprio
        assertSame(obd, br.os308.shell.vehicle.VehicleApi.bodyOf(false, false, obd, null, 5000)); // CAN desligado: o ativo
    }

    @Test
    public void bodyOfComCanEmParaleloSemLeituraDevolveSemDadosDoCanENuncaOSnapshotDoOBD() {
        VehicleSnapshot obd = obd();
        VehicleSnapshot b = br.os308.shell.vehicle.VehicleApi.bodyOf(false, true, obd, null, 5000);
        assertEquals("nwd_can", b.source);
        assertTrue(b.noData.contains(VehicleSnapshot.ALL_SIGNALS));
        assertNull(b.reverse);
        assertNull(b.doors.frontLeft);
        assertFalse(br.os308.shell.projection.AaSignals.reverseActive(b));
    }
}
