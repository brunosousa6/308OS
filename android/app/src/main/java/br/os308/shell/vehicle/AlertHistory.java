package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import br.os308.shell.vehicle.VehicleBodyState.Opening;

/**
 * Histórico de alertas do veículo (Java puro, na memória do processo; nada é gravado em disco nem enviado).
 * Cada entrada tem texto, origem (id do provider), instante e a marca SIMULADO. Sem duplicação: uma entrada nasce
 * apenas na BORDA em que uma abertura entra no conjunto confirmado ({@link VehicleAlertController.Result#latchedMask})
 * ou o dado passa a indisponível; repetições do mesmo estado (quadros, snapshots) não geram entrada nova.
 */
public final class AlertHistory {
    public static final int MAX = 50;
    public static final String UNAVAILABLE_TEXT = "Dados das portas indisponíveis";

    public static final class Entry {
        public final long whenMs;
        public final String source;
        public final String text;
        public final boolean simulated;

        Entry(long whenMs, String source, String text, boolean simulated) {
            this.whenMs = whenMs;
            this.source = source;
            this.text = text;
            this.simulated = simulated;
        }
    }

    private static final AlertHistory GLOBAL = new AlertHistory();

    private final List<Entry> entries = new ArrayList<>();   // mais recente primeiro
    private int lastLatched;
    private boolean lastUnavailable;
    private String lastSource = "";

    public static AlertHistory get() { return GLOBAL; }

    /** Registra as bordas entre o resultado anterior e o atual. Origem diferente reinicia a comparação. */
    public synchronized void onResult(VehicleAlertController.Result r, long nowMs, String source) {
        if (!source.equals(lastSource)) {
            lastSource = source;
            lastLatched = 0;
            lastUnavailable = false;
        }
        int added = r.latchedMask & ~lastLatched;
        for (Opening o : Opening.values()) {
            if ((added & o.bit()) != 0) push(new Entry(nowMs, source, o.openTitle(), r.simulated));
        }
        if (r.unavailable && !lastUnavailable && r.latchedMask != 0) push(new Entry(nowMs, source, UNAVAILABLE_TEXT, r.simulated));
        lastLatched = r.latchedMask;
        lastUnavailable = r.unavailable;
    }

    private void push(Entry e) {
        entries.add(0, e);
        while (entries.size() > MAX) entries.remove(entries.size() - 1);
    }

    public synchronized List<Entry> entries() { return Collections.unmodifiableList(new ArrayList<>(entries)); }

    public synchronized void clear() {
        entries.clear();
        lastLatched = 0;
        lastUnavailable = false;
    }
}
