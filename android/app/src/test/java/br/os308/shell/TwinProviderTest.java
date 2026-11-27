package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.Consumption;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.HeroMetrics;
import br.os308.shell.vehicle.ManualSimSource;
import br.os308.shell.vehicle.NwdVehicleProvider;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.TwinReplayProvider;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Provider de replay do Digital Twin: o que a tela de veículo do Shell recebe (somente leitura, sempre simulado). */
public class TwinProviderTest {
    private static final long T0 = 1_700_000_000_000L;

    private static TwinReplayProvider provider() throws Exception {
        return new TwinReplayProvider(TwinParityTest.scenario("short_trip"));
    }

    /** Lê a 1 Hz (como o VehicleApi) de from (exclusive) até to (inclusive); devolve o último snapshot. */
    private static VehicleSnapshot advance(TwinReplayProvider p, long from, long to) {
        VehicleSnapshot s = null;
        for (long t = from + 1000; t <= to; t += 1000) s = p.read(T0 + t);
        return s;
    }

    @Test
    public void cenarioEmpacotadoComoRecursoCarrega() {
        TwinReplayProvider p = new TwinReplayProvider("short_trip");
        assertEquals(p.description(), VehicleProvider.Status.AVAILABLE, p.status());
        assertTrue(p.isSimulated());
        assertFalse(p.description(), p.description().contains("SIMULADO — SIMULADO"));   // prefixo não duplica
        assertEquals("twin_replay", p.id());
        TwinReplayProvider missing = new TwinReplayProvider("nao_existe");
        assertEquals(VehicleProvider.Status.UNAVAILABLE, missing.status());   // indisponível honesto, sem dados falsos
        assertNull(missing.read(T0));
    }

    @Test
    public void cenarioCurtoNoSnapshot() throws Exception {
        TwinReplayProvider p = provider();
        VehicleSnapshot s = p.read(T0);                       // t = 0: nada recebido
        assertTrue(s.simulated);
        assertEquals("twin_replay", s.source);
        assertNull(s.speedKmh);
        assertTrue(s.noData.contains("speed_kmh"));
        assertTrue(DataHealth.describe(s).startsWith("SEM DADOS"));

        s = p.read(T0 + 1000);                                // ZERO válido ≠ indisponível
        assertEquals(0f, s.speedKmh, 0f);
        assertEquals(0f, s.rpm, 0f);
        assertNull(s.instantConsumptionL100);
        assertTrue(s.unavailable.contains("instant_consumption_l100"));
        assertEquals(Boolean.TRUE, s.accOn);
        assertEquals(Boolean.FALSE, s.doors.trunk);

        s = advance(p, 1000, 14000);                          // movimento
        assertEquals(45f, s.speedKmh, 0.01f);
        assertEquals(2550f, s.rpm, 0.01f);
        assertTrue(s.stale.isEmpty());
        assertTrue(p.eventsLine().contains("volante: NEXT"));
        assertTrue(p.eventsLine().contains("volume: 15"));
    }

    @Test
    public void perdaDeComunicacaoViraStaleERetomada() throws Exception {
        TwinReplayProvider p = provider();
        p.read(T0);
        advance(p, 0, 31000);                                        // leituras a 1 Hz (sem pausa > 5 s)
        VehicleSnapshot s = p.read(T0 + 32000);                      // 6 s sem eventos: rápidos stale, lentos ainda válidos
        assertNull(s.speedKmh);
        assertTrue(s.stale.contains("speed_kmh"));
        assertTrue(s.stale.contains("rpm"));
        assertFalse(s.stale.contains("doors.trunk"));
        assertEquals(Boolean.FALSE, s.doors.trunk);
        assertTrue(s.simulated);
        boolean alert = false;
        for (VehicleSnapshot.Alert a : s.alerts) alert |= "STALE".equals(a.code);
        assertTrue(alert);
        assertTrue(DataHealth.describe(s).startsWith("DESATUALIZADO"));
        assertTrue(p.eventsLine().contains("projeção: disconnected"));
        s = advance(p, 32000, 40000);                                      // retomada
        assertEquals(30f, s.speedKmh, 0.01f);
        assertTrue(s.stale.isEmpty());
        assertEquals("", DataHealth.describe(s));
    }

