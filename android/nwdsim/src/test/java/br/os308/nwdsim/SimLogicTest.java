package br.os308.nwdsim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import br.os308.nwdsim.sim.BtModel;
import br.os308.nwdsim.sim.MiniJson;
import br.os308.nwdsim.sim.RadioModel;
import br.os308.nwdsim.sim.ReplayScript;
import br.os308.nwdsim.sim.SimGuardLogic;
import br.os308.nwdsim.sim.SimState;

/** Lógica pura do simulador: trava, estado, modelos de BT/rádio, JSON e replay. */
public class SimLogicTest {
    // ---- trava de segurança
    @Test public void guardBlocksCentralMarkers() {
        assertTrue(SimGuardLogic.blocked("K2001N", "k2001", "sun8iw11p1", "", "Allwinner/k2001/..."));
        assertTrue(SimGuardLogic.blocked("t3", null, "x", "1", "generic/sdk"));        // device t3 mesmo parecendo emulador
        assertTrue(SimGuardLogic.blocked("generic", "generic", "sun8i", "1", "generic/sdk"));  // hardware sun8i
        assertTrue(SimGuardLogic.blocked("generic_x86", "T3_board", "ranchu", "1", "generic/sdk"));
    }

    @Test public void guardAllowsOnlyRecognizedEmulator() {
        assertFalse(SimGuardLogic.blocked("generic_x86_64", "generic_x86_64", "ranchu", "1", "generic/sdk_gphone_x86/generic_x86:7.1.1"));
        assertFalse(SimGuardLogic.blocked("generic_x86", "generic_x86", "goldfish", "1", "generic/sdk_google_phone_x86"));
        assertNull(SimGuardLogic.reason("generic_x86", "generic_x86", "goldfish", "1", "x"));
    }

    @Test public void guardBlocksUnknownDevice() {
        assertTrue(SimGuardLogic.blocked("pixel", "pixel", "qcom", "", "google/pixel/pixel:14"));
        assertTrue(SimGuardLogic.blocked(null, null, null, null, null));
    }

    // ---- estado
    @Test public void stateClampsAndValidates() {
        SimState s = new SimState();
        assertTrue(s.set("speed", 999));
        assertEquals(220, s.get("speed"), 0);
        assertFalse(s.set("speed", 220));                 // sem mudança
        assertFalse(s.set("source", 3));                  // fonte só 0 ou 4
        assertTrue(s.set("source", 4));
        assertTrue(s.set("door_fl", 5));                  // BOOL normaliza
        assertEquals(1, s.get("door_fl"), 0);
        assertFalse(s.set("rpm", Double.NaN));
        try {
            s.set("inexistente", 1);
            fail();
        } catch (IllegalArgumentException expected) { /* ok */ }
    }

    @Test public void stateDefaultsAreNotZeroSentinels() {
        SimState s = new SimState();
        assertTrue(s.get("coolant") > 0 && s.get("water") > 0);   // 0.0f exato seria lido como indisponível pelo Shell
        assertEquals(2, s.intVal("a2dp"));
        assertEquals(0, s.intVal("source"));
    }

    // ---- BT
    @Test public void btPlayControlRules() {
        BtModel m = new BtModel();
        assertEquals(2, m.a2dp());
        assertTrue(m.playControl(0));
        assertEquals(3, m.a2dp());
        assertTrue(m.playControl(2));
        assertEquals(1, m.index());
        assertEquals(3, m.a2dp());                         // próxima não muda play/pausa
        assertTrue(m.playControl(3));
        assertTrue(m.playControl(3));
        assertEquals(BtModel.TRACKS.length - 1, m.index());   // volta circular
        assertTrue(m.playControl(1));
        assertEquals(2, m.a2dp());
        assertFalse(m.playControl(4));
        m.setA2dp(0);
        assertFalse(m.playControl(0));                     // A2DP desconectado: a NWD devolveria false
    }

    @Test public void btCustomTextOverridesTrackUntilTrackChange() {
        BtModel m = new BtModel();
        m.setText("Meu título", "Meu artista");
        assertEquals("Meu título", m.title());
        m.playControl(2);
        assertEquals(BtModel.TRACKS[1][0], m.title());
    }

