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
    private final MonoClock clock;
    private Status[] cur = unknown();
    /** Instante MONOTÔNICO do último quadro válido que sustenta {@link #cur}; {@link SignalBank#NEVER} = sem evidência. */
    private long validAtElapsed = SignalBank.NEVER;
    private int accepted;
    private int rejected;
    private long lastAtMs;
    private int doorRefused, carRefused, doorUid, carUid, doorExpected, carExpected;

    public NwdDoorState() { this(MonoClock.SYSTEM); }

    public NwdDoorState(MonoClock clock) { this.clock = clock == null ? MonoClock.SYSTEM : clock; }

    private static Status[] unknown() {
        Status[] s = new Status[VehicleBodyState.N_OPEN];
        java.util.Arrays.fill(s, Status.UNKNOWN);
        return s;
    }

    /** Aplica um quadro (já autenticado pelo chamador). Devolve true se tinha a forma exata de quadro de portas. */
    public synchronized boolean onFrame(byte[] frame, long nowMs) {
        boolean ok = NwdDoorDecode.isDoorFrame(frame);
        cur = NwdDoorDecode.decode(frame);                   // inválido => tudo UNKNOWN
        if (ok) { accepted++; lastAtMs = nowMs; validAtElapsed = clock.nowMs(); } else { rejected++; validAtElapsed = SignalBank.NEVER; }
        return ok;
    }

    public synchronized Status status(Opening o) { return cur[o.ordinal()]; }

    /** Algum estado conhecido (qualquer abertura OPEN/CLOSED)? */
    public synchronized boolean anyKnown() {
        for (Status s : cur) if (s != Status.UNKNOWN) return true;
        return false;
    }

    /** Descarta tudo (nova sessão): volta a UNKNOWN e zera contadores (inclusive os de uid recusado). */
    public synchronized void clear() {
        cur = unknown();
        validAtElapsed = SignalBank.NEVER;
        accepted = 0;
        rejected = 0;
        lastAtMs = 0;
        doorRefused = 0;
        carRefused = 0;
        doorUid = 0;
        carUid = 0;
        doorExpected = 0;
        carExpected = 0;
    }

    /**
     * Serviço caiu / vínculo perdido: as aberturas voltam a UNKNOWN (mudanças durante a queda foram perdidas), mas os
     * contadores de diagnóstico (inclusive uid recusado) são preservados para o Diagnóstico.
     */
    public synchronized void clearStates() {
        cur = unknown();
        validAtElapsed = SignalBank.NEVER;
    }

    /**
     * Idade (ms, relógio MONOTÔNICO) do quadro que sustenta o estado atual; -1 sem evidência. Como o quadro só chega na
     * mudança, a idade é "há quanto tempo o estado mudou/foi informado" e NÃO é prazo de validade: o estado vale enquanto a
     * ligação com o serviço estiver viva (zera em {@link #clearStates()}).
     */
    public synchronized long ageMs() {
        return validAtElapsed == SignalBank.NEVER ? -1 : Math.max(0, clock.nowMs() - validAtElapsed);
    }

    /**
     * Uma chamada foi recusada por uid. Só um contador e o último uid por canal (sem mapa por uid: um app hostil não
     * faz isto crescer). {@code doorChannel}: callback de portas; senão, callback do CarInfo.
     */
    public synchronized void onUidRefused(boolean doorChannel, int uid, int expected) {
        if (doorChannel) {
            doorRefused++;
            doorUid = uid;
            doorExpected = expected;
        } else {
            carRefused++;
            carUid = uid;
            carExpected = expected;
        }
    }

    public synchronized int accepted() { return accepted; }

    public synchronized int rejected() { return rejected; }

    /** Chamadas recusadas por uid no callback de portas. */
    public synchronized int uidRefusedDoors() { return doorRefused; }

    /** Chamadas recusadas por uid no callback do CarInfo. */
    public synchronized int uidRefusedCarInfo() { return carRefused; }

    /** Texto de uid recusado ("" se nenhuma): "3 quadros recusados (uid 10037 ≠ esperado 1000)". Só números. */
    public synchronized String refusedText() {
        StringBuilder b = new StringBuilder();
        if (doorRefused > 0) b.append(refused("portas", doorRefused, doorUid, doorExpected));
        if (carRefused > 0) {
            if (b.length() > 0) b.append("; ");
            b.append(refused("CarInfo", carRefused, carUid, carExpected));
        }
        return b.toString();
    }

    private static String refused(String channel, int n, int uid, int expected) {
        return channel + ": " + n + (n == 1 ? " quadro recusado" : " quadros recusados") + " (uid " + uid + " ≠ esperado "
                + expected + ")";
    }

    public synchronized String describe(long nowMs) {
        String when = accepted == 0 ? "nenhum quadro" : "último há " + Math.max(0, (nowMs - lastAtMs) / 1000) + " s";
        String s = "portas (DoorInfo, só na mudança): " + NwdDoorDecode.describe(cur) + " · quadros " + accepted
                + " · rejeitados " + rejected + " · " + when;
        String r = refusedText();
        return r.isEmpty() ? s : s + " · " + r;
    }
}
