package br.os308.shell.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class RomFeaturesTest {
    private static RomFeatures p(String s) { return RomFeatures.parse(s.getBytes(StandardCharsets.UTF_8)); }

    private static String doc(String features) {
        return "{\"schema\":1,\"rom\":\"7.1-0.5-integrado\",\"features\":{" + features + "}}";
    }

    @Test public void semArquivoUsaPadroes() {
        RomFeatures f = RomFeatures.parse(null);
        assertEquals(RomFeatures.Origin.DEFAULTS_NO_FILE, f.origin);
        for (RomFeatures.Feature x : RomFeatures.Feature.values()) assertEquals(x.defaultValue(), f.value(x));
        assertNull(f.mismatch("qualquer"));
    }

    @Test public void desligaSoOQueOArquivoPede() {
        RomFeatures f = p(doc("\"raise_mode\":\"off\""));
        assertEquals(RomFeatures.Origin.ROM_FILE, f.origin);
        assertFalse(f.enabled(RomFeatures.Feature.RAISE_MODE));
        assertTrue(f.enabled(RomFeatures.Feature.OBD_PIPELINE));
        assertTrue(f.notes.isEmpty());
    }

    @Test public void valorDesconhecidoDesliga() {
        for (String v : new String[]{"\"full\"", "true", "1", "null", "\"OBSERVE\"", "{}"}) {
            RomFeatures f = p(doc("\"raise_mode\":" + v));
            assertFalse(v, f.enabled(RomFeatures.Feature.RAISE_MODE));
            assertEquals(v, 1, f.notes.size());
        }
    }

    @Test public void recursoTravadoNuncaLiga() {
        for (RomFeatures.Locked l : RomFeatures.Locked.values()) {
            RomFeatures f = p(doc("\"" + l.key + "\":\"on\""));
            assertEquals(1, f.notes.size());
            assertTrue(f.notes.get(0).contains("RECUSADO"));
            assertTrue(f.text().contains(l.key + ": desligado"));
            assertTrue(p(doc("\"" + l.key + "\":\"off\"")).notes.isEmpty());
        }
    }

    @Test public void invalidosCaemNosPadroesSemLancar() {
        String[] ruins = {"", "{", "[]", "null", "{\"schema\":2,\"rom\":\"7.1-0.5\",\"features\":{}}",
                "{\"schema\":\"1\",\"rom\":\"7.1-0.5\",\"features\":{}}", "{\"schema\":1,\"rom\":\"x\",\"features\":{}}",
                "{\"schema\":1,\"rom\":\"7.1-0.5\"}", "{\"schema\":1,\"rom\":\"7.1-0.5\",\"features\":[]}", "\u0000\u0001"};
        for (String s : ruins) {
            RomFeatures f = p(s);
            assertEquals(s, RomFeatures.Origin.DEFAULTS_INVALID, f.origin);
            assertFalse(f.notes.isEmpty());
        }
        assertEquals(RomFeatures.Origin.DEFAULTS_INVALID, RomFeatures.parse(new byte[RomFeatures.MAX_BYTES + 1]).origin);
    }

    @Test public void chaveDesconhecidaENomeSanitizado() {
        RomFeatures f = p(doc("\"a b\\n<x>\":\"on\""));
        assertEquals(1, f.notes.size());
        assertFalse(f.notes.get(0).contains("\n"));
        assertFalse(f.notes.get(0).contains("<"));
    }

    @Test public void divergenciaDoRotulo() {
        RomFeatures f = p(doc(""));
        assertNull(f.mismatch("7.1-0.5-integrado"));
        assertNotNull(f.mismatch("7.1-0.4-minimo"));
        assertNotNull(f.mismatch(null));
    }

    /** O arquivo que vai na imagem: válido, sem avisos, e com todas as chaves travadas explicitamente desligadas. */
    @Test public void arquivoDaRom05() throws Exception {
        File file = null;
        for (String base : new String[]{"../../", "../", ""}) {
            File c = new File(base + "rom/overlay/308os_rom_features.json");
            if (c.isFile()) { file = c; break; }
        }
        assertNotNull("rom/overlay/308os_rom_features.json não encontrado", file);
        byte[] raw = Files.readAllBytes(file.toPath());
        RomFeatures f = RomFeatures.parse(raw);
        assertEquals(RomFeatures.Origin.ROM_FILE, f.origin);
        assertTrue(f.notes.toString(), f.notes.isEmpty());
        assertNull(f.mismatch("7.1-0.5-integrado"));
        String s = new String(raw, StandardCharsets.UTF_8);
        for (RomFeatures.Feature x : RomFeatures.Feature.values()) {
            if (x.since06) continue;
            assertTrue(x.key, s.contains("\"" + x.key + "\""));
        }
        for (RomFeatures.Locked x : RomFeatures.Locked.values()) assertTrue(x.key, s.contains("\"" + x.key + "\": \"off\""));
        assertEquals("sem a chave, a consulta Raise fica desligada", "off", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY));
    }

    /** ROM 0.6: arquivo válido, todas as chaves presentes, travadas e consulta Raise desligadas. */
    @Test public void arquivoDaRom06() throws Exception {
        File file = null;
        for (String base : new String[]{"../../", "../", ""}) {
            File c = new File(base + "rom/overlay06/308os_rom_features.json");
            if (c.isFile()) { file = c; break; }
        }
        assertNotNull("rom/overlay06/308os_rom_features.json não encontrado", file);
        byte[] raw = Files.readAllBytes(file.toPath());
        RomFeatures f = RomFeatures.parse(raw);
        assertEquals(RomFeatures.Origin.ROM_FILE, f.origin);
        assertTrue(f.notes.toString(), f.notes.isEmpty());
        assertNull(f.mismatch("7.1-0.6-integrado"));
        String s = new String(raw, StandardCharsets.UTF_8);
        for (RomFeatures.Feature x : RomFeatures.Feature.values()) {
            if (x == RomFeatures.Feature.RAISE_TRIP_QUERY_REAL) continue;
            assertTrue(x.key, s.contains("\"" + x.key + "\""));
        }
        for (RomFeatures.Locked x : RomFeatures.Locked.values()) assertTrue(x.key, s.contains("\"" + x.key + "\": \"off\""));
        assertFalse(f.enabled(RomFeatures.Feature.RAISE_TRIP_QUERY));
        assertFalse(f.enabled(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
    }

    /** Overlay nativeexp libera a consulta real de trip (C-01); o consentimento local (padrão OFF) continua exigido pelo RealModeGate. */
    @Test public void overlayNativeExpLiberaConsultaRealDeTrip() throws Exception {
        File file = null;
        for (String base : new String[]{"../../", "../", ""}) {
            File candidate = new File(base + "rom/overlay09/nativeexp/308os_rom_features.json");
            if (candidate.isFile()) { file = candidate; break; }
        }
        assertNotNull("overlay nativeexp não encontrado", file);
        RomFeatures f = RomFeatures.parse(Files.readAllBytes(file.toPath()));
        assertEquals(RomFeatures.Origin.ROM_FILE, f.origin);
        assertEquals(RomFeatures.NATIVEEXP_ROM, f.rom);
        assertEquals("on", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
        assertEquals("pilot", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY));
    }

    /** ROM 1.0.0 (rom/overlay100/native) mantém a consulta real de trip; rótulo desconhecido continua recusado. */
    @Test public void overlay100MantemConsultaRealDeTripERotuloDesconhecidoRecusa() throws Exception {
        File file = null;
        for (String base : new String[]{"../../", "../", ""}) {
            File candidate = new File(base + "rom/overlay100/native/308os_rom_features.json");
            if (candidate.isFile()) { file = candidate; break; }
        }
        assertNotNull("overlay100 não encontrado", file);
        RomFeatures f = RomFeatures.parse(Files.readAllBytes(file.toPath()));
        assertEquals(RomFeatures.NATIVE100_ROM, f.rom);
        assertEquals("on", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
        RomFeatures other = RomFeatures.parse(("{\"schema\":1,\"rom\":\"7.1-0.8-integrado\",\"features\":{\"raise_trip_query_real\":\"on\"}}")
                .getBytes(StandardCharsets.UTF_8));
        assertFalse(other.enabled(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
    }

    @Test public void consultaRaiseSoAceitaOffOuPiloto() {
        RomFeatures on = RomFeatures.parse(("{\"schema\":1,\"rom\":\"7.1-0.6-integrado\",\"features\":{\"raise_trip_query\":\"pilot\"}}")
                .getBytes(StandardCharsets.UTF_8));
        assertEquals("pilot", on.value(RomFeatures.Feature.RAISE_TRIP_QUERY));
        assertTrue(on.enabled(RomFeatures.Feature.RAISE_TRIP_QUERY));
        RomFeatures odd = RomFeatures.parse(("{\"schema\":1,\"rom\":\"7.1-0.6-integrado\",\"features\":{\"raise_trip_query\":\"on\"}}")
                .getBytes(StandardCharsets.UTF_8));
        assertEquals("valor desconhecido desliga", "off", odd.value(RomFeatures.Feature.RAISE_TRIP_QUERY));
    }
}
