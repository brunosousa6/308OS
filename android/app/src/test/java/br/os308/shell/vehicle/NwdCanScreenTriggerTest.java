package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

import br.os308.shell.FakeMono;

/** C46 item 2: gatilhos que abrem a tela CAN da NWD (tecla 0x20 e aviso 0x3F), só exibição. */
public class NwdCanScreenTriggerTest {
    static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    /** Quadro de campo 18/12/2026 17:16:24.851 (docs/research/C46_NWD_TELA_CAN_SPOTIFY.md). */
    static final String KEY20 = "FD04022026";
    static final String WARN3F = "FD043F80C3";   // 04+3F+80 = C3 (soma íntegra; bits não decodificados)
    static final String FIELD_LINE = "12-18 17:16:24.851  8297  9121 D CAN     : r8-map-id-ed6c29af138c724d--distribution--1------" + KEY20;

    @Test public void quadroExatoDetecta() {
        assertEquals(NwdCanScreenTrigger.Kind.KEY_0X20, NwdCanScreenTrigger.classify("FD04022026"));
        assertEquals(NwdCanScreenTrigger.Kind.KEY_0X20, NwdCanScreenTrigger.classify("fd04022026"));
        assertEquals(NwdCanScreenTrigger.Kind.KEY_0X20, NwdCanScreenTrigger.classify(" FD04022026 "));
    }

    @Test public void tipo02ComOutroDadoNaoDetecta() {
        assertNull("0x14 (volante) sem gatilho", NwdCanScreenTrigger.classify("FD0402141A"));
        assertNull("0x12", NwdCanScreenTrigger.classify("FD04021218"));
        assertNull("0x15", NwdCanScreenTrigger.classify("FD0402151B"));
        assertNull("soltou (00)", NwdCanScreenTrigger.classify("FD04020006"));
        assertNull("0x20 em tipo 0x03", NwdCanScreenTrigger.classify("FD04032027"));
    }

    @Test public void tipo3FDetecta() {
        assertEquals(NwdCanScreenTrigger.Kind.PANEL_WARNING_0X3F, NwdCanScreenTrigger.classify(WARN3F));
    }

    @Test public void truncadoOuChecksumRuimNaoQuebraNemDetecta() {
        assertNull("checksum ruim 0x20", NwdCanScreenTrigger.classify("FD04022027"));
        assertNull("checksum ruim 0x3F", NwdCanScreenTrigger.classify("FD043F80C4"));
        assertNull("truncado", NwdCanScreenTrigger.classify("FD040220"));
        assertNull("truncado 3F", NwdCanScreenTrigger.classify("FD043F"));
        assertNull("len diz 4 mas ha 6 bytes", NwdCanScreenTrigger.classify("FD0402202600"));
        assertNull("sem moldura FD", NwdCanScreenTrigger.classify("0004022026"));
        assertNull("impar", NwdCanScreenTrigger.classify("FD0402202"));
        assertNull("nao hex", NwdCanScreenTrigger.classify("FD0402ZZ26"));
        assertNull("vazio", NwdCanScreenTrigger.classify(""));
        assertNull("null", NwdCanScreenTrigger.classify(null));
        assertNull("minimo curto", NwdCanScreenTrigger.classify("FD"));
    }

    @Test public void hexDaLinhaDeCampo() {
        assertEquals(KEY20, NwdCanScreenTrigger.hexFromLog(FIELD_LINE));
        assertNull(NwdCanScreenTrigger.hexFromLog("12-18 17:16:24.851 D CAN : sem quadro"));
        assertNull(NwdCanScreenTrigger.hexFromLog(null));
        assertNull("marcador sem hex", NwdCanScreenTrigger.hexFromLog("x--distribution--1------"));
    }

    @Test public void horaNoFormato() {
        Calendar c = Calendar.getInstance(UTC);
        c.clear();
        c.set(2026, Calendar.DECEMBER, 18, 17, 16, 24);
        c.set(Calendar.MILLISECOND, 851);
        assertEquals("17:16:24.851", NwdCanScreenTrigger.formatWall(c.getTimeInMillis(), UTC));
        c.set(Calendar.MILLISECOND, 5);
        assertEquals("17:16:24.005", NwdCanScreenTrigger.formatWall(c.getTimeInMillis(), UTC));
    }

    @Test public void textosFixos() {
        assertEquals("Tecla 0x20 — a NWD costuma abrir a tela CAN; provável haste do computador de bordo",
                NwdCanScreenTrigger.text(NwdCanScreenTrigger.Kind.KEY_0X20));
        assertEquals("Aviso do painel (0x3F) — pode abrir a tela CAN",
                NwdCanScreenTrigger.text(NwdCanScreenTrigger.Kind.PANEL_WARNING_0X3F));
    }

