package br.os308.shell.vehicle;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import br.os308.shell.vehicle.TwinScenario.Sig;

/**
 * Fonte de simulação MANUAL para o painel debug/eval (nunca em produção/launcher normal): permite abrir/fechar
 * portas, tampa/capô, faróis/setas, velocidade, RPM, ré, sensores por setor, perda de comunicação, stale e reset.
 * Entra na MESMA API de produção ({@link VehicleProvider} -> {@link VehicleSnapshot}) pelo mesmo mapeamento do
 * replay do Digital Twin ({@link TwinReplayProvider#toSnapshot}); nada é escrito em carro/MCU e nenhum hardware é acionado.
 *
 * Regras: SEMPRE {@code simulated = true} (a UI deve exibir o rótulo SIMULADO, inclusive em popup/capturas).
 * Estado inicial e {@link #reset()} = nenhum sinal conhecido (no_data => UNKNOWN); abertura nunca vira OPEN/CLOSED sem
 * um setter explícito. {@code null} num setter = "fonte declarou sem valor" (indisponível). Valor fora da faixa do
 * catálogo (NaN, infinito, velocidade/RPM/nível fora de faixa) é REJEITADO (retorna false) e o sinal vira indisponível;
 * nunca é limitado (clamp) nem inventado. O relógio nunca é lido aqui: o tempo vem de {@link #read(long)}.
 * Thread-safe (painel na UI, leitura a 1 Hz).
 */
public final class ManualSimSource implements VehicleProvider {
    public static final String ID = "manual_sim";
    public static final double MAX_SPEED_KMH = 250, MAX_RPM = 7000;   // faixas do catálogo do twin (toolkit/twin.py)

    public enum Door {
        FRONT_LEFT("doors.front_left"), FRONT_RIGHT("doors.front_right"), REAR_LEFT("doors.rear_left"), REAR_RIGHT("doors.rear_right");

        public final String signalId;

        Door(String id) { this.signalId = id; }
    }

    /** Setores 1..4 da esquerda para a direita (mesma convenção de VehicleSnapshot.Parking e dos cenários). */
    public enum Sector {
        FRONT_1("parking.front_1"), FRONT_2("parking.front_2"), FRONT_3("parking.front_3"), FRONT_4("parking.front_4"),
        REAR_1("parking.rear_1"), REAR_2("parking.rear_2"), REAR_3("parking.rear_3"), REAR_4("parking.rear_4");

        public final String signalId;

        Sector(String id) { this.signalId = id; }
    }

    private static final String[] IDS = {"speed_kmh", "rpm", "reverse", "acc_on",
            "doors.front_left", "doors.front_right", "doors.rear_left", "doors.rear_right", "doors.trunk", "doors.hood",
            "lights.headlights", "lights.turn_left", "lights.turn_right",
            "parking.front_1", "parking.front_2", "parking.front_3", "parking.front_4",
            "parking.rear_1", "parking.rear_2", "parking.rear_3", "parking.rear_4"};
    private static final Map<String, String> UNITS = new HashMap<>();

    static {
        UNITS.put("speed_kmh", "km/h");
        UNITS.put("rpm", "rpm");
        for (Sector s : Sector.values()) UNITS.put(s.signalId, "level");
    }

    private final Map<String, Object> values = new HashMap<>();      // Double | Boolean (ausente = no_data)
    private final Set<String> unavailable = new HashSet<>();
    private final Set<String> staleIds = new HashSet<>();
    private boolean allStale, commLoss;

    public ManualSimSource() {}

    @Override public String id() { return ID; }

    @Override public String description() { return "Simulação MANUAL (painel debug/eval) — SIMULADO"; }

    @Override public Status status() { return Status.AVAILABLE; }

    @Override public boolean isSimulated() { return true; }

    // ---- portas e aberturas (true = aberta, false = fechada, null = UNKNOWN/indisponível) ----
    public synchronized boolean setDoor(Door d, Boolean open) { return putBool(d.signalId, open); }

    /** As 4 portas laterais (não inclui tampa nem capô). */
    public synchronized void setAllDoors(Boolean open) { for (Door d : Door.values()) putBool(d.signalId, open); }

    /** Portas + tampa traseira + capô. */
    public synchronized void setAllOpenings(Boolean open) {
        setAllDoors(open);
        setTailgate(open);
        setHood(open);
    }

    public synchronized boolean setTailgate(Boolean open) { return putBool("doors.trunk", open); }

    public synchronized boolean setHood(Boolean open) { return putBool("doors.hood", open); }

    // ---- luzes ----
    public synchronized boolean setHeadlights(Boolean on) { return putBool("lights.headlights", on); }

    public synchronized boolean setTurnLeft(Boolean on) { return putBool("lights.turn_left", on); }

    public synchronized boolean setTurnRight(Boolean on) { return putBool("lights.turn_right", on); }

