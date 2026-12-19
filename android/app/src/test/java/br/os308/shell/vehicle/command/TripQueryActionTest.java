package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdTxGuard;

/**
 * C41 (D6): botão "Atualizar Trip e autonomia". Allowlist exata (só FD 04 8F 33/34/35), chave desligada = nada enviado, limite de taxa,
 * bytes exatos, parada de emergência, caixa ausente e modo real fechado = SIMULADO. Porta fake do Binder (nada real).
 */
public class TripQueryActionTest {
    private VehicleCommandExecutorTest.Facts facts;
    private VehicleCommandExecutorTest.Rx rx;
    private VehicleCommandExecutorTest.Port port;
    private EmergencyStop stop;
    private CommandAudit audit;
    private boolean switchOn;
    private long clockMs;
    private TripQueryAction act;

    private final MonoClock clock = new MonoClock() {
        @Override public long nowMs() { return clockMs; }
    };

    private TripQueryAction build(boolean realOpen) {
        NwdTripQueryTransport real = new NwdTripQueryTransport(port);
        VehicleCommandExecutor ex = realOpen
                ? new VehicleCommandExecutor(facts, rx, new SimulatorTransport(), real, new RealModeGate.LocalPermission() {
                    @Override public boolean explicitlyGranted() { return true; }
                }, stop, audit, VehicleCommandCatalog.forTestWithRaiseMaturity(CommandMaturity.PARKED_PILOT_APPROVED), true, null)
                : new VehicleCommandExecutor(facts, rx, real, RealModeGate.DENIED, stop, audit);   // construtor público = produção
        return new TripQueryAction(new BooleanSupplier() {
            @Override public boolean getAsBoolean() { return switchOn; }
        }, ex, stop, new VehicleFactsReadOnlyAdapter(clock), clock);
    }

    @Before public void setUp() {
        facts = new VehicleCommandExecutorTest.Facts();
        rx = new VehicleCommandExecutorTest.Rx();
        port = new VehicleCommandExecutorTest.Port();
        stop = new EmergencyStop();
        audit = new CommandAudit();
        switchOn = true;
        clockMs = 1_000;
        act = build(true);
    }

    // ---- chave desligada

    @Test public void chaveDesligadaNadaEhEnviadoNemArmado() {
        switchOn = false;
        TripQueryAction.Outcome o = act.request();
        assertEquals(TripQueryAction.State.OFF, o.state);
        assertEquals(0, port.received.size());
        assertEquals("nem auditoria: o executor nem foi chamado", 0, audit.entries().size());
        assertFalse("sem a chave o toque nunca arma a confirmação", act.confirm());
        switchOn = true;
        assertFalse("o toque anterior com a chave desligada não deixou nada armado", act.confirm());
    }

    // ---- bytes exatos

    @Test public void chaveLigadaEnviaExatamenteOsTresQuadros() {
        TripQueryAction.Outcome o = act.request();
        assertEquals(TripQueryAction.State.AWAITING, o.state);
        assertEquals(Arrays.asList("FD048F3300", "FD048F3400", "FD048F3500"), port.received);          // o que o Binder recebe (checksum reservado)
        assertEquals(Arrays.asList("FD048F33C6", "FD048F34C7", "FD048F35C8"), port.wire);               // o que a NWD põe na UART (literal de campo)
    }

    @Test public void semRespostaNoLogDizEnviadoSemConfirmacao() {
        act.request();
        rx.now += CommandPolicy.TIMEOUT_MS + 1;
        TripQueryAction.Outcome o = act.poll();
        assertEquals(TripQueryAction.State.SENT_UNCONFIRMED, o.state);
        assertEquals("Enviado, sem confirmação.", o.text);
        assertEquals("a janela vencida não reenvia", 3, port.received.size());
    }

    // ---- limite de taxa

    @Test public void segundaConsultaDentroDaJanelaEhRecusadaInteira() {
        act.request();
        assertEquals("em voo", TripQueryAction.State.REFUSED, act.request().state);
        rx.now += CommandPolicy.TIMEOUT_MS + 1;
        act.poll();
        TripQueryAction.Outcome o = act.request();
        assertEquals("sem resposta: backoff/orçamento de 3 quadros por 10 s", TripQueryAction.State.REFUSED, o.state);
        assertEquals("nenhum quadro extra", 3, port.received.size());
        assertTrue(o.text.startsWith("Não enviado: "));
    }