    @Test
    public void reiniciaAposPausaELaco() throws Exception {
        TwinReplayProvider p = provider();
        p.read(T0);
        assertEquals(0f, p.read(T0 + 1000).speedKmh, 0f);
        VehicleSnapshot s = p.read(T0 + 3_600_000);                  // pausa longa (app parado): recomeça em t = 0
        assertNull(s.speedKmh);
        assertTrue(s.noData.contains("speed_kmh"));
        long dur = 48000;
        s = advance(p, 3_600_000, 3_600_000 + dur);                  // até o fim do cenário
        assertEquals(50f, s.speedKmh, 0.01f);
        s = p.read(T0 + 3_600_000 + dur + 1000);                          // laço: volta ao início do cenário (t = 0)
        assertNull(s.speedKmh);
    }

    @Test
    public void nwdContinuaBloqueado() {
        assertEquals(VehicleProvider.Status.BLOCKED, new NwdVehicleProvider().status());
    }

    // ------------------------------------------------------------------ default sem fonte real = indisponível
    @Test
    public void caminhoRealSemFonteValidadaEIndisponivelENaoSimulado() {
        NwdVehicleProvider nwd = new NwdVehicleProvider();
        assertEquals(VehicleProvider.Status.BLOCKED, nwd.status());
        assertFalse(nwd.isSimulated());                       // não finge ser simulado nem real
        assertNull(nwd.read(T0));                             // sem snapshot: o VehicleApi o converte em "sem dados"
        Obd2VehicleProvider obd = new Obd2VehicleProvider();   // sem adaptador configurado
        assertEquals(VehicleProvider.Status.UNAVAILABLE, obd.status());
        assertFalse(obd.isSimulated());
        assertNull(obd.read(T0));
        VehicleSnapshot s = VehicleSnapshot.noData(nwd.id(), nwd.isSimulated(), T0);   // o que o VehicleApi publica
        assertFalse(s.simulated);
        assertTrue(s.noData.contains(VehicleSnapshot.ALL_SIGNALS));
        assertNull(s.speedKmh);
        assertNull(s.doors.frontLeft);                        // portas: UNKNOWN, nunca fechadas por default
        assertNull(s.instantKmPerL());
        assertNull(s.avgKmPerL());
        assertEquals("—", HeroMetrics.value("consumption_avg", s));
    }

    // ------------------------------------------------------------------ portas, setas, estacionamento, projeção
    private static TwinReplayProvider of(String name) throws Exception {
        TwinReplayProvider p = new TwinReplayProvider(TwinParityTest.scenario(name));
        p.read(T0);
        return p;
    }

    private static boolean criticalDoorAlert(VehicleSnapshot s) {
        boolean critical = false;
        for (VehicleSnapshot.Alert a : s.alerts) critical |= "DOOR_OPEN".equals(a.code) && a.level == VehicleSnapshot.Alert.Level.CRITICAL;
        return critical;
    }

    @Test
    public void multiplasAberturas() throws Exception {
        TwinReplayProvider p = of("door_multiple");
        VehicleSnapshot s = advance(p, 0, 8000);
        assertEquals(Boolean.TRUE, s.doors.frontLeft);
        assertEquals(Boolean.TRUE, s.doors.rearRight);
        assertEquals(Boolean.TRUE, s.doors.trunk);
        assertEquals(Boolean.FALSE, s.doors.frontRight);
        assertEquals(Boolean.FALSE, s.doors.hood);
        assertTrue(s.doors.anyOpen());
        assertTrue(s.simulated);
        s = advance(p, 8000, 14000);
        assertFalse(s.doors.anyOpen());
    }

