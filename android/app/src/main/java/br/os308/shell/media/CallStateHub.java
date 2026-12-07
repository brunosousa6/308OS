package br.os308.shell.media;

import br.os308.shell.vehicle.CallState;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Estado de chamada COMPARTILHADO (MEDIA-01): quem observa ({@code CallMonitor}) publica aqui, sem depender de o OBD estar
 * ligado nem da preferência "Pausar OBD durante chamadas"; quem precisa (o AA embutido) se inscreve e recebe o estado atual
 * já no addListener (bind/rebind e chamada iniciada antes da conexão). Puro (sem android.*), testável em JVM.
 *
 * Isto NÃO substitui o {@code CallGuard} do OBD: a política do OBD (pausa, assentamento de 10 s, teto de UNKNOWN) continua lá e é
 * alimentada separadamente. Aqui só há o último estado lido, com a qualidade ({@link Snapshot#known}) e o carimbo monotônico.
 */
public final class CallStateHub {
    /** Último estado lido. {@code known=false}: nenhuma leitura ainda (não é IDLE). {@code state=UNKNOWN}: a leitura falhou. */
    public static final class Snapshot {
        public final CallState state;
        public final long observedAtMs;
        public final boolean known;

        Snapshot(CallState state, long observedAtMs, boolean known) {
            this.state = state;
            this.observedAtMs = observedAtMs;
            this.known = known;
        }
    }

    public interface Listener {
        /** Estado novo (ou o atual, logo após o addListener). Pode vir de qualquer thread. */
        void onCallState(Snapshot s);
    }

    private static final CallStateHub SHARED = new CallStateHub();

    public static CallStateHub shared() { return SHARED; }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile Snapshot last = new Snapshot(CallState.UNKNOWN, Long.MIN_VALUE, false);
    private volatile Runnable refresher;

    public CallStateHub() { }

    /** Quem observa registra aqui como pedir uma leitura nova (chamado ao entrar um ouvinte). */
    public void setRefresher(Runnable r) { refresher = r; }

    public boolean hasListeners() { return !listeners.isEmpty(); }

    public Snapshot snapshot() { return last; }

    /**
     * Publica uma leitura feita em {@code observedAtMs} (relógio monotônico do chamador). Leitura mais velha que a aplicada é
     * ignorada. Os ouvintes só são avisados quando o estado muda (ou na primeira leitura).
     * @return true se a leitura foi aplicada.
     */
    public boolean update(CallState s, long observedAtMs) {
        CallState st = s == null ? CallState.UNKNOWN : s;
        Snapshot ns;
        boolean notify;
        synchronized (this) {
            Snapshot cur = last;
            if (cur.known && observedAtMs < cur.observedAtMs) return false;
            ns = new Snapshot(st, observedAtMs, true);
            notify = !cur.known || cur.state != st;
            last = ns;
        }
        if (notify) for (Listener l : listeners) fire(l, ns);
        return true;
    }

    /** Entrega já o estado atual (se houve leitura) e pede uma leitura nova ao observador. */
    public void addListener(Listener l) {
        if (l == null) return;
        listeners.addIfAbsent(l);
        Snapshot s = last;
        if (s.known) fire(l, s);
        Runnable r = refresher;
        if (r != null) {
            try { r.run(); } catch (RuntimeException ignored) { /* a próxima leitura corrige */ }
        }
    }

    public void removeListener(Listener l) { listeners.remove(l); }

    private static void fire(Listener l, Snapshot s) {
        try { l.onCallState(s); } catch (RuntimeException ignored) { /* um ouvinte com defeito não derruba os outros */ }
    }

    /** Só para testes. */
    public synchronized void resetForTest() {
        listeners.clear();
        refresher = null;
        last = new Snapshot(CallState.UNKNOWN, Long.MIN_VALUE, false);
    }
}
