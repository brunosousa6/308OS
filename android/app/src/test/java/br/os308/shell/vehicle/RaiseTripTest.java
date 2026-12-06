package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

import br.os308.shell.vehicle.BoardModel.State;

/**
 * Computador de bordo original (Raise) sobre quadros SINTÉTICOS (montados pelo formato do código da NWD; não são captura do
 * carro): origem, estado por idade, unidade do consumo desconhecida, experimental, simulado e ausência.
 */
public class RaiseTripTest {
    private static final long T0 = 1_000_000_000L;
    private static final RaiseTrip.Cfg RAW = new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN);

    static NwdTripFrame frame(int type, int a, int b, int c) {
        int[] p = {a >> 8, a & 255, b >> 8, b & 255, c >> 8, c & 255};
        StringBuilder sb = new StringBuilder(String.format("2E%02X06", type));
        int sum = type + 6;
        for (int v : p) {
            sb.append(String.format("%02X", v));
            sum += v;
        }
        NwdTripFrame f = NwdTripFrame.parse(sb.append(String.format("%02X", (sum & 255) ^ 255)).toString());
        assertNotNull(f);
        return f;
    }

    private static NwdTripStore store(boolean sim) {
        NwdTripStore s = new NwdTripStore(new br.os308.shell.FakeMono(T0));
        s.put(frame(NwdTripFrame.INSTANT, 85, 540, 1200), T0, sim);   // 8,5 (bruto), autonomia 540, distância
        s.put(frame(NwdTripFrame.TRIP_A, 92, 41, 123), T0, sim);      // 9,2 médio, 41 km/h, 123 km
        return s;
    }

    @Test public void semStoreTudoSemQuadro() {
        RaiseTrip r = RaiseTrip.compute(null, RAW, T0);
        assertTrue(r.empty());
        assertFalse(r.everReceived);
        assertEquals(State.MISSING, r.inst.state);
        assertNull(r.inst.value);
        assertEquals("—", r.inst.display());
        assertEquals("—", r.aKm.display());
    }

    @Test public void unidadeDesconhecidaMostraBrutoNuncaKmPorLitro() {
        RaiseTrip r = RaiseTrip.compute(store(false), RAW, T0 + 1000);
        assertNull(r.inst.value);
        assertEquals(8.5f, r.inst.raw, 0.001f);
        assertTrue(r.inst.display().startsWith("bruto "));
        assertFalse(r.inst.unitKnown);
        assertFalse(r.inst.live());
        assertTrue(r.inst.label().contains("unidade a confirmar"));
        assertEquals("só dado de consumo depende da unidade: a distância é km", 123.0, r.aKm.value, 0.0);
    }

    @Test public void experimentalEnquantoNaoValidadoEOrigemRaise() {
        RaiseTrip r = RaiseTrip.compute(store(false), RAW, T0 + 1000);
        assertTrue(r.aKm.experimental);
        assertFalse(r.validated());
        assertTrue(r.aKm.label().contains("experimental"));
        assertTrue(r.aKm.label().startsWith(RaiseTrip.ORIGIN));
        RaiseTrip v = RaiseTrip.compute(store(false), new RaiseTrip.Cfg(true, RaiseTrip.Unit.KMPL), T0 + 1000);
        assertFalse(v.aKm.experimental);
        assertEquals(8.5, v.inst.value, 0.001);
        assertTrue(v.inst.live());
    }

    @Test public void l100ConverteParaKmPorLitro() {
        RaiseTrip r = RaiseTrip.compute(store(false), new RaiseTrip.Cfg(true, RaiseTrip.Unit.L100), T0);
        assertEquals(100.0 / 8.5, r.inst.value, 0.01);
    }

    @Test public void dadoVelhoVenceEDepoisSome() {
        NwdTripStore s = store(false);
        RaiseTrip live = RaiseTrip.compute(s, RAW, T0 + NwdTripStore.TTL_MS);
        assertEquals(State.LIVE, live.aKm.state);
        RaiseTrip stale = RaiseTrip.compute(s, RAW, T0 + NwdTripStore.TTL_MS + 1000);
        assertEquals(State.STALE, stale.aKm.state);
        assertFalse("vencido não é atual", stale.aKm.live());
        assertTrue(stale.aKm.label().contains("vencido"));
        assertEquals("consumo instantâneo nunca fica 'vencido'", State.MISSING, stale.inst.state);
        RaiseTrip gone = RaiseTrip.compute(s, RAW, T0 + NwdTripStore.TTL_MS + RaiseTrip.HOLD_MS + 1000);
        assertEquals(State.MISSING, gone.aKm.state);
        assertNull(gone.aKm.value);
        assertTrue(gone.empty());
        assertTrue("distingue 'só ficou velho' de 'nunca chegou'", gone.everReceived);
    }

    @Test public void relogioParaTrasEhSemDado() {
        RaiseTrip r = RaiseTrip.compute(store(false), RAW, T0 - 5000);
        assertEquals(State.MISSING, r.aKm.state);
        assertNull(r.aKm.value);
    }

    @Test public void consumoZeroEhSemValorNaoZero() {
        NwdTripStore s = new NwdTripStore();
        s.put(frame(NwdTripFrame.INSTANT, 0, 540, 1200), T0, false);
        RaiseTrip r = RaiseTrip.compute(s, new RaiseTrip.Cfg(true, RaiseTrip.Unit.KMPL), T0);
        assertEquals(State.MISSING, r.inst.state);
        assertNull(r.inst.value);
        assertEquals(State.LIVE, r.range.state);   // o resto do quadro segue válido
    }

    @Test public void campoInvalidoNoQuadroEhSemValor() {
        NwdTripStore s = new NwdTripStore();
        s.put(frame(NwdTripFrame.TRIP_A, 92, 999, 123), T0, false);   // velocidade média 999 > 250: inválida pela regra da NWD
        RaiseTrip r = RaiseTrip.compute(s, RAW, T0);
        assertEquals(State.MISSING, r.aSpeed.state);
        assertNull(r.aSpeed.value);
        assertEquals(123.0, r.aKm.value, 0.0);
    }

    @Test public void quadroSimuladoFicaSimulado() {
        RaiseTrip r = RaiseTrip.compute(store(true), RAW, T0);
        assertTrue(r.aKm.simulated);
        assertTrue(r.aKm.originText().startsWith("SIMULADO"));
        assertTrue(r.aKm.label().startsWith("SIMULADO"));
    }

    @Test public void tripBEIndependenteDeA() {
        RaiseTrip r = RaiseTrip.compute(store(false), RAW, T0);
        assertEquals(State.MISSING, r.bKm.state);
        assertEquals("sem quadro Raise", r.bKm.label());
    }

    @Test public void cfgDoPerfilPadraoNaoValidado() {
        RaiseTrip.Cfg c = RaiseTrip.Cfg.fromProfile(VehicleProfile.fallback());
        assertFalse(c.validated);
        assertEquals(RaiseTrip.Unit.UNKNOWN, c.unit);
    }

    @Test public void modeloNaoPromoveRaiseNaoValidado() {
        BoardModel m = new BoardModel();
        m.setRaiseStore(store(false));
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "obd2_elm327";
        s.timestampMs = T0;
        s.speedKmh = 50f;
        m.update(T0, s);
        assertNotEquals(BoardModel.Origin.RAISE, m.reading(BoardModel.Metric.TRIP).origin);
        assertFalse(m.raise().empty());
    }
}
