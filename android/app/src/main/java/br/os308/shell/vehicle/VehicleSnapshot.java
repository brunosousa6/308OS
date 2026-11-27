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
    public String gear = "?";
    public Boolean reverse, parkingBrake;
    /** Ignição/ACC; só preenchido por provedores que o conhecem (Digital Twin). */
    public Boolean accOn;
    public Integer dtcCount;
    public final Doors doors = new Doors();
    public final Lights lights = new Lights();
    public final List<Alert> alerts = new ArrayList<>();
    /**
     * Honestidade de dados (aditivo): ids de sinais cujo campo acima ficou null por estarem desatualizados (stale),
     * declarados indisponíveis pela fonte ou nunca recebidos (no_data). Vazios para provedores que não os distinguem.
     */
    public final Set<String> stale = new LinkedHashSet<>();
    public final Set<String> unavailable = new LinkedHashSet<>();
    public final Set<String> noData = new LinkedHashSet<>();

    public static final class Doors {
        public Boolean frontLeft, frontRight, rearLeft, rearRight, trunk, hood;

        public boolean anyOpen() {
            return t(frontLeft) || t(frontRight) || t(rearLeft) || t(rearRight) || t(trunk) || t(hood);
        }

        private static boolean t(Boolean b) { return b != null && b; }
    }

    public static final class Lights {
        public Boolean headlights, illumination;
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

    public boolean isMoving() {
        return speedKmh != null && speedKmh > 8f;
    }
}
