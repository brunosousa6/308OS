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

    /** Tempo adaptativo ATAT1 (experimental, R3): desligado por padrão; só o provedor liga (chave "obd_adaptive_timing_trial"). */
    private volatile boolean adaptiveTimingTrial;
    public final void setAdaptiveTimingTrial(boolean on) { adaptiveTimingTrial = on; }
    public final boolean isAdaptiveTimingTrial() { return adaptiveTimingTrial; }

    /** Espera curta do adaptador ({@link ObdFastTiming}): desligada por padrão; só o provedor liga (chave "obd_fast_timing"). */
    private volatile boolean fastTiming;
    public final void setFastTiming(boolean on) { fastTiming = on; }
    public final boolean isFastTiming() { return fastTiming; }

    /** Leitura do ABS ({@link AbsProbe}, ADR-029): ligada só durante a leitura pedida, com o carro parado. */
    private volatile boolean absProbe;
    final void setAbsProbe(boolean on) { absProbe = on; }

    /** Guarda única de tudo que sai: lista fechada da {@link ObdGuard}, mais {@link ObdFastTiming#FAST_CMD} com a chave ligada. */
    final String checked(String cmd) {
        if (fastTiming && ObdFastTiming.FAST_CMD.equals(cmd)) return cmd;
        if (absProbe && AbsProbe.COMMANDS.contains(cmd)) return cmd;
        return ObdGuard.check(cmd, extendedDiag, fixedProto, adaptiveTimingTrial);
    }

    public final String sendLine(String cmd) {
        String norm = checked(cmd);
        drain();
        writeRaw((norm + "\r").getBytes(StandardCharsets.US_ASCII));
        return norm;
    }

    public final byte[] read(long timeoutMs) { return readRaw(Math.max(0L, timeoutMs)); }
}
