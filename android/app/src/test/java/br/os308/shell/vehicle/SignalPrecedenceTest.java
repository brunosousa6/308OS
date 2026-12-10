package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import br.os308.shell.vehicle.SignalEvidence.Confidence;
import br.os308.shell.vehicle.SignalEvidence.OriginClass;
import br.os308.shell.vehicle.psa.PsaAee2004Candidate;
import br.os308.shell.vehicle.psa.PsaCanEvidence;

/**
 * R8 (receita 2026-12-10): fonte unica por sinal. Evidencias sinteticas montadas na JVM (nao sao captura de carro).
 * Relogio monotonico fixo em NOW; a idade de cada evidencia sai de NOW - recebido.
 */
public class SignalPrecedenceTest {
    static final long NOW = 1_000_000L;

    private static SignalEvidence ev(String id, double v, OriginClass c, long ageMs, boolean confirmed, boolean sim) {
        return SignalEvidence.of(id, v, "u", "teste", c, NOW - ageMs, NOW, confirmed ? Confidence.CONFIRMED : Confidence.PROBABLE, 0, sim,
                confirmed);
    }

    private static List<SignalEvidence> list(SignalEvidence... e) { return new ArrayList<>(Arrays.asList(e)); }

    // ---- DTO

    @Test public void valorInvalidoNaoViraEvidencia() {
        assertNull(SignalEvidence.of("rpm", null, "rpm", "x", OriginClass.OBD_MODE01, NOW, NOW, Confidence.CONFIRMED, 0, false, true));
        assertNull(SignalEvidence.of("rpm", Double.NaN, "rpm", "x", OriginClass.OBD_MODE01, NOW, NOW, Confidence.CONFIRMED, 0, false, true));
        assertNull(SignalEvidence.of("rpm", Double.POSITIVE_INFINITY, "rpm", "x", OriginClass.OBD_MODE01, NOW, NOW, Confidence.CONFIRMED, 0, false, true));
        assertNull(SignalEvidence.of("", 1.0, "rpm", "x", OriginClass.OBD_MODE01, NOW, NOW, Confidence.CONFIRMED, 0, false, true));
        assertNull(SignalEvidence.of("rpm", 1.0, "rpm", "x", null, NOW, NOW, Confidence.CONFIRMED, 0, false, true));
    }

    @Test public void idadeSaiDoRelogioMonotonicoEInstanteDesconhecidoNuncaEVivo() {
        SignalEvidence a = ev("rpm", 800, OriginClass.OBD_MODE01, 1500, true, false);
        assertEquals(1500, a.ageMs);
        SignalEvidence never = SignalEvidence.of("rpm", 800.0, "rpm", "x", OriginClass.OBD_MODE01, SignalBank.NEVER, NOW,
                Confidence.CONFIRMED, 0, false, true);
        assertEquals(Long.MAX_VALUE, never.ageMs);
        assertFalse(SignalPrecedence.select("rpm", list(never), false).present());
    }

    @Test public void simuladoNuncaFicaConfirmadoNemEstimadoManual() {
        assertFalse(ev("rpm", 800, OriginClass.OBD_MODE01, 10, true, true).vehicleConfirmed);
        assertTrue(ev("rpm", 800, OriginClass.OBD_MODE01, 10, true, false).vehicleConfirmed);
        assertFalse(ev("ethanol_pct", 30, OriginClass.ESTIMATED, 0, true, false).vehicleConfirmed);
        assertFalse(ev("ethanol_pct", 30, OriginClass.MANUAL, 0, true, false).vehicleConfirmed);
    }

    // ---- R8: fontes simultaneas

    @Test public void canVelocidadeValidaEObdRpmVivoFicamAmbosDisponiveisComOrigemCorreta() {
        List<SignalEvidence> all = list(
                ev(SignalPrecedence.SPEED, 62, OriginClass.OEM_CAN, 400, true, false),
                ev(SignalPrecedence.SPEED, 60, OriginClass.OBD_MODE01, 300, true, false),
                ev(SignalPrecedence.RPM, 2100, OriginClass.OBD_MODE01, 300, true, false));
        SignalPrecedence.Choice sp = SignalPrecedence.select(SignalPrecedence.SPEED, all, false);
        SignalPrecedence.Choice rpm = SignalPrecedence.select(SignalPrecedence.RPM, all, false);
        assertTrue(sp.live());
        assertEquals(OriginClass.OEM_CAN, sp.evidence.originClass);
        assertEquals(62.0, sp.value(), 1e-9);
        assertTrue(rpm.live());
        assertEquals(OriginClass.OBD_MODE01, rpm.evidence.originClass);
        assertEquals(2100.0, rpm.value(), 1e-9);
    }

