package br.os308.shell.vehicle;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * connect() com prazo real. Na K2001N o BluetoothSocket é encaminhado à pilha GOC e close() NÃO aborta um connect()
 * preso (visto em 2026-12-01: 76 s parado com watchdog de 10 s). Aqui o connect() roda numa thread própria; esgotado
 * o prazo, o chamador recebe IOException e segue. Se o connect() preso terminar depois, o socket é fechado na hora
 * (não fica segurando a única instância SPP da GOC).
 */
public final class TimedConnect {
    private TimedConnect() { }

    public interface Action { void run() throws IOException; }

    public static void run(final Action connect, final Closeable socket, long timeoutMs) throws IOException {
        run(connect, socket, timeoutMs, "conectar");
    }

    /** {@code what}: o que estava sendo feito (mensagem do timeout). Também usado na escrita (campo 2026-12-01: write preso 23 s). */
    public static void run(final Action connect, final Closeable socket, long timeoutMs, String what) throws IOException {
        final CountDownLatch done = new CountDownLatch(1);
        final IOException[] err = new IOException[1];
        final boolean[] abandoned = new boolean[1], finished = new boolean[1];
        final Object lock = new Object();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                IOException e = null;
                try {
                    connect.run();
                } catch (IOException ex) {
                    e = ex;
                } catch (RuntimeException ex) {
                    e = new IOException(ex);
                }
                synchronized (lock) {
                    err[0] = e;
                    finished[0] = true;
                    if (abandoned[0]) quietClose(socket);   // chegou tarde: libera o SPP
                }
                done.countDown();
            }
        }, "obd-bt-connect");
        t.setDaemon(true);
        t.start();
        try {
            done.await(Math.max(timeoutMs, 1L), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
        synchronized (lock) {
            if (!finished[0]) {
                abandoned[0] = true;
                quietClose(socket);
                throw new IOException("tempo esgotado ao " + what + " (" + timeoutMs + " ms)");
            }
        }
        if (err[0] != null) throw err[0];
    }

    static void quietClose(Closeable c) {
        try { c.close(); } catch (IOException ignored) { /* nada */ }
    }
}
