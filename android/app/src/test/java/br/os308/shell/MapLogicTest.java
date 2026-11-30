package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import br.os308.shell.map.MapRegions;
import br.os308.shell.map.MapRegions.Region;
import br.os308.shell.map.PositionTracker;

/** Posição (sem fix => Curitiba + aviso) e escolha/varredura de mapas por região: lógica pura. */
public class MapLogicTest {
    private static final long T0 = 5_000_000L;

    @Test public void noFixFallsBackToCuritibaWithWarning() {
        PositionTracker p = new PositionTracker();
        assertEquals(PositionTracker.State.NO_FIX, p.state(T0));
        assertFalse(p.hasFix(T0));
        assertEquals(PositionTracker.DEFAULT_LAT, p.lat(), 0);
        assertEquals(PositionTracker.DEFAULT_LON, p.lon(), 0);
        assertTrue(p.warning(T0), p.warning(T0).startsWith("Sem posição"));
        // Curitiba de fato: ~ -25,43 / -49,27
        assertEquals(-25.43, p.lat(), 0.05);
        assertEquals(-49.27, p.lon(), 0.05);
    }

    @Test public void fixIsCurrentThenStale() {
        PositionTracker p = new PositionTracker();
        assertTrue(p.onFix(-25.5, -49.3, 8f, T0));
        assertEquals(PositionTracker.State.OK, p.state(T0 + 1000));
        assertEquals("", p.warning(T0 + 1000));
        assertEquals(-25.5, p.lat(), 0);
        assertEquals(PositionTracker.State.OK, p.state(T0 + PositionTracker.STALE_MS));
        assertEquals(PositionTracker.State.STALE, p.state(T0 + PositionTracker.STALE_MS + 1));
        assertEquals(-25.5, p.lat(), 0);                       // continua centralizando no último ponto conhecido
        assertTrue(p.warning(T0 + 20_000), p.warning(T0 + 20_000).contains("desatualizada"));
        p.clear();
        assertEquals(PositionTracker.State.NO_FIX, p.state(T0 + 20_000));
        assertEquals(PositionTracker.DEFAULT_LAT, p.lat(), 0);
    }

    @Test public void invalidCoordinatesAreRejected() {
        PositionTracker p = new PositionTracker();
        assertFalse(p.onFix(Double.NaN, -49, 1f, T0));
        assertFalse(p.onFix(-25, Double.POSITIVE_INFINITY, 1f, T0));
        assertFalse(p.onFix(91, 0, 1f, T0));
        assertFalse(p.onFix(0, 181, 1f, T0));
        assertFalse(p.onFix(0, 0, 1f, T0));
        assertEquals(PositionTracker.State.NO_FIX, p.state(T0));
        assertTrue(PositionTracker.validCoordinates(-25.4, -49.2));
    }

    private static Region reg(String name, double minLat, double minLon, double maxLat, double maxLon) {
        return new Region(name, "/m/" + name + ".map", 1000, minLat, minLon, maxLat, maxLon);
    }

    @Test public void pickSmallestRegionCoveringPosition() {
        Region sul = reg("sul", -34, -58, -22, -47);
        Region parana = reg("parana", -26.8, -54.7, -22.5, -48);
        Region sudeste = reg("sudeste", -25, -53, -14, -39);
        List<Region> all = Arrays.asList(sul, parana, sudeste);
        double lat = PositionTracker.DEFAULT_LAT, lon = PositionTracker.DEFAULT_LON;
        assertSame(parana, MapRegions.pick(all, lat, lon, null));
        assertSame(sul, MapRegions.pick(Arrays.asList(sul, sudeste), lat, lon, null));
    }

    @Test public void noRegionCoversPositionGivesNullNotAWrongMap() {
        Region monaco = reg("monaco", 43.7, 7.4, 43.76, 7.45);
        assertNull(MapRegions.pick(Arrays.asList(monaco), PositionTracker.DEFAULT_LAT, PositionTracker.DEFAULT_LON, null));
        assertNull(MapRegions.pick(new ArrayList<Region>(), -25, -49, null));
        assertNull(MapRegions.pick(null, -25, -49, null));
    }

    @Test public void userChoiceOverridesAutomaticPick() {
        Region sul = reg("sul", -34, -58, -22, -47);
        Region parana = reg("parana", -26.8, -54.7, -22.5, -48);
        assertSame(sul, MapRegions.pick(Arrays.asList(sul, parana), -25.4, -49.2, sul.path));
        assertSame(parana, MapRegions.pick(Arrays.asList(sul, parana), -25.4, -49.2, "/nao/existe.map"));   // escolha inexistente: automático
    }

    @Test public void scanFindsOnlyNonEmptyMapFiles() throws Exception {
        File d = Files.createTempDirectory("maps_a10").toFile();
        File d2 = Files.createTempDirectory("maps_a10b").toFile();
        try {
            write(new File(d, "sul.map"), 10);
            write(new File(d, "PARANA.MAP"), 5);
            write(new File(d, "vazio.map"), 0);
            write(new File(d, "leia-me.txt"), 3);
            new File(d, "subpasta.map").mkdir();
            write(new File(d2, "sudeste.map"), 7);
            List<File> found = MapRegions.scan(Arrays.asList(d, new File(d, "nao-existe"), null, d2, d));   // d repetida
            assertEquals(3, found.size());
            assertEquals("PARANA.MAP", found.get(0).getName());
            assertEquals("sul.map", found.get(1).getName());
            assertEquals("sudeste.map", found.get(2).getName());
            assertEquals("sul", MapRegions.nameOf(found.get(1)));
        } finally {
            for (File dd : new File[] {d, d2}) {
                File[] fs = dd.listFiles();
                if (fs != null) for (File f : fs) f.delete();
                dd.delete();
            }
        }
    }

    private static void write(File f, int n) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(new byte[n]); }
    }

    @Test public void sizeText() {
        assertEquals("387 MB", MapRegions.sizeText(387L * 1024 * 1024));
        assertEquals("1,5 GB", MapRegions.sizeText((long) (1.5 * 1024 * 1024 * 1024)));
        assertEquals("1 KB", MapRegions.sizeText(10));
        assertEquals("850 KB", MapRegions.sizeText(850L * 1024));
    }
}
