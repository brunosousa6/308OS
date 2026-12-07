package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.junit.Test;

/** Quadros FD reais da caixa Raise (campo 2026-12-06, carro parado) e leitor com reinício. */
public class RaiseFdTest {
    static final String L33 = "D/CAN     ( 7973): SourceFile--distribution--1------FD0E33FFFF008C199900000000007D";
    static final String L34 = "D/CAN     ( 7973): SourceFile--distribution--1------FD093400610032003D0D";
    static final String L35 = "D/CAN     ( 7973): SourceFile--distribution--1------FD093500A1001505F1EA";

    @Test public void realFramesDecode() {
        NwdTripFrame f = NwdTripFrame.fromLog(L33);
        assertTrue(f.fd);
        assertEquals(NwdTripFrame.INSTANT, f.type);
        assertNull("0xFFFF = inválido", f.oil);
        assertEquals(140f, f.second, 0);
        assertNull("0x1999 = inválido", f.third);
        NwdTripFrame a = NwdTripFrame.fromLog(L34), b = NwdTripFrame.fromLog(L35);
        assertEquals(9.7f, a.oil, 1e-4);        // L/100 km; km/L = 1000/97 = 10,3
        assertEquals(50f, a.second, 0);
        assertEquals(61f, a.third, 0);
        assertEquals(16.1f, b.oil, 1e-4);       // 1000/161 = 6,2 km/L
        assertEquals(21f, b.second, 0);
        assertEquals(1521f, b.third, 0);
    }

    @Test public void briefAndTimeFormats() {
        String hex = "FD093400610032003D0D";
        assertNotNull(NwdTripFrame.fromLog("12-06 10:33:23.456 D/CAN     ( 7973): SourceFile--distribution--1------" + hex));
        assertNotNull(NwdTripFrame.fromLog("12-06 10:33:23.456  7973  7973 D CAN     : SourceFile--distribution--1------" + hex + "\r"));
    }

    @Test public void invalidRejected() {
        assertNull(NwdTripFrame.fromLog(L34.replace("3D0D", "3D0E")));                       // checksum
        assertNull(NwdTripFrame.fromLog(L34.substring(0, L34.length() - 4)));                 // truncado
        assertNull(NwdTripFrame.fromLog(L34.replace("FD0934", "FD0A34")));                    // len incoerente
        assertNull(NwdTripFrame.fromLog(L34.replace("FD0934", "FD0936")));                    // tipo fora (e checksum)
        assertNull(NwdTripFrame.fromLog(L34.replace("distribution", "outra")));               // origem
        assertNull(NwdTripFrame.fromLog("D/CAN ( 1): SourceFile--distribution--1------FD09340061ZZ32003D0D"));
        assertNull(NwdTripFrame.fromLog("D/CAN ( 1): SourceFile--distribution--1------"));
    }

    @Test public void consumptionZeroAndSentinel() {
        // consumo 0 e 0xFFFF = inválido
        String z = fd(0x34, 0, 50, 61);
        assertNull(NwdTripFrame.parse(z).oil);
        assertNull(NwdTripFrame.parse(fd(0x34, 0xFFFF, 50, 61)).oil);
    }

    static String fd(int type, int a, int b, int c) {
        int len = 9, sum = len + type;
        StringBuilder sb = new StringBuilder(String.format("FD%02X%02X", len, type));
        for (int v : new int[] {a, b, c}) {
            sb.append(String.format("%04X", v));
            sum += (v >> 8) + (v & 255);
        }
        return sb.append(String.format("%02X", sum & 255)).toString();
    }

