package br.os308.shell.vehicle;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reproduz transcrições SIMULADAS (simulation/obd/*.txt). Nunca toca hardware (isSimulated = true).
 * Formato (igual ao toolkit/obd_elm.py):
 *   # SIMULADO ...   1ª linha não vazia DEVE começar com "# SIMULADO" (senão erro Replay)
 *   @ comando        inicia bloco de resposta (guarda aplicada ao carregar)
 *   linhas           corpo, unidas por CR; CR CR '>' acrescentado ao fim
 *   --               limite de fragmento (várias leituras)
 *   [NORESPONSE]     (sozinho) adaptador não responde
 *   [NOPROMPT]       (linha) não acrescenta o prompt '>'
 * Blocos repetidos do mesmo comando são consumidos em ordem; o último se repete. Sem bloco: "NO DATA" (modo 01) ou "?".
 */
public final class ReplayTransport extends ElmTransport {
    private final String name;
    /** comando -> sequência de respostas; elemento null = sem resposta. */
    private final Map<String, List<String[]>> blocks = new HashMap<>();
    private final List<String> unmatched = new ArrayList<>();
    private final List<String> sent = new ArrayList<>();
    private final Map<String, Integer> used = new HashMap<>();
    private final ArrayDeque<byte[]> pending = new ArrayDeque<>();

    public ReplayTransport(String text, String name) {
        this.name = name;
        parse(text);
    }

    public ReplayTransport(String text) { this(text, "replay"); }

    /** Lê uma transcrição do disco (java.io: java.nio.file exigiria API 26). */
    public static ReplayTransport fromFile(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return new ReplayTransport(new String(out.toByteArray(), StandardCharsets.UTF_8), f.getName());
        } catch (IOException ex) {
            throw new ObdException.Replay("transcricao ilegivel: " + f + ": " + ex.getMessage(), ex);
        }
    }

    @Override public boolean isSimulated() { return true; }
    @Override public String kind() { return "replay"; }
    @Override public String describe() { return "replay:" + name; }
    public List<String> sent() { return sent; }
    public List<String> unmatched() { return unmatched; }

    private void parse(String text) {
        String[] all = text.split("\r\n|\r|\n", -1);
        String first = "";
        for (String ln : all) if (!ln.trim().isEmpty()) { first = ln.trim(); break; }
        if (!first.toUpperCase(Locale.ROOT).startsWith("# SIMULADO"))
            throw new ObdException.Replay("transcricao sem cabecalho '# SIMULADO' na primeira linha");
        String cur = null;
        List<String> body = new ArrayList<>();
        for (String ln : all) {
            if (ln.trim().startsWith("#")) continue;
            if (ln.startsWith("@")) {
                flush(cur, body);
                try {
                    cur = ObdGuard.check(ln.substring(1).trim());
                } catch (ObdException.Blocked ex) {
                    throw new ObdException.Replay("transcricao contem comando proibido: " + ex.getMessage(), ex);
                }
                body = new ArrayList<>();
            } else if (cur != null && !ln.trim().isEmpty()) {
                body.add(ln.trim());
            } else if (!ln.trim().isEmpty()) {
                throw new ObdException.Replay("linha fora de bloco: " + ln);
            }
        }
        flush(cur, body);
    }

    private void flush(String cur, List<String> lines) {
        if (cur == null) return;
        List<String[]> seq = blocks.get(cur);
        if (seq == null) { seq = new ArrayList<>(); blocks.put(cur, seq); }
        if (lines.size() == 1 && lines.get(0).equals("[NORESPONSE]")) { seq.add(null); return; }
        boolean prompt = true;
        List<String> body = new ArrayList<>(lines);
        if (body.contains("[NOPROMPT]")) {
            prompt = false;
            while (body.remove("[NOPROMPT]")) { /* remove todas */ }
        }
        List<StringBuilder> chunks = new ArrayList<>();
        chunks.add(new StringBuilder());
        boolean firstInChunk = true;
        for (String ln : body) {
            if (ln.equals("--")) { chunks.add(new StringBuilder()); firstInChunk = true; continue; }
            StringBuilder sb = chunks.get(chunks.size() - 1);
            if (!firstInChunk) sb.append('\r');
            sb.append(ln);
            firstInChunk = false;
        }
        String[] frags = new String[chunks.size()];
        for (int i = 0; i < frags.length; i++) frags[i] = chunks.get(i).toString();
        if (prompt) frags[frags.length - 1] += "\r\r>";
        seq.add(frags);
    }

    @Override public void open() {}

    @Override public void close() { pending.clear(); }

    @Override protected void writeRaw(byte[] data) {
        String cmd = new String(data, StandardCharsets.US_ASCII).trim();
        sent.add(cmd);
        pending.clear();
        List<String[]> seq = blocks.get(cmd);
        if (seq == null || seq.isEmpty()) {
            unmatched.add(cmd);
            pending.add(((cmd.startsWith("01") ? "NO DATA" : "?") + "\r\r>").getBytes(StandardCharsets.US_ASCII));
            return;
        }
        Integer u = used.get(cmd);
        int i = u == null ? 0 : u;
        used.put(cmd, i + 1);
        String[] blk = seq.get(Math.min(i, seq.size() - 1));
        if (blk != null) for (String f : blk) pending.add(f.getBytes(StandardCharsets.US_ASCII));
    }

    @Override protected byte[] readRaw(long timeoutMs) {
        byte[] b = pending.poll();
        return b == null ? new byte[0] : b;
    }
}
