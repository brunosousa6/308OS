package br.os308.shell.diagnostics;

/** Immutable, bounded event stored by the in-memory diagnostics ring. */
public final class BlackBoxEvent {
    public static final int MAX_TEXT_CHARS = 512;
    public static final String TRUNCATION_MARKER = "...[truncated]";

    public final long wallMs;
    public final long monoMs;
    public final String source;
    public final String type;
    public final String payload;
    public final boolean truncated;

    public BlackBoxEvent(long wallMs, long monoMs, String source, String type, String payload) {
        this.wallMs = wallMs;
        this.monoMs = monoMs;
        this.source = shortText(source);
        this.type = shortText(type);
        String value = payload == null ? "" : payload;
        if (value.length() > MAX_TEXT_CHARS) {
            this.payload = value.substring(0, MAX_TEXT_CHARS - TRUNCATION_MARKER.length()) + TRUNCATION_MARKER;
            this.truncated = true;
        } else {
            this.payload = value;
            this.truncated = false;
        }
    }

    private static String shortText(String value) {
        if (value == null) return "";
        return value.length() <= MAX_TEXT_CHARS ? value : value.substring(0, MAX_TEXT_CHARS);
    }
}
