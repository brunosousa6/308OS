package br.os308.shell.kit;

import static br.os308.shell.kit.TyreBook.State.*;
import static org.junit.Assert.*;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.MonoClock;

public class TyreScreenTextTest {
    private static final long MIN = 60_000L, COLD = 3 * 3_600_000L;

    private static final class Mem implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
        @Override public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
        @Override public boolean getBool(String k, boolean d) { return m.containsKey(k) ? (Boolean) m.get(k) : d; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    private final Mem prefs = new Mem();
    private KitLink.Sink sink;
    private long now = 1_000_000, seq;

    private KitHub hub() {
        return new KitHub(prefs, new KitHub.LinkFactory() {
            @Override public KitHub.Link create(String host, KitLink.Sink s, KitLink.Clock clock) {
                sink = s;
                return new KitHub.Link() {
                    @Override public void run() {}
                    @Override public void close() {}
                    @Override public String lastError() { return ""; }
                };
            }
        }, new MonoClock() {
            @Override public long nowMs() { return now; }
        }, false);
    }

    private void packet(String kmh, String tyre) {
        sink.onPacket("{\"v\":4,\"no\":\"can\",\"id\":\"51a1ad\",\"boot\":1,\"seq\":" + (++seq) + ",\"s\":{" + kmh + "},\"pneus\":["
                + tyre + "]}", "", now);
    }

    private static String tyre(int kpa) { return "{\"id\":\"aa01\",\"kpa\":" + kpa + ",\"ha_ms\":0}"; }

    private KitHub running() {
        prefs.putBool(KitHub.KEY_ENABLED, true);
        KitHub h = hub();
        h.authorize("can", "51a1ad");
        h.refresh();
        return h;
    }

    private static TyreBook.State state(KitHub h, long at) {
        Boolean moving = h.moving(at);
        return TyreText.effective(h.tyres().state(TyreBook.Wheel.TE, Boolean.TRUE.equals(moving), at),
                h.store().tyreAt("aa01"), at, moving, h.movedAt());
    }

    @Test public void hubAlimentaAvisaEPerdeOSinal() {
        KitHub h = running();
        assertTrue(h.pairTyre(TyreBook.Wheel.TE, "aa01"));
        packet("\"kmh\":80", tyre(220));
        now += MIN;
        packet("\"kmh\":80", tyre(190));
        assertEquals(LEAKING, state(h, now));
        assertEquals("Pneu vazando: traseira esquerda",
                TyreText.homeLine(new TyreBook.State[] {NO_SENSOR, NO_SENSOR, state(h, now), NO_SENSOR}, true, h.tyresSimulated()));
        assertEquals(0, h.parkedMs(now, now));
        now += 16 * MIN;
        packet("\"kmh\":80", "");
        assertEquals(NO_SIGNAL, state(h, now));
    }

    @Test public void persisteSensorEAlvo() {
        KitHub h = running();
        assertTrue(h.pairTyre(TyreBook.Wheel.TE, "aa01"));
        assertTrue(h.tyreTarget(TyreBook.Wheel.TE, 32));
        assertFalse(h.pairTyre(TyreBook.Wheel.TD, "aa01"));
        KitHub other = hub();
        assertEquals("aa01", other.tyres().sensor(TyreBook.Wheel.TE));
        assertNull(other.tyres().sensor(TyreBook.Wheel.TD));
        assertEquals(32, other.tyreTarget(TyreBook.Wheel.TE), 0);
    }

    @Test public void semVelocidadeNaoAfirmaFrio() {
        prefs.putString(KitHub.KEY_TYRE_MOVED, Long.toString(System.currentTimeMillis() - 10 * COLD));
        KitHub h = running();
        packet("", tyre(220));
        assertEquals(-1, h.parkedMs(now, now));
        packet("\"kmh\":0", tyre(220));
        assertTrue(h.parkedMs(now, now) >= COLD);
    }

    @Test public void mudoQuinzeMinutosAndandoViraSemSinal() {
        assertEquals(NO_SIGNAL, TyreText.effective(OK, 0, 16 * MIN, true, 16 * MIN));
        // parou no sinal depois de andar mudo: continua sem sinal
        assertEquals(NO_SIGNAL, TyreText.effective(OK, 0, 30 * MIN, false, 16 * MIN));
        assertEquals(OK, TyreText.effective(OK, 0, 300 * MIN, false, Long.MIN_VALUE));
    }

    @Test public void semDadoNuncaEhCerto() {
        assertEquals(NO_SIGNAL, TyreText.effective(OK, 0, 16 * MIN, null, Long.MIN_VALUE));
        assertEquals(NO_SIGNAL, TyreText.effective(OK, Long.MIN_VALUE, 0, false, Long.MIN_VALUE));
        assertEquals(NO_SENSOR, TyreText.effective(NO_SENSOR, Long.MIN_VALUE, 0, null, Long.MIN_VALUE));
        assertEquals("sem sinal", TyreText.verdict(NO_SIGNAL, null, null, null, -1));
    }

    @Test public void faltaESobraMesmoEmOk() {
        assertEquals("faltam 3 psi", TyreText.verdict(OK, 29.0, 3.0, null, COLD));
        assertEquals("sobram 13 psi", TyreText.verdict(OK, 45.0, -13.0, null, COLD));
        assertEquals("no certo · meça a frio", TyreText.verdict(OK, 32.0, 0.0, null, -1));
        assertEquals("sem a pressão certa: sem julgar", TyreText.verdict(NO_TARGET, 29.0, null, null, COLD));
    }

    @Test public void quenteNaoCorrigeNemEscondeAviso() {
        assertEquals("quente, meça a frio", TyreText.verdict(OK, 35.0, -3.0, null, 0));
        assertEquals("baixo: calibre · quente, meça a frio", TyreText.verdict(LOW, 28.0, 4.0, null, 0));
        assertTrue(TyreText.hot(0));
        assertFalse(TyreText.hot(-1));
        assertFalse(TyreText.hot(3 * 3_600_000L));
    }

    @Test public void tampinhaSoltaParado() {
        assertEquals("tampinha solta ou pneu vazio · antes: faltam 3 psi", TyreText.verdict(CAP_OFF, 0.0, null, 3.0, COLD));
        assertEquals("tampinha solta ou pneu vazio", TyreText.verdict(CAP_OFF, 0.0, null, null, COLD));
        assertNull(TyreText.homeLine(new TyreBook.State[] {CAP_OFF, NO_SIGNAL, NO_TARGET, OK}, false, false));
    }

    @Test public void vazamentoAvisaEmUmaLinha() {
        String line = TyreText.homeLine(new TyreBook.State[] {OK, LOW, LEAKING, OK}, true, false);
        assertEquals("Pneu vazando: traseira esquerda", line);
        assertEquals("SIMULADO · Pneu muito baixo: dianteira esquerda, traseira direita · Pneu baixo: dianteira direita",
                TyreText.homeLine(new TyreBook.State[] {CRITICAL, LOW, OK, CRITICAL}, false, true));
    }

    @Test public void planoDeCalibragem() {
        assertEquals("Calibrar: faltam 3 psi na traseira direita",
                TyreText.calibration(new Double[] {null, 0.0, null, 3.0}, false, false));
        assertNull(TyreText.calibration(new Double[] {0.0, 0.0, null, 0.0}, false, false));
        assertEquals("Calibrar: as quatro no certo.", TyreText.calibration(new Double[] {0.0, 0.0, 0.2, 0.0}, false, false));
        assertEquals("Calibrar: sem diferença, mas não sei se está frio.",
                TyreText.calibration(new Double[] {0.0, 0.0, 0.2, 0.0}, false, true));
    }

    @Test public void pareiaSoOQueCaiu() {
        TyreText.Pairing p = new TyreText.Pairing(1000);
        p.observe("jaZero", 0.0, 500);
        p.observe("caiu", 220.0, 500);
        p.observe("mudo", null, 2000);
        p.observe("jaZero", 0.0, 2000);
        assertTrue(p.candidates().isEmpty());
        p.observe("caiu", 0.0, 3000);
        p.observe("jaZero", 220.0, 4000);
        assertEquals(Collections.singletonList("caiu"), p.candidates());
        p.observe("jaZero", 0.0, 5000);   // repetiu o gesto
        assertEquals(java.util.Arrays.asList("caiu", "jaZero"), p.candidates());
    }

    @Test public void mesmoSensorEmDuasRodasRecusado() {
        TyreBook b = new TyreBook();
        assertTrue(b.pair(TyreBook.Wheel.DE, "a1"));
        assertFalse(b.pair(TyreBook.Wheel.DD, "a1"));
    }
}
