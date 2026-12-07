package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

/** "Média viagem" da Home = média de Minha viagem (emulador aprovado 2026-12-06), não o nível de combustível nem a Trip A. */
public class HomeTripAvgTest {
    @Test public void noTripOrNoBaseIsDash() {
        assertEquals("—", HeroMetrics.myTripAvg(null));
        assertEquals("—", HeroMetrics.myTripAvg(new MyTrip()));
    }

    @Test public void measuredAndEstimated() {
        MyTrip t = new MyTrip();
        t.raiseKm = 10; t.raiseL = 1;                    // medido (Raise): 10 km/L
        assertEquals("10,0", HeroMetrics.myTripAvg(t));
        MyTrip e = new MyTrip();
        e.obdFuelKm = 4.6; e.obdFuelL = 0.47;            // estimado pelo OBD: marcado com "~"
        assertEquals("9,8~", HeroMetrics.myTripAvg(e));
    }

    @Test public void labelAndUnit() {
        assertEquals("Média viagem", HeroMetrics.label("mytrip_avg"));
        assertEquals("km/L", HeroMetrics.unit("mytrip_avg"));
    }
}
