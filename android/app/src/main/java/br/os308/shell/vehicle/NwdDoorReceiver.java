package br.os308.shell.vehicle;

/**
 * Recepção PURA dos quadros de porta (onDistributeCanData, tx 1) vindos do Binder-callback do {@link NwdCanBinderLink}.
 * Autentica o chamador pelo uid do pacote da NWD: outro uid lança {@link SecurityException} e NADA chega ao sink
 * (o estado de portas não pode ser forjado por outro app que conheça o Binder). Testável na JVM; o Binder real só lê
 * o byte[] e chama {@link #receive}.
 *
 * O callback é SÍNCRONO (flags 0: bloqueia a thread do CanService): mantenha o sink rápido.
 */
public final class NwdDoorReceiver {
    private final int serviceUid;
    private final NwdCanLink.Sink sink;
    private volatile boolean enabled = true;

    public NwdDoorReceiver(int serviceUid, NwdCanLink.Sink sink) {
        this.serviceUid = serviceUid;
        this.sink = sink;
    }

    /** Após stop(): quadros tardios são ignorados. */
    public void disable() { enabled = false; }

    public boolean enabled() { return enabled; }

    /** @throws SecurityException se {@code callingUid} não for o uid do serviço da NWD. */
    public void authorize(int callingUid) {
        if (callingUid != serviceUid) {
            throw new SecurityException("callback de portas aceita apenas o uid do serviço NWD");
        }
    }

    /** @throws SecurityException se {@code callingUid} não for o uid do serviço da NWD (nada é entregue). */
    public void receive(int callingUid, byte[] frame, long nowMs) {
        authorize(callingUid);
        if (enabled && sink != null) sink.onDoorFrame(frame, nowMs);
    }
}
