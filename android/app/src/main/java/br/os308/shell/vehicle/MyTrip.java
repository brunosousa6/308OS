package br.os308.shell.vehicle;

/**
 * "Minha viagem": uma viagem do 308 OS (separada da Trip A/B da Peugeot, que só é lida). Lógica pura.
 *
 * <p>Contabilidade honesta de combustível: litros e km COBERTOS andam juntos. O consumo médio é
 * {@code fuelKm / fuelL} (km com dado de combustível ÷ litros desses mesmos km) e NUNCA a média dos km/L instantâneos nem
 * a distância total ÷ litros parciais. Duas fontes de litros: "medido" = diferença dos acumulados do computador original
 * (Raise, Trip A/B, {@link TripRaiseDelta}) e "estimado" = vazão de ar do OBD ({@link TripEstimator}); o restante da
 * distância fica "sem dado". Campos de tempo com -1 = desconhecido (registros migrados do histórico antigo).
 */
public final class MyTrip {
    public enum CloseReason {
        /** Viagem aberta (ainda sem fim). */ NONE,
        /** ACC/ignição desligada observada. */ IGNITION,
        /** A central perdeu a energia (normal ao desligar o carro): fim = último checkpoint. */ POWER_LOSS,
        /** Sem ignição confiável: tempo longo sem movimento. */ IDLE_TIMEOUT,
        /** Lacuna grande de relógio/dado: fechada no último instante conhecido. */ CLOCK_GAP,
        /** Botão "Encerrar viagem". */ MANUAL,
        /** Veio do histórico antigo (TripHistory). */ LEGACY;

        public static CloseReason of(String s) {
            for (CloseReason r : values()) if (r.name().equals(s)) return r;
            return NONE;
        }
    }

    public static final String ORIGIN_AUTO = "auto", ORIGIN_MIGRATED = "migrado";
    /** Km com dado de combustível necessários para exibir a média. */
    public static final double MIN_FUEL_KM = 1.0;
    /** Cobertura mínima para dizer que os litros são da viagem inteira. */
    public static final double MIN_COVERAGE = 0.9;

    public String id;
    public long startMs;
    /** 0 enquanto aberta. */
    public long endMs;
    public boolean closed;
    public CloseReason reason = CloseReason.NONE;
    /** Último checkpoint gravado (relógio civil). */
    public long checkpointMs;
    /** Velocidade (km/h) no último checkpoint: distingue "central caiu rodando" de "carro desligado parado". */
    public double lastSpeed;
    public double distKm;
    public long movingMs, stoppedMs, gapMs;
    /** Estimativa OBD acumulada na viagem toda: litros e km com vazão de ar válida. */
    public double obdFuelL, obdFuelKm;
    /** Janelas em que o Raise (diferença Trip A/B) substitui a estimativa: litros, km e o que o OBD estimou nelas. */
    public double raiseL, raiseKm, raiseObdL, raiseObdKm;
    /** "A", "B" ou "" (nenhuma). */
    public String raiseTrip = "";
    public Double pricePerL;
    /** Origem do preço: "usuario", "abastecimento", "padrao" (premissa editável) ou "" (sem preço). */
    public String priceSrc = "";
    public boolean simulated;
    public String speedSrc = TripHistory.SRC_OTHER;
    public int resumes;
    public String origin = ORIGIN_AUTO;
    /** ACC real observado durante a viagem (a fim por ignição só é confiável com isto). */
    public boolean ignitionSeen;
    /** Início sem ignição confiável (ACC falso/ausente com movimento). */
    public boolean startedWithoutIgnition;

    public MyTrip copy() {
        MyTrip t = new MyTrip();
        t.id = id; t.startMs = startMs; t.endMs = endMs; t.closed = closed; t.reason = reason; t.checkpointMs = checkpointMs;
        t.lastSpeed = lastSpeed; t.distKm = distKm; t.movingMs = movingMs; t.stoppedMs = stoppedMs; t.gapMs = gapMs;
        t.obdFuelL = obdFuelL; t.obdFuelKm = obdFuelKm; t.raiseL = raiseL; t.raiseKm = raiseKm; t.raiseObdL = raiseObdL;
        t.raiseObdKm = raiseObdKm; t.raiseTrip = raiseTrip; t.pricePerL = pricePerL; t.priceSrc = priceSrc; t.simulated = simulated;
        t.speedSrc = speedSrc; t.resumes = resumes; t.origin = origin; t.ignitionSeen = ignitionSeen;
        t.startedWithoutIgnition = startedWithoutIgnition;
        return t;
    }

