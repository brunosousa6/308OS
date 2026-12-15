package br.os308.shell.diagnostics;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes a privacy-redacted BlackBox archive. */
public final class BlackBoxExporter {
    private BlackBoxExporter() { }

    public static boolean export(List<BlackBoxEvent> events, long fromMono, long toMono, OutputStream output) {
        if (output == null) return false;
        try {
            ByteArrayOutputStream jsonl = new ByteArrayOutputStream();
            if (events != null) for (BlackBoxEvent e : events) {
                if (e == null) continue;
                String line = "{\"wallMs\":" + e.wallMs + ",\"monoMs\":" + e.monoMs
                        + ",\"source\":" + quote(BlackBoxRedactor.redact(e.source))
                        + ",\"type\":" + quote(BlackBoxRedactor.redact(e.type))
                        + ",\"payload\":" + quote(BlackBoxRedactor.redact(e.payload))
                        + ",\"truncated\":" + e.truncated + "}\n";
                jsonl.write(line.getBytes(StandardCharsets.UTF_8));
            }
            byte[] eventsBytes = jsonl.toByteArray();
            String manifest = "{\"formato\":\"308os-blackbox/1\",\"count\":" + count(events)
                    + ",\"fromMono\":" + fromMono + ",\"toMono\":" + toMono
                    + ",\"sha256\":\"" + sha256(eventsBytes) + "\"}";
            ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8);
            zip.putNextEntry(new ZipEntry("events.jsonl")); zip.write(eventsBytes); zip.closeEntry();
            zip.putNextEntry(new ZipEntry("manifest.json")); zip.write(manifest.getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
            zip.finish(); zip.flush();
            return true;
        } catch (Throwable ignored) { return false; }
    }

    private static int count(List<BlackBoxEvent> events) {
        if (events == null) return 0;
        int n = 0; for (BlackBoxEvent e : events) if (e != null) n++; return n;
    }

    private static String quote(String value) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default: if (c < 0x20) { b.append("\\u00"); b.append(hex(c >> 4)); b.append(hex(c)); } else b.append(c);
            }
        }
        return b.append('"').toString();
    }

    private static char hex(int n) { return "0123456789abcdef".charAt(n & 15); }

    private static String sha256(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder b = new StringBuilder(64);
        for (byte value : digest) { b.append(hex((value & 255) >> 4)); b.append(hex(value)); }
        return b.toString();
    }
}
