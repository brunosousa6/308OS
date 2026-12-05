package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.NwdBroadcastDecode;
import br.os308.shell.vehicle.NwdBroadcastLink;
import br.os308.shell.vehicle.NwdBroadcastState;
import br.os308.shell.vehicle.NwdCanLink;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdCarInfo;
import br.os308.shell.vehicle.VehicleAlertController;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Broadcasts da NWD (ré, iluminação, aviso de portas) no provider nwd_can: decodificação estrita (só Byte 0/1),
 * valor inválido = desconhecido, evento por evento independente do CarInfo, descarte de evento tardio, e integração
 * com VehicleBodyState / VehicleAlertController. Somente leitura: nada aqui envia broadcast.
 */
public class NwdBroadcastTest {

    static final class FakeCan implements NwdCanLink {
        State st = State.IDLE;
        @Override public boolean servicePresent() { return true; }
        @Override public State state() { return st; }
        @Override public String stateDetail() { return "d"; }
        @Override public void start(Sink s) { st = State.CONNECTED; }
        @Override public void stop() { st = State.IDLE; }
    }

    static final class FakeBroadcast implements NwdBroadcastLink {
        State st = State.IDLE;
        Sink sink;
        int starts, stops;
        @Override public State state() { return st; }
        @Override public String detail() { return ""; }
        @Override public void start(Sink s) { sink = s; starts++; st = State.ACTIVE; }
        @Override public void stop() { stops++; st = State.IDLE; sink = null; }
    }

    private static final Byte B0 = (byte) 0, B1 = (byte) 1;

    private static NwdCarInfo frame(long at) {
        NwdCarInfo c = new NwdCarInfo();
        c.receivedAtMs = at;
        c.instantanSpeed = 0;
        c.engineSpeed = -1;
        c.handbrake = 0;
        c.leftTurnSignal = 0;
        c.rightTurnSignal = 0;
        c.accStatus = 1;
        return c;
    }

    private static NwdCanProvider provider(FakeCan can, FakeBroadcast bc) {
        NwdCanProvider p = new NwdCanProvider(can, bc);
        p.activate();
        return p;
    }

    // ------------------------------------------------------------------ decodificação

    @Test
    public void somenteByteZeroOuUmEhAceito() {
        assertEquals(Boolean.TRUE, NwdBroadcastDecode.binary(B1));
        assertEquals(Boolean.FALSE, NwdBroadcastDecode.binary(B0));
        assertNull(NwdBroadcastDecode.binary((byte) 2));
        assertNull(NwdBroadcastDecode.binary((byte) -1));
        assertNull(NwdBroadcastDecode.binary(1));            // int: a NWD leria como 0 (getByteExtra): não confirmado
        assertNull(NwdBroadcastDecode.binary(1L));
        assertNull(NwdBroadcastDecode.binary(Boolean.TRUE));
        assertNull(NwdBroadcastDecode.binary("1"));
        assertNull(NwdBroadcastDecode.binary(new Object()));
        assertNull(NwdBroadcastDecode.binary(null));         // extra ausente
    }

    @Test
    public void reNaoViraOffNemOnComSaidaForcadaOuExtraInvalido() {
        assertEquals(Boolean.TRUE, NwdBroadcastDecode.reverse(B1, null));
        assertEquals(Boolean.FALSE, NwdBroadcastDecode.reverse(B0, 0));
        assertNull(NwdBroadcastDecode.reverse(B0, 2));       // watchdog do BackcarManager: não prova o sensor
        assertNull(NwdBroadcastDecode.reverse(B1, 2));
        assertNull(NwdBroadcastDecode.reverse(null, null));
        assertNull(NwdBroadcastDecode.reverse((byte) 5, null));
        assertEquals(Boolean.TRUE, NwdBroadcastDecode.reverse(B1, "2"));   // check_from não numérico não é saída forçada
    }

