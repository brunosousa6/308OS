package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.SensorCharts;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Modelo de leitura por variável do OBD (campo 2026-12-04): publicação por PID, validade por sinal em relógio monotônico,
 * agendador com orçamento e fusão CAN+OBD por sinal. ELM sintético com 420 ms por comando e ~25% de NO DATA (medidos).
 */
public class ObdFieldModelTest {
    private static Obd2VehicleProvider prov(CarSim f, FakeMono clk) { return new Obd2VehicleProvider(f, 50, 0, clk); }

    // ------------------------------------------------------------------ publicação por PID

    @Test public void cadaRespostaValidaEPublicadaAoChegarSemEsperarOFimDaPassada() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        final Obd2VehicleProvider p = prov(car, clk);
        final List<Integer> liveCounts = new ArrayList<>();
        p.setUpdateListener(new Runnable() {
            @Override public void run() {
                int n = 0;
                for (SignalBank.Sig g : p.signals().all()) if (g.value != null) n++;
                liveCounts.add(n);
            }
        });
        p.snapshot(0);
        assertTrue("várias publicações na MESMA passada", liveCounts.size() >= 4);
        assertEquals("a 1a publicação já traz o 1o PID (rpm), antes do resto da passada", Integer.valueOf(1), liveCounts.get(0));
        assertEquals(Integer.valueOf(2), liveCounts.get(1));
    }

    @Test public void publicacaoCoalescidaAteQuatroHzParaAUi() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.latencyMs = 100;                                // respostas a cada 100 ms: mais rápido que 4 Hz
        Obd2VehicleProvider p = prov(car, clk);
        final List<Long> at = new ArrayList<>();
        final FakeMono c = clk;
        p.setUpdateListener(new Runnable() {
            @Override public void run() { at.add(c.nowMs()); }
        });
        int replies = 0, passes = 12;
        for (int i = 0; i < passes; i++) p.snapshot(0);
        for (String s : car.sent) if (s.startsWith("01") && s.length() == 4 && !s.equals("0100") && !s.equals("0120") && !s.equals("0140")) replies++;
        assertTrue("menos publicações que respostas: " + at.size() + " x " + replies, at.size() < replies);
        int tooClose = 0;
        for (int i = 1; i < at.size(); i++) {
            assertTrue(at.get(i) >= at.get(i - 1));
            if (at.get(i) - at.get(i - 1) < Obd2VehicleProvider.PUBLISH_MIN_MS) tooClose++;
        }
        // só a publicação de FIM de passada (forçada) pode cair a menos de 250 ms da anterior: no máximo uma por passada
        assertTrue("intervalos < 250 ms: " + tooClose + " em " + passes + " passadas", tooClose <= passes);
        assertTrue(at.size() >= passes);                    // e mesmo assim cada passada publica
    }

    // ------------------------------------------------------------------ orçamento por passada

    /** Latência alta: os 3 rápidos sozinhos estouram o orçamento; ainda assim toda passada traz 1 (e só 1) PID não rápido. */
    @Test public void orcamentoEstouradoNuncaBloqueiaORapidoELeUmNaoRapidoPorPassada() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.latencyMs = 800;                                // 3 x 800 = 2,4 s > 2,2 s de orçamento
        Obd2VehicleProvider p = prov(car, clk);
        String[] fast = {"010C", "010D", "010B"};
        java.util.Set<String> basicNoise = new java.util.HashSet<>(Arrays.asList("0100", "0120", "0140"));
        List<String> extras = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int mark = car.sent.size();
            p.snapshot(0);
            List<String> pass = new ArrayList<>();
            for (String c : car.sent.subList(mark, car.sent.size())) if (c.startsWith("01") && !basicNoise.contains(c)) pass.add(c);
            assertEquals("rápidos sempre, na ordem: " + pass, Arrays.asList(fast), pass.subList(0, 3));
            assertEquals("exatamente 1 não rápido: " + pass, 4, pass.size());
            extras.add(pass.get(3));
        }
        // o adiado vai primeiro: cada passada leva o próximo PID médio ainda não lido (nenhum repete antes de todos)
        assertEquals(Arrays.asList("010F", "0104", "0111"), extras.subList(0, 3));
        assertTrue("só depois entram os lentos", !extras.get(3).equals("010F") && !extras.get(3).equals("0104") && !extras.get(3).equals("0111"));
    }

    // ------------------------------------------------------------------ carimbos por sinal

    @Test public void pidNovoNaoRenovaOCarimboDeOutroEORpmVenceNoSeuNivel() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        for (int i = 0; i < 3; i++) p.snapshot(0);
        VehicleSnapshot a = p.view(0);
        long rpmAt = a.signals.get("rpm").lastValidAtElapsed, spdAt = a.signals.get("speed_kmh").lastValidAtElapsed;
        car.answers.remove("010C");                         // só o rpm deixa de responder; a velocidade segue
        while (clk.nowMs() - rpmAt < SignalBank.Level.FAST.limitMs - 500) p.snapshot(0);
        VehicleSnapshot b = p.view(0);
        if (clk.nowMs() - rpmAt <= SignalBank.Level.FAST.limitMs) assertEquals(800f, b.rpm, 0.01f);   // dentro do limite: vivo
        assertEquals(rpmAt, b.signals.get("rpm").lastValidAtElapsed);
        assertTrue("a velocidade foi renovada, o rpm não", b.signals.get("speed_kmh").lastValidAtElapsed > spdAt);
        while (clk.nowMs() - rpmAt <= SignalBank.Level.FAST.limitMs) p.snapshot(0);
        VehicleSnapshot c = p.view(0);
        assertNull("rpm vencido: some do campo", c.rpm);
        assertEquals(SignalBank.State.STALE, c.signals.get("rpm").state);
        assertEquals(40f, c.speedKmh, 0.01f);               // velocidade viva não segura o rpm
        assertEquals(SignalBank.State.LIVE, c.signals.get("speed_kmh").state);
        assertEquals(rpmAt, c.signals.get("rpm").lastValidAtElapsed);
        assertEquals("no_data", c.signals.get("rpm").quality);
    }

    // ------------------------------------------------------------------ 20 min simulados: 420 ms, 25% de NO DATA

    @Test public void vinteMinutosComNoDataIntermitenteRapidoMedioELentoFicamVivos() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.noDataRate = 0.25;
        Obd2VehicleProvider p = prov(car, clk);
        long t0 = clk.nowMs();
        Map<String, Integer> notLive = new HashMap<>(), samples = new HashMap<>(), unavailable = new HashMap<>();
        Map<String, Long> maxAge = new HashMap<>();
        int passes = 0;
        String[] ids = {"rpm", "speed_kmh", "map_kpa", "intake_temp_c", "engine_load_pct", "throttle_pct", "coolant_temp_c",
                "fuel_trim_short_pct", "fuel_trim_long_pct", "timing_advance_deg", "monitor_status", "mil_distance_km"};
        long passTotal = 0;
        while (clk.nowMs() - t0 < 1_200_000) {
            long s0 = clk.nowMs();
            p.snapshot(0);
            passTotal += clk.nowMs() - s0;
            passes++;
            if (clk.nowMs() - t0 < 60_000) continue;        // aquecimento: os lentos ainda estão entrando
            VehicleSnapshot s = p.view(0);
            for (String id : ids) {
                VehicleSnapshot.Signal g = s.signals.get(id);
                samples.merge(id, 1, Integer::sum);
                if (g == null || g.state != SignalBank.State.LIVE) notLive.merge(id, 1, Integer::sum);
                if (g == null || g.state == SignalBank.State.UNAVAILABLE) unavailable.merge(id, 1, Integer::sum);
                if (g != null && g.ageMs >= 0) maxAge.merge(id, g.ageMs, Math::max);
            }
        }
        StringBuilder sb = new StringBuilder("passadas=" + passes + " media=" + passTotal / passes + "ms");
        for (String id : ids) {
            int n = samples.get(id), nl = notLive.getOrDefault(id, 0);
            sb.append(String.format("%n  %-20s naoVivo=%5.1f%% indisponivel=%d idadeMax=%ds", id, 100.0 * nl / n,
                    unavailable.getOrDefault(id, 0), maxAge.getOrDefault(id, 0L) / 1000));
        }
        System.out.println(sb);
        assertEquals(0, car.count("ATZ") - 1);              // NO DATA intermitente: nunca reinit
        for (String id : ids) assertEquals("nunca indisponível depois do aquecimento: " + id, 0, (int) unavailable.getOrDefault(id, 0));
        for (String id : new String[]{"rpm", "speed_kmh", "map_kpa"}) {
            double frac = 1.0 * notLive.getOrDefault(id, 0) / samples.get(id);
            assertTrue(id + " vencido em " + frac, frac < 0.08);
        }
        for (String id : new String[]{"intake_temp_c", "engine_load_pct", "throttle_pct", "coolant_temp_c", "fuel_trim_short_pct",
                "fuel_trim_long_pct", "timing_advance_deg", "monitor_status", "mil_distance_km"}) {
            double frac = 1.0 * notLive.getOrDefault(id, 0) / samples.get(id);
            assertTrue(id + " vencido em " + frac, frac < 0.15);
        }
    }

    // ------------------------------------------------------------------ fusão CAN+OBD por sinal e consumo só com LIVE

    private static VehicleSnapshot can(long wall, float speed, float rpm, float coolant, float outside, float odo) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.timestampMs = wall;
        s.source = "nwd_can";
        s.speedKmh = speed;
        s.rpm = rpm;
        s.coolantTempC = coolant;
        s.outsideTempC = outside;
        s.odometerKm = odo;
        return s;
    }

    @Test public void fusaoCanObdSimultaneaPorSinalComReservaMutua() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.answers.put("010D", "41 0D 28");                // OBD: 40 km/h
        car.answers.put("0146", "41 46 3C");                // OBD: externa 20 C (não declarada no bitmap do falso)
        Obd2VehicleProvider p = prov(car, clk);
        for (int i = 0; i < 12; i++) p.snapshot(0);
        long wall = 1_700_000_000_000L;
        VehicleSnapshot obd = p.view(wall);
        BoardModel m = new BoardModel();
        m.update(wall, can(wall, 50f, 900f, 70f, 22f, 12345f), obd);
        assertEquals(50.0, m.reading(BoardModel.Metric.SPEED).value, 0.01);                       // velocidade: CAN
        assertEquals(BoardModel.Origin.CAN, m.reading(BoardModel.Metric.SPEED).origin);
        assertEquals(800.0, m.reading(BoardModel.Metric.RPM).value, 0.01);                        // rpm: OBD
        assertEquals(BoardModel.Origin.OBD, m.reading(BoardModel.Metric.RPM).origin);
        assertEquals(90.0, m.reading(BoardModel.Metric.COOLANT).value, 0.01);                     // temp. motor: OBD
        assertEquals(BoardModel.Origin.OBD, m.reading(BoardModel.Metric.COOLANT).origin);
        assertEquals(22.0, m.reading(BoardModel.Metric.OUTSIDE).value, 0.01);                     // externa: CAN
        assertEquals(Double.valueOf(12345.0), m.odometerKm(wall));                                // odômetro: CAN
        assertNotNull(m.signal("map_kpa"));                                                       // MAP só existe no OBD
        // OBD vence no rpm: se o rpm do OBD vencer, o CAN assume (reserva), com a origem certa
        car.answers.remove("010C");
        while (clk.nowMs() - obd.signals.get("rpm").lastValidAtElapsed <= SignalBank.Level.FAST.limitMs) p.snapshot(0);
        VehicleSnapshot obd2 = p.view(wall + 10_000);
        m.update(wall + 10_000, can(wall + 10_000, 50f, 900f, 70f, 22f, 12345f), obd2);
        assertEquals(900.0, m.reading(BoardModel.Metric.RPM).value, 0.01);
        assertEquals(BoardModel.Origin.CAN, m.reading(BoardModel.Metric.RPM).origin);
        // sem CAN: a velocidade vem do OBD (reserva)
        BoardModel m2 = new BoardModel();
        m2.update(wall + 10_000, obd2);
        assertEquals(40.0, m2.reading(BoardModel.Metric.SPEED).value, 0.01);
        assertEquals(BoardModel.Origin.OBD, m2.reading(BoardModel.Metric.SPEED).origin);
    }

    @Test public void semNenhumaFonteViveIndisponivelSemDadoFicticio() {
        BoardModel m = new BoardModel();
        m.update(1000L);
        for (BoardModel.Metric k : BoardModel.Metric.values()) {
            BoardModel.Reading r = m.reading(k);
            assertNull(k + " sem fonte", r.value);
            assertEquals(BoardModel.State.MISSING, r.state);
        }
        assertNull(m.signal("rpm"));
    }

    @Test public void fonteSimuladaMandaEmTudoEODadoRealDoObdNaoMisturaNoRpm() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        for (int i = 0; i < 3; i++) p.snapshot(0);
        long wall = 1_700_000_000_000L;
        VehicleSnapshot sim = new VehicleSnapshot();
        sim.timestampMs = wall;
        sim.source = "simulated";
        sim.simulated = true;
        sim.rpm = 2500f;
        sim.speedKmh = 60f;
        BoardModel m = new BoardModel();
        m.update(wall, sim, p.view(wall));
        assertEquals(2500.0, m.reading(BoardModel.Metric.RPM).value, 0.01);
        assertTrue("simulado nunca é real", m.reading(BoardModel.Metric.RPM).isSimulated());
    }

    @Test public void consumoPorMapSoConsomeLeiturasLiveEHeldNaoAlimentaNada() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        for (int i = 0; i < 8; i++) p.snapshot(0);
        long wall = 1_700_000_000_000L;
        BoardModel m = new BoardModel();
        m.setDisplacementL(1.587);
        VehicleSnapshot live = p.view(wall);
        m.update(wall, live);
        assertNotNull("ar estimado por MAP com MAP/rpm/IAT atuais", m.reading(BoardModel.Metric.INST).value);
        // o MAP deixa de responder; o resto segue: depois do limite rápido o consumo NÃO usa o MAP segurado
        car.answers.remove("010B");
        long mapAt = live.signals.get("map_kpa").lastValidAtElapsed;
        while (clk.nowMs() - mapAt <= SignalBank.Level.FAST.limitMs) p.snapshot(0);
        VehicleSnapshot held = p.view(wall + 6_000);
        assertNull(held.mapKpa);
        assertTrue(held.stale.contains("map_kpa"));
        m.update(wall + 6_000, held);
        assertNull("consumo instantâneo sem MAP LIVE", m.reading(BoardModel.Metric.INST).value);
        assertEquals(BoardModel.State.MISSING, m.reading(BoardModel.Metric.FUEL_LH).state);
    }

    @Test public void graficosSoGravamLeiturasLiveNuncaValoresSegurados() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        for (int i = 0; i < 4; i++) p.snapshot(0);
        long wall = 1_700_000_000_000L;
        SensorCharts c = new SensorCharts();
        BoardModel m = new BoardModel();
        VehicleSnapshot live = p.view(wall);
        m.update(wall, live);
        c.feed(wall, m, live);
        assertEquals(35f, c.series(SensorCharts.Kind.MAP).latest(wall, 3), 0.01f);
        car.answers.remove("010B");
        long mapAt = live.signals.get("map_kpa").lastValidAtElapsed;
        while (clk.nowMs() - mapAt <= SignalBank.Level.FAST.limitMs) p.snapshot(0);
        VehicleSnapshot held = p.view(wall + 6_000);
        m.update(wall + 6_000, held);
        c.feed(wall + 6_000, m, held);
        assertTrue("MAP vencido não vira amostra nova", Float.isNaN(c.series(SensorCharts.Kind.MAP).latest(wall + 6_000, 3)));
        assertEquals(Arrays.asList(true), Arrays.asList(held.stale.contains("map_kpa")));
    }
}
