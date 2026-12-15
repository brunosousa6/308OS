package br.os308.shell.diagnostics;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import static org.junit.Assert.*;

public class BlackBoxExporterTest {
    private static byte[] entry(byte[] zipBytes, String name) throws Exception {
        ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8);
        ZipEntry e;
        while ((e = in.getNextEntry()) != null) if (name.equals(e.getName())) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[1024]; int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        }
        return null;
    }

    @Test public void exportsZipWithHashAndRedactedValues() throws Exception {
        List<BlackBoxEvent> events = new ArrayList<BlackBoxEvent>();
        events.add(new BlackBoxEvent(10, 20, "source aa:bb:cc:dd:ee:AB", "phone", "MAC=001122334455 tel=+1 (415) 555-2671 email=a@b.com name0 value:Fulano"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(BlackBoxExporter.export(events, 20, 20, out));
        byte[] data = entry(out.toByteArray(), "events.jsonl");
        byte[] manifest = entry(out.toByteArray(), "manifest.json");
        assertNotNull(data); assertNotNull(manifest);
        String text = new String(data, StandardCharsets.UTF_8);
        assertFalse(text.contains("001122334455")); assertFalse(text.contains("415"));
        assertFalse(text.contains("a@b.com")); assertFalse(text.contains("Fulano"));
        String hash = hex(MessageDigest.getInstance("SHA-256").digest(data));
        assertTrue(new String(manifest, StandardCharsets.UTF_8).contains("\"sha256\":\"" + hash + "\""));
    }

    @Test public void escapesJsonAndExportsEmptyList() throws Exception {
        List<BlackBoxEvent> events = new ArrayList<BlackBoxEvent>();
        events.add(new BlackBoxEvent(1, 2, "s", "t", "quote=\" slash=\\ tab=\t newline=\n control=\u0001"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(BlackBoxExporter.export(events, 1, 2, out));
        String json = new String(entry(out.toByteArray(), "events.jsonl"), StandardCharsets.UTF_8);
        assertTrue(json.contains("quote=\\\"")); assertTrue(json.contains("slash=\\\\"));
        assertTrue(json.contains("tab=\\t")); assertTrue(json.contains("newline=\\n")); assertTrue(json.contains("control=\\u0001"));
        out.reset(); assertTrue(BlackBoxExporter.export(new ArrayList<BlackBoxEvent>(), 3, 4, out));
        assertEquals("", new String(entry(out.toByteArray(), "events.jsonl"), StandardCharsets.UTF_8));
        assertTrue(new String(entry(out.toByteArray(), "manifest.json"), StandardCharsets.UTF_8).contains("\"count\":0"));
    }

    private static String hex(byte[] data) {
        StringBuilder b = new StringBuilder(); for (byte v : data) { b.append("0123456789abcdef".charAt((v & 255) >> 4)); b.append("0123456789abcdef".charAt(v & 15)); } return b.toString();
    }
}
