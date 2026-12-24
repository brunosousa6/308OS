package br.os308.shell.kit;

import static org.junit.Assert.*;

import org.junit.Test;

import br.os308.shell.kit.TyreBook.State;
import br.os308.shell.kit.TyreBook.Wheel;

public class TyreBookTest {
    private final TyreBook b = new TyreBook();

    private static KitPacket.Tyre tyre(String id, double psi) { return new KitPacket.Tyre(id, psi * TyreBook.KPA_PER_PSI, 25.0, 90.0, 0); }

    private void set() { assertTrue(b.pair(Wheel.DE, "aaaa")); assertTrue(b.target(Wheel.DE, 32)); }

    @Test public void tendenciaSoApareceComQuedaDeVerdade() {
        assertEquals("", TyreText.trend(null));
        assertEquals("", TyreText.trend(-0.3));
        assertEquals("\nperdendo 1,4 psi por semana", TyreText.trend(-1.4));
    }

    @Test public void estados() {
        assertEquals(State.NO_SENSOR, b.state(Wheel.DE, false, 0));
        b.pair(Wheel.DE, "aaaa");
        assertEquals(State.NO_SIGNAL, b.state(Wheel.DE, false, 0));
        b.onReading(tyre("aaaa", 32), 0, -1, 0);
        assertEquals("sem a pressão da etiqueta não julga", State.NO_TARGET, b.state(Wheel.DE, false, 0));
        b.target(Wheel.DE, 32);
        assertEquals(State.OK, b.state(Wheel.DE, false, 0));
        b.onReading(tyre("aaaa", 28.5), 3_600_000, -1, 0);
        assertEquals(State.LOW, b.state(Wheel.DE, false, 3_600_000));
        b.onReading(tyre("aaaa", 23), 7_200_000, -1, 0);
        assertEquals(State.CRITICAL, b.state(Wheel.DE, false, 7_200_000));
        assertEquals(9, b.missingPsi(Wheel.DE), 1e-6);
    }

    @Test public void quedaRapidaAvisaMesmoAcimaDoLimite() {
        set();
        b.onReading(tyre("aaaa", 34), 0, -1, 0);
        b.onReading(tyre("aaaa", 30.9), 240_000, -1, 0);
        assertEquals(State.LEAKING, b.state(Wheel.DE, true, 240_000));
    }

    @Test public void tirarATampinhaParaCalibrarNaoEhVazamento() {
        TyreBook b = new TyreBook();
        b.pair(TyreBook.Wheel.DE, "aa01");
        b.target(TyreBook.Wheel.DE, 32);
        b.onReading(tyre("aa01", 36), 1000, 0, 1);
        b.onReading(tyre("aa01", 0.4), 60_000, 60_000, 1);
        assertEquals("parado: tampinha solta (ou pneu vazio)", TyreBook.State.CAP_OFF, b.state(TyreBook.Wheel.DE, false, 61_000));
        assertEquals("andando, sem pressão é grave", TyreBook.State.CRITICAL, b.state(TyreBook.Wheel.DE, true, 61_000));
        b.onReading(tyre("aa01", 32), 120_000, 120_000, 1);
        assertEquals("tirou ar para acertar: não é vazamento", TyreBook.State.OK, b.state(TyreBook.Wheel.DE, true, 121_000));
        b.onReading(tyre("aa01", 28.5), 180_000, 0, 1);
        assertEquals("depois disso, queda de verdade avisa", TyreBook.State.LEAKING, b.state(TyreBook.Wheel.DE, true, 181_000));
    }

    @Test public void sensorCaladoSoEhFalhaAndando() {
        set();
        b.onReading(tyre("aaaa", 32), 0, -1, 0);
        assertEquals(State.OK, b.state(Wheel.DE, false, 86_400_000));
        assertEquals(State.NO_SIGNAL, b.state(Wheel.DE, true, 16 * 60_000));
    }

    @Test public void mesmoSensorEmDuasRodasNao() {
        set();
        assertFalse(b.pair(Wheel.TD, "aaaa"));
        assertFalse(b.target(Wheel.TD, 5));
        assertFalse(b.target(Wheel.TD, Double.NaN));
    }

    @Test public void vazamentoLentoSoComPneuFrio() {
        set();
        long cold = 4 * 3_600_000L;
        for (int d = 0; d < 10; d++) {
            b.onReading(tyre("aaaa", 32 - d * 0.2), d * 86_400_000L, cold, 20_000 + d);
            b.onReading(tyre("aaaa", 36 - d * 0.2), d * 86_400_000L + 3_600_000, 0, 20_000 + d + 0.04);   // quente: não entra
        }
        assertEquals(-1.4, b.weeklyTrend(Wheel.DE), 0.01);
        b.onReading(tyre("aaaa", 33), 11 * 86_400_000L, cold, 20_011);
        assertNull("calibrou: a tendência recomeça", b.weeklyTrend(Wheel.DE));
    }

    @Test public void semTemperaturaOuPressaoNaoInventa() {
        set();
        b.onReading(new KitPacket.Tyre("aaaa", null, null, null, 0), 0, -1, 0);
        assertNull(b.psi(Wheel.DE));
        assertNull(b.missingPsi(Wheel.DE));
    }

    @Test public void estacionamento() {
        assertNull("fora da ré o kit está desligado", ParkingRange.level(50.0, false));
        assertNull(ParkingRange.level(50.0, null));
        assertNull(ParkingRange.level(null, true));
        assertEquals(Integer.valueOf(0), ParkingRange.level(255.0, true));
        assertEquals(Integer.valueOf(1), ParkingRange.level(150.0, true));
        assertEquals(Integer.valueOf(2), ParkingRange.level(100.0, true));
        assertEquals(Integer.valueOf(3), ParkingRange.level(60.0, true));
        assertEquals(Integer.valueOf(4), ParkingRange.level(20.0, true));
        assertEquals(60, ParkingRange.nearest(new Double[] {null, 255.0, 60.0, 90.0}), 0);
        assertNull(ParkingRange.nearest(new Double[] {null, 255.0}));
    }
}
