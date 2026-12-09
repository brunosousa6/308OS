package br.os308.shell.vehicle;

import android.util.Log;

import java.io.IOException;
import java.util.Locale;

/**
 * Dono único do OBD/viagem ENTRE PROCESSOS (O-08). Campo 2026-12-08: um processo vc27 órfão de {@code br.os308.shell} sobreviveu ao
 * {@code install -r}, disputou o ELM327 e gravou viagens em dobro. Um singleton Java não protege contra 2 processos, nem contra os
 * dois flavors (launcher {@code br.os308.shell} e eval {@code br.os308.shell.eval}: UIDs diferentes, o MESMO código de {@code main}
 * faz polling OBD e grava viagem nos dois).
 *
 * <p>Mecanismo (impl. Android, {@link AndroidBackend}): {@code LocalServerSocket} em namespace ABSTRATO com nome fixo
 * ({@link #SOCKET_NAME}), só com bind (nunca {@code accept}). O kernel recusa o 2º bind do mesmo nome (EADDRINUSE) para QUALQUER uid
 * e libera o nome quando o último descritor fecha, inclusive na morte do processo: nenhum lock órfão e nenhum arquivo de trava.
 *
 * <p>Política (pura, testada em JVM com {@link Backend} falso): quem NÃO obtém a trava não abre socket SPP/TCP nem escreve viagem e
 * mostra "{@value #MSG_OTHER}" (sem dado fictício). Quem não é dono tenta de novo a cada {@link #RETRY_MS}: é assim que a instância
 * seguinte assume depois de o dono morrer. {@link #suspend()} (PREPARE_UPDATE) para tudo na hora e impede a retomada automática;
 * {@link #releaseHandle()} só então devolve a trava para o processo novo; {@link #resume()} (CANCEL) tenta de novo.
 *
 * <p>Prioridade: o launcher ({@code IS_LAUNCHER}) vence o eval. Quem é launcher e não obtém a trava liga um segundo nome abstrato
 * ({@link #WANT_NAME}); o eval, se dono, vê o nome ocupado, devolve a trava e não a toma de volta enquanto o nome existir (sem isso um
 * eval esquecido em segundo plano, que segue com o polling, roubaria a trava no deploy do launcher). {@link #suspend()} tem validade
 * ({@link #SUSPEND_MAX_MS}): um PREPARE sem CANCEL não deixa o processo sem OBD/viagem para sempre.
 *
 * <p>Limites: (1) só protege entre processos COM esta trava: um órfão de versão anterior (sem ela, ex. vc27) não é visto.
 * (2) Falha do mecanismo (não EADDRINUSE, ex. negação do SELinux) = {@link State#UNAVAILABLE}: segue sem trava (fail-open, mantém o
 * comportamento de antes) e o estado fica explícito no diagnóstico. (3) NÃO_TESTADO_AVD / NÃO_TESTADO_CARRO: o comportamento do bind
 * abstrato sob SELinux enforcing no API 25, o texto do erro de EADDRINUSE e a herança do descritor por filhos (logcat) não foram
 * exercitados fora da JVM. {@code Os.fcntlInt} é API 30: o descritor NÃO recebe FD_CLOEXEC aqui; se o logcat filho do NwdTripLog
 * herdasse o descritor, o nome sobreviveria à morte do app (risco NÃO_TESTADO_CARRO; o Runtime.exec do Android fecha os descritores
 * não padrão no filho, PROVÁVEL).
 */
public final class ObdOwnership {
    private static final String TAG = "308os.owner";
    /** Nome fixo no namespace abstrato (sem arquivo no disco); o mesmo para launcher e eval. */
    public static final String SOCKET_NAME = "br.os308.obd.owner";
    public static final String MSG_OTHER = "OBD em uso por outra instância";
    /** Segundo nome abstrato: "o launcher quer a trava" (só o launcher o liga, enquanto não for dono). */
    public static final String WANT_NAME = "br.os308.obd.want";
    public static final long RETRY_MS = 2_000;
    /** Validade da suspensão do PREPARE sem CANCEL (o deploy leva segundos; passado isto o processo volta a tentar). */
    public static final long SUSPEND_MAX_MS = 10 * 60_000L;

