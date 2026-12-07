package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.ObdProtocolMemory;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdLayers;
import br.os308.shell.vehicle.ObdRequestLog;
import br.os308.shell.vehicle.ObdScheduler;

/** OBD-01: camadas separadas (conectado != ao vivo) e registro por requisição com teto. Relógio falso, sem E/S real. */
public class ObdLayersTest {
    private static final class Store implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { return m.get(k) instanceof String ? (String) m.get(k) : d; }
        @Override public int getInt(String k, int d) { return m.get(k) instanceof Integer ? (Integer) m.get(k) : d; }
        @Override public boolean getBool(String k, boolean d) { return m.get(k) instanceof Boolean ? (Boolean) m.get(k) : d; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    private static final class Rig {
        final FakeMono clk = new FakeMono();
        final CarSim car = CarSim.car308(clk);
        final Obd2VehicleProvider p;

        Rig() {
            car.dpnModel = true;
            p = new Obd2VehicleProvider(car, 100, 0, clk);
            Store st = new Store();
            p.attachProtocolMemory(new ObdProtocolMemory(st, st, "**:**:**:**:EE:FF"));
        }
    }

    @Test public void antesDeConectarNenhumaCamadaVale() {
        Rig r = new Rig();
        ObdLayers l = r.p.layers();
        assertFalse(l.transportOpen);
        assertFalse(l.live);
        assertEquals(-1, l.lastValidAgeMs);
        assertEquals("sem_transporte", l.level());
    }

    @Test public void conectadoNaoEAoVivoDepoisQueOSinalEnvelhece() {
        Rig r = new Rig();
        r.p.snapshot(0);
        ObdLayers l = r.p.layers();
        assertTrue(l.transportOpen);
        assertTrue(l.elmResponding);
        assertTrue(l.live);
        assertTrue("PIDs válidos contados", l.validPids > 0);
        assertEquals("ao_vivo", l.level());
        r.clk.advance(ObdScheduler.ALIVE_WINDOW_MS + 1000);
        ObdLayers old = r.p.layers();
        assertTrue("o enlace continua aberto", old.transportOpen);
        assertFalse("mas o sinal expirou: não está ao vivo", old.live);
        assertEquals(0, old.validPids);
        assertTrue(old.lastValidAgeMs > ObdScheduler.ALIVE_WINDOW_MS);
        assertEquals("protocolo_sem_sinal", old.level());
    }

    @Test public void protocoloSoConfirmaDepoisDoDataEFicaNulloAntes() {
        Rig r = new Rig();
        assertNull(r.p.layers().protocolId);
        r.p.snapshot(0);
        ObdLayers l = r.p.layers();
        assertTrue(l.protocolConfirmed);
        assertEquals("6", l.protocolId);   // fixture do CarSim, nunca presumido pelo código
    }

    @Test public void registroPorRequisicaoTemPidInicioFimEClasse() {
        Rig r = new Rig();
        r.p.snapshot(0);
        List<ObdRequestLog.Entry> es = r.p.requestLog().snapshot();
        assertFalse(es.isEmpty());
        boolean achou = false;
        for (ObdRequestLog.Entry e : es) {
            assertTrue(e.endMs >= e.startMs);
            if (e.cmd.equals("010C")) {
                achou = true;
                assertEquals("DATA", e.cls);
            }
        }
        assertTrue(achou);
    }

    @Test public void registroTemTetoEMotivoDeRecuperacaoVaiSoNaProximaEntrada() {
        ObdRequestLog log = new ObdRequestLog();
        for (int i = 0; i < ObdRequestLog.CAP * 3; i++) log.add("010C", i, i + 5, "41 0C 1A F8", "DATA", "6");
        assertEquals(ObdRequestLog.CAP, log.size());
        assertEquals(ObdRequestLog.CAP * 3L, log.total());
        assertEquals("o anel descarta as mais antigas", ObdRequestLog.CAP * 2L, log.snapshot().get(0).startMs);
        log.recovery("reinit_adaptador");
        log.add("ATZ", 1, 2, "ELM327 v1.5", "OK", null);
        log.add("010C", 3, 4, "41 0C 00 00", "DATA", "6");
        List<ObdRequestLog.Entry> es = log.snapshot();
        assertEquals("reinit_adaptador", es.get(es.size() - 2).recovery);
        assertNull(es.get(es.size() - 1).recovery);
        assertEquals("-", es.get(es.size() - 2).protocol);
    }

    @Test public void respostaSanitizadaSemControleNemTamanhoLivre() {
        StringBuilder sb = new StringBuilder("41 0C\r\r\n\u0001ÿ>");
        for (int i = 0; i < 200; i++) sb.append('X');
        String s = ObdRequestLog.sanitize(sb.toString());
        assertTrue(s.length() <= ObdRequestLog.RAW_MAX);
        assertFalse(s.contains("\r"));
        assertFalse(s.contains("\n"));
        assertTrue(s.startsWith("41 0C|"));
        assertEquals("", ObdRequestLog.sanitize(null));
    }
}
