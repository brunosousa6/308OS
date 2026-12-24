package br.os308.shell.vehicle;

import br.os308.shell.fuel.TankEstimator;

/**
 * Ponto único que alimenta o {@link BoardModel} do app: a VehicleApi chama {@link #onVehicle} a cada snapshot
 * (~1 Hz e a cada publicação do OBD, antes das telas), então a viagem local e a memória de "vencido" não dependem de qual tela está
 * aberta. Só leitura; não liga nem desliga nenhum provider.
 *
 * <p>Fontes: a VehicleApi mantém a fonte ativa e, em paralelo, o OBD-II e o NWD CAN (escolher qualquer fonte real liga as
 * duas); o modelo recebe os três snapshots (classificados pelo campo {@code source}) e funde por sinal.
 */
public final class BoardFeed {
    private static BoardFeed instance;
    private final BoardModel model = new BoardModel();

    private BoardFeed() {
        model.setRaiseStore(NwdTripStore.get());   // computador de bordo original (Raise): leitura, não validado = só exibição
    }

    public static synchronized BoardFeed get() {
        if (instance == null) instance = new BoardFeed();
        return instance;
    }

    public BoardModel model() { return model; }

    /** Cilindrada do motor em cm³, informada em Ajustes (0 = não informada; padrão: a do perfil do veículo, 1587). Vale para o carro, não por perfil de usuário. */
    public static final String KEY_ENGINE_CC = "engine_cc";

    /** Cilindrada padrão (cm³): vem do perfil do veículo (1587; fallback embutido se o perfil não carregar). */
    public static int defaultCc() { return VehicleProfile.get().displacementCc(); }

    public static Double displacementL(br.os308.shell.core.KeyValueStore p) {
        int cc = p.getInt(KEY_ENGINE_CC, defaultCc());
        return cc <= 0 ? null : cc / 1000.0;
    }

    /** Marcador da migração 1600 -> 1587 (feita uma única vez). */
    public static final String KEY_MIGR_CC_1587 = "migr_engine_cc_1587";
    /** Valor salvo antes do perfil: o botão "1.6" genérico gravava 1600. */
    public static final int LEGACY_GENERIC_CC = 1600;

    /**
     * Migração ÚNICA: valor salvo 1600 (o antigo botão "1.6" genérico) vira a cilindrada real do perfil (1587). 2000 e
     * qualquer outro valor personalizado ficam intactos; sem valor salvo nada é gravado (o padrão já é o do perfil).
     * Roda no máximo uma vez (marcador). @return true se converteu.
     */
    public static boolean migrateEngineCc(br.os308.shell.core.KeyValueStore.Writable p) {
        if (p.getBool(KEY_MIGR_CC_1587, false)) return false;
        boolean changed = false;
        if (p.getInt(KEY_ENGINE_CC, -1) == LEGACY_GENERIC_CC) {
            p.putInt(KEY_ENGINE_CC, defaultCc());
            changed = true;
        }
        p.putBool(KEY_MIGR_CC_1587, true);
        return changed;
    }

    /** Etanol (%) do combustível no tanque: gasolina comum brasileira (E30) por padrão. Premissa, não leitura. */
    public static final String KEY_FUEL = "fuel_ethanol_pct";
    /** Presets do perfil: gasolina (E30), meio a meio, etanol. */
    public static int fuelGasoline() { return (int) VehicleProfile.get().num("fuel.preset.gasoline_pct"); }
    public static int fuelMix() { return (int) VehicleProfile.get().num("fuel.preset.mix_pct"); }
    public static int fuelEthanol() { return (int) VehicleProfile.get().num("fuel.preset.ethanol_pct"); }

    /** Fator de calibração da VE (texto decimal; ausente = 1,0 = VE base do perfil, não calibrada). */
    public static final String KEY_VE_FACTOR = "ve_factor";

    /** Fator salvo, limitado à faixa do perfil; sem valor ou inválido = 1,0. */
    public static double veFactor(br.os308.shell.core.KeyValueStore p) {
        try {
            double f = Double.parseDouble(p.getString(KEY_VE_FACTOR, ""));
            VehicleProfile v = VehicleProfile.get();
            if (Double.isNaN(f) || f < v.num("speed_density.ve_factor_min") || f > v.num("speed_density.ve_factor_max")) return 1.0;
            return f;
        } catch (NumberFormatException e) {
            return 1.0;
        }
    }

