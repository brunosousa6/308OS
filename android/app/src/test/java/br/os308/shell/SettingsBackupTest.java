package br.os308.shell;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;

import org.junit.Test;

import br.os308.shell.core.SettingsBackup;
import br.os308.shell.vehicle.FuelLog;

/** Exportação/importação das configurações: ida e volta, validação de schema/versão/tipos, atomicidade. */
public class SettingsBackupTest {
    private static Map<String, Object> prefs() {
        Map<String, Object> m = new HashMap<>();
        m.put("theme", "night");
        m.put("engine_cc", 1587);
        m.put("effects_light", true);
        m.put("last_ms", 1_700_000_000_123L);
        m.put("eq_gain", 0.5f);
        m.put("addr_home", "Rua \"A\", 1\n2\\3 ção");
        m.put("fuel_log", "linha-que-nao-deve-ir");               // vai estruturado em fuel_log
        m.put("u.p1.theme", "day");
        m.put("conjunto", new java.util.HashSet<String>());       // tipo não suportado: omitido
        m.put("chave com espaço", "x");                           // nome inválido: omitido
        return m;
    }

    private static List<FuelLog.Entry> fuel() {
        List<FuelLog.Entry> l = new ArrayList<>();
        l.add(new FuelLog.Entry(1_700_000_000_000L, 40.5, 1000, true, 6.19, 30, 0.0, 0.0));
        l.add(new FuelLog.Entry(1_700_100_000_000L, 12, 1250.5, false, null, 100, null, null));
        return l;
    }

    @Test public void idaEVolta() {
        String json = SettingsBackup.toJson(prefs(), fuel(), 1_700_200_000_000L, "0.2.0");
        SettingsBackup.Parsed p = SettingsBackup.parse(json);
        assertEquals("night", p.prefs.get("theme"));
        assertEquals(Integer.valueOf(1587), p.prefs.get("engine_cc"));
        assertEquals(Boolean.TRUE, p.prefs.get("effects_light"));
        assertEquals(Long.valueOf(1_700_000_000_123L), p.prefs.get("last_ms"));
        assertEquals(0.5f, (Float) p.prefs.get("eq_gain"), 0f);
        assertEquals("Rua \"A\", 1\n2\\3 ção", p.prefs.get("addr_home"));
        assertEquals("day", p.prefs.get("u.p1.theme"));
        assertFalse(p.prefs.containsKey("fuel_log"));
        assertFalse(p.prefs.containsKey("conjunto"));
        assertFalse(p.prefs.containsKey("chave com espaço"));
        assertEquals(1_700_200_000_000L, p.createdMs);
        assertEquals(2, p.fuelLog.size());
        FuelLog.Entry a = p.fuelLog.get(0), b = p.fuelLog.get(1);
        assertEquals(40.5, a.liters, 0);
        assertEquals(6.19, a.pricePerL, 0);
        assertEquals(0.0, a.meterFuelL, 0);
        assertNull(b.pricePerL);                                   // ausente continua ausente
        assertNull(b.meterFuelL);
        assertFalse(b.full);
        assertEquals(100, b.ethanolPct);
        assertTrue(json.contains("\"contains_personal_data\": true"));
    }

    @Test public void backupTruncadoCaiParaOAnterior() throws Exception {
        String json = SettingsBackup.toJson(prefs(), fuel(), 1L, "x");
        java.io.File ruim = java.io.File.createTempFile("os308", ".json"), bom = java.io.File.createTempFile("os308", ".json");
        try {
            java.nio.file.Files.write(ruim.toPath(), json.substring(0, json.length() / 2).getBytes("UTF-8"));
            java.nio.file.Files.write(bom.toPath(), json.getBytes("UTF-8"));
            assertEquals(bom, SettingsBackup.firstValid(java.util.Arrays.asList(ruim, bom)));
            try {
                SettingsBackup.firstValid(java.util.Arrays.asList(ruim));
                fail("só há backup ruim");
            } catch (IllegalArgumentException esperado) { /* nada é importado */ }
        } finally {
            ruim.delete();
            bom.delete();
        }
    }

    @Test public void arquivoVazioDeConfiguracoes() {
        SettingsBackup.Parsed p = SettingsBackup.parse(SettingsBackup.toJson(new HashMap<String, Object>(), new ArrayList<FuelLog.Entry>(), 1L, null));
        assertTrue(p.prefs.isEmpty());
        assertTrue(p.fuelLog.isEmpty());
    }

    private static void rejects(String json, String partOfMessage) {
        try {
            SettingsBackup.parse(json);
            fail("deveria rejeitar: " + json);
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(partOfMessage));
        }
    }

    @Test public void rejeitaSchemaVersaoETipos() {
        String ok = SettingsBackup.toJson(prefs(), fuel(), 1L, "x");
        rejects("não json", "JSON");
        rejects("[]", "formato");
        rejects(ok.replace("308os.settings-backup/1", "outro/1"), "não é um backup");
        rejects(ok.replace("308os.settings-backup/1", "308os.settings-backup/2"), "versão");
        rejects("{\"schema\":\"308os.settings-backup/1\"}", "prefs");
        rejects("{\"schema\":\"308os.settings-backup/1\",\"prefs\":{\"a b\":{\"t\":\"s\",\"v\":\"x\"}}}", "chave");
        rejects("{\"schema\":\"308os.settings-backup/1\",\"prefs\":{\"k\":{\"t\":\"i\",\"v\":\"texto\"}}}", "tipo");
        rejects("{\"schema\":\"308os.settings-backup/1\",\"prefs\":{\"k\":{\"t\":\"i\",\"v\":99999999999}}}", "tipo");
        rejects("{\"schema\":\"308os.settings-backup/1\",\"prefs\":{\"k\":{\"t\":\"z\",\"v\":1}}}", "tipo");
        rejects("{\"schema\":\"308os.settings-backup/1\",\"prefs\":{\"k\":\"x\"}}", "valor");
        rejects("{\"schema\":\"308os.settings-backup/1\",\"prefs\":{},\"fuel_log\":[{\"at_ms\":1}]}", "incompleto");
        rejects("{\"schema\":\"308os.settings-backup/1\",\"prefs\":{},\"fuel_log\":[{\"at_ms\":1,\"liters\":0,\"odometer_km\":10,"
                + "\"full\":true,\"price_per_l\":null,\"ethanol_pct\":30,\"meter_fuel_l\":null,\"meter_km\":null}]}", "rejeitado");
        rejects("{\"schema\":\"308os.settings-backup/1\",\"prefs\":{},\"fuel_log\":\"x\"}", "fuel_log");
    }
}
