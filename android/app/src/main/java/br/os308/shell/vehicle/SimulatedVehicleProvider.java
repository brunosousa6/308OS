package br.os308.shell.vehicle;

/**
 * Ciclo de condução sintético e determinístico — mesmo modelo de toolkit/vehicle.py.
 * Ciclo de 240 s: parado (aquecimento) → urbano → estrada → urbano.
 */
public final class SimulatedVehicleProvider implements VehicleProvider {
    public static final float TANK_L = 53f;   // configuração, não lido do carro
    private final long t0;
    private double lastT = 0, tripKm = 0, fuelUsedL = 0;

    public SimulatedVehicleProvider(long t0Ms) { this.t0 = t0Ms; }

    @Override public String id() { return "simulated"; }
    @Override public String description() { return "Simulado — ciclo de condução sintético"; }
    @Override public Status status() { return Status.AVAILABLE; }
    @Override public boolean isSimulated() { return true; }

    static double speedAt(double t) {
        double c = t % 240;
        if (c < 20) return 0;
        if (c < 90) return Math.max(0, 35 + 20 * Math.sin((c - 20) / 7));
        if (c < 180) return 95 + 8 * Math.sin(c / 11);
        return Math.max(0, 40 * Math.sin((c - 180) / 9.5) + 20);
    }

    static String gearFor(double v) {
        if (v < 1) return "N";
        if (v < 15) return "1";
        if (v < 30) return "2";
        if (v < 50) return "3";
        if (v < 70) return "4";
        if (v < 90) return "5";
        return "6";
    }

    private static double factor(String g) {
        switch (g) {
            case "1": return 95; case "2": return 60; case "3": return 42;
            case "4": return 32; case "5": return 26; default: return 22;
        }
    }

    @Override
    public synchronized VehicleSnapshot read(long nowMs) {
        double t = (nowMs - t0) / 1000.0;
        double v = speedAt(t);
        double dt = Math.max(0, t - lastT);
        lastT = t;
        String gear = gearFor(v);
        double rpm = v < 1 ? 800 : Math.min(6200, 1200 + v * factor(gear));
        double load = v < 1 ? 18 : Math.min(90, 25 + v / 4 + 10 * Math.sin(t / 3));
        double maf = rpm * load / 1000 * 0.09;   // g/s (~12 g/s a 3000 rpm, 45 % de carga)
        double instLh = maf / 14.7 / 740 * 3600;
        tripKm += v * dt / 3600;
        fuelUsedL += instLh * dt / 3600;
        double avg = tripKm > 0.2 ? fuelUsedL / tripKm * 100 : 6.8;
        double fuelPct = Math.max(0, 62.0 - fuelUsedL / TANK_L * 100);

        VehicleSnapshot s = new VehicleSnapshot();
        s.timestampMs = nowMs;
        s.source = id();
        s.simulated = true;
        s.speedKmh = r1(v);
        s.rpm = (float) Math.round(rpm);
        s.coolantTempC = r1(Math.min(90, 25 + t * 0.6));
        s.intakeTempC = 31f;
        s.outsideTempC = 24.5f;
        s.engineLoadPct = r1(load);
        s.throttlePct = r1(Math.min(100, load * 0.8));
        s.fuelLevelPct = r1(fuelPct);
        s.batteryV = 14.1f;
        s.mafGs = (float) (Math.round(maf * 100) / 100.0);
        s.instantConsumptionL100 = v > 3 ? r1(instLh / v * 100) : null;
        s.avgConsumptionL100 = r1(avg);
        s.rangeKm = (float) Math.round(fuelPct / 100 * TANK_L / avg * 100);
        s.tripKm = (float) (Math.round(tripKm * 100) / 100.0);
        s.odometerKm = r1(87432 + tripKm);
        s.gear = gear;
        s.reverse = false;
        s.parkingBrake = v < 1;
        s.dtcCount = 0;
        s.doors.frontLeft = s.doors.frontRight = s.doors.rearLeft = s.doors.rearRight = s.doors.trunk = s.doors.hood = false;
        // demonstração: porta-malas aberto durante a fase parada do ciclo
        if ((t % 240) < 8) s.doors.trunk = true;
        s.lights.headlights = false;
        s.lights.illumination = false;
        Alerts.evaluate(s);
        return s;
    }

    public synchronized void resetTrip() { tripKm = 0; fuelUsedL = 0; }

    private static Float r1(double d) { return (float) (Math.round(d * 10) / 10.0); }
}
