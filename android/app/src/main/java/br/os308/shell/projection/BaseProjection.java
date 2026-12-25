package br.os308.shell.projection;

import java.util.concurrent.CopyOnWriteArrayList;

/** Estado + ouvintes comuns aos backends (sem dependência de Android; testável em JVM). */
abstract class BaseProjection implements ProjectionBackend {
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private State state;
    private String detail;

    BaseProjection(State initial, String detail) {
        this.state = initial;
        this.detail = detail;
    }

    @Override public final synchronized State state() { return state; }

    @Override public final synchronized String detail() { return detail; }

    protected final void set(State s, String d) {
        boolean changed;
        synchronized (this) {
            changed = s != state || !d.equals(detail);
            state = s;
            detail = d;
        }
        if (changed) for (Listener l : listeners) l.onProjectionState(s, d);
    }

    @Override public void tick(long nowMs) {}

    @Override public void onReturnedToShell() {}

    @Override public void addListener(Listener l) { listeners.addIfAbsent(l); }   // a Início registra no onShow, que pode vir duas vezes

    @Override public void removeListener(Listener l) { listeners.remove(l); }
}
