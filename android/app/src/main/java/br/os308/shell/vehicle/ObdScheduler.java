package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agendador de PIDs do OBD por NÍVEIS (2026-12-05; substitui o ObdPollPlan de ciclo único). Puro (testado na JVM).
 *
 * <p>Medido em campo (ELM327 BT, ATAT0+ATST7D, 500 ms; desde 12-06 ATSTC8 = 800 ms, ECU lenta 400-700 ms): ~420 ms por requisição, até NO DATA; ~2,3 PIDs/s; ~25% de NO DATA
 * intermitente mesmo nos PIDs que respondem. Um ciclo único de 11-14 PIDs levava 5-6 s e tudo aparecia "vencido".
 * <ul>
 *   <li>RÁPIDO (010C rotação, 010D velocidade, 010B MAP): TODA passada, sempre completo.</li>
 *   <li>MÉDIO (010F admissão, 0104 carga, 0111 borboleta): a cada {@link #MEDIUM_EVERY} passadas.</li>
 *   <li>LENTO (0105 temp. do motor, 0106/0107 correções, 010E avanço, 0101 status, 0121 distância com MIL e, só se o
 *   carro os declarar suportados ou o suporte for desconhecido, 0110/012F/0142/0146): a cada {@link #SLOW_EVERY}.
 *   Extras (0152, 015C, 011F, 0133, 0131) entram só se declarados suportados.</li>
 * </ul>
 * Os não rápidos devidos são ordenados por urgência (idade do valor / limite do nível). Orçamento: o provedor mede o tempo da passada; depois dos rápidos só começa um PID não rápido enquanto o tempo gasto for
 * menor que {@link #PASS_BUDGET_MS}; o resto continua DEVIDO e é o primeiro (mais atrasado) da passada seguinte.
 * PID com ao menos {@link #NEVER_MISSES} NO DATA seguidos, ECU viva e nenhuma resposta desde o início vira "não suportado
 * nesta sessão" e só é retestado a cada {@link #REPROBE_MS} (uma falha no reteste silencia de novo). 0105, 010C e 010D
 * nunca são silenciados. A lista de PIDs é a da {@link ObdGuard} (nada novo é consultado).
 */
public final class ObdScheduler {
    public static final int[] FAST = {0x0C, 0x0D, 0x0B};
    public static final int[] MEDIUM = {0x0F, 0x04, 0x11};
    /** Lentos que o carro costuma declarar (0105..0121) e os que nunca responderam em campo (MAF/nível/bateria/externa). */
    public static final int[] SLOW = {0x05, 0x06, 0x07, 0x0E, 0x01, 0x21, 0x10, 0x2F, 0x42, 0x46};
    /** Só com suporte declarado (como antes): etanol, óleo, tempo de motor, pressão atmosférica, distância desde limpar. */
    public static final int[] SLOW_DECLARED_ONLY = {0x52, 0x5C, 0x1F, 0x33, 0x31};
    /** Paridade com toolkit/obd_elm.py POLL_PIDS e com os transcritos de replay (simulado): tudo a cada passada. */
    public static final int[] REPLAY_CORE = {0x04, 0x05, 0x0C, 0x0D, 0x0F, 0x10, 0x11, 0x2F, 0x42, 0x46};

    public static final int MEDIUM_EVERY = 3, SLOW_EVERY = 10;
    /** Tempo de passada até o qual ainda se inicia um PID não rápido (dois PIDs além dos 3 rápidos a ~420 ms cada). */
    public static final long PASS_BUDGET_MS = 2_200;
    /**
     * Deadline GLOBAL da passada: antes de iniciar QUALQUER comando (rápido ou não) o provedor confere; passado isto nada
     * novo começa (o que sobrou continua devido). Um comando já em andamento nunca é interrompido.
     */
    public static final long PASS_DEADLINE_MS = 3_500;
    /** Teto do retestes de PID "não suportado": a partir do 3º silêncio seguido a espera dobra (300 s, 300 s, 600 s, 1200 s, 1800 s). */
    public static final long MAX_REPROBE_MS = 1_800_000;
    /** NO DATA seguidos (sem nenhuma resposta na sessão, ECU viva) até "não suportado nesta sessão". */
    public static final int NEVER_MISSES = 10;
    public static final long REPROBE_MS = 300_000;
    /** ECU "viva" = algum PID respondeu DATA nesta janela; sem isso nada é aprendido (ECU dormindo/link caído). */
    public static final long ALIVE_WINDOW_MS = 10_000;
    /** Nunca silenciados: rotação, velocidade e temp. do motor (só o OBD a entrega). */
    public static final int[] PROTECTED = {0x05, 0x0C, 0x0D};
    /** Sentinela de "PID não silenciado": o relógio monotônico pode ter qualquer origem (inclusive 0), então 0 não serve. */
    private static final long NOT_SILENCED = Long.MIN_VALUE;

    private static final class St {
        final int pid;
        final int every;
        final SignalBank.Level level;
        int lastPass = Integer.MIN_VALUE;
        long lastDataAt = SignalBank.NEVER;
        int misses;
        int streak;
        boolean ever, retry;
        long lastAttemptAt = NOT_SILENCED;   // P2-06: instante (monotônico) da última tentativa; só o perfil experimental usa
        int silences;                      // quantas vezes seguidas foi silenciado sem nunca responder (espaça o reteste)
        long unsupportedUntil = NOT_SILENCED;

        St(int pid, int every, SignalBank.Level level) {
            this.pid = pid;
            this.every = every;
            this.level = level;
        }
    }

    // ------------------------------------------------------------------ P2-06: perfil experimental de carga mínima (DESLIGADO por padrão)

    /** BASELINE = 0.7.0 intacto. LOW_LOAD = "can_010d_reduced": 010D só quando a velocidade CAN real cobre; prazo por idade em 0105/010F. */
    public enum Profile {
        BASELINE("baseline"), LOW_LOAD("can_010d_reduced");
        public final String id;
        Profile(String id) { this.id = id; }
    }

    /** Idade máxima (ms) da amostra de velocidade CAN VALID que dispensa 010D (a fonte já exige evidência recente; este é o teto do OBD). */
    public static final long SPEED_MAX_AGE_MS = 3_000;
    /** Prazo por IDADE do último DATA (só LOW_LOAD): temperatura do motor (0105; meta gap_0105 = 15 s) e admissão (010F, Speed Density). 0B/0C já são toda passada. */
    public static final long DEADLINE_0105_MS = 9_000, DEADLINE_010F_MS = 9_000;
    /** Intervalo mínimo entre tentativas de um PID vencido por idade: PID em NO DATA não é martelado a cada passada. */
    public static final long AGE_RETRY_MIN_MS = 4_000;
    /** Anel de transições de cobertura da velocidade (para o exportador); o excedente é contado em {@link #speedEdgesDropped()}. */
    public static final int SPEED_EDGES_CAP = 32;

    /** Transição de cobertura: {@code covered=true} = CAN VALID dispensa 010D; false = fallback (010D volta a ser lido). */
    public static final class SpeedEdge {
        public final long tMs, ageMs;
        public final boolean covered;
        public final String reason;
        public SpeedEdge(long tMs, boolean covered, long ageMs, String reason) {
            this.tMs = tMs;
            this.covered = covered;
            this.ageMs = ageMs;
            this.reason = reason;
        }
    }

    private Profile profile = Profile.BASELINE;
    private ObdSpeedSource speedSource;
    private int speedGen = Integer.MIN_VALUE;
    private Boolean lastCovered;
    private final java.util.ArrayDeque<SpeedEdge> edges = new java.util.ArrayDeque<>();
    private long edgesDropped;
    private final Set<Integer> priority = new HashSet<>();

    private final List<St> items = new ArrayList<>();
    private final Map<Integer, St> byPid = new HashMap<>();
    private final boolean replay;
    private Set<Integer> supported;
    private int pass;

    /** Modo normal (adaptador real). */
    public ObdScheduler() { this(false); }

    /** {@code replay}: todos os PIDs de {@link #REPLAY_CORE} a cada passada, sem orçamento (transporte simulado). */
    public ObdScheduler(boolean replay) {
        this.replay = replay;
        if (replay) {
            for (int p : REPLAY_CORE) add(p, 1, SignalBank.Level.FAST);
        } else {
            for (int p : FAST) add(p, 1, SignalBank.Level.FAST);
            for (int p : MEDIUM) add(p, MEDIUM_EVERY, SignalBank.Level.MEDIUM);
            for (int p : SLOW) add(p, SLOW_EVERY, SignalBank.Level.SLOW);
            for (int p : SLOW_DECLARED_ONLY) add(p, SLOW_EVERY, SignalBank.Level.SLOW);
        }
    }

    private void add(int pid, int every, SignalBank.Level lv) {
        St s = new St(pid, every, lv);
        items.add(s);
        byPid.put(pid, s);
    }

    /** Declaração de suporte da conexão (null/vazio = desconhecida: os extras declarados-apenas ficam de fora). */
    public synchronized void setSupported(Set<Integer> sup) {
        supported = sup == null || sup.isEmpty() ? null : new HashSet<>(sup);
    }

    private boolean wanted(St s) {
        if (replay) return true;
        boolean declaredOnly = false;
        for (int p : SLOW_DECLARED_ONLY) if (p == s.pid) declaredOnly = true;
        if (supported == null) return !declaredOnly;
        return supported.contains(s.pid);
    }

    public boolean isFast(int pid) {
        St s = byPid.get(pid);
        return s != null && s.level == SignalBank.Level.FAST;
    }

    public SignalBank.Level levelOf(int pid) {
        St s = byPid.get(pid);
        return s == null ? SignalBank.Level.SLOW : s.level;
    }

    public boolean replayMode() { return replay; }

    /** Troca de perfil: só vale fora do replay; o padrão é BASELINE. Mudar zera a memória de cobertura da velocidade. */
    public synchronized void setProfile(Profile p) {
        Profile np = p == null || replay ? Profile.BASELINE : p;
        if (np != profile) {
            profile = np;
            lastCovered = null;
            priority.clear();
        }
    }

    public synchronized Profile profile() { return profile; }

    public synchronized void setSpeedSource(ObdSpeedSource src) { speedSource = src; }

    /**
     * Fronteira entre comandos (P2-06): {@code true} = NÃO consultar este PID agora porque o CAN real e válido cobre a velocidade.
     * Só 010D, só no perfil LOW_LOAD, nunca em replay. Reavaliado a cada chamada: fonte retida/vencida/simulada/ausente/null/geração
     * antiga reativa a consulta já no próximo comando legal (uma transação em curso nunca é cortada: isto só decide o que começa).
     * O PID pulado NÃO é "tentado" nem conta como falha.
     */
    public boolean skipForSpeed(int pid, long nowElapsed) {
        final ObdSpeedSource src;
        synchronized (this) {
            if (replay || profile != Profile.LOW_LOAD || pid != 0x0D) return false;
            src = speedSource;
        }
        // a fonte é lida FORA do monitor (passa por VehicleApi/NwdCanProvider; a UI consulta profile()/speedCovered() no mesmo monitor)
        SpeedSample s = null;
        boolean erro = false;
        try {
            s = src == null ? null : src.speed();
        } catch (RuntimeException ex) {
            erro = true;
        }
        synchronized (this) {
            if (profile != Profile.LOW_LOAD) return false;   // trocado enquanto lia
            String reason = null;
            long age = -1;
            if (erro) reason = "fonte_com_erro";
            else if (s == null) reason = "sem_amostra";
            else {
                age = s.ageMs;
                if (s.simulated) reason = "simulado";
                else if (s.state == SpeedSample.State.RETAINED) reason = "retido";
                else if (s.state == SpeedSample.State.ABSENT || s.value == null) reason = "ausente";
                else if (s.generation < speedGen) reason = "geracao_antiga";
                else if (s.ageMs < 0 || s.ageMs > SPEED_MAX_AGE_MS) reason = "vencido";
                if (s.generation > speedGen && !s.simulated) speedGen = s.generation;
            }
            boolean covered = reason == null;
            if (lastCovered == null || lastCovered != covered) {
                lastCovered = covered;
                if (edges.size() >= SPEED_EDGES_CAP) {
                    edges.removeFirst();
                    edgesDropped++;
                }
                edges.addLast(new SpeedEdge(nowElapsed, covered, age, covered ? "valida" : reason));
            }
            return covered;
        }
    }

    /** Transições de cobertura retidas (mais antiga primeiro). */
    public synchronized List<SpeedEdge> speedEdges() { return new ArrayList<>(edges); }

    public synchronized long speedEdgesDropped() { return edgesDropped; }

    /** Cobertura vigente (null = nunca avaliada). */
    public synchronized Boolean speedCovered() { return lastCovered; }

    /**
     * PID que não pode ser adiado pelo orçamento da passada: os rápidos e, no perfil experimental, os vencidos por idade
     * (decidido em {@link #nextPass}). No baseline é exatamente {@link #isFast}.
     */
    public synchronized boolean isPriority(int pid) { return isFast(pid) || priority.contains(pid); }

    private static long deadlineOf(int pid) {
        return pid == 0x05 ? DEADLINE_0105_MS : pid == 0x0F ? DEADLINE_010F_MS : 0;
    }

    /**
     * PIDs devidos nesta passada, na ordem de consulta: os RÁPIDOS primeiro (ordem fixa), depois os demais do mais
     * atrasado para o menos atrasado (PID nunca consultado conta como muito atrasado; médio antes de lento).
     */
    public synchronized List<Integer> nextPass(long nowElapsed) {
        pass++;
        priority.clear();
        List<St> fast = new ArrayList<>(), aged = new ArrayList<>(), others = new ArrayList<>();
        final boolean low = profile == Profile.LOW_LOAD && !replay;
        for (St s : items) {
            if (!wanted(s)) continue;
            if (s.unsupportedUntil != NOT_SILENCED && nowElapsed < s.unsupportedUntil) continue;   // "não suportado nesta sessão"
            boolean never = s.lastPass == Integer.MIN_VALUE;
            if (low && deadlineOf(s.pid) > 0 && !never && s.lastDataAt != SignalBank.NEVER
                    && nowElapsed - s.lastDataAt >= deadlineOf(s.pid)
                    && (s.lastAttemptAt == NOT_SILENCED || nowElapsed - s.lastAttemptAt >= AGE_RETRY_MIN_MS)) {
                aged.add(s);                   // vencido por IDADE: devido mesmo fora da cadência por passadas
                priority.add(s.pid);
                continue;
            }
            if (!never && !s.retry && pass - s.lastPass < s.every) continue;
            if (s.level == SignalBank.Level.FAST) fast.add(s); else others.add(s);
        }
        final long now = nowElapsed;
        Collections.sort(others, new Comparator<St>() {
            @Override public int compare(St a, St b) { return Double.compare(urgency(b, now), urgency(a, now)); }
        });
        Collections.sort(aged, new Comparator<St>() {
            @Override public int compare(St a, St b) {
                return Double.compare((double) (now - b.lastDataAt) / deadlineOf(b.pid), (double) (now - a.lastDataAt) / deadlineOf(a.pid));
            }
        });
        List<Integer> out = new ArrayList<>();
        for (St s : fast) out.add(s.pid);
        for (St s : aged) out.add(s.pid);
        for (St s : others) out.add(s.pid);
        return out;
    }

    /**
     * Quão perto da validade o último valor está (idade / limite do nível): ordena os não rápidos para que, quando a vazão
     * (~2,3 PIDs/s medidos) não der para todos, o que está prestes a vencer seja lido primeiro e o desgaste se espalhe
     * por igual. PID nunca lido conta como o mais urgente (médio antes de lento).
     */
    private static double urgency(St s, long now) {
        if (s.lastDataAt == SignalBank.NEVER) return 1_000_000.0 - s.every;
        return (double) Math.max(0, now - s.lastDataAt) / s.level.limitMs;
    }

    /** O provedor vai consultar o PID agora (só os realmente consultados contam; os adiados continuam devidos). */
    public synchronized void attempted(int pid) {
        St s = byPid.get(pid);
        if (s == null) return;
        s.lastPass = pass;
        s.retry = false;
    }

    /** Como {@link #attempted(int)}, com o instante (necessário ao prazo por idade do perfil experimental). */
    public synchronized void attempted(int pid, long nowElapsed) {
        attempted(pid);
        St s = byPid.get(pid);
        if (s != null) s.lastAttemptAt = nowElapsed;
    }

    /** DATA válido: o PID responde; limpa silêncio e contagem de falhas. */
    public synchronized void onData(int pid, long nowElapsed) {
        St s = byPid.get(pid);
        if (s == null) return;
        s.ever = true;
        s.lastDataAt = nowElapsed;
        s.misses = 0;
        s.streak = 0;
        s.retry = false;
        s.silences = 0;
        s.unsupportedUntil = NOT_SILENCED;
    }

    /**
     * NO DATA/erro de um PID (nunca TIMEOUT). {@code ecuAlive}: algum outro PID respondeu há pouco (sem isso nada é
     * aprendido). PID que já respondeu alguma vez: apenas uma nova tentativa na passada seguinte (a ECU alterna
     * DATA/NO DATA); nunca é silenciado.
     */
    public synchronized void onNoData(int pid, long nowElapsed, boolean ecuAlive) {
        St s = byPid.get(pid);
        if (s == null) return;
        s.streak++;
        if (s.ever) {
            s.retry = s.streak == 1;   // 1ª falha seguida: tenta de novo já na próxima passada; depois volta à cadência
            return;
        }
        if (!ecuAlive || isProtected(pid)) return;
        if (++s.misses >= NEVER_MISSES) {
            // Reavaliação controlada (0110/012F/0142/0146 que o carro nunca declarou): a partir do 3º silêncio seguido a espera dobra
            // entre retestes, até MAX_REPROBE_MS. Uma resposta DATA zera ({@link #onData}).
            long span = Math.min(REPROBE_MS << Math.min(Math.max(s.silences - 1, 0), 5), MAX_REPROBE_MS);
            s.silences++;
            s.unsupportedUntil = nowElapsed + span;
            s.misses = NEVER_MISSES - 1;   // no reteste, uma única falha silencia de novo
        }
    }

    /**
     * TIMEOUT não conta para o silêncio (não é "o carro não suporta"; é link/ECU lento) nem para a sequência de NO DATA:
     * não pode consumir a "1ª falha seguida", senão a próxima NO DATA perderia a nova tentativa imediata.
     */
    public synchronized void onTimeout(int pid) {
        // intencionalmente sem efeito sobre streak/misses/retry
    }

    /**
     * DATA do adaptador que o decoder local rejeitou: erro do parser, não prova de que a ECU não suporta o PID. Intencionalmente
     * sem efeito sobre misses/streak/retry/unsupportedUntil/lastDataAt (a tentativa já foi contada em {@link #attempted}).
     */
    public synchronized void onDecoderError(int pid) {
        // intencionalmente sem efeito
    }

    /** PIDs "não suportados nesta sessão" agora (para o Diagnóstico e o log). */
    public synchronized Set<Integer> unsupported(long nowElapsed) {
        Set<Integer> out = new HashSet<>();
        for (St s : items) if (s.unsupportedUntil != NOT_SILENCED && nowElapsed < s.unsupportedUntil) out.add(s.pid);
        return out;
    }

    public static boolean isProtected(int pid) {
        for (int p : PROTECTED) if (p == pid) return true;
        return false;
    }
}
