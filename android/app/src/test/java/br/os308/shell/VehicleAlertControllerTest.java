package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import br.os308.shell.vehicle.VehicleAlertController;
import br.os308.shell.vehicle.VehicleAlertController.Motion;
import br.os308.shell.vehicle.VehicleAlertController.Reason;
import br.os308.shell.vehicle.VehicleAlertController.Result;
import br.os308.shell.vehicle.VehicleAlertController.Reverse;
import br.os308.shell.vehicle.VehicleAlertController.State;
import br.os308.shell.vehicle.VehicleAlertController.UiContext;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Quality;
import br.os308.shell.vehicle.VehicleBodyState.Status;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Controlador de alerta de aberturas: debounce 200 ms, confirmação de fechamento 500 ms, contexto, stale, provider. */
public class VehicleAlertControllerTest {
    private static final Opening FL = Opening.FRONT_LEFT, FR = Opening.FRONT_RIGHT, RL = Opening.REAR_LEFT;
    private static final Opening HOOD = Opening.HOOD, TRUNK = Opening.TRUNK;

    private VehicleAlertController c;
    private UiContext ui;
    private long t;

    @Before
    public void setUp() {
        c = new VehicleAlertController(); // 200 / 500 / 5000 ms
        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        t = 10_000;
    }

    private static UiContext ctx(boolean shell, Motion m, Reverse r, boolean cam, boolean ext, String provider) {
        return new UiContext(shell, m, r, cam, ext, provider);
    }

    /** Todas as aberturas fechadas (OK), exceto as listadas, abertas. */
    private static VehicleBodyState body(long ts, boolean sim, Opening... open) {
        VehicleBodyState.Builder b = VehicleBodyState.builder().timestamp(ts).simulated(sim);
        for (Opening o : Opening.values()) b.opening(o, Status.CLOSED);
        for (Opening o : open) b.opening(o, Status.OPEN);
        return b.build();
    }

    private Result feed(Opening... open) { return c.update(body(t, false, open), ui, t); }

    private Result advance(long ms, Opening... open) {
        t += ms;
        return feed(open);
    }

    private Result expandedWith(Opening... open) {
        feed(open);
        Result r = advance(200, open);
        assertEquals(State.EXPANDED, r.state);
        return r;
    }

    // ---------------------------------------------------------------- debounce / fechamento

    @Test
    public void aberturaSoAcionaAposDebounceDe200ms() {
        Result r = feed(FL);
        assertEquals(State.HIDDEN, r.state);
        assertEquals(t + 200, c.nextWakeMs());                 // um único agendamento, sem loop
        assertEquals(State.HIDDEN, advance(199, FL).state);
        r = advance(1, FL);
        assertEquals(State.EXPANDED, r.state);
        assertEquals(FL.bit(), r.openMask);
        assertEquals("Porta do motorista aberta", r.title());
    }

    @Test
    public void tickSemNovoSnapshotVenceOsTemporizadores() {
        long t0 = t;
        feed(FL);
        assertEquals(State.HIDDEN, c.tick(t0 + 150).state);
        assertEquals(State.EXPANDED, c.tick(t0 + 200).state);
    }

    @Test
    public void bounceMenorQue200msNuncaAlerta() {
        feed();
        int v = c.result().version;
        for (int i = 0; i < 20; i++) {
            assertEquals(State.HIDDEN, advance(300, FL).state);
            assertEquals(State.HIDDEN, advance(120).state);   // fechou antes de 200 ms
        }
        assertEquals(v, c.result().version);                  // nem uma mudança visível ao aviso
        assertEquals(0, c.result().latchedMask);
    }