    @Test public void raiseTripOriginalWithoutProfileValidation() {
        NwdTripStore s = new NwdTripStore();
        long t0 = 1_000_000;
        s.put(NwdTripFrame.fromLog(L33), t0);
        s.put(NwdTripFrame.fromLog(L34), t0);
        s.put(NwdTripFrame.fromLog(L35), t0);
        RaiseTrip r = RaiseTrip.compute(s, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), t0 + 1000);
        assertEquals(140.0, r.range.value, 0);
        assertEquals(10.3, r.aAvg.value, 0.05);
        assertEquals(6.2, r.bAvg.value, 0.05);
        assertEquals(50.0, r.aSpeed.value, 0);
        assertEquals(1521.0, r.bKm.value, 0);
        assertNull("sem consumo instantâneo válido", r.inst.value);
        assertFalse(r.aAvg.experimental);
        assertTrue(r.aAvg.label().startsWith("Carro (original)"));
        assertTrue(r.summaryLine().contains("A 10,3 km/L 50 km/h 61 km"));
        // vencido: continua visível com a idade (até 24 h), mas não "ao vivo"
        RaiseTrip old = RaiseTrip.compute(s, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), t0 + 3_600_000);
        assertEquals(BoardModel.State.STALE, old.range.state);
        assertEquals(140.0, old.range.value, 0);
        assertTrue(old.summaryLine().contains("vencido"));
        assertNull(old.inst.value);
        RaiseTrip gone = RaiseTrip.compute(s, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), t0 + 25L * 3_600_000);
        assertTrue(gone.empty());
    }

    @Test public void boardModelPromotesOriginalOverEstimate() {
        br.os308.shell.FakeMono clk = new br.os308.shell.FakeMono(5_000_000L);
        NwdTripStore s = new NwdTripStore(clk);
        long now = System.currentTimeMillis();
        s.put(NwdTripFrame.fromLog(L33), clk.nowMs());
        s.put(NwdTripFrame.fromLog(L34), clk.nowMs());
        BoardModel m = new BoardModel();
        m.setRaiseStore(s);
        VehicleSnapshot v = new VehicleSnapshot();
        v.source = "obd2";
        v.timestampMs = now;
        v.speedKmh = 0f;
        m.update(now, v);
        // consumo médio A CONFIRMADO (2 amostras) promove; autonomia e distância A PROVÁVEIS (N=1, casadas com o painel) também.
        // O grau segue visível em Item.grade; NÃO VERIFICADO nunca promove.
        assertEquals(BoardModel.Origin.RAISE, m.reading(BoardModel.Metric.AVG).origin);
        assertEquals(10.3, m.reading(BoardModel.Metric.AVG).value, 0.05);
        // autonomia e distância A são PROVÁVEIS (casaram com o painel): promovem, com o grau visível
        assertEquals(BoardModel.Origin.RAISE, m.reading(BoardModel.Metric.RANGE).origin);
        assertEquals(BoardModel.Origin.RAISE, m.reading(BoardModel.Metric.TRIP).origin);
        assertEquals(140.0, m.raise().range.value, 0);
        assertEquals(61.0, m.raise().aKm.value, 0);
    }

    /**
     * Campo 2026-12-07 07:57: Trip A do carro vencida (carro parado, sem quadro novo) e viagem LOCAL persistida (92,1 km,
     * outra identidade) ao vivo pela velocidade OBD → o cartão mostrava 92,1 "Estimado" no lugar dos 68 km do painel.
     * Distância e média de viagem: o original vencido vale mais que a estimativa local (são grandezas diferentes).
     */
    @Test public void staleOriginalTripIsNotReplacedByLocalEstimate() {
        br.os308.shell.FakeMono clk = new br.os308.shell.FakeMono(5_000_000L);
        NwdTripStore s = new NwdTripStore(clk);
        s.put(NwdTripFrame.fromLog(L34), clk.nowMs());
        s.put(NwdTripFrame.fromLog(L34), clk.nowMs());
        BoardModel m = new BoardModel();
        m.setRaiseStore(s);
        assertTrue(m.localTrip().restore("1;92.1;3600000;0;0"));
        clk.advance(120_000);                                   // quadro FD vencido há 2 min
        long now = System.currentTimeMillis();
        for (int i = 0; i < 5; i++, now += 1000) {
            VehicleSnapshot v = new VehicleSnapshot();
            v.source = "obd2_elm327";
            v.timestampMs = now;
            v.speedKmh = 10f;
            m.update(now, v);
        }
        BoardModel.Reading trip = m.reading(BoardModel.Metric.TRIP);
        assertEquals(BoardModel.Origin.RAISE, trip.origin);
        assertEquals(BoardModel.State.STALE, trip.state);
        assertEquals(61.0, trip.value, 0);
    }

    @Test public void storePersistsRealOnly() {
        NwdTripStore s = new NwdTripStore(new br.os308.shell.FakeMono());
        s.put(NwdTripFrame.fromLog(L33), 5000, false);
        s.put(NwdTripFrame.fromLog(L34), 6000, true);   // simulado não é gravado
        s.put(NwdTripFrame.fromLog(L35), 7000, false);
        String saved = s.save();
        assertFalse(saved.contains(",6000,"));
        br.os308.shell.FakeMono clk = new br.os308.shell.FakeMono(1_000_000L);
        NwdTripStore b = new NwdTripStore(clk);
        assertEquals(2, b.restore(saved, 10_000));
        assertTrue(b.latest(0x33).restored);
        assertEquals("hora civil original preservada", 5000, b.latest(0x33).wallMs);
        assertEquals("carimbo mono = mono controlado - (agora civil - gravada)", 1_000_000L - (10_000 - 5000), b.latest(0x33).atMs);
        assertEquals("idade inicial", 5000, b.nowMs() - b.latest(0x33).atMs);
        clk.advance(3000);
        assertEquals("carimbo restaurado nao muda", 995_000L, b.latest(0x33).atMs);
        assertEquals("idade cresce com o mono", 8000, b.nowMs() - b.latest(0x33).atMs);
        assertNull(b.latest(0x34));
        assertEquals(0, new NwdTripStore().restore("x;1,2;51,5,ZZ;51,99999,FD093400610032003D0D", 10_000));   // lixo / futuro
    }

    // ---- leitor

    static final class FakeSource implements NwdTripLog.Source {
        int opens;
        volatile boolean closed;
        @Override public synchronized InputStream open() throws IOException {
            opens++;
            if (opens == 1) throw new IOException("sem logcat");
            String stamp = new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS").format(new java.util.Date());
            String body = stamp + " " + (opens == 2 ? L34 : L35) + "\n";
            return new ByteArrayInputStream(body.getBytes());   // acaba logo: simula o logcat morrer
        }
        @Override public void close() { closed = true; }
    }

    @Test public void loopRestartsWithBackoffAndStopsWithoutLeak() throws Exception {
        int before = Thread.activeCount();
        NwdTripStore s = new NwdTripStore();
        FakeSource src = new FakeSource();
        NwdTripLog.Loop loop = new NwdTripLog.Loop(src, s, false, 5, 20);
        Thread t = new Thread(loop, "t");
        t.start();
        long end = System.currentTimeMillis() + 3000;
        while ((s.latest(0x34) == null || s.latest(0x35) == null) && System.currentTimeMillis() < end) Thread.sleep(10);
        assertNotNull("reiniciou após falha e após EOF", s.latest(0x34));
        assertNotNull(s.latest(0x35));
        assertTrue(src.opens >= 3);
        loop.stop();
        t.join(2000);
        assertFalse("thread encerrada", t.isAlive());
        assertTrue(src.closed);
        assertTrue(Thread.activeCount() <= before);
    }
}
