package br.os308.shell.vehicle.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Transporte PADRÃO: nunca toca Binder, UART nem NWD. Valida o payload com {@link NwdQueryGuard}, aplica a mesma reescrita de
 * checksum da NWD e só registra o quadro que SAIRIA na UART. Tudo que passa por aqui é SIMULADO.
 */
public final class SimulatorTransport extends CommandTransport {
    private final List<String> wire = Collections.synchronizedList(new ArrayList<String>());

    @Override Kind kind() { return Kind.SIMULATOR; }

    @Override boolean connected() { return true; }

    @Override void arm(boolean on) { /* sempre pronto: não há efeito externo */ }

    @Override SendResult send(RaiseTripQuery q) {
        byte[] payload = RaiseTripQueryFrames.binderPayload(q);
        NwdQueryGuard.Verdict v = NwdQueryGuard.check(NwdQueryGuard.TX_WRITE_CHECKSUM_DATA, payload);
        if (!v.allowed) return new SendResult(false, "guarda recusou: " + v.reason);
        wire.add(RaiseTripQueryFrames.hex(RaiseTripQueryFrames.nwdRewrite(payload)));
        return new SendResult(true, "SIMULADO");
    }

    /** Quadros (hex) que sairiam na UART, em ordem. */
    public List<String> wireLog() {
        synchronized (wire) { return new ArrayList<>(wire); }
    }
}