    // ---- recusas

    @Test public void paradaDeEmergenciaBloqueiaTudoAteReiniciar() {
        act.emergencyStop();
        assertTrue(act.stopped());
        TripQueryAction.Outcome o = act.request();
        assertEquals(TripQueryAction.State.REFUSED, o.state);
        assertEquals(0, port.received.size());
        rx.now += 10 * CommandPolicy.WINDOW_MS;
        assertEquals("passar o tempo não rearma", TripQueryAction.State.REFUSED, act.request().state);
        assertEquals(0, port.received.size());
    }

    @Test public void caixaAusenteOuCarroEmMovimentoNaoEnviaNada() {
        port.alive = false;
        assertEquals(TripQueryAction.State.REFUSED, act.request().state);
        port.alive = true;
        facts.stationary = Tri.FALSE;
        assertEquals(TripQueryAction.State.REFUSED, act.request().state);
        facts.stationary = Tri.UNKNOWN;
        rx.now += 10 * CommandPolicy.WINDOW_MS;
        assertEquals(TripQueryAction.State.REFUSED, act.request().state);
        assertEquals(0, port.received.size());
    }

    @Test public void modoRealFechadoExecutaSimuladoENadaSai() {
        act = build(false);
        TripQueryAction.Outcome o = act.request();
        assertEquals(TripQueryAction.State.SIMULATED, o.state);
        assertTrue(o.text.startsWith("SIMULADO"));
        assertEquals("nada vai ao Binder", 0, port.received.size());
    }

    // ---- confirmação em dois toques

    @Test public void confirmacaoExigeSegundoToqueDentroDaJanela() {
        clockMs = 10_000;
        assertFalse(act.confirm());
        clockMs += TripQueryAction.CONFIRM_WINDOW_MS;
        assertTrue(act.confirm());
        assertFalse("a armação é consumida", act.confirm());
        clockMs += TripQueryAction.CONFIRM_WINDOW_MS + 1;
        assertFalse("fora da janela só rearma", act.confirm());
    }

    // ---- allowlist exata (varredura)

    @Test public void soOsTresQuadrosPassamNaGuardaDeEnvio() {
        int accepted = 0;
        for (int type = 0; type < 256; type++) {
            for (int last = 0; last < 256; last++) {
                byte[] p = {(byte) 0xFD, 0x04, (byte) 0x8F, (byte) type, (byte) last};
                boolean ok = NwdQueryGuard.check(NwdQueryGuard.TX_WRITE_CHECKSUM_DATA, p).allowed;
                assertEquals("tipo " + type + " último " + last, (type >= 0x33 && type <= 0x35) && last == 0, ok);
                if (ok) accepted++;
            }
        }
        assertEquals(3, accepted);
    }

    @Test public void soATransacao5EOSoPayloadsDeCincoBytesPassam() {
        byte[] good = RaiseTripQueryFrames.binderPayload(RaiseTripQuery.TRIP_A);
        for (int code = -3; code < 200; code++) {
            assertEquals("código " + code, code == 5, NwdQueryGuard.check(code, good).allowed);
        }
        for (int len = 0; len <= 20; len++) {
            byte[] p = Arrays.copyOf(good, len);
            assertEquals("tamanho " + len, len == 5, NwdQueryGuard.check(5, p).allowed);
        }
        assertFalse(NwdQueryGuard.check(5, null).allowed);
        assertFalse("quadro da UART (com checksum) nunca é payload", NwdQueryGuard.check(5, RaiseTripQueryFrames.wire(RaiseTripQuery.TRIP_A)).allowed);
    }

    @Test public void guardaDeLeituraContinuaRecusandoATransacao5() {
        assertFalse(NwdTxGuard.isAllowed(NwdQueryGuard.TX_WRITE_CHECKSUM_DATA));
        for (int c : NwdTxGuard.allowedCodes()) assertTrue(c != NwdQueryGuard.TX_WRITE_CHECKSUM_DATA);
    }

    @Test public void tabelaFechadaTemSoTresConsultas() {
        assertEquals(3, RaiseTripQuery.trio().length);
        assertEquals(0x33, RaiseTripQuery.TRIP_INSTANT.type());
        assertEquals(0x34, RaiseTripQuery.TRIP_A.type());
        assertEquals(0x35, RaiseTripQuery.TRIP_B.type());
        assertTrue(RaiseTripQueryFrames.TABLE_OK);
    }
}
