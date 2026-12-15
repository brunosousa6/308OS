package br.os308.shell.media;

/**
 * Decisão PURA do que o cartão do Android Auto da Home mostra: o próprio AA (padrão) ou o controle da fonte de som em execução
 * (rádio NWD, Bluetooth A2DP, player/sessão local). Sem android.*, testável em JVM.
 *
 * <p>Precedência igual à de {@link MediaSourcePolicy#resolve} (decisão de projeto): sessão local tocando &gt; AA tocando (e a NWD fora do
 * rádio) &gt; rádio (fonte 4) &gt; Bluetooth TOCANDO. Só fonte EM EXECUÇÃO vira controle no cartão; fonte desconhecida, chamada
 * (o telefone não é controlado aqui) ou nada tocando = {@link Mode#AA} (fail-safe, comportamento de sempre).
 *
 * <p>Pausa não devolve o cartão ao AA: se a última fonte mostrada era o Bluetooth (A2DP ainda conectado) ou a sessão local (ainda presente)
 * e o AA não toca, o cartão fica na fonte para que o usuário possa retomar. Isso termina quando a fonte some, outra começa ou o AA toca.
 */
public final class HomeMediaCardMode {
    private HomeMediaCardMode() { }

    public enum Mode { AA, RADIO, BLUETOOTH, SESSION }

    /** Decisão a partir dos fatos brutos da NWD/sessão. {@code previous} (null = AA) só serve para a regra de pausa. */
    public static Mode decide(NwdMediaDecode.Call call, boolean sessionPlaying, boolean sessionPresent, boolean radioSource,
                              NwdMediaDecode.A2dp a2dp, boolean aaPlaying, Mode previous) {
        if (call != null && call != NwdMediaDecode.Call.NONE) return Mode.AA;
        if (sessionPresent && sessionPlaying) return Mode.SESSION;
        if (aaPlaying && !radioSource) return Mode.AA;
        if (radioSource) return Mode.RADIO;
        if (a2dp == NwdMediaDecode.A2dp.PLAYING) return Mode.BLUETOOTH;
        if (previous == Mode.BLUETOOTH && a2dp == NwdMediaDecode.A2dp.CONNECTED) return Mode.BLUETOOTH;   // pausado: continua retomável
        if (previous == Mode.SESSION && sessionPresent) return Mode.SESSION;
        return Mode.AA;
    }

    /**
     * Mesma decisão a partir do que o {@code MediaHub} publica (pick + tocando + botões de BT). pick nulo/desconhecido = AA.
     * {@code btConnectedIdle}: A2DP conectado e pausado sem sessão (o hub liga {@code btControls} nesse caso).
     */
    public static Mode fromPick(NwdMediaDecode.Pick pick, boolean playing, boolean btConnectedIdle, boolean aaPlaying, Mode previous) {
        if (pick == null) return Mode.AA;
        switch (pick) {
            case CALL: return decide(NwdMediaDecode.Call.ACTIVE, false, false, false, NwdMediaDecode.A2dp.UNKNOWN, aaPlaying, previous);
            case SESSION: return decide(NwdMediaDecode.Call.NONE, playing, true, false, NwdMediaDecode.A2dp.UNKNOWN, aaPlaying, previous);
            case RADIO: return decide(NwdMediaDecode.Call.NONE, false, false, true, NwdMediaDecode.A2dp.UNKNOWN, aaPlaying, previous);
            case BLUETOOTH: return decide(NwdMediaDecode.Call.NONE, false, false, false, NwdMediaDecode.A2dp.PLAYING, aaPlaying, previous);
            default: return decide(NwdMediaDecode.Call.NONE, false, false, false,
                    btConnectedIdle ? NwdMediaDecode.A2dp.CONNECTED : NwdMediaDecode.A2dp.UNKNOWN, aaPlaying, previous);
        }
    }

    /**
     * Comando do botão do cartão para a fonte mostrada, com destino EXPLÍCITO (o roteador nunca o redireciona, nem para o AA).
     * null para {@link Mode#AA} (esse caminho é o de sempre: {@link MediaCommand#aaCard}).
     */
    public static MediaCommand command(Mode mode, MediaCommand.Action action) {
        if (mode == null || action == null) return null;
        switch (mode) {
            case RADIO: return MediaCommand.of(action, MediaCommand.Origin.CARD_RADIO, MediaCommand.Target.RADIO);
            case BLUETOOTH: return MediaCommand.of(action, MediaCommand.Origin.CARD_BT, MediaCommand.Target.BLUETOOTH);
            case SESSION: return MediaCommand.of(action, MediaCommand.Origin.CARD_GENERIC, MediaCommand.Target.SESSION);
            default: return null;
        }
    }

    /** Nome da fonte no cabeçalho do cartão. {@code sessionLabel} = nome do app da sessão (null/vazio = "Player"). */
    public static String sourceName(Mode mode, String sessionLabel) {
        if (mode == null) return "Android Auto";
        switch (mode) {
            case RADIO: return "Rádio NWD";
            case BLUETOOTH: return "Bluetooth";
            case SESSION: return sessionLabel == null || sessionLabel.isEmpty() ? "Player" : sessionLabel;
            default: return "Android Auto";
        }
    }

    /** O play/pausa do rádio não é direto (ADR-008): o botão abre o app de rádio da NWD. */
    public static boolean playIsDirect(Mode mode) { return mode != Mode.RADIO; }

    public static String playDescription(Mode mode) { return playIsDirect(mode) ? "Tocar ou pausar" : "Abrir rádio"; }
}
