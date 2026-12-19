package br.os308.shell.link;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Conversas do WhatsApp em memória, a partir das notificações do celular. Nada vai para disco, log ou BlackBox.
 * Guarda no máximo 5 conversas x 4 mensagens; some ao cancelar no celular, ao cair o enlace ou após 2 h.
 */
public final class MessageInbox {
    static final int MAX_CHATS = 5, MAX_LINES = 4, MAX_TEXT = 400;
    static final long TTL_MS = 2 * 3600_000L;
    private static final Set<String> PACKAGES = new HashSet<>(Arrays.asList("com.whatsapp", "com.whatsapp.w4b"));

    public static final class Line {
        public final String sender, text;
        Line(String sender, String text) { this.sender = sender; this.text = text; }
    }

    public static final class Chat {
        public final String id, title, replyId;
        public final boolean group, silent;
        public final long atMono;
        public final List<Line> lines;
        Chat(String id, String title, String replyId, boolean group, boolean silent, long atMono, List<Line> lines) {
            this.id = id; this.title = title; this.replyId = replyId; this.group = group; this.silent = silent;
            this.atMono = atMono; this.lines = Collections.unmodifiableList(lines);
        }
        public Line last() { return lines.get(lines.size() - 1); }
    }

    private final Map<String, Chat> chats = new LinkedHashMap<>();   // mais antiga -> mais nova

    /** Chave do Android: "usuário|pacote|id|tag|uid". O pacote vem daqui, não do nome do app (que qualquer app pode imitar). */
    static String packageOf(String key) {
        if (key == null) return "";
        String[] p = key.split("\\|", 4);
        return p.length < 3 ? "" : p[1];
    }

    /** @return a conversa que deve ser anunciada, ou null (cancelamento, repetição, outro app, conteúdo bloqueado). */
    public synchronized Chat accept(KdePacket p, long nowMono) {
        if (!KdePacket.NOTIFICATION.equals(p.type)) return null;
        String id = p.text("id");
        if (!PACKAGES.contains(packageOf(id))) return null;
        if (p.flag("isCancel")) { chats.remove(id); return null; }
        String title = clean(p.text("title"), 60);
        List<Line> lines = lines(p, title);
        if (title.isEmpty() || lines.isEmpty()) return null;
        Chat old = chats.remove(id);
        Chat c = new Chat(id, title, p.text("requestReplyId"), p.text("groupName") != null, p.flag("silent"), nowMono, lines);
        chats.put(id, c);
        while (chats.size() > MAX_CHATS) chats.remove(chats.keySet().iterator().next());
        boolean same = old != null && old.lines.size() == lines.size() && old.last().text.equals(c.last().text)
                && old.last().sender.equals(c.last().sender);
        if (same || c.silent) return null;
        announceSeq++;
        return c;
    }

    private long announceSeq;

    /** Sobe a cada mensagem nova anunciável (não repetida, não silenciada). C14/C15 comparam com o último valor visto. */
    public synchronized long announceSeq() { return announceSeq; }

    private static List<Line> lines(KdePacket p, String title) {
        List<Line> r = new ArrayList<>();
        Object conv = p.body.get("conversation");
        if (conv instanceof List) {
            for (Object o : (List<?>) conv) {
                if (!(o instanceof Map)) continue;
                Object s = ((Map<?, ?>) o).get("sender"), t = ((Map<?, ?>) o).get("content");
                String text = clean(t instanceof String ? (String) t : "", MAX_TEXT);
                if (!text.isEmpty()) r.add(new Line(clean(s instanceof String ? (String) s : title, 60), text));
            }
        }
        if (r.isEmpty()) {
            String text = clean(p.text("text"), MAX_TEXT);
            if (!text.isEmpty()) r.add(new Line(title, text));
        }
        return r.size() > MAX_LINES ? new ArrayList<>(r.subList(r.size() - MAX_LINES, r.size())) : r;
    }

    /** Tira controles e marcas de direção (que embaralham a tela) e corta no limite sem partir emoji. */
    static String clean(String s, int max) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (int i = 0; i < s.length() && n < max; n++) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\n' || cp == '\t') cp = ' ';
            if (Character.isISOControl(cp) || (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069) || cp == 0x200E || cp == 0x200F) continue;
            b.appendCodePoint(cp);
        }
        return b.toString().trim();
    }

    /** Mais nova primeiro. */
    public synchronized List<Chat> chats(long nowMono) {
        List<Chat> r = new ArrayList<>();
        for (java.util.Iterator<Chat> it = chats.values().iterator(); it.hasNext(); ) {
            Chat c = it.next();
            if (nowMono - c.atMono > TTL_MS || nowMono < c.atMono) it.remove(); else r.add(0, c);
        }
        return r;
    }

    /** O replyId vale UMA vez (o celular o descarta após o uso). */
    public synchronized String takeReplyId(String chatId) {
        Chat c = chats.get(chatId);
        if (c == null || c.replyId == null) return null;
        chats.put(chatId, new Chat(c.id, c.title, null, c.group, c.silent, c.atMono, c.lines));
        return c.replyId;
    }

    public synchronized void clear() { chats.clear(); }
}
