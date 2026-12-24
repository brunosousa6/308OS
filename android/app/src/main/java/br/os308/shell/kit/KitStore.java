package br.os308.shell.kit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Último estado de cada módulo do kit. Relógio monotônico, nunca a hora civil. Thread-safe. Regras:
 * só entra módulo que o Bruno autorizou ({@link #allow}); pacote repetido ou atrasado é recusado; módulo que religou limpa o
 * que era dele; valor vencido sai como "sem dado", nunca como zero; simulado e real não se misturam.
 */
public final class KitStore {
    public enum Result { ACCEPTED, MALFORMED, NOT_ALLOWED, OUT_OF_ORDER, SIM_REFUSED }

    /** Módulo calado há mais que isto = fora do ar. */
    public static final long OFFLINE_MS = 5000;

    /** Leitura de um sinal. {@code value} null = sem dado; {@code ageMs} -1 = nunca chegou. */
    public static final class Reading {
        public final Double value;
        public final long ageMs;
        public final boolean simulated;
        Reading(Double value, long ageMs, boolean simulated) {
            this.value = value;
            this.ageMs = ageMs;
            this.simulated = simulated;
        }
        public boolean live() { return value != null; }
        /** Sim/não; null = sem dado. */
        public Boolean on() { return value == null ? null : value != 0; }
    }

    public static final class Node {
        public final String node, id;
        public String firmware = "", address = "";
        public long lastAt, packets, lost, unknownKeys, outOfRange, restarts;
        public boolean simulated;
        long boot, seq = -1;
        final Map<String, String> status = new LinkedHashMap<>();
        Node(String node, String id) { this.node = node; this.id = id; }

        Node copy() {
            Node n = new Node(node, id);
            n.firmware = firmware; n.address = address; n.simulated = simulated;
            n.lastAt = lastAt; n.packets = packets; n.lost = lost; n.unknownKeys = unknownKeys; n.outOfRange = outOfRange; n.restarts = restarts;
            n.boot = boot; n.seq = seq;
            n.status.putAll(status);
            return n;
        }
    }

    private static final class Cell {
        final Double value;
        final long at;
        final String from;
        final boolean sim;
        Cell(Double value, long at, String from, boolean sim) { this.value = value; this.at = at; this.from = from; this.sim = sim; }
    }

    private final Map<KitSignal, Cell> cells = new EnumMap<>(KitSignal.class);
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final Map<String, String> allowed = new LinkedHashMap<>();
    /** Aparelhos ouvidos sem autorização, com o autorizado ausente ou calado: módulo -> id (só para a tela oferecer). */
    private final Map<String, String> offers = new LinkedHashMap<>();
    private final Map<String, KitPacket.Tyre> tyres = new LinkedHashMap<>();
    private final Map<String, Long> tyreAt = new LinkedHashMap<>();
    private List<KitPacket.Target> rear = new ArrayList<>(), front = new ArrayList<>();
    private long rearAt = Long.MIN_VALUE, frontAt = Long.MIN_VALUE;
    private final boolean acceptSim;
    private final int[] counts = new int[Result.values().length];

    /** @param acceptSim true só no laboratório (flavor eval ou simulador): no carro, pacote simulado é recusado. */
    public KitStore(boolean acceptSim) { this.acceptSim = acceptSim; }

    /** Autoriza UM aparelho por módulo; id null desautoriza e apaga o que era dele. */
    public synchronized void allow(String node, String id) {
        String old = allowed.get(node);
        if (old != null && !old.equals(id)) forget(node);
        if (id == null) allowed.remove(node); else { allowed.put(node, id); offers.remove(node); }
    }

    public synchronized String allowedId(String node) { return allowed.get(node); }

    public synchronized Map<String, String> offers() { return new LinkedHashMap<>(offers); }

    private void forget(String node) {
        nodes.remove(node);
        java.util.Iterator<Map.Entry<KitSignal, Cell>> it = cells.entrySet().iterator();
        while (it.hasNext()) if (it.next().getValue().from.equals(node)) it.remove();
        if ("can".equals(node)) { tyres.clear(); tyreAt.clear(); }
        if ("radar_t".equals(node)) { rear = new ArrayList<>(); rearAt = Long.MIN_VALUE; }
        if ("radar_f".equals(node)) { front = new ArrayList<>(); frontAt = Long.MIN_VALUE; }
    }

    /** Texto recebido agora. {@code address} = IP de origem, só para mostrar e para o OBD pelo leitor. */
    public Result accept(String text, String address, long nowMs) {
        KitPacket p;
        try { p = KitPacket.parse(text); } catch (RuntimeException bad) { return count(Result.MALFORMED); }
        return accept(p, address, nowMs);
    }

    public synchronized Result accept(KitPacket p, String address, long nowMs) {
        if (p.simulated && !acceptSim) return count(Result.SIM_REFUSED);
        if (!p.id.equals(allowed.get(p.node))) {
            if (!online(p.node, nowMs)) offers.put(p.node, p.id);   // com o autorizado no ar, outro aparelho não é oferecido
            return count(Result.NOT_ALLOWED);
        }
        offers.remove(p.node);
        Node n = nodes.get(p.node);
        if (n == null) { n = new Node(p.node, p.id); n.boot = p.boot; nodes.put(p.node, n); }
        if (p.boot != n.boot) {              // religou: nada do que ele disse antes vale
            long restarts = n.restarts + 1, packets = n.packets, lost = n.lost;
            forget(p.node);
            n = new Node(p.node, p.id);
            n.boot = p.boot;
            n.restarts = restarts;
            n.packets = packets;
            n.lost = lost;
            nodes.put(p.node, n);
        } else if (p.seq <= n.seq) return count(Result.OUT_OF_ORDER);
        if (n.seq >= 0 && p.seq > n.seq + 1) n.lost += p.seq - n.seq - 1;
        n.seq = p.seq;
        n.lastAt = nowMs;
        n.packets++;
        n.address = address == null ? "" : address;
        n.simulated = p.simulated;
        n.unknownKeys += p.unknownKeys;
        n.outOfRange += p.outOfRange;
        if (!p.firmware.isEmpty()) n.firmware = p.firmware;
        n.status.putAll(p.status);
        for (Map.Entry<KitSignal, Double> e : p.values.entrySet()) cells.put(e.getKey(), new Cell(e.getValue(), nowMs, p.node, p.simulated));
        for (KitPacket.Tyre t : p.tyres) { tyres.put(t.id, t); tyreAt.put(t.id, nowMs - t.ageMs); }
        if (p.targets != null) {
            if ("radar_f".equals(p.node)) { front = p.targets; frontAt = nowMs; } else if ("radar_t".equals(p.node)) { rear = p.targets; rearAt = nowMs; }
        }
        return count(Result.ACCEPTED);
    }

    private synchronized Result count(Result r) { counts[r.ordinal()]++; return r; }

    public synchronized int countOf(Result r) { return counts[r.ordinal()]; }

    public synchronized Reading read(KitSignal s, long nowMs) {
        Cell c = cells.get(s);
        if (c == null) return new Reading(null, -1, false);
        long age = Math.max(0, nowMs - c.at);
        return new Reading(age <= s.ttlMs() ? c.value : null, age, c.sim);
    }

    /** Cópia para a tela; null = módulo nunca ouvido nesta sessão. */
    public synchronized Node node(String node) { Node n = nodes.get(node); return n == null ? null : n.copy(); }

    public synchronized boolean online(String node, long nowMs) {
        Node n = nodes.get(node);
        return n != null && nowMs - n.lastAt <= OFFLINE_MS;
    }

    public synchronized String status(String node, String key) {
        Node n = nodes.get(node);
        return n == null ? null : n.status.get(key);
    }

    public synchronized List<KitPacket.Tyre> tyres() { return new ArrayList<>(tyres.values()); }

    /** Instante em que o sensor falou pela última vez; {@link Long#MIN_VALUE} = nunca. */
    public synchronized long tyreAt(String id) { Long t = tyreAt.get(id); return t == null ? Long.MIN_VALUE : t; }

    /** Alvos de trás, ou null se o radar não falou nos últimos {@code maxAgeMs}: ausência nunca é "livre". */
    public synchronized List<KitPacket.Target> rearTargets(long nowMs, long maxAgeMs) {
        return rearAt == Long.MIN_VALUE || nowMs - rearAt > maxAgeMs ? null : rear;
    }

    /** Instante do último pacote do radar de trás; {@link Long#MIN_VALUE} = nunca. */
    public synchronized long rearAt() { return rearAt; }

    public synchronized List<KitPacket.Target> frontTargets(long nowMs, long maxAgeMs) {
        return frontAt == Long.MIN_VALUE || nowMs - frontAt > maxAgeMs ? null : front;
    }
}
