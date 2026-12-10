package br.os308.shell.vehicle;

/**
 * Viagem LOCAL do Shell (identidade própria: independe do reset do Trip A/B do painel original e do provider ativo):
 * integra distância (velocidade) e combustível (vazão MAF) SÓ nos intervalos em que o dado estava válido e atual.
 * Lógica pura (sem Android). Tudo que sai daqui é ESTIMADO (rótulo "Estimado"):
 * <ul>
 *   <li>Combustível = vazão de ar / AFR / densidade da mistura flex (premissa de PROJETO, do perfil do veículo; gasolina
 *       pura = 14,7 e 740 g/L, a mesma de SimulatedVehicleProvider e toolkit/vehicle.py). Vazão sem calibração faz o
 *       número errar: NÃO VERIFICADO no carro.</li>
 *   <li>Intervalo maior que {@link #MAX_GAP_MS} (perda de dado, tela sem atualizar) NÃO é integrado: nada é inventado
 *       para cobrir o buraco.</li>
 *   <li>A média só existe depois de {@link #MIN_BASE_KM} km com velocidade E vazão válidas ao mesmo tempo (base
 *       validada); antes disso é null ("—").</li>
 * </ul>
 */
public final class TripEstimator {
    /**
     * AFR e densidade do combustível NÃO ficam aqui: vêm do perfil do veículo ({@link VehicleProfile#fuelAfr},
     * {@link VehicleProfile#fuelDensity}), com a fonte e a confiança de cada valor. Premissas de projeto
     * (vehicle-api/vehicle_api.json, metric_selection.estimation).
     */
    public static final double MIN_BASE_KM = 2.0;
    public static final long MAX_GAP_MS = 5000;
    /** Velocidade máxima para o motor parado comprovado valer como combustível zero (km/h). */
    public static final double ZERO_PROVEN_MAX_KMH = 1.0;
    /** Distância mínima da viagem local para ser exibida. */
    public static final double MIN_TRIP_KM = 0.05;
    /** Tempo mínimo de dado válido para exibir a velocidade média. */
    public static final long MIN_AVG_SPEED_MS = 60_000;

    private long lastMs = -1;
    private long timeMs;
    private long lastSpeedMs = -1;
    private double distKm;
    private double fuelL;
    private double fuelBaseKm;
    /** Tempo (ms) com velocidade válida E informação de combustível (vazão válida ou motor parado comprovado). */
    private long fuelKnownMs;
    /** Parte de {@link #fuelKnownMs} em que o combustível é ZERO COMPROVADO (motor parado comprovado e carro parado). */
    private long fuelZeroMs;
    private boolean simulated;
    /** Velocidade CAN RETIDA do tick atual (ver {@code BoardModel.retainedCanSpeed}); null = nenhuma. NÃO integra nada aqui. */
    private Double retainedKmh;
    /** % de etanol lido pelo OBD (PID 52); null = premissa de gasolina. */
    private Double ethanolPct;
    /** Rotação REAL e atual do tick (rpm); null = desconhecida/vencida/simulada. Só entrada do gravador de viagens: não integra nada aqui. */
    private Double engineRpm;

    public void setEthanolPct(Double pct) { ethanolPct = pct; }

    /** Vazão MAF (g/s) -> litros por hora de gasolina pura (premissa); null se inválida (null/NaN/&lt;=0/acima de 300 g/s). */
    public static Double litersPerHour(Double mafGs) { return litersPerHour(mafGs, 0.0); }

    /**
     * Flex: L/h com a mistura (% de etanol em volume, 0–100; acima de 100 é limitado). null = sem leitura/informação:
     * cai na premissa de gasolina pura. AFR (por massa) e densidade vêm do perfil do veículo.
     */
    public static Double litersPerHour(Double mafGs, Double ethanolPct) {
        if (mafGs == null || mafGs.isNaN() || mafGs.isInfinite() || mafGs <= 0 || mafGs > 300) return null;
        double e = ethanolPct == null || ethanolPct.isNaN() || ethanolPct < 0 ? 0.0 : Math.min(100.0, ethanolPct);
        VehicleProfile p = VehicleProfile.get();
        return mafGs / p.fuelAfr(e) / p.fuelDensity(e) * 3600.0;
    }