    @Test
    public void evidenciaStaleVirUnknownEIndisponivelParcial() throws Exception {
        TwinReplayProvider p = of("door_stale");
        VehicleSnapshot s = advance(p, 0, 3000);
        assertEquals(Boolean.TRUE, s.doors.frontLeft);
        assertNull(s.doors.trunk);                                    // fonte declarou sem valor: UNKNOWN, não fechada
        assertTrue(s.unavailable.contains("doors.trunk"));
        assertEquals(Boolean.FALSE, s.doors.hood);                    // parcial: o resto tem evidência
        s = advance(p, 3000, 8000);
        assertEquals(Boolean.TRUE, s.doors.frontLeft);                // idade == stale_ms ainda é válida
        s = p.read(T0 + 8001);
        assertNull(s.doors.frontLeft);                                // valor velho nunca vira OPEN
        assertNull(s.doors.frontRight);
        assertTrue(s.stale.contains("doors.front_left"));
        assertFalse(s.doors.anyOpen());
        assertEquals(0f, s.speedKmh, 0f);                             // telemetria rápida continua válida
    }

    @Test
    public void retomadaAvaliaEstadoAtualSemBordaDeSubida() throws Exception {
        TwinReplayProvider p = of("door_resume");
        advance(p, 0, 11000);
        VehicleSnapshot s = p.read(T0 + 11999);
        assertNull(s.doors.frontLeft);
        assertTrue(s.stale.contains("doors.front_left"));
        assertNull(s.speedKmh);
        s = p.read(T0 + 12000);                                       // a porta abriu durante o apagão
        assertEquals(Boolean.TRUE, s.doors.frontLeft);
        assertTrue(s.stale.isEmpty());
    }

    @Test
    public void setasEPortaEmMovimento() throws Exception {
        TwinReplayProvider p = of("door_moving");
        VehicleSnapshot s = advance(p, 0, 6000);
        assertEquals(Boolean.TRUE, s.lights.turnLeft);
        assertEquals(Boolean.TRUE, s.doors.frontLeft);
        assertEquals(30f, s.speedKmh, 0.01f);
        assertTrue(criticalDoorAlert(s));
        s = advance(p, 6000, 14000);
        assertEquals(Boolean.TRUE, s.lights.turnRight);
        assertEquals(Boolean.FALSE, s.lights.turnLeft);
    }

    @Test
    public void estacionamentoParcialPorNivel() throws Exception {
        TwinReplayProvider p = of("parking_partial");
        VehicleSnapshot s = advance(p, 0, 1000);
        assertEquals(Integer.valueOf(0), s.parking.rear[1]);          // zero é dado válido (fonte afirma sem obstáculo)
        s = advance(p, 1000, 8000);
        assertEquals(Integer.valueOf(3), s.parking.rear[1]);
        assertEquals(Integer.valueOf(1), s.parking.rear[0]);
        assertEquals(Integer.valueOf(1), s.parking.rear[3]);          // idade == 2000: ainda válido
        s = p.read(T0 + 8001);
        assertNull(s.parking.rear[3]);                                // stale: sem valor
        assertTrue(s.stale.contains("parking.rear_4"));
        assertNull(s.parking.front[1]);
        assertTrue(s.unavailable.contains("parking.front_2"));        // indisponível declarado
        assertNull(s.parking.front[0]);
        assertTrue(s.noData.contains("parking.front_1"));             // nunca recebido: no_data, jamais "livre"
    }

    @Test
    public void cenariosAntigosNaoGanhamSinaisNovos() throws Exception {
        VehicleSnapshot s = advance(of("short_trip"), 0, 4000);
        assertEquals(Boolean.TRUE, s.doors.frontLeft);
        for (int i = 0; i < 4; i++) {
            assertNull(s.parking.front[i]);
            assertNull(s.parking.rear[i]);
        }
        assertNull(s.lights.turnLeft);
        assertNull(s.lights.turnRight);
    }

