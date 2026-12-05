package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import br.os308.shell.projection.AaSignals;
import br.os308.shell.projection.BodyBridge;
import br.os308.shell.vehicle.BodyInfo;
import br.os308.shell.vehicle.BodyKick;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.NwdBroadcastDecode;
import br.os308.shell.vehicle.NwdBroadcastLink;
import br.os308.shell.vehicle.NwdCanLink;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Carroceria com OBD-II ativo e CAN vivo: telas/modelo leem ré e portas do CAN; ré imediata (evento backcar) chega à ponte
 * sem esperar o tick de 1 s, coalescida, só quando o valor muda e só na sessão atual. Sem Android (executor e relógio falsos).
 */
public class BodyKickTest {
    private static final Byte B0 = (byte) 0, B1 = (byte) 1;

    private static final class FakeLink implements NwdCanLink {
        State st = State.IDLE;
        Sink sink;
        @Override public boolean servicePresent() { return true; }
        @Override public State state() { return st; }
        @Override public String stateDetail() { return ""; }
        @Override public void start(Sink s) { sink = s; st = State.CONNECTED; }
        @Override public void stop() { st = State.IDLE; sink = null; }
    }

    private static final class FakeBroadcast implements NwdBroadcastLink {
        Sink sink;
        @Override public void start(Sink s) { sink = s; }
        @Override public void stop() { sink = null; }
        @Override public State state() { return State.ACTIVE; }
        @Override public String detail() { return ""; }
    }

    /** Executor de fila: nada roda até o teste mandar (o "looper" principal falso). */
    private static final class Queue implements Executor {
        final ArrayDeque<Runnable> q = new ArrayDeque<>();
        @Override public void execute(Runnable r) { q.add(r); }
        void drain() { while (!q.isEmpty()) q.poll().run(); }
    }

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

    private static byte[] doorFrame(int data) { return new byte[] {0x6E, 0x03, 0x01, (byte) data, (byte) 0xFF}; }

    // ---------------------------------------------------------------- provider: aviso só na mudança, só na sessão atual

