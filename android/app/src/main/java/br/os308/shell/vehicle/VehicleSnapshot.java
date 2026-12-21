package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Snapshot imutável dos sinais do veículo (contrato: vehicle-api/vehicle_api.json).
 * Campos Float/Integer nulos = sinal indisponível na fonte atual. Somente leitura.
 */
public final class VehicleSnapshot {
    public long timestampMs;
    public String source = "none";
    public boolean simulated;

    public Float speedKmh, rpm, coolantTempC, intakeTempC, outsideTempC, engineLoadPct, throttlePct;
    public Float fuelLevelPct, batteryV, mafGs, instantConsumptionL100, avgConsumptionL100, rangeKm, tripKm, odometerKm;
    /** Combustível consumido na viagem (L), quando a fonte o fornece; com tripKm permite a média acumulada em km/L. */
    public Float tripFuelL;
    public String gear = "?";
    public Boolean reverse, parkingBrake;
    /** Ignição/ACC; só preenchido por provedores que o conhecem (Digital Twin). */
    public Boolean accOn;
    /** Último ACC do CAN com o vínculo vivo (estado por evento, pode ser antigo); só as pré-condições do C41 leem. */
    public Boolean accHeld;
    public Integer dtcCount;
    /** OBD-II completo (2026-12-01; só provedor OBD com adaptador real; null = não lido/não suportado). */
    public Float mapKpa, timingAdvanceDeg, fuelTrimShortPct, fuelTrimLongPct, engineRuntimeS, milDistanceKm,
            clearDistanceKm, baroKpa, ethanolPct, oilTempC;
    /** Luz de injeção (MIL) acesa, pelo PID 01; null = não lido. */
    public Boolean milOn;
    /** Códigos de falha armazenados (modo 03); null = não lido; vazio = nenhum. */
    public List<String> dtcCodes;
    public final Doors doors = new Doors();
    public final Lights lights = new Lights();
    public final Parking parking = new Parking();
    /** Computador de bordo bruto (aditivo; só o provider nwd_can): ver {@link Board}. */
    public final Board board = new Board();
    public final List<Alert> alerts = new ArrayList<>();
    /**
     * Honestidade de dados (aditivo): ids de sinais cujo campo acima ficou null por estarem desatualizados (stale),
     * declarados indisponíveis pela fonte ou nunca recebidos (no_data). Vazios para provedores que não os distinguem.
     */
    public final Set<String> stale = new LinkedHashSet<>();
    /** Instante real da leitura (ms) dos ids em {@link #stale} cujo valor foi SEGURADO no campo (só OBD-II); ausente = n/d. */
    public final java.util.Map<String, Long> readAtMs = new java.util.LinkedHashMap<>();
    public final Set<String> unavailable = new LinkedHashSet<>();
    public final Set<String> noData = new LinkedHashSet<>();

    /**
     * Origem e idade da evidência de um sinal de CARROCERIA/CAN (aditivo; só o provider nwd_can; id = id do sinal, ex.:
     * "doors.front_left", "reverse"). {@code ageMs}: portas, ré e ILL usam relógio MONOTÔNICO; setas, ACC, odômetro e temperatura externa usam a idade do NwdCarMerger (relógio de parede, só exibição); -1 = idade desconhecida. {@code held}: o
     * valor só chega na mudança e é MANTIDO enquanto a ligação com o serviço da NWD estiver viva (idade não é prazo).
     */
    public static final class Evidence {
        public final String origin;
        public final long ageMs;
        public final boolean held;

        public Evidence(String origin, long ageMs, boolean held) {
            this.origin = origin == null ? "" : origin;
            this.ageMs = ageMs < 0 ? -1 : ageMs;
            this.held = held;
        }
    }

    public final java.util.Map<String, Evidence> evidence = new java.util.LinkedHashMap<>();

    /**
     * Leitura por variável do OBD-II (aditivo; só o provedor obd2): carimbos MONOTÔNICOS (relógio injetável, não de parede)
     * por sinal. Os campos legados acima recebem só valores LIVE; um valor vencido (STALE) aparece SÓ aqui (e em
     * {@link #stale}), nunca nos campos. Chave = id do sinal (ex.: "rpm", "coolant_temp_c").
     */
    public static final class Signal {
        public final String id;
        public final Float value;
        public final long readAtElapsed, lastValidAtElapsed, ageMs, limitMs;
        public final String origin, quality;
        public final SignalBank.State state;

        public Signal(String id, Float value, long readAtElapsed, long lastValidAtElapsed, long ageMs, long limitMs,
                      String origin, String quality, SignalBank.State state) {
            this.id = id;
            this.value = value;
            this.readAtElapsed = readAtElapsed;
            this.lastValidAtElapsed = lastValidAtElapsed;
            this.ageMs = ageMs;
            this.limitMs = limitMs;
            this.origin = origin;
            this.quality = quality;
            this.state = state;
        }
    }

