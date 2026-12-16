package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * Seleção de fonte POR MÉTRICA do computador de bordo (CAN primeiro). Lógica pura, sem Android; a UI só chama
 * {@link #update} (a ~1 Hz) e lê {@link #reading}. Regras (vehicle-api/vehicle_api.json, metric_selection):
 * <ol>
 *   <li>Por métrica: CAN (NWD) quando válido e atual; senão OBD-II (se houver snapshot do provider OBD); senão
 *       "Estimado" (só onde a regra permite: consumo instantâneo por MAF+velocidade, média e distância pela viagem local
 *       {@link TripEstimator}); senão "—".</li>
 *   <li>Todo valor carrega a origem (CAN / OBD-II / Estimado / SIMULADO) e o estado (ao vivo / vencido). Fonte simulada
 *       SEMPRE vira SIMULADO, mesmo quando o transporte seria CAN ou OBD (regra 3 do projeto).</li>
 *   <li>Consumo SEMPRE em km/L, convertido só de L/100 km positivo e válido. Parado (&lt;= 3 km/h), dado vencido ou cálculo
 *       inválido => "—" (o consumo instantâneo nunca segura valor antigo).</li>
 *   <li>Valores BRUTOS da NWD (board.*, unidade não declarada) NUNCA viram km/L, km ou autonomia: aparecem apenas como
 *       nota "bruto N (unidade n/d)" quando a métrica fica sem valor.</li>
 *   <li>Autonomia: {@link Metric#RANGE} é a ORIGINAL (painel da NWD/CAN; hoje sem fonte ligada) e
 *       {@link Metric#RANGE_EST} a estimada pelo 308 OS (nível do tanque x tanque do perfil x consumo médio), só com nível
 *       de combustível válido e média; sem nível = "—", nunca 0. {@link #rangeBest()} escolhe a original e, na falta,
 *       a estimada (rótulo "Estimado").</li>
 *   <li>Parado (&lt; 2 km/h, motor girando): consumo em L/h ({@link Metric#FUEL_LH}) estimado pelo ar (MAF ou MAP);
 *       em deslocamento, km/L. Corte de injeção (heurística {@link FuelCutoff}, premissa) zera o instantâneo, marcado
 *       "cut-off".</li>
 * </ol>
 * Frescor: um snapshot só vale se tiver até {@link #SNAPSHOT_MAX_AGE_MS} (rules.staleness_ms); o CAN já entrega null +
 * id em {@code stale} quando seu dado passou de 30 s (NwdCanProvider). Perdendo todas as fontes, o último valor continua
 * visível por até {@link #HOLD_MS}, marcado "vencido há N s" (exceto consumo instantâneo).
 */
public final class BoardModel {
    /** Idade máxima do snapshot de uma fonte (contrato rules.staleness_ms). */
    public static final long SNAPSHOT_MAX_AGE_MS = 3000;
    /**
     * Só para snapshots OBD-II SEM carimbos por sinal (legado/teste): validade do snapshot inteiro. Com carimbos
     * ({@link VehicleSnapshot#signals}) vale a validade POR SINAL do {@link SignalBank} (rápido/médio/lento); o carimbo de
     * um sinal nunca é renovado por outro.
     */
    public static final long OBD_SNAPSHOT_MAX_AGE_MS = 10_000;
    /** Por quanto tempo o último valor continua visível, marcado como vencido. */
    public static final long HOLD_MS = 30_000;

    /** {@link Reading#ageMs} de um acumulado sem nenhuma amostra nesta sessão (ex.: viagem restaurada após reinício). */
    public static final long AGE_NONE = -1;

    /** Ordem dos cartões 2x4 (PDF pág. 4). */
    public enum Metric {
        AVG("Consumo médio", "km/L", 1, 0, 200, true, "avg_consumption_l100", true),
        INST("Consumo instantâneo", "km/L", 1, 0, 200, false, "instant_consumption_l100", false),
        RANGE("Autonomia", "km", 0, 0, 2000, true, "range_km", true),
        TRIP("Distância da viagem", "km", -1, 0, 99999, true, "trip_km", true),
        SPEED("Velocidade", "km/h", 0, 0, 250, true, "speed_kmh", false),
        RPM("Rotação", "rpm", 0, 0, 7000, true, "rpm", false),
        COOLANT("Temp. do motor", "°C", 0, -40, 150, true, "coolant_temp_c", false),
        OUTSIDE("Temp. externa", "°C", 0, -40, 60, true, "outside_temp_c", false),
        /** DERIVADAS (só estimativa do 308 OS; sem leitura direta): consumo parado e autonomia estimada. */
        FUEL_LH("Consumo parado", "L/h", 1, 0, 100, false, "fuel_rate_lh", false, true),
        RANGE_EST("Autonomia estimada", "km", 0, 0, 2000, true, "autonomy_estimated", false, true);

        public final String label, unit, signalId;
        /** Casas decimais (-1 = adaptativo: 0 a partir de 100). */
        public final int decimals;
        public final double min, max;
        /** Pode mostrar o último valor "vencido" por até HOLD_MS. */
        public final boolean hold;
        /** Valor que, vindo do CAN, é calculado pelo painel da NWD (rótulo "painel"). */
        public final boolean panel;
        /** Só existe como estimativa do 308 OS (não vem do CAN/OBD): cartões 2x4 e testes de fonte ignoram. */
        public final boolean derived;

        Metric(String label, String unit, int decimals, double min, double max, boolean hold, String signalId, boolean panel) {
            this(label, unit, decimals, min, max, hold, signalId, panel, false);
        }

        Metric(String label, String unit, int decimals, double min, double max, boolean hold, String signalId, boolean panel,
               boolean derived) {
            this.derived = derived;
            this.label = label;
            this.unit = unit;
            this.decimals = decimals;
            this.min = min;
            this.max = max;
            this.hold = hold;
            this.signalId = signalId;
            this.panel = panel;
        }
    }

    public enum Origin {
        CAN("CAN"), OBD("OBD-II"), ESTIMATED("Estimado"), SIMULATED("SIMULADO"), NONE("—"),
        /** Computador de bordo ORIGINAL da caixa Raise (quadros 2E 33/34/35), só como leitura VALIDADA (ver {@link RaiseTrip}). */
        RAISE(RaiseTrip.ORIGIN), OEM("OEM");
        public final String label;
        Origin(String label) { this.label = label; }
    }

    public enum State { LIVE, STALE, MISSING }

    /** Transporte de onde o dado veio (só para o texto do rótulo e a escolha da fonte). */
    public enum Kind { CAN, OBD, SIM, OTHER }

    /** Resultado imutável para um cartão. */
    public static final class Reading {
        public final Metric metric;
        /** Valor numérico (null = "—"). Para STALE é o último valor válido. */
        public final Double value;
        public final Origin origin;
        public final Kind kind;
        public final boolean estimated;
        public final State state;
        /** Idade do dado (ms): snapshot (LIVE) ou desde o último valor bom (STALE). */
        public final long ageMs;
        /** Só quando MISSING e a NWD tem valor BRUTO sem unidade: "bruto 6,4 (unidade n/d)". */
        public final String rawNote;
        /** Motivo curto quando MISSING e sem nota bruta. */
        public final String why;
        /** Marca da leitura (ex.: "cut-off" = injeção cortada, valor 0 legítimo); null = nenhuma. */
        public final String tag;

        Reading(Metric metric, Double value, Origin origin, Kind kind, boolean estimated, State state, long ageMs,
                String rawNote, String why) {
            this(metric, value, origin, kind, estimated, state, ageMs, rawNote, why, null);
        }

        Reading(Metric metric, Double value, Origin origin, Kind kind, boolean estimated, State state, long ageMs,
                String rawNote, String why, String tag) {
            this.tag = tag;
            this.metric = metric;
            this.value = value;
            this.origin = origin;
            this.kind = kind;
            this.estimated = estimated;
            this.state = state;
            this.ageMs = ageMs;
            this.rawNote = rawNote;
            this.why = why;
        }

        public boolean isSimulated() { return origin == Origin.SIMULATED; }

        /** "11,8" ou "—" (sem unidade; nunca mostra km/L sem valor). */
        public String display() { return value == null ? "—" : format(metric, value); }

        /** Unidade, vazia quando o valor é "—". */
        public String unit() { return value == null ? "" : metric.unit; }

        /** Texto da origem: "CAN", "OBD-II", "Estimado", "SIMULADO CAN", "SIMULADO Estimado" ou "—". */
        public String originText() {
            if (origin == Origin.SIMULATED) {
                String suffix = estimated ? " Estimado" : kind == Kind.CAN ? " CAN" : kind == Kind.OBD ? " OBD-II" : "";
                return "SIMULADO" + suffix;
            }
            return origin.label;
        }

        /** Linha de rodapé do cartão: "CAN • ao vivo", "OBD-II • vencido há 12 s", "bruto 6,4 (unidade n/d)"... */
        public String label() {
            switch (state) {
                case LIVE:
                    return originText() + " • " + (tag != null ? tag : estimated ? estimateDetail(metric) : (metric.panel && origin == Origin.CAN) ? "painel" : "ao vivo");
                case STALE:
                    if (ageMs == AGE_NONE) return originText() + " • restaurado, sem dado novo";
                    return originText() + " • " + staleText(ageMs);
                default:
                    return rawNote != null ? rawNote : (why == null ? "sem leitura" : why);
            }
        }
    }

    /** Complemento do rótulo de uma estimativa (o que a sustenta). */
    static String estimateDetail(Metric m) {
        switch (m) {
            case INST: return "calculado do motor";
            case AVG: return "viagem local";
            case TRIP: return "trip local";
            case FUEL_LH: return "calculado do motor";
            case RANGE_EST: return "nível × média";
            default: return "calculado";
        }
    }

    /** Fonte já classificada (um snapshot). */
    private static final class Src {
        final VehicleSnapshot s;
        final Kind kind;
        final boolean fresh;
        final boolean simulated;

        Src(VehicleSnapshot s, Kind kind, boolean fresh) {
            this.s = s;
            this.kind = kind;
            this.fresh = fresh;
            this.simulated = s.simulated;
        }

        /** Carimbo por sinal: OBD ({@code signals}) ou NWD CAN ({@code carSignals}, DATA-01); null = só a idade do snapshot. */
        private VehicleSnapshot.Signal sig(String signalId) {
            if (signalId == null) return null;
            VehicleSnapshot.Signal g = s.signals.get(signalId);
            return g != null ? g : s.carSignals.get(signalId);
        }

        /**
         * Idade do dado de UM sinal: com carimbo por sinal é a dele (+ o tempo desde a montagem do snapshot); senão a do
         * snapshot.
         */
        long ageOf(String signalId, long nowMs) {
            VehicleSnapshot.Signal g = sig(signalId);
            long sinceBuild = Math.max(0, nowMs - s.timestampMs);
            if (g != null && g.ageMs >= 0) return g.ageMs + sinceBuild;
            return sinceBuild;
        }

        /**
         * Sinal com carimbo próprio já além do limite do seu nível (envelhece depois da montagem do snapshot): vale como
         * STALE mesmo que o snapshot tenha sido montado com ele LIVE. Sem carimbo/limite (CAN, simulado): false.
         */
        boolean signalExpired(String signalId, long nowMs) {
            VehicleSnapshot.Signal g = sig(signalId);
            return g != null && g.limitMs > 0 && ageOf(signalId, nowMs) > g.limitMs;
        }
    }

    /**
     * Velocidade CAN RETIDA (km/h): último valor observado, sem nova observação mas com idade <= {@link NwdCarMerger#STALE_MS} (30 s)
     * e quadro CAN recente. Só existe quando nenhuma velocidade está LIVE (OBD fresco sempre vence) e nunca de fonte simulada.
     * Não é medição: alimenta SÓ a contabilidade "retida/estimada" da viagem ({@link MyTrip#retainedKm}), nunca a distância medida.
     */
    private static Double retainedCanSpeed(List<Src> srcs, long nowMs) {
        for (Src s : srcs) {
            if (s.kind != Kind.CAN || !s.fresh || s.simulated) continue;
            VehicleSnapshot.Signal g = s.s.carSignals.get("speed_kmh");
            if (g == null || g.state != SignalBank.State.STALE || g.value == null) continue;
            if (s.ageOf("speed_kmh", nowMs) > NwdCarMerger.STALE_MS) continue;
            double v = g.value;
            if (Double.isNaN(v) || Double.isInfinite(v) || v < 0 || v > 300) continue;
            return Double.valueOf(v);
        }
        return null;
    }

    private static final class Held {
        final double value;
        final Origin origin;
        final Kind kind;
        final boolean estimated;
        final long atMs;

        Held(double value, Origin origin, Kind kind, boolean estimated, long atMs) {
            this.value = value;
            this.origin = origin;
            this.kind = kind;
            this.estimated = estimated;
            this.atMs = atMs;
        }
    }

    private final TripEstimator trip = new TripEstimator();
    private final TripRecorder recorder = new TripRecorder();
    private NwdTripStore raiseStore;
    private RaiseTrip raise = RaiseTrip.compute(null, new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN), 0);
    private static final long OEM_CARD_MAX_AGE_MS = 5_000;
    private Reading instantFallback = missing(Metric.INST, null, "sem dado");
    private Double odoKm;
    private long odoAtMs = -1;
    private final Held[] held = new Held[Metric.values().length];
    private final Reading[] out = new Reading[Metric.values().length];
    private boolean anySource;

    public BoardModel() {
        for (Metric m : Metric.values()) out[m.ordinal()] = missing(m, null, "sem fonte");
    }

    /** Viagem local (estimativa) — para zerar ou inspecionar. */
    public TripEstimator localTrip() { return trip; }

    /** true se o último update recebeu algum snapshot utilizável (senão a UI diz "sem fonte"). */
    public boolean hasSource() { return anySource; }

    public Reading reading(Metric m) { return out[m.ordinal()]; }

    private long updatedMono = Long.MIN_VALUE;

    /** Leitura reclassificada pela idade com o relógio monotônico atual, SEM recalcular nada (sem integração, sem viagem, sem cache novo). */
    public Reading readingAt(Metric m, long nowMono) { return aged(reading(m), sinceUpdate(nowMono)); }

    /** Tempo desde o último {@code update} (0 se nunca atualizado ou relógio recuou). */
    public long sinceUpdate(long nowMono) { return updatedMono == Long.MIN_VALUE || nowMono < updatedMono ? 0 : nowMono - updatedMono; }

    /**
     * Apresentação do envelhecimento: uma leitura LIVE cujo dado passou do TTL da sua fonte desde o último update vira STALE (ou
     * MISSING sem retenção/fora da retenção). Pura: nenhum estado do modelo muda; o timestamp de evidência não é renovado.
     */
    public static Reading aged(Reading r, long elapsedMs) {
        if (r == null || r.state != State.LIVE || elapsedMs <= 0) return r;
        long age = r.ageMs + elapsedMs;
        long ttl = r.origin == Origin.RAISE ? NwdTripStore.TTL_MS : r.kind == Kind.OBD ? OBD_SNAPSHOT_MAX_AGE_MS : SNAPSHOT_MAX_AGE_MS;
        if (age <= ttl) return r;
        long hold = r.origin == Origin.RAISE ? RaiseTrip.HOLD_FD_MS : HOLD_MS;
        if (!r.metric.hold || r.value == null || age > ttl + hold)
            return new Reading(r.metric, null, Origin.NONE, r.kind, false, State.MISSING, 0, null, null, null);
        return new Reading(r.metric, r.value, r.origin, r.kind, r.estimated, State.STALE, age, null, null, r.tag);
    }

    private List<Src> lastSrcs = new ArrayList<>();

    /**
     * Leitura por variável de um sinal do OBD-II (valor, carimbos monotônicos de tentativa e de resposta válida, origem,
     * qualidade e estado LIVE/STALE/UNAVAILABLE) como vista no último {@link #update}; null = nenhuma fonte o carimba.
     */
    public VehicleSnapshot.Signal signal(String signalId) {
        for (Src s : lastSrcs) {
            VehicleSnapshot.Signal g = s.s.signals.get(signalId);
            if (g != null) return g;
        }
        return null;
    }

    /** Classifica pelo campo source do snapshot (contrato: nwd_can, obd2_*; o resto só vale se simulado). */
    static Kind kindOf(VehicleSnapshot s) {
        String src = s.source == null ? "" : s.source;
        if (src.startsWith("nwd_can")) return Kind.CAN;
        if (src.startsWith("obd2")) return Kind.OBD;
        return s.simulated ? Kind.SIM : Kind.OTHER;
    }

    /**
     * Recalcula todas as métricas. {@code snaps}: snapshots atuais das fontes disponíveis, em qualquer ordem (null é
     * ignorado). Fontes reais desconhecidas ("none", legado) são ignoradas; simuladas valem, rotuladas SIMULADO.
     */
    public void update(long nowMs, VehicleSnapshot... snaps) { update(nowMs, nowMs, snaps); }

    private String fuelMethodTag, fuelParamsText;

    /** Método da estimativa de combustível do último update ("maf" lido ou "map_sd" estimado por MAP/RPM/IAT); null = nenhuma. */
    public String fuelMethodTag() { return fuelMethodTag; }

    /** Parâmetros dessa estimativa (VE efetiva, fator, AFR, etanol): texto curto gravado por viagem. */
    public String fuelParamsText() { return fuelParamsText; }

    /**
     * {@code monoMs}: relógio MONOTÔNICO só para integrar a viagem local (dt entre ticks): salto da hora civil ({@code nowMs}) não
     * fabrica nem apaga distância. {@code nowMs} segue sendo a base das idades dos snapshots (carimbados em horário civil).
     */
    public void update(long nowMs, long monoMs, VehicleSnapshot... snaps) {
        updatedMono = monoMs;
        List<Src> primary = new ArrayList<>(), secondary = new ArrayList<>();
        if (snaps != null) {
            for (VehicleSnapshot s : snaps) {
                if (s == null) continue;
                Kind k = kindOf(s);
                if (k == Kind.OTHER) continue;
                long age = nowMs - s.timestampMs;
                // OBD: ciclo de coleta de ~5 s (carimbo = fim da coleta), então a janela é maior que a da CAN (3 s); o valor
                // individual segurado há mais de 3 s já vem em stale (por sinal), então não vira "ao vivo".
                long maxAge = k == Kind.OBD ? OBD_SNAPSHOT_MAX_AGE_MS : SNAPSHOT_MAX_AGE_MS;
                // OBD com carimbos por sinal: a validade é DO SINAL (campo null = não LIVE), não do snapshot inteiro
                boolean perSignal = k == Kind.OBD && !s.signals.isEmpty();
                boolean fresh = s.timestampMs > 0 && (perSignal || age <= maxAge);
                Src src = new Src(s, k, fresh);
                (k == Kind.OBD ? secondary : primary).add(src);
            }
        }
        List<Src> srcs = new ArrayList<>(primary);
        srcs.addAll(secondary);
        anySource = !srcs.isEmpty();
        lastSrcs = srcs;

        // 1) sinais diretos (velocidade primeiro: o consumo instantâneo depende dela)
        Reading speed = direct(Metric.SPEED, nowMs, srcs, null);
        Double speedLive = speed.state == State.LIVE ? speed.value : null;
        Reading[] r = new Reading[Metric.values().length];
        r[Metric.SPEED.ordinal()] = speed;
        for (Metric m : Metric.values()) {
            if (m == Metric.SPEED) continue;
            r[m.ordinal()] = direct(m, nowMs, srcs, speedLive);
        }

        // 2) viagem local: velocidade atual (de qualquer fonte) e vazão de ar atual do OBD (MAF ou estimada por MAP)
        FuelNow fn = fuelNow(srcs, speedLive, nowMs);
        Double maf = fn == null ? null : fn.air;
        boolean mafSim = fn != null && fn.src.simulated;
        if (fn != null) trip.setEthanolPct(fn.ethanol);   // flex: mistura real (PID 52) quando lida
        mixActive = fn != null;                            // R8: texto "lida" x "premissa" para a UI (sem mudar o cálculo)
        mixRead = fn == null ? null : readEthanol(fn.src.s);
        mixSimulated = fn != null && fn.src.simulated;
        boolean cutoff = fn != null && fn.cutoff;
        boolean simFlag = speed.state == State.LIVE && (speed.isSimulated() || (maf != null && mafSim));
        Reading rpmNow = r[Metric.RPM.ordinal()];
        // motor parado COMPROVADO: rotação real, atual e < 1 rpm (ACC ligada sozinha não prova nada)
        boolean engineOff = rpmNow.state == State.LIVE && rpmNow.value != null && rpmNow.value < 1.0 && !rpmNow.isSimulated();
        trip.setEngineRpm(rpmNow.state == State.LIVE && !rpmNow.isSimulated() ? rpmNow.value : null);   // entrada do gravador (início por motor)
        trip.setRetainedKmh(speedLive == null ? retainedCanSpeed(srcs, nowMs) : null);   // só para a contabilidade separada da viagem
        trip.feed(monoMs, speedLive, maf, simFlag, cutoff, engineOff);
        fuelMethodTag = fn == null ? null : fn.sdBased ? "map_sd" : "maf";
        // R8 passo 6: fn.ethanol já vem com a queda para a premissa (nunca null no app), então a origem sai de mixRead (PID 52 lido).
        fuelParamsText = fn == null ? null : String.format(java.util.Locale.US, "ve=%.2f;fator=%.2f;afr=%.1f;etanol=%s;etanol_src=%s;calib=%d",
                effectiveVe(), veFactor, VehicleProfile.get().fuelAfr(fn.ethanol == null ? 0.0 : fn.ethanol),
                fn.ethanol == null ? "0" : String.format(java.util.Locale.US, "%.0f", fn.ethanol),
                mixRead != null ? "lido" : "premissa", calibVersion);
        recorder.feed(nowMs, monoMs, speedLive, maf, fn == null ? null : fn.ethanol, simFlag, cutoff, speedSrc(speed), realAcc(srcs));
        trackOdometer(srcs, nowMs);
        // calibração: só o ar estimado por MAP (depende da VE), normalizado para a VE base; simulado nunca entra
        Double lhBase = fn != null && fn.sdBased ? fn.lhRaw / veFactor : null;
        meter.feed(monoMs, speedLive, lhBase, cutoff, simFlag || (fn != null && fn.src.simulated));
        if (tripCalibration != null && raiseStore != null) {
            tripCalibration.observe(monoMs, meter, raiseStore.latest(NwdTripFrame.TRIP_A));
        }

        // 3) estimativas onde a regra permite, só para o que ficou sem leitura direta
        r[Metric.INST.ordinal()] = estimateInst(r[Metric.INST.ordinal()], srcs, speedLive, nowMs, fn);
        instantFallback = r[Metric.INST.ordinal()];
        r[Metric.AVG.ordinal()] = estimateAvg(r[Metric.AVG.ordinal()], nowMs);
        r[Metric.TRIP.ordinal()] = estimateTrip(r[Metric.TRIP.ordinal()], nowMs);
        promoteRaise(r, speedLive, nowMs);
        r[Metric.FUEL_LH.ordinal()] = fuelRate(fn, speedLive, nowMs);
        r[Metric.RANGE_EST.ordinal()] = estimateRange(r[Metric.AVG.ordinal()], srcs, nowMs);

        // 4) memória do último valor bom e "vencido"
        for (Metric m : Metric.values()) {
            Reading x = r[m.ordinal()];
            int i = m.ordinal();
            if (x.state == State.LIVE) {
                // OBD: o "vencido há N s" conta desde a última RESPOSTA do sinal, não desde esta atualização do modelo
                long at = x.kind == Kind.OBD && x.ageMs > 0 && x.ageMs <= SNAPSHOT_MAX_AGE_MS * 20 ? nowMs - x.ageMs : nowMs;
                held[i] = new Held(x.value, x.origin, x.kind, x.estimated, at);
                out[i] = x;
            } else if (m.hold && held[i] != null && nowMs - held[i].atMs <= HOLD_MS && nowMs >= held[i].atMs) {
                Held h = held[i];
                out[i] = new Reading(m, h.value, h.origin, h.kind, h.estimated, State.STALE, nowMs - h.atMs, null, null);
            } else {
                if (!m.hold || held[i] == null || nowMs - held[i].atMs > HOLD_MS) held[i] = null;
                out[i] = x;
            }
        }
    }

    // ---- computador de bordo original (Raise), hodômetro e gravador de viagens

    /** Fonte dos quadros Raise (null = sem fonte). O app usa {@link NwdTripStore#get()}; testes injetam a sua. */
    public void setRaiseStore(NwdTripStore store) { raiseStore = store; }

    /**
     * Computador de bordo ORIGINAL (Raise) como lido no último {@link #update}, com origem, estado e a marca "experimental"
     * enquanto o perfil não o declarar validado. Enquanto não validado NÃO alimenta nenhuma métrica de {@link #reading}: a UI
     * mostra lado a lado com a estimativa, sem misturar.
     */
    public RaiseTrip raise() { return raise; }

    /** Gravador de viagens (histórico); a UI/BoardFeed liga o destino com {@link TripRecorder#setSink}. */
    public TripRecorder recorder() { return recorder; }

    /** Hodômetro REAL (km) do último snapshot não simulado e atual; mantido até {@link #ODO_HOLD_MS}; null = indisponível. */
    public Double odometerKm(long nowMs) {
        return odoKm != null && odoAtMs >= 0 && nowMs - odoAtMs >= 0 && nowMs - odoAtMs <= ODO_HOLD_MS ? odoKm : null;
    }

    /** Por quanto tempo o último hodômetro real continua válido (o CAN só publica na mudança; km só cresce). */
    public static final long ODO_HOLD_MS = 600_000;

    private void trackOdometer(List<Src> srcs, long nowMs) {
        for (Src s : srcs) {
            Float o = s.s.odometerKm;
            if (!s.fresh || s.simulated || o == null || o.isNaN() || o.isInfinite() || o <= 0f || o >= 10_000_000f) continue;
            odoKm = Double.valueOf(o);
            odoAtMs = nowMs;
            return;
        }
    }

    /** Ignição/ACC REAL e atual (nunca simulada); null = desconhecida. */
    private static Boolean realAcc(List<Src> srcs) {
        for (Src s : srcs) if (s.fresh && !s.simulated && s.s.accOn != null) return s.s.accOn;
        return null;
    }

    private static String speedSrc(Reading speed) {
        if (speed.state != State.LIVE) return null;
        return speed.kind == Kind.CAN ? TripHistory.SRC_CAN : speed.kind == Kind.OBD ? TripHistory.SRC_OBD : TripHistory.SRC_OTHER;
    }

    /**
     * Prioridade por métrica: original (Raise) CONFIRMADO &gt; OBD real &gt; estimado. Confirmado = quadro FD (campo 2026-12-06) ou
     * {@code signals.raise_trip.validated} (perfil, 2E); o consumo ainda exige a unidade conhecida. Experimental NUNCA sobrescreve nada (fica em {@link #raise()}).
     */
    private void promoteRaise(Reading[] r, Double speedLive, long nowMs) {
        raise = RaiseTrip.compute(raiseStore, RaiseTrip.Cfg.fromProfile(VehicleProfile.get()), raiseStore == null ? nowMs : raiseStore.nowMs());   // validade na base monotônica do store, não na hora civil
        promote(r, Metric.INST, raise.inst, speedLive != null && speedLive > Consumption.STOPPED_KMH);
        promote(r, Metric.AVG, raise.aAvg, true);
        promote(r, Metric.RANGE, raise.range, true);
        promote(r, Metric.TRIP, raise.aKm, true);
    }

    private void promote(Reading[] r, Metric m, RaiseTrip.Item it, boolean allowed) {
        // experimental (não confirmado) nunca sobrescreve; vencido (STALE, só quadro FD) só ocupa o lugar de leitura que não está ao vivo,
        // salvo distância/média da viagem ESTIMADAS: a viagem local é outra grandeza (persistida, não zera com a Trip A) e não
        // pode trocar o número do painel só porque o quadro venceu (campo 2026-12-07: 92,1 km local × 68 km da Trip A)
        Reading cur = r[m.ordinal()];
        boolean localTrip = (m == Metric.TRIP || m == Metric.AVG) && cur.estimated && cur.origin == Origin.ESTIMATED;
        boolean stale = it.state == State.STALE && it.value != null && m != Metric.INST && (cur.state != State.LIVE || localTrip);
        if (!allowed || it.experimental || !(it.live() || stale) || !it.unitKnown || !inRange(m, it.value)) return;
        Origin o = it.simulated ? Origin.SIMULATED : Origin.RAISE;
        r[m.ordinal()] = new Reading(m, it.value, o, it.simulated ? Kind.SIM : Kind.OTHER, false, it.live() ? State.LIVE : State.STALE, it.ageMs, null, null);
    }

    /** Cilindrada (L) informada pelo usuário; null = não informada (sem estimativa por MAP). */
    private Double displacementL;

    public void setDisplacementL(Double liters) { displacementL = liters; }

    /** Fator de calibração da VE (1,0 = VE base do perfil, não calibrada). Fora de 0,5..1,5 volta a 1,0. */
    private double veFactor = 1.0;

    public void setVeFactor(double f) { veFactor = Double.isNaN(f) || f < 0.5 || f > 1.5 ? 1.0 : f; }

    public double veFactor() { return veFactor; }

    /** Versão do coeficiente de calibração ({@link CalibrationLedger}); vai em {@code fuelParams} de cada viagem. 0 = nunca calibrado. */
    private int calibVersion;

    public void setCalibVersion(int v) { calibVersion = Math.max(0, v); }

    /** VE efetiva usada na estimativa por MAP = VE base do perfil x fator de calibração. */
    public double effectiveVe() { return VehicleProfile.get().num("speed_density.ve_base") * veFactor; }

    private final FuelMeter meter = new FuelMeter();
    private TripCalibrationSampler tripCalibration;

    void setTripCalibration(TripCalibrationSampler sampler) { tripCalibration = sampler; }

    public TripCalibrationMath.Result tripCalibration() {
        return tripCalibration == null ? null : tripCalibration.aggregate();
    }

    /** Contador cumulativo da estimativa (base da calibração por abastecimentos). */
    public FuelMeter fuelMeter() { return meter; }

    /** MAF lido; só quando o carro não o entrega (null), a estimativa por MAP. MAF inválido não é mascarado. */
    private Double airGs(VehicleSnapshot v) {
        if (v.mafGs != null && !v.stale.contains("maf_gs")) return Consumption.d(v.mafGs);
        if (v.mafGs != null) return null;
        // entradas seguradas (stale) não alimentam a estimativa por MAP: só leitura atual
        if (v.stale.contains("map_kpa") || v.stale.contains("rpm") || v.stale.contains("intake_temp_c")) return null;
        return SpeedDensity.airGs(Consumption.d(v.mapKpa), Consumption.d(v.rpm), Consumption.d(v.intakeTempC), displacementL,
                effectiveVe());
    }

    private static Reading missing(Metric m, String raw, String why) {
        return new Reading(m, null, Origin.NONE, Kind.OTHER, false, State.MISSING, 0, raw, why);
    }

    private static Reading live(Metric m, Src s, double v, boolean estimated, long nowMs) {
        Origin o = s.simulated ? Origin.SIMULATED : estimated ? Origin.ESTIMATED : s.kind == Kind.OBD ? Origin.OBD : Origin.CAN;
        return new Reading(m, v, o, s.kind, estimated, State.LIVE, s.ageOf(m.signalId, nowMs), null, null);
    }

    private static boolean inRange(Metric m, Double v) {
        return v != null && !v.isNaN() && !v.isInfinite() && v >= m.min && v <= m.max;
    }

    /** Valor direto do snapshot (já em km/L quando consumo). null = sem valor válido. */
    private static Double directValue(Metric m, Src s, Double speedLive) {
        VehicleSnapshot v = s.s;
        if (v.stale.contains(m.signalId)) return null;   // valor segurado pelo provedor (OBD): não é leitura atual
        Double x;
        switch (m) {
            case SPEED: x = Consumption.d(v.speedKmh); break;
            case RPM: x = Consumption.d(v.rpm); break;
            case COOLANT: x = Consumption.d(v.coolantTempC); break;
            case OUTSIDE: x = Consumption.d(v.outsideTempC); break;
            case RANGE: x = Consumption.d(v.rangeKm); break;
            case TRIP: x = Consumption.d(v.tripKm); break;
            case AVG: x = v.avgKmPerL(); break;
            case INST: {
                // precisa de velocidade válida e acima do limiar de "parado": a da própria fonte ou a velocidade atual escolhida
                Double sp = Consumption.d(v.speedKmh);
                if (sp == null || !inRange(Metric.SPEED, sp)) sp = speedLive;
                if (sp == null) return null;
                x = Consumption.kmPerL(Consumption.d(v.instantConsumptionL100), sp);
                break;
            }
            default: return null;
        }
        return inRange(m, x) ? x : null;
    }

    /**
     * Prioridade POR SINAL na fusão CAN+OBD (sempre simultâneas): rotação e temperatura do motor vêm do OBD (0C/05, o
     * carro os entrega nativamente); velocidade, odômetro e temperatura externa, do CAN; o outro serve de reserva quando o
     * preferido não está LIVE. Com fonte SIMULADA presente, ela manda em tudo (nunca mistura real com simulado).
     */
    static boolean obdFirst(Metric m) { return m == Metric.RPM || m == Metric.COOLANT; }

    private static List<Src> orderFor(Metric m, List<Src> srcs) {
        if (!obdFirst(m)) return srcs;
        for (Src s : srcs) if (s.simulated || s.kind == Kind.SIM) return srcs;
        List<Src> out = new ArrayList<>(srcs.size());
        for (Src s : srcs) if (s.kind == Kind.OBD) out.add(s);
        for (Src s : srcs) if (s.kind != Kind.OBD) out.add(s);
        return out;
    }

    private Reading direct(Metric m, long nowMs, List<Src> all, Double speedLive) {
        boolean sawStale = false;
        List<Src> srcs = orderFor(m, all);
        for (Src s : srcs) {
            if (!s.fresh || s.signalExpired(m.signalId, nowMs)) { sawStale = true; continue; }
            Double v = directValue(m, s, speedLive);
            if (v != null) return live(m, s, v, false, nowMs);
            if (s.s.stale.contains(m.signalId)) sawStale = true;
        }
        String why = sawStale ? "vencido" : srcs.isEmpty() ? "sem fonte" : "sem leitura";
        if (m == Metric.INST && speedLive != null && speedLive <= Consumption.STOPPED_KMH) why = "parado";
        return missing(m, rawNote(m, srcs), why);
    }

    /** Nota "bruto N (unidade n/d)" do computador de bordo da NWD; nunca convertida. */
    private static String rawNote(Metric m, List<Src> srcs) {
        for (Src s : srcs) {
            if (s.kind != Kind.CAN && !(s.kind == Kind.SIM)) continue;
            if (!s.fresh) continue;
            Float raw;
            switch (m) {
                case INST: raw = s.s.board.instantOilRaw; break;
                case AVG: raw = s.s.board.avgOilRaw; break;
                case RANGE: raw = s.s.board.rangeRaw; break;
                case TRIP: raw = s.s.board.tripARaw; break;
                default: return null;
            }
            if (raw != null && !raw.isNaN() && !raw.isInfinite()) {
                return (s.simulated ? "SIMULADO CAN • " : "CAN • ") + "bruto " + formatDec(raw, 1) + " (unidade n/d)";
            }
        }
        return null;
    }

    /** Consumo instantâneo estimado: só OBD com velocidade E MAF válidas, atuais, no mesmo snapshot. */
    private Reading estimateInst(Reading cur, List<Src> srcs, Double speedLive, long nowMs, FuelNow fn) {
        if (cur.state == State.LIVE) return cur;
        for (Src s : srcs) {
            if (s.kind != Kind.OBD || !s.fresh) continue;
            Double sp = Consumption.d(s.s.speedKmh);
            Double maf = airGs(s.s);
            if (!inRange(Metric.SPEED, sp) || maf == null) continue;
            if (fn != null && fn.src == s && fn.cutoff) return missing(Metric.INST, null, "cut-off");   // injeção cortada: km/L infinito
            Double l100 = TripEstimator.estimateL100(maf, sp, ethanol(s.s));
            Double kmpl = l100 == null ? null : Consumption.kmPerL(l100, sp);
            if (kmpl != null && inRange(Metric.INST, kmpl)) return live(Metric.INST, s, kmpl, true, nowMs);
        }
        return cur;
    }

    /** Estado de combustível AGORA, a partir da primeira fonte OBD atual com ar (MAF lido ou estimado por MAP). */
    private static final class FuelNow {
        final Src src;
        final double air;
        /** L/h pelo ar e pela mistura, ANTES de zerar no corte. */
        final double lhRaw;
        final boolean sdBased, cutoff;
        final Double ethanol, speed, rpm;

        FuelNow(Src src, double air, double lhRaw, boolean sdBased, boolean cutoff, Double ethanol, Double speed, Double rpm) {
            this.src = src;
            this.air = air;
            this.lhRaw = lhRaw;
            this.sdBased = sdBased;
            this.cutoff = cutoff;
            this.ethanol = ethanol;
            this.speed = speed;
            this.rpm = rpm;
        }
    }

    // snapshots anteriores (por timestamp) só para detectar desaceleração sem borboleta
    private long decelPrevTs = Long.MIN_VALUE, decelLastTs = Long.MIN_VALUE;
    private Double decelPrevSpeed, decelLastSpeed;

    private FuelNow fuelNow(List<Src> srcs, Double speedLive, long nowMs) {
        VehicleProfile prof = VehicleProfile.get();
        for (Src s : srcs) {
            if (s.kind != Kind.OBD || !s.fresh) continue;
            Double air = airGs(s.s);
            Double eth = ethanol(s.s);
            Double lh = TripEstimator.litersPerHour(air, eth);
            if (lh == null) continue;
            Double sp = Consumption.d(s.s.speedKmh);
            if (!inRange(Metric.SPEED, sp)) sp = speedLive;
            // histórico de 2 snapshots distintos (o refresh da tela reaplica o mesmo snapshot: não conta)
            long ts = s.s.timestampMs;
            VehicleSnapshot.Signal sg = s.s.signals.get("speed_kmh");
            if (sg != null && sg.lastValidAtElapsed != SignalBank.NEVER) ts = sg.lastValidAtElapsed;   // 1 amostra por LEITURA de velocidade
            if (ts != decelLastTs) {
                decelPrevTs = decelLastTs;
                decelPrevSpeed = decelLastSpeed;
                decelLastTs = ts;
                decelLastSpeed = sp;
            }
            long dt = decelPrevTs == Long.MIN_VALUE ? 0 : decelLastTs - decelPrevTs;
            boolean cut = FuelCutoff.detect(Consumption.d(s.s.rpm), Consumption.d(s.s.mapKpa), Consumption.d(s.s.throttlePct),
                    sp, decelPrevSpeed, dt, prof);
            return new FuelNow(s, air, lh, s.s.mafGs == null, cut, eth, sp, Consumption.d(s.s.rpm));
        }
        return null;
    }

    /**
     * Consumo PARADO em L/h: só com o motor girando (rpm &gt;= engine_running_rpm_min) e velocidade conhecida abaixo de
     * idle_speed_max_kmh. Corte de injeção => 0,0 legítimo marcado "cut-off". Sem dado suficiente: "—" com o motivo.
     */
    private Reading fuelRate(FuelNow fn, Double speedLive, long nowMs) {
        if (fn == null) return missing(Metric.FUEL_LH, null, anySource ? "sem ar/MAP" : "sem fonte");
        VehicleProfile prof = VehicleProfile.get();
        if (fn.speed == null) return missing(Metric.FUEL_LH, null, "sem velocidade");
        if (fn.speed >= prof.num("consumption.idle_speed_max_kmh")) return missing(Metric.FUEL_LH, null, "em movimento");
        if (fn.rpm == null || fn.rpm < prof.num("consumption.engine_running_rpm_min")) return missing(Metric.FUEL_LH, null, "motor parado");
        double v = fn.cutoff ? 0.0 : fn.lhRaw;
        if (!inRange(Metric.FUEL_LH, v)) return missing(Metric.FUEL_LH, null, "fora da faixa");
        Origin o = fn.src.simulated ? Origin.SIMULATED : Origin.ESTIMATED;
        return new Reading(Metric.FUEL_LH, v, o, fn.src.kind, true, State.LIVE, Math.max(0, nowMs - fn.src.s.timestampMs), null, null,
                fn.cutoff ? "cut-off" : null);
    }

    /**
     * Autonomia ESTIMADA = nível (%) x tanque do perfil x consumo médio (km/L). Exige nível de combustível válido (&gt;= 1 %:
     * 0 % costuma ser sensor sem leitura) em fonte atual E média ao vivo; senão indisponível — nunca 0 por falta de dado.
     */
    private Reading estimateRange(Reading avg, List<Src> srcs, long nowMs) {
        Src lv = null;
        Double pct = null;
        for (Src s : srcs) {
            Double f = Consumption.d(s.s.fuelLevelPct);
            if (s.fresh && f != null && !f.isNaN() && f >= 1 && f <= 100) { lv = s; pct = f; break; }
        }
        if (lv == null) return missing(Metric.RANGE_EST, null, "sem nível de combustível");
        if (avg.state != State.LIVE || avg.value == null || avg.value <= 0) return missing(Metric.RANGE_EST, null, "sem consumo médio");
        double km = pct / 100.0 * VehicleProfile.get().tankL() * avg.value;
        if (!inRange(Metric.RANGE_EST, km)) return missing(Metric.RANGE_EST, null, "fora da faixa");
        Origin o = lv.simulated || avg.isSimulated() ? Origin.SIMULATED : Origin.ESTIMATED;
        return new Reading(Metric.RANGE_EST, km, o, lv.kind, true, State.LIVE, Math.max(0, nowMs - lv.s.timestampMs), null, null);
    }

    /** Autonomia ORIGINAL (painel/CAN da NWD; campo {@code autonomy_original}). Sem fonte ligada hoje: "—". */
    public Reading autonomyOriginal() { return reading(Metric.RANGE); }

    /** Autonomia ESTIMADA pelo 308 OS ({@code autonomy_estimated}). */
    public Reading autonomyEstimated() { return reading(Metric.RANGE_EST); }

    /** Instantâneo para o cartão Bordo, em km/L. */
    public Reading instantCard() { return oemCard(Metric.INST, instantFallback); }

    /** Autonomia para o cartão Bordo, em km. */
    public Reading rangeCard() { return oemCard(Metric.RANGE, autonomyEstimated()); }

    /** km/L = 100 / (L/100 km); nulo se indisponível ou não positivo. */
    public static Double kmPerL(Double lPer100) {
        return lPer100 == null || lPer100 <= 0 ? null : 100.0 / lPer100;
    }

    private Reading oemCard(Metric metric, Reading fallback) {
        NwdTripStore.Stamped sample = raiseStore == null ? null : raiseStore.latest(NwdTripFrame.INSTANT);
        if (sample == null || sample.simulated || sample.restored) return fallback;
        long age = raiseStore.nowMs() - sample.atMs;
        if (age < 0 || age >= OEM_CARD_MAX_AGE_MS) return fallback;
        Double value = metric == Metric.INST ? kmPerL(sample.frame.instantaneousLPer100)
                : sample.frame.rangeKm == null ? null : sample.frame.rangeKm.doubleValue();
        if (value == null) return fallback;
        return new Reading(metric, value, Origin.OEM, Kind.CAN, false, State.LIVE, age, null, null);
    }

    /** A original quando houver valor; senão a estimada quando houver; senão a original ("—"). A UI mostra a origem pelo rótulo. */
    public Reading rangeBest() {
        Reading o = autonomyOriginal();
        if (o.value != null) return o;
        Reading e = autonomyEstimated();
        return e.value != null ? e : o;
    }

    private Reading estimateAvg(Reading cur, long nowMs) {
        if (cur.state == State.LIVE) return cur;
        Double v = trip.avgKmPerL();
        if (!inRange(Metric.AVG, v)) return cur;
        Origin o = trip.isSimulated() ? Origin.SIMULATED : Origin.ESTIMATED;
        return localReading(Metric.AVG, v, o, Kind.OBD, nowMs);
    }

    private Reading estimateTrip(Reading cur, long nowMs) {
        if (cur.state == State.LIVE) return cur;
        Double v = trip.tripKm();
        if (!inRange(Metric.TRIP, v)) return cur;
        Origin o = trip.isSimulated() ? Origin.SIMULATED : Origin.ESTIMATED;
        return localReading(Metric.TRIP, v, o, Kind.OTHER, nowMs);
    }

    /**
     * Leitura vinda da viagem local: "ao vivo" só se a velocidade válida foi integrada há até SNAPSHOT_MAX_AGE_MS; sem dado
     * novo o acumulado continua visível, mas marcado "vencido há N s" (não congela como se fosse atual).
     */
    private Reading localReading(Metric m, double v, Origin o, Kind k, long nowMs) {
        // C02: TripEstimator integra com o relógio MONOTÔNICO (trip.feed(monoMs)); a idade tem de sair do mesmo relógio.
        // Subtrair de nowMs (civil) dava ~1,8e12 ms em 2026 = "vencido há 499126 h" e nunca deixava a viagem "ao vivo".
        long last = trip.lastSpeedMs();
        if (last < 0 || updatedMono == Long.MIN_VALUE)   // nenhuma amostra nesta sessão (ex.: restaurada após reinício)
            return new Reading(m, v, o, k, true, State.STALE, AGE_NONE, null, null);
        long age = updatedMono - last;
        if (age < 0) return new Reading(m, v, o, k, true, State.STALE, AGE_NONE, null, null);   // monotônico recuou: não inventa idade
        if (age <= SNAPSHOT_MAX_AGE_MS) return new Reading(m, v, o, k, true, State.LIVE, age, null, null);
        return new Reading(m, v, o, k, true, State.STALE, age, null, null);
    }

    // ---- formatação (pt-BR, sem Locale: vírgula decimal e ponto de milhar)

    public static String formatDec(double v, int decimals) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "—";
        boolean neg = v < 0;
        double a = Math.abs(v);
        long scale = decimals <= 0 ? 1 : decimals == 1 ? 10 : 100;
        long q = Math.round(a * scale);
        long ip = q / scale;
        String is = Long.toString(ip);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < is.length(); i++) {
            if (i > 0 && (is.length() - i) % 3 == 0) sb.append('.');
            sb.append(is.charAt(i));
        }
        if (decimals > 0) {
            String fs = Long.toString(q % scale);
            while (fs.length() < decimals) fs = "0" + fs;
            sb.append(',').append(fs);
        }
        return (neg && q != 0 ? "-" : "") + sb;
    }

    public static String format(Metric m, double v) {
        int d = m.decimals < 0 ? (Math.abs(v) >= 100 ? 0 : 1) : m.decimals;
        return formatDec(v, d);
    }

    /** "12 s" / "3 min" / "2 h". */
    /** Maior idade que a UI aceita mostrar; acima disso (ou negativa) é mistura de relógios, nunca dado de verdade. */
    public static final long MAX_PLAUSIBLE_AGE_MS = 7L * 24 * 3_600_000L;

    /** "vencido há N s/min/h", ou "idade desconhecida" quando a idade é negativa ou implausível (C02: nunca "499126 h"). */
    public static String staleText(long ms) {
        if (ms < 0 || ms > MAX_PLAUSIBLE_AGE_MS) return "idade desconhecida";
        return "vencido há " + ageText(ms);
    }

    public static String ageText(long ms) {
        long s = Math.max(0, ms) / 1000;
        if (s < 60) return s + " s";
        if (s < 3600) return (s / 60) + " min";
        return (s / 3600) + " h";
    }

    /** Zera a viagem local (identidade própria; não mexe no Trip A/B do painel). */
    private Double fuelEthanolPct;

    /** Etanol (%) do combustível informado em Ajustes; só vale sem leitura do PID 52. O app sempre passa o valor de Ajustes ou o padrão
     *  E30 do perfil ({@code fuel.preset.gasoline_pct}); null (só em testes) = gasolina A pura. */
    public void setFuelEthanolPct(Double pct) { fuelEthanolPct = pct; }

    /** Etanol LIDO do carro (PID 52) válido, ou null: separado da queda para a premissa (R8). */
    private static Double readEthanol(VehicleSnapshot s) {
        Double read = Consumption.d(s.ethanolPct);
        return read != null && !read.isNaN() && read >= 0 ? read : null;
    }

    private Double ethanol(VehicleSnapshot s) {
        Double read = readEthanol(s);
        return read != null ? read : fuelEthanolPct;
    }

    // R8: proveniência da mistura da última atualização (só texto de UI; o cálculo continua em ethanol())
    private volatile boolean mixActive, mixSimulated;
    private volatile Double mixRead;

    /** "Mistura: lida (En)" ou "Mistura: estimada (premissa En)"; null quando não há estimativa de consumo em curso. */
    public String mixtureText() {
        return mixActive ? SignalPresentation.mixtureText(mixRead, fuelEthanolPct, mixSimulated) : null;
    }

    public void resetLocalTrip() { trip.reset(); }
}