    @Test
    public void providerAvisaSoQuandoAReMudaENuncaEmEventoRepetidoOuDeSessaoAntiga() {
        FakeMono clock = new FakeMono();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = new NwdCanProvider(new FakeLink(), bc, clock);
        final AtomicInteger n = new AtomicInteger();
        p.setReverseListener(new Runnable() { @Override public void run() { n.incrementAndGet(); } });
        p.activate();
        NwdBroadcastLink.Sink old = bc.sink;
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1000);
        assertEquals(1, n.get());                               // null -> ON: dispara na hora, na thread do evento
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1100);
        assertEquals(1, n.get());                               // repetido: não conta
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_ILL, B1, null, 1200);
        assertEquals(1, n.get());                               // outro sinal: não é ré
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B0, null, 1300);
        assertEquals(2, n.get());                               // ON -> OFF
        p.deactivate();
        old.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1400);
        assertEquals(2, n.get());                               // evento atrasado de sessão desativada: descartado
    }

    // ---------------------------------------------------------------- kick: coalescido e sem esperar o tick

    @Test
    public void reChegaAPonteSoComOPostDoKickSemTickEComUmUnicoPostParaVariosEventos() {
        FakeMono clock = new FakeMono();
        FakeBroadcast bc = new FakeBroadcast();
        FakeLink link = new FakeLink();
        final NwdCanProvider p = new NwdCanProvider(link, bc, clock);
        final Queue main = new Queue();
        final VehicleSnapshot[] activeLast = {obd()};           // o snapshot do tick de 1 s: OBD, desatualizado, sem ré
        final VehicleSnapshot[] staleBody = {VehicleApi.bodyOf(false, true, activeLast[0], null, 1000)};   // CAN sem leitura = sem dados
        BodyKick kick = new BodyKick(main, new BodyKick.Fresh() {
            @Override public VehicleSnapshot read() { return VehicleApi.bodyOf(false, true, activeLast[0], p.read(5000, 5000), 5000); }
        });
        final List<Boolean> rev = new ArrayList<>();
        BodyBridge bridge = new BodyBridge(new BodyBridge.Source() {
            @Override public VehicleSnapshot body() { return staleBody[0]; }     // o que o tick de 1 s ainda enxerga
        }, new BodyBridge.ReverseSink() {
            @Override public void onReverse(boolean active) { rev.add(active); }
        }, DIRECT);
        kick.addListener(bridge);
        p.setReverseListener(new Runnable() { @Override public void run() { kick.request(); } });
        p.activate();
        link.sink.onDoorFrame(doorFrame(0x00), 900);            // CAN vivo (portas fechadas); nenhum tick correu

        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1000);
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B0, null, 1010);
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1020);
        assertEquals(1, kick.posts());                           // 3 mudanças, 1 post (coalescido)
        assertTrue(rev.isEmpty());                               // nada entregue antes de o looper rodar
        assertEquals(0, bridge.deliveries());                    // o tick (onVehicle) nunca rodou

        main.drain();                                            // só o post do kick, nenhum tick
        assertEquals(1, rev.size());
        assertEquals(Boolean.TRUE, rev.get(0));                  // lido na hora da entrega: estado mais novo (ré engatada)
        assertEquals(1, bridge.immediateDeliveries());
        assertEquals(0, bridge.deliveries());

        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B0, null, 2000);   // depois do dreno: novo post
        assertEquals(2, kick.posts());
        main.drain();
        assertEquals(Boolean.FALSE, rev.get(1));
    }

    @Test
    public void bridgeSemLeituraNovaUsaOCorpoAtualENuncaLancaComFonteNula() {
        List<Boolean> rev = new ArrayList<>();
        final VehicleSnapshot can = new VehicleSnapshot();
        can.source = "nwd_can";
        can.timestampMs = 1000;
        can.reverse = Boolean.TRUE;
        BodyBridge b = new BodyBridge(new BodyBridge.Source() {
            @Override public VehicleSnapshot body() { return can; }
        }, null, DIRECT);
        b.onBodyChanged(null);                                   // sem ReverseSink: não lança
        assertEquals(1, b.immediateDeliveries());
        BodyBridge none = new BodyBridge(null, new BodyBridge.ReverseSink() {
            @Override public void onReverse(boolean active) { throw new AssertionError("sem snapshot não há sinal"); }
        }, DIRECT);
        none.onBodyChanged(null);
        assertEquals(0, none.immediateDeliveries());
        assertTrue(rev.isEmpty());
    }

    // ---------------------------------------------------------------- OBD ativo + CAN vivo: carroceria é a do CAN

    @Test
    public void comOBDAtivoECanVivoReEPortasSaoAsDoCanENuncaInterrogacaoDoOBD() {
        FakeMono clock = new FakeMono();
        FakeLink link = new FakeLink();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = new NwdCanProvider(link, bc, clock);
        p.activate();
        link.sink.onDoorFrame(doorFrame(0x80), 1000);            // porta do motorista aberta
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1000);
        VehicleSnapshot can = p.read(2000, 2000);
        VehicleSnapshot obd = obd();

        assertEquals("?", item(BodyInfo.items(obd), "reverse").valueText);       // o cru do OBD: tudo "?"
        assertEquals("?", item(BodyInfo.items(obd), "doors.front_left").valueText);

        VehicleSnapshot body = VehicleApi.bodyOf(false, true, obd, can, 2000);   // o que as telas passam a ler
        assertEquals("engatada", item(BodyInfo.items(body), "reverse").valueText);
        assertEquals("ABERTA", item(BodyInfo.items(body), "doors.front_left").valueText);
        assertEquals("fechada", item(BodyInfo.items(body), "doors.front_right").valueText);
        assertEquals(VehicleBodyState.OnOff.ON, VehicleBodyState.fromSnapshot(body).light(VehicleBodyState.Light.REVERSE));
        assertTrue(AaSignals.reverseActive(body));
        assertFalse(AaSignals.reverseActive(obd));
    }

    @Test
    public void grandezasDoMotorVemDoModeloUnicoMesmoComOBDAtivoECarroceriaDoCan() {
        // velocidade do CAN e rpm do OBD no MESMO modelo; a carroceria não depende de qual é a fonte ativa
        VehicleSnapshot can = new VehicleSnapshot();
        can.source = "nwd_can";
        can.timestampMs = 10_000;
        can.speedKmh = 42f;
        can.reverse = Boolean.FALSE;
        VehicleSnapshot obd = obd();
        obd.timestampMs = 10_000;
        obd.rpm = 2100f;
        BoardModel m = new BoardModel();
        m.update(10_100, obd, can);
        assertEquals(BoardModel.State.LIVE, m.reading(BoardModel.Metric.SPEED).state);
        assertEquals(42.0, m.reading(BoardModel.Metric.SPEED).value, 0.5);
        assertEquals(BoardModel.Kind.CAN, m.reading(BoardModel.Metric.SPEED).kind);
        assertEquals(2100.0, m.reading(BoardModel.Metric.RPM).value, 1.0);
        assertEquals(BoardModel.Kind.OBD, m.reading(BoardModel.Metric.RPM).kind);
        assertEquals(Boolean.FALSE, VehicleApi.bodyOf(false, true, obd, can, 10_100).reverse);
        assertNull(VehicleApi.bodyOf(false, true, obd, null, 10_100).reverse);   // sem CAN: desconhecido, nunca inventado
    }

    private static BodyInfo.Item item(List<BodyInfo.Item> l, String key) {
        for (BodyInfo.Item i : l) if (i.key.equals(key)) return i;
        throw new AssertionError("item " + key);
    }

    @Test
    public void falhaDeListenerOuDeLeituraNaoDerrubaAMainNemOsDemaisConsumidores() {
        final Queue main = new Queue();
        final VehicleSnapshot snap = obd();
        final boolean[] boom = {false};
        BodyKick k = new BodyKick(main, new BodyKick.Fresh() {
            @Override public VehicleSnapshot read() {
                if (boom[0]) throw new IllegalStateException("leitura");
                return snap;
            }
        });
        final AtomicInteger got = new AtomicInteger();
        k.addListener(new BodyKick.Listener() {
            @Override public void onBodyChanged(VehicleSnapshot f) { throw new IllegalStateException("ruim"); }
        });
        k.addListener(new BodyKick.Listener() {
            @Override public void onBodyChanged(VehicleSnapshot f) { got.incrementAndGet(); }
        });
        k.request();
        main.drain();                                           // nao propaga
        assertEquals(1, got.get());                             // o 2o consumidor recebeu apesar do 1o falhar
        boom[0] = true;
        k.request();                                            // pending foi limpo: novo pedido gera novo post
        main.drain();
        assertEquals(2, got.get());                             // leitura falhou: consumidores avisados com null
        assertEquals(2, k.posts());
    }
}
