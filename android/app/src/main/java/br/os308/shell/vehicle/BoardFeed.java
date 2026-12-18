package br.os308.shell.vehicle;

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

    private static final String KEY_TRIP = "local_trip", KEY_METER = "fuel_meter", KEY_NWD = "nwd_trip_last";
    private static final long SAVE_MS = 30_000;
    private br.os308.shell.core.Prefs store;
    private FuelLog fuelLog;
    private TripHistory history;
    private MaintenancePlan maintenance;
    /** C08: sampler da calibração, guardado para save() (30 s/pausa) e invalidate() (fator VE mudou). */
    private TripCalibrationSampler calibration;
    private static final String KEY_RECORDER = "trip_recorder";
    private long savedAt;

    /** Registro de abastecimentos (null até {@link #persistTo}). */
    public FuelLog fuelLog() { return fuelLog; }

    /** Histórico de viagens (null até {@link #persistTo}). */
    public TripHistory tripHistory() { return history; }

    /** Plano de manutenção (null até {@link #persistTo}). */
    public MaintenancePlan maintenance() { return maintenance; }

    /** Preço por litro do último abastecimento COM preço; null = nenhum (custo da viagem fica "—"). */
    Double lastPricePerL() {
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
            model.recorder().setSink(e -> history.add(e.withPrice(lastPricePerL()), false));
        }
    }

    /** Grava agora (pausa da tela / a cada 30 s). Viagem com dado simulado não é gravada. */
    public void saveTrip() {
        if (store == null) return;
        String s = model.localTrip().save();
        if (s != null && !s.equals(store.getString(KEY_TRIP, ""))) store.putString(KEY_TRIP, s);
        String m = model.fuelMeter().save();   // o contador só acumula dado real (simulado nunca entra)
        if (!m.equals(store.getString(KEY_METER, ""))) store.putString(KEY_METER, m);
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
        if (r == FuelLog.AddResult.OK) saveTrip();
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
}