    public enum State {
        /** Este processo tem a trava: pode abrir o adaptador e gravar viagem. */
        OWNER,
        /** Outro processo tem a trava: nada de socket nem de escrita. */
        OTHER_INSTANCE,
        /** Liberado para atualização (PREPARE): nada roda e não retoma sozinho até {@link #resume()}. */
        SUSPENDED,
        /** O mecanismo falhou (não é disputa): segue SEM trava (fail-open). */
        UNAVAILABLE
    }

    /** Trava obtida; {@link #close()} a devolve (idempotente). */
    public interface Handle { void close(); }

    /** Tenta obter a trava: Handle = obtida; null = outro dono; IOException/RuntimeException = mecanismo indisponível. */
    public interface Backend { Handle tryBind() throws IOException; }

    private final Backend backend, want;
    private final boolean yieldsToWanter;
    private final MonoClock clock;
    private final long retryMs;
    private Handle handle, wantHandle;
    private boolean suspended;
    private long suspendedAt, lastTry = Long.MIN_VALUE, lastWantCheck = Long.MIN_VALUE;
    private State cached = State.OTHER_INSTANCE;
    private String error;

    public ObdOwnership(Backend backend, MonoClock clock, long retryMs) { this(backend, null, false, clock, retryMs); }

    /** {@code want} = segundo nome (null = sem prioridade); {@code yieldsToWanter} = true no eval (cede ao launcher), false no launcher. */
    public ObdOwnership(Backend backend, Backend want, boolean yieldsToWanter, MonoClock clock, long retryMs) {
        this.backend = backend;
        this.want = want;
        this.yieldsToWanter = yieldsToWanter;
        this.clock = clock == null ? MonoClock.SYSTEM : clock;
        this.retryMs = retryMs;
    }

    private static volatile ObdOwnership shared;

    /** Trava do processo (todos os provedores, o gravador de viagem e os receivers compartilham esta). */
    public static ObdOwnership get() {
        ObdOwnership s = shared;
        if (s == null) {
            synchronized (ObdOwnership.class) {
                if (shared == null) {
                    shared = new ObdOwnership(new AndroidBackend(SOCKET_NAME), new AndroidBackend(WANT_NAME),
                            !br.os308.shell.BuildConfig.IS_LAUNCHER, MonoClock.SYSTEM, RETRY_MS);
                }
                s = shared;
            }
        }
        return s;
    }

    /** Testes: troca a instância do processo (null = volta ao padrão). */
    public static void setSharedForTest(ObdOwnership o) { shared = o; }