    @Test
    public void projecaoExternaNoCanalAdjacente() throws Exception {
        TwinReplayProvider p = of("projection_external");
        advance(p, 0, 6000);
        assertTrue(p.eventsLine(), p.eventsLine().contains("projeção: connected"));
        VehicleSnapshot s = advance(p, 6000, 8000);
        assertEquals(Boolean.TRUE, s.doors.frontLeft);                // telemetria independe do canal adjacente
        advance(p, 8000, 14000);
        assertTrue(p.eventsLine(), p.eventsLine().contains("projeção: disconnected"));
    }

    // ------------------------------------------------------------------ consumo em km/L
    @Test
    public void consumoKmPorLitroCasosDeBorda() {
        assertEquals(20.0, Consumption.kmPerL(5.0), 1e-12);
        assertEquals(200.0, Consumption.kmPerL(Consumption.MIN_L100), 1e-12);
        Double[] bad = {0.0, -0.0, -1.0, -1e-9, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1e-12, Double.MIN_VALUE, 0.4999, null};
        for (Double d : bad) assertNull(String.valueOf(d), Consumption.kmPerL(d));
        assertNull(Consumption.kmPerL(5.0, 0.0));                     // parado
        assertNull(Consumption.kmPerL(5.0, Consumption.STOPPED_KMH));
        assertNull(Consumption.kmPerL(5.0, Double.NaN));
        assertEquals(20.0, Consumption.kmPerL(5.0, 3.1), 1e-12);
        assertEquals(20.0, Consumption.kmPerL(5.0, null), 1e-12);
        assertEquals("—", Consumption.format(null));
        assertEquals("—", Consumption.format(Double.POSITIVE_INFINITY));
        assertEquals("—", Consumption.format(Double.NaN));
        assertEquals("12,5", Consumption.format(12.5));
    }

    @Test
    public void heroEMediaAcumuladaEmKmPorLitro() {
        VehicleSnapshot s = new VehicleSnapshot();
        assertEquals("km/L", HeroMetrics.unit("consumption_avg"));
        assertEquals("—", HeroMetrics.value("consumption_avg", s));
        float[] bad = {0f, -3f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1e-9f, 0.1f};
        for (float b : bad) {
            s.avgConsumptionL100 = b;
            assertEquals(String.valueOf(b), "—", HeroMetrics.value("consumption_avg", s));
        }
        s.avgConsumptionL100 = 8f;
        assertEquals("12,5", HeroMetrics.value("consumption_avg", s));
        s.tripKm = 100f;                                              // distância/combustível vence quando ambos disponíveis
        s.tripFuelL = 5f;
        assertEquals("20,0", HeroMetrics.value("consumption_avg", s));
        s.tripFuelL = 0f;                                             // denominador inválido: volta à média L/100 convertida
        assertEquals("12,5", HeroMetrics.value("consumption_avg", s));
        s.avgConsumptionL100 = null;                                  // sem nenhuma via válida: "—", nunca infinito
        assertEquals("—", HeroMetrics.value("consumption_avg", s));
        s.tripKm = 0f;
        s.tripFuelL = 3f;
        assertEquals("—", HeroMetrics.value("consumption_avg", s));
    }

    @Test
    public void consumoInstantaneoPeloSnapshotDoTwin() throws Exception {
        TwinReplayProvider p = of("short_trip");
        VehicleSnapshot s = advance(p, 0, 1000);                      // parado: indisponível na fonte
        assertNull(s.instantKmPerL());
        assertEquals("—", HeroMetrics.instantConsumption(s));
        s = advance(p, 1000, 14000);                                  // 8,6 L/100 a 45 km/h
        assertEquals(100.0 / 8.6, s.instantKmPerL(), 1e-4);
        assertEquals("11,6", HeroMetrics.instantConsumption(s));
        VehicleSnapshot m = new VehicleSnapshot();                    // parado com valor positivo vindo da origem: "—"
        m.instantConsumptionL100 = 5f;
        m.speedKmh = 0f;
        assertEquals("—", HeroMetrics.instantConsumption(m));
        m.speedKmh = 50f;
        assertEquals("20,0", HeroMetrics.instantConsumption(m));
        assertEquals("—", HeroMetrics.instantConsumption(null));
    }