    // ---- derivados

    /** Duração (ms): tempo contabilizado (movimento + parado + sem dado) ou, sem contabilidade, fim - início. */
    public long durationMs() {
        if (movingMs >= 0 && stoppedMs >= 0) return movingMs + stoppedMs + Math.max(0, gapMs);
        return Math.max(0, endMs - startMs);
    }

    /** Litros contabilizados: medidos (Raise) + estimados (OBD) fora das janelas Raise. */
    public double fuelL() { return raiseL + Math.max(0, obdFuelL - raiseObdL); }

    /** Km com combustível contabilizado (pares com {@link #fuelL}). */
    public double fuelKm() { return raiseKm + Math.max(0, obdFuelKm - raiseObdKm); }

    public double estimatedL() { return Math.max(0, obdFuelL - raiseObdL); }

    public boolean hasFuel() { return fuelKm() >= 0.05 && fuelL() > 0; }

    /** Fração (0..1) da distância com litros medidos pelo Raise. */
    public double coverageMeasured() { return distKm <= 0 ? 0 : Math.min(1.0, raiseKm / distKm); }

    /** Fração (0..1) da distância com litros estimados pelo OBD (fora das janelas Raise). */
    public double coverageEstimated() {
        if (distKm <= 0) return 0;
        return Math.max(0, Math.min(1.0 - coverageMeasured(), Math.max(0, obdFuelKm - raiseObdKm) / distKm));
    }

    public double coverageTotal() { return Math.min(1.0, coverageMeasured() + coverageEstimated()); }

    /** A distância não está coberta pelo combustível (litros são parciais). */
    public boolean incomplete() { return coverageTotal() < MIN_COVERAGE; }

    /** Consumo médio km/L = km cobertos ÷ litros desses km; null sem cobertura mínima. */
    public Double avgKmPerL() {
        if (fuelKm() < MIN_FUEL_KM || fuelL() <= 0) return null;
        return fuelKm() / fuelL();
    }

    /** Custo estimado (R$); null sem preço ou com cobertura incompleta (litros parciais não viram custo). */
    public Double cost() {
        if (pricePerL == null || !hasFuel() || incomplete()) return null;
        return fuelL() * pricePerL;
    }

    /** Velocidade média (km/h) contando as paradas; null sem tempo. */
    public Double avgSpeedKmh() {
        long d = durationMs();
        return d <= 0 || distKm <= 0 ? null : Double.valueOf(distKm / (d / 3_600_000.0));
    }

    /** Qualidade: confiança do fim da viagem. */
    public enum Confidence { HIGH, MEDIUM, LOW, UNKNOWN }

    public Confidence endConfidence() {
        switch (reason) {
            case IGNITION: case MANUAL: return Confidence.HIGH;
            case POWER_LOSS: return Confidence.MEDIUM;
            case IDLE_TIMEOUT: case CLOCK_GAP: return Confidence.LOW;
            default: return Confidence.UNKNOWN;
        }
    }

    public String reasonText() {
        switch (reason) {
            case IGNITION: return "ignição desligada";
            case POWER_LOSS: return "queda de energia (fechada no último checkpoint)";
            case IDLE_TIMEOUT: return "tempo sem movimento (sem ignição confiável)";
            case CLOCK_GAP: return "lacuna de dados/relógio";
            case MANUAL: return "encerrada manualmente";
            case LEGACY: return "histórico anterior (fim não registrado)";
            default: return "em andamento";
        }
    }

    public String priceSrcText() {
        if ("usuario".equals(priceSrc)) return "definido por você";
        if ("abastecimento".equals(priceSrc)) return "do último abastecimento";
        if ("padrao".equals(priceSrc)) return "PADRÃO (premissa, edite em Viagem atual)";
        return "sem preço";
    }

    public String confidenceText() {
        switch (endConfidence()) {
            case HIGH: return "alta";
            case MEDIUM: return "média";
            case LOW: return "baixa";
            default: return "desconhecida";
        }
    }

    /** Fontes usadas, para exibir e exportar: "OBD (estimado) + Raise (medido) · velocidade CAN". */
    public String fuelSourceText() {
        boolean r = raiseKm > 0, o = estimatedL() > 0 || (obdFuelKm - raiseObdKm) > 0.05;
        if (r && o) return "Raise (medido) + OBD (estimado)";
        if (r) return "Raise (medido)";
        if (o) return "OBD (estimado)";
        return "sem dado de combustível";
    }
}