    @Test public void velocidadeCaiParaObdQuandoCanVenceERpmNaoPassaPeloCan() {
        List<SignalEvidence> all = list(
                ev(SignalPrecedence.SPEED, 62, OriginClass.OEM_CAN, SignalBank.Level.FAST.limitMs + 1, true, false),
                ev(SignalPrecedence.SPEED, 60, OriginClass.OBD_MODE01, 300, true, false),
                ev(SignalPrecedence.RPM, 900, OriginClass.OEM_CAN, 100, true, false),
                ev(SignalPrecedence.RPM, 2100, OriginClass.OBD_MODE01, 300, true, false));
        assertEquals(OriginClass.OBD_MODE01, SignalPrecedence.select(SignalPrecedence.SPEED, all, false).evidence.originClass);
        assertEquals("RPM: OBD atual vence o CAN", 2100.0, SignalPrecedence.select(SignalPrecedence.RPM, all, false).value(), 1e-9);
    }

    // ---- R8: vencido / ausente, sem zero

    @Test public void vencidoSemPoliticaDeVencidoViraAusenteNuncaZero() {
        long past = SignalBank.Level.FAST.limitMs + 1;
        SignalPrecedence.Choice c = SignalPrecedence.select(SignalPrecedence.SPEED,
                list(ev(SignalPrecedence.SPEED, 62, OriginClass.OEM_CAN, past, true, false),
                        ev(SignalPrecedence.SPEED, 60, OriginClass.OBD_MODE01, past, true, false)), false);
        assertFalse(c.present());
        assertNull("sem leitura = null, nunca 0", c.value());
        assertNull(c.liveValue());
        assertSame(SignalBank.State.UNAVAILABLE, c.state);
    }

    @Test public void tanqueVencidoMostraComEstadoDesatualizadoEDepoisSome() {
        long past = SignalBank.Level.SLOW.limitMs + 1_000;
        SignalPrecedence.Choice st = SignalPrecedence.select(SignalPrecedence.TANK,
                list(ev(SignalPrecedence.TANK, 41, OriginClass.OBD_MODE01, past, true, false)), false);
        assertTrue(st.stale());
        assertFalse(st.live());
        assertEquals(41.0, st.value(), 1e-9);
        assertNull("vencido nunca vira valor 'ao vivo'", st.liveValue());
        assertFalse(st.mayFeedRealTrip());
        long gone = SignalBank.Level.SLOW.limitMs + SignalBank.STALE_HOLD_MS + 1;
        assertFalse(SignalPrecedence.select(SignalPrecedence.TANK,
                list(ev(SignalPrecedence.TANK, 41, OriginClass.OBD_MODE01, gone, true, false)), false).present());
    }

    @Test public void vivoDeMenorPrioridadeVenceVencidoDeMaiorPrioridade() {
        long past = SignalBank.Level.SLOW.limitMs + 1_000;
        SignalPrecedence.Choice c = SignalPrecedence.select(SignalPrecedence.TANK,
                list(ev(SignalPrecedence.TANK, 55, OriginClass.OEM_CAN, past, true, false),
                        ev(SignalPrecedence.TANK, 40, OriginClass.OBD_MODE01, 1_000, true, false)), false);
        assertTrue(c.live());
        assertEquals(OriginClass.OBD_MODE01, c.evidence.originClass);
    }

    @Test public void semPoliticaOuListaVaziaNaoEscolheNada() {
        assertFalse(SignalPrecedence.select("sinal_desconhecido", list(ev("sinal_desconhecido", 5, OriginClass.OBD_MODE01, 1, true, false)), false).present());
        assertFalse(SignalPrecedence.select(SignalPrecedence.RPM, new ArrayList<SignalEvidence>(), false).present());
        assertFalse(SignalPrecedence.select(SignalPrecedence.RPM, null, false).present());
        assertFalse(SignalPrecedence.select(null, list(ev("rpm", 1, OriginClass.OBD_MODE01, 1, true, false)), false).present());
    }

    // ---- R8: simulado / candidato PSA

    @Test public void simuladoNaoPromoveNemMisturaComReal() {
        SignalEvidence sim = ev(SignalPrecedence.RPM, 3000, OriginClass.OBD_MODE01, 10, true, true);
        assertFalse(sim.vehicleConfirmed);
        SignalPrecedence.Choice real = SignalPrecedence.select(SignalPrecedence.RPM, list(sim), false);
        assertFalse("simulado nao entra no modo real", real.present());
        SignalPrecedence.Choice simOnly = SignalPrecedence.select(SignalPrecedence.RPM, list(sim), true);
        assertTrue(simOnly.live());
        assertTrue(simOnly.simulated());
        assertFalse("simulado nunca grava viagem real", simOnly.mayFeedRealTrip());
        // com real e simulado presentes, cada modo ve so o seu
        SignalEvidence realE = ev(SignalPrecedence.RPM, 900, OriginClass.OBD_MODE01, 10, true, false);
        assertEquals(900.0, SignalPrecedence.select(SignalPrecedence.RPM, list(sim, realE), false).value(), 1e-9);
        assertEquals(3000.0, SignalPrecedence.select(SignalPrecedence.RPM, list(sim, realE), true).value(), 1e-9);
        assertTrue(SignalPrecedence.select(SignalPrecedence.RPM, list(realE), false).mayFeedRealTrip());
    }