    @Test public void listaCurtaContadoresELimite() {
        NwdCanScreenTrigger.Log log = new NwdCanScreenTrigger.Log();
        log.setEnabled(true);
        assertNull("nao e gatilho", log.onHex("FD0402141A", 1L, false));
        assertNull("checksum ruim", log.onHex("FD04022027", 1L, false));
        assertEquals(0, log.recent().size());
        for (int i = 1; i <= 12; i++) {
            assertNotNull(log.onHex(i % 4 == 0 ? WARN3F : KEY20, 1000L * i, false));
        }
        assertEquals(9, log.keyCount());
        assertEquals(3, log.warnCount());
        List<NwdCanScreenTrigger.Event> r = log.recent();
        assertEquals("so os ultimos 10", NwdCanScreenTrigger.KEEP, r.size());
        assertEquals("mais recente primeiro (contador global)", 12, r.get(0).seq);
        assertEquals(3, r.get(9).seq);
        assertEquals(NwdCanScreenTrigger.Kind.PANEL_WARNING_0X3F, r.get(0).kind);
        String l = r.get(0).line(UTC);
        assertTrue(l, l.startsWith("#12 · 00:00:12.000 · Aviso do painel (0x3F)"));
        assertFalse(l.contains("SIMULADO"));
    }

    @Test public void simuladoRotulado() {
        NwdCanScreenTrigger.Log log = new NwdCanScreenTrigger.Log();
        log.setEnabled(true);
        assertTrue(log.onHex(KEY20, 0L, true).line(UTC).endsWith(" · SIMULADO"));
    }

    @Test public void desligadoNaoGuardaNadaELigarDeNovoZera() {
        NwdCanScreenTrigger.Log log = new NwdCanScreenTrigger.Log();
        assertNull("desligado de fabrica", log.onHex(KEY20, 1L, false));
        assertEquals(0, log.recent().size());
        log.setEnabled(true);
        assertNotNull(log.onHex(KEY20, 1L, false));
        long v = log.version();
        log.setEnabled(true);   // 1 Hz da tela: nao mexe
        assertEquals(v, log.version());
        log.setEnabled(false);
        assertEquals(0, log.recent().size());
        assertEquals(0, log.keyCount());
        assertNull(log.onHex(KEY20, 2L, false));
    }

    // ---- leitor: linha real do logcat da tag CAN chega à lista (só com a chave ligada, depois do início da sessão)

    private static final class Idle implements NwdTripLog.Source {
        @Override public InputStream open() throws IOException { throw new IOException("sem logcat"); }
        @Override public void close() { }
    }

    private static long utc(int mo, int d, int h, int mi, int s, int ms) {
        Calendar c = Calendar.getInstance(UTC);
        c.clear();
        c.set(2026, mo - 1, d, h, mi, s);
        c.set(Calendar.MILLISECOND, ms);
        return c.getTimeInMillis();
    }

    @Test public void leitorAlimentaAListaSemMudarOResultadoDaLinha() {
        NwdCanScreenTrigger.Log shared = NwdCanScreenTrigger.Log.shared();
        FakeMono mono = new FakeMono(5_000_000L);
        final long[] wall = {utc(12, 18, 17, 16, 24, 0)};
        NwdTripLog.Loop loop = new NwdTripLog.Loop(new Idle(), new NwdTripStore(mono), false, 5, 20, mono,
                new NwdTripLog.WallClock() { @Override public long nowMs() { return wall[0]; } }, UTC);
        NwdTripLog.Loop.Feed f = loop.begin(mono.nowMs(), wall[0]);
        mono.advance(900);
        wall[0] += 900;
        try {
            shared.setEnabled(false);
            assertEquals(NwdTripLog.Loop.Result.NOT_FRAME, f.onLine(FIELD_LINE, mono.nowMs(), wall[0]));
            assertEquals("chave desligada: nada guardado", 0, shared.recent().size());

            shared.setEnabled(true);
            assertEquals(NwdTripLog.Loop.Result.NOT_FRAME, f.onLine(FIELD_LINE, mono.nowMs(), wall[0]));
            assertEquals(1, shared.recent().size());
            assertEquals(utc(12, 18, 17, 16, 24, 851), shared.recent().get(0).wallMs);
            assertEquals("17:16:24.851", NwdCanScreenTrigger.formatWall(shared.recent().get(0).wallMs, UTC));

            f.onLine(FIELD_LINE.replace("17:16:24.851", "17:10:00.000"), mono.nowMs(), wall[0]);   // backlog antes da sessão
            f.onLine(FIELD_LINE.replace("17:16:24.851", "17:20:00.000"), mono.nowMs(), wall[0]);   // hora futura
            f.onLine(FIELD_LINE.replace(KEY20, "FD0402141A"), mono.nowMs(), wall[0]);   // outra tecla
            f.onLine("D/CAN ( 1): x--distribution--1------" + KEY20, mono.nowMs(), wall[0]);   // sem hora
            assertEquals("backlog, futuro, outra tecla e sem hora nao entram", 1, shared.recent().size());
        } finally {
            shared.setEnabled(false);
        }
    }
}
