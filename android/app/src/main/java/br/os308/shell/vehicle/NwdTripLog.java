package br.os308.shell.vehicle;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Calendar;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import br.os308.shell.core.KeyValueStore;

/**
 * Lê do logcat SÓ a tag CAN da NWD: os quadros do computador de bordo original (Raise, formato FD, ver {@link NwdTripFrame}).
 * Somente leitura: não envia nada à caixa CAN nem muda configuração. Liga por padrão quando READ_LOGS está concedida (pm grant)
 * e o log da NWD está ligado (canapp_debug=1). Thread própria; se o logcat morrer, reinicia com recuo (1 s até 30 s).
 *
 * <p>Ciclo de vida (revisão externa 2026-12-06): UMA instância do leitor e UM processo logcat por vez ({@link ProcessSlot}: o
 * anterior é destruído e confirmado morto antes de iniciar outro; processo abandonado é detectado). O logcat roda com
 * {@code -v time} (suportado: o binário do firmware K2001N lista time/epoch/year/UTC/usec; {@code -c} NÃO é usado) e cada linha
 * traz a hora do log: linhas anteriores ao início da sessão (backlog que o {@code -T 1} repete) são {@code pre_sessao} e
 * descartadas, nunca ganham hora nova. A validade do quadro é monotônica (store); a hora civil só persiste/rotula. Salto do
 * relógio civil durante a sessão reinicia a sessão (id novo; quadros da sessão antiga são recusados pelo store).
 */
public final class NwdTripLog {
    public static final String KEY = "nwd_trip_log";
    private static Loop loop;
    private static Thread thread;

    private NwdTripLog() {}

    /**
     * Observador dos quadros FD ACEITOS (já lidos por este leitor; sem nova leitura, sem escrita no barramento). null = nenhum. Quem
     * observa NÃO muda o que o store/BoardModel recebem; uma falha dele nunca derruba o leitor.
     */
    public interface FrameTap {
        /** Quadro aceito: hex íntegro, instante monotônico estimado da publicação (base {@link MonoClock#ELAPSED}), hora civil da linha. */
        void onFrame(String hex, long pubMono, long wallMs, boolean simulated);

        /** O leitor foi parado (a fonte deixou de entregar). */
        void onReaderStopped();
    }

    private static volatile FrameTap tap;

    public static void setFrameTap(FrameTap t) { tap = t; }

    public static boolean granted(Context c) {
        return c.checkPermission("android.permission.READ_LOGS", android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED;
    }

    /** O usuário quer a leitura: escolha explícita, senão ligada quando a permissão existe. */
    public static boolean wanted(Context c, KeyValueStore prefs) { return prefs.getBool(KEY, granted(c)); }

    public static synchronized boolean running() { return loop != null; }

    public static synchronized void apply(Context c, boolean on) {
        if (!on || !granted(c)) {
            stopLocked();
            return;
        }
        if (loop != null) return;   // instância única do leitor
        loop = new Loop(new LogcatSource(), NwdTripStore.get(), br.os308.shell.core.Emulator.is());
        thread = new Thread(loop, "nwd-trip-log");
        thread.setDaemon(true);
        thread.start();
    }

    private static void stopLocked() {
        if (loop != null) {
            FrameTap t = tap;
            if (t != null) {
                try { t.onReaderStopped(); } catch (RuntimeException e) { android.util.Log.w("308os.nwdtrip", "observador: " + e); }
            }
        }
        if (loop != null) loop.stop();   // só sinaliza e destrói o processo (rápido); quem espera a morte é o próximo open(), em fundo
        loop = null;
        thread = null;
    }

    /** Há um processo logcat nosso ainda vivo (diagnóstico: detecta processo abandonado depois de parar o leitor). */
    public static boolean logcatAlive() { return ProcessSlot.SHARED.alive(); }

    /** Fonte de linhas (o logcat); abstraída para teste. */
    interface Source {
        InputStream open() throws IOException;

        /** Encerra o que {@link #open()} abriu; seguro chamar a qualquer momento e mais de uma vez. */
        void close();
    }

    /** Cria o processo (injetável nos testes; produção usa ProcessBuilder). */
    interface Launcher {
        Process launch(String[] cmd) throws IOException;
    }

    /**
     * No máximo UM processo logcat do app. {@link #reap} destrói o anterior e espera (limitado, só API 25: {@code destroy()} +
     * polling de {@code exitValue()}; waitFor com prazo/isAlive/destroyForcibly são API 26+).
     */
    static final class ProcessSlot {
        static final ProcessSlot SHARED = new ProcessSlot();
        private Process live;

        synchronized void adopt(Process p) { live = p; }

        synchronized boolean alive() { return live != null && !exited(live); }

        /** Destrói o processo anterior e confirma a morte em até {@code waitMs}; false = ainda vivo (nada novo deve iniciar). */
        synchronized boolean reap(long waitMs) {
            if (live == null) return true;
            live.destroy();
            long end = System.nanoTime() + waitMs * 1_000_000L;
            while (!exited(live)) {
                if (System.nanoTime() >= end) return false;
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return exited(live);
                }
            }
            live = null;
            return true;
        }

        static boolean exited(Process p) {
            try {
                p.exitValue();
                return true;
            } catch (IllegalThreadStateException stillRunning) {
                return false;
            }
        }
    }