    // ---- dinâmica ----
    public synchronized boolean setSpeedKmh(Float v) { return putNum("speed_kmh", v == null ? null : Double.valueOf(v), 0, MAX_SPEED_KMH); }

    public synchronized boolean setRpm(Float v) { return putNum("rpm", v == null ? null : Double.valueOf(v), 0, MAX_RPM); }

    public synchronized boolean setReverse(Boolean on) { return putBool("reverse", on); }

    public synchronized boolean setAccOn(Boolean on) { return putBool("acc_on", on); }

    // ---- sensores de estacionamento: nível inteiro 0..4 (sem metros); null = indisponível ----
    public synchronized boolean setParking(Sector s, Integer level) {
        return putNum(s.signalId, level == null ? null : Double.valueOf(level), 0, VehicleSnapshot.Parking.MAX_LEVEL);
    }

    public synchronized void setAllParking(Integer level) { for (Sector s : Sector.values()) setParking(s, level); }

    // ---- falhas de comunicação ----
    /** true: a fonte inteira fica muda (read devolve o snapshot honesto de "sem dados"). */
    public synchronized void setCommLoss(boolean loss) { commLoss = loss; }

    /** true: TODOS os sinais com valor passam a stale (valor retido porém marcado, nunca exibido como atual). */
    public synchronized void setStale(boolean stale) { allStale = stale; }

    /** Stale por sinal (ids do twin, ex.: "doors.front_left", "speed_kmh"); id desconhecido é ignorado (retorna false). */
    public synchronized boolean setSignalStale(String signalId, boolean stale) {
        if (!known(signalId)) return false;
        if (stale) staleIds.add(signalId); else staleIds.remove(signalId);
        return true;
    }

    public synchronized boolean isCommLoss() { return commLoss; }

    public synchronized boolean isStale() { return allStale; }

    /** Nenhum sinal conhecido: tudo no_data (=> UNKNOWN), sem stale nem perda de comunicação. */
    public synchronized void reset() {
        values.clear();
        unavailable.clear();
        staleIds.clear();
        allStale = false;
        commLoss = false;
    }

    /** Conveniência do painel: motor/ACC ligado parado, tudo fechado, luzes apagadas, ré off, sensores em 0 (tudo SIMULADO). */
    public synchronized void baseline() {
        reset();
        setAccOn(true);
        setSpeedKmh(0f);
        setRpm(0f);
        setReverse(false);
        setAllOpenings(false);
        setHeadlights(false);
        setTurnLeft(false);
        setTurnRight(false);
        setAllParking(0);
    }

    @Override
    public synchronized VehicleSnapshot read(long nowMs) {
        if (commLoss) return VehicleSnapshot.noData(ID, true, nowMs);
        TwinScenario.State st = new TwinScenario.State(nowMs);
        for (String id : IDS) {
            String unit = UNITS.containsKey(id) ? UNITS.get(id) : "";
            Object v = values.get(id);
            if (unavailable.contains(id)) st.signals.put(id, new Sig("unavailable", null, unit, ID, "good", 0));
            else if (v == null) st.signals.put(id, new Sig("no_data", null, unit, null, null, -1));
            else if (allStale || staleIds.contains(id)) st.signals.put(id, new Sig("stale", v, unit, ID, "good", Long.MAX_VALUE));
            else st.signals.put(id, new Sig("valid", v, unit, ID, "good", 0));
        }
        VehicleSnapshot s = TwinReplayProvider.toSnapshot(st, nowMs);
        s.source = ID;
        s.simulated = true;
        return s;
    }

    // ---- internos ----
    private static boolean known(String id) {
        for (String k : IDS) if (k.equals(id)) return true;
        return false;
    }

    private boolean putBool(String id, Boolean v) {
        if (v == null) {
            values.remove(id);
            unavailable.add(id);
        } else {
            unavailable.remove(id);
            values.put(id, v);
        }
        return true;
    }

    private boolean putNum(String id, Double v, double min, double max) {
        if (v == null) {
            values.remove(id);
            unavailable.add(id);
            return true;
        }
        boolean ok = !v.isNaN() && !v.isInfinite() && v >= min && v <= max;
        if (!ok) {                       // rejeita: nunca limita nem inventa; o sinal fica indisponível
            values.remove(id);
            unavailable.add(id);
            return false;
        }
        unavailable.remove(id);
        values.put(id, v);
        return true;
    }

    /** Estado atual como mapa legível (útil ao painel/diagnóstico): id -> "valid|stale|unavailable|no_data". */
    public synchronized Map<String, String> statuses() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String id : IDS) {
            m.put(id, unavailable.contains(id) ? "unavailable" : !values.containsKey(id) ? "no_data"
                    : (allStale || staleIds.contains(id)) ? "stale" : "valid");
        }
        return m;
    }
}