    @Test public void canNaoConfirmadoEEcuNaoConfirmadaNuncaVencem() {
        SignalEvidence canUnconfirmed = ev(SignalPrecedence.SPEED, 80, OriginClass.OEM_CAN, 10, false, false);
        assertFalse(canUnconfirmed.vehicleConfirmed);
        assertFalse(SignalPrecedence.select(SignalPrecedence.SPEED, list(canUnconfirmed), false).present());
        SignalEvidence obd = ev(SignalPrecedence.SPEED, 70, OriginClass.OBD_MODE01, 10, true, false);
        assertEquals(OriginClass.OBD_MODE01, SignalPrecedence.select(SignalPrecedence.SPEED, list(canUnconfirmed, obd), false).evidence.originClass);
        SignalEvidence ecu = ev(SignalPrecedence.ETHANOL, 25, OriginClass.ECU_PROPRIETARY, 10, false, false);
        assertFalse(SignalPrecedence.select(SignalPrecedence.ETHANOL, list(ecu), false).present());
        assertFalse("Raise sem politica para estes sinais nem confirmado",
                SignalPrecedence.select(SignalPrecedence.SPEED, list(ev(SignalPrecedence.SPEED, 50, OriginClass.OEM_RAISE, 10, true, false)), false).present());
    }

    @Test public void candidatoPsaDeTanqueNuncaViraFonteReal() {
        byte[] f161 = {0, 0, 0, 62, 0, 0, 0};   // 0x161 (LS.CONF, DLC 7) byte 4 = 62 % (decoder candidato, quadro sintetico)
        Double pct = PsaAee2004Candidate.tankPercent161(f161);
        assertNotNull(pct);
        PsaCanEvidence pe = new PsaCanEvidence(0x161, PsaCanEvidence.BUS_LS_CONF, "FILTERED_FUEL_LEVEL", pct, "%", NOW - 100, false);
        SignalEvidence cand = SignalEvidence.fromPsaCandidate(SignalPrecedence.TANK, pe, NOW);
        assertNotNull(cand);
        assertEquals(OriginClass.OEM_CAN, cand.originClass);
        assertEquals(Confidence.UNVERIFIED, cand.confidence);
        assertFalse(cand.vehicleConfirmed);
        assertEquals(PsaCanEvidence.SOURCE, cand.source);
        SignalPrecedence.Choice c = SignalPrecedence.select(SignalPrecedence.TANK, list(cand), false);
        assertFalse("candidato PSA nunca e fonte real", c.present());
        assertNull(c.value());
        // nem mesmo promovido por engano com outra fonte presente: OBD vence
        SignalEvidence obd = ev(SignalPrecedence.TANK, 38, OriginClass.OBD_MODE01, 1_000, true, false);
        assertEquals(38.0, SignalPrecedence.select(SignalPrecedence.TANK, list(cand, obd), false).value(), 1e-9);
    }

    @Test public void tanqueNuncaAceitaEstimadoNemManual() {
        List<SignalEvidence> all = list(ev(SignalPrecedence.TANK, 50, OriginClass.ESTIMATED, 0, false, false),
                ev(SignalPrecedence.TANK, 50, OriginClass.MANUAL, 0, false, false));
        assertFalse("nada de 'Tanque 50 L' de fixture", SignalPrecedence.select(SignalPrecedence.TANK, all, false).present());
    }

    // ---- etanol: leitura > premissa

    @Test public void etanolLidoVenceAPremissaEAPremissaNaoEMedicao() {
        SignalEvidence premise = ev(SignalPrecedence.ETHANOL, 30, OriginClass.ESTIMATED, 9_999_999, false, false);
        SignalPrecedence.Choice p = SignalPrecedence.select(SignalPrecedence.ETHANOL, list(premise), false);
        assertTrue(p.estimated());
        assertEquals(30.0, p.value(), 1e-9);
        assertFalse("premissa nunca alimenta viagem real como medicao", p.mayFeedRealTrip());
        SignalEvidence read = ev(SignalPrecedence.ETHANOL, 27, OriginClass.OBD_MODE01, 2_000, true, false);
        SignalPrecedence.Choice r = SignalPrecedence.select(SignalPrecedence.ETHANOL, list(premise, read), false);
        assertEquals(OriginClass.OBD_MODE01, r.evidence.originClass);
        assertEquals(27.0, r.value(), 1e-9);
        // leitura vencida alem da retencao: volta para a premissa marcada como estimada
        SignalEvidence old = ev(SignalPrecedence.ETHANOL, 27, OriginClass.OBD_MODE01, SignalBank.Level.SLOW.limitMs + SignalBank.STALE_HOLD_MS + 1, true, false);
        assertTrue(SignalPrecedence.select(SignalPrecedence.ETHANOL, list(premise, old), false).estimated());
    }

    @Test public void calibracaoViajaNaEvidencia() {
        SignalEvidence e = SignalEvidence.of(SignalPrecedence.ETHANOL, 30.0, "%", "perfil", OriginClass.ESTIMATED, NOW, NOW, Confidence.PROBABLE, 3, false, false);
        assertEquals(3, e.calibrationVersion);
        assertEquals(0, e.ageMs);
    }
}