    @Test
    public void fechamentoPrecisaDe500msContinuos() {
        expandedWith(FL);
        Result r = advance(100);                               // fechou
        assertEquals(State.EXPANDED, r.state);
        assertEquals(FL.bit(), r.openMask);                    // ainda mostrada até confirmar
        assertEquals(State.EXPANDED, advance(499).state);      // 499 ms fechada: ainda não confirmou
        r = advance(1);
        assertEquals(State.HIDDEN, r.state);
        assertEquals(0, r.openMask);
        assertTrue(r.allClosedConfirmed);
        assertEquals(-1L, c.nextWakeMs());
    }

    @Test
    public void reaberturaDuranteConfirmacaoMantemMesmoAlertaSemRepetir() {
        expandedWith(FL);
        int v = c.result().version;
        advance(300);                                          // fechada por 300 ms
        Result r = advance(100);
        assertEquals(State.EXPANDED, r.state);
        r = advance(100, FL);                                  // reabriu
        assertEquals(v, r.version);                            // nada piscou, nenhum alerta novo
        r = advance(700, FL);
        assertEquals(v, r.version);
        assertEquals(State.EXPANDED, r.state);
        advance(10);                                           // novo fechamento: reinicia a contagem
        r = advance(499);
        assertEquals(State.EXPANDED, r.state);
        assertEquals(State.HIDDEN, advance(1).state);
    }

    @Test
    public void eventosDuplicadosNaoRepetemAlertaPorQuadro() {
        Result first = expandedWith(FL);
        int v = first.version;
        for (int i = 0; i < 200; i++) assertEquals(v, advance(16, FL).version);
        assertEquals(State.EXPANDED, c.result().state);
    }

    // ---------------------------------------------------------------- múltiplas aberturas

    @Test
    public void multiplasAberturasMesmoPopupEFechamentoParcial() {
        expandedWith(FL);
        feed(FL, FR);
        Result r = advance(200, FL, FR);
        assertEquals(State.EXPANDED, r.state);
        assertEquals(FL.bit() | FR.bit(), r.openMask);
        assertEquals("2 aberturas abertas", r.title());
        assertTrue(r.isOpen(FL) && r.isOpen(FR));

        advance(10, FR);                                       // FL fechou
        r = advance(500, FR);
        assertEquals(State.EXPANDED, r.state);                 // parcial: FR continua
        assertEquals(FR.bit(), r.openMask);
        assertFalse(r.allClosedConfirmed);

        advance(10);                                           // FR fechou
        r = advance(500);
        assertEquals(State.HIDDEN, r.state);
        assertTrue(r.allClosedConfirmed);
    }

    @Test
    public void novaAberturaEmDebounceNaoEncerraAvisoVisivel() {
        expandedWith(FL);
        advance(10);                                           // FL fechou (confirma aos +500 ms)
        advance(390, FR);                                      // FR abre em +400 ms; ainda em debounce
        Result r = advance(110, FR);                           // FL confirmada fechada; FR com 110 ms de debounce
        assertEquals(State.EXPANDED, r.state);
        assertEquals(FL.bit(), r.openMask);                    // retida até a nova abertura resolver
        r = advance(100, FR);                                  // FR passa pelo debounce
        assertEquals(State.EXPANDED, r.state);
        assertEquals(FR.bit(), r.openMask);
        assertTrue(r.visible());
    }

    @Test
    public void capoETampaTambemAcionam() {
        feed(HOOD, TRUNK);
        Result r = advance(200, HOOD, TRUNK);
        assertEquals(State.EXPANDED, r.state);
        assertEquals(HOOD.bit() | TRUNK.bit(), r.openMask);
    }

    // ---------------------------------------------------------------- contexto

    @Test
    public void movimentoOuVelocidadeDesconhecidaViraBannerCompacto() {
        expandedWith(FL);
        ui = ctx(true, Motion.MOVING, Reverse.INACTIVE, false, false, "p1");
        Result r = advance(16, FL);
        assertEquals(State.COMPACT, r.state);
        assertEquals(Reason.MOVING, r.reason);
        ui = ctx(true, Motion.UNKNOWN, Reverse.INACTIVE, false, false, "p1");
        r = advance(16, FL);
        assertEquals(State.COMPACT, r.state);
        assertEquals(Reason.SPEED_UNKNOWN, r.reason);
        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        assertEquals(State.EXPANDED, advance(16, FL).state);   // reavalia o nível: parou
    }

