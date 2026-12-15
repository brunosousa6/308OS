package br.os308.shell.media;

/**
 * Política PURA de "fonte ativa" para comandos com destino {@link MediaCommand.Target#ACTIVE} (MEDIA-01).
 * Precedência (decisão de projeto, não da NWD): chamada &gt; sessão local tocando &gt; AA tocando (e não suspenso, e a NWD não em rádio)
 * &gt; rádio (fonte 4) &gt; Bluetooth TOCANDO &gt; sessão local pausada &gt; Bluetooth apenas conectado &gt; tecla do sistema.
 *
 * <p>Regras: Bluetooth conectado e inativo NÃO é fonte tocando: só o cartão genérico (que mostra os controles do BT) o retoma;
 * o volante nunca o acorda. O volante só comanda o Android Auto ({@link #resolveSteering}): nas outras fontes a NWD já age sozinha.
 * Com chamada o volante não faz nada (telefone e volume seguem nativos), só o cartão abre o telefone.
 * A tecla de sistema (que a NWD pode tratar como troca de fonte) só sai do cartão genérico sem nenhuma fonte.
 * Diferença deliberada em relação a {@link NwdMediaDecode#control}: Bluetooth tocando vem antes de sessão local PAUSADA, como em
 * {@link NwdMediaDecode#pick} (o que está sendo ouvido é o que se controla).
 */
public final class MediaSourcePolicy {
    private MediaSourcePolicy() { }

    /** Destino concreto, ou null = ignorar (sem fonte adequada para esta origem). */
    public static MediaCommand.Target resolve(MediaCommand.Origin origin, NwdMediaDecode.Call call, boolean sessionPlaying,
                                              boolean sessionPresent, boolean radioSource, NwdMediaDecode.A2dp a2dp,
                                              boolean aaPlaying) {
        if (origin == MediaCommand.Origin.STEERING) return resolveSteering(null, call, sessionPlaying, radioSource, a2dp, aaPlaying, false);
        if (call != null && call != NwdMediaDecode.Call.NONE) return MediaCommand.Target.PHONE;
        if (sessionPresent && sessionPlaying) return MediaCommand.Target.SESSION;
        if (aaPlaying && !radioSource) return MediaCommand.Target.AA;
        if (radioSource) return MediaCommand.Target.RADIO;
        if (a2dp == NwdMediaDecode.A2dp.PLAYING) return MediaCommand.Target.BLUETOOTH;
        if (sessionPresent) return MediaCommand.Target.SESSION;
        if (a2dp == NwdMediaDecode.A2dp.CONNECTED) return MediaCommand.Target.BLUETOOTH;
        return origin == MediaCommand.Origin.CARD_GENERIC ? MediaCommand.Target.SYSTEM_KEY : null;
    }

    /**
     * Teclas do volante: só o Android Auto, ou null. A NWD executa sozinha as mesmas teclas no Bluetooth, no rádio e nas sessões locais;
     * repetir o comando ali pularia duas faixas. Com A2DP conectado (mesmo sem tocar) próxima/anterior também já vão ao
     * celular pela NWD. Com o AA pausado só play/pausa passa (para retomar).
     *
     * @param aaPaused sessão AA de pé, não suspensa, com mídia carregada e parada
     */
    public static MediaCommand.Target resolveSteering(MediaCommand.Action action, NwdMediaDecode.Call call, boolean sessionPlaying,
                                                      boolean radioSource, NwdMediaDecode.A2dp a2dp, boolean aaPlaying, boolean aaPaused) {
        if (call != null && call != NwdMediaDecode.Call.NONE) return null;
        if (sessionPlaying || radioSource || a2dp == NwdMediaDecode.A2dp.PLAYING) return null;
        // Campo 2026-12-15: com A2DP só CONECTADO a NWD também manda a2dp_Next/a2dp_Last ao celular (AVRCP); reenviar ao AA
        // pulava duas faixas. Play/pausa nesse estado ainda sem evidência: segue indo ao AA.
        if (a2dp == NwdMediaDecode.A2dp.CONNECTED
                && (action == MediaCommand.Action.NEXT || action == MediaCommand.Action.PREVIOUS)) return null;
        if (aaPlaying) return MediaCommand.Target.AA;
        return aaPaused && action == MediaCommand.Action.PLAY_PAUSE ? MediaCommand.Target.AA : null;
    }
}