    public void applyEngine(br.os308.shell.core.KeyValueStore p) {
        model.setDisplacementL(displacementL(p));
        model.setFuelEthanolPct((double) p.getInt(KEY_FUEL, fuelGasoline()));
        model.setVeFactor(veFactor(p));
        model.setCalibVersion(CalibrationLedger.version(p));
    }

    private static final String KEY_TRIP = "local_trip", KEY_METER = "fuel_meter", KEY_NWD = "nwd_trip_last", KEY_TANK = "tank_est";
    private static final long SAVE_MS = 30_000;
    private br.os308.shell.core.Prefs store;
    private FuelLog fuelLog;
    private TripHistory history;
    private MaintenancePlan maintenance;
    /** C08: sampler da calibração, guardado para save() (30 s/pausa) e invalidate() (fator VE mudou). */
    private TripCalibrationSampler calibration;
    private static final String KEY_RECORDER = "trip_recorder";
    private long savedAt;

    /** C36: tanque calculado, colado ao contador de combustível; a autonomia do painel só confere. */
    private final TankFeed tank = new TankFeed(VehicleProfile.get().tankL());

    /** Registro de abastecimentos (null até {@link #persistTo}). */
    public FuelLog fuelLog() { return fuelLog; }

    /** Histórico de viagens (null até {@link #persistTo}). */
    public TripHistory tripHistory() { return history; }

    /** Plano de manutenção (null até {@link #persistTo}). */
    public MaintenancePlan maintenance() { return maintenance; }

    /** Tanque calculado (C36): faixa de nível, conferência com o painel e a pergunta "abasteceu?". */
    public TankFeed tank() { return tank; }

    /** C38: leitor da BSI. Sem cabo PSA DIAG (F20/C37 pendente) o enlace é {@link BsiReader#NO_CABLE}: nada é enviado. */
    private final BsiReader bsi = new BsiReader(BsiReader.NO_CABLE, VehicleProfile.get().tankL());
    public BsiReader bsi() { return bsi; }

    /** Carro parado: velocidade real, ao vivo e conhecida (desconhecida/simulada = não parado). */
    private boolean bsiParked() {
        BoardModel.Reading sp = model.reading(BoardModel.Metric.SPEED);
        return BsiReader.isParked(sp.state == BoardModel.State.LIVE, sp.isSimulated(), sp.value);
    }

    /** K09: null = velocidade desconhecida, vencida ou simulada (não autoriza nada); senão, parado ou andando. */
    public Boolean parked() {
        BoardModel.Reading sp = model.reading(BoardModel.Metric.SPEED);
        return sp.state != BoardModel.State.LIVE || sp.isSimulated() || sp.value == null ? null : (Boolean) bsiParked();
    }

    /** K09: nível do tanque pelo kit (mediana de 60 s, no máximo 1 vez por minuto); nada com o sinal em sombra. */
    private void feedKitTank(long mono) {
        br.os308.shell.kit.KitHub hub = br.os308.shell.kit.KitHub.peek();
        Double liters = hub == null ? null : hub.tankLiters(mono, VehicleProfile.get().tankL());
        if (liters != null) tank.onBsiLiters(liters);
    }

    /**
     * C38: uma tentativa de leitura da BSI ({@code POWER_ON} no 1º snapshot parado da viagem; {@code SCREEN_OPEN} ao abrir o
     * Painel). Chave desligada ou sem cabo: nada é enviado e o estado diz por quê. Com enlace real a leitura roda fora da thread principal.
     */
    public void bsiTry(BsiReader.Trigger t) {
        final boolean on = store != null && store.bsiEnabled();
        if (!on || !bsi.hasCable() || !bsiParked() || !bsi.canAttempt(t)) { bsi.attempt(t, on, this::bsiParked); return; }   // sem I/O: rápido
        if (!bsiBusy.compareAndSet(false, true)) return;
        new Thread(() -> {
            try { bsi.attempt(t, true, this::bsiParked); } finally { bsiBusy.set(false); }
        }, "bsi-read").start();
    }
    private final java.util.concurrent.atomic.AtomicBoolean bsiBusy = new java.util.concurrent.atomic.AtomicBoolean();

    /** Aplica a leitura da BSI (nível em litros) ao tanque; leitura ausente/incoerente não muda nada. */
    private void feedBsiTank() {
        BsiReader.Reading r = bsi.takeFreshReading();
        if (r != null && r.fuelLiters != null) tank.onBsiLiters(r.fuelLiters);
    }