    static final class LogcatSource implements Source {
        static final String[] CMD = {"logcat", "-v", "time", "-T", "1", "-s", "CAN:V", "Can:V"};   // a NWD logava CAN (06/12) e hoje loga Can (10/12): o filtro do logcat diferencia maiúsculas
        static final long REAP_MS = 2000;
        private final String[] cmd;
        private final Launcher launcher;
        private final ProcessSlot slot;
        private volatile Process p;
        private final Object openLock = new Object();

        LogcatSource() { this(CMD, ProcessSlot.SHARED); }

        /** Outro filtro com vaga própria (ex.: {@link CallLogWatch}): cada vaga tem no máximo um processo. */
        LogcatSource(String[] cmd, ProcessSlot slot) {
            this(cmd, new Launcher() {
                @Override public Process launch(String[] cmd) throws IOException {
                    return new ProcessBuilder(cmd).redirectErrorStream(true).start();
                }
            }, slot);
        }

        LogcatSource(Launcher launcher, ProcessSlot slot) { this(CMD, launcher, slot); }

        LogcatSource(String[] cmd, Launcher launcher, ProcessSlot slot) {
            this.cmd = cmd;
            this.launcher = launcher;
            this.slot = slot;
        }

        @Override public InputStream open() throws IOException {
            synchronized (openLock) {   // só open() usa este monitor: close() (UI thread, via Loop.stop) nunca espera o reap
                if (!slot.reap(REAP_MS)) throw new IOException("processo logcat anterior ainda vivo: nenhum novo e iniciado");
                Process q = launcher.launch(cmd);
                slot.adopt(q);
                p = q;
                return q.getInputStream();
            }
        }

        /** Não bloqueante e sem monitor: só destrói (o próximo open() confirma a morte). */
        @Override public void close() {
            Process q = p;
            p = null;
            if (q != null) q.destroy();
        }
    }

    /** Hora civil em ms. */
    interface WallClock {
        long nowMs();
    }

    static final WallClock SYSTEM_WALL = new WallClock() {
        @Override public long nowMs() { return System.currentTimeMillis(); }
    };

    private static final Pattern STAMP = Pattern.compile("^(?:(\\d{4})-)?(\\d{2})-(\\d{2})\\s+(\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3})");

    /**
     * Hora civil (ms) da linha do {@code logcat -v time} ("MM-dd HH:mm:ss.SSS", com ou sem "yyyy-" na frente); null se a linha
     * não tem hora. Sem ano, usa o de {@code nowWallMs}; resultado mais de 1 dia no futuro = ano anterior (virada dez/jan).
     */
    static Long parseWall(String line, long nowWallMs, TimeZone tz) {
        if (line == null) return null;
        Matcher m = STAMP.matcher(line);
        if (!m.find()) return null;
        try {
            Calendar c = Calendar.getInstance(tz);
            c.setLenient(false);
            c.setTimeInMillis(nowWallMs);
            int year = m.group(1) != null ? Integer.parseInt(m.group(1)) : c.get(Calendar.YEAR);
            long t = at(tz, year, m);
            if (m.group(1) == null && t > nowWallMs + 86_400_000L) t = at(tz, year - 1, m);
            return t;
        } catch (RuntimeException e) {
            return null;   // data impossível (ex.: 02-30)
        }
    }

