package br.os308.shell.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** T10 gap 4: export sem MAC de 6 octetos nao e redigido nem quebra (so MAC de 6 octetos e redigido). */
public class BlackBoxMacNegativeTest {

    @Test public void redactor_naoMexeEmSequenciaDe5OctetosNem11Hex() {
        assertEquals("AA:BB:CC:DD:EE", BlackBoxRedactor.redact("AA:BB:CC:DD:EE"));
        assertEquals("ABCDEF01234", BlackBoxRedactor.redact("ABCDEF01234")); // 11 hex com letras: nem MAC nem telefone
    }

    @Test public void export_semMacDe6Octetos_exportaComTextoPreservado() throws Exception {
        List<BlackBoxEvent> events = new ArrayList<BlackBoxEvent>();
        events.add(new BlackBoxEvent(10, 20, "vehicle", "OBD_AGE", "ageMs=5000 windowMs=3000 bytes=AA:BB:CC:DD:EE"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(BlackBoxExporter.export(events, 20, 20, out));
        java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(out.toByteArray()), StandardCharsets.UTF_8);
        String text = null;
        java.util.zip.ZipEntry e;
        while ((e = in.getNextEntry()) != null) {
            if (!"events.jsonl".equals(e.getName())) continue;
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) != -1) b.write(buf, 0, n);
            text = new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
        assertTrue(text != null && text.contains("AA:BB:CC:DD:EE"));
    }
}
