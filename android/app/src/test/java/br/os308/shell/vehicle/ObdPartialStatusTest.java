package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * K02: NO DATA de PID fora do mapa do carro não é falha. FIXTURE SINTÉTICA: parte da transcrição simulada
 * {@code happy_path.txt} e o mapa é injetado (o replay não faz a descoberta); nada veio de hardware.
 */
public class ObdPartialStatusTest {
    private static String happyPath() {
        File d = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File f = new File(d, "simulation/obd/happy_path.txt");
            if (f.isFile()) {
                try {
                    return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
                } catch (IOException e) {
                    throw new AssertionError(e);
                }
            }
        }
        throw new AssertionError("simulation/obd/happy_path.txt nao encontrado");
    }

    /** Troca o bloco inteiro de um comando da transcrição. */
    private static String with(String text, String cmd, String reply) {
        String out = text.replaceAll("(?m)^@ " + cmd + "\\n(?:(?!@ ).*\\n?)*", "@ " + cmd + "\n" + reply + "\n");
        if (out.equals(text)) throw new AssertionError("comando ausente na transcricao: " + cmd);
        return out;
    }

    /** Uma passada para conectar (que limpa o mapa), injeta o mapa e devolve o resultado da passada seguinte. */
    private static Obd2VehicleProvider.ObdInfo pass(String text, boolean withMap) {
        Obd2VehicleProvider p = new Obd2VehicleProvider(new ReplayTransport(text), 500, 2);
        p.snapshot(1_000_000L);
        if (withMap) {   // anuncia 04 05 0C 0D 0F 11 42 46; NÃO anuncia 10 nem 2F
            p.bitmaps.put(0x00, "4100181A8001");
            p.bitmaps.put(0x20, "412000000001");
            p.bitmaps.put(0x40, "414044000000");
        }
        p.snapshot(1_010_000L);
        return p.lastInfo();
    }

    @Test public void foraDoMapaComNoDataFicaOk() {
        Obd2VehicleProvider.ObdInfo i = pass(with(with(happyPath(), "0110", "NO DATA"), "012F", "NO DATA"), true);
        assertEquals("ok", i.status);
        assertFalse(i.pidsFailed.containsKey("0110"));
        assertFalse(i.pidsFailed.containsKey("012F"));
        assertFalse(i.pidsOk.contains("0110"));
    }

    @Test public void anunciadoComNoDataFicaPartial() {
        Obd2VehicleProvider.ObdInfo i = pass(with(happyPath(), "010C", "NO DATA"), true);
        assertEquals("partial", i.status);
        assertEquals("NO DATA", i.pidsFailed.get("010C"));
    }

    @Test public void tempoEsgotadoContaMesmoForaDoMapa() {
        Obd2VehicleProvider.ObdInfo i = pass(with(happyPath(), "0110", "[NORESPONSE]"), true);
        assertEquals("partial", i.status);
        assertEquals("TIMEOUT", i.pidsFailed.get("0110"));
    }

    @Test public void semMapaContinuaComoAntes() {
        Obd2VehicleProvider.ObdInfo i = pass(with(happyPath(), "0110", "NO DATA"), false);
        assertEquals("partial", i.status);
        assertEquals("NO DATA", i.pidsFailed.get("0110"));
    }
}
