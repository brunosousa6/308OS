package br.os308.shell.vehicle;

import java.io.Closeable;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Operação de socket com prazo real e SINGLE-FLIGHT. Na K2001N o BluetoothSocket é encaminhado à pilha GOC e close() NÃO
 * aborta um connect() preso (campo 2026-12-01: 76 s parado com watchdog de 10 s; write preso 23 s). Por isso a operação
 * roda numa thread própria e o chamador recebe {@link Failure} no prazo. Regras (2026-12-05):
 * <ul>
 *   <li>no máximo UMA operação pendente por instância: enquanto a anterior (abandonada) não voltar, nada novo é iniciado
 *       (nem connect, nem fallback inseguro, nem write): {@link Failure} com {@link ObdCause#PENDING_BLOCKED};</li>
 *   <li>esgotado o prazo o socket é fechado (única forma de abortar, vinda de OUTRA thread) e espera-se, com limite
 *       ({@link #abortGraceMs}), a thread voltar; se não voltar, a instância fica {@link #isBlocked() BLOCKED} até a thread
 *       terminar (o reinício da GOC costuma encerrá-la); nenhuma thread nova é criada enquanto isso;</li>
 *   <li>se a operação abandonada terminar depois, o socket é fechado na hora (não segura a única vaga SPP; fora do monitor da
 *       operação) e o resultado é descartado;</li>
 *   <li>um worker persistente por instância ({@link #newWorkerEnv}), não uma thread por escrita; interrupção do chamador
 *       (reloadObd/close) é {@link ObdCause#CANCELLED}, não prazo esgotado.</li>
 * </ul>
 * Relógio/threads injetáveis ({@link Env}) para os testes não esperarem tempo real. {@link #forKey} dá uma instância por
 * adaptador que sobrevive à recriação do provedor/transporte (reloadObd cria objetos novos com o antigo ainda fechando).
 */
public final class TimedConnect {
    public static final long ABORT_GRACE_MS = 1000;

    public interface Action { void run() throws IOException; }

    /** Operação em andamento. */
    public static final class Flight {
        final Object mon = new Object();
        final String what;
        final Closeable socket;
        IOException err;
        boolean finished, abandoned, cancelled;

        Flight(String what, Closeable socket) {
            this.what = what;
            this.socket = socket;
        }

        public boolean isDone() { synchronized (mon) { return finished; } }

        public boolean isCancelled() { synchronized (mon) { return cancelled; } }

        public String what() { return what; }
    }

    /** Threads e espera injetáveis. */
    public interface Env {
        /** Inicia r (thread própria em produção; fila controlada nos testes). */
        void start(Runnable r, String name);

        /** Espera até a operação terminar ou ms passar. true = terminou. */
        boolean await(Flight f, long ms);
    }

    /** Uma thread nova por operação (API estática antiga {@link #run}; sem memória entre chamadas). */
    public static final Env SYSTEM_ENV = new Env() {
        @Override public void start(Runnable r, String name) {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            t.start();
        }

        @Override public boolean await(Flight f, long ms) { return awaitFlight(f, ms); }
    };

    /** Espera real até a operação terminar ou ms passar; interrupção devolve o estado atual e mantém o flag. */
    static boolean awaitFlight(Flight f, long ms) {
        long end = System.nanoTime() + Math.max(ms, 0L) * 1_000_000L;
        synchronized (f.mon) {
            while (!f.finished && !f.cancelled) {
                long rem = (end - System.nanoTime()) / 1_000_000L;
                if (rem <= 0) return false;
                try {
                    f.mon.wait(rem);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return f.finished;
                }
            }
            return f.finished;   // cancelada (abortPending) sai do laço sem ter terminado
        }
    }

    /** Um worker persistente por instância (ver {@link WorkerEnv}); é o padrão do construtor sem argumentos. */
    public static Env newWorkerEnv() { return new WorkerEnv(); }

    /**
     * Um ÚNICO thread de trabalho (daemon) com entrega por troca de mão (fila de 1): N escritas = o mesmo thread, não uma
     * thread por escrita. O single-flight do {@link TimedConnect} garante que só chega operação nova depois que a anterior
     * terminou; um worker preso numa operação abandonada nunca é substituído (só volta a trabalhar quando a pendente voltar).
     * Ocioso por {@link #IDLE_MS} o thread encerra (e é recriado sob demanda).
     */
    static final class WorkerEnv implements Env {
        static final long IDLE_MS = 60_000;
        private final Object m = new Object();
        private Runnable slot;
        private Thread worker;

        @Override public void start(Runnable r, String name) {
            synchronized (m) {
                slot = r;
                if (worker == null || !worker.isAlive()) {
                    Thread t = new Thread(new Runnable() {
                        @Override public void run() { loop(); }
                    }, "obd-bt-worker");
                    t.setDaemon(true);
                    worker = t;
                    try {
                        t.start();
                    } catch (RuntimeException | Error ex) {
                        worker = null;
                        slot = null;
                        throw ex;
                    }
                } else {
                    m.notifyAll();
                }
            }
        }

        @Override public boolean await(Flight f, long ms) { return awaitFlight(f, ms); }

        private void loop() {
            while (true) {
                Runnable r;
                synchronized (m) {
                    long end = System.nanoTime() + IDLE_MS * 1_000_000L;
                    while (slot == null) {
                        long rem = (end - System.nanoTime()) / 1_000_000L;
                        if (rem <= 0) {
                            worker = null;
                            return;
                        }
                        try {
                            m.wait(rem);
                        } catch (InterruptedException ie) {
                            worker = null;
                            return;
                        }
                    }
                    r = slot;
                    slot = null;
                }
                try {
                    r.run();
                } catch (Throwable ignored) { /* a operação já registra o próprio erro */ }
            }
        }
    }

    /** Falha tipada de uma operação com prazo. {@code blocked}: a thread abandonada continua viva (instância em BLOCKED). */
    public static class Failure extends IOException {
        public final ObdCause cause;
        public final boolean blocked;

        public Failure(String m, ObdCause cause, boolean blocked) {
            super(m);
            this.cause = cause;
            this.blocked = blocked;
        }
    }

    private final Env env;
    private final long abortGraceMs;
    private Flight pending;          // operação em curso OU abandonada ainda viva; protegido por this
    private int started, refused;

    public TimedConnect() { this(newWorkerEnv(), ABORT_GRACE_MS); }

    public TimedConnect(Env env) { this(env, ABORT_GRACE_MS); }

    public TimedConnect(Env env, long abortGraceMs) {
        this.env = env;
        this.abortGraceMs = abortGraceMs;
    }

    /** Há operação abandonada ainda sem voltar (BLOCKED)? */
    public synchronized boolean isBlocked() { return pending != null && !pending.isDone(); }

    /** Descrição da operação pendente (ex.: "conectar"); null se livre. */
    public synchronized String pendingWhat() { return isBlocked() ? pending.what : null; }

    private volatile boolean aborted;   // protegido por this na escrita; lido sem lock pelo Action (antes do connect)

    /**
     * ABORTO PEGAJOSO por chamada telefônica: a partir daqui nenhuma operação nova nasce ({@link #call} recusa com CANCELLED,
     * atômico com o registro da pendente) e quem espera a pendente acorda na hora. Vale até {@link #rearm()}. Cobre a corrida em
     * que a chamada chega ANTES de existir Flight (preflight binder do connect): o connect nunca é chamado depois dela.
     * Rápido e sem fechar socket: devolve o socket da pendente para o chamador fechar em thread própria (close() na GOC pode
     * bloquear). null = não havia operação viva. NÃO limpa a pendente (o single-flight continua até a thread voltar).
     */
    public Closeable armAbort() {
        Flight f;
        synchronized (this) {
            aborted = true;
            f = pending;
        }
        if (f == null) return null;
        synchronized (f.mon) {
            if (f.finished) return null;
            f.cancelled = true;
            f.abandoned = true;      // se voltar tarde, a própria operação fecha o socket
            f.mon.notifyAll();
        }
        return f.socket;
    }

    /** Aborta de forma pegajosa e fecha o socket da pendente na thread atual (use {@link #armAbort()} se close() puder bloquear). */
    public boolean abortPending() {
        Closeable c = armAbort();
        if (c == null) return false;
        quietClose(c);
        return true;
    }

    /** O aborto por chamada está armado? (conferido pelo Action imediatamente antes do connect). */
    public boolean isAborted() { return aborted; }

    /** Fim do assentamento pós-chamada: operações novas voltam a ser permitidas. */
    public synchronized void rearm() { aborted = false; }

    /** Quantas operações foram realmente iniciadas / recusadas por já haver uma pendente (diagnóstico e testes). */
    public synchronized int startedCount() { return started; }

    public synchronized int refusedCount() { return refused; }

    /** Operação de CONEXÃO com prazo (causa do prazo: {@link ObdCause#CONNECT_TIMEOUT}). */
    public void call(final Action op, final Closeable socket, long timeoutMs, String what) throws IOException {
        call(op, socket, timeoutMs, what, ObdCause.CONNECT_TIMEOUT);
    }

    /**
     * Executa {@code op} com prazo. Falha com {@link Failure}: PENDING_BLOCKED (nada foi iniciado), {@code timeoutCause}
     * (prazo; {@code blocked} diz se a thread abandonada ainda vive), CANCELLED (o chamador foi interrompido: nada de
     * abandono por prazo) ou o IOException do próprio op. Se a thread de trabalho não puder ser iniciada: {@link
     * ObdException.Transport} (a pendente é limpa e o socket fechado).
     */
    public void call(final Action op, final Closeable socket, long timeoutMs, String what, ObdCause timeoutCause)
            throws IOException {
        final Flight f = new Flight(what, socket);
        synchronized (this) {
            if (aborted) {   // chamada ativa: nada novo nasce (atômico com o registro da pendente)
                refused++;
                throw new Failure("operacao cancelada (" + what + "): chamada ativa", ObdCause.CANCELLED, false);
            }
            if (pending != null && !pending.isDone()) {
                refused++;
                throw new Failure("operacao anterior ainda pendente (" + pending.what + "): nada novo iniciado",
                        ObdCause.PENDING_BLOCKED, true);
            }
            pending = f;
            started++;
        }
        Runnable body = new Runnable() {
            @Override public void run() {
                IOException e = null;
                try {
                    if (aborted) throw new Failure("operacao cancelada (" + what + "): chamada ativa", ObdCause.CANCELLED, false);
                    op.run();
                } catch (IOException ex) {
                    e = ex;
                } catch (Throwable ex) {            // nunca deixar a pendente sem terminar (BLOCKED eterno)
                    e = new IOException(ex);
                }
                boolean closeLate;
                synchronized (f.mon) {
                    f.err = e;
                    f.finished = true;
                    closeLate = f.abandoned;
                    f.mon.notifyAll();
                }
                if (closeLate) quietClose(socket);   // chegou tarde: libera o SPP (fora do monitor: close() pode demorar)
            }
        };
        try {
            env.start(body, "obd-bt-" + what);
        } catch (Throwable t) {
            synchronized (f.mon) {
                f.finished = true;
                f.mon.notifyAll();
            }
            synchronized (this) { if (pending == f) pending = null; }
            quietClose(socket);
            throw new ObdException.Transport("nao foi possivel iniciar a operacao de socket (" + what + "): " + t, t);
        }
        boolean done = env.await(f, Math.max(timeoutMs, 1L));
        if (!done) {
            boolean cancelled = Thread.currentThread().isInterrupted() || f.isCancelled();   // reloadObd/close/chamada: não é prazo esgotado
            synchronized (f.mon) { f.abandoned = !f.finished; }
            if (f.abandoned) {
                quietClose(socket);                         // a única forma de abortar vem de outra thread
                if (!cancelled && abortGraceMs > 0) env.await(f, abortGraceMs);
            }
            boolean lateDone = f.isDone();
            if (cancelled)
                throw new Failure("operacao cancelada (" + what + ")", ObdCause.CANCELLED, !lateDone);
            if (!lateDone || f.abandoned) {
                throw new Failure("tempo esgotado ao " + what + " (" + timeoutMs + " ms)"
                        + (lateDone ? "" : "; thread abandonada ainda viva"), timeoutCause, !lateDone);
            }
        }
        if (done && f.isCancelled()) {
            // aborto por chamada que perdeu a corrida contra o fim da operação (o close da pendente a concluiu antes de o
            // chamador acordar): o resultado não vale (nem sucesso, nem o IOException do nosso próprio close); sempre CANCELLED
            quietClose(socket);
            throw new Failure("operacao cancelada (" + what + "): chamada ativa", ObdCause.CANCELLED, false);
        }
        if (f.err != null) throw f.err;
    }

    // ------------------------------------------------------------------ registro por adaptador

    private static final Map<String, TimedConnect> SHARED = new HashMap<>();

    /** Uma instância por chave (endereço do adaptador): a contagem de pendentes sobrevive à recriação do transporte. */
    public static synchronized TimedConnect forKey(String key) {
        TimedConnect t = SHARED.get(key);
        if (t == null) {
            t = new TimedConnect();
            SHARED.put(key, t);
        }
        return t;
    }

    /** Só para testes. */
    public static synchronized void resetShared() { SHARED.clear(); }

    // ------------------------------------------------------------------ API antiga (compatível; sem grace)

    public static void run(final Action connect, final Closeable socket, long timeoutMs) throws IOException {
        run(connect, socket, timeoutMs, "conectar");
    }

    /** Uma operação avulsa (sem memória entre chamadas). Preferir uma instância compartilhada. */
    public static void run(final Action connect, final Closeable socket, long timeoutMs, String what) throws IOException {
        new TimedConnect(SYSTEM_ENV, 0).call(connect, socket, timeoutMs, what);
    }

    static void quietClose(Closeable c) {
        try { c.close(); } catch (IOException ignored) { /* nada */ } catch (RuntimeException ignored) { /* nada */ }
    }
}
