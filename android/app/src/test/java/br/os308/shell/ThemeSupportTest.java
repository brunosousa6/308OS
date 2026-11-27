package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

import br.os308.shell.core.BrandPack;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.ThemeStore;
import br.os308.shell.vehicle.HeroMetrics;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.CarHero;

/** Apoio do redesenho: arquivos do tema, métricas do hero, estado das portas (callout) e decodificação da marca. */
public class ThemeSupportTest {

    @Test
    public void exportImportViaArquivoUtf8() throws Exception {
        File dir = Files.createTempDirectory("os308theme").toFile();
        try {
            ThemeSpec t = ThemeSpec.defaults();
            t.texts.put("home_title", "Meu \"308\" ação");
            File f = new File(new File(dir, "sub"), ThemeStore.FILE);        // cria o diretório que não existe
            ThemeStore.writeUtf8(f, t.toJson());
            assertTrue(f.isFile());
            assertFalse(new File(f.getPath() + ".tmp").exists());           // sem sobra do arquivo temporário
            ThemeSpec back = ThemeSpec.parse(ThemeStore.readUtf8(f));
            assertEquals("Meu \"308\" ação", back.text("home_title"));
            assertEquals(t.toJson(), back.toJson());
            ThemeStore.writeUtf8(f, ThemeSpec.preset("Verde").toJson());      // sobrescreve
            assertEquals(ThemeSpec.preset("Verde").night.get("accent"), ThemeSpec.parse(ThemeStore.readUtf8(f)).night.get("accent"));
        } finally {
            deleteTree(dir);
        }
    }

    @Test
    public void arquivoQueNaoEhTemaEhRejeitado() {
        assertTrue(ThemeStore.isRejected(ThemeSpec.parse("lixo")));
        assertTrue(ThemeStore.isRejected(ThemeSpec.parse("{\"schema\":\"outro\"}")));
        assertTrue(ThemeStore.isRejected(ThemeSpec.parse("[]")));
        assertFalse(ThemeStore.isRejected(ThemeSpec.parse("{\"schema\":\"308os.theme/1\",\"colors\":{\"accent\":\"nope\"}}")));   // tema com campo ruim ainda vale
    }

    @Test
    public void metricasDoHeroUsamTracoParaAusente() {
        VehicleSnapshot s = new VehicleSnapshot();
        for (String id : ThemeSpec.METRICS) assertEquals(id, "—", HeroMetrics.value(id, s));
        assertEquals("—", HeroMetrics.value("speed", null));
        s.speedKmh = 0f;                                                        // zero é dado válido
        s.rangeKm = 524.4f;
        s.fuelLevelPct = 61.6f;
        s.avgConsumptionL100 = 6.86f;
        s.coolantTempC = 72f;
        assertEquals("0", HeroMetrics.value("speed", s));
        assertEquals("524", HeroMetrics.value("range", s));
        assertEquals("62", HeroMetrics.value("fuel", s));
        assertEquals("14,6", HeroMetrics.value("consumption_avg", s));   // km/L = 100 / 6,86 L/100 (conversão única)
        assertEquals("72", HeroMetrics.value("coolant", s));
        for (String id : ThemeSpec.METRICS) assertFalse(id, HeroMetrics.label(id).equals(id));   // todo id do tema tem rótulo
        assertEquals("km/h", HeroMetrics.unit("speed"));
    }

    @Test
    public void calloutDaPortaEEstadoDesconhecido() {
        boolean[] f = new boolean[2];
        VehicleSnapshot.Doors d = new VehicleSnapshot().doors;                   // tudo null: desconhecido
        assertEquals(-1, CarHero.firstOpen(d, f));
        assertFalse(f[0]);
        assertEquals("Portas: sem dados", CarHero.calloutText(-1, f[0], f[1]));  // nunca "fechadas" sem dado
        d.frontLeft = false;
        d.trunk = false;
        assertEquals(-1, CarHero.firstOpen(d, f));
        assertTrue(f[0]);
        assertNull(CarHero.calloutText(-1, f[0], f[1]));                         // conhecido e fechado: sem callout
        d.frontLeft = true;
        assertEquals(0, CarHero.firstOpen(d, f));
        assertEquals("Porta do motorista aberta", CarHero.calloutText(0, f[0], f[1]));
        d.trunk = true;                                                          // duas abertas: prioridade do motorista e "+"
        assertEquals(0, CarHero.firstOpen(d, f));
        assertTrue(f[1]);
        assertEquals("Porta do motorista aberta +", CarHero.calloutText(0, f[0], f[1]));
        d.frontLeft = false;
        assertEquals(4, CarHero.firstOpen(d, f));
        assertEquals("Porta-malas aberto", CarHero.calloutText(4, f[0], f[1]));
    }

    @Test
    public void tamanhoDeDecodificacaoNuncaFicaAbaixoDoAlvo() {
        assertEquals(1, BrandPack.sampleSize(820, 444, 640, 360));
        assertEquals(1, BrandPack.sampleSize(935, 488, 640, 360));
        assertEquals(2, BrandPack.sampleSize(1640, 900, 640, 360));
        assertEquals(4, BrandPack.sampleSize(4000, 2250, 640, 360));
        assertEquals(1, BrandPack.sampleSize(100, 100, 640, 360));               // menor que o alvo: não reduz
        for (int w : new int[] {300, 820, 1333, 5000}) {
            int s = BrandPack.sampleSize(w, w / 2, 640, 360);
            assertTrue(w + "", s == 1 || (w / s >= 640 && w / 2 / s >= 360));
        }
        assertEquals(Arrays.asList("motorista", "passageiro", "traseira_esq", "traseira_dir", "porta_malas", "capo"), Arrays.asList(BrandPack.DOOR_FILES));
        assertEquals(ThemeSpec.DOORS.length, BrandPack.DOOR_FILES.length);
    }

    private static void deleteTree(File f) {
        File[] c = f.listFiles();
        if (c != null) for (File x : c) deleteTree(x);
        f.delete();
    }
}
