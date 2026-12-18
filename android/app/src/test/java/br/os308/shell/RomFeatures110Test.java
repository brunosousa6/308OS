package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.RomFeatures;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * ROM 1.1.0 (7.1-1.1.0-conectada): o rótulo novo é reconhecido como native-GOC de ponta a ponta (C25). É isso que mantém a consulta
 * real de Trip viva na ROM nova: o {@code RealModeGate} e o {@code TripQueryConsent} consomem exatamente estas três condições —
 * {@code isNativeGocRom}, {@code enabled(RAISE_TRIP_QUERY_REAL)} e {@code mismatch(propRom) == null}.
 */
public class RomFeatures110Test {
    private static final String ROM_110 = "7.1-1.1.0-conectada";

    private static RomFeatures doc(String rom, String features) {
        return RomFeatures.parse(("{\"schema\":1,\"rom\":\"" + rom + "\",\"features\":{" + features + "}}")
                .getBytes(StandardCharsets.UTF_8));
    }

    @Test public void rotuloDa110EReconhecidoComoNativeGoc() {
        assertEquals(ROM_110, RomFeatures.NATIVE110_ROM);
        assertTrue(RomFeatures.isNativeGocRom(ROM_110));
        assertTrue(RomFeatures.isNativeGocRom(RomFeatures.NATIVEEXP_ROM));
        assertTrue(RomFeatures.isNativeGocRom(RomFeatures.NATIVE100_ROM));
        assertFalse(RomFeatures.isNativeGocRom("7.1-1.1.0-native"));
        assertFalse(RomFeatures.isNativeGocRom("7.1-1.2.0-conectada"));
        assertFalse(RomFeatures.isNativeGocRom("7.1-0.9-compat"));
        assertFalse(RomFeatures.isNativeGocRom(null));
    }

    /** Com o rótulo 1.1 no arquivo, a consulta real de trip é aceita sem avisos e o arquivo fica coerente com ro.308os.rom. */
    @Test public void consultaRealLiberadaNa110SemAvisos() {
        RomFeatures f = doc(ROM_110, "\"raise_trip_query_real\":\"on\",\"raise_trip_query\":\"pilot\"");
        assertEquals(RomFeatures.Origin.ROM_FILE, f.origin);
        assertEquals(ROM_110, f.rom);
        assertTrue(f.notes.isEmpty());
        assertEquals("on", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
        assertTrue(f.enabled(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
        assertEquals("pilot", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY));
        assertNull(f.mismatch(ROM_110));
        assertNotNull(f.mismatch("7.1-1.0.0-native"));
        assertNotNull(f.mismatch(null));
    }

    /** Fora das ROMs nativas (inclusive rótulos parecidos com o da 1.1), a consulta real continua recusada, com aviso. */
    @Test public void consultaRealForaDasRomsNativasContinuaRecusada() {
        for (String other : new String[]{"7.1-1.1.0-native", "7.1-1.2.0-conectada", "7.1-1.1-conectada"}) {
            RomFeatures f = doc(other, "\"raise_trip_query_real\":\"on\"");
            assertEquals(other, RomFeatures.Origin.ROM_FILE, f.origin);
            assertEquals(other, "off", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
            assertFalse(other, f.enabled(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
            assertEquals(other, 1, f.notes.size());
        }
    }

    /** O arquivo de flags que vai na imagem 1.1: válido, rótulo 1.1, consulta real liberada, chaves travadas e sem avisos. */
    @Test public void overlay110DaImagemEValido() throws Exception {
        File file = null;
        for (String base : new String[]{"../../", "../", ""}) {
            File candidate = new File(base + "rom/overlay110/conectada/308os_rom_features.json");
            if (candidate.isFile()) { file = candidate; break; }
        }
        assertNotNull("rom/overlay110/conectada/308os_rom_features.json não encontrado", file);
        byte[] raw = Files.readAllBytes(file.toPath());
        RomFeatures f = RomFeatures.parse(raw);
        assertEquals(RomFeatures.Origin.ROM_FILE, f.origin);
        assertTrue(f.notes.toString(), f.notes.isEmpty());
        assertEquals(RomFeatures.NATIVE110_ROM, f.rom);
        assertEquals("on", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL));
        assertEquals("pilot", f.value(RomFeatures.Feature.RAISE_TRIP_QUERY));
        assertNull(f.mismatch(ROM_110));
        String s = new String(raw, StandardCharsets.UTF_8);
        for (RomFeatures.Locked l : RomFeatures.Locked.values()) assertTrue(l.key, s.contains("\"" + l.key + "\": \"off\""));
    }
}
