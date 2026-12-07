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
    /** Versão do cálculo: 0 = legado (sem contabilidade de lacuna de combustível), 2 = TRIP-01 (lacunas de combustível), 3 = + velocidade retida contabilizada (retenção conhecida; em <3 o 0 de retenção é DESCONHECIDO). */
    public static final int CALC_LEGACY = 0, CALC_FUEL_MIN = 2, CALC_VERSION = 3;
    /** Tolerância de lacuna de combustível para chamar de "completa": quantização de 1 Hz (3 ticks); 5% (180 s de 1 h) fica muito acima. */
    public static final long COMPLETE_GAP_TOL_MS = 3_000;
    public static final double COMPLETE_GAP_TOL_KM = 0.05;
    /** Qualidade do registro: "legado" (linha anterior ao TRIP-01 ou migrada: cobertura temporal DESCONHECIDA) ou "v2". */
    public static final String QUALITY_LEGACY = "legado", QUALITY_V2 = "v2";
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

    // ---- TRIP-01: cobertura de combustível por TEMPO e DISTÂNCIA (separada das lacunas de velocidade, que são gapMs)
    /** Versão do cálculo ({@link #CALC_LEGACY}/{@link #CALC_VERSION}) e qualidade do registro. */
    public int calcVersion = CALC_LEGACY;
    public String quality = QUALITY_LEGACY;
    /** Tempo (ms) com combustível conhecido (vazão válida ou zero comprovado). */
    public long fuelKnownMs;
    /** Parte de {@link #fuelKnownMs} com zero comprovado (motor parado comprovado; ACC ligada sozinha NÃO prova). */
    public long fuelZeroMs;
    /** Tempo (ms) SEM informação de combustível (inclui lacunas de velocidade e intervalos grandes); -1 = desconhecido (legado). */
    public long fuelGapMs = -1;
    /** Distância (km) percorrida SEM informação de combustível; -1 = desconhecido (legado). */
    public double fuelGapKm = -1;
    /** Lacuna de combustível (tempo/distância) reconciliada por janela Raise válida que a cobre (nunca contada duas vezes). */
    public long raiseGapMs;
    public double raiseGapKm;
    /** Método dos litros estimados ("maf", "map_sd", "maf+map_sd"; "" = nenhum) e parâmetros ("ve=0.80;fator=1.00;..."). */
    public String fuelMethod = "";
    public String fuelParams = "";
    /** Vezes em que o horário civil foi alterado durante a viagem (duração vem do contador monotônico; início/fim são civis). */
    public int civilJumps;

    // ---- Revisão 2026-12-07: velocidade CAN RETIDA (sem nova observação, idade <= 30 s). Contabilidade SEPARADA, estimada: nunca
    // soma em distKm (medido) nem muda a cobertura de combustível. retainedMs e retainedStoppedMs são SUBCONJUNTOS de movingMs e
    // stoppedMs. Linhas anteriores: 0 (o gravador antigo nunca integrou velocidade retida).
    /** Tempo (ms) em movimento por velocidade retida (já incluído em movingMs). */
    public long retainedMs;
    /** Distância (km) ESTIMADA pela velocidade retida; fora de {@link #distKm}. */
    public double retainedKm;
    /** Tempo (ms) parado por zero retido com ACC ligada e link CAN vivo (já incluído em stoppedMs). */
    public long retainedStoppedMs;

    /** Distância medida + estimada pela velocidade retida (km). */
    public double totalKm() { return distKm + retainedKm; }

    /** Nenhum tempo/distância desta viagem veio de velocidade retida: "completa medida" quanto à velocidade. */
    public boolean measuredOnly() { return retainedMs <= 0 && retainedKm <= 0 && retainedStoppedMs <= 0; }

    public MyTrip copy() {
        MyTrip t = new MyTrip();
        t.id = id; t.startMs = startMs; t.endMs = endMs; t.closed = closed; t.reason = reason; t.checkpointMs = checkpointMs;
        t.lastSpeed = lastSpeed; t.distKm = distKm; t.movingMs = movingMs; t.stoppedMs = stoppedMs; t.gapMs = gapMs;
        t.obdFuelL = obdFuelL; t.obdFuelKm = obdFuelKm; t.raiseL = raiseL; t.raiseKm = raiseKm; t.raiseObdL = raiseObdL;
        t.raiseObdKm = raiseObdKm; t.raiseTrip = raiseTrip; t.pricePerL = pricePerL; t.priceSrc = priceSrc; t.simulated = simulated;
        t.speedSrc = speedSrc; t.resumes = resumes; t.origin = origin; t.ignitionSeen = ignitionSeen;
        t.startedWithoutIgnition = startedWithoutIgnition;
        t.calcVersion = calcVersion; t.quality = quality; t.fuelKnownMs = fuelKnownMs; t.fuelZeroMs = fuelZeroMs;
        t.fuelGapMs = fuelGapMs; t.fuelGapKm = fuelGapKm; t.raiseGapMs = raiseGapMs; t.raiseGapKm = raiseGapKm;
        t.fuelMethod = fuelMethod; t.fuelParams = fuelParams; t.civilJumps = civilJumps;
        t.retainedMs = retainedMs; t.retainedKm = retainedKm; t.retainedStoppedMs = retainedStoppedMs;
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

    /** Registro anterior ao TRIP-01 (ou migrado): a cobertura por TEMPO é desconhecida; nunca reclassificado como completo. */
    public boolean legacyFuel() { return calcVersion < CALC_FUEL_MIN || fuelGapMs < 0; }

    /** A retenção (retainedKm/Ms/StoppedMs) foi contabilizada por este registro; abaixo disso o 0 é desconhecido, não zero. */
    public boolean retentionKnown() { return calcVersion >= CALC_VERSION; }

    /** Há alguma retenção a mostrar (inclui parado por velocidade retida com 0 km). */
    public boolean hasRetention() { return retainedKm > 0.05 || retainedMs > 0 || retainedStoppedMs > 0; }

    /** Lacuna de combustível EFETIVA em ms (descontada a reconciliada por janela Raise); -1 = desconhecida (legado). */
    public long effectiveFuelGapMs() { return legacyFuel() ? -1 : Math.max(0, fuelGapMs - Math.min(fuelGapMs, raiseGapMs)); }

    /** Lacuna de combustível EFETIVA em km (descontada a reconciliada pelo Raise); -1 = desconhecida (legado). */
    public double effectiveFuelGapKm() { return fuelGapKm < 0 ? -1 : Math.max(0, fuelGapKm - Math.min(fuelGapKm, raiseGapKm)); }

    /**
     * Fração (0..1) do TEMPO contabilizado com combustível conhecido ou reconciliado pelo Raise. Legado (sem contabilidade): usa a
     * cobertura por distância, só como aproximação (veja {@link #legacyFuel()}). Sem tempo contabilizado: 1 (nada faltando).
     */
    public double coverageTime() {
        if (legacyFuel()) return coverageTotal();
        long tracked = fuelKnownMs + fuelGapMs;
        if (tracked <= 0) return 1.0;
        return Math.max(0, Math.min(1.0, 1.0 - effectiveFuelGapMs() / (double) tracked));
    }

    /**
     * A viagem NÃO está coberta pelo combustível: distância OU tempo abaixo de {@link #MIN_COVERAGE}. Parada longa sem
     * informação de combustível (600 s de ACC ligada sem vazão) torna a viagem incompleta mesmo com 100% da distância coberta.
     */
    public boolean incomplete() { return !fuelComplete(); }

    /**
     * Cobertura de combustível CONHECIDA e total: registro atual (não legado) com lacuna efetiva (tempo e distância, já
     * descontada a reconciliada pelo Raise) dentro da quantização de 1 Hz. 95% do tempo coberto NÃO é completo; legado nunca é.
     */
    public boolean fuelComplete() {
        if (legacyFuel() || !hasFuel() || !avgSufficient()) return false;
        return effectiveFuelGapMs() <= COMPLETE_GAP_TOL_MS && effectiveFuelGapKm() <= COMPLETE_GAP_TOL_KM;
    }

    /** Suficiência: cobertura >= {@link #MIN_COVERAGE} para valer a pena mostrar uma média PARCIAL (não é completude). */
    public boolean avgSufficient() { return coverageTotal() >= MIN_COVERAGE && (legacyFuel() || coverageTime() >= MIN_COVERAGE); }

    /** Estado dos litros da viagem: o que os números realmente são. */
    public enum FuelBasis { UNKNOWN, ESTIMATED, MEASURED, MIXED }

    /** MEASURED = deltas de Trip A/B do computador original (derivado de acumulados arredondados); ESTIMATED = vazão de ar OBD. */
    public FuelBasis fuelBasis() {
        boolean r = raiseKm > 0 && raiseL > 0, o = estimatedL() > 0 || (obdFuelKm - raiseObdKm) > 0.05;
        if (r && o) return FuelBasis.MIXED;
        if (r) return FuelBasis.MEASURED;
        if (o) return FuelBasis.ESTIMATED;
        return FuelBasis.UNKNOWN;
    }

    /** true quando a média/os litros valem só para parte da viagem ("parcial"); false = média da viagem completa. */
    public boolean avgIsPartial() { return !fuelComplete(); }

    /** Há zero de combustível comprovado (motor parado comprovado) nesta viagem. */
    public boolean hasProvenZero() { return fuelZeroMs > 0; }

    /** Combustível desconhecido em tempo OU distância (para a UI dizer "parcial"). */
    public boolean fuelPartialKnown() { return !legacyFuel() && hasFuel() && !fuelComplete(); }

    /** Consumo médio km/L = km cobertos ÷ litros desses km; null sem cobertura mínima ou com litros zero (divisão por zero). */
    public Double avgKmPerL() {
        double km = fuelKm(), l = fuelL();
        if (km < MIN_FUEL_KM || !(l > 0) || Double.isNaN(km) || Double.isInfinite(km) || Double.isInfinite(l)) return null;
        return km / l;
    }

    /** Custo estimado (R$); null sem preço ou com cobertura incompleta (litros parciais não viram custo). */
    public Double cost() {
        if (pricePerL == null || !fuelComplete()) return null;
        return fuelL() * pricePerL;
    }

    /** Velocidade média (km/h) da distância REGISTRADA (distKm) pela duração, contando as paradas; null sem tempo. */
    public Double avgSpeedKmh() {
        long d = durationMs();
        return d <= 0 || distKm <= 0 ? null : Double.valueOf(distKm / (d / 3_600_000.0));
    }

    /** Velocidade média ESTIMADA do total (registrada + retida) pela mesma duração; número separado de {@link #avgSpeedKmh()}. */
    public Double totalAvgSpeedKmh() {
        long d = durationMs();
        return d <= 0 || totalKm() <= 0 ? null : Double.valueOf(totalKm() / (d / 3_600_000.0));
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
