package br.os308.shell;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.vehicle.NwdCanLink;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdDoorDecode;
import br.os308.shell.vehicle.NwdDoorReceiver;
import br.os308.shell.vehicle.NwdDoorState;
import br.os308.shell.vehicle.NwdDoorSubscription;
import br.os308.shell.vehicle.NwdTxGuard;
import br.os308.shell.vehicle.VehicleAlertController;
import br.os308.shell.vehicle.VehicleAlertController.Motion;
import br.os308.shell.vehicle.VehicleAlertController.Result;
import br.os308.shell.vehicle.VehicleAlertController.Reverse;
import br.os308.shell.vehicle.VehicleAlertController.State;
import br.os308.shell.vehicle.VehicleAlertController.UiContext;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Quality;
import br.os308.shell.vehicle.VehicleBodyState.Status;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Portas por abertura via DoorInfo do CanService da NWD (ADR-007): decodificador estrito, estado sem inicial, uid do
 * chamador, ciclo add/remove da inscrição e integração com o provider/estado de carroceria/controlador de alerta.
 * Quadro (jadx RemoteProtocalPack.java:459-463): 6E 03 01 [FL<<7|FR<<6|BL<<5|BR<<4|mala<<3|capô<<2] FF.
 */
public class NwdDoorTest {
    private static byte[] frame(int data) {
        return new byte[] {0x6E, 0x03, 0x01, (byte) data, (byte) 0xFF};
    }

    private static void assertAllUnknown(Status[] s) {
        assertEquals(VehicleBodyState.N_OPEN, s.length);
        for (Status x : s) assertEquals(Status.UNKNOWN, x);
    }

    /** Vetor esperado das cinco aberturas lidas (FL, FR, BL, BR, mala) + capô UNKNOWN. */
    private static void assertDoors(Status[] s, Status fl, Status fr, Status bl, Status br, Status trunk) {
        assertEquals(fl, s[Opening.FRONT_LEFT.ordinal()]);
        assertEquals(fr, s[Opening.FRONT_RIGHT.ordinal()]);
        assertEquals(bl, s[Opening.REAR_LEFT.ordinal()]);
        assertEquals(br, s[Opening.REAR_RIGHT.ordinal()]);
        assertEquals(trunk, s[Opening.TRUNK.ordinal()]);
        assertEquals(Status.UNKNOWN, s[Opening.HOOD.ordinal()]);
    }

    // ---------------------------------------------------------------- decodificador

    @Test
    public void todosFechadosQuandoDadosZero() {
        assertDoors(NwdDoorDecode.decode(frame(0x00)), Status.CLOSED, Status.CLOSED, Status.CLOSED, Status.CLOSED, Status.CLOSED);
    }

    @Test
    public void cadaBitAbreSomenteSuaAbertura() {
        final Status C = Status.CLOSED;
        assertDoors(NwdDoorDecode.decode(frame(1 << 7)), Status.OPEN, C, C, C, C);     // FL (byte negativo: 0x80)
        assertDoors(NwdDoorDecode.decode(frame(1 << 6)), C, Status.OPEN, C, C, C);     // FR
        assertDoors(NwdDoorDecode.decode(frame(1 << 5)), C, C, Status.OPEN, C, C);     // BL
        assertDoors(NwdDoorDecode.decode(frame(1 << 4)), C, C, C, Status.OPEN, C);     // BR
        assertDoors(NwdDoorDecode.decode(frame(1 << 3)), C, C, C, C, Status.OPEN);     // porta-malas
    }

    @Test
    public void combinacoesEBitsNaoUsadosNaoAfetam() {
        Status o = Status.OPEN, c = Status.CLOSED;
        assertDoors(NwdDoorDecode.decode(frame(0xF8)), o, o, o, o, o);
        assertDoors(NwdDoorDecode.decode(frame(0xC0)), o, o, c, c, c);
        assertDoors(NwdDoorDecode.decode(frame(0x03)), c, c, c, c, c);                 // bits 1..0 não usados
    }

