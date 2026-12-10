package br.os308.shell.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.pm.ApplicationInfo;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class RomInfoTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void origemDoApp() {
        assertEquals(RomInfo.AppSource.DATA_ONLY, RomInfo.sourceOf(0));
        assertEquals(RomInfo.AppSource.SYSTEM_IMAGE, RomInfo.sourceOf(ApplicationInfo.FLAG_SYSTEM));
        assertEquals(RomInfo.AppSource.DATA_OVER_SYSTEM,
                RomInfo.sourceOf(ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP));
    }

    @Test public void semArquivo() {
        RomInfo i = RomInfo.load(new File(tmp.getRoot(), "nao_existe"), "", 0);
        assertNull(i.flagsSha256);
        assertEquals(RomFeatures.Origin.DEFAULTS_NO_FILE, i.features.origin);
        assertTrue(i.text().contains("não declarada"));
    }

    @Test public void arquivoValidoComHashEDivergenciaVisivel() throws Exception {
        File f = tmp.newFile();
        Files.write(f.toPath(), "{\"schema\":1,\"rom\":\"7.1-0.5-integrado\",\"features\":{}}".getBytes(StandardCharsets.UTF_8));
        RomInfo ok = RomInfo.load(f, "7.1-0.5-integrado", ApplicationInfo.FLAG_SYSTEM);
        assertEquals(64, ok.flagsSha256.length());
        assertFalse(ok.text().contains("DIVERGÊNCIA"));
        assertTrue(RomInfo.load(f, "7.1-0.4-minimo", ApplicationInfo.FLAG_SYSTEM).text().contains("DIVERGÊNCIA"));
    }

    @Test public void arquivoGiganteNaoELidoInteiroEERecusado() throws Exception {
        File f = tmp.newFile();
        Files.write(f.toPath(), new byte[RomFeatures.MAX_BYTES * 8]);
        assertEquals(RomFeatures.Origin.DEFAULTS_INVALID, RomInfo.load(f, "", 0).features.origin);
    }
}