    /** Preço por litro do último abastecimento COM preço; null = nenhum (custo da viagem fica "—"). */
    public Double lastPricePerL() {
        if (fuelLog == null) return null;
        java.util.List<FuelLog.Entry> es = fuelLog.entries();
        for (int i = es.size() - 1; i >= 0; i--) if (es.get(i).pricePerL != null) return es.get(i).pricePerL;
        return null;
    }

    /** Liga a persistência da viagem local (uma vez por processo); restaura a viagem anterior. */
    public void persistTo(br.os308.shell.core.Prefs p) {
        boolean first = store == null;
        store = p;
        if (first) {
            model.localTrip().restore(p.getString(KEY_TRIP, null));
            model.fuelMeter().restore(p.getString(KEY_METER, null));
            calibration = new TripCalibrationSampler(p);
            model.setTripCalibration(calibration);
            NwdTripStore.get().restore(p.getString(KEY_NWD, null), System.currentTimeMillis());   // último valor do carro, com a idade
            fuelLog = new FuelLog(p);
            history = new TripHistory(p);
            maintenance = new MaintenancePlan(p, VehicleProfile.get());
            model.recorder().restore(p.getString(KEY_RECORDER, null));   // viagem aberta antes de a central perder a energia
            model.recorder().setSink(e -> {   // depois da migração quem guarda é o banco; a lista antiga só duplicava as viagens em texto
                if (!p.getBool(TripMigration.FLAG, false)) history.add(e.withPrice(lastPricePerL()), false);
            });
            tank.restore(p.getString(KEY_TANK, null));   // C36: nível e ponto do contador sobrevivem ao desligamento
            tank.meterBaseline(model.fuelMeter().fuelBaseL());   // religou: o 1º tick não desconta o que já foi descontado
        }
    }

    /** Grava agora (pausa da tela / a cada 30 s). Viagem com dado simulado não é gravada. */
    public void saveTrip() {
        if (store == null) return;
        String s = model.localTrip().save();
        if (s != null && !s.equals(store.getString(KEY_TRIP, ""))) store.putString(KEY_TRIP, s);
        String m = model.fuelMeter().save();   // o contador só acumula dado real (simulado nunca entra)
        if (!m.equals(store.getString(KEY_METER, ""))) store.putString(KEY_METER, m);
        String t = tank.save();   // C36: gravado junto com o contador (nunca desconta duas vezes)
        if (!t.equals(store.getString(KEY_TANK, ""))) store.putString(KEY_TANK, t);
        String r = model.recorder().save();   // viagem aberta do gravador (null = nenhuma): limpa a chave quando fechou
        String oldR = store.getString(KEY_RECORDER, "");
        if (r == null ? !oldR.isEmpty() : !r.equals(oldR)) store.putString(KEY_RECORDER, r == null ? "" : r);
        String n = NwdTripStore.get().save();   // quadros reais do computador de bordo original (simulado nunca)
        if (n != null && !n.equals(store.getString(KEY_NWD, ""))) store.putString(KEY_NWD, n);
        if (calibration != null) calibration.save();   // C08: amostras aceitas sobrevivem ao desligamento (30 s/pausa)
        savedAt = System.currentTimeMillis();
    }

    /**
     * Lança um abastecimento com os contadores atuais da estimativa. {@code simulatedSource}: fonte ativa simulada =>
     * recusado (simulado nunca vira histórico). Grava o contador junto, para não perder o ponto de partida.
     */
    public FuelLog.AddResult recordFueling(double liters, double odometerKm, boolean full, Double pricePerL, int ethanolPct,
                                           long nowMs, boolean simulatedSource) {
        if (fuelLog == null) return FuelLog.AddResult.INVALID;
        FuelMeter m = model.fuelMeter();
        FuelLog.AddResult r = fuelLog.add(new FuelLog.Entry(nowMs, liters, odometerKm, full, pricePerL, ethanolPct,
                m.fuelBaseL(), m.km()), simulatedSource);
        if (r == FuelLog.AddResult.OK) {   // C36: um toque lança o registro E o nível ("Enchi" / "Coloquei X litros")
            if (full) tank.filled(); else tank.added(liters);
            MyTripService.get().onFueling(pricePerL);   // o preço do lançamento vale no custo daqui em diante
            saveTrip();
        }
        return r;
    }