    @Test
    public void capoContinuaUnknownMesmoComBit2LigadoEConstanteDocumentada() {
        assertFalse(NwdDoorDecode.HOOD_PROVIDED);
        Status[] s = NwdDoorDecode.decode(frame(1 << 2));
        assertEquals(Status.UNKNOWN, s[Opening.HOOD.ordinal()]);
        assertDoors(s, Status.CLOSED, Status.CLOSED, Status.CLOSED, Status.CLOSED, Status.CLOSED);
        assertEquals(Status.UNKNOWN, NwdDoorDecode.decode(frame(0xFF))[Opening.HOOD.ordinal()]);
    }

    @Test
    public void prefixoErradoTamanhoErradoNuloETerminadorErradoViramTudoUnknown() {
        assertAllUnknown(NwdDoorDecode.decode(null));
        assertAllUnknown(NwdDoorDecode.decode(new byte[0]));
        assertAllUnknown(NwdDoorDecode.decode(new byte[] {0x6E, 0x03, 0x01, (byte) 0x80}));                       // curto
        assertAllUnknown(NwdDoorDecode.decode(new byte[] {0x6E, 0x03, 0x01, (byte) 0x80, (byte) 0xFF, 0x00}));    // longo
        assertAllUnknown(NwdDoorDecode.decode(new byte[] {0x6F, 0x03, 0x01, (byte) 0x80, (byte) 0xFF}));          // b0
        assertAllUnknown(NwdDoorDecode.decode(new byte[] {0x6E, 0x02, 0x01, (byte) 0x80, (byte) 0xFF}));          // tipo != 3
        assertAllUnknown(NwdDoorDecode.decode(new byte[] {0x6E, 0x03, 0x02, (byte) 0x80, (byte) 0xFF}));          // tamanho
        assertAllUnknown(NwdDoorDecode.decode(new byte[] {0x6E, 0x03, 0x01, (byte) 0x80, 0x00}));                 // terminador
        assertAllUnknown(NwdDoorDecode.decode(new byte[] {(byte) 0xFD, 0x06, (byte) 0xA7, 0x05, 0x00}));          // outra família
        assertFalse(NwdDoorDecode.isDoorFrame(null));
        assertTrue(NwdDoorDecode.isDoorFrame(frame(0)));
    }

    @Test
    public void decodeSempreDevolveVetorNovo() {
        Status[] a = NwdDoorDecode.decode(frame(0x80));
        a[0] = Status.CLOSED;
        assertEquals(Status.OPEN, NwdDoorDecode.decode(frame(0x80))[0]);
    }

    // ---------------------------------------------------------------- estado

    @Test
    public void semEstadoInicialTudoUnknownAteOPrimeiroQuadro() {
        NwdDoorState st = new NwdDoorState();
        assertFalse(st.anyKnown());
        for (Opening o : Opening.values()) assertEquals(Status.UNKNOWN, st.status(o));
        assertTrue(st.onFrame(frame(0x40), 1000));
        assertTrue(st.anyKnown());
        assertEquals(Status.OPEN, st.status(Opening.FRONT_RIGHT));
        assertEquals(Status.CLOSED, st.status(Opening.FRONT_LEFT));
        assertEquals(Status.UNKNOWN, st.status(Opening.HOOD));
    }

    @Test
    public void quadroInvalidoDepoisDeValidoVoltaATudoUnknownEContaRejeicao() {
        NwdDoorState st = new NwdDoorState();
        st.onFrame(frame(0x00), 1000);
        assertEquals(Status.CLOSED, st.status(Opening.TRUNK));
        assertFalse(st.onFrame(new byte[] {1, 2, 3}, 2000));
        assertFalse(st.anyKnown());
        assertEquals(1, st.accepted());
        assertEquals(1, st.rejected());
        assertFalse(st.onFrame(null, 3000));
        assertEquals(2, st.rejected());
    }

    @Test
    public void clearDescartaTudo() {
        NwdDoorState st = new NwdDoorState();
        st.onFrame(frame(0xF8), 1000);
        st.clear();
        assertFalse(st.anyKnown());
        assertEquals(0, st.accepted());
    }

    // ---------------------------------------------------------------- uid do chamador

    private static final class CountingSink implements NwdCanLink.Sink {
        final List<byte[]> frames = new ArrayList<>();

        @Override public void onCarInfo(br.os308.shell.vehicle.NwdCarInfo info) { fail("carinfo"); }

        @Override public void onLayoutError(String why, long nowMs) { fail("layout"); }

        @Override public void onLegacyBytes(int length, long nowMs) { fail("legacy"); }

