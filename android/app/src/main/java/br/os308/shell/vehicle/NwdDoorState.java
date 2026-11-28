package br.os308.shell.vehicle;

import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Status;

/**
 * Último estado de portas por abertura recebido do CanService da NWD (quadro DoorInfo, ver {@link NwdDoorDecode}).
 * Puro e thread-safe (escrito em thread de Binder, lido pela VehicleApi).
 *
 * Sem estado inicial: tudo UNKNOWN até o 1º quadro válido (a origem só envia na MUDANÇA e não há snapshot ao registrar:
 * NWD_REVERSE_ENGINEERING.md §12.3). Um quadro inválido volta tudo a UNKNOWN (não se mantém "fechado" por inércia).
 * Sem prazo de "desatualizado": vale até o próximo evento, {@link #clear()} (ativar/desativar, serviço caiu).
 */
public final class NwdDoorState {
    private Status[] cur = unknown();
    private int accepted;
    private int rejected;
    private long lastAtMs;

    private static Status[] unknown() {
        Status[] s = new Status[VehicleBodyState.N_OPEN];
        java.util.Arrays.fill(s, Status.UNKNOWN);
        return s;
    }

    /** Aplica um quadro (já autenticado pelo chamador). Devolve true se tinha a forma exata de quadro de portas. */
    public synchronized boolean onFrame(byte[] frame, long nowMs) {
        boolean ok = NwdDoorDecode.isDoorFrame(frame);
        cur = NwdDoorDecode.decode(frame);                   // inválido => tudo UNKNOWN
        if (ok) { accepted++; lastAtMs = nowMs; } else rejected++;
        return ok;
    }

    public synchronized Status status(Opening o) { return cur[o.ordinal()]; }

    /** Algum estado conhecido (qualquer abertura OPEN/CLOSED)? */
    public synchronized boolean anyKnown() {
        for (Status s : cur) if (s != Status.UNKNOWN) return true;
        return false;
    }

    /** Descarta tudo (nova sessão, serviço caiu): volta a UNKNOWN e zera contadores. */
    public synchronized void clear() {
        cur = unknown();
        accepted = 0;
        rejected = 0;
        lastAtMs = 0;
    }

    public synchronized int accepted() { return accepted; }

    public synchronized int rejected() { return rejected; }

    public synchronized String describe(long nowMs) {
        String when = accepted == 0 ? "nenhum quadro" : "último há " + Math.max(0, (nowMs - lastAtMs) / 1000) + " s";
        return "portas (DoorInfo, só na mudança): " + NwdDoorDecode.describe(cur) + " · quadros " + accepted
                + " · rejeitados " + rejected + " · " + when;
    }
}