    /** Estado atual; tenta obter a trava se ainda não é dono (no máximo uma tentativa por {@code retryMs}). */
    public synchronized State state() {
        long now = clock.nowMs();
        if (suspended && now - suspendedAt > SUSPEND_MAX_MS && now - suspendedAt >= 0) {
            suspended = false;   // PREPARE sem CANCEL: não fica sem OBD/viagem para sempre
            lastTry = Long.MIN_VALUE;
        }
        if (suspended) return State.SUSPENDED;
        boolean due = lastTry == Long.MIN_VALUE || now - lastTry < 0 || now - lastTry >= retryMs;
        if (handle != null) {
            if (yieldsToWanter && want != null && (lastWantCheck == Long.MIN_VALUE || now - lastWantCheck < 0 || now - lastWantCheck >= retryMs)) {
                lastWantCheck = now;
                if (wantedByOther()) {   // o launcher quer a trava: o eval a devolve (e não a retoma enquanto ele a quiser)
                    closeQuietly(handle);
                    handle = null;
                    cached = State.OTHER_INSTANCE;
                    lastTry = now;
                    return cached;
                }
            }
            return State.OWNER;
        }
        if (!due) return cached;
        lastTry = now;
        if (yieldsToWanter && want != null && wantedByOther()) {
            cached = State.OTHER_INSTANCE;
            return cached;
        }
        try {
            Handle h = backend.tryBind();
            error = null;
            if (h != null) {
                handle = h;
                cached = State.OWNER;
                closeQuietly(wantHandle);   // já é dono: não "quer" mais
                wantHandle = null;
            } else {
                cached = State.OTHER_INSTANCE;
                if (want != null && !yieldsToWanter && wantHandle == null) wantHandle = bindQuietly(want);   // launcher: sinaliza que quer
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            String msg = e.getClass().getSimpleName() + ": " + e.getMessage();
            if (cached != State.UNAVAILABLE || !msg.equals(error)) Log.w(TAG, "trava de dono indisponível, seguindo sem ela: " + msg);
            error = msg;
            cached = State.UNAVAILABLE;
        }
        return cached;
    }

    /** Alguém (o launcher) tem o nome "quer"? Testa fazendo o bind e devolvendo-o na hora. */
    private boolean wantedByOther() {
        try {
            Handle h = want.tryBind();
            if (h == null) return true;
            closeQuietly(h);
            return false;
        } catch (IOException | RuntimeException | LinkageError e) {
            return false;   // sem o mecanismo não há prioridade: nada a ceder
        }
    }

    private Handle bindQuietly(Backend b) {
        try { return b.tryBind(); } catch (IOException | RuntimeException | LinkageError e) { return null; }
    }

    private static void closeQuietly(Handle h) {
        if (h == null) return;
        try { h.close(); } catch (RuntimeException e) { Log.w(TAG, "fechar trava: " + e); }
    }

    /** Pode abrir o adaptador / gravar viagem? Dono, ou mecanismo indisponível (fail-open). */
    public boolean mayRun() {
        State s = state();
        return s == State.OWNER || s == State.UNAVAILABLE;
    }

    /** Fase 1 do PREPARE: para OBD e viagem agora, sem devolver a trava (o processo novo só a toma na fase 2). */
    public synchronized void suspend() {
        suspended = true;
        suspendedAt = clock.nowMs();
        closeQuietly(wantHandle);
        wantHandle = null;
    }

    /** Fase 2: devolve a trava (depois do socket fechado e do backup). Continua suspenso até {@link #resume()}. */
    public synchronized void releaseHandle() {
        Handle h = handle;
        handle = null;
        cached = State.OTHER_INSTANCE;
        lastTry = Long.MIN_VALUE;
        closeQuietly(h);
        closeQuietly(wantHandle);
        wantHandle = null;
    }

    /** CANCEL: sai da suspensão e tenta obter a trava já. */
    public State resume() {
        synchronized (this) {
            suspended = false;
            lastTry = Long.MIN_VALUE;
        }
        return state();
    }

    public synchronized boolean isSuspended() { return suspended; }

    /** Texto de estado para a tela de diagnóstico / linha do PC; sem dado fictício. */
    public synchronized String reason() {
        if (suspended) return "OBD liberado para atualização";
        switch (cached) {
            case OTHER_INSTANCE: return MSG_OTHER;
            case UNAVAILABLE: return "trava de dono indisponível (" + error + "): sem proteção entre processos";
            default: return "dono do OBD";
        }
    }

    // ------------------------------------------------------------------ implementação Android (NÃO_TESTADO_AVD / NÃO_TESTADO_CARRO)

    /** {@code LocalServerSocket} abstrato. A JVM de teste não a exercita (o stub devolveria "dono" sempre): use um {@link Backend} falso. */
    static final class AndroidBackend implements Backend {
        private final String name;

        AndroidBackend(String name) { this.name = name; }

        @Override public Handle tryBind() throws IOException {
            final android.net.LocalServerSocket s;
            try {
                s = new android.net.LocalServerSocket(name);
            } catch (IOException e) {
                if (looksInUse(e.getMessage())) return null;   // EADDRINUSE = há dono; outra mensagem = mecanismo indisponível
                throw e;   // (sem sonda por connect: o dono nunca chama accept(), a fila encheria e o connect bloquearia)
            }
            return new Handle() {
                @Override public void close() {
                    try { s.close(); } catch (IOException ignored) { /* já fechado */ }
                }
            };
        }

        static boolean looksInUse(String msg) {
            if (msg == null) return false;
            String m = msg.toLowerCase(Locale.ROOT);
            return m.contains("address already in use") || m.contains("eaddrinuse");
        }
    }
}
