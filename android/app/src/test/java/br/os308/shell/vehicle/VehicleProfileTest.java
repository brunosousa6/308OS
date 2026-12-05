package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

/** Perfil do veículo: asset real, fallback, validação, fontes/confiança e misturas flex. */
public class VehicleProfileTest {
    static String asset() throws Exception {
        File f = new File("src/main/assets/vehicle/peugeot_308_t71_ec5_flex_br_2015.json");
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test public void assetCarregaComConfiancaEFonte() throws Exception {
        VehicleProfile p = VehicleProfile.parse(asset());
        assertEquals("peugeot_308_t71_ec5_flex_br_2015", p.id());
        assertFalse(p.isFallback());
        assertEquals(1587, p.displacementCc());
        assertEquals("oficial", p.confidence("engine.displacement_cc"));
        assertEquals("oficial", p.confidence("identification.model_year"));
        assertEquals("oficial", p.confidence("engine.power_hp_gasoline"));
        assertEquals("provavel", p.confidence("engine.compression_ratio"));
        assertEquals("provavel", p.confidence("identification.architecture"));
        assertEquals("nao_verificado", p.confidence("speed_density.ve_base"));
        assertEquals(60.0, p.tankL(), 0);
        assertEquals("1.6 (1587 cm³)", p.displacementLabel());
        assertEquals(2, p.modules().size());
        assertEquals("candidata", p.modules().get(1).status);
        // todo fato carrega fonte e confiança válidas (o parse já recusa o contrário)
        assertNotNull(p.fact("engine.bore_mm").source);
    }

    @Test public void fallbackIgualAoAsset() throws Exception {
        VehicleProfile a = VehicleProfile.parse(asset()), f = VehicleProfile.fallback();
        assertTrue(f.isFallback());
        for (String k : new String[] {"engine.displacement_cc", "tank.nominal_l", "fuel.gasoline_a.afr", "fuel.gasoline_a.density_g_per_l",
                "fuel.ethanol.afr", "fuel.ethanol.density_g_per_l", "fuel.preset.gasoline_pct", "fuel.preset.mix_pct",
                "fuel.preset.ethanol_pct", "consumption.idle_speed_max_kmh", "consumption.engine_running_rpm_min",
                "consumption.cutoff_rpm_min", "consumption.cutoff_map_max_kpa", "consumption.cutoff_throttle_max_pct",
                "consumption.cutoff_decel_min_kmh", "speed_density.ve_base", "speed_density.ve_factor_min",
                "speed_density.ve_factor_max", "calibration.min_interval_km", "calibration.min_estimate_coverage",
                "limits.rpm_gauge_max", "limits.coolant_warn_c", "limits.coolant_max_plausible_c", "engine.cylinders"}) {
            assertEquals(k, a.num(k), f.num(k), 0);
        }
        assertEquals(SpeedDensity.VE, a.num("speed_density.ve_base"), 0);
        assertEquals("fallback", f.confidence("engine.displacement_cc"));
    }

    @Test public void padraoSemCarregarEhOFallbackComMil587() {
        assertEquals(1587, VehicleProfile.get().displacementCc());
        assertEquals(1587, BoardFeed.defaultCc());
    }

    @Test public void semDadosPessoais() throws Exception {
        String t = asset().toLowerCase();
        assertFalse(t.contains("8ad"));                                   // prefixo de modelo/VIN
        assertFalse(java.util.regex.Pattern.compile("\\b[A-HJ-NPR-Z0-9]{17}\\b").matcher(asset()).find());   // VIN completo
        assertFalse(t.contains("renavam\":"));
        assertFalse(t.contains("placa\":"));
    }

    @Test public void pidsReaproveitaOQueOObdSchedulerSabe() throws Exception {
        VehicleProfile p = VehicleProfile.parse(asset());
        Set<Integer> never = new HashSet<>(p.pidsWithStatus("nunca_responde"));
        assertEquals(new HashSet<>(Arrays.asList(0x10, 0x2F, 0x42, 0x46)), never);   // STATUS.md, campo 2026-12-01
        for (int pid : never) {
            assertEquals(SignalBank.Level.SLOW, new ObdScheduler().levelOf(pid));   // nível lento, sujeito à regra de 'não suportado'
            assertFalse(ObdScheduler.isProtected(pid));                              // 05/0C/0D nunca saem da consulta
        }
        for (int pid : p.pidsWithStatus("responde")) assertFalse(never.contains(pid));
    }

    @Test public void rejeitaPerfilInvalido() throws Exception {
        String ok = asset();
        String[][] bad = {
                {"308os.vehicle-profile/1", "308os.vehicle-profile/2"},
                {"\"confidence\": \"oficial\"}", "\"confidence\": \"certeza\"}"},
                {"\"value\": 1587", "\"value\": 15"},
                {"\"value\": 60,", "\"value\": null,"},
                {"\"source\": \"documento oficial do veiculo (usuario)\", \"confidence\": \"oficial\"},\n    \"model\"", "\"confidence\": \"oficial\"},\n    \"model\""},
        };
        for (String[] b : bad) {
            assertTrue("precisa conter: " + b[0], ok.contains(b[0]));
            try {
                VehicleProfile.parse(ok.replaceFirst(java.util.regex.Pattern.quote(b[0]), java.util.regex.Matcher.quoteReplacement(b[1])));
                fail("deveria rejeitar: " + b[1]);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
        for (String t : new String[] {"", "[]", "{", "{\"schema\":\"308os.vehicle-profile/1\"}"}) {
            try {
                VehicleProfile.parse(t);
                fail(t);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }

    @Test public void misturaFlexPorMassa() {
        VehicleProfile p = VehicleProfile.fallback();
        assertEquals(14.7, p.fuelAfr(0), 1e-9);
        assertEquals(740, p.fuelDensity(0), 1e-9);
        assertEquals(9.0, p.fuelAfr(100), 1e-9);
        assertEquals(789, p.fuelDensity(100), 1e-9);
        // E30: densidade por volume; AFR ponderado pela fração em MASSA (fração de massa de etanol ~31 %)
        assertEquals(754.7, p.fuelDensity(30), 1e-9);
        double w = 0.3 * 789 / (0.7 * 740 + 0.3 * 789);
        assertEquals((1 - w) * 14.7 + w * 9.0, p.fuelAfr(30), 1e-9);
        assertTrue(p.fuelAfr(30) > 12.8 && p.fuelAfr(30) < 13.1);
        assertTrue(p.fuelAfr(65) < p.fuelAfr(30));
        assertEquals(p.fuelAfr(100), p.fuelAfr(250), 0);       // limitado
        assertEquals(p.fuelAfr(0), p.fuelAfr(-5), 0);
    }
}
