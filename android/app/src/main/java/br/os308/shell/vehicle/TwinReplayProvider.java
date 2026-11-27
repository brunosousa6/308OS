package br.os308.shell.vehicle;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import br.os308.shell.vehicle.TwinScenario.Sig;
import br.os308.shell.vehicle.VehicleSnapshot.Alert;

/**
 * Digital Twin: reproduz um cenário simulado (simulation/twin/scenarios, empacotado como recurso Java) como
 * VehicleSnapshot. SOMENTE LEITURA e SEMPRE simulated. Só sinais `valid` viram valor; stale/indisponível/sem dados
 * viram null e entram nos conjuntos stale/unavailable/noData do snapshot (a UI nunca mostra dado velho como atual).
 * O cenário reinicia quando o provedor é selecionado (primeira leitura após uma pausa) e repete em laço.
 * Volume e projeção são um canal ADJACENTE (eventsLine), fora do snapshot de telemetria.
 */
public final class TwinReplayProvider implements VehicleProvider {
    public static final String ID = "twin_replay";
    private static final long RESTART_GAP_MS = 5000;

    private final TwinScenario scenario;
    private final String error;
    private long t0 = -1, lastRead = -1;
    private String events = "";

    public TwinReplayProvider(String resourceName) {
        TwinScenario sc = null;
        String err = null;
        try (InputStream in = TwinReplayProvider.class.getResourceAsStream("/" + resourceName + ".json")) {
            if (in == null) {
                err = "cenário '" + resourceName + "' não encontrado no app";
            } else {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                for (int n; (n = in.read(b)) > 0; ) bo.write(b, 0, n);
                sc = TwinScenario.parse(new String(bo.toByteArray(), StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            err = String.valueOf(e.getMessage());
        }
        scenario = sc;
        error = err;
    }

    public TwinReplayProvider(TwinScenario scenario) {
        this.scenario = scenario;
        this.error = null;
    }

    @Override public String id() { return ID; }

    @Override public String description() {
        return scenario == null ? "Replay (Digital Twin) indisponível: " + error
                : "Replay SIMULADO — " + scenario.description.replaceFirst("^SIMULADO:\\s*", "");
    }

    @Override public Status status() { return scenario != null ? Status.AVAILABLE : Status.UNAVAILABLE; }

    @Override public boolean isSimulated() { return true; }

    /** Linha do canal adjacente + volante do último read (vazia se nada ainda). */
    public synchronized String eventsLine() { return events; }

    @Override
    public synchronized VehicleSnapshot read(long nowMs) {
        if (scenario == null) return null;
        if (t0 < 0 || nowMs - lastRead > RESTART_GAP_MS || nowMs < lastRead) t0 = nowMs;
        lastRead = nowMs;
        long t = Math.floorMod(nowMs - t0, scenario.durationMs + 1);
        TwinScenario.State st = scenario.state(t);
        events = eventsText(scenario, st, t);
        return toSnapshot(st, nowMs);
    }

    static String eventsText(TwinScenario sc, TwinScenario.State st, long t) {
        Map<String, TwinScenario.Adj> a = sc.adjacent(t);
        StringBuilder b = new StringBuilder("Replay ").append(sc.id).append(' ').append(t / 1000).append(" s/").append(sc.durationMs / 1000).append(" s");
        b.append("  ·  volante: ").append(st.steeringKey == null ? "—" : st.steeringKey);
        b.append("  ·  volume: ").append(a.get("media_volume") == null ? "—" : a.get("media_volume").value);
        b.append("  ·  projeção: ").append(a.get("projection") == null ? "—" : a.get("projection").value);
        return b.toString();
    }

    /** Mapeia o estado do twin para o snapshot da Vehicle API (null para tudo que não for `valid`). */
    static VehicleSnapshot toSnapshot(TwinScenario.State st, long nowMs) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.timestampMs = nowMs;
        s.source = TwinScenario.SOURCE;
        s.simulated = true;
        s.speedKmh = f(st, "speed_kmh");
        s.rpm = f(st, "rpm");
        s.coolantTempC = f(st, "coolant_temp_c");
        s.intakeTempC = f(st, "intake_temp_c");
        s.outsideTempC = f(st, "outside_temp_c");
        s.fuelLevelPct = f(st, "fuel_level_pct");
        s.instantConsumptionL100 = f(st, "instant_consumption_l100");
        s.odometerKm = f(st, "odometer_km");
        s.reverse = b(st, "reverse");
        s.accOn = b(st, "acc_on");
        s.doors.frontLeft = b(st, "doors.front_left");
        s.doors.frontRight = b(st, "doors.front_right");
        s.doors.rearLeft = b(st, "doors.rear_left");
        s.doors.rearRight = b(st, "doors.rear_right");
        s.doors.trunk = b(st, "doors.trunk");
        s.doors.hood = b(st, "doors.hood");
        s.lights.headlights = b(st, "lights.headlights");
        s.lights.illumination = b(st, "lights.illumination");
        s.lights.turnLeft = b(st, "lights.turn_left");
        s.lights.turnRight = b(st, "lights.turn_right");
        for (int i = 0; i < VehicleSnapshot.Parking.SECTORS; i++) {
            s.parking.front[i] = level(st, "parking.front_" + (i + 1));
            s.parking.rear[i] = level(st, "parking.rear_" + (i + 1));
        }
        for (Map.Entry<String, Sig> e : st.signals.entrySet()) {
            String k = e.getKey();
            switch (e.getValue().status) {
                case "stale": s.stale.add(k); break;
                case "unavailable": s.unavailable.add(k); break;
                case "no_data": s.noData.add(k); break;
                default: break;
            }
        }
        Alerts.evaluate(s);
        if (!s.stale.isEmpty()) s.alerts.add(new Alert(Alert.Level.WARNING, "STALE", "Dados do veículo desatualizados (sem atualização)"));
        return s;
    }

    private static Float f(TwinScenario.State st, String id) {
        Sig g = st.signals.get(id);
        return g != null && g.valid() && g.num() != null ? Float.valueOf(g.num().floatValue()) : null;
    }

    /** Nível de estacionamento 0..4 só com evidência válida e valor inteiro; senão null (UNKNOWN, nunca "livre"). */
    private static Integer level(TwinScenario.State st, String id) {
        Float v = f(st, id);
        if (v == null || v < 0 || v > VehicleSnapshot.Parking.MAX_LEVEL || v != Math.rint(v)) return null;
        return Integer.valueOf(Math.round(v));
    }

    private static Boolean b(TwinScenario.State st, String id) {
        Sig g = st.signals.get(id);
        return g != null && g.valid() ? g.bool() : null;
    }
}