        @Override public void onDoorFrame(byte[] f, long nowMs) { frames.add(f); }

        final List<int[]> refused = new ArrayList<>();
        int lost;

        @Override public void onUidRefused(boolean doors, int callingUid, int expectedUid) {
            refused.add(new int[] {doors ? 1 : 0, callingUid, expectedUid});
        }

        @Override public void onLinkLost() { lost++; }
    }

    @Test
    public void uidRecusadoEContadoEInformadoAoSinkComUidRecebidoEEsperado() {
        CountingSink sink = new CountingSink();
        NwdDoorReceiver r = new NwdDoorReceiver(1000, sink);
        assertEquals(0, r.uidRefused());
        for (int uid : new int[] {10037, 10037, 0}) {
            try {
                r.receive(uid, frame(0x80), 1);
                fail("deveria recusar");
            } catch (SecurityException expected) {
                // recusado
            }
        }
        assertEquals(3, r.uidRefused());
        assertEquals(0, r.lastRefusedUid());
        assertEquals(1000, r.serviceUid());
        assertEquals(3, sink.refused.size());
        assertArrayEquals(new int[] {1, 10037, 1000}, sink.refused.get(0));
        assertTrue(sink.frames.isEmpty());
        r.receive(1000, frame(0x80), 2);                         // uid certo não conta como recusa
        assertEquals(3, r.uidRefused());
    }

    @Test
    public void estadoDePortasMostraQuadrosRecusadosComUidRecebidoEEsperado() {
        NwdDoorState st = new NwdDoorState();
        assertEquals("", st.refusedText());
        assertFalse(st.describe(0).contains("recusado"));
        st.onUidRefused(true, 10037, 1000);
        assertEquals("portas: 1 quadro recusado (uid 10037 ≠ esperado 1000)", st.refusedText());
        st.onUidRefused(true, 10042, 1000);
        st.onUidRefused(false, 7, 1000);
        String d = st.describe(5000);
        assertTrue(d, d.contains("portas: 2 quadros recusados (uid 10042 ≠ esperado 1000)"));
        assertTrue(d, d.contains("CarInfo: 1 quadro recusado (uid 7 ≠ esperado 1000)"));
        assertEquals(2, st.uidRefusedDoors());
        assertEquals(1, st.uidRefusedCarInfo());
        st.clearStates();                                          // queda do serviço: diagnóstico preservado
        assertEquals(2, st.uidRefusedDoors());
        st.clear();                                                // nova sessão zera
        assertEquals("", st.refusedText());
    }

