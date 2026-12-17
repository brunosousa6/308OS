package br.os308.shell.audio;

/** Seleciona a fonte e mantém a transição de referência separada da curva de velocidade. */
public final class SmartAudioCoordinator {
    public enum Source { AA, FM, BT_NATIVE, LOCAL, NONE }

    private final NwdMasterVolumeSink sink;
    private Source source = Source.NONE;
    private boolean returning;
    private boolean routeSafe;
    private boolean resuming;

    public SmartAudioCoordinator(NwdMasterVolumeSink sink) {
        this.sink = sink;
        resuming = sink.currentOffset() > 0;
    }

    public Source source() { return source; }

    public static Source selectSource(boolean radio, boolean androidSource, boolean nativeBt,
                                      boolean aaPlaying, boolean aaLive, boolean localPlaying) {
        if (radio) return Source.FM;
        if (androidSource && aaLive && aaPlaying) return Source.AA;
        if (androidSource && localPlaying) return Source.LOCAL;
        if (nativeBt) return Source.BT_NATIVE;
        return androidSource && aaLive ? Source.AA : Source.NONE;
    }

    /** Retorna se a curva existente deve esquecer o offset lógico antes de calcular o próximo. */
    public boolean sample(long now, Source next, boolean manual, boolean safe, boolean speedFresh) {
        routeSafe = safe;
        boolean changed = source != next;
        if (resuming) {
            changed = false; // a primeira fonte da Activity nova continua o offset do processo
            resuming = false;
        }
        source = next;
        boolean rebased = sink.observe(now, manual);
        boolean reset = changed || rebased || !safe || !speedFresh || source == Source.NONE;
        if (reset) {
            returning = true;
            sink.applyOffset(0);
        } else if (returning && sink.atReference()) {
            returning = false;
        }
        return reset;
    }

    /**
     * A curva legada limita a elegibilidade a AA/LOCAL. Com volume mestre, todas as fontes
     * conhecidas compartilham a mesma curva e ainda mantêm sua identidade em {@link #source()}.
     */
    public SmartVolumeCoordinator.Source sourceForPolicy() {
        if (returning || source == Source.NONE) return SmartVolumeCoordinator.Source.UNKNOWN;
        return source == Source.LOCAL ? SmartVolumeCoordinator.Source.LOCAL : SmartVolumeCoordinator.Source.AA;
    }

    public void advance(long now, boolean enabled) { sink.advance(now, enabled, routeSafe); }
}