    /** L/100 km estimado por MAF e velocidade; null se algum for inválido ou o carro estiver parado. */
    public static Double estimateL100(Double mafGs, Double speedKmh) { return estimateL100(mafGs, speedKmh, null); }

    /** Flex: com o % de etanol do PID 52 (null = gasolina). */
    public static Double estimateL100(Double mafGs, Double speedKmh, Double ethanolPct) {
        Double lh = litersPerHour(mafGs, ethanolPct);
        if (lh == null || speedKmh == null || speedKmh.isNaN() || speedKmh.isInfinite()
                || speedKmh <= Consumption.STOPPED_KMH) return null;
        return lh / speedKmh * 100.0;
    }

    /**
     * Acumula o intervalo desde a última chamada. {@code speedKmh}: velocidade válida e atual ou null;
     * {@code mafGs}: vazão válida e atual ou null; {@code simulated}: algum dos dados vem de fonte simulada.
     */
    public void feed(long nowMs, Double speedKmh, Double mafGs, boolean sim) { feed(nowMs, speedKmh, mafGs, sim, false); }

    /**
     * Como {@link #feed(long, Double, Double, boolean)}; {@code cutoff}: injeção cortada (desaceleração, ver
     * {@link FuelCutoff}) — o intervalo conta distância e base com combustível ZERO (só com vazão/ar válidos).
     */
    public void feed(long nowMs, Double speedKmh, Double mafGs, boolean sim, boolean cutoff) { feed(nowMs, speedKmh, mafGs, sim, cutoff, false); }

    /**
     * TRIP-01: {@code engineOff} = motor parado COMPROVADO por leitura real e atual (rotação válida em 0), nunca deduzido de ACC.
     * Só conta como "zero comprovado" com o carro parado (&lt;= 1 km/h): rodando com rotação 0 pode ser leitura ruim, então fica
     * "desconhecido". Nenhum intervalo com velocidade válida e SEM vazão nem motor parado comprovado conta como combustível
     * conhecido: é lacuna de combustível (tempo e distância), mesmo com velocidade zero.
     */
    public void feed(long nowMs, Double speedKmh, Double mafGs, boolean sim, boolean cutoff, boolean engineOff) {
        long prev = lastMs;
        lastMs = nowMs;
        if (prev < 0) return;
        long dt = nowMs - prev;
        if (dt <= 0 || dt > MAX_GAP_MS) return;
        if (speedKmh == null || speedKmh.isNaN() || speedKmh.isInfinite() || speedKmh < 0) return;
        lastSpeedMs = nowMs;
        double km = speedKmh * dt / 3_600_000.0;
        distKm += km;
        timeMs += dt;
        Double lh = litersPerHour(mafGs, ethanolPct);
        if (lh != null) {
            if (!cutoff) fuelL += lh * dt / 3_600_000.0;
            fuelBaseKm += km;
            fuelKnownMs += dt;
        } else if (engineOff && speedKmh <= ZERO_PROVEN_MAX_KMH) {
            fuelKnownMs += dt;
            fuelZeroMs += dt;
            fuelBaseKm += km;   // km desprezível (parado); litros: zero comprovado
        }
        if (sim) simulated = true;
    }

    /** Informa a rotação real e atual do tick (null = sem leitura viva); o {@code MyTripRecorder} decide início/retomada por ela. */
    public void setEngineRpm(Double rpm) { engineRpm = rpm == null || rpm.isNaN() || rpm.isInfinite() || rpm < 0 ? null : rpm; }

    /** Rotação real e atual do tick, ou null. */
    public Double engineRpm() { return engineRpm; }

