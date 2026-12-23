package br.os308.shell.kit;

import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Ponto ÚNICO em que o kit entra no app: escreve por cima do snapshot do CAN, e só os sinais que o Bruno ligou no {@link KitGate}.
 * Com o kit fora do ar, desligado ou em sombra, o snapshot sai exatamente como entrou. Chamar logo depois de
 * {@code nwdCan.read(...)}, antes de BoardFeed e das telas. O snapshot tem de ser o recém-montado, nunca um já entregue.
 */
public final class KitOverlay {
    public static final String ORIGIN = "Kit (CAN do carro)";

    private KitOverlay() { }

    /** @return quantos sinais foram sobrepostos */
    public static int apply(VehicleSnapshot s, KitGate gate, KitStore store, long monoMs) {
        if (s == null || s.simulated) return 0;
        int n = 0;
        for (KitSignal k : KitSignal.values()) {
            Double v = gate.value(k, monoMs);
            if (v == null || !put(s, k, v)) continue;
            n++;
            long age = store.read(k, monoMs).ageMs;
            if (k == KitSignal.KMH) s.carSignals.put(k.target, new VehicleSnapshot.Signal(k.target, v.floatValue(), monoMs - age, monoMs - age, age,
                    k.ttlMs(), ORIGIN, "ok", SignalBank.State.LIVE));
            clear(s, k.target);
            s.evidence.put(k.target, new VehicleSnapshot.Evidence(ORIGIN, age, false));
        }
        return n + parking(s, gate, monoMs);
    }

    private static void clear(VehicleSnapshot s, String id) {
        s.stale.remove(id);
        s.unavailable.remove(id);
        s.noData.remove(id);
        s.noData.remove(VehicleSnapshot.ALL_SIGNALS);
    }

    private static boolean put(VehicleSnapshot s, KitSignal k, double d) {
        Float f = (float) d;
        Boolean on = d != 0;
        switch (k) {
            case KMH: s.speedKmh = f; return true;
            case RPM: s.rpm = f; return true;
            case RE: s.reverse = on; return true;
            case TANQUE_PCT: s.fuelLevelPct = f; return true;
            case AUTONOMIA: s.rangeKm = f; return true;
            case ODOMETRO: s.odometerKm = f; return true;
            case EXTERNA: s.outsideTempC = f; return true;
            case AGUA: s.coolantTempC = f; return true;
            case INST: s.instantConsumptionL100 = f; return true;
            case BATERIA: s.batteryV = f; return true;
            case AR: s.intakeTempC = f; return true;
            case PORTA_DE: s.doors.frontLeft = on; return true;
            case PORTA_DD: s.doors.frontRight = on; return true;
            case PORTA_TE: s.doors.rearLeft = on; return true;
            case PORTA_TD: s.doors.rearRight = on; return true;
            case MALA: s.doors.trunk = on; return true;
            default: return false;      // sem campo no snapshot: a tela do kit lê direto do KitStore
        }
    }

    private static int parking(VehicleSnapshot s, KitGate gate, long monoMs) {
        KitSignal[] re = {KitSignal.RE_1, KitSignal.RE_2, KitSignal.RE_3, KitSignal.RE_4};
        int n = 0;
        for (int i = 0; i < re.length; i++) {
            Integer level = ParkingRange.level(gate.value(re[i], monoMs), s.reverse);
            if (level == null) continue;
            s.parking.rear[i] = level;
            clear(s, "parking.rear_" + (i + 1));
            n++;
        }
        return n;
    }
}
