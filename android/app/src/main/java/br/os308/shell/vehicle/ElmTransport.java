package br.os308.shell.vehicle;

import java.nio.charset.StandardCharsets;

/**
 * Transporte abstrato para o ELM327. {@link #sendLine} é o ÚNICO método que escreve no transporte e passa SEMPRE
 * pela guarda {@link ObdGuard}; subclasses só implementam E/S crua ({@link #writeRaw}/{@link #readRaw}).
 * Implementações de rede/serial NUNCA devem ser usadas na UI thread.
 */
public abstract class ElmTransport {
    /** true apenas em transportes que não tocam hardware (replay). */
    public abstract boolean isSimulated();

    public abstract String kind();

    public String describe() { return kind(); }

    public abstract void open();

    public abstract void close();

    /** E/S crua: não chamar fora de {@link #sendLine}. */
    protected abstract void writeRaw(byte[] data);

    /** Bloqueia até timeoutMs; devolve array vazio se nada chegou. */
    protected abstract byte[] readRaw(long timeoutMs);

    protected void drain() {}

    /** Diagnóstico ampliado (experimental): desligado por padrão; só o provedor liga, conforme a chave de Ajustes. */
    private volatile boolean extendedDiag;
    public final void setExtendedDiag(boolean on) { extendedDiag = on; }
    public final boolean isExtendedDiag() { return extendedDiag; }

    /** Protocolo fixo experimental (ATSP1..ATSP9): desligado por padrão; só o provedor liga (chave "obd_fixed_proto" + confiança). */
    private volatile boolean fixedProto;
    public final void setFixedProto(boolean on) { fixedProto = on; }
    public final boolean isFixedProto() { return fixedProto; }

    public final String sendLine(String cmd) {
        String norm = ObdGuard.check(cmd, extendedDiag, fixedProto);
        drain();
        writeRaw((norm + "\r").getBytes(StandardCharsets.US_ASCII));
        return norm;
    }

    public final byte[] read(long timeoutMs) { return readRaw(Math.max(0L, timeoutMs)); }
}
