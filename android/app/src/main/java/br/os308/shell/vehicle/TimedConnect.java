package br.os308.shell.vehicle;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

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
 *   <li>CANCELAR a operação lógica e LIBERAR o recurso são coisas distintas (P2-04): cancelar/abandonar devolve o chamador na
 *       hora; o close() (que na GOC pode bloquear) roda numa ÚNICA thread fechadora por instância ({@link Spawner}), no máximo
 *       uma por adaptador, nunca na thread de coleta/observer/UI. Enquanto um close devido não retornar a instância continua
 *       {@link #isBlocked() BLOCKED} (nenhum connect/write novo, nenhum socket novo para "escapar"); "liberado" só quando o
 *       close() realmente retornou. Cada recurso é fechado uma vez ({@link Release}: quem chegar depois não repete);</li>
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
        final Release release;
        IOException err;
        boolean finished, abandoned, cancelled;

        Flight(String what, Closeable socket) {
            this.what = what;
            this.socket = socket;
            this.release = new Release(socket, null);
        }

        public boolean isDone() { synchronized (mon) { return finished; } }

        public boolean isCancelled() { synchronized (mon) { return cancelled; } }

        public String what() { return what; }
    }

    /**
     * Liberação de UM recurso: close() executado no máximo uma vez (quem chegar depois volta na hora, sem repetir). {@code done}
     * só vira true quando o close() do alvo RETORNOU; {@code owed} = o fechamento é devido (operação abandonada/cancelada) e a
     * instância não pode iniciar nada novo até ele concluir.
     */
    public static final class Release implements Closeable {
        private final Closeable target;
        private final AtomicInteger orphans;   // contador da instância (liberação avulsa) ou null (a de uma Flight)
        private final AtomicBoolean claimed = new AtomicBoolean();
        volatile boolean owed, done;

        Release(Closeable target, AtomicInteger orphans) {
            this.target = target;
            this.orphans = orphans;
        }

        @Override public void close() {
            if (!claimed.compareAndSet(false, true)) return;
            try {
                quietClose(target);
            } finally {
                synchronized (this) { done = true; notifyAll(); }
                if (orphans != null) orphans.decrementAndGet();
            }
        }

        public boolean isDone() { return done; }

        /** Fechamento devido e ainda não retornado. */
        public boolean isPending() { return owed && !done; }

        boolean awaitDone(long ms) {
            long end = System.nanoTime() + Math.max(ms, 0L) * 1_000_000L;
            synchronized (this) {
                while (!done) {
                    long rem = (end - System.nanoTime()) / 1_000_000L;
                    if (rem <= 0) return false;
                    try {
                        wait(rem);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return done;
                    }
                }
                return true;
            }
        }
    }

    /** Onde roda a thread fechadora (única por instância). */
    public interface Spawner {
        void spawn(Runnable r, String name);
    }

    /** Produção: thread daemon própria (close() na GOC pode bloquear). */
    public static final Spawner THREAD_SPAWNER = new Spawner() {
        @Override public void spawn(Runnable r, String name) {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            t.start();
        }
    };

    /** Determinístico: executa na hora, na thread que pede (testes e API estática antiga). */
    public static final Spawner INLINE_SPAWNER = new Spawner() {
        @Override public void spawn(Runnable r, String name) { r.run(); }
    };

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

    /** Teto de espera da thread de coleta por um close avulso (Transport.close); não é prazo de connect. */
    public static final long CLOSE_WAIT_MS = 300;

    private final Env env;
    private final long abortGraceMs;
    private final Spawner spawner;
    private Flight pending;          // operação em curso OU abandonada ainda viva (ou com close devido); protegido por this
    private int started, refused;
    private final Object closerLock = new Object();
    private final ArrayDeque<Release> closeQueue = new ArrayDeque<>();   // protegido por closerLock
    private boolean closerRunning;                                       // idem: no máximo UMA thread fechadora
    private final AtomicInteger orphans = new AtomicInteger();           // closes avulsos ainda não retornados

    /** Produção: worker persistente + fechador em thread própria. */
    public TimedConnect() { this(newWorkerEnv(), ABORT_GRACE_MS, THREAD_SPAWNER); }

    /** Testes/legado: fechamento inline (determinístico). */
    public TimedConnect(Env env) { this(env, ABORT_GRACE_MS, INLINE_SPAWNER); }

    public TimedConnect(Env env, long abortGraceMs) { this(env, abortGraceMs, INLINE_SPAWNER); }

    public TimedConnect(Env env, long abortGraceMs, Spawner spawner) {
        this.env = env;
        this.abortGraceMs = abortGraceMs;
        this.spawner = spawner;
    }

    private boolean blockedLocked() {
        return (pending != null && (!pending.isDone() || pending.release.isPending())) || orphans.get() > 0;
    }

    /** Há operação abandonada ainda sem voltar OU close devido ainda sem retornar (BLOCKED)? */
    public synchronized boolean isBlocked() { return blockedLocked(); }

    /** Um close devido (cancelamento/abandono ou avulso) ainda não retornou? */
    public synchronized boolean isClosePending() {
        return (pending != null && pending.release.isPending()) || orphans.get() > 0;
    }

    /** Descrição da operação pendente (ex.: "conectar"); null se livre. */
    public synchronized String pendingWhat() {
        if (!blockedLocked()) return null;
        return pending != null && (!pending.isDone() || pending.release.isPending()) ? pending.what : "fechar";
    }

    /** Agenda o close devido na ÚNICA thread fechadora: fila + um thread, nunca uma thread por pedido. */
    private void schedule(Release r) {
        boolean spawn;
        synchronized (closerLock) {
            closeQueue.add(r);
            spawn = !closerRunning;
            if (spawn) closerRunning = true;
        }
        if (!spawn) return;
        Runnable loop = new Runnable() {
            @Override public void run() {
                while (true) {
                    Release next;
                    synchronized (closerLock) {
                        next = closeQueue.poll();
                        if (next == null) { closerRunning = false; return; }
                    }
                    try {
                        next.close();
                    } catch (RuntimeException ignored) {   // o laço continua; Release já marcou done no finally
                    } catch (Error e) {                    // o fechador vai morrer: libera a vaga e sobe outro se ainda há fila
                        synchronized (closerLock) { closerRunning = false; }
                        reschedule();
                        throw e;
                    }
                }
            }
        };
        try {
            spawner.spawn(loop, "obd-bt-closer");
        } catch (Throwable t) {                 // sem thread: último recurso, na thread atual (nunca perder o close)
            loop.run();
        }
    }

    /** Depois de um Error no fechador: se ainda há fila, sobe outro fechador (a instância não pode ficar BLOCKED para sempre). */
    private void reschedule() {
        Release r;
        synchronized (closerLock) { r = closeQueue.poll(); }
        if (r != null) schedule(r);
    }

    /**
     * Fecha {@code c} FORA da thread atual (close() na GOC pode bloquear), mantendo a instância BLOCKED até retornar. Espera no
     * máximo {@code waitMs} (0 = não espera) e devolve se o close já retornou. Para recursos sem Flight (transporte, socket novo).
     */
    public boolean closeDetached(Closeable c, long waitMs) {
        if (c == null) return true;
        Release r = new Release(c, orphans);
        orphans.incrementAndGet();
        r.owed = true;
        schedule(r);
        return waitMs > 0 ? r.awaitDone(waitMs) : r.done;
    }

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
            f.release.owed = true;   // close devido: a instância fica BLOCKED até ele RETORNAR (não só até ser pedido)
            f.mon.notifyAll();
        }
        return f.release;            // close() uma vez só: o fechador da instância e o do provedor não duplicam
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
            if (blockedLocked()) {
                refused++;
                String w = pending != null && (!pending.isDone() || pending.release.isPending()) ? pending.what : "fechar";
                throw new Failure("operacao anterior ainda pendente (" + w + "): nada novo iniciado",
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
                    if (closeLate) f.release.owed = true;
                    f.mon.notifyAll();
                }
                if (closeLate) f.release.close();   // chegou tarde: libera o SPP nesta thread já abandonada (fora do monitor)
            }
        };
        try {
            env.start(body, "obd-bt-" + what);
        } catch (Throwable t) {
            synchronized (f.mon) {
                f.finished = true;
                f.release.owed = true;
                f.mon.notifyAll();
            }
            schedule(f.release);                 // a pendente só deixa de bloquear quando o close retornar
            throw new ObdException.Transport("nao foi possivel iniciar a operacao de socket (" + what + "): " + t, t);
        }
        boolean done = env.await(f, Math.max(timeoutMs, 1L));
        if (!done) {
            boolean cancelled = Thread.currentThread().isInterrupted() || f.isCancelled();   // reloadObd/close/chamada: não é prazo esgotado
            synchronized (f.mon) {
                f.abandoned = !f.finished;
                if (f.abandoned) f.release.owed = true;
            }
            if (f.abandoned) {
                schedule(f.release);      // a única forma de abortar vem de OUTRA thread; a de coleta NUNCA fica presa no close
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
            synchronized (f.mon) { f.release.owed = true; }
            schedule(f.release);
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
        new TimedConnect(SYSTEM_ENV, 0, INLINE_SPAWNER).call(connect, socket, timeoutMs, what);
    }

    static void quietClose(Closeable c) {
        try { c.close(); } catch (IOException ignored) { /* nada */ } catch (RuntimeException ignored) { /* nada */ }
    }
}
