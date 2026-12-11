package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Calendar;
import java.util.TimeZone;

import br.os308.shell.FakeMono;

/** Raise 0x7D (velocidade provável): parser, tag Can/CAN do logcat e regras de sessão/hora no leitor, sem tocar o store de viagens. */
public class RaiseSpeedFrameTest {
    static final String OK = "FD087D0324130000BF";   // campo 10/12: 0x1324 = 4900 -> 49,00 km/h
    static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    static final String NEW_FMT = "12-10 18:06:34.940 D/Can     ( 7993): com.nwd.can.setting--DataHandler.java--distribution--443------" + OK;
    static final String OLD_FMT = "12-06 10:54:41.966 D/CAN     ( 7899): SourceFile--distribution--1------FD077D09003D00CA";

    @Test public void quadroValido() {
        RaiseSpeedFrame f = RaiseSpeedFrame.parse(OK);
        assertNotNull(f);
        assertEquals(49.0f, f.kmh, 0.001f);
        assertEquals(OK, f.hex);
        assertEquals(49.0f, RaiseSpeedFrame.parse(OK.toLowerCase()).kmh, 0.001f);
    }

    @Test public void recusados() {
        assertNull("checksum errado", RaiseSpeedFrame.parse("FD087D0324130000BE"));
        assertNull("sub 0x09 (len 8, checksum certo)", RaiseSpeedFrame.parse("FD087D0924130000C5"));
        assertNull("subtipo antigo FD 07 7D 09", RaiseSpeedFrame.parse("FD077D09003D00CA"));
        assertNull("len 7 com sub 03", RaiseSpeedFrame.parse("FD077D03241300BE"));
        assertNull("truncado", RaiseSpeedFrame.parse("FD087D03241300"));
        assertNull("nao hex", RaiseSpeedFrame.parse("FD087D03ZZ130000BF"));
        assertNull(RaiseSpeedFrame.parse(null));
    }

    @Test public void linhaNosDoisFormatosDeTag() {
        assertEquals(49.0f, RaiseSpeedFrame.fromLog(NEW_FMT).kmh, 0.001f);
        String upper = NEW_FMT.replace("D/Can ", "D/CAN ");
        assertEquals(49.0f, RaiseSpeedFrame.fromLog(upper).kmh, 0.001f);
        assertNull("formato antigo FD 07 7D 09 recusado", RaiseSpeedFrame.fromLog(OLD_FMT));
        assertNull(RaiseSpeedFrame.fromLog("12-10 18:06:34.940 D/Can ( 1): sem quadro"));
    }

    @Test public void logcatFiltraCanECanMinusculo() {
        java.util.List<String> cmd = Arrays.asList(NwdTripLog.LogcatSource.CMD);
        assertEquals(true, cmd.contains("CAN:V"));
        assertEquals(true, cmd.contains("Can:V"));
        assertEquals("-s antes dos filtros", cmd.indexOf("-s") + 1, cmd.indexOf("CAN:V"));
    }

    // ---- leitor: sessão/hora no mesmo estilo dos quadros de viagem

    private static long utc(int y, int mo, int d, int h, int mi, int s, int ms) {
        Calendar c = Calendar.getInstance(UTC);
        c.clear();
        c.set(y, mo - 1, d, h, mi, s);
        c.set(Calendar.MILLISECOND, ms);
        return c.getTimeInMillis();
    }

    private static String line(String stamp, String hex) {
        return stamp + " D/Can     ( 7993): com.nwd.can.setting--DataHandler.java--distribution--443------" + hex;
    }

    private static final class Idle implements NwdTripLog.Source {
        @Override public InputStream open() throws IOException { throw new IOException("sem logcat"); }
        @Override public void close() { }
    }

    @Test public void leitorAplicaRegrasDeSessaoEHoraSemTocarOStore() {
        FakeMono mono = new FakeMono(5_000_000L);
        final long[] wall = {utc(2026, 12, 10, 18, 6, 0, 0)};
        NwdTripStore store = new NwdTripStore(mono);
        NwdTripLog.Loop loop = new NwdTripLog.Loop(new Idle(), store, false, 5, 20, mono, new NwdTripLog.WallClock() {
            @Override public long nowMs() { return wall[0]; }
        }, UTC);
        RaiseSpeedHub.get().setMode(SpeedArbiter.Mode.SHADOW);
        RaiseSpeedHub.get().arbiter().reset();
        NwdTripLog.Loop.Feed f = loop.begin(mono.nowMs(), wall[0]);
        mono.advance(200);
        wall[0] += 200;
        assertEquals("backlog antes da sessao", NwdTripLog.Loop.Result.PRE_SESSAO, f.onLine(line("12-10 17:50:00.000", OK), mono.nowMs(), wall[0]));
        mono.advance(800);
        wall[0] += 800;
        assertEquals(NwdTripLog.Loop.Result.SPEED, f.onLine(line("12-10 18:06:01.000", OK), mono.nowMs(), wall[0]));
        assertEquals("repetida", NwdTripLog.Loop.Result.OUT_OF_ORDER, f.onLine(line("12-10 18:06:01.000", OK), mono.nowMs(), wall[0]));
        assertEquals("futuro", NwdTripLog.Loop.Result.FUTURE, f.onLine(line("12-10 18:09:00.000", "FD087D0325130000C0"), mono.nowMs(), wall[0]));
        assertEquals(49.0f, RaiseSpeedHub.get().arbiter().decide(SpeedArbiter.Mode.SHADOW, mono.nowMs(), null, 0, null, 0).can, 0.001f);
        mono.advance(4000);
        wall[0] += 4000;
        assertEquals("sem hora depois do aquecimento", NwdTripLog.Loop.Result.NO_TIME,
                f.onLine("D/Can ( 1): x--distribution--1------" + OK, mono.nowMs(), wall[0]));
        assertEquals(1, loop.speedAccepted());
        assertNull("store de viagens intocado", store.latest(0x33));
        assertNull(store.latest(0x34));
        assertNull(store.latest(0x35));
        RaiseSpeedHub.get().arbiter().reset();
    }
}
