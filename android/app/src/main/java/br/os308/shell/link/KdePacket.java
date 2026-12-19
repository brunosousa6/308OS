package br.os308.shell.link;

import java.util.LinkedHashMap;
import java.util.Map;

/** Pacote do protocolo KDE Connect: uma linha JSON {id,type,body}. Campos desconhecidos são ignorados. */
public final class KdePacket {
    public static final String IDENTITY = "kdeconnect.identity";
    public static final String PAIR = "kdeconnect.pair";
    public static final String NOTIFICATION = "kdeconnect.notification";
    public static final String NOTIFICATION_REQUEST = "kdeconnect.notification.request";
    public static final String NOTIFICATION_REPLY = "kdeconnect.notification.reply";
    public static final String NOTIFICATION_ACTION = "kdeconnect.notification.action";
    public static final String BATTERY = "kdeconnect.battery";
    public static final String FIND_PHONE = "kdeconnect.findmyphone.request";

    public final String type;
    public final Map<String, Object> body;

    public KdePacket(String type) { this(type, new LinkedHashMap<String, Object>()); }

    private KdePacket(String type, Map<String, Object> body) { this.type = type; this.body = body; }

    @SuppressWarnings("unchecked")
    public static KdePacket parse(String line) {
        Map<String, Object> m = Json.object(line);
        Object t = m.get("type"), b = m.get("body");
        if (!(t instanceof String) || !(b instanceof Map)) throw new IllegalArgumentException("pacote sem type/body");
        return new KdePacket((String) t, (Map<String, Object>) b);
    }

    public KdePacket put(String k, Object v) { body.put(k, v); return this; }

    public String text(String k) { Object v = body.get(k); return v instanceof String ? (String) v : null; }

    /** Número como long; aceita texto numérico (o KDE manda "time" como texto). */
    public long number(String k, long def) {
        Object v = body.get(k);
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) { try { return Long.parseLong((String) v); } catch (NumberFormatException e) { return def; } }
        return def;
    }

    public boolean flag(String k) {
        Object v = body.get(k);
        return Boolean.TRUE.equals(v) || "true".equals(v);
    }

    /** Linha pronta para o fio (com \n). */
    public String line(long nowMs) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", nowMs);
        m.put("type", type);
        m.put("body", body);
        return Json.write(m) + "\n";
    }
}
