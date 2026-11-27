package br.os308.shell.vehicle;

import br.os308.shell.vehicle.VehicleSnapshot.Alert;

/** Regras locais de alerta (mesmas de toolkit/vehicle.py). */
public final class Alerts {
    private Alerts() {}

    public static void evaluate(VehicleSnapshot s) {
        s.alerts.clear();
        if (s.coolantTempC != null && s.coolantTempC >= 110)
            s.alerts.add(new Alert(Alert.Level.CRITICAL, "COOLANT_HIGH", "Temperatura do motor alta"));
        if (s.batteryV != null && s.batteryV < 11.8f)
            s.alerts.add(new Alert(Alert.Level.WARNING, "BATTERY_LOW", "Tensão da bateria baixa"));
        if (s.fuelLevelPct != null && s.fuelLevelPct < 10)
            s.alerts.add(new Alert(Alert.Level.WARNING, "FUEL_LOW", "Combustível na reserva"));
        if (s.doors.anyOpen()) {
            boolean moving = s.speedKmh != null && s.speedKmh > 5;
            s.alerts.add(new Alert(moving ? Alert.Level.CRITICAL : Alert.Level.INFO, "DOOR_OPEN",
                    moving ? "Porta aberta em movimento" : "Porta ou porta-malas aberto"));
        }
        if (s.dtcCount != null && s.dtcCount > 0)
            s.alerts.add(new Alert(Alert.Level.WARNING, "DTC", s.dtcCount + " código(s) de falha"));
    }
}