    public final java.util.Map<String, Signal> signals = new java.util.LinkedHashMap<>();
    /**
     * Contrato de validade por sinal do NWD CAN (aditivo, DATA-01; hoje só "speed_kmh"): idade da última OBSERVAÇÃO e limite
     * próprio. Fica separado de {@link #signals} (semântica OBD: quem tem {@code signals} não vazio é tratado como "validade
     * por sinal" por SensorCharts/EngineInfo/BoardModel). O BoardModel usa estes carimbos em vez da idade do snapshot.
     */
    public final java.util.Map<String, Signal> carSignals = new java.util.LinkedHashMap<>();
    /** Só os valores VENCIDOS (STALE) aplicados aos mesmos campos, para exibição "vencido há N s"; null = nenhum. */
    public VehicleSnapshot heldView;
    /** Contador de montagem (diferencia snapshots do mesmo provedor; não é relógio). */
    public long seq;

    public static final class Doors {
        public Boolean frontLeft, frontRight, rearLeft, rearRight, trunk, hood;
        /**
         * Aviso de portas da NWD (aditivo; só o provider nwd_can): TRUE = a NWD está exibindo o aviso (alguma abertura mudou;
         * QUAL não é identificada); FALSE = sem aviso ativo (NÃO significa portas fechadas); null = desconhecido.
         * Evidência auxiliar: nunca preenche as aberturas individuais acima (estas vêm do quadro DoorInfo, que tem
         * precedência).
         */
        public Boolean nwdNotice;

        public boolean anyOpen() {
            return t(frontLeft) || t(frontRight) || t(rearLeft) || t(rearRight) || t(trunk) || t(hood);
        }

        private static boolean t(Boolean b) { return b != null && b; }
    }

    public static final class Lights {
        public Boolean headlights, illumination;
        /** Setas (aditivo): null = sem evidência válida (UNKNOWN). */
        public Boolean turnLeft, turnRight;
    }

    /**
     * Computador de bordo vindo do CarInfo da NWD (aditivo; só o provider nwd_can, sempre null nos demais). Os valores
     * "Raw" são os que a NWD já escalou (divisão inteira), SEM unidade declarada no código (provável, não validado em
     * campo): a UI deve rotulá-los "bruto" e NUNCA convertê-los (não alimentam consumo L/100, km/L, autonomia ou odômetro
     * em km). null = sem valor atual; {@link #stale} lista os ids (ver NwdCarMerger.Def#id) que têm valor guardado mas
     * já desatualizado. Estes ids NÃO entram em {@link VehicleSnapshot#stale}/{@code unavailable}/{@code noData}.
     */
    public static final class Board {
        public Float instantOilRaw, avgOilRaw, tripARaw, tripBRaw, odometerRaw, rangeRaw, avgSpeedRaw, fuelRaw, waterTempC;
        /** Códigos de unidade (consumo/velocidade) e cintos 0/1, todos brutos. */
        public Integer oilUnitCode, speedUnitCode, beltDriverRaw, beltPassengerRaw;
        public final Set<String> stale = new LinkedHashSet<>();
    }

    /**
     * Sensores de estacionamento por setor (aditivo), da esquerda para a direita: 4 frontais + 4 traseiros.
     * Nível inteiro 0..4 (0 = fonte afirma sem obstáculo, 1 longe, 2 médio, 3 perto, 4 crítico), SEM metros.
     * null = sem evidência válida (stale/indisponível/sem dados): nunca equivale a "livre".
     */
    public static final class Parking {
        public static final int SECTORS = 4;
        public static final int MAX_LEVEL = 4;
        public final Integer[] front = new Integer[SECTORS], rear = new Integer[SECTORS];
    }

    public static final class Alert {
        public enum Level { INFO, WARNING, CRITICAL }
        public final Level level;
        public final String code;
        public final String text;

        public Alert(Level level, String code, String text) {
            this.level = level;
            this.code = code;
            this.text = text;
        }
    }

    /** Id usado em noData quando a FONTE inteira não respondeu (nenhum sinal conhecido). */
    public static final String ALL_SIGNALS = "telemetry";

    /** Snapshot honesto de "sem dados": todos os campos null, noData = {telemetry}. */
    public static VehicleSnapshot noData(String source, boolean simulated, long nowMs) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.timestampMs = nowMs;
        s.source = source;
        s.simulated = simulated;
        s.noData.add(ALL_SIGNALS);
        return s;
    }

    /** Consumo instantâneo em km/L (conversão única de L/100 km); null = "—" (parado, inválido ou sem dado). */
    public Double instantKmPerL() { return Consumption.kmPerL(Consumption.d(instantConsumptionL100), Consumption.d(speedKmh)); }

    /** Média acumulada em km/L: distância/combustível da viagem quando disponíveis, senão conversão da média L/100; null = "—". */
    public Double avgKmPerL() { return Consumption.avgKmPerL(Consumption.d(tripKm), Consumption.d(tripFuelL), Consumption.d(avgConsumptionL100)); }

    public boolean isMoving() {
        return speedKmh != null && speedKmh > 8f;
    }
}
