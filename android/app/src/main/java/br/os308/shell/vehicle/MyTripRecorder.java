package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Gravador de "Minha viagem". Lógica pura (relógio e dados entram por {@link #feed}; o armazenamento é um
 * {@link TripRepository}). Alimentado ~1 Hz com os MESMOS acumulados da viagem local ({@link TripEstimator}); aqui só se
 * calculam as diferenças entre ticks (um reset do acumulado apenas reinicia a base).
 *
 * <p>Regras de início/fim:
 * <ul>
 *   <li>Início: ACC real ligada (a viagem fica "armada" e só é gravada depois de andar) ou, sem ACC, velocidade &gt;
 *       {@link #START_KMH}. ACC desligada com movimento sustentado ({@link #NO_ACC_MOVE_MS}) também inicia, marcada
 *       "sem ignição confiável".</li>
 *   <li>Fim PRINCIPAL = ACC desligada por {@link #IGN_OFF_CONFIRM_MS} com o carro parado (ou sem velocidade).
 *       Parar no trânsito e perder o OBD NUNCA encerram. A central perde a energia junto com a ignição: o fim mais comum é a
 *       viagem aberta fechada no início seguinte como "queda de energia" no último checkpoint.</li>
 *   <li>Sem ignição confiável (ACC nunca vista nesta viagem ou sumiu por mais de {@link #ACC_FRESH_MS}): timeout longo de
 *       inatividade (configurável, padrão 30 min) e confiança baixa. Com ignição confiável só há o limite de segurança
 *       {@link #IGN_MAX_IDLE_MS}.</li>
 *   <li>Dado simulado: nada é gravado nem toca a viagem real aberta.</li>
 *   <li>Checkpoint em transação a cada {@link #CHECKPOINT_MS} ou {@link #CHECKPOINT_KM}, só depois de a viagem ser
 *       "de verdade" (&gt;= 0,2 km ou 30 s em movimento).</li>
 * </ul>
 */
public final class MyTripRecorder {
    public static final double START_KMH = 5.0, MOVING_KMH = 1.0, MIN_KM = 0.3, SEG_KM = 1.0, CHECKPOINT_KM = 0.2;
    public static final long MIN_MOVING_MS = 30_000, CHECKPOINT_MS = 15_000, IGN_OFF_CONFIRM_MS = 3_000, ACC_FRESH_MS = 10_000,
            MAX_DT_MS = 600_000, MAX_STEP_MS = TripEstimator.MAX_GAP_MS, RESUME_MS = 180_000, IGN_MAX_IDLE_MS = 6L * 3_600_000,
            DEFAULT_IDLE_TIMEOUT_MS = 30L * 60_000, NO_ACC_MOVE_MS = 30_000, IGN_OFF_NO_SPEED_MS = 60_000, RAISE_FRESH_MS = 5_000;
    /**
     * Motor de viagens (CALC 4): RPM real >= {@link #ENGINE_ON_RPM} por {@link #ENGINE_DEBOUNCE_MS} = motor ligado (início da viagem).
     * 1..399 rpm (partida) não conta. RPM sem leitura há mais de {@link #ENGINE_FRESH_MS} = desconhecida (comportamento antigo).
     * Limiar e debounce são premissas de projeto, NÃO VERIFICADAS no carro.
     */
    public static final double ENGINE_ON_RPM = 400;
    public static final long ENGINE_DEBOUNCE_MS = 2_000, ENGINE_FRESH_MS = 10_000, ENGINE_RESUME_MS = 90_000;
    /** Mudança do horário civil (hora do carro/GPS/NTP) acima disto entre dois ticks conta como "relógio civil alterado". */
    public static final long CIVIL_JUMP_MS = 5_000;

    public interface Listener { void onClosed(MyTrip t); }

    private final TripRepository repo;
    private Listener listener;
    private long idleTimeoutMs = DEFAULT_IDLE_TIMEOUT_MS;
    private Double price;
    private String priceSrc = "";
    private boolean prevMoving;

    // ---- estado da viagem aberta
    private boolean open, persisted;
    private MyTrip t;
    private long lastTick = -1, lastMovingMs, lastAccMs = -1, accFalseSince = -1, lastCheckpoint;
    private long tailStopped, tailGap;
    /** E11: cópia dos contadores no último instante com movimento (tirada no 1º tick sem movimento); IDLE_TIMEOUT fecha com ela. */
    private MyTrip movingMark;
    private long movingMarkAt = Long.MIN_VALUE;
    private boolean hasPrev, sentOnce, inflight;
    private double prevKm, prevFuel, prevBase, cpKm;
    private long prevKnown, prevZero;
    /** Horário civil = monotônico + offset (atualizado a cada feed). Toda a lógica interna anda no MONOTÔNICO (DATA-01/TRIP-01). */
    private long offset;
    private boolean offsetKnown;
    /**
     * C06: offset (civil - mono) do referencial da viagem aberta. Os carimbos persistidos (segmentos, checkpoint, fim) usam o mesmo
     * referencial do início: fim - início = duração monotônica. Num salto da hora civil (+/-1 h) o início é reancorado junto (veja feed).
     */
    private long tripOffset;
    private long openMono;
    private String fuelMethodNow, fuelParamsNow;
    private long baseRaiseGapMs;
    private double baseRaiseGapKm;
    private long legacyKnown, legacyLast = -1;
    private double legacyFuel, legacyBase;
    private long noAccMoveMs;
    /** Instante (mono) da última evidência de movimento sem ACC: o acúmulo só se "segura" por NO_ACC_MOVE_MS sem nova evidência. */
    private long noAccEvidenceMs = Long.MIN_VALUE / 2;
    /** Velocidade CAN retida do próximo feed (consumida e zerada por ele). */
    private Double retainedNow;
    /** RPM real do próximo feed (consumida e zerada por ele); null = sem leitura viva. */
    private Double rpmNow;
    private long engRawSince = -1, lastRpmMs = Long.MIN_VALUE / 2;
    /** Motor ligado (RPM >= limiar com debounce) e RPM conhecida (lida há <= ENGINE_FRESH_MS) neste tick. */
    private boolean engineOnNow, engineKnownNow;
    /** Preço vigente no tick anterior (para contar mudanças de preço dentro da viagem). */
    private Double trackedPrice;
    private double segKm, segFuel, segBase;
    private long segStart;
    private int segIdx;
    private final List<TripSegment> pending = new ArrayList<>(), all = new ArrayList<>();
    // ---- Raise
    private final TripRaiseDelta[] raise = {new TripRaiseDelta(), new TripRaiseDelta()};
    private final long[] raiseArr = {Long.MIN_VALUE / 2, Long.MIN_VALUE / 2};
    private double baseRaiseL, baseRaiseKm, baseRaiseObdL, baseRaiseObdKm;
    // ---- órfãs
    private List<MyTrip> orphans;
    private MyTrip lastClosed;

    public MyTripRecorder(TripRepository repo) { this.repo = repo; }

    public void setListener(Listener l) { listener = l; }

    /** Preço por litro (R$) gravado na viagem ao fechar; null = sem preço. */
    public void setPrice(Double p) { price = p; priceSrc = p == null ? "" : "usuario"; }

    /** Preço e sua origem ("usuario", "abastecimento" ou "padrao"), gravados na viagem ao fechar. */
    public void setPrice(Double p, String src) { price = p; priceSrc = p == null || src == null ? "" : src; }

    /** RPM real e atual do PRÓXIMO {@link #feed} (null = sem leitura viva): início por motor, retomada e acessório; consumida pelo feed. */
    public synchronized void setEngineRpm(Double rpm) { rpmNow = rpm; }

    /** Motor ligado comprovado (RPM real com debounce) no último tick. */
    public synchronized boolean engineOn() { return engineOnNow; }

    /**
     * Velocidade CAN RETIDA (km/h; sem nova observação, idade <= 30 s, nenhuma fonte fresca) do PRÓXIMO {@link #feed}; null = nenhuma.
     * Só vale quando a velocidade do feed é null. Não abre viagem, não fecha, não toca a distância medida nem o combustível.
     */
    public synchronized void setRetainedKmh(Double kmh) {
        retainedNow = kmh == null || kmh.isNaN() || kmh.isInfinite() || kmh < 0 ? null : kmh;
    }

    public void setIdleTimeoutMs(long ms) { idleTimeoutMs = Math.max(60_000, ms); }

    public long idleTimeoutMs() { return idleTimeoutMs; }

    public synchronized boolean active() { return open; }

    /** Última viagem fechada nesta execução (null = nenhuma); ao fechar descartada por curta também fica null. */
    public synchronized MyTrip lastClosed() { return lastClosed; }

    /** Viagens abertas encontradas no banco ao iniciar: serão fechadas (queda de energia) ou retomadas no 1º {@link #feed}. */
    public synchronized void loadOrphans(List<MyTrip> opens) { orphans = opens == null || opens.isEmpty() ? null : new ArrayList<>(opens); }

    /** Cópia da viagem aberta com os totais até agora; null sem viagem. */
    public synchronized MyTrip current() { return open ? snapshot(lastTick) : null; }

    public synchronized List<TripSegment> currentSegments() { return new ArrayList<>(all); }

    // ---- entrada

    /**
     * @param speed velocidade válida e atual (km/h) ou null; @param sim dado simulado neste instante; @param acc ACC/ignição
     * REAL e atual (null = desconhecida); @param cumKm/cumFuelL/cumBaseKm acumulados do {@link TripEstimator} da viagem
     * local (distância, litros estimados, km com vazão válida); @param raise computador original (pode ser null);
     * @param speedSrc origem da velocidade ({@link TripHistory#SRC_CAN}/OBD/OTHER)
     */
    public synchronized void feed(long now, Double speed, boolean sim, Boolean acc, double cumKm, double cumFuelL, double cumBaseKm,
                     RaiseTrip raiseTrip, String speedSrc) {
        // chamadores sem contadores de combustível (testes antigos): infere "conhecido" do avanço de litros/base do estimador
        long step = legacyLast < 0 ? 0 : Math.max(0, Math.min(now - legacyLast, MAX_STEP_MS));
        if (cumFuelL > legacyFuel || cumBaseKm > legacyBase) legacyKnown += step;
        legacyLast = now;
        legacyFuel = cumFuelL;
        legacyBase = cumBaseKm;
        feed(now, now, speed, sim, acc, cumKm, cumFuelL, cumBaseKm, legacyKnown, 0L, raiseTrip, speedSrc);
    }

    /**
     * Forma completa (TRIP-01/DATA-01). {@code wallNow} = horário civil (só para registrar início/fim/checkpoint); {@code monoNow} =
     * relógio MONOTÔNICO (durações, dt, timeouts): uma mudança da hora do carro nunca fabrica nem apaga tempo/distância.
     * {@code cumKnownMs}/{@code cumZeroMs} = {@link TripEstimator#fuelKnownMs()}/{@link TripEstimator#fuelZeroMs()}: tempo com
     * combustível conhecido e, dentro dele, zero comprovado. Tempo com velocidade e SEM isso é lacuna de combustível, também com
     * velocidade zero e ACC ligada (ACC não prova motor desligado nem consumo zero).
     */
    public synchronized void feed(long wallNow, long monoNow, Double speed, boolean sim, Boolean acc, double cumKm, double cumFuelL,
                     double cumBaseKm, long cumKnownMs, long cumZeroMs, RaiseTrip raiseTrip, String speedSrc) {
        final long now = monoNow;
        final Double ret = speed == null ? retainedNow : null;
        retainedNow = null;
        final Double rpm = rpmNow;
        rpmNow = null;
        long newOffset = wallNow - monoNow;
        if (offsetKnown && Math.abs(newOffset - offset) > CIVIL_JUMP_MS && open && t != null) {
            t.civilJumps++;
            // reancora o início no referencial novo: checkpoint/fim e a comparação entre boots passam a usar o mesmo relógio civil
            long delta = newOffset - offset;
            t.startMs += delta;
            if (movingMark != null) movingMark.startMs += delta;
            tripOffset = newOffset;
        }
        offset = newOffset;
        offsetKnown = true;
        if (sim) {
            hasPrev = false;   // o dado simulado não entra nem fecha: só interrompe a integração
            return;
        }
        updateEngine(now, rpm);
        retryUnsaved(now);
        if (orphans != null) {
            resolveOrphans(now, acc, speed);
            if (orphans != null) {   // retomada à espera da RPM (motor ligado no último checkpoint): nada abre nem fecha ainda
                lastTick = now;
                return;
            }
        }
        long dt = lastTick < 0 ? 0 : now - lastTick;
        if (lastTick >= 0 && dt < 0) {   // relógio andou para trás (sem RTC): só ressincroniza
            lastTick = now;
            dt = 0;
            hasPrev = false;
        }
        if (open && dt > MAX_DT_MS) {
            closeAt(lastTick, MyTrip.CloseReason.CLOCK_GAP);
            dt = 0;
        }
        if (acc != null) {
            lastAccMs = now;
            if (acc) {
                accFalseSince = -1;
                if (open) t.ignitionSeen = true;
            } else if (accFalseSince < 0) {
                accFalseSince = now;
            }
        } else {
            accFalseSince = -1;
        }
        boolean moving = speed != null && speed > START_KMH;
        boolean justOpened = false;
        if (!open) {
            boolean start = false, noIgn = false;
            String basis = MyTrip.START_ACC;
            if (engineOnNow && !Boolean.FALSE.equals(acc)) {
                // motor ligado comprovado (RPM real com debounce): é o início do consumo, com ou sem ACC conhecida
                start = true;
                noIgn = acc == null;
                basis = MyTrip.START_ENGINE;
            } else if (Boolean.TRUE.equals(acc) && engineKnownNow && !moving) {
                // ACC ligada com RPM lida e sem motor: sessão acessória (rádio, vidros). Não é viagem nem consumo; espera a partida
                noAccMoveMs = 0;
            } else if (Boolean.TRUE.equals(acc) || (acc == null && moving)) {
                start = true;
                noIgn = acc == null;
                basis = acc == null ? MyTrip.START_SPEED : MyTrip.START_ACC;
            } else if (Boolean.FALSE.equals(acc) && moving) {
                noAccMoveMs += Math.max(0, Math.min(dt, MAX_STEP_MS));
                noAccEvidenceMs = now;
                if (noAccMoveMs >= NO_ACC_MOVE_MS) { start = true; noIgn = true; basis = MyTrip.START_SPEED; }
            } else if (Boolean.FALSE.equals(acc) && speed == null && !(ret != null && ret <= MOVING_KMH)
                    && now - noAccEvidenceMs <= NO_ACC_MOVE_MS) {
                // ausência de velocidade (ou retida não-zero) NÃO é "parado": segura o acúmulo, sem somar, enquanto a última
                // evidência de movimento for recente; só velocidade <= MOVING_KMH viva/retida reinicia
            } else {
                noAccMoveMs = 0;
            }
            if (start) {
                openTrip(now, noIgn, acc);
                t.startBasis = basis;
                justOpened = true;
            }
        }
        if (open) {
            if (speedSrc != null && !justOpened && speed != null && speed > MOVING_KMH && !speedSrc.equals(t.speedSrc)) {
                t.speedSrc = TripHistory.SRC_OTHER.equals(t.speedSrc) ? speedSrc : TripHistory.SRC_MIXED;
            }
            if (justOpened && speedSrc != null) t.speedSrc = speedSrc;
            if (fuelMethodNow != null) mergeFuelModel();
            if (!justOpened && !(speed != null && speed > MOVING_KMH) && movingMarkAt != lastMovingMs && lastTick >= 0) {
                movingMark = snapshot(lastTick);   // 1x por parada (não por frame)
                movingMarkAt = lastMovingMs;
            }
            if (!justOpened && accessoryOnly(speed)) {
                discardArmed();   // viagem "armada" pela ACC e o motor nunca ligou: era só a sessão acessória
                lastTick = now;
                return;
            }
            if (!justOpened) account(now, dt, speed, ret, acc, cumKm, cumFuelL, cumBaseKm, cumKnownMs, cumZeroMs);
            else {
                markBase(cumKm, cumFuelL, cumBaseKm, cumKnownMs, cumZeroMs);
                trackedPrice = price;
            }
            if (speed != null) t.lastSpeed = speed;
            if (raiseTrip != null) observeRaise(now, raiseTrip);
            if (checkEnd(now, speed, acc)) {
                lastTick = now;
                return;
            }
            boolean stopped = speed != null && speed <= MOVING_KMH;
            boolean justStopped = prevMoving && stopped;
            prevMoving = speed != null && speed > MOVING_KMH;
            checkpointIfDue(now, justStopped);   // ao parar: o último checkpoint tem de mostrar "parado" (fim da queda de energia e retomada)
        }
        lastTick = now;
    }

    /** Encerra a viagem aberta agora (botão "Encerrar viagem"). */
    public synchronized void finish(long wallNow) {
        if (open) closeAt(Math.max(wallNow - offset, openMono + 1), MyTrip.CloseReason.MANUAL);
    }

    /**
     * Método e parâmetros da estimativa de combustível em vigor ("maf" ou "map_sd"; "ve=0.80;fator=1.00;..."): gravados por viagem
     * (a VE padrão 0,80 NÃO está calibrada para este motor; viagem 100% coberta por ela continua ESTIMADA). null = sem estimativa agora.
     */
    public synchronized void setFuelModel(String method, String params) {
        fuelMethodNow = method == null || method.isEmpty() ? null : method;
        fuelParamsNow = params == null ? "" : params;
    }

    private void mergeFuelModel() {
        if (t.fuelMethod == null || t.fuelMethod.isEmpty()) t.fuelMethod = fuelMethodNow;
        else if (!java.util.Arrays.asList(t.fuelMethod.split("\\+")).contains(fuelMethodNow)) t.fuelMethod += "+" + fuelMethodNow;
        if (t.fuelParams == null || t.fuelParams.isEmpty()) t.fuelParams = fuelParamsNow;
        else if (!fuelParamsNow.isEmpty() && !t.fuelParams.contains(fuelParamsNow) && t.fuelParams.length() < 240) {
            t.fuelParams += "|" + fuelParamsNow;   // parâmetros mudaram no meio da viagem (ex.: fator de calibração)
        }
    }

    // ---- internos

    /** Atualiza o estado do motor com a RPM do tick (null = sem leitura viva; vale a última por {@link #ENGINE_FRESH_MS}). */
    private void updateEngine(long now, Double rpm) {
        if (rpm != null) {
            lastRpmMs = now;
            if (rpm >= ENGINE_ON_RPM) {
                if (engRawSince < 0) engRawSince = now;
                engineOnNow = now - engRawSince >= ENGINE_DEBOUNCE_MS;
            } else {   // 0..399: parado ou partida; só RPM sustentada acima do limiar conta como motor ligado
                engRawSince = -1;
                engineOnNow = false;
            }
        } else if (now - lastRpmMs > ENGINE_FRESH_MS) {
            engRawSince = -1;
            engineOnNow = false;
        }
        engineKnownNow = now - lastRpmMs <= ENGINE_FRESH_MS;
    }

    /** Viagem aberta só pela ACC (v4) com a RPM lida e o motor nunca ligado, parada e sem consumo: sessão acessória, não consumo. */
    private boolean accessoryOnly(Double speed) {
        return t != null && t.v4() && MyTrip.START_ACC.equals(t.startBasis) && engineKnownNow && !engineOnNow && engRawSince < 0
                && t.engineMs == 0 && !sentOnce && t.distKm < 0.05 && t.obdFuelL <= 0 && !(speed != null && speed > MOVING_KMH);
    }

    private void discardArmed() {
        open = false;
        persisted = false;
        t = null;
        hasPrev = false;
        accFalseSince = -1;
        noAccMoveMs = 0;
        pending.clear();
        all.clear();
        movingMark = null;
        movingMarkAt = Long.MIN_VALUE;
    }

    private void openTrip(long now, boolean noIgn, Boolean acc) {
        open = true;
        persisted = false;
        sentOnce = false;
        inflight = false;
        prevMoving = false;
        t = new MyTrip();
        t.id = UUID.randomUUID().toString();
        t.startMs = civil(now);
        tripOffset = offset;
        openMono = now;
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.startedWithoutIgnition = noIgn;
        t.pricedL = 0;      // CALC 4: contabilidade de custo por tick (v3/legado = -1)
        t.pricedBrl = 0;
        trackedPrice = price;
        t.ignitionSeen = Boolean.TRUE.equals(acc);
        resetCounters();
        lastMovingMs = now;
        lastCheckpoint = now;
        segStart = now;
    }

    private long civil(long mono) { return mono + offset; }

    private void resetCounters() {
        t.movingMs = t.stoppedMs = t.gapMs = 0;
        t.fuelKnownMs = t.fuelZeroMs = 0;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        t.raiseGapMs = 0;
        t.raiseGapKm = 0;
        baseRaiseGapMs = 0;
        baseRaiseGapKm = 0;
        tailStopped = tailGap = 0;
        movingMark = null;
        movingMarkAt = Long.MIN_VALUE;
        hasPrev = false;
        cpKm = 0;
        segKm = segFuel = segBase = 0;
        segIdx = 0;
        pending.clear();
        all.clear();
        raise[0] = new TripRaiseDelta();
        raise[1] = new TripRaiseDelta();
        raiseArr[0] = raiseArr[1] = Long.MIN_VALUE / 2;
        baseRaiseL = baseRaiseKm = baseRaiseObdL = baseRaiseObdKm = 0;
    }

    private void markBase(double km, double fuel, double base, long known, long zero) {
        prevKm = km; prevFuel = fuel; prevBase = base; prevKnown = known; prevZero = zero;
        hasPrev = true;
    }

    private void account(long now, long dt, Double speed, Double ret, Boolean acc, double cumKm, double cumFuelL, double cumBaseKm, long cumKnown, long cumZero) {
        if (t.pricedL >= 0 && !java.util.Objects.equals(price, trackedPrice)) {   // o preço vigente mudou no meio da viagem
            t.priceChanges++;
            trackedPrice = price;
        }
        if (engineOnNow && dt > 0 && dt <= MAX_STEP_MS) t.engineMs += dt;
        if (dt > 0) {
            if (t.fuelGapMs >= 0) {   // registro legado retomado não ganha contabilidade parcial (continua "legado")
                long dKnown = 0, dZero = 0;
                if (!(speed == null || dt > MAX_STEP_MS) && hasPrev && cumKnown >= prevKnown && cumZero >= prevZero) {
                    dKnown = Math.min(dt, cumKnown - prevKnown);
                    dZero = Math.min(dKnown, cumZero - prevZero);
                }
                t.fuelKnownMs += dKnown;
                t.fuelZeroMs += dZero;
                t.fuelGapMs += dt - dKnown;   // sem velocidade, intervalo grande ou sem vazão/zero comprovado: lacuna de combustível
            }
            if (speed == null && dt <= MAX_STEP_MS && ret != null && ret > MOVING_KMH) {
                // retida em movimento (idade <= 30 s): estimada, SEPARADA da distância medida; não é lacuna de tempo
                t.movingMs += dt;
                t.retainedMs += dt;
                t.retainedKm += ret * dt / 3_600_000.0;
            } else if (speed == null && dt <= MAX_STEP_MS && ret != null && Boolean.TRUE.equals(acc)) {
                // zero retido com ACC real ligada e link CAN vivo: parado-retido, não lacuna
                t.stoppedMs += dt;
                t.retainedStoppedMs += dt;
                tailStopped += dt;
            } else if (speed == null || dt > MAX_STEP_MS) {
                t.gapMs += dt;
                tailGap += dt;
            } else if (speed > MOVING_KMH) {
                t.movingMs += dt;
            } else {
                t.stoppedMs += dt;
                tailStopped += dt;
            }
        }
        if (speed != null && speed > MOVING_KMH) {
            lastMovingMs = now;
            tailStopped = tailGap = 0;
        } else if (engineOnNow && t.v4()) {   // motor ligado em marcha lenta também é atividade: o timeout não descarta o consumo parado
            lastMovingMs = now;
            tailStopped = tailGap = 0;
        }
        if (hasPrev && cumKm >= prevKm && cumFuelL >= prevFuel && cumBaseKm >= prevBase) {
            double dk = cumKm - prevKm, df = cumFuelL - prevFuel, db = cumBaseKm - prevBase;
            t.distKm += dk;
            t.obdFuelL += df;
            t.obdFuelKm += db;
            if (t.pricedL >= 0 && df > 0 && price != null) {   // custo por tick: litro com preço vigente; sem preço fica de fora (custo null)
                t.pricedL += df;
                t.pricedBrl += df * price;
            }
            if (t.fuelGapKm >= 0) t.fuelGapKm += Math.max(0, dk - db);   // distância SEM combustível (separada da lacuna de velocidade)
            segKm += dk; segFuel += df; segBase += db;
            if (segKm >= SEG_KM) closeSegment(now);
        }
        markBase(cumKm, cumFuelL, cumBaseKm, cumKnown, cumZero);
    }

    private void closeSegment(long now) {
        TripSegment s = new TripSegment(segIdx++, segStart + tripOffset, segKm, segFuel, Math.min(segBase, segKm));
        pending.add(s);
        all.add(s);
        segKm = segFuel = segBase = 0;
        segStart = now;
    }

    private void observeRaise(long now, RaiseTrip r) {
        obs(now, 0, r.aKm, r.aAvg);
        obs(now, 1, r.bKm, r.bAvg);
    }

    private void obs(long now, int i, RaiseTrip.Item km, RaiseTrip.Item avg) {
        if (km.value == null || avg.raw == null || km.simulated || avg.simulated || !avg.fd || !km.fd) return;
        if (km.state == BoardModel.State.MISSING || avg.state == BoardModel.State.MISSING) return;
        long age = Math.max(km.ageMs, avg.ageMs);
        long arrival = now - age;
        if (arrival <= raiseArr[i] + 1000) return;
        raiseArr[i] = arrival;
        if (age > RAISE_FRESH_MS && t.distKm > 0.2) return;   // quadro velho visto no meio da viagem: sem acumulado próprio do instante
        raise[i].observe(km.value, Double.valueOf(avg.raw), t.distKm, t.obdFuelL, t.obdFuelKm, t.gapMs, Math.max(0, t.fuelGapMs),
                Math.max(0, t.fuelGapKm));
    }

    private boolean checkEnd(long now, Double speed, Boolean acc) {
        // ACC falsa + velocidade CONHECIDA e parada: 3 s. Velocidade desconhecida (OBD/CAN mudos) exige 60 s: um glitch de ACC
        // junto de uma perda de dado não pode encerrar a viagem.
        long need = speed == null ? IGN_OFF_NO_SPEED_MS : IGN_OFF_CONFIRM_MS;
        if (accFalseSince >= 0 && now - accFalseSince >= need && (speed == null || speed <= MOVING_KMH)) {
            closeAt(accFalseSince, MyTrip.CloseReason.IGNITION);
            return true;
        }
        boolean reliable = t.ignitionSeen && lastAccMs >= 0 && now - lastAccMs <= ACC_FRESH_MS;
        long idle = now - lastMovingMs;
        if ((!reliable && idle >= idleTimeoutMs) || (reliable && idle >= IGN_MAX_IDLE_MS)) {
            MyTrip base = movingMark != null && movingMarkAt == lastMovingMs ? movingMark : null;
            if (base == null) {   // sem marco (não deveria ocorrer): ao menos a cauda de tempo
                t.stoppedMs = Math.max(0, t.stoppedMs - tailStopped);
                t.gapMs = Math.max(0, t.gapMs - tailGap);
            }
            tailStopped = tailGap = 0;
            closeAt(lastMovingMs, MyTrip.CloseReason.IDLE_TIMEOUT, base);
            return true;
        }
        return false;
    }

    private boolean worthKeeping() { return t.distKm >= 0.2 || t.movingMs >= MIN_MOVING_MS || idleWorth(t); }

    /** CALC 4: marcha lenta com combustível estimado (>= 0,01 L em >= 60 s conhecidos) vale guardar mesmo sem km: zero km não é zero consumo. */
    private static boolean idleWorth(MyTrip x) {
        return x.v4() && x.obdFuelL >= MyTrip.MIN_IDLE_L && x.fuelKnownMs >= MyTrip.MIN_IDLE_KNOWN_MS;
    }

    private void checkpointIfDue(long now, boolean force) {
        if (!worthKeeping()) return;
        boolean due = force || !sentOnce || now - lastCheckpoint >= CHECKPOINT_MS || t.distKm - cpKm >= CHECKPOINT_KM || now < lastCheckpoint;
        if (!due || (inflight && !force)) return;
        MyTrip s = snapshot(now);
        s.checkpointMs = now + tripOffset;
        final List<TripSegment> send = new ArrayList<>(pending);
        final String id = t.id;
        sentOnce = true;
        inflight = true;
        lastCheckpoint = now;   // também após falha: tenta de novo no próximo intervalo, não a cada tick
        cpKm = t.distKm;
        repo.commitAsync(s, send, ok -> onCheckpointDone(id, send, ok));
    }

    /** Confirmação (qualquer thread): só com escrita confirmada os trechos saem da fila e a viagem conta como gravada. */
    private synchronized void onCheckpointDone(String id, List<TripSegment> sent, boolean ok) {
        inflight = false;
        if (!open || t == null || !id.equals(t.id)) return;
        if (ok) {
            persisted = true;
            pending.removeAll(sent);   // os enviados, não "os N primeiros": dois envios seguidos descartavam um trecho novo
        }
    }

    /** Cópia da viagem com o Raise aplicado (base restaurada + janelas desta execução). */
    private MyTrip snapshot(long now) {
        MyTrip s = t.copy();
        TripRaiseDelta.Result a = raise[0].result(), b = raise[1].result();
        TripRaiseDelta.Result best = b.any() && (!a.any() || b.km > a.km) ? b : a;
        s.raiseL = baseRaiseL;
        s.raiseKm = baseRaiseKm;
        s.raiseObdL = baseRaiseObdL;
        s.raiseObdKm = baseRaiseObdKm;
        s.raiseGapMs = baseRaiseGapMs;
        s.raiseGapKm = baseRaiseGapKm;
        if (best.any()) {
            s.raiseGapMs += best.fuelGapMs;
            s.raiseGapKm += best.fuelGapKm;
            s.raiseL += best.liters;
            s.raiseKm += best.km;
            s.raiseObdL += best.obdLiters;
            s.raiseObdKm += best.obdBaseKm;
            s.raiseTrip = best == b ? "B" : "A";
        }
        s.engineOn = engineOnNow;
        if (s.v4()) {
            // sem mudança de preço: o próprio preço (exato, sem deriva de ponto flutuante); com mudança: médio ponderado pelos litros
            s.pricePerL = s.priceChanges == 0 || s.pricedL <= 0 ? price : Double.valueOf(s.pricedBrl / s.pricedL);
            s.priceSrc = s.priceChanges > 0 ? "misto" : priceSrc;
        } else {
            s.pricePerL = price;
            s.priceSrc = priceSrc;
        }
        s.endMs = 0;
        s.closed = false;
        return s;
    }

    private void closeAt(long endMs, MyTrip.CloseReason reason) { closeAt(endMs, reason, null); }

    /** {@code base} (IDLE_TIMEOUT): contadores do último instante com movimento: tempo, litros, lacunas e retenção da MESMA janela. */
    private void closeAt(long endMs, MyTrip.CloseReason reason, MyTrip base) {
        if (!open) return;
        if (segKm >= 0.2) closeSegment(endMs);
        MyTrip s = base != null ? base : snapshot(endMs);
        if (base != null) {
            if (!s.v4()) { s.pricePerL = price; s.priceSrc = priceSrc; }
            s.civilJumps = t.civilJumps; s.speedSrc = t.speedSrc; s.ignitionSeen = t.ignitionSeen;
            s.resumes = t.resumes; s.fuelMethod = t.fuelMethod; s.fuelParams = t.fuelParams;
        }
        s.endMs = Math.max(endMs + tripOffset, t.startMs + 1);
        s.closed = true;
        s.reason = reason;
        s.checkpointMs = s.endMs;
        finalizeClose(s, persisted || sentOnce);
        open = false;
        persisted = false;
        t = null;
        hasPrev = false;
        accFalseSince = -1;
        noAccMoveMs = 0;
        pending.clear();
        all.clear();
        movingMark = null;
        movingMarkAt = Long.MIN_VALUE;
    }

    private void finalizeClose(MyTrip s, boolean wasPersisted) {
        if (!idleWorth(s) && (s.totalKm() < MIN_KM || (s.movingMs >= 0 && s.movingMs < MIN_MOVING_MS && s.distKm < 1.0))) {
            if (wasPersisted) repo.delete(s.id);   // curta demais para ser viagem
            lastClosed = null;
            return;
        }
        send(new Unsaved(s, new ArrayList<>(pending)));
        lastClosed = s;
        if (listener != null) listener.onClosed(s);
    }

    // ---- fechamento que não gravou: fica na memória e é reenviado

    private static final int MAX_CLOSE_TRIES = 40;   // ~10 min; depois a viagem segue aberta no banco e é fechada no próximo início

    private static final class Unsaved {
        final MyTrip trip;
        final List<TripSegment> segs;
        int tries;

        Unsaved(MyTrip trip, List<TripSegment> segs) { this.trip = trip; this.segs = segs; }
    }

    private final List<Unsaved> unsaved = new ArrayList<>();
    private long lastRetry;

    private void send(Unsaved u) {
        u.tries++;
        repo.commitAsync(u.trip, u.segs, ok -> { if (!ok) keep(u); });
    }

    private synchronized void keep(Unsaved u) {
        if (u.tries < MAX_CLOSE_TRIES) unsaved.add(u);
    }

    private void retryUnsaved(long now) {
        if (unsaved.isEmpty() || (now >= lastRetry && now - lastRetry < CHECKPOINT_MS)) return;
        lastRetry = now;
        List<Unsaved> again = new ArrayList<>(unsaved);
        unsaved.clear();
        for (Unsaved u : again) send(u);
    }

    // ---- órfãs (queda de energia)

    private void resolveOrphans(long now, Boolean acc, Double speed) {
        List<MyTrip> list = orphans;
        boolean planned = plannedRestart;
        MyTrip last = list.get(list.size() - 1);
        // CALC 4: a mais recente tinha o motor ligado no checkpoint (marcha lenta, fila). Retoma se o motor está ligado AGORA; se a RPM
        // ainda não chegou (OBD conectando), espera até ENGINE_RESUME_MS do checkpoint; RPM conhecida abaixo do limiar = nova ignição.
        boolean engineResume = false;
        if (!canResume(last, civil(now), acc, planned) && engineCandidate(last, civil(now), acc)) {
            // carro andando (> START_KMH) com a órfã de motor ligado = a mesma viagem; só espera a RPM com o carro parado (senão os km se perdem)
            if (engRawSince >= 0 || (speed != null && speed > START_KMH)) engineResume = true;
            else if (!engineKnownNow) return;   // adia: orphans e plannedRestart ficam como estão
        }
        orphans = null;
        plannedRestart = false;
        for (int i = 0; i < list.size(); i++) {
            MyTrip o = list.get(i);
            boolean newest = i == list.size() - 1;
            if (newest && (engineResume || canResume(o, civil(now), acc, planned))) {
                resume(o, now);
            } else {
                o.closed = true;
                o.reason = MyTrip.CloseReason.POWER_LOSS;
                o.endMs = Math.max(o.checkpointMs, o.startMs + 1);
                o.checkpointMs = o.endMs;
                finalizeClose(o, true);
            }
        }
    }

    /**
     * DECISÃO DE PROJETO: o limite de retomada é {@link #START_KMH} (5 km/h). Reboot com o carro andando <= 5 km/h (fila, manobra) fecha a
     * viagem como queda de energia e a próxima abre outra: não dá para distinguir de "carro desligado" sem ACC; o custo é uma viagem
     * dividida, nunca duas ignições fundidas. Retoma só se a central caiu RODANDO e voltou rápido (reboot no meio da viagem); parado no último checkpoint = carro desligado. */
    static boolean canResume(MyTrip o, long now, Boolean acc) { return canResume(o, now, acc, false); }

    /**
     * Reinício PLANEJADO (o app recebeu PREPARE_UPDATE neste boot; campo 2026-12-07 08:09): não é queda de energia nem nova
     * ignição, então retoma mesmo parado, até {@link #PLANNED_RESUME_MS} depois do último checkpoint. ACC falsa nunca retoma.
     */
    static boolean canResume(MyTrip o, long now, Boolean acc, boolean planned) {
        if (Boolean.FALSE.equals(acc) || now < o.checkpointMs) return false;
        if (planned) return now - o.checkpointMs <= PLANNED_RESUME_MS;
        return now - o.checkpointMs <= RESUME_MS && o.lastSpeed > START_KMH;
    }

    /** Órfã v4 com motor ligado no checkpoint, recente e sem ACC falsa: candidata à retomada por motor ligado. */
    static boolean engineCandidate(MyTrip o, long civilNow, Boolean acc) {
        return o.v4() && o.engineOn && !Boolean.FALSE.equals(acc) && civilNow >= o.checkpointMs && civilNow - o.checkpointMs <= ENGINE_RESUME_MS;
    }

    /** Janela de retomada após reinício planejado (atualização do app). */
    public static final long PLANNED_RESUME_MS = 10L * 60_000L;

    private boolean plannedRestart;

    /** Este processo nasceu de uma atualização planejada (marcada pelo PREPARE_UPDATE): vale só para as órfãs da carga. */
    public synchronized void setPlannedRestart(boolean planned) { plannedRestart = planned; }

    /**
     * Número do próximo trecho na retomada. Se a leitura falhou, começar do zero sobrescreveria os trechos gravados: como cada um
     * tem pelo menos {@link #SEG_KM}, a distância dá um número que com certeza está livre (fica uma lacuna, não uma perda).
     */
    static int nextSegment(List<TripSegment> saved, boolean unreadable, MyTrip o) {
        if (!saved.isEmpty() && !unreadable) return saved.get(saved.size() - 1).idx + 1;
        return unreadable ? (int) Math.ceil(o.distKm / SEG_KM) + 1 : 0;
    }

    private void resume(MyTrip o, long now) {
        long outage = Math.max(0, civil(now) - o.checkpointMs);   // a queda é tempo sem dado
        long moving = o.movingMs, stopped = o.stoppedMs, gap = o.gapMs + outage;
        double rl = o.raiseL, rk = o.raiseKm, rol = o.raiseObdL, rok = o.raiseObdKm;
        boolean legacy = o.legacyFuel();
        long fKnown = o.fuelKnownMs, fZero = o.fuelZeroMs, fGap = o.fuelGapMs + outage, rGapMs = o.raiseGapMs;
        double fGapKm = o.fuelGapKm, rGapKm = o.raiseGapKm;
        open = true;
        persisted = true;
        sentOnce = true;
        inflight = false;
        t = o;
        t.closed = false;
        t.endMs = 0;
        t.resumes++;
        resetCounters();
        t.movingMs = moving;
        t.stoppedMs = stopped;
        t.gapMs = gap;
        baseRaiseL = rl; baseRaiseKm = rk; baseRaiseObdL = rol; baseRaiseObdKm = rok;
        if (legacy) {   // continua legado: nada de contabilidade parcial que pareça completa
            t.fuelGapMs = -1;
            t.fuelGapKm = -1;
            t.fuelKnownMs = fKnown;
            t.fuelZeroMs = fZero;
            t.calcVersion = MyTrip.CALC_LEGACY;
        } else {
            t.fuelKnownMs = fKnown;
            t.fuelZeroMs = fZero;
            t.fuelGapMs = fGap;
            t.fuelGapKm = fGapKm;
            baseRaiseGapMs = rGapMs;
            baseRaiseGapKm = rGapKm;
        }
        tripOffset = offset;
        openMono = now;
        trackedPrice = price;
        segIdx = nextSegment(repo.segments(o.id), repo.readError() != null, o);
        lastMovingMs = now;
        lastCheckpoint = now;
        segStart = now;
        cpKm = t.distKm;
    }
}