    /**
     * Aplica o fator de calibração da VE vindo dos trechos cheio-a-cheio do FuelLog: registra no histórico com os
     * trechos válidos que o originaram (0 sem FuelLog ligado). A versão devolvida é ignorada (chamadores antigos).
     */
    public void applyVeFactor(br.os308.shell.core.KeyValueStore.Writable p, Double factor) {
        applyVeFactor(p, factor, fuelLog == null ? 0 : fuelLog.calibration().validIntervals);
    }

    /**
     * UMA operação (C09) grava o histórico E o fator usado no cálculo ({@code ve_factor}): se a gravação do fator
     * falhar no meio, a entrada nova do histórico é desfeita — os dois nunca ficam divergentes. Só grava fator
     * válido dentro da faixa do perfil (o cálculo jamais usaria outro valor); null = volta ao padrão 1,0.
     * {@code intervals} = janelas/trechos válidos que originaram o fator (0 = volta manual, sem trechos; {@link CalibrationLedger#UNDO} = desfazer).
     * @return versão nova registrada (&gt;0) ou 0 se recusado ou falhou.
     */
    public synchronized int applyVeFactor(br.os308.shell.core.KeyValueStore.Writable p, Double factor, int intervals) {
        VehicleProfile v = VehicleProfile.get();
        double f = factor == null ? 1.0 : factor;
        if (factor != null && (Double.isNaN(f) || Double.isInfinite(f) || f <= 0
                || f < v.num("speed_density.ve_factor_min") || f > v.num("speed_density.ve_factor_max"))) return 0;
        String antigo = p.getString(KEY_VE_FACTOR, "");
        String novo = factor == null ? "" : String.format(java.util.Locale.US, "%.3f", f);
        String historico = p.getString(CalibrationLedger.KEY, "");
        // coeficiente versionado: só estimativas FUTURAS usam o fator novo; os litros já gravados nas viagens não mudam
        int versao = CalibrationLedger.append(p, System.currentTimeMillis(), factor, intervals);
        try {
            p.putString(KEY_VE_FACTOR, novo);
        } catch (RuntimeException e) {
            p.putString(CalibrationLedger.KEY, historico);   // falha no meio: histórico e fator voltam juntos
            return 0;
        }
        if (calibration != null && !antigo.equals(novo)) calibration.invalidate();   // C08: mudança do fator VE invalida as amostras antigas
        applyEngine(p);
        return versao;
    }

    /** Recarrega tudo que vem das Prefs depois de importar um backup. */
    public void reloadFrom(br.os308.shell.core.Prefs p) {
        model.fuelMeter().reset();
        model.fuelMeter().restore(p.getString(KEY_METER, null));
        tank.restore(p.getString(KEY_TANK, null));   // C36: backup sem a chave = tanque desconhecido (honesto)
        tank.meterBaseline(model.fuelMeter().fuelBaseL());   // ponto do contador = contador restaurado
        if (store != null) {
            calibration = new TripCalibrationSampler(p);
            model.setTripCalibration(calibration);
        }
        if (fuelLog != null) fuelLog.reload();
        if (history != null) history.reload();
        if (maintenance != null) maintenance.reload();
        applyEngine(p);
    }

    public void resetTrip() {
        model.recorder().finish(System.currentTimeMillis());   // "Zerar viagem" fecha a viagem gravada (vai ao histórico se válida)
        model.resetLocalTrip();
        if (store != null) store.putString(KEY_TRIP, "");
    }

    private long chartAt = Long.MIN_VALUE;

    /**
     * Chamado na thread principal pela {@link VehicleApi} (a cada tick de 1 s e a cada publicação do OBD, no máximo 4 Hz),
     * independente de Activity/tela. {@code s} = fonte ativa; o OBD-II e o NWD CAN lidos em paralelo entram como as outras
     * fontes (fusão por sinal no {@link BoardModel}). Gráficos: no máximo 1 amostra por segundo.
     */
    public void onVehicle(VehicleSnapshot s) {
        if (CanLatencyProbe.on) CanLatencyProbe.get().onBoard(MonoClock.ELAPSED.nowMs());   // CAN-01 T3
        VehicleApi api = VehicleApi.get();
        VehicleSnapshot obd = api.lastObd(), can = api.lastCan();
        if (obd == s) obd = null;
        if (can == s) can = null;
        long now = System.currentTimeMillis();
        long mono = MonoClock.ELAPSED.nowMs();   // durações/integração: nunca o horário civil (muda por GPS/NTP, DATA-01)
        if (Math.abs(now - savedAt) >= SAVE_MS) saveTrip();
        model.update(now, mono, s, obd, can);
        if (CanLatencyProbe.on) CanLatencyProbe.get().onModelEnd(MonoClock.ELAPSED.nowMs());   // P2-03: fim do modelo (sonda desligada = 1 leitura de boolean)
        feedMyTrips(now, mono, s, obd, can);
        feedTank();
        bsiTry(BsiReader.Trigger.POWER_ON);   // C38: uma vez ao ligar, só parado e só com a chave ligada (desligada = nada)
        feedBsiTank();
        feedKitTank(mono);
        if (chartAt == Long.MIN_VALUE || now < chartAt || now - chartAt >= CHART_MS) {
            chartAt = now;
            SensorCharts.get().feed(now, model, s, obd, can);   // séries dos gráficos: só dado real e LIVE
        }
    }