    @Test
    public void leituraInicialDeSettingsTratadoComoDesconhecidoQuandoAusenteOuEstranho() {
        assertEquals(Boolean.TRUE, NwdBroadcastDecode.reverseFromSetting(1));
        assertEquals(Boolean.FALSE, NwdBroadcastDecode.reverseFromSetting(0));
        assertNull(NwdBroadcastDecode.reverseFromSetting(2));
        assertNull(NwdBroadcastDecode.reverseFromSetting(NwdBroadcastDecode.SETTING_MISSING));
        assertEquals(Boolean.TRUE, NwdBroadcastDecode.illuminationFromSetting(2));
        assertEquals(Boolean.TRUE, NwdBroadcastDecode.illuminationFromSetting(3));    // bit 1 (freio de mão) junto
        assertEquals(Boolean.FALSE, NwdBroadcastDecode.illuminationFromSetting(1));   // só freio de mão: sem luz
        assertEquals(Boolean.FALSE, NwdBroadcastDecode.illuminationFromSetting(0));
        assertNull(NwdBroadcastDecode.illuminationFromSetting(-1));
        assertNull(NwdBroadcastDecode.illuminationFromSetting(NwdBroadcastDecode.SETTING_MISSING));
    }

    @Test
    public void chavesDeExtraPorAcao() {
        assertEquals("extra_back_state", NwdBroadcastDecode.extraKey(NwdBroadcastDecode.ACTION_BACKCAR));
        assertEquals("extra_ill_state", NwdBroadcastDecode.extraKey(NwdBroadcastDecode.ACTION_ILL));
        assertEquals("extra_can_door_state", NwdBroadcastDecode.extraKey(NwdBroadcastDecode.ACTION_DOOR_NOTICE));
        assertNull(NwdBroadcastDecode.extraKey("com.nwd.can.action_show_car_door"));   // Parcelable da NWD: não usada
        assertNull(NwdBroadcastDecode.extraKey(null));
    }

    // ------------------------------------------------------------------ estado

