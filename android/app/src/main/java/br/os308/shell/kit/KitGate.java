package br.os308.shell.kit;

import java.util.EnumMap;
import java.util.Map;

/**
 * Decide se um sinal do kit pode aparecer como dado do carro. Todo sinal nasce em SHADOW: lido, comparado e mostrado só na
 * tela do kit. Vira ON por toque do Bruno, e o toque só é aceito com {@link KitCompare.Verdict#MATCH}, ou com a conferência a olho
 * no painel quando não existe fonte para comparar. Divergência sustentada depois de ligado devolve o sinal para SHADOW.
 */
public final class KitGate {
    public enum Mode { SHADOW, ON }

    public enum Answer { OK, NEEDS_MORE_DATA, DIVERGES, NEEDS_PANEL_CHECK, SIMULATED, USE_OBD }

    /** Divergência seguida que derruba um sinal ligado. */
    static final long DROP_MS = 10_000;

    private final KitStore store;
    private final Map<KitSignal, Mode> mode = new EnumMap<>(KitSignal.class);
    private final Map<KitSignal, KitCompare> compare = new EnumMap<>(KitSignal.class);
    private final Map<KitSignal, Long> badSince = new EnumMap<>(KitSignal.class);

    public KitGate(KitStore store) {
        this.store = store;
        for (KitSignal s : KitSignal.values()) { mode.put(s, Mode.SHADOW); compare.put(s, new KitCompare(s)); }
    }

    public synchronized Mode mode(KitSignal s) { return mode.get(s); }

    public KitCompare compare(KitSignal s) { return compare.get(s); }

    /** Pedido do Bruno. {@code seenOnPanel} = ele conferiu o número com o painel do carro. */
    public synchronized Answer turnOn(KitSignal s, boolean seenOnPanel, long nowMs) {
        if (s.net == KitSignal.Net.K) return Answer.USE_OBD;   // o motor entra pelo OBD (ObdRoute), não por aqui
        KitStore.Reading r = store.read(s, nowMs);
        if (r.simulated) return Answer.SIMULATED;
        switch (compare.get(s).verdict()) {
            case DIVERGES: return Answer.DIVERGES;
            case MATCH: break;
            case COLLECTING: return Answer.NEEDS_MORE_DATA;
            default:
                if (!r.live()) return Answer.NEEDS_MORE_DATA;
                if (!seenOnPanel) return Answer.NEEDS_PANEL_CHECK;
        }
        mode.put(s, Mode.ON);
        badSince.remove(s);
        return Answer.OK;
    }

    public synchronized void turnOff(KitSignal s) { mode.put(s, Mode.SHADOW); badSince.remove(s); }

    /** Restaura o que estava gravado nas preferências ("ON" ou qualquer outra coisa). */
    public synchronized void restore(KitSignal s, String saved) { mode.put(s, "ON".equals(saved) && s.net != KitSignal.Net.K ? Mode.ON : Mode.SHADOW); }

    /**
     * Uma vez por segundo: alimenta a comparação com a leitura da fonte atual (null = sem dado). {@code ref} NUNCA pode ser o
     * próprio kit. Devolve true se o sinal acabou de cair para SHADOW: quem chama grava a preferência e um incidente.
     */
    public synchronized boolean observe(KitSignal s, Double ref, long nowMs) {
        KitStore.Reading r = store.read(s, nowMs);
        Double kit = r.simulated ? null : r.value;
        compare.get(s).add(kit, ref, nowMs);
        if (mode.get(s) != Mode.ON) return false;
        boolean bad = kit != null && ref != null && (s.bool() ? !kit.equals(ref) : s.tolerance > 0 && Math.abs(kit - ref) > 3 * s.tolerance);
        if (!bad) { badSince.remove(s); return false; }
        Long since = badSince.get(s);
        if (since == null) { badSince.put(s, nowMs); return false; }
        if (nowMs - since < DROP_MS) return false;
        turnOff(s);
        compare.get(s).reset();
        return true;
    }

    /** Valor que o app pode tratar como dado do carro; null = usar a fonte de sempre. */
    public synchronized Double value(KitSignal s, long nowMs) {
        if (mode.get(s) != Mode.ON) return null;
        KitStore.Reading r = store.read(s, nowMs);
        return r.simulated ? null : r.value;
    }
}
