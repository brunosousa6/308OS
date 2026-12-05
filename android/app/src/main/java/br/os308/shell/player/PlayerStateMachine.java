package br.os308.shell.player;

/**
 * Máquina de estados do player local (pura): fase da faixa + motor em uso + situação do DSP. Só a main thread a usa.
 * Transições inválidas são ignoradas (devolvem false), então callbacks atrasados de um motor já descartado não
 * corrompem o estado. O DSP só conta como ATIVO com motor DSP e faixa pronta; no fallback (MediaPlayer) a UI deve
 * mostrar a nota {@link #dspNote()} e nunca "DSP ativo".
 */
public final class PlayerStateMachine {
    public enum Phase { IDLE, PREPARING, PAUSED, PLAYING, ENDED, FAILED }

    public enum Engine { NONE, DSP, FALLBACK }

    private Phase phase = Phase.IDLE;
    private Engine engine = Engine.NONE;
    private String note;

    public Phase phase() { return phase; }

    public Engine engine() { return engine; }

    /** Nota de DSP indisponível (null quando o DSP está em uso ou nada toca). */
    public String dspNote() { return note; }

    public boolean prepared() { return phase == Phase.PAUSED || phase == Phase.PLAYING; }

    public boolean playing() { return phase == Phase.PLAYING; }

    /** DSP efetivamente no caminho do áudio: motor DSP e faixa pronta. */
    public boolean dspActive() { return engine == Engine.DSP && prepared(); }

    /** Nova faixa pedida. {@code tryDsp=false}: DSP desligado de propósito (vai direto ao MediaPlayer). */
    public void begin(boolean tryDsp) {
        phase = Phase.PREPARING;
        engine = tryDsp ? Engine.DSP : Engine.FALLBACK;
        note = tryDsp ? null : "DSP desligado: faixa tocada pelo MediaPlayer, sem DSP";
    }

    /** O motor DSP não serviu para esta faixa: segue no MediaPlayer, sem DSP. */
    public boolean onDspFallback(String reason) {
        if (phase != Phase.PREPARING || engine != Engine.DSP) return false;
        engine = Engine.FALLBACK;
        note = "DSP indisponível para esta faixa" + (reason == null || reason.isEmpty() ? "" : " (" + reason + ")");
        return true;
    }

    /** Pronto para tocar (começa pausado; quem decide é a prioridade/foco). */
    public boolean onPrepared() {
        if (phase != Phase.PREPARING) return false;
        phase = Phase.PAUSED;
        return true;
    }

    public boolean play() {
        if (phase != Phase.PAUSED) return phase == Phase.PLAYING;
        phase = Phase.PLAYING;
        return true;
    }

    public boolean pause() {
        if (phase != Phase.PLAYING) return phase == Phase.PAUSED;
        phase = Phase.PAUSED;
        return true;
    }

    /** O DSP caiu para o MediaPlayer no meio da faixa (formato mudou, erro do codec): volta a PREPARING. */
    public boolean onMidTrackFallback(String reason) {
        if (!prepared() || engine != Engine.DSP) return false;
        phase = Phase.PREPARING;
        return onDspFallback(reason);
    }

    public boolean onEnded() {
        if (!prepared()) return false;
        phase = Phase.ENDED;
        return true;
    }

    public void onFailed() { phase = Phase.FAILED; }

    public void stop() {
        phase = Phase.IDLE;
        engine = Engine.NONE;
        note = null;
    }
}