    @Test
    public void leituraInicialSoValeSemEventoEEventoInvalidoTornaDesconhecido() {
        NwdBroadcastState st = new NwdBroadcastState();
        st.onSetting(NwdBroadcastDecode.SETTING_BACKCAR, 1, 100);
        assertEquals(Boolean.TRUE, st.reverse());
        st.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B0, null, 200);
        assertEquals(Boolean.FALSE, st.reverse());
        st.onSetting(NwdBroadcastDecode.SETTING_BACKCAR, 1, 300);          // leitura tardia não sobrescreve o evento
        assertEquals(Boolean.FALSE, st.reverse());
        st.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, "lixo", null, 400);
        assertNull(st.reverse());                                          // inválido: não mantém o antigo
        assertEquals(1, st.invalid());
        st.onSetting(NwdBroadcastDecode.SETTING_BACKCAR, 0, 500);          // já houve evento: seed ignorado
        assertNull(st.reverse());
    }

    @Test
    public void saidaForcadaDaReTornaDesconhecidaEEhContada() {
        NwdBroadcastState st = new NwdBroadcastState();
        st.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 100);
        assertEquals(Boolean.TRUE, st.reverse());
        st.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B0, 2, 200);
        assertNull(st.reverse());
        assertEquals(1, st.forcedExit());
        assertEquals(0, st.invalid());                                     // saída forçada é um evento válido, só não prova o sensor
    }

    @Test
    public void avisoDePortaExpiraEZeroNuncaEhFechada() {
        NwdBroadcastState st = new NwdBroadcastState();
        assertNull(st.doorNotice(0));
        st.onBroadcast(NwdBroadcastDecode.ACTION_DOOR_NOTICE, B1, null, 1000);
        assertEquals(Boolean.TRUE, st.doorNotice(1000 + NwdBroadcastState.DOOR_NOTICE_TTL_MS));
        assertEquals(Boolean.FALSE, st.doorNotice(1000 + NwdBroadcastState.DOOR_NOTICE_TTL_MS + 1));   // expirou: sem aviso
        st.onBroadcast(NwdBroadcastDecode.ACTION_DOOR_NOTICE, B0, null, 2000);
        assertEquals(Boolean.FALSE, st.doorNotice(2000));
        st.onBroadcast(NwdBroadcastDecode.ACTION_DOOR_NOTICE, (byte) 7, null, 3000);
        assertNull(st.doorNotice(3000));
    }

    @Test
    public void acaoDesconhecidaEhIgnorada() {
        NwdBroadcastState st = new NwdBroadcastState();
        st.onBroadcast("com.nwd.can.action_show_car_door", B1, null, 100);
        assertEquals(0, st.events());
        assertFalse(st.anyKnown(100));
    }

    // ------------------------------------------------------------------ provider

    @Test
    public void reEFarolDeBroadcastPreenchemOSnapshotEIndependemDoCarInfoStale() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        assertEquals(1, bc.starts);
        ((NwdCanLink.Sink) p).onCarInfo(frame(1000));
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1200);
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_ILL, B1, null, 1300);

        VehicleSnapshot s = p.read(2000, 2000);
        assertEquals(Boolean.TRUE, s.reverse);
        assertEquals(Boolean.TRUE, s.lights.illumination);
        assertEquals(Boolean.TRUE, s.lights.headlights);
        assertFalse(s.noData.contains("reverse"));
        assertFalse(s.unavailable.contains("reverse"));
        assertFalse(s.simulated);

        // CarInfo desatualizado (carro parado): ré/faróis são por evento e continuam valendo
        VehicleSnapshot old = p.read(1000 + NwdCanProvider.STALE_MS + 1, 1000 + NwdCanProvider.STALE_MS + 1);
        assertTrue(old.stale.contains("speed_kmh"));
        assertEquals(Boolean.TRUE, old.reverse);
        assertEquals(Boolean.TRUE, old.lights.headlights);

        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B0, null, 5000);
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_ILL, B0, null, 5100);
        VehicleSnapshot off = p.read(5200, 5200);
        assertEquals(Boolean.FALSE, off.reverse);
        assertEquals(Boolean.FALSE, off.lights.headlights);
    }

    @Test
    public void somenteBroadcastsSemCarInfoDaSnapshotNaoNulo() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        assertNull(p.read(1000, 1000));                                          // nada recebido: "sem dados"
        bc.sink.onSetting(NwdBroadcastDecode.SETTING_BACKCAR, 0, 1000);   // leitura inicial: ré inativa
        VehicleSnapshot s = p.read(1100, 1100);
        assertNotNull(s);
        assertEquals(Boolean.FALSE, s.reverse);
        assertTrue(s.noData.contains("speed_kmh"));                        // o CarInfo ainda não chegou
        assertNull(s.speedKmh);
        assertTrue(s.noData.contains("lights.headlights"));               // ILL sem leitura inicial nem evento
        assertNull(s.lights.headlights);
    }

    @Test
    public void valorInvalidoOuExtraAusenteViraDesconhecidoNoSnapshot() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        ((NwdCanLink.Sink) p).onCarInfo(frame(1000));
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, null, null, 1100);   // extra ausente
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_ILL, (byte) 9, null, 1100);   // fora de faixa
        VehicleSnapshot s = p.read(1200, 1200);
        assertNull(s.reverse);
        assertNull(s.lights.headlights);
        assertTrue(s.noData.contains("reverse"));
        assertTrue(s.noData.contains("lights.headlights"));
        assertNull(s.doors.nwdNotice);
    }

    @Test
    public void saidaForcadaDeixaAReDesconhecidaNoSnapshot() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        ((NwdCanLink.Sink) p).onCarInfo(frame(1000));
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1100);
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B0, 2, 1200);
        VehicleSnapshot s = p.read(1300, 1300);
        assertNull(s.reverse);
        assertTrue(s.noData.contains("reverse"));
    }

    @Test
    public void eventoDepoisDeDesativarOuDeSessaoAnteriorEhDescartado() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        NwdBroadcastLink.Sink old = bc.sink;
        old.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 100);
        assertEquals(Boolean.TRUE, p.broadcastState().reverse());
        p.deactivate();
        assertEquals(1, bc.stops);
        assertNull(p.broadcastState().reverse());                          // estado descartado ao desativar
        old.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 200); // entrega em curso quando stop() ocorreu
        old.onSetting(NwdBroadcastDecode.SETTING_BACKCAR, 1, 200);
        assertNull(p.broadcastState().reverse());
        p.activate();                                                      // nova sessão: Sink novo
        old.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 300); // Sink velho de outra geração
        assertNull(p.broadcastState().reverse());
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 400);
        assertEquals(Boolean.TRUE, p.broadcastState().reverse());
    }

    @Test
    public void receiverComFalhaOuServicoAusenteMarcaIndisponivel() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        ((NwdCanLink.Sink) p).onCarInfo(frame(1000));
        bc.st = NwdBroadcastLink.State.FAILED;
        VehicleSnapshot s = p.read(1100, 1100);
        assertNull(s.reverse);
        assertTrue(s.unavailable.contains("reverse"));
        assertTrue(s.unavailable.contains("lights.headlights"));
        assertFalse(s.noData.contains("reverse"));
        // serviço da NWD ausente: nem o sinal de broadcast pode existir
        can.st = NwdCanLink.State.ABSENT;
        bc.st = NwdBroadcastLink.State.ACTIVE;
        VehicleSnapshot a = p.read(1200, 1200);
        assertTrue(a.unavailable.contains("reverse"));
    }

    @Test
    public void broadcastsContinuamComServicoCanForaQuandoOReceiverEstaAtivo() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 100);
        can.st = NwdCanLink.State.FAILED;                                  // binder do CAN recusado; receiver segue ativo
        VehicleSnapshot s = p.read(200, 200);
        assertEquals(Boolean.TRUE, s.reverse);
        assertTrue(s.unavailable.contains("speed_kmh"));
    }

    @Test
    public void semCanalDeBroadcastOComportamentoAnteriorFicaIntacto() {
        FakeCan can = new FakeCan();
        NwdCanProvider p = new NwdCanProvider(can);
        p.activate();
        assertNull(p.read(1000, 1000));
        ((NwdCanLink.Sink) p).onCarInfo(frame(1000));
        VehicleSnapshot s = p.read(1100, 1100);
        assertNull(s.reverse);
        assertTrue(s.unavailable.contains("reverse"));                     // sem canal: indisponível, nunca inventado
        assertTrue(p.detail(1100).contains("sem canal"));
    }

    // ------------------------------------------------------------------ portas: "alguma porta"

    @Test
    public void avisoDePortaNuncaPreencheAberturasNemConfirmaFechadas() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        ((NwdCanLink.Sink) p).onCarInfo(frame(1000));
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_DOOR_NOTICE, B1, null, 1100);
        VehicleSnapshot s = p.read(1200, 1200);
        assertEquals(Boolean.TRUE, s.doors.nwdNotice);
        assertNull(s.doors.frontLeft);
        assertNull(s.doors.rearRight);
        assertNull(s.doors.trunk);
        assertTrue(s.noData.contains("doors.rear_right"));            // sem quadro DoorInfo: sem dado (o aviso não preenche)
        assertTrue(s.noData.contains("doors.trunk"));
        assertTrue(s.unavailable.contains("doors.hood"));
        VehicleBodyState b = VehicleBodyState.fromSnapshot(s);
        assertEquals(VehicleBodyState.OnOff.ON, b.doorNotice());
        for (VehicleBodyState.Opening o : VehicleBodyState.Opening.values()) {
            assertEquals(o.name(), VehicleBodyState.Status.UNKNOWN, b.effective(o));
        }
        assertFalse(b.allClosedConfirmed());

        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_DOOR_NOTICE, B0, null, 1300);   // aviso oculto: NÃO é "fechadas"
        VehicleBodyState off = VehicleBodyState.fromSnapshot(p.read(1400, 1400));
        assertEquals(VehicleBodyState.OnOff.OFF, off.doorNotice());
        assertFalse(off.allClosedConfirmed());
        for (VehicleBodyState.Opening o : VehicleBodyState.Opening.values()) {
            assertEquals(VehicleBodyState.Status.UNKNOWN, off.effective(o));
        }
    }

    // ------------------------------------------------------------------ VehicleBodyState / controller

    @Test
    public void faroligadoChegaAoBodyStateEDesconhecidoNaoViraApagado() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        ((NwdCanLink.Sink) p).onCarInfo(frame(1000));
        VehicleBodyState unknown = VehicleBodyState.fromSnapshot(p.read(1100, 1100));
        assertEquals(VehicleBodyState.OnOff.UNKNOWN, unknown.light(VehicleBodyState.Light.HEADLIGHTS));
        assertEquals(VehicleBodyState.OnOff.UNKNOWN, unknown.doorNotice());
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_ILL, B1, null, 1200);
        VehicleBodyState on = VehicleBodyState.fromSnapshot(p.read(1300, 1300));
        assertEquals(VehicleBodyState.OnOff.ON, on.light(VehicleBodyState.Light.HEADLIGHTS));
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_ILL, B0, null, 1400);
        VehicleBodyState off = VehicleBodyState.fromSnapshot(p.read(1500, 1500));
        assertEquals(VehicleBodyState.OnOff.OFF, off.light(VehicleBodyState.Light.HEADLIGHTS));
    }

    @Test
    public void reEngatadaDoBroadcastAdiaOAvisoDeAberturaNoController() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        ((NwdCanLink.Sink) p).onCarInfo(frame(1000));
        VehicleBodyState open = VehicleBodyState.builder().timestamp(1000).source("nwd_can")
                .opening(VehicleBodyState.Opening.FRONT_LEFT, VehicleBodyState.Status.OPEN).build();

        // ré ainda desconhecida (sem evento): aviso adiado por segurança
        VehicleAlertController c1 = new VehicleAlertController();
        VehicleSnapshot unknown = p.read(1100, 1100);
        VehicleAlertController.UiContext u0 = VehicleAlertController.UiContext.fromSnapshot(unknown, true, false, false, "nwd_can");
        assertEquals(VehicleAlertController.Reverse.UNKNOWN, u0.reverse);
        c1.update(open, u0, 1000);
        assertEquals(VehicleAlertController.Reason.REVERSE_UNKNOWN, c1.update(open, u0, 1300).reason);

        // ré ENGATADA pelo broadcast
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B1, null, 1400);
        VehicleAlertController c2 = new VehicleAlertController();
        VehicleAlertController.UiContext u1 = VehicleAlertController.UiContext.fromSnapshot(p.read(1500, 1500), true, false, false, "nwd_can");
        assertEquals(VehicleAlertController.Reverse.ACTIVE, u1.reverse);
        c2.update(open, u1, 1000);
        VehicleAlertController.Result r = c2.update(open, u1, 1300);
        assertEquals(VehicleAlertController.State.DEFERRED, r.state);
        assertEquals(VehicleAlertController.Reason.REVERSE_ACTIVE, r.reason);

        // ré desengatada: o adiamento por ré some (o estado visual segue as demais regras, ex.: velocidade)
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_BACKCAR, B0, null, 1600);
        VehicleAlertController.UiContext u2 = VehicleAlertController.UiContext.fromSnapshot(p.read(1700, 1700), true, false, false, "nwd_can");
        assertEquals(VehicleAlertController.Reverse.INACTIVE, u2.reverse);
        VehicleAlertController.Result after = c2.update(open, u2, 1800);
        assertTrue(after.reason != VehicleAlertController.Reason.REVERSE_ACTIVE);
        assertTrue(after.reason != VehicleAlertController.Reason.REVERSE_UNKNOWN);
        assertTrue(after.state != VehicleAlertController.State.DEFERRED);
    }

    @Test
    public void avisoDePortaNoControllerNaoMudaEstadoNemVersao() {
        VehicleAlertController c = new VehicleAlertController();
        VehicleAlertController.UiContext ui = new VehicleAlertController.UiContext(true, VehicleAlertController.Motion.STOPPED,
                VehicleAlertController.Reverse.INACTIVE, false, false, "nwd_can");
        VehicleBodyState none = VehicleBodyState.builder().timestamp(1000).source("nwd_can").build();
        VehicleAlertController.Result r0 = c.update(none, ui, 1000);
        assertFalse(r0.doorNotice);
        VehicleBodyState notice = none.toBuilder().doorNotice(VehicleBodyState.OnOff.ON).build();
        VehicleAlertController.Result r1 = c.update(notice, ui, 1100);
        assertTrue(r1.doorNotice);
        assertEquals(r0.version, r1.version);                              // nada a re-animar
        assertEquals(r0.state, r1.state);
        assertEquals(r0.openMask, r1.openMask);
        assertFalse(r1.allClosedConfirmed);                                // continua sem poder afirmar "tudo fechado"
        // snapshot antigo (> 5 s): o aviso deixa de valer
        assertFalse(c.tick(1100 + VehicleAlertController.DEFAULT_STALE_AFTER_MS + 1).doorNotice);
    }

    @Test
    public void detalheDoDiagnosticoMostraBroadcastsSemAfirmarPortas() {
        FakeCan can = new FakeCan();
        FakeBroadcast bc = new FakeBroadcast();
        NwdCanProvider p = provider(can, bc);
        bc.sink.onBroadcast(NwdBroadcastDecode.ACTION_DOOR_NOTICE, B1, null, 100);
        String d = p.detail(200);
        assertTrue(d, d.contains("broadcasts NWD"));
        assertTrue(d, d.contains("aviso de porta=1"));
        assertTrue(d, d.contains("≠ porta aberta por abertura"));
    }
}