    /** Informa a velocidade retida do próximo/atual tick (só a contabilidade separada da viagem a lê). */
    public void setRetainedKmh(Double kmh) { retainedKmh = kmh; }

    /** Velocidade CAN retida (30 s, sem nova observação) neste tick, ou null. Não entra em distância, tempo nem combustível. */
    public Double retainedKmh() { return retainedKmh; }

    /** Instante da última velocidade válida integrada (-1 = nunca): sem ela a viagem local deixa de ser "ao vivo". */
    public long lastSpeedMs() { return lastSpeedMs; }

    /** Distância local integrada (km); null abaixo de {@link #MIN_TRIP_KM}. */
    public Double tripKm() { return distKm >= MIN_TRIP_KM ? Double.valueOf(distKm) : null; }

    /**
     * Velocidade média da viagem local (km/h) = distância / tempo com velocidade válida, CONTANDO as paradas (como a
     * média do painel do 308). null antes de {@link #MIN_AVG_SPEED_MS} de dado ou abaixo de {@link #MIN_TRIP_KM}.
     */
    public Double avgSpeedKmh() {
        if (timeMs < MIN_AVG_SPEED_MS || distKm < MIN_TRIP_KM) return null;
        return distKm / (timeMs / 3_600_000.0);
    }

    /** Distância integrada (km), sem o piso de exibição de {@link #tripKm()}. */
    public double distKm() { return distKm; }

    /** Combustível integrado (L) só nos trechos com vazão válida (estimativa); 0 sem nenhum. */
    public double fuelL() { return fuelL; }

    /** Tempo (ms) com velocidade válida integrada. */
    public long timeMs() { return timeMs; }

    /** Tempo (ms) com velocidade válida e combustível conhecido (vazão válida ou zero comprovado); acumulado desde o reset. */
    public long fuelKnownMs() { return fuelKnownMs; }

    /** Tempo (ms) de combustível zero comprovado (motor parado comprovado com o carro parado). */
    public long fuelZeroMs() { return fuelZeroMs; }

    /** Base (km) com velocidade e vazão válidas; a média só vale quando &gt;= {@link #MIN_BASE_KM}. */
    public double baseKm() { return fuelBaseKm; }

    /** Média em km/L ou null sem base validada. */
    public Double avgKmPerL() {
        if (fuelBaseKm < MIN_BASE_KM || fuelL <= 0) return null;
        return Consumption.kmPerL(100.0 * fuelL / fuelBaseKm);
    }

    /** Algum intervalo integrado veio de fonte simulada (o rótulo deve ser SIMULADO). */
    public boolean isSimulated() { return simulated; }

    /** Estado da viagem para guardar entre reinícios; null se vazio ou com dado simulado (nunca vira viagem real). */
    public String save() {
        if (simulated || timeMs <= 0) return null;
        return "1;" + distKm + ";" + timeMs + ";" + fuelL + ";" + fuelBaseKm;
    }

    /** Restaura o que {@link #save} gravou. Texto inválido ou incoerente: devolve false e não muda nada. */
    public boolean restore(String s) {
        if (s == null || timeMs > 0) return false;
        String[] p = s.split(";", -1);
        if (p.length != 5 || !"1".equals(p[0])) return false;
        try {
            double d = Double.parseDouble(p[1]), f = Double.parseDouble(p[3]), b = Double.parseDouble(p[4]);
            long t = Long.parseLong(p[2]);
            if (!(d >= 0 && d < 100_000) || !(f >= 0 && f < 100_000) || !(b >= 0 && b <= d + 0.001) || t <= 0 || t > 3_600_000L * 24 * 365) return false;
            distKm = d; timeMs = t; fuelL = f; fuelBaseKm = b;
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public void reset() {
        lastMs = -1;
        lastSpeedMs = -1;
        distKm = 0;
        timeMs = 0;
        fuelL = 0;
        fuelBaseKm = 0;
        fuelKnownMs = 0;
        fuelZeroMs = 0;
        simulated = false;
        retainedKmh = null;
    }
}
