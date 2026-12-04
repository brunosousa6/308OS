package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

import br.os308.shell.vehicle.BoardModel.Metric;
import br.os308.shell.vehicle.BoardModel.Origin;
import br.os308.shell.vehicle.BoardModel.Reading;
import br.os308.shell.vehicle.BoardModel.State;

/** Consumo parado (L/h) x em movimento (km/L), corte de injeção, VE, calibração do contador e autonomia estimada. */
public class FuelConsumptionTest {
    private static final long T0 = 1_000_000L;

    private static VehicleSnapshot obd(long ts, float speed, float rpm, float map, Float throttle) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "obd2_elm327";
        s.timestampMs = ts;
        s.speedKmh = speed;
        s.rpm = rpm;
        s.mapKpa = map;
        s.intakeTempC = 30f;
        s.throttlePct = throttle;
        return s;
    }

    private static BoardModel model() {
        BoardModel m = new BoardModel();
        m.setDisplacementL(1.587);
        m.setFuelEthanolPct(30.0);
        return m;
    }

    private static double expectedLh(double map, double rpm, double ve) {
        return TripEstimator.litersPerHour(SpeedDensity.airGs(map, rpm, 30.0, 1.587, ve), 30.0);
    }

    @Test public void paradoMostraLitrosPorHoraEKmPorLitroNaoExiste() {
        BoardModel m = model();
        m.update(T0, obd(T0, 0f, 800f, 35f, null));
        Reading lh = m.reading(Metric.FUEL_LH), inst = m.reading(Metric.INST);
        assertEquals(State.LIVE, lh.state);
        assertEquals(Origin.ESTIMATED, lh.origin);
        assertEquals(expectedLh(35, 800, 0.80), lh.value, 1e-9);
        assertTrue(lh.value > 0.3 && lh.value < 3.0);
        assertEquals("L/h", lh.unit());
        assertNull(inst.value);                       // km/L parado = "—", nunca 0
        assertEquals("parado", inst.label());
    }

    @Test public void emMovimentoMostraKmPorLitroEOLitrosPorHoraFicaIndisponivel() {
        BoardModel m = model();
        m.update(T0, obd(T0, 60f, 2000f, 45f, null));
        assertEquals(State.LIVE, m.reading(Metric.INST).state);
        assertTrue(m.reading(Metric.INST).value > 3);
        Reading lh = m.reading(Metric.FUEL_LH);
        assertNull(lh.value);
        assertEquals("—", lh.display());
        assertEquals("em movimento", lh.label());
    }

    @Test public void semDadosSuficientesNaoViraZero() {
        BoardModel m = model();
        VehicleSnapshot s = obd(T0, 0f, 800f, 35f, null);
        s.mapKpa = null;                              // sem MAP e sem MAF: sem ar estimado
        m.update(T0, s);
        assertNull(m.reading(Metric.FUEL_LH).value);
        assertEquals("—", m.reading(Metric.FUEL_LH).display());
        s = obd(T0 + 1000, 0f, 800f, 35f, null);
        s.speedKmh = null;                            // velocidade desconhecida: não presume "parado"
        m.update(T0 + 1000, s);
        assertNull(m.reading(Metric.FUEL_LH).value);
        assertEquals("sem velocidade", m.reading(Metric.FUEL_LH).label());
        s = obd(T0 + 2000, 0f, 150f, 35f, null);      // motor desligado
        m.update(T0 + 2000, s);
        assertNull(m.reading(Metric.FUEL_LH).value);
        // sem cilindrada informada não há conta por MAP
        BoardModel semCc = new BoardModel();
        semCc.update(T0, obd(T0, 0f, 800f, 35f, null));
        assertNull(semCc.reading(Metric.FUEL_LH).value);
    }

    @Test public void entreDoisEQuatroKmHNaoMostraNemUmNemOutro() {
        BoardModel m = model();
        m.update(T0, obd(T0, 2.5f, 800f, 35f, null));
        assertNull(m.reading(Metric.FUEL_LH).value);  // >= 2 km/h: fora de "parado"
        assertNull(m.reading(Metric.INST).value);     // <= 3 km/h: fora de "em deslocamento"
    }

    @Test public void corteDeInjecaoComBorboletaFechada() {
        BoardModel m = model();
        m.update(T0, obd(T0, 0f, 1500f, 25f, 0f));
        Reading lh = m.reading(Metric.FUEL_LH);
        assertEquals(State.LIVE, lh.state);
        assertEquals(0.0, lh.value, 0);               // zero LEGÍTIMO (injeção cortada), não "sem dado"
        assertEquals("0,0", lh.display());
        assertEquals("Estimado • cut-off", lh.label());
        assertEquals("cut-off", lh.tag);
    }

    @Test public void corteDeInjecaoSemBorboletaExigeMapBaixoEDesaceleracao() {
        BoardModel m = model();
        m.update(T0, obd(T0, 62f, 2200f, 20f, null));              // 1º snapshot: sem histórico => sem corte
        assertNotNull(m.reading(Metric.INST).value);
        m.update(T0 + 1000, obd(T0 + 1000, 58f, 2100f, 20f, null));   // caiu 4 km/h, MAP 20 kPa
        Reading inst = m.reading(Metric.INST);
        assertNull(inst.value);
        assertEquals("cut-off", inst.label());
        m.update(T0 + 2000, obd(T0 + 2000, 58f, 2100f, 20f, null));   // velocidade constante: não é desaceleração
        assertNotNull(m.reading(Metric.INST).value);
        m.update(T0 + 3000, obd(T0 + 3000, 54f, 2000f, 60f, null));    // desacelera mas MAP alto: carga, não corte
        assertNotNull(m.reading(Metric.INST).value);
    }

    @Test public void refreshComOMesmoSnapshotNaoApagaOCorte() {
        BoardModel m = model();
        m.update(T0, obd(T0, 62f, 2200f, 20f, null));
        VehicleSnapshot b = obd(T0 + 1000, 58f, 2100f, 20f, null);
        m.update(T0 + 1000, b);
        m.update(T0 + 1500, b);                                   // retomada de tela: mesmo snapshot
        assertEquals("cut-off", m.reading(Metric.INST).label());
    }

    @Test public void heuristicaDoCorteEmIsolamento() {
        VehicleProfile p = VehicleProfile.fallback();
        assertTrue(FuelCutoff.detect(1500.0, 25.0, 0.0, 0.0, null, 0, p));
        assertFalse(FuelCutoff.detect(900.0, 20.0, 0.0, 0.0, null, 0, p));        // lenta: não é corte
        assertFalse(FuelCutoff.detect(null, 20.0, 0.0, 40.0, 45.0, 1000, p));     // sem rpm
        assertFalse(FuelCutoff.detect(2000.0, null, null, 40.0, 45.0, 1000, p));  // sem MAP nem borboleta
        assertFalse(FuelCutoff.detect(2000.0, 20.0, 12.0, 40.0, null, 0, p));     // borboleta aberta e sem histórico
        assertTrue(FuelCutoff.detect(2000.0, 20.0, 12.0, 40.0, 45.0, 1000, p));   // borboleta 12 % mas MAP baixo em desaceleração
        assertFalse(FuelCutoff.detect(2000.0, 20.0, null, 40.0, 45.0, 4000, p));  // intervalo longo demais
    }

    @Test public void veConfiguravelEscalaALitrosPorHora() {
        BoardModel a = model(), b = model();
        b.setVeFactor(1.10);
        a.update(T0, obd(T0, 0f, 800f, 35f, null));
        b.update(T0, obd(T0, 0f, 800f, 35f, null));
        assertEquals(1.10, b.reading(Metric.FUEL_LH).value / a.reading(Metric.FUEL_LH).value, 1e-9);
        assertEquals(0.88, b.effectiveVe(), 1e-9);
        b.setVeFactor(9.0);                                       // inválido volta a 1,0
        assertEquals(1.0, b.veFactor(), 0);
    }

    @Test public void tripEMedidorNaoSomamCombustivelNoCorte() {
        TripEstimator t = new TripEstimator();
        for (int i = 0; i <= 300; i++) t.feed(i * 1000L, 60.0, 5.0, false, true);
        assertTrue(t.baseKm() > 4.9);
        assertNull(t.avgKmPerL());                                // combustível zero: média indefinida, não infinita
        FuelMeter fm = new FuelMeter();
        for (int i = 0; i <= 300; i++) fm.feed(i * 1000L, 60.0, 1.0, true, false);
        assertTrue(fm.km() > 4.9);
        assertEquals(0.0, fm.fuelBaseL(), 0);
    }

    @Test public void medidorIgnoraSimuladoLacunasEDadoAusente() {
        FuelMeter fm = new FuelMeter();
        for (int i = 0; i <= 100; i++) fm.feed(i * 1000L, 60.0, 4.0, false, true);   // simulado
        assertEquals(0.0, fm.km(), 0);
        for (int i = 0; i <= 100; i++) fm.feed(200_000L + i * 1000L, 60.0, null, false, false);   // sem estimativa
        assertEquals(0.0, fm.km(), 0);
        fm.feed(400_000L, 60.0, 4.0, false, false);
        fm.feed(400_000L + TripEstimator.MAX_GAP_MS + 1, 60.0, 4.0, false, false);      // buraco: nada inventado
        assertEquals(0.0, fm.km(), 0);
        for (int i = 1; i <= 60; i++) fm.feed(500_000L + i * 1000L, 60.0, 4.0, false, false);
        assertEquals(59 * 60.0 / 3600.0, fm.km(), 1e-9);                // 59 intervalos de 1 s (o 1º só reinicia a referência)
        FuelMeter r = new FuelMeter();
        assertTrue(r.restore(fm.save()));
        assertEquals(fm.fuelBaseL(), r.fuelBaseL(), 1e-12);
        assertFalse(new FuelMeter().restore("1;5;0"));            // combustível sem distância: incoerente
        assertFalse(new FuelMeter().restore("2;1;1"));
        assertFalse(new FuelMeter().restore(null));
    }

    @Test public void medidorDoModeloSoContaArEstimadoPorMapENaoSimulado() {
        BoardModel real = model(), sim = model(), maf = model();
        for (int i = 0; i < 20; i++) {
            long t = T0 + i * 1000L;
            real.update(t, obd(t, 60f, 2000f, 45f, null));
            VehicleSnapshot s = obd(t, 60f, 2000f, 45f, null);
            s.source = "obd2_elm327_replay";
            s.simulated = true;
            sim.update(t, s);
            VehicleSnapshot f = obd(t, 60f, 2000f, 45f, null);
            f.mafGs = 8f;
            maf.update(t, f);
        }
        assertTrue(real.fuelMeter().km() > 0.2);
        assertTrue(real.fuelMeter().fuelBaseL() > 0);
        assertEquals(0.0, sim.fuelMeter().km(), 0);
        assertEquals(0.0, maf.fuelMeter().km(), 0);               // MAF lido não depende da VE
        // normalização: com fator 1,2 o contador continua na VE base
        BoardModel cal = model();
        cal.setVeFactor(1.2);
        for (int i = 0; i < 20; i++) {
            long t = T0 + i * 1000L;
            cal.update(t, obd(t, 60f, 2000f, 45f, null));
        }
        assertEquals(real.fuelMeter().fuelBaseL(), cal.fuelMeter().fuelBaseL(), 1e-9);
    }

    // ---- autonomia

    private static VehicleSnapshot can(long ts) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can";
        s.timestampMs = ts;
        s.speedKmh = 50f;
        s.avgConsumptionL100 = 8f;                                // 12,5 km/L
        return s;
    }

    @Test public void autonomiaEstimadaPrecisaDeNivelEMedia() {
        BoardModel m = new BoardModel();
        VehicleSnapshot s = can(T0);
        m.update(T0, s);
        assertNull(m.autonomyEstimated().value);                  // sem nível: indisponível
        assertEquals("—", m.autonomyEstimated().display());
        assertEquals("sem nível de combustível", m.autonomyEstimated().label());
        s.fuelLevelPct = 0f;                                      // 0 % costuma ser sensor sem leitura: não vira 0 km
        m.update(T0, s);
        assertNull(m.autonomyEstimated().value);
        s.fuelLevelPct = 50f;
        m.update(T0, s);
        Reading e = m.autonomyEstimated();
        assertEquals(0.5 * 60 * 12.5, e.value, 1e-9);             // nível x tanque do perfil x média
        assertEquals(Origin.ESTIMATED, e.origin);
        assertEquals("Estimado • nível × média", e.label());
        assertSame(e, m.rangeBest());
        assertNull(m.autonomyOriginal().value);                   // original (caixa NWD) ainda sem fonte
        s.rangeKm = 418f;
        m.update(T0, s);
        assertEquals(418.0, m.rangeBest().value, 0);              // a original tem prioridade
        assertEquals("CAN • painel", m.rangeBest().label());
    }

    @Test public void autonomiaEstimadaSemMediaFicaIndisponivel() {
        BoardModel m = new BoardModel();
        VehicleSnapshot s = can(T0);
        s.avgConsumptionL100 = null;
        s.fuelLevelPct = 80f;
        m.update(T0, s);
        assertNull(m.autonomyEstimated().value);
        assertEquals("sem consumo médio", m.autonomyEstimated().label());
        assertEquals("—", m.rangeBest().display());
    }

    @Test public void autonomiaDeFonteSimuladaEhSimulada() {
        BoardModel m = new BoardModel();
        VehicleSnapshot s = can(T0);
        s.simulated = true;
        s.fuelLevelPct = 50f;
        m.update(T0, s);
        assertEquals(Origin.SIMULATED, m.autonomyEstimated().origin);
        assertTrue(m.autonomyEstimated().label(), m.autonomyEstimated().label().startsWith("SIMULADO"));
    }
}
