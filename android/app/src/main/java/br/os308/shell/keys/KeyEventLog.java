package br.os308.shell.keys;

import java.util.ArrayList;
import java.util.List;

/**
 * Registro PASSIVO e LIMITADO dos eventos de tecla observados (MEDIA-01): anel de {@link #CAPACITY} registros e teto de
 * {@link #MAX_PER_SECOND} registros por segundo (o excedente só é contado). Serve para capturar o que a NWD realmente publica
 * (action, extras com tipo, código, repetição, duração, fonte ativa) antes de qualquer mapeamento. Sem android.*.
 */
public final class KeyEventLog {
    public static final int CAPACITY = 64;
    public static final int MAX_PER_SECOND = 20;

    /** Um evento observado. {@code phase}: FIRST (primeiro da pressão), REPEAT (mesma tecla dentro da janela), DUPLICATE (entrega dupla). */
    public static final class Record {
        public enum Phase { FIRST, REPEAT, DUPLICATE }

        public final long seq, atMs;
        public final String action, extras, activeSource, codeText, typeText;
        public final Phase phase;
        /** Tempo desde o primeiro evento da pressão (0 no FIRST). Inferido, não medido pela NWD. */
        public final long sinceFirstMs;
        public final String forwarded;

        Record(long seq, long atMs, String action, String codeText, String typeText, String extras, String activeSource,
               Phase phase, long sinceFirstMs, String forwarded) {
            this.seq = seq;
            this.atMs = atMs;
            this.action = action;
            this.codeText = codeText;
            this.typeText = typeText;
            this.extras = extras;
            this.activeSource = activeSource;
            this.phase = phase;
            this.sinceFirstMs = sinceFirstMs;
            this.forwarded = forwarded;
        }

        @Override public String toString() {
            return "#" + seq + " t=" + atMs + " " + action + " code=" + codeText + " type=" + typeText + " " + phase + " +"
                    + sinceFirstMs + "ms src=" + activeSource + " fwd=" + forwarded + " [" + extras + "]";
        }
    }

    private final Record[] ring = new Record[CAPACITY];
    private int head, size;
    private long total, rateDropped, windowStart = Long.MIN_VALUE;
    private int inWindow;

    /** @return true se foi registrado (false = excedeu o teto por segundo; só contado). */
    public synchronized boolean add(Record r) {
        total++;
        if (windowStart == Long.MIN_VALUE || r.atMs - windowStart >= 1000 || r.atMs < windowStart) {
            windowStart = r.atMs;
            inWindow = 0;
        }
        if (inWindow >= MAX_PER_SECOND) {
            rateDropped++;
            return false;
        }
        inWindow++;
        ring[head] = r;
        head = (head + 1) % CAPACITY;
        if (size < CAPACITY) size++;
        return true;
    }

    public synchronized List<Record> snapshot() {
        List<Record> out = new ArrayList<>(size);
        int start = (head - size + CAPACITY) % CAPACITY;
        for (int i = 0; i < size; i++) out.add(ring[(start + i) % CAPACITY]);
        return out;
    }

    public synchronized long total() { return total; }

    public synchronized long rateDropped() { return rateDropped; }

    public synchronized void clear() {
        head = 0;
        size = 0;
        total = rateDropped = 0;
        windowStart = Long.MIN_VALUE;
        inWindow = 0;
        java.util.Arrays.fill(ring, null);
    }
}
