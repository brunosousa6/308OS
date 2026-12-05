package br.os308.shell.vehicle;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Aviso IMEDIATO de mudança de carroceria (hoje: ré) da VehicleApi aos consumidores de processo (BodyBridge), sem esperar o
 * tick de 1 s e SEM alimentar BoardFeed/telas de novo (não aumenta a frequência do laço). Pedidos de qualquer thread são
 * coalescidos: enquanto um aviso está pendente, novos pedidos não geram outro; a leitura é feita na hora da entrega (no
 * executor, a thread principal na app), então pega o estado mais novo. Sem dependência de Android (executor injetado).
 */
public final class BodyKick {
    /** Lê o snapshot de carroceria já atualizado (roda no executor); null = sem leitura nova (consumidor usa o seu). */
    public interface Fresh { VehicleSnapshot read(); }

    /** Consumidor do aviso (roda no executor). */
    public interface Listener { void onBodyChanged(VehicleSnapshot fresh); }

    private final Executor exec;
    private final Fresh fresh;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean pending = new AtomicBoolean(false);
    private volatile int posts;

    private final Runnable run = new Runnable() {
        @Override public void run() {
            pending.set(false);                  // evento durante a leitura abaixo gera um novo aviso (nunca se perde)
            // Roda na thread principal, no caminho da ré: nenhuma falha (leitura ou consumidor) pode derrubar o processo
            // nem impedir os demais consumidores.
            VehicleSnapshot f = null;
            try {
                f = fresh == null ? null : fresh.read();
            } catch (RuntimeException e) {
                logError("leitura", e);
            }
            for (Listener l : listeners) {
                try {
                    l.onBodyChanged(f);
                } catch (RuntimeException e) {
                    logError("consumidor", e);
                }
            }
        }
    };

    private static void logError(String where, RuntimeException e) {
        try {
            android.util.Log.e("308os.bodykick", "falha no aviso de carroceria (" + where + ")", e);
        } catch (Throwable ignored) { /* JVM sem android.jar utilizável: nunca propaga */ }
    }

    public BodyKick(Executor exec, Fresh fresh) {
        this.exec = exec;
        this.fresh = fresh;
    }

    public void addListener(Listener l) { if (l != null && !listeners.contains(l)) listeners.add(l); }

    public void removeListener(Listener l) { listeners.remove(l); }

    /** Pede a entrega imediata (qualquer thread). */
    public void request() {
        if (pending.compareAndSet(false, true)) {
            posts++;
            exec.execute(run);
        }
    }

    /** Quantas entregas foram agendadas (diagnóstico/testes). */
    public int posts() { return posts; }
}
