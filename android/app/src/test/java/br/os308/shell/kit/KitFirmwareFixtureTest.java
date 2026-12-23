package br.os308.shell.kit;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;

import org.junit.Test;

/**
 * Os pacotes foram gerados pelo código do firmware REV04 compilado no PC, com valores INVENTADOS e contadores no máximo. Se o
 * contrato mudar de um lado só, este teste quebra.
 */
public class KitFirmwareFixtureTest {
    @Test public void oQueOFirmwareMandaOAppEntende() throws Exception {
        KitStore s = new KitStore(false);
        int n = 0;
        InputStream in = getClass().getResourceAsStream("/pacotes_firmware_rev04.txt");
        assertNotNull("copiar para src/test/resources", in);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            for (String l; (l = r.readLine()) != null; n++) {
                KitPacket p = KitPacket.parse(l);
                if (n == 0) s.allow("can", p.id);
                assertEquals("nenhuma chave que o app não conheça", 0, p.unknownKeys);
                assertEquals(KitStore.Result.ACCEPTED, s.accept(p, "10.0.0.2", 1000));
            }
        }
        assertEquals(7, n);
        assertEquals(249.3, s.read(KitSignal.KMH, 1000).value, 1e-9);
        assertEquals(42.5, s.read(KitSignal.TANQUE_L, 1000).value, 1e-9);
        assertEquals(8, s.tyres().size());
        assertEquals("sem resposta", s.status("can", "k"));
        assertEquals("REV04", s.node("can").firmware);
    }
}