    @Test
    public void diagnosticoDoProviderMostraUidRecusadoESobreviveAQuedaDoServico() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onUidRefused(true, 10037, 1000);
        assertTrue(p.detail(1000).contains("1 quadro recusado (uid 10037 ≠ esperado 1000)"));
        l.st = NwdCanLink.State.DISCONNECTED;
        p.read(1100, 1100);                                              // o poll na queda não apaga o diagnóstico
        assertTrue(p.detail(1200).contains("uid 10037"));
    }

    @Test
    public void linkPerdidoVoltaPortasAoDesconhecidoMesmoSemOPollVerDisconnected() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onDoorFrame(frame(0x00), 1000);
        assertEquals(Boolean.FALSE, p.read(1100, 1100).doors.frontLeft);
        l.sink.onLinkLost();                                       // queda + reconexão entre dois polls (state segue CONNECTED)
        assertNull(p.read(1200, 1200));                                  // nada de "fechado" antigo
        assertFalse(p.doorState().anyKnown());
        l.sink.onDoorFrame(frame(0x80), 1300);                     // só o próximo quadro volta a valer
        assertEquals(Boolean.TRUE, p.read(1400, 1400).doors.frontLeft);
    }

    @Test
    public void textoDeTudoFechadoNaoAfirmaOCapoQuandoNaoMonitorado() {
        VehicleBodyState.Builder semCapo = VehicleBodyState.builder();
        for (Opening o : Opening.values()) semCapo.opening(o, Status.CLOSED);
        semCapo.opening(Opening.HOOD, Status.UNKNOWN, Quality.UNAVAILABLE);
        VehicleBodyState b = semCapo.build();
        assertTrue(b.allClosedConfirmed());
        assertFalse(b.hoodMonitored());
        assertEquals("Portas e porta-malas fechados (capô não monitorado)", VehicleBodyState.closedLabel(b.hoodMonitored(), false));
        assertEquals("Portas e porta-malas verificados (capô não monitorado)", VehicleBodyState.closedLabel(b.hoodMonitored(), true));
        assertEquals("Portas e porta-malas fechados", VehicleBodyState.closedTitleShort(false));
        assertEquals("Capô não monitorado", VehicleBodyState.closedNote(false));

        VehicleBodyState.Builder seis = VehicleBodyState.builder();
        for (Opening o : Opening.values()) seis.opening(o, Status.CLOSED);
        VehicleBodyState all = seis.build();
        assertTrue(all.allClosedConfirmed());
        assertTrue(all.hoodMonitored());
        assertEquals("Aberturas fechadas", VehicleBodyState.closedLabel(all.hoodMonitored(), false));
        assertEquals("Aberturas verificadas", VehicleBodyState.closedLabel(all.hoodMonitored(), true));
        assertEquals("Aberturas fechadas", VehicleBodyState.closedTitleShort(true));
        assertEquals("Portas: sem dados", VehicleBodyState.unknownTitleShort(true));
        assertEquals("Portas: parcial", VehicleBodyState.unknownTitleShort(false));
        assertEquals("", VehicleBodyState.closedNote(true));
    }

    @Test
    public void chamadaDeUidEstranhoEIgnoradaENadaChegaAoSink() {
        CountingSink sink = new CountingSink();
        NwdDoorReceiver r = new NwdDoorReceiver(1000, sink);
        for (int uid : new int[] {0, 999, 1001, 10037, -1}) {
            try {
                r.receive(uid, frame(0x80), 1);
                fail("uid " + uid + " deveria ser recusado");
            } catch (SecurityException expected) {
                // recusado
            }
            try {
                r.authorize(uid);
                fail("authorize " + uid);
            } catch (SecurityException expected) {
                // recusado
            }
        }
        assertTrue(sink.frames.isEmpty());
        byte[] f = frame(0x80);
        r.receive(1000, f, 2);                                  // uid do serviço NWD passa
        assertEquals(1, sink.frames.size());
        assertArrayEquals(f, sink.frames.get(0));
    }

    @Test
    public void receptorDesabilitadoNoStopIgnoraQuadroTardio() {
        CountingSink sink = new CountingSink();
        NwdDoorReceiver r = new NwdDoorReceiver(1000, sink);
        r.disable();
        assertFalse(r.enabled());
        r.receive(1000, frame(0x80), 1);
        assertTrue(sink.frames.isEmpty());
    }

    // ---------------------------------------------------------------- inscrição 11 / remoção 12

    private static final class RecOps implements NwdDoorSubscription.Ops {
        final List<Integer> sent = new ArrayList<>();
        boolean failAdd;

        @Override public void add() throws Exception {
            NwdTxGuard.require(NwdTxGuard.TX_ADD_DOOR_CALLBACK);
            sent.add(NwdTxGuard.TX_ADD_DOOR_CALLBACK);
            if (failAdd) throw new IllegalStateException("recusado");
        }

        @Override public void remove() throws Exception {
            NwdTxGuard.require(NwdTxGuard.TX_REMOVE_DOOR_CALLBACK);
            sent.add(NwdTxGuard.TX_REMOVE_DOOR_CALLBACK);
        }
    }

    @Test
    public void inscreveComTx11ERemoveComTx12NoStopUmaUnicaVez() {
        NwdDoorSubscription sub = new NwdDoorSubscription();
        RecOps ops = new RecOps();
        assertTrue(sub.subscribe(ops));
        assertTrue(sub.active());
        assertEquals(java.util.Arrays.asList(11), ops.sent);
        assertTrue(sub.unsubscribe(ops));                       // stop()
        assertEquals(java.util.Arrays.asList(11, 12), ops.sent);
        assertFalse(sub.unsubscribe(ops));                      // idempotente
        assertEquals(2, ops.sent.size());
        assertFalse(sub.active());
    }

    @Test
    public void semInscricaoNaoEnviaRemocao() {
        NwdDoorSubscription sub = new NwdDoorSubscription();
        RecOps ops = new RecOps();
        assertFalse(sub.unsubscribe(ops));
        assertTrue(ops.sent.isEmpty());
    }

    @Test
    public void falhaNoAddNaoPropagaMasAindaCancelaNoStop() {
        NwdDoorSubscription sub = new NwdDoorSubscription();
        RecOps ops = new RecOps();
        ops.failAdd = true;
        assertFalse(sub.subscribe(ops));
        assertTrue(sub.error().contains("IllegalStateException"));
        assertTrue(sub.unsubscribe(ops));                       // não sabemos se o serviço aceitou: cancelar é inofensivo
        assertEquals(java.util.Arrays.asList(11, 12), ops.sent);
    }

    @Test
    public void serviceMortoEsqueceSemEnviarNada() {
        NwdDoorSubscription sub = new NwdDoorSubscription();
        RecOps ops = new RecOps();
        sub.subscribe(ops);
        sub.forget();
        assertFalse(sub.unsubscribe(ops));
        assertEquals(java.util.Arrays.asList(11), ops.sent);
    }

    // ---------------------------------------------------------------- provider

    private static final class FakeLink implements NwdCanLink {
        State st = State.IDLE;
        NwdCanLink.Sink sink;

        @Override public boolean servicePresent() { return true; }

        @Override public State state() { return st; }

        @Override public String stateDetail() { return ""; }

        @Override public void start(Sink s) { sink = s; st = State.CONNECTED; }

        @Override public void stop() { st = State.IDLE; sink = null; }
    }

    @Test
    public void providerSemQuadroDePortaNaoInventaFechado() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        assertNull(p.read(1000, 1000));                                 // sem nenhum dado
        l.sink.onDoorFrame(null, 1000);                           // quadro inválido: também continua sem dado
        assertNull(p.read(1000, 1000));
    }

    @Test
    public void providerPublicaAberturasPorQuadroEMantemCapoIndisponivel() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onDoorFrame(frame(0x80 | 0x08), 1000);             // FL e porta-malas abertos
        VehicleSnapshot s = p.read(1500, 1500);
        assertFalse(s.simulated);
        assertEquals(Boolean.TRUE, s.doors.frontLeft);
        assertEquals(Boolean.FALSE, s.doors.frontRight);
        assertEquals(Boolean.FALSE, s.doors.rearLeft);
        assertEquals(Boolean.FALSE, s.doors.rearRight);
        assertEquals(Boolean.TRUE, s.doors.trunk);
        assertNull(s.doors.hood);
        assertTrue(s.unavailable.contains("doors.hood"));
        assertFalse(s.unavailable.contains("doors.front_left"));
        assertFalse(s.noData.contains("doors.front_left"));
        // sem prazo de desatualizado: portas por evento valem até o próximo
        VehicleSnapshot late = p.read(1000 + NwdCanProvider.STALE_MS * 10, 1000 + NwdCanProvider.STALE_MS * 10);
        assertEquals(Boolean.TRUE, late.doors.frontLeft);
        assertTrue(late.stale.isEmpty() || !late.stale.contains("doors.front_left"));
    }

    @Test
    public void providerDescartaPortasAoDesativarEAoCairOServico() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onDoorFrame(frame(0x00), 1000);
        assertEquals(Boolean.FALSE, p.read(1100, 1100).doors.frontLeft);
        l.st = NwdCanLink.State.DISCONNECTED;                      // serviço caiu: mudanças perdidas
        VehicleSnapshot down = p.read(1200, 1200);
        assertNull(down.doors.frontLeft);
        assertTrue(down.unavailable.contains("doors.front_left"));
        l.st = NwdCanLink.State.CONNECTED;                         // reconectou: sem snapshot, continua desconhecido
        assertNull(p.read(1300, 1300));
        p.activate();
        l.sink.onDoorFrame(frame(0x00), 2000);
        p.deactivate();
        assertFalse(p.doorState().anyKnown());
    }

    @Test
    public void snapshotDoProviderGeraEstadoDeCarroceriaEAllClosedSoComAsCincoFechadas() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onDoorFrame(frame(0x00), 1000);
        VehicleBodyState b = VehicleBodyState.fromSnapshot(p.read(1100, 1100));
        assertEquals(Quality.UNAVAILABLE, b.quality(Opening.HOOD));
        assertEquals(Status.UNKNOWN, b.effective(Opening.HOOD));
        assertTrue(b.allClosedConfirmed());                        // as cinco aberturas lidas confirmadas fechadas
        assertEquals(VehicleBodyState.ALL_OPENINGS_MASK & ~Opening.HOOD.bit(), b.confirmableMask());

        l.sink.onDoorFrame(frame(0x10), 1200);                     // BR aberta
        VehicleBodyState open = VehicleBodyState.fromSnapshot(p.read(1300, 1300));
        assertFalse(open.allClosedConfirmed());
        assertEquals(Opening.REAR_RIGHT.bit(), open.openMask());
    }

    @Test
    public void semAsCincoConfirmadasOuComServicoAusenteNaoHaAllClosed() {
        // só o capô indisponível não basta: as cinco abertas/desconhecidas impedem
        VehicleBodyState.Builder bb = VehicleBodyState.builder();
        for (Opening o : Opening.values()) bb.opening(o, Status.CLOSED);
        bb.opening(Opening.TRUNK, Status.UNKNOWN, Quality.NO_DATA);
        bb.opening(Opening.HOOD, Status.UNKNOWN, Quality.UNAVAILABLE);
        assertFalse(bb.build().allClosedConfirmed());
        // fonte inteira ausente: as seis UNAVAILABLE nunca viram "tudo fechado"
        VehicleBodyState.Builder all = VehicleBodyState.builder();
        for (Opening o : Opening.values()) all.opening(o, Status.UNKNOWN, Quality.UNAVAILABLE);
        assertFalse(all.build().allClosedConfirmed());
        // capô com qualidade OK e desconhecido bloqueia (fontes que o fornecem seguem exigindo as seis)
        VehicleBodyState.Builder hoodNoData = VehicleBodyState.builder();
        for (Opening o : Opening.values()) hoodNoData.opening(o, Status.CLOSED);
        hoodNoData.opening(Opening.HOOD, Status.UNKNOWN, Quality.NO_DATA);
        assertFalse(hoodNoData.build().allClosedConfirmed());
        assertEquals(VehicleBodyState.ALL_OPENINGS_MASK, hoodNoData.build().confirmableMask());
    }

    // ---------------------------------------------------------------- controlador de alerta com dado real do provider

    @Test
    public void popupDeAberturasFuncionaComQuadroRealEAllClosedSoComCincoFechadas() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        VehicleAlertController c = new VehicleAlertController();
        UiContext ui = new UiContext(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "nwd_can");
        long t = 10_000;

        l.sink.onDoorFrame(frame(0x80), t);                        // motorista aberta
        Result r = c.update(VehicleBodyState.fromSnapshot(p.read(t, t)), ui, t);
        t += 200;
        r = c.update(VehicleBodyState.fromSnapshot(p.read(t, t)), ui, t);
        assertEquals(State.EXPANDED, r.state);
        assertEquals(Opening.FRONT_LEFT.bit(), r.openMask);
        assertEquals("Porta do motorista aberta", r.title());
        assertFalse(r.allClosedConfirmed);
        assertFalse(r.unknownPresent);                             // o capô indisponível não conta como "outras sem dado"

        l.sink.onDoorFrame(frame(0x00), t);                        // fechou (quadro de mudança)
        t += 100;
        r = c.update(VehicleBodyState.fromSnapshot(p.read(t, t)), ui, t);
        t += 500;
        r = c.update(VehicleBodyState.fromSnapshot(p.read(t, t)), ui, t);
        assertEquals(State.HIDDEN, r.state);
        assertTrue(r.allClosedConfirmed);
        assertFalse(r.unknownPresent);
    }

    @Test
    public void controladorNaoAfirmaTudoFechadoSemQuadroEmSnapshotComCapoIndisponivel() {
        VehicleAlertController c = new VehicleAlertController();
        UiContext ui = new UiContext(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "nwd_can");
        VehicleBodyState.Builder bb = VehicleBodyState.builder().timestamp(10_000);
        for (Opening o : Opening.values()) bb.opening(o, Status.UNKNOWN, Quality.NO_DATA);
        bb.opening(Opening.HOOD, Status.UNKNOWN, Quality.UNAVAILABLE);
        Result r = c.update(bb.build(), ui, 10_000);
        assertFalse(r.allClosedConfirmed);
        assertTrue(r.unknownPresent);
    }
}