    // ------------------------------------------------------------------ simulador manual (mesma API de produção)
    @Test
    public void manualSimComecaSemSinaisEResetVoltaAUnknown() {
        ManualSimSource m = new ManualSimSource();
        assertEquals(ManualSimSource.ID, m.id());
        assertTrue(m.isSimulated());
        assertEquals(VehicleProvider.Status.AVAILABLE, m.status());
        assertTrue(m.description().contains("SIMULADO"));
        VehicleSnapshot s = m.read(T0);
        assertTrue(s.simulated);
        assertEquals("manual_sim", s.source);
        assertNull(s.doors.frontLeft);                                // nenhuma evidência: UNKNOWN, nunca fechada
        assertTrue(s.noData.contains("doors.front_left"));
        m.setAllOpenings(true);
        assertTrue(m.read(T0 + 1000).doors.anyOpen());
        m.setCommLoss(true);
        m.setStale(true);
        m.reset();
        s = m.read(T0 + 2000);
        assertFalse(m.isCommLoss());
        assertFalse(m.isStale());
        assertNull(s.doors.frontLeft);
        assertNull(s.doors.trunk);
        assertTrue(s.simulated);
    }

    @Test
    public void manualSimPortasTampaCapoLuzesEReOsMesmosCamposDaProducao() {
        ManualSimSource m = new ManualSimSource();
        m.baseline();
        VehicleSnapshot s = m.read(T0);
        assertEquals(Boolean.FALSE, s.doors.frontLeft);
        assertEquals(Boolean.FALSE, s.doors.hood);
        assertEquals(0f, s.speedKmh, 0f);
        assertEquals(Integer.valueOf(0), s.parking.rear[0]);
        assertFalse(s.doors.anyOpen());
        assertTrue(m.setDoor(ManualSimSource.Door.REAR_LEFT, true));
        assertTrue(m.setTailgate(true));
        assertTrue(m.setHood(true));
        m.setHeadlights(true);
        m.setTurnLeft(true);
        m.setTurnRight(false);
        m.setReverse(true);
        assertTrue(m.setSpeedKmh(42.5f));
        assertTrue(m.setRpm(0f));                                     // zero é dado válido
        s = m.read(T0 + 1000);
        assertEquals(Boolean.TRUE, s.doors.rearLeft);
        assertEquals(Boolean.FALSE, s.doors.frontLeft);
        assertEquals(Boolean.TRUE, s.doors.trunk);
        assertEquals(Boolean.TRUE, s.doors.hood);
        assertEquals(Boolean.TRUE, s.lights.headlights);
        assertEquals(Boolean.TRUE, s.lights.turnLeft);
        assertEquals(Boolean.FALSE, s.lights.turnRight);
        assertEquals(Boolean.TRUE, s.reverse);
        assertEquals(42.5f, s.speedKmh, 0f);
        assertEquals(0f, s.rpm, 0f);
        assertTrue(criticalDoorAlert(s));                             // mesmo motor de alertas da produção
        m.setAllDoors(true);
        s = m.read(T0 + 2000);
        assertTrue(s.doors.frontLeft && s.doors.frontRight && s.doors.rearLeft && s.doors.rearRight);
        m.setAllDoors(false);
        m.setTailgate(false);
        m.setHood(false);
        assertFalse(m.read(T0 + 3000).doors.anyOpen());
        assertTrue(m.read(T0 + 3000).simulated);
    }

