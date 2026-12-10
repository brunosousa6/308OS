package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.List;

import org.junit.Test;

/**
 * R8 + TRIP01-03: viagens fechadas guardam a base e a versao com que foram estimadas (nunca recalculadas) e a queda do OBD nao
 * reinicia a viagem. Usa o {@link TripEngineTest.Rig} real (TripEstimator + MyTripRecorder), relogio sintetico.
 */
public class R8TripContinuityTest {
    private static final String ETANOL30_CALIB1 = "ve=0.80;fator=1.00;afr=14.7;etanol=30;calib=1";
    private static final String ETANOL50_CALIB2 = "ve=0.80;fator=1.00;afr=14.7;etanol=50;calib=2";

    @Test public void mudarOEtanolOuACalibracaoNaoReescreveViagemJaFechada() {
        TripEngineTest.Rig r = new TripEngineTest.Rig();
        r.rec.setFuelModel("map_sd", ETANOL30_CALIB1);
        r.idle(5);
        r.drive(120, 60);
        r.rec.finish(r.wall);
        List<MyTrip> closed = r.repo.listClosed();
        assertEquals(1, closed.size());
        String antes = closed.get(0).fuelParams;
        String idAntes = closed.get(0).id;
        assertTrue(antes, antes.contains("etanol=30") && antes.contains("calib=1"));

        // premissa de etanol e versao de calibracao mudam: a viagem NOVA nasce com a nova base
        r.rec.setFuelModel("map_sd", ETANOL50_CALIB2);
        r.idle(5);
        r.drive(120, 60);
        r.rec.finish(r.wall);

        List<MyTrip> todas = r.repo.listClosed();
        assertEquals(2, todas.size());
        MyTrip velha = null, nova = null;
        for (MyTrip t : todas) {
            if (idAntes.equals(t.id)) velha = t; else nova = t;
        }
        assertNotNull(velha);
        assertNotNull(nova);
        assertEquals("viagem antiga mantem base e versao, byte a byte", antes, velha.fuelParams);
        assertFalse(velha.fuelParams.contains("etanol=50"));
        assertFalse(velha.fuelParams.contains("calib=2"));
        assertTrue(nova.fuelParams, nova.fuelParams.contains("etanol=50") && nova.fuelParams.contains("calib=2"));
        assertFalse("a viagem nova nao herda a base antiga", nova.fuelParams.contains("etanol=30"));
    }

    @Test public void quedaDoObdComVelocidadeCanNaoReiniciaNemFechaAViagem() {
        TripEngineTest.Rig r = new TripEngineTest.Rig();
        r.rec.setFuelModel("map_sd", ETANOL30_CALIB1);
        r.idle(5);
        r.drive(60, 50);
        assertTrue(r.rec.active());
        String id = r.rec.current().id;
        double km0 = r.rec.current().distKm;
        // OBD cai (sem MAF e sem RPM), a velocidade CAN continua
        r.run(20, 50.0, null, null, true);
        assertTrue("segue aberta", r.rec.active());
        assertEquals("mesma viagem, sem reinicio", id, r.rec.current().id);
        assertEquals(1, r.repo.listOpen().size());
        assertTrue(r.repo.listClosed().isEmpty());
        assertTrue("o km pela velocidade CAN continua contando", r.rec.current().distKm > km0);
        // OBD volta: continua a mesma viagem
        r.run(30, 50.0, TripEngineTest.MAF_CRUISE, 2000.0, true);
        assertEquals(id, r.rec.current().id);
        assertEquals(1, r.repo.listOpen().size());
        assertTrue(r.repo.listClosed().isEmpty());
    }
}