    // ---- rádio
    @Test public void radioSeekSearchBand() {
        RadioModel r = new RadioModel();
        assertEquals(9770, r.freq());
        r.seek(true);
        assertEquals(9780, r.freq());
        r.search(true);
        assertEquals(10130, r.freq());
        r.search(false);
        assertEquals(9770, r.freq());
        r.changeBand();
        assertEquals(1, r.band());
        r.set(0, RadioModel.FM_MAX);
        r.seek(true);
        assertEquals(RadioModel.FM_MIN, r.freq());         // volta na ponta
        assertFalse(r.set(0, 5000));
        assertFalse(r.set(4, 9000));
        assertTrue(r.set(4, 900));
        assertFalse(r.fm());
    }

    @Test public void radioPrefabCyclesPresets() {
        RadioModel r = new RadioModel();
        r.prefab(true);
        assertEquals(RadioModel.PRESETS[2], r.freq());
        r.prefab(true);
        assertEquals(RadioModel.PRESETS[0], r.freq());
        r.prefab(false);
        assertEquals(RadioModel.PRESETS[2], r.freq());
    }

    // ---- JSON e replay
    @Test public void miniJsonParsesBasics() {
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) MiniJson.parse("{\"a\": [1, 2.5, -3e1], \"b\": {\"c\": true, \"d\": null}, \"s\": \"x\\ny\\u00e9\"}");
        assertEquals(3, ((List<?>) m.get("a")).size());
        assertEquals(-30.0, (Double) ((List<?>) m.get("a")).get(2), 0);
        assertEquals("x\nyé", m.get("s"));
        try {
            MiniJson.parse("{\"a\": }");
            fail();
        } catch (IllegalArgumentException expected) { /* ok */ }
        try {
            MiniJson.parse("{} lixo");
            fail();
        } catch (IllegalArgumentException expected) { /* ok */ }
    }

    @Test public void replayInterpolatesContinuousAndStepsDiscrete() {
        ReplayScript r = ReplayScript.parse("{\"synthetic\":true,\"keyframes\":["
                + "{\"t\":0,\"set\":{\"speed\":0,\"door_fl\":true}},"
                + "{\"t\":10,\"set\":{\"speed\":100,\"door_fl\":false}}]}");
        Map<String, Double> m = r.at(5);
        assertEquals(50, m.get("speed"), 1e-9);
        assertEquals(1, m.get("door_fl"), 0);                // degrau: mantém até o próximo quadro-chave
        assertEquals(0, r.at(10).get("door_fl"), 0);
        assertEquals(100, r.at(99).get("speed"), 0);
        assertFalse(r.at(0).containsKey("rpm"));
        assertEquals(10, r.duration(), 0);
    }

    @Test public void replayRejectsBadScripts() {
        String[] bad = {
            "{\"keyframes\":[{\"t\":0,\"set\":{}}]}",                                                   // sem synthetic
            "{\"synthetic\":true,\"keyframes\":[]}",
            "{\"synthetic\":true,\"keyframes\":[{\"t\":0,\"set\":{\"nao_existe\":1}}]}",
            "{\"synthetic\":true,\"keyframes\":[{\"t\":5,\"set\":{}},{\"t\":5,\"set\":{}}]}",            // t não crescente
            "{\"synthetic\":true,\"keyframes\":[{\"t\":0,\"set\":{\"speed\":\"x\"}}]}",
        };
        for (String b : bad) {
            try {
                ReplayScript.parse(b);
                fail("deveria rejeitar: " + b);
            } catch (IllegalArgumentException expected) { /* ok */ }
        }
    }

    /** O roteiro empacotado é válido e só usa chaves/valores aceitos pelo estado. */
    @Test public void bundledReplayIsValid() throws IOException {
        String json = new String(Files.readAllBytes(Paths.get("src/main/assets/replay/trajeto_curto.json")), StandardCharsets.UTF_8);
        ReplayScript r = ReplayScript.parse(json);
        assertTrue(r.duration() >= 60);
        SimState s = new SimState();
        for (int t = 0; t <= r.duration(); t++) {
            for (Map.Entry<String, Double> e : r.at(t).entrySet()) {
                SimState.Def d = SimState.def(e.getKey());
                if (d.kind == SimState.Kind.ENUM) {
                    boolean ok = false;
                    for (int o : d.options) if (o == Math.round(e.getValue())) ok = true;
                    assertTrue(e.getKey() + "=" + e.getValue(), ok);
                }
                s.set(e.getKey(), e.getValue());
            }
        }
        assertEquals(0, s.get("speed"), 0);
    }
}