    @Test
    public void manualSimDesconhecidoParcialStaleEPerdaDeComunicacao() {
        ManualSimSource m = new ManualSimSource();
        m.baseline();
        m.setDoor(ManualSimSource.Door.FRONT_RIGHT, null);            // fonte sem valor
        m.setDoor(ManualSimSource.Door.FRONT_LEFT, true);
        VehicleSnapshot s = m.read(T0);
        assertNull(s.doors.frontRight);
        assertTrue(s.unavailable.contains("doors.front_right"));
        assertEquals(Boolean.TRUE, s.doors.frontLeft);
        assertEquals(Boolean.FALSE, s.doors.rearLeft);
        assertTrue(m.setSignalStale("doors.front_left", true));       // stale por sinal
        assertFalse(m.setSignalStale("nao_existe", true));
        s = m.read(T0 + 1000);
        assertNull(s.doors.frontLeft);                                // stale nunca vira OPEN
        assertTrue(s.stale.contains("doors.front_left"));
        assertEquals(Boolean.FALSE, s.doors.rearLeft);
        m.setSignalStale("doors.front_left", false);
        m.setStale(true);                                             // stale global
        s = m.read(T0 + 2000);
        assertNull(s.speedKmh);
        assertNull(s.doors.frontLeft);
        assertTrue(s.stale.contains("speed_kmh"));
        boolean alert = false;
        for (VehicleSnapshot.Alert a : s.alerts) alert |= "STALE".equals(a.code);
        assertTrue(alert);
        assertTrue(s.simulated);
        m.setStale(false);
        assertEquals(Boolean.TRUE, m.read(T0 + 3000).doors.frontLeft);   // retomada: o valor atual volta
        m.setCommLoss(true);                                          // perda de comunicação
        s = m.read(T0 + 4000);
        assertTrue(s.simulated);
        assertTrue(s.noData.contains(VehicleSnapshot.ALL_SIGNALS));
        assertNull(s.doors.frontLeft);
        assertTrue(DataHealth.describe(s).startsWith("SEM DADOS"));
        m.setCommLoss(false);
        assertEquals(Boolean.TRUE, m.read(T0 + 5000).doors.frontLeft);
    }

    @Test
    public void manualSimSensoresPorSetorRejeitamForaDeFaixa() {
        ManualSimSource m = new ManualSimSource();
        assertTrue(m.setParking(ManualSimSource.Sector.REAR_2, 4));
        assertTrue(m.setParking(ManualSimSource.Sector.FRONT_1, 0));
        assertTrue(m.setParking(ManualSimSource.Sector.REAR_4, null));
        assertFalse(m.setParking(ManualSimSource.Sector.REAR_1, 5));  // fora de faixa: rejeitado, não limitado
        assertFalse(m.setParking(ManualSimSource.Sector.REAR_3, -1));
        VehicleSnapshot s = m.read(T0);
        assertEquals(Integer.valueOf(4), s.parking.rear[1]);
        assertEquals(Integer.valueOf(0), s.parking.front[0]);
        assertNull(s.parking.rear[3]);
        assertNull(s.parking.rear[0]);
        assertNull(s.parking.rear[2]);
        assertTrue(s.unavailable.contains("parking.rear_1"));
        assertTrue(s.noData.contains("parking.front_2"));             // nunca definido: no_data
        m.setAllParking(2);
        s = m.read(T0 + 1000);
        for (int i = 0; i < 4; i++) {
            assertEquals(Integer.valueOf(2), s.parking.front[i]);
            assertEquals(Integer.valueOf(2), s.parking.rear[i]);
        }
        assertFalse(m.setSpeedKmh(251f));
        assertFalse(m.setSpeedKmh(-1f));
        assertFalse(m.setSpeedKmh(Float.NaN));
        assertFalse(m.setRpm(7001f));
        assertFalse(m.setRpm(Float.POSITIVE_INFINITY));
        s = m.read(T0 + 2000);
        assertNull(s.speedKmh);
        assertTrue(s.unavailable.contains("speed_kmh"));
        assertTrue(m.setSpeedKmh(250f));
        assertEquals(250f, m.read(T0 + 3000).speedKmh, 0f);
    }

    @Test
    public void manualSimNaoLeRelogioEESempreSimulado() {
        ManualSimSource m = new ManualSimSource();
        m.baseline();
        assertEquals(12345L, m.read(12345L).timestampMs);             // tempo só vem do argumento
        assertEquals(99L, m.read(99L).timestampMs);
        assertTrue(m.read(1L).simulated);
        m.setCommLoss(true);
        assertTrue(m.read(2L).simulated);
    }
}