    private static long at(TimeZone tz, int year, Matcher m) {
        Calendar c = Calendar.getInstance(tz);
        c.setLenient(false);
        c.clear();
        c.set(year, Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)),
                Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6)));
        c.set(Calendar.MILLISECOND, Integer.parseInt(m.group(7)));
        return c.getTimeInMillis();
    }

    /** Aquecimento: só nele a hora da linha decide se é backlog. Depois, o fluxo é ao vivo (o salto de relógio reinicia a sessão). */
    static final long WARMUP_MS = 3000;
    /** Folga entre a hora do log e o início da sessão (relógio civil e logcat têm a mesma fonte, mas há ms de corrida). */
    static final long PRE_SESSION_TOL_MS = 1500;
    /** Diferença entre o avanço civil e o monotônico acima da qual a hora civil é considerada saltada. */
    static final long CLOCK_JUMP_MS = 5000;

    /**
     * true = linha anterior ao início da sessão ({@code pre_sessao}): descartar. Vale SEMPRE que a linha tem hora (backlog
     * entregue tarde, depois do aquecimento, continua sendo backlog); sem hora só é descartada no aquecimento (depois dele vira
     * NO_TIME, tratado na qualidade temporal, nunca corrigido para "agora").
     */
    static boolean preSessao(Long lineWall, long startWall, long sinceStartMono) {
        if (lineWall == null) return sinceStartMono <= WARMUP_MS;
        return lineWall < startWall - PRE_SESSION_TOL_MS;
    }

    /** Laço de leitura com reinício e recuo exponencial. */
    static final class Loop implements Runnable {
        private final Source src;
        private final NwdTripStore store;
        private final boolean simulated;
        private final long minBackoffMs, maxBackoffMs;
        private final MonoClock clock;
        private final WallClock wall;
        private final TimeZone tz;
        private final Object lock = new Object();
        private volatile boolean stop;
        private volatile int starts, accepted, preSession, clockJumps, noTime, future, outOfOrder, speedAccepted, speedRefused;
        private volatile long session;

        Loop(Source src, NwdTripStore store, boolean simulated) { this(src, store, simulated, 1000, 30_000); }

        Loop(Source src, NwdTripStore store, boolean simulated, long minBackoffMs, long maxBackoffMs) {
            this(src, store, simulated, minBackoffMs, maxBackoffMs, MonoClock.ELAPSED, SYSTEM_WALL, TimeZone.getDefault());
        }

        Loop(Source src, NwdTripStore store, boolean simulated, long minBackoffMs, long maxBackoffMs, MonoClock clock,
             WallClock wall, TimeZone tz) {
            this.src = src;
            this.store = store;
            this.simulated = simulated;
            this.minBackoffMs = minBackoffMs;
            this.maxBackoffMs = maxBackoffMs;
            this.clock = clock;
            this.wall = wall;
            this.tz = tz;
        }

        int starts() { return starts; }

        /** Linhas de quadro aceitas / descartadas como pre_sessao / sessões reiniciadas por salto do relógio civil. */
        int accepted() { return accepted; }

        int preSession() { return preSession; }

        int clockJumps() { return clockJumps; }

        /** Linhas recusadas por qualidade temporal: sem hora / hora futura / fora de ordem (ou repetida). */
        int noTime() { return noTime; }

        int future() { return future; }

        int outOfOrder() { return outOfOrder; }

        /** Quadros 0x7D aceitos / recusados por sessão ou qualidade temporal (contadores próprios, fora dos de viagem). */
        int speedAccepted() { return speedAccepted; }

        int speedRefused() { return speedRefused; }

        long sessionId() { return session; }

        void stop() {
            synchronized (lock) {
                stop = true;
                lock.notifyAll();
            }
            src.close();   // não bloqueante
        }

        enum Result { NOT_FRAME, PRE_SESSAO, CLOCK_JUMP, ACCEPTED, REFUSED, NO_TIME, FUTURE, OUT_OF_ORDER, SPEED }

        /** Uma sessão de leitura (um processo logcat): referências de início, id e a decisão por linha (pura, testável). */
        final class Feed {
            final long startMono, startWall, ref;
            /** 0 até {@link #activate()}: só uma sessão ATIVADA (open() bem-sucedido, leitor não parado) sobe a sessão do store. */
            volatile long sid;
            /** Hora (civil) e conteúdo da última linha ACEITA por tipo: linha mais velha ou repetida = ordem invertida/replay. */
            private final long[] lastLineWall = new long[3];
            private final String[] lastLineHex = new String[3];

            Feed(long startMono, long startWall) {
                this.startMono = startMono;
                this.startWall = startWall;
                this.ref = startWall - startMono;   // deslocamento civil-monotônico no início: mudou = relógio civil saltou
            }

            /** Ativa a sessão (id novo no store). false se o leitor já foi parado: não mexe no store. */
            boolean activate() {
                synchronized (lock) {   // o mesmo monitor de stop(): leitor parado nunca sobe a sessão do store
                    if (stop) return false;
                    sid = store.beginSession();
                    session = sid;
                    return true;
                }
            }

            private void refusedProbe() {
                if (CanLatencyProbe.on) CanLatencyProbe.get().onTripRefused();
            }

            private long lastSpeedWall = Long.MIN_VALUE;
            private String lastSpeedHex;

            /**
             * Raise 0x7D (candidato de velocidade, PROVÁVEL): mesmas regras de sessão/hora dos quadros de viagem, destino próprio
             * ({@link RaiseSpeedHub}); não toca o store de viagens nem o FrameTap. Linha que não é 0x7D: NOT_FRAME.
             */
            private Result speedLine(String l, long nowMono, long nowWall) {
                RaiseSpeedFrame sf = RaiseSpeedFrame.fromLog(l);
                if (sf == null) return Result.NOT_FRAME;
                Long lineWall = parseWall(l, nowWall, tz);
                if (preSessao(lineWall, startWall, nowMono - startMono)) { speedRefused++; return Result.PRE_SESSAO; }
                if (lineWall == null) { speedRefused++; return Result.NO_TIME; }
                if (lineWall > nowWall + PRE_SESSION_TOL_MS) { speedRefused++; return Result.FUTURE; }
                if (lastSpeedHex != null && (lineWall < lastSpeedWall || (lineWall == lastSpeedWall && sf.hex.equals(lastSpeedHex)))) {
                    speedRefused++;
                    return Result.OUT_OF_ORDER;
                }
                lastSpeedWall = lineWall;
                lastSpeedHex = sf.hex;
                speedAccepted++;
                long pubMono = nowMono - Math.max(0L, nowWall - lineWall);
                try { RaiseSpeedHub.get().onCandidate(sf.kmh, pubMono, nowMono); }
                catch (RuntimeException e) { android.util.Log.w("308os.nwdtrip", "velocidade: " + e); }
                return Result.SPEED;
            }

            /**
             * C46: tecla 0x20 / aviso 0x3F (os quadros que fazem a NWD abrir a tela CAN) para a lista da tela Caixa CAN. Só
             * exibição: mesma linha que o leitor já leu, nada é enviado, nada é gravado em disco. Sem hora na linha ou
             * linha anterior à sessão (backlog) é descartada, nunca vira "agora". Chave "Caixa CAN" desligada: no-op.
             */
            private void triggerLine(String l, long nowMono, long nowWall) {
                NwdCanScreenTrigger.Log log = NwdCanScreenTrigger.Log.shared();
                if (!log.enabled()) return;
                try {
                    String hex = NwdCanScreenTrigger.hexFromLog(l);
                    if (hex == null || NwdCanScreenTrigger.classify(hex) == null) return;
                    Long lineWall = parseWall(l, nowWall, tz);
                    if (lineWall == null || preSessao(lineWall, startWall, nowMono - startMono)) return;
                    if (lineWall > nowWall + PRE_SESSION_TOL_MS) return;
                    log.onHex(hex, lineWall, simulated);
                } catch (RuntimeException e) {
                    android.util.Log.w("308os.nwdtrip", "gatilho tela CAN: " + e);
                }
            }

            Result onLine(String l, long nowMono, long nowWall) {
                if (sid == 0) return Result.REFUSED;   // sessão não ativada
                if (Math.abs((nowWall - nowMono) - ref) > CLOCK_JUMP_MS) {
                    clockJumps++;
                    return Result.CLOCK_JUMP;   // hora civil saltou: reinicia a sessão (referências novas, backlog novo descartado)
                }
                NwdTripFrame f = NwdTripFrame.fromLog(l);
                if (f == null) {
                    Result sr = speedLine(l, nowMono, nowWall);
                    if (sr == Result.NOT_FRAME) triggerLine(l, nowMono, nowWall);
                    return sr;
                }
                Long lineWall = parseWall(l, nowWall, tz);
                if (preSessao(lineWall, startWall, nowMono - startMono)) {
                    preSession++;
                    refusedProbe();
                    return Result.PRE_SESSAO;
                }
                // Qualidade temporal (P2-02): hora ausente/futura/fora de ordem NUNCA vira "agora" nem idade zero.
                if (lineWall == null) {
                    noTime++;
                    refusedProbe();
                    return Result.NO_TIME;
                }
                if (lineWall > nowWall + PRE_SESSION_TOL_MS) {
                    future++;
                    refusedProbe();
                    return Result.FUTURE;
                }
                int ti = f.type - NwdTripFrame.INSTANT;
                if (lastLineHex[ti] != null && (lineWall < lastLineWall[ti] || (lineWall == lastLineWall[ti] && f.hex.equals(lastLineHex[ti])))) {
                    outOfOrder++;
                    refusedProbe();
                    return Result.OUT_OF_ORDER;
                }
                // Idade observável = leitura menos publicação (hora civil da linha), medida na MESMA base civil (sem salto: checado
                // acima); depois disso envelhece em monotônico. Não é a hora do barramento.
                long delay = Math.max(0L, nowWall - lineWall);
                long pubMono = nowMono - delay;
                // emulador: o "logcat da NWD" só pode vir do simulador (regra 3) => quadro marcado simulado
                if (store.put(f, pubMono, nowMono, lineWall, sid, simulated)) {
                    accepted++;
                    lastLineWall[ti] = lineWall;
                    lastLineHex[ti] = f.hex;
                    if (CanLatencyProbe.on) CanLatencyProbe.get().onTripLog(f.type, pubMono, nowMono);
                    FrameTap t = tap;
                    if (t != null) {   // observação (diagnóstico): falha do observador não afeta o leitor nem o store
                        try { t.onFrame(f.hex, pubMono, lineWall, simulated); }
                        catch (RuntimeException e) { android.util.Log.w("308os.nwdtrip", "observador: " + e); }
                    }
                    return Result.ACCEPTED;
                }
                refusedProbe();
                return Result.REFUSED;   // sessão antiga (leitor/processo abandonado)
            }
        }

        /** Feed já ATIVADO (testes). */
        Feed begin(long nowMono, long nowWall) {
            Feed f = new Feed(nowMono, nowWall);
            f.activate();
            return f;
        }

        @Override public void run() {
            long back = minBackoffMs;
            while (!stop) {
                long t0 = System.nanoTime();
                Feed feed = new Feed(clock.nowMs(), wall.nowMs());
                boolean jumped = false;
                try {
                    InputStream in = src.open();
                    starts++;
                    if (stop || !feed.activate()) break;   // sessão nova só depois do open() e com o leitor ainda vivo
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(in))) {
                        String l;
                        while (!stop && (l = r.readLine()) != null) {
                            if (feed.onLine(l, clock.nowMs(), wall.nowMs()) == Result.CLOCK_JUMP) {
                                jumped = true;
                                break;
                            }
                        }
                    }
                } catch (IOException | RuntimeException ignored) {
                    // processo encerrado/falhou: reinicia abaixo
                } finally {
                    src.close();
                }
                if (stop) break;
                if (jumped) continue;   // reinício imediato, sem recuo (não foi falha do processo)
                if ((System.nanoTime() - t0) / 1_000_000L > 60_000) back = minBackoffMs;   // rodou bem: recomeça o recuo
                synchronized (lock) {
                    long until = System.currentTimeMillis() + back;
                    long left;
                    while (!stop && (left = until - System.currentTimeMillis()) > 0) {
                        try {
                            lock.wait(left);
                        } catch (InterruptedException e) {
                            stop = true;
                        }
                    }
                }
                back = Math.min(back * 2, maxBackoffMs);
            }
        }
    }
}
