package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;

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
    public Integer dtcCount;
    public final Doors doors = new Doors();
    public final Lights lights = new Lights();
    public final List<Alert> alerts = new ArrayList<>();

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

    public boolean isMoving() {
        return speedKmh != null && speedKmh > 8f;
    }
}
