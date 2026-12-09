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
 * <p>FAIL-CLOSED (decisão do usuário 2026-12-09): QUALQUER falha em adquirir/verificar a trava (bind que não seja EADDRINUSE, exceção,
 * processo legado detectado) BLOQUEIA o OBD e a escrita de viagem ({@link #mayRun()} só é true para {@link State#OWNER}). Só OBD e
 * viagem dependem deste estado: UI, rádio, Android Auto, mapa e a leitura NWD CAN seguem ativos. Recuperação automática: nova
 * tentativa com recuo limitado em falha (2 s, 4 s, 8 s, 16 s, {@link #MAX_BACKOFF_MS}); ao recuperar o dono é o fluxo existente
 * (gravador recarregado em {@code MyTripService}). Diagnóstico: {@link #diagnostics()} (estado, causa, tentativas, última falha) e
 * log {@code 308os.owner} a cada MUDANÇA de estado/causa (não a cada tentativa).
 *
 * <p>Limites: (1) a trava só protege entre processos COM ela: um órfão de versão anterior (sem ela, ex. vc27) é visto apenas pela
 * detecção BEST-EFFORT {@link LegacyDetector} ({@link LegacyProcessDetector}: ActivityManager, só o mesmo UID no API 25, só o que o
 * AMS rastreia). Quem a detecta mantém a trava (os outros flavors não disputam o adaptador com o órfão) mas fica em
 * {@link State#LEGACY_PROCESS}. Sem contexto ou com a detecção falhando, a checagem fica "não verificada" (diagnóstico) e NÃO bloqueia
 * (a detecção não é a trava). Nunca mata processo. (2) NÃO_TESTADO_AVD / NÃO_TESTADO_CARRO: o comportamento do bind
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
    /** Teto do recuo entre tentativas depois de falha do mecanismo / processo legado (retryMs dobrando até aqui). */
    public static final long MAX_BACKOFF_MS = 30_000;

    public enum State {
        /** Este processo tem a trava (e nenhum processo legado visto): pode abrir o adaptador e gravar viagem. */
        OWNER,
        /** Outro processo tem a trava: nada de socket nem de escrita. */
        OTHER_INSTANCE,
        /** Liberado para atualização (PREPARE): nada roda e não retoma sozinho até {@link #resume()}. */
        SUSPENDED,
        /** O mecanismo falhou (não é disputa): FAIL-CLOSED, OBD e viagem bloqueados; tenta de novo com recuo limitado. */
        UNAVAILABLE,
        /** Outro processo do mesmo pacote, sem a trava (legado), foi visto: OBD e viagem bloqueados (a trava é mantida). */
        LEGACY_PROCESS
    }

    /** Detecção best-effort de processo legado: null = nenhum visto; "pid N" = encontrado; exceção = detecção não verificada. */
    public interface LegacyDetector { String findLegacy(); }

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
    // diagnóstico / recuo (O-08 fail-closed)
    private MonoClock wall = new MonoClock() { @Override public long nowMs() { return System.currentTimeMillis(); } };
    private volatile LegacyDetector legacy;
    private boolean tried, needsLegacyCheck;
    private long lastLegacyTry = Long.MIN_VALUE, lastFailureWallMs;
    private int attempts, failures, totalFailures;
    private String failureCause, legacyDesc, legacyCheck = "não verificado (sem contexto)";
    private State loggedState;
    private String loggedWhy;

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

    /** Liga a detecção de processo legado (best-effort; idempotente: o primeiro detector ganha). Sem contexto a checagem fica "não verificada". */
    public void attachContext(android.content.Context c) {
        if (c == null || legacy != null) return;
        legacy = LegacyProcessDetector.forContext(c);
    }

    /** Detector explícito (testes). */
    public synchronized void setLegacyDetector(LegacyDetector d) { legacy = d; }

    /** Relógio civil só para o carimbo da última falha (testes). */
    synchronized void setWallClockForTest(MonoClock w) { wall = w; }

    /** Recuo para a próxima tentativa depois de {@code f} falhas seguidas: retryMs dobrando (2, 4, 8, 16 s) até {@link #MAX_BACKOFF_MS}. */
    static long backoffMs(long retryMs, int f) {
        long d = retryMs;
        for (int i = 1; i < f; i++) {
            d = Math.min(d * 2, MAX_BACKOFF_MS);
            if (d >= MAX_BACKOFF_MS) break;
        }
        return Math.min(Math.max(d, retryMs), Math.max(MAX_BACKOFF_MS, retryMs));
    }

    /** Estado atual; tenta obter a trava se ainda não é dono (no máximo uma tentativa por recuo: {@code retryMs}, ou o recuo limitado em falha). */
    public synchronized State state() {
        long now = clock.nowMs();
        if (suspended && now - suspendedAt > SUSPEND_MAX_MS && now - suspendedAt >= 0) {
            suspended = false;   // PREPARE sem CANCEL: não fica sem OBD/viagem para sempre
            lastTry = Long.MIN_VALUE;
        }
        if (suspended) return State.SUSPENDED;
        if (handle != null) {
            if (yieldsToWanter && want != null && (lastWantCheck == Long.MIN_VALUE || now - lastWantCheck < 0 || now - lastWantCheck >= retryMs)) {
                lastWantCheck = now;
                if (wantedByOther()) {   // o launcher quer a trava: o eval a devolve (e não a retoma enquanto ele a quiser)
                    closeQuietly(handle);
                    handle = null;
                    needsLegacyCheck = false;
                    failures = 0;
                    lastTry = now;
                    return setState(State.OTHER_INSTANCE, MSG_OTHER);
                }
            }
            if (needsLegacyCheck && dueSince(lastLegacyTry, now, legacyDelay())) {
                lastLegacyTry = now;
                String lg = detectLegacy();
                if (lg == null) {
                    needsLegacyCheck = false;
                    legacyDesc = null;
                    failures = 0;
                    return setState(State.OWNER, "dono do OBD");
                }
                legacyDesc = lg;
                noteFailure("processo legado " + lg);
                return setState(State.LEGACY_PROCESS, "processo legado " + lg);
            }
            return needsLegacyCheck ? State.LEGACY_PROCESS : State.OWNER;
        }
        long delay = cached == State.UNAVAILABLE ? backoffMs(retryMs, failures) : retryMs;
        if (tried && !dueSince(lastTry, now, delay)) return cached;
        lastTry = now;
        tried = true;
        if (yieldsToWanter && want != null && wantedByOther()) {
            return setState(State.OTHER_INSTANCE, MSG_OTHER);
        }
        attempts++;
        try {
            Handle h = backend.tryBind();
            error = null;
            if (h != null) {
                handle = h;
                closeQuietly(wantHandle);   // já é dono: não "quer" mais
                wantHandle = null;
                needsLegacyCheck = true;    // a trava vale, mas só vira OWNER depois da checagem de processo legado
                lastLegacyTry = Long.MIN_VALUE;
                return state();
            }
            failures = 0;   // o mecanismo funciona: há outro dono
            if (want != null && !yieldsToWanter && wantHandle == null) wantHandle = bindQuietly(want);   // launcher: sinaliza que quer
            return setState(State.OTHER_INSTANCE, MSG_OTHER);
        } catch (IOException | RuntimeException | LinkageError e) {
            String msg = e.getClass().getSimpleName() + ": " + e.getMessage();
            error = msg;
            noteFailure(msg);
            return setState(State.UNAVAILABLE, msg);
        }
    }

    private static boolean dueSince(long last, long now, long delay) {
        return last == Long.MIN_VALUE || now - last < 0 || now - last >= delay;
    }

    private long legacyDelay() { return failures > 0 ? backoffMs(retryMs, failures) : retryMs; }

    private void noteFailure(String cause) {
        failures++;
        totalFailures++;
        failureCause = cause;
        lastFailureWallMs = wall.nowMs();
    }

    /** Fixa o estado em cache e registra no log SÓ a mudança de estado/causa (nunca a cada tentativa). */
    private State setState(State s, String why) {
        cached = s;
        if (s != loggedState || !String.valueOf(why).equals(loggedWhy)) {
            String m = "trava de dono: " + s + (why == null ? "" : " (" + why + ")")
                    + (s == State.UNAVAILABLE || s == State.LEGACY_PROCESS ? " -> OBD e viagem BLOQUEADOS (fail-closed)" : "");
            if (s == State.UNAVAILABLE || s == State.LEGACY_PROCESS) Log.w(TAG, m);
            else Log.i(TAG, m);
            loggedState = s;
            loggedWhy = why;
        }
        return s;
    }

    /** Processo legado visto? Falha da detecção ou ausência de contexto = "não verificado" (diagnóstico) e NÃO bloqueia. */
    private String detectLegacy() {
        LegacyDetector d = legacy;
        if (d == null) {
            legacyCheck = "não verificado (sem contexto)";
            return null;
        }
        try {
            String r = d.findLegacy();
            legacyCheck = r == null ? "nenhum processo legado visto (best-effort: API 25 só vê o mesmo UID)" : "legado visto: " + r;
            return r;
        } catch (RuntimeException | LinkageError e) {
            legacyCheck = "não verificado (" + e.getClass().getSimpleName() + ")";
            return null;
        }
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

    /** Pode abrir o adaptador / gravar viagem? SÓ o dono (FAIL-CLOSED: falha do mecanismo e processo legado bloqueiam). */
    public boolean mayRun() { return state() == State.OWNER; }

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
        needsLegacyCheck = false;
        cached = State.OTHER_INSTANCE;
        lastTry = Long.MIN_VALUE;
        closeQuietly(h);
        closeQuietly(wantHandle);
        wantHandle = null;
    }

    /** CANCEL: sai da suspensão e tenta obter a trava já (zera o recuo de falhas). */
    public State resume() {
        synchronized (this) {
            suspended = false;
            lastTry = Long.MIN_VALUE;
            failures = 0;
            if (handle != null) {   // ainda dono: revalida o processo legado
                needsLegacyCheck = true;
                lastLegacyTry = Long.MIN_VALUE;
            }
        }
        return state();
    }

    public synchronized boolean isSuspended() { return suspended; }

    /**
     * Texto curto de estado para a tela do OBD / linha do PC; sem dado fictício. ESTÁVEL entre tentativas (sem contadores): o provedor
     * republica e loga quando ele muda; contadores ficam em {@link #diagnostics()}.
     */
    public synchronized String reason() {
        if (suspended) return "OBD liberado para atualização";
        switch (cached) {
            case OTHER_INSTANCE: return MSG_OTHER;
            case UNAVAILABLE: return "trava de dono indisponível (" + error + "): OBD e viagem bloqueados";
            case LEGACY_PROCESS: return "processo legado " + (legacyDesc == null ? "?" : legacyDesc) + " (sem trava): OBD e viagem bloqueados";
            default: return "dono do OBD";
        }
    }

    /** Fotografia do estado para o diagnóstico (NÃO tenta adquirir nada: só lê o que já foi observado). */
    public static final class Diag {
        public final State state;
        public final boolean suspended, blocked, tried;
        public final String cause, legacyCheck;
        /** Falhas seguidas (zera ao recuperar), falhas desde o início, tentativas de bind. */
        public final int failures, totalFailures, attempts;
        /** Hora civil da última falha (0 = nenhuma) e ms até a próxima tentativa (-1 = não se aplica). */
        public final long lastFailureWallMs, nextRetryInMs;

        Diag(State state, boolean suspended, boolean blocked, boolean tried, String cause, String legacyCheck, int failures,
             int totalFailures, int attempts, long lastFailureWallMs, long nextRetryInMs) {
            this.state = state;
            this.suspended = suspended;
            this.blocked = blocked;
            this.tried = tried;
            this.cause = cause;
            this.legacyCheck = legacyCheck;
            this.failures = failures;
            this.totalFailures = totalFailures;
            this.attempts = attempts;
            this.lastFailureWallMs = lastFailureWallMs;
            this.nextRetryInMs = nextRetryInMs;
        }

        /** Texto de diagnóstico (várias linhas, pt-BR). */
        public String text() {
            StringBuilder b = new StringBuilder();
            b.append("Trava OBD: ");
            if (suspended) b.append("LIBERADA para atualização (PREPARE)");
            else if (!tried) b.append("ainda não verificada");
            else if (state == State.OWNER) b.append("dono (OBD e viagem liberados)");
            else if (state == State.OTHER_INSTANCE) b.append("outra instância é dona (OBD e viagem bloqueados)");
            else if (state == State.LEGACY_PROCESS) b.append("BLOQUEADA: processo legado");
            else b.append("BLOQUEADA: mecanismo indisponível (fail-closed)");
            if (cause != null && (state == State.UNAVAILABLE || state == State.LEGACY_PROCESS)) b.append(" · causa: ").append(cause);
            b.append('\n').append("Tentativas ").append(attempts).append(" · falhas ").append(totalFailures)
                    .append(" (seguidas ").append(failures).append(')');
            if (lastFailureWallMs > 0) {
                b.append(" · última falha ").append(new java.text.SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new java.util.Date(lastFailureWallMs)));
            }
            if (!suspended && nextRetryInMs >= 0 && state != State.OWNER) b.append(" · próxima tentativa em ").append((nextRetryInMs + 999) / 1000).append(" s");
            b.append('\n').append("Processo legado: ").append(legacyCheck);
            return b.toString();
        }
    }

    public synchronized Diag diagnostics() {
        long next = -1;
        if (tried && lastTry != Long.MIN_VALUE && !suspended) {
            long delay = cached == State.UNAVAILABLE ? backoffMs(retryMs, failures) : cached == State.LEGACY_PROCESS ? legacyDelay() : retryMs;
            long base = cached == State.LEGACY_PROCESS && lastLegacyTry != Long.MIN_VALUE ? lastLegacyTry : lastTry;
            next = Math.max(0, base + delay - clock.nowMs());
        }
        boolean blocked = suspended || cached != State.OWNER;
        return new Diag(cached, suspended, blocked, tried, failureCause, legacyCheck, failures, totalFailures, attempts, lastFailureWallMs, next);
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
