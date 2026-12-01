package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Plano de consulta dos PIDs EXTRAS (os do conjunto básico continuam todos a cada ciclo, como na paridade com o
 * toolkit Python). Extras só entram se o carro os declarar suportados (0100/0120/0140): os "rápidos" (MAP, avanço,
 * correções de combustível) a cada ciclo e os "lentos" (status, tempo de motor, distâncias, pressão atmosférica,
 * etanol, óleo) um por ciclo, em rodízio. Puro (testado na JVM).
 */
public final class ObdPollPlan {
    /** Conjunto básico (paridade com toolkit/obd_elm.py POLL_PIDS). */
    public static final int[] CORE = {0x04, 0x05, 0x0C, 0x0D, 0x0F, 0x10, 0x11, 0x2F, 0x42, 0x46};
    public static final int[] FAST = {0x06, 0x07, 0x0B, 0x0E};
    public static final int[] SLOW = {0x01, 0x52, 0x5C, 0x1F, 0x33, 0x21, 0x31};

    private final List<Integer> fast = new ArrayList<>(), slow = new ArrayList<>();
    private int next;

    /** supported null = desconhecido (nenhum extra). */
    public ObdPollPlan(Set<Integer> supported) {
        if (supported == null) return;
        for (int p : FAST) if (supported.contains(p)) fast.add(p);
        for (int p : SLOW) if (supported.contains(p)) slow.add(p);
    }

    public boolean hasExtras() { return !fast.isEmpty() || !slow.isEmpty(); }

    /** Extras deste ciclo: todos os rápidos suportados + 1 lento (rodízio). */
    public List<Integer> extrasForCycle() {
        List<Integer> out = new ArrayList<>(fast);
        if (!slow.isEmpty()) {
            out.add(slow.get(next % slow.size()));
            next = (next + 1) % slow.size();
        }
        return out;
    }

    public static boolean isCore(int pid) {
        for (int p : CORE) if (p == pid) return true;
        return false;
    }
}
