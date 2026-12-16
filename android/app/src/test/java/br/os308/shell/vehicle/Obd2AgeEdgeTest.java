package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Field;
import java.util.List;

import org.junit.After;
import org.junit.Test;

import br.os308.shell.diagnostics.BlackBoxEvent;
import br.os308.shell.diagnostics.DiagnosticsHub;

/** T10 gap 3: OBD_AGE so na borda vivo -> morto; nunca a partir de "sem dados" (lastDataAt == NEVER). */
public class Obd2AgeEdgeTest {

    @After public void tearDown() { DiagnosticsHub.shutdown(); }

    static final class NullTransport extends ElmTransport {
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "teste"; }
        @Override public void open() { }
        @Override public void close() { }
        @Override protected void writeRaw(byte[] data) { }
        @Override protected byte[] readRaw(long timeoutMs) { return new byte[0]; }
    }

    static final class Clk implements MonoClock {
        long now;
        @Override public long nowMs() { return now; }
    }

    private static void setLastDataAt(Obd2VehicleProvider p, long at) throws Exception {
        Field f = Obd2VehicleProvider.class.getDeclaredField("lastDataAt");
        f.setAccessible(true);
        f.setLong(p, at);
    }

    private static int countObdAge(DiagnosticsHub h) {
        DiagnosticsHub.shutdown();
        List<BlackBoxEvent> all = h.ring().snapshot(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2);
        int n = 0;
        for (BlackBoxEvent e : all) if ("OBD_AGE".equals(e.type)) n++;
        return n;
    }

    @Test public void semDados_nuncaDisparaObdAge() {
        DiagnosticsHub h = DiagnosticsHub.create();
        Clk clk = new Clk();
        Obd2VehicleProvider p = new Obd2VehicleProvider(new NullTransport(), 2000, 2, clk);
        clk.now = 0;      p.build(1);
        clk.now = 60_000; p.build(2);
        clk.now = 600_000; p.build(3);
        assertEquals(0, countObdAge(h));
    }

    @Test public void bordaVivoParaMorto_disparaUmaVez_rearmaComNovoDado() throws Exception {
        DiagnosticsHub h = DiagnosticsHub.create();
        Clk clk = new Clk();
        Obd2VehicleProvider p = new Obd2VehicleProvider(new NullTransport(), 2000, 2, clk);
        long win = ObdScheduler.ALIVE_WINDOW_MS;
        setLastDataAt(p, 1_000);
        clk.now = 1_000 + 1;      p.build(1);      // vivo
        clk.now = 1_000 + win + 1; p.build(2);     // borda vivo -> morto
        clk.now = 1_000 + win + 5000; p.build(3);  // continua morto: nao repete
        setLastDataAt(p, clk.now);                  // dado novo: rearma
        clk.now += 1;             p.build(4);      // vivo
        clk.now += win + 1;       p.build(5);      // nova borda
        assertEquals(2, countObdAge(h));
    }
}