    @Test
    public void popupModalNaoAbreComVelocidadeDesconhecidaDesdeOInicio() {
        ui = ctx(true, Motion.UNKNOWN, Reverse.INACTIVE, false, false, "p1");
        feed(FL);
        Result r = advance(200, FL);
        assertEquals(State.COMPACT, r.state);
    }

    @Test
    public void reAtivaCameraOuReNaoConfiavelNuncaEncobrem() {
        ui = ctx(true, Motion.STOPPED, Reverse.ACTIVE, false, false, "p1");
        feed(FL);
        Result r = advance(200, FL);
        assertEquals(State.DEFERRED, r.state);
        assertEquals(Reason.REVERSE_ACTIVE, r.reason);
        assertFalse(r.visible());
        assertTrue(r.safeAreaOnly);
        assertTrue(r.bannerAllowed);

        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, true, false, "p1");
        r = advance(16, FL);
        assertEquals(State.DEFERRED, r.state);
        assertEquals(Reason.CAMERA_ACTIVE, r.reason);

        ui = ctx(true, Motion.STOPPED, Reverse.UNKNOWN, false, false, "p1");
        r = advance(16, FL);
        assertEquals(State.DEFERRED, r.state);
        assertEquals(Reason.REVERSE_UNKNOWN, r.reason);

        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        r = advance(16, FL);
        assertEquals(State.EXPANDED, r.state);
        assertFalse(r.safeAreaOnly);
    }

    @Test
    public void reAtivaTemPrioridadeSobreMovimento() {
        ui = ctx(true, Motion.MOVING, Reverse.ACTIVE, false, false, "p1");
        feed(FL);
        assertEquals(State.DEFERRED, advance(200, FL).state);
    }

    @Test
    public void appExternoPostergaEReavaliaAoVoltar() {
        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, true, "p1");
        feed(FL);
        Result r = advance(200, FL);
        assertEquals(State.DEFERRED, r.state);
        assertEquals(Reason.EXTERNAL_APP, r.reason);
        assertFalse(r.bannerAllowed);                          // nada sobre o app externo
        for (int i = 0; i < 50; i++) assertEquals(State.DEFERRED, advance(100, FL).state);
        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        assertEquals(State.EXPANDED, advance(16, FL).state);   // snapshot atual, sem precisar de nova borda
    }

    // ---------------------------------------------------------------- retomada (nível, não borda)

    @Test
    public void retomadaAvaliaSnapshotAtualQuandoPortaContinuaAberta() {
        ui = ctx(false, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        feed(FL);
        Result bg = advance(200, FL);
        assertEquals(State.DEFERRED, bg.state);
        assertEquals(Reason.SHELL_BACKGROUND, bg.reason);
        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        assertEquals(State.EXPANDED, advance(5000, FL).state);
    }

    @Test
    public void retomadaSemTerVistoAPortaAbrirRespeitaDebounce() {
        ui = ctx(false, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        advance(0);                                            // só viu tudo fechado
        t += 60_000;                                           // 1 min sem atualizações (suspenso)
        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        assertEquals(State.HIDDEN, feed(FL).state);
        assertEquals(State.EXPANDED, advance(200, FL).state);
    }

    @Test
    public void portaQueAbriuEFechouEmSegundoPlanoNaoGeraPopupNaRetomada() {
        ui = ctx(false, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        feed(FL);
        advance(200, FL);                                      // acionou, DEFERRED
        t += 30_000;                                           // sem atualizações
        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        Result r = feed();                                     // snapshot atual: tudo fechado
        assertEquals(State.HIDDEN, r.state);                   // não pisca EXPANDED
        advance(600);
        assertEquals(State.HIDDEN, c.result().state);
        assertEquals(0, c.result().latchedMask);
    }

    // ---------------------------------------------------------------- stale / perda

    @Test
    public void snapshotVelhoViraIndisponivelSemDeclararTudoFechado() {
        Result r = expandedWith(FL);
        assertEquals(t + 5000 + 1, c.nextWakeMs());            // vence o stale do snapshot
        r = c.tick(t + 5001);
        assertTrue(r.unavailable);
        assertTrue(r.stale);
        assertFalse(r.allClosedConfirmed);
        assertEquals(0, r.openMask);                           // não mantém "porta aberta" confirmada fictícia
        assertEquals(State.COMPACT, r.state);                  // modal vira banner de indisponibilidade
        assertEquals(Reason.DATA_UNAVAILABLE, r.reason);
        assertEquals(FL.bit(), r.latchedMask);                 // mas o episódio NÃO é encerrado como "fechado"
        r = c.tick(t + 600_000);
        assertEquals(State.COMPACT, r.state);

        long now = t + 600_100;                                // dado volta, ainda aberta
        r = c.update(body(now, false, FL), ui, now);
        assertEquals(State.EXPANDED, r.state);
        assertFalse(r.unavailable);
        assertEquals(FL.bit(), r.openMask);
    }

    @Test
    public void qualidadeStaleNaAberturaTambemTornaIndisponivel() {
        expandedWith(FL);
        VehicleBodyState b = body(t, false, FL).toBuilder().opening(FL, Status.OPEN, Quality.STALE).build();
        t += 16;
        Result r = c.update(b, ui, t);
        assertTrue(r.unavailable);
        assertTrue(r.stale);
        assertEquals(0, r.openMask);
        assertTrue((r.unknownMask & FL.bit()) != 0);
        assertEquals(State.COMPACT, r.state);
        assertFalse(r.display.effective(FL) == Status.OPEN);   // renderer: tracejado, não aberta nem fechada
        assertEquals(Status.UNKNOWN, r.display.effective(FL));
    }

    @Test
    public void semDadosNuncaViraTudoFechado() {
        Result r = c.update(VehicleBodyState.unknown(), ui, t);
        assertEquals(State.HIDDEN, r.state);
        assertTrue(r.unavailable);
        assertFalse(r.allClosedConfirmed);
        assertTrue(r.unknownPresent);
    }

    @Test
    public void perdaDeSinalDuranteFechamentoNaoConfirmaFechamento() {
        expandedWith(FL);
        VehicleBodyState lost = VehicleBodyState.builder().timestamp(t).build();
        for (int i = 0; i < 10; i++) {
            t += 1000;
            assertEquals(State.COMPACT, c.update(lost, ui, t).state);
        }
        assertEquals(FL.bit(), c.result().latchedMask);
        assertFalse(c.result().allClosedConfirmed);
        advance(100);                                          // dado volta fechado
        assertEquals(State.COMPACT, c.result().state);
        assertEquals(State.HIDDEN, advance(500).state);        // só agora, com confirmação de 500 ms
    }

    @Test
    public void desconhecidosImpedemTudoFechadoMasEncerramOAviso() {
        expandedWith(FL);
        VehicleBodyState.Builder bb = body(t, false).toBuilder().opening(HOOD, Status.UNKNOWN, Quality.NO_DATA);
        t += 10;
        c.update(bb.timestamp(t).build(), ui, t);
        t += 500;
        Result r = c.update(bb.timestamp(t).build(), ui, t);
        assertEquals(State.HIDDEN, r.state);                   // as que acionaram estão fechadas
        assertFalse(r.allClosedConfirmed);                     // mas o capô é desconhecido
        assertTrue(r.unknownPresent);
    }

    // ---------------------------------------------------------------- manual

    @Test
    public void recolherManualPersisteAteOFimDoEpisodio() {
        expandedWith(FL);
        Result r = c.collapse(t);
        assertEquals(State.COMPACT, r.state);
        assertEquals(Reason.MANUAL_COLLAPSE, r.reason);
        feed(FL, FR);
        r = advance(200, FL, FR);                              // nova abertura: segue recolhido (regra documentada)
        assertEquals(State.COMPACT, r.state);
        assertEquals(FL.bit() | FR.bit(), r.openMask);
        r = c.expand(t);
        assertEquals(State.EXPANDED, r.state);
        c.collapse(t);
        advance(10);
        assertEquals(State.HIDDEN, advance(500).state);        // episódio acaba
        feed(RL);
        assertEquals(State.EXPANDED, advance(200, RL).state);  // novo episódio volta ao modal
    }

    @Test
    public void recolhimentoNaoSuperaPostergacao() {
        expandedWith(FL);
        c.collapse(t);
        ui = ctx(true, Motion.STOPPED, Reverse.ACTIVE, false, false, "p1");
        assertEquals(State.DEFERRED, advance(16, FL).state);
        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "p1");
        assertEquals(State.COMPACT, advance(16, FL).state);    // volta recolhido
    }

    // ---------------------------------------------------------------- provider

    @Test
    public void trocaDeProviderLimpaEstadoSemTransportarSimulacao() {
        c.update(body(t, true, FL), ui, t);
        t += 200;
        Result r = c.update(body(t, true, FL), ui, t);
        assertEquals(State.EXPANDED, r.state);
        assertTrue(r.simulated);

        ui = ctx(true, Motion.STOPPED, Reverse.INACTIVE, false, false, "real");
        t += 16;
        r = c.update(body(t, false, FL), ui, t);               // real: porta aberta, mas é leitura nova
        assertEquals(State.HIDDEN, r.state);
        assertFalse(r.simulated);
        assertEquals(0, r.latchedMask);
        assertEquals(State.EXPANDED, advance(200, FL).state);  // exige novo debounce no provider real

        // fecha no real: nada do estado simulado reaparece
        advance(10);
        assertEquals(State.HIDDEN, advance(500).state);
    }

    @Test
    public void trocaDeSimuladoParaRealMesmoIdTambemLimpa() {
        c.update(body(t, true, FL), ui, t);
        t += 200;
        assertEquals(State.EXPANDED, c.update(body(t, true, FL), ui, t).state);
        t += 16;
        Result r = c.update(body(t, false), ui, t);
        assertEquals(State.HIDDEN, r.state);
        assertEquals(0, r.latchedMask);
        assertFalse(r.simulated);
    }

    @Test
    public void resetLimpaTudo() {
        expandedWith(FL);
        Result r = c.reset();
        assertEquals(State.HIDDEN, r.state);
        assertEquals(-1L, c.nextWakeMs());
        assertEquals(0, r.latchedMask);
    }

    // ---------------------------------------------------------------- estresse

    @Test
    public void cemCiclosAbreFechaSemVazarNemRepetir() {
        feed();
        final int v0 = c.result().version;
        int shown = 0, hidden = 0;
        State last = State.HIDDEN;
        for (int i = 0; i < 100; i++) {
            Opening o = i % 2 == 0 ? FL : TRUNK;
            Result r = feed(o);
            for (int k = 0; k < 5; k++) {                       // eventos repetidos durante o debounce
                t += 40;
                r = feed(o);
            }
            assertEquals(State.EXPANDED, r.state);
            if (last != State.EXPANDED) shown++;
            last = r.state;
            for (int k = 0; k < 10; k++) {                      // sobe e desce rápido, mas já confirmado aberto: sem efeito
                t += 30;
                feed(o);
            }
            t += 20;
            feed();                                            // fecha
            t += 499;
            r = feed();
            assertEquals(State.EXPANDED, r.state);
            t += 1;
            r = feed();
            assertEquals(State.HIDDEN, r.state);
            if (last != State.HIDDEN) hidden++;
            last = r.state;
            assertEquals(0, r.latchedMask);
            assertEquals(-1L, c.nextWakeMs());
            t += 1000;
        }
        assertEquals(100, shown);
        assertEquals(100, hidden);
        assertEquals(200, c.result().version - v0);            // exatamente 2 mudanças visíveis por ciclo
    }

    @Test
    public void semAgendamentoEmRepousoHidden() {
        feed();
        assertEquals(-1L, c.nextWakeMs());
        assertEquals(State.HIDDEN, c.result().state);
        assertTrue(c.result().allClosedConfirmed);
    }

    // ---------------------------------------------------------------- conversões

    @Test
    public void estadoDoSnapshotNuloVirDesconhecidoEQualidadeVemDosIds() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.timestampMs = 5;
        s.source = "simulated";
        s.simulated = true;
        s.doors.frontLeft = true;
        s.doors.frontRight = false;
        s.doors.rearLeft = true;           // mas stale
        s.stale.add("doors.rear_left");
        s.doors.trunk = null;              // nunca recebido
        VehicleBodyState b = VehicleBodyState.fromSnapshot(s);
        assertEquals(Status.OPEN, b.effective(FL));
        assertEquals(Status.CLOSED, b.effective(FR));
        assertEquals(Status.UNKNOWN, b.effective(RL));
        assertEquals(Quality.STALE, b.quality(RL));
        assertEquals(Status.UNKNOWN, b.effective(TRUNK));
        assertEquals(Status.UNKNOWN, b.effective(HOOD));
        assertTrue(b.simulated);
        assertFalse(b.allClosedConfirmed());
        assertEquals(FL.bit(), b.openMask());
        for (VehicleBodyState.Light l : VehicleBodyState.Light.values())
            assertEquals(VehicleBodyState.OnOff.UNKNOWN, b.light(l));
        for (VehicleBodyState.Sector sec : VehicleBodyState.Sector.values())
            assertEquals(VehicleBodyState.Level.UNKNOWN, b.sensor(sec));

        VehicleSnapshot none = VehicleSnapshot.noData("obd2", false, 9);
        none.doors.frontLeft = true;       // valor residual deve ser ignorado com ALL_SIGNALS
        VehicleBodyState n = VehicleBodyState.fromSnapshot(none);
        assertEquals(0, n.openMask());
        assertEquals(VehicleBodyState.ALL_OPENINGS_MASK, n.unknownMask());
    }

    @Test
    public void contextoDoSnapshotEConservador() {
        VehicleSnapshot s = new VehicleSnapshot();
        UiContext u = UiContext.fromSnapshot(s, true, false, false, "x");
        assertEquals(Motion.UNKNOWN, u.motion);
        assertEquals(Reverse.UNKNOWN, u.reverse);
        s.speedKmh = 0f;
        s.reverse = false;
        u = UiContext.fromSnapshot(s, true, false, false, "x");
        assertEquals(Motion.STOPPED, u.motion);
        assertEquals(Reverse.INACTIVE, u.reverse);
        s.speedKmh = 3f;                   // abaixo do limiar de movimento do app, mas NÃO é "parado confirmado"
        assertEquals(Motion.MOVING, UiContext.fromSnapshot(s, true, false, false, "x").motion);
        s.speedKmh = 0f;
        s.stale.add("speed_kmh");
        assertEquals(Motion.UNKNOWN, UiContext.fromSnapshot(s, true, false, false, "x").motion);
        s.stale.clear();
        s.unavailable.add("reverse");
        assertEquals(Reverse.UNKNOWN, UiContext.fromSnapshot(s, true, false, false, "x").reverse);
    }

    @Test
    public void estadoTemIgualdadeVisualQueIgnoraRelogio() {
        VehicleBodyState a = body(1, false, FL), b = body(2, false, FL), d = body(1, false, FR);
        assertTrue(a.sameVisual(b));
        assertFalse(a.equals(b));
        assertFalse(a.sameVisual(d));
        assertNotSame(a, b);
    }
}
