package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import br.os308.shell.vehicle.TwinException;
import br.os308.shell.vehicle.TwinJson;
import br.os308.shell.vehicle.TwinScenario;

/**
 * Paridade com toolkit/twin.py: lê os MESMOS arquivos de simulation/twin/ (scenarios/*.json e expected.json)
 * que tests/test_twin.py. Os valores esperados vêm do plano do gerador, não do motor.
 */
public class TwinParityTest {

    static File twinDir() {
        File d = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File c = new File(d, "simulation/twin");
            if (new File(c, "expected.json").isFile()) return c;
        }
        throw new AssertionError("simulation/twin nao encontrado a partir de " + System.getProperty("user.dir"));
    }

    /** Leitura explícita em UTF-8: o JVM de teste no Windows usa Cp1252 por padrão ('°C' viraria bad_unit). */
    static String read(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) bo.write(b, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> expected() throws Exception {
        return (Map<String, Object>) TwinJson.parse(read(new File(twinDir(), "expected.json")));
    }

    static TwinScenario scenario(String name) throws Exception {
        return TwinScenario.parse(read(new File(twinDir(), "scenarios/" + name + ".json")));
    }

    static TwinScenario mini(String events) {
        return TwinScenario.parse("{\"schema\":\"308os.twin-scenario/1\",\"signals\":{"
                + "\"speed_kmh\":{\"type\":\"float\",\"unit\":\"km/h\",\"min\":0,\"max\":250},"
                + "\"rpm\":{\"type\":\"float\",\"unit\":\"rpm\",\"min\":0,\"max\":7000,\"stale_ms\":500},"
                + "\"reverse\":{\"type\":\"bool\",\"unit\":\"\"}},\"events\":" + events + "}");
    }

    @Test
    @SuppressWarnings("unchecked")
    public void naoVacuo_e_listaDeCenariosIgualAoDiretorio() throws Exception {
        Map<String, Object> exp = expected();
        List<Object> names = (List<Object>) exp.get("scenarios");
        assertTrue(names.size() >= 14);
        for (String n : new String[]{"short_trip", "highway", "reverse", "shutdown", "invalid_data", "door_single", "door_multiple",
                "door_bounce", "door_moving", "door_reverse", "door_stale", "door_resume", "projection_external", "parking_partial"})
            assertTrue(n, names.contains(n));
        assertTrue(((List<Object>) exp.get("checks")).size() >= 30);
        List<String> onDisk = new ArrayList<>();
        for (File f : new File(twinDir(), "scenarios").listFiles()) {
            if (f.getName().endsWith(".json")) onDisk.add(f.getName().substring(0, f.getName().length() - 5));
        }
        Collections.sort(onDisk);
        List<String> want = new ArrayList<>();
        for (Object o : names) want.add((String) o);
        assertEquals(want, onDisk);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void checkpointsIguaisAoPython() throws Exception {
        Map<String, Object> exp = expected();
        Map<String, TwinScenario> scs = new java.util.HashMap<>();
        for (Object n : (List<Object>) exp.get("scenarios")) scs.put((String) n, scenario((String) n));
        int n = 0;
        for (Object co : (List<Object>) exp.get("checks")) {
            Map<String, Object> c = (Map<String, Object>) co;
            TwinScenario sc = scs.get((String) c.get("scenario"));
            long t = (Long) c.get("t_ms");
            String where = c.get("scenario") + "@" + t;
            TwinScenario.State st = sc.state(t);
            assertTrue(where, st.simulated);
            for (Map.Entry<String, Object> e : ((Map<String, Object>) c.get("signals")).entrySet()) {
                Map<String, Object> ex = (Map<String, Object>) e.getValue();
                TwinScenario.Sig got = st.signals.get(e.getKey());
                String w = where + " " + e.getKey();
                assertNotNull(w, got);
                assertEquals(w, ex.get("status"), got.status);
                Object v = ex.get("value");
                if (v instanceof Boolean) assertEquals(w, v, got.value);
                else if (v != null) assertEquals(w, ((Number) v).doubleValue(), got.num(), 1e-6);
                else if (!"valid".equals(got.status) && !"stale".equals(got.status)) assertNull(w, got.value);
                if (ex.containsKey("age_ms")) assertEquals(w, ((Long) ex.get("age_ms")).longValue(), got.ageMs);
            }
            Map<String, Object> body = (Map<String, Object>) c.get("body");
            if (body != null) {
                for (Map.Entry<String, Object> e : body.entrySet())
                    assertEquals(where + " " + e.getKey(), e.getValue(), TwinScenario.doorState(st.signals.get(e.getKey())));
            }
            assertEquals(where, c.get("steering_key"), st.steeringKey);
            Map<String, Object> adj = (Map<String, Object>) c.get("adjacent");
            if (adj != null) {
                for (Map.Entry<String, Object> e : adj.entrySet()) {
                    TwinScenario.Adj a = sc.adjacent(t).get(e.getKey());
                    Object got = a == null ? null : a.value;
                    assertEquals(where + " " + e.getKey(), e.getValue(), got);   // Long/String iguais ao JSON
                }
            }
            n++;
        }
        assertTrue(n >= 30);
    }

    /** Número JSON do vetor de consumo: "nan"/"inf"/"-inf" vêm como string; null fica null. */
    static Double num(Object o) {
        if (o == null) return null;
        if (o instanceof String) return Double.valueOf(((String) o).replace("inf", "Infinity").replace("nan", "NaN"));
        return ((Number) o).doubleValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void consumoKmPorLitroIgualAoPython() throws Exception {
        Map<String, Object> cons = (Map<String, Object>) expected().get("consumption");
        assertEquals(num(cons.get("min_l100")).doubleValue(), br.os308.shell.vehicle.Consumption.MIN_L100, 0);
        assertEquals(num(cons.get("stopped_kmh")).doubleValue(), br.os308.shell.vehicle.Consumption.STOPPED_KMH, 0);
        List<Object> a = (List<Object>) cons.get("km_per_l"), b = (List<Object>) cons.get("avg");
        assertTrue(a.size() >= 20);
        for (Object o : a) {
            Map<String, Object> c = (Map<String, Object>) o;
            Double got = c.containsKey("speed")
                    ? br.os308.shell.vehicle.Consumption.kmPerL(num(c.get("l100")), num(c.get("speed")))
                    : br.os308.shell.vehicle.Consumption.kmPerL(num(c.get("l100")));
            checkKm(String.valueOf(c), c.get("kmpl"), got);
        }
        for (Object o : b) {
            Map<String, Object> c = (Map<String, Object>) o;
            checkKm(String.valueOf(c), c.get("kmpl"),
                    br.os308.shell.vehicle.Consumption.avgKmPerL(num(c.get("km")), num(c.get("l")), num(c.get("avg_l100"))));
        }
    }

    private static void checkKm(String where, Object want, Double got) {
        if (want == null) {
            assertNull(where, got);
        } else {
            assertNotNull(where, got);
            assertEquals(where, ((Number) want).doubleValue(), got, 1e-9);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void rejeicoesIguaisAoPython() throws Exception {
        Map<String, Object> exp = expected();
        Map<String, Object> rej = (Map<String, Object>) exp.get("rejects");
        for (Object n : (List<Object>) exp.get("scenarios")) {
            List<Object> want = (List<Object>) rej.get((String) n);
            List<String> w = new ArrayList<>(), g = new ArrayList<>();
            if (want != null) {
                for (Object o : want) {
                    Map<String, Object> m = (Map<String, Object>) o;
                    w.add(m.get("list") + "[" + m.get("index") + "]=" + m.get("reason"));
                }
            }
            for (TwinScenario.Reject r : scenario((String) n).rejects) g.add(r.toString());
            assertEquals((String) n, w, g);
        }
        assertTrue(((List<Object>) rej.get("invalid_data")).size() >= 18);
    }

    @Test
    public void cenarioCurtoPontaAPonta() throws Exception {
        TwinScenario sc = scenario("short_trip");
        long[] ts = {500, 1000, 14000, 29000, 29001, 39999, 40000};
        String[] want = {"no_data", "valid", "valid", "valid", "stale", "stale", "valid"};
        for (int i = 0; i < ts.length; i++) assertEquals(want[i], sc.state(ts[i]).signals.get("speed_kmh").status);
        assertEquals(0.0, sc.state(1000).signals.get("rpm").num(), 0);                 // zero válido
        assertEquals("unavailable", sc.state(1000).signals.get("instant_consumption_l100").status);
        assertEquals("°C", sc.state(1000).signals.get("coolant_temp_c").unit);         // UTF-8 preservado
    }

    @Test
    public void zeroIndisponivelStaleNoData() {
        TwinScenario sc = mini("[{\"t_ms\":1000,\"signal\":\"speed_kmh\",\"value\":0},{\"t_ms\":1000,\"signal\":\"rpm\",\"state\":\"unavailable\"}]");
        TwinScenario.Sig a = sc.state(500).signals.get("speed_kmh"), z = sc.state(1000).signals.get("speed_kmh");
        TwinScenario.Sig u = sc.state(1000).signals.get("rpm"), s = sc.state(9000).signals.get("speed_kmh");
        assertEquals("no_data", a.status);
        assertNull(a.value);
        assertEquals("valid", z.status);
        assertEquals(0.0, z.num(), 0);
        assertEquals("unavailable", u.status);
        assertNull(u.value);
        assertEquals("stale", s.status);
        assertEquals(0.0, s.num(), 0);                                                  // último valor, marcado
        assertEquals("unavailable", sc.state(9000).signals.get("rpm").status);        // indisponível não vira stale
    }

    @Test
    public void staleFronteiraEPerSignalTimeout() {
        TwinScenario sc = mini("[{\"t_ms\":0,\"signal\":\"speed_kmh\",\"value\":5},{\"t_ms\":0,\"signal\":\"rpm\",\"value\":900}]");
        assertEquals("valid", sc.state(3000).signals.get("speed_kmh").status);          // padrão 3000 (age == timeout é válido)
        assertEquals("stale", sc.state(3001).signals.get("speed_kmh").status);
        assertEquals("valid", sc.state(500).signals.get("rpm").status);                 // stale_ms=500 do sinal
        assertEquals("stale", sc.state(501).signals.get("rpm").status);
    }

    @Test
    public void retomadaEOrdenacao() {
        TwinScenario sc = mini("[{\"t_ms\":0,\"signal\":\"speed_kmh\",\"value\":10},{\"t_ms\":10000,\"signal\":\"speed_kmh\",\"value\":20},"
                + "{\"t_ms\":9000,\"signal\":\"speed_kmh\",\"value\":99},{\"t_ms\":10000,\"signal\":\"speed_kmh\",\"value\":30}]");
        assertEquals("stale", sc.state(5000).signals.get("speed_kmh").status);
        assertEquals(1, sc.rejects.size());
        assertEquals("events[2]=out_of_order", sc.rejects.get(0).toString());
        assertEquals(30.0, sc.state(10000).signals.get("speed_kmh").num(), 0);        // mesmo t_ms: a última do arquivo
        assertEquals(0, sc.state(10000).signals.get("speed_kmh").ageMs);
    }

    @Test
    public void tiposInvalidosComoNoPython() {
        TwinScenario sc = mini("[{\"t_ms\":0,\"signal\":\"speed_kmh\",\"value\":true},{\"t_ms\":0,\"signal\":\"reverse\",\"value\":1},"
                + "{\"t_ms\":true,\"signal\":\"rpm\",\"value\":1},{\"t_ms\":1.0,\"signal\":\"rpm\",\"value\":1},"
                + "{\"t_ms\":0,\"signal\":\"speed_kmh\",\"value\":1e999},{\"t_ms\":0,\"signal\":\"speed_kmh\",\"value\":251},"
                + "{\"t_ms\":0,\"signal\":\"speed_kmh\",\"value\":-0.1}]");
        List<String> got = new ArrayList<>();
        for (TwinScenario.Reject r : sc.rejects) got.add(r.reason);
        assertEquals(Arrays.asList("bad_type", "bad_type", "bad_t", "bad_t", "bad_type", "out_of_range", "out_of_range"), got);
        assertEquals("no_data", sc.state(0).signals.get("speed_kmh").status);
    }

    @Test
    public void cabecalhoInvalidoLevanta() {
        String sig = "\"signals\":{\"rpm\":{\"type\":\"float\",\"unit\":\"rpm\",\"min\":0,\"max\":1}},\"events\":[]";
        TwinScenario.parse("{\"schema\":\"308os.twin-scenario/1\"," + sig + "}");
        String[] bad = {
            "{\"schema\":\"308os.twin-scenario/2\"," + sig + "}",
            "{\"schema\":\"308os.twin-scenario/1\",\"simulated\":false," + sig + "}",
            "{\"schema\":\"308os.twin-scenario/1\",\"signals\":{},\"events\":[]}",
            "{\"schema\":\"308os.twin-scenario/1\",\"signals\":{\"rpm\":{\"type\":\"float\",\"unit\":\"rpm\",\"min\":0,\"max\":1}},\"events\":null}",
            "{\"schema\":\"308os.twin-scenario/1\",\"stale_timeout_ms\":0," + sig + "}",
            "{\"schema\":\"308os.twin-scenario/1\",\"origin\":\"carplay\"," + sig + "}",
            "{\"schema\":\"308os.twin-scenario/1\",\"signals\":{\"x\":{\"type\":\"float\",\"unit\":\"u\"}},\"events\":[]}",
            "[]", "{", "{\"schema\":\"308os.twin-scenario/1\",\"signals\":{\"a\":{\"type\":\"float\",\"unit\":\"\",\"min\":NaN,\"max\":1}},\"events\":[]}",
            "{\"a\":01}", "{\"a\":1,}", "{\"a\":\"x\ty\"}",
        };
        for (String b : bad) {
            try {
                TwinScenario.parse(b);
                fail("deveria rejeitar: " + b);
            } catch (TwinException expected) {
                // ok
            }
        }
    }

    @Test
    public void chaveDuplicadaUltimaVence() {
        TwinScenario sc = TwinScenario.parse("{\"schema\":\"308os.twin-scenario/1\",\"signals\":{\"rpm\":{\"type\":\"float\",\"unit\":\"rpm\",\"min\":0,\"max\":7000}},"
                + "\"events\":[{\"t_ms\":0,\"signal\":\"rpm\",\"value\":1,\"value\":2}]}");
        assertEquals(2.0, sc.state(0).signals.get("rpm").num(), 0);
    }

    @Test
    public void volanteEAdjacenteSeparados() {
        TwinScenario sc = TwinScenario.parse("{\"schema\":\"308os.twin-scenario/1\",\"signals\":{\"steering_key\":{\"type\":\"enum\",\"unit\":\"\",\"values\":[\"VOL_UP\",\"NEXT\"]}},"
                + "\"events\":[{\"t_ms\":100,\"signal\":\"steering_key\",\"value\":\"VOL_UP\"},{\"t_ms\":200,\"signal\":\"steering_key\",\"value\":\"NEXT\"}],"
                + "\"adjacent_events\":[{\"t_ms\":150,\"channel\":\"media_volume\",\"value\":20},{\"t_ms\":160,\"channel\":\"projection\",\"value\":\"connected\"}]}");
        assertEquals("VOL_UP", sc.state(150).steeringKey);
        assertEquals("NEXT", sc.state(250).steeringKey);
        assertFalse(sc.state(250).signals.containsKey("media_volume"));              // fora da telemetria
        assertFalse(sc.state(250).signals.containsKey("projection"));
        assertEquals(20L, sc.adjacent(155).get("media_volume").value);
        assertNull(sc.adjacent(155).get("projection"));
        assertEquals("connected", sc.adjacent(160).get("projection").value);
    }
}