    private static final long CHART_MS = 1000;

    // ---- "Minha viagem" (SQLite; ver MyTripService). Só adições: a viagem local e o gravador antigo seguem iguais.

    /** Liga o banco de "Minha viagem" (idempotente; precisa de {@link #persistTo} antes). Chamar com o Context da aplicação. */
    public void attachMyTrips(android.content.Context ctx) {
        if (store != null) MyTripService.get().attach(ctx, store);
    }

    private void feedMyTrips(long now, long mono, VehicleSnapshot s, VehicleSnapshot obd, VehicleSnapshot can) {
        MyTripService svc = MyTripService.get();
        if (!svc.ready()) return;
        BoardModel.Reading sp = model.reading(BoardModel.Metric.SPEED);
        boolean live = sp.state == BoardModel.State.LIVE && sp.value != null;
        boolean sim = sp.isSimulated() || (s != null && s.simulated) || (obd != null && obd.simulated) || (can != null && can.simulated);
        String src = !live ? null : sp.kind == BoardModel.Kind.CAN ? TripHistory.SRC_CAN
                : sp.kind == BoardModel.Kind.OBD ? TripHistory.SRC_OBD : TripHistory.SRC_OTHER;
        svc.onTick(now, mono, live ? sp.value : null, sim, realAcc(now, s, can, obd), model.localTrip(), model.raise(), src, lastPricePerL(),
                model.fuelMethodTag(), model.fuelParamsText());
    }

    // ---- C36: tanque calculado. Consumo = diferença do contador (só dado real entra no FuelMeter; simulado nunca gasta).

    private void feedTank() {
        tank.onConsumption(model.fuelMeter().fuelBaseL(), model.veFactor());
        BoardModel.Reading range = model.rangeCard();   // autonomia do painel (OEM/Raise): só leitura real e ao vivo
        Double rangeKm = range.state == BoardModel.State.LIVE && range.value != null && !range.isSimulated() && !range.estimated
                ? range.value : null;
        BoardModel.Reading sp = model.reading(BoardModel.Metric.SPEED);
        boolean moving = sp.state == BoardModel.State.LIVE && !sp.isSimulated() && sp.value != null
                && sp.value > Consumption.STOPPED_KMH;
        tank.onRange(rangeKm, moving);
        BoardModel.Reading avg = model.reading(BoardModel.Metric.AVG);   // média da viagem em km/L -> L/100 km
        Double recentL100 = avg.state == BoardModel.State.LIVE && !avg.isSimulated() && avg.value != null && avg.value > 0
                ? 100.0 / avg.value : null;
        tank.onCheck(rangeKm, recentL100);
    }

    /** ACC/ignição REAL e atual (não simulada, snapshot com até 10 s) de qualquer fonte; null = desconhecida. */
    private static Boolean realAcc(long now, VehicleSnapshot... snaps) {
        for (VehicleSnapshot v : snaps) {
            if (v != null && !v.simulated && BoardModel.kindOf(v) != BoardModel.Kind.OTHER && v.accOn != null && v.timestampMs > 0 && now - v.timestampMs <= BoardModel.OBD_SNAPSHOT_MAX_AGE_MS) {
                return v.accOn;
            }
        }
        return null;
    }

    /** Reavalia com o último snapshot conhecido (retomada de tela): o que ficou velho aparece "vencido". */
    public void refresh() { onVehicle(VehicleApi.get().last()); }

    /**
     * C36: cola do tanque calculado. O contador cumulativo (VE base) vira consumo por DIFERENÇA com o fator calibrado
     * (C09); a autonomia do painel que sobe >= 50 km com o carro parado vira pergunta "Você abasteceu?"; a autonomia do
     * painel só CONFERE o cálculo (nunca corrige o nível em silêncio). O estado (estimador + ponto do contador) sobrevive
     * ao desligamento: gravado junto com o contador, nunca desconta duas vezes. Lógica pura (JVM testável).
     */
    public static final class TankFeed {
        public final TankEstimator estimator;
        private double lastMeterL = -1;
        private Double lastRangeKm;
        private boolean movedSinceRange, refuelPending;
        private TankEstimator.Check check = TankEstimator.Check.SEM_DADO;

        public TankFeed(double capacityL) { estimator = new TankEstimator(capacityL); }

        /** Contador acumulado (L, VE base) -> consumo por diferença, escalado pelo fator; calibrado = fator != 1,0 (C09). */
        public synchronized void onConsumption(double meterL, double veFactor) {
            if (lastMeterL >= 0 && meterL > lastMeterL)
                estimator.consumed((meterL - lastMeterL) * veFactor, veFactor != 1.0);
            lastMeterL = meterL;   // sempre: contador que recomeçou (ou restaurou) nunca desconta duas vezes
        }

        /** Autonomia REAL do painel (null = sem leitura agora); {@code moving} = o carro andou desde a última leitura. */
        public synchronized void onRange(Double rangeKm, boolean moving) {
            movedSinceRange |= moving;
            if (rangeKm == null) return;
            if (lastRangeKm != null && TankEstimator.refuelSuspected(lastRangeKm, rangeKm, !movedSinceRange))
                refuelPending = true;
            lastRangeKm = rangeKm;
            movedSinceRange = false;
        }

        /** Conferência com a autonomia do painel: só confere (o cálculo nunca é corrigido em silêncio). */
        public synchronized void onCheck(Double rangeKm, Double recentL100) { check = estimator.check(rangeKm, recentL100); }

        /** Nível lido da BSI (C38), litros exibidos já conferidos; fora da faixa do tanque é recusado e nada muda. */
        public synchronized boolean onBsiLiters(double liters) { return estimator.measured(liters); }

        /** Um toque (C36): "Enchi" e "Coloquei X litros" alimentam o nível junto com o registro de abastecimento. */
        public synchronized void filled() { estimator.full(); }

        public synchronized boolean added(double liters) { return estimator.added(liters); }

        /** null = sem nível (sem tanque cheio conhecido, ou erro acumulado demais); nunca um número seco. */
        public synchronized TankEstimator.Level level() { return estimator.level(); }

        public synchronized TankEstimator.Check check() { return check; }

        /** Pergunta "Você abasteceu?" pendente; consome na leitura (uma resposta por detecção). */
        public synchronized boolean takeRefuelQuestion() {
            boolean q = refuelPending;
            refuelPending = false;
            return q;
        }

        /** Resposta: true = encheu (nível cheio); false = só fecha (o lançamento completo fica em Ajustes). */
        public synchronized void answerRefuel(boolean filled) {
            if (filled) estimator.full();
            lastRangeKm = null;   // a próxima leitura real é a nova base: a mesma subida não pergunta de novo
        }

        /** Estado para sobreviver ao desligamento: "1;" + save do estimador + ";" + ponto do contador. "" = desconhecido. */
        public synchronized String save() { return "1;" + estimator.save() + ";" + lastMeterL; }

        /** Restaura o que {@link #save} gravou (texto inválido/capacidade diferente = desconhecido; nunca exceção). */
        public synchronized boolean restore(String s) {
            lastMeterL = -1;
            lastRangeKm = null;
            refuelPending = false;
            check = TankEstimator.Check.SEM_DADO;
            try {
                String[] f = s == null ? new String[0] : s.split(";", -1);
                if ((f.length != 3 && f.length != 6) || !"1".equals(f[0])) { estimator.forget(); return false; }
                double base = Double.parseDouble(f[f.length - 1]);
                if (Double.isNaN(base) || Double.isInfinite(base) || base < 0 || base >= 1e9) { estimator.forget(); return false; }
                boolean known = f.length == 6 && estimator.load(f[1] + ";" + f[2] + ";" + f[3] + ";" + f[4]);
                if (!known) estimator.forget();   // sem nível, mas o ponto do contador continua válido
                lastMeterL = base;
                return known;
            } catch (RuntimeException bad) {
                estimator.forget();
                return false;
            }
        }

        /** Re-basinha o ponto do contador (religou / importou backup): nada é descontado entre o salvo e o atual. */
        public synchronized void meterBaseline(double meterL) { lastMeterL = meterL; }
    }
}
