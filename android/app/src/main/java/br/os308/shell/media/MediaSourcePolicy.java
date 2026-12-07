package br.os308.shell.media;

/**
 * Política PURA de "fonte ativa" para comandos com destino {@link MediaCommand.Target#ACTIVE} (MEDIA-01).
 * Precedência (decisão de projeto, não da NWD): chamada &gt; sessão local tocando &gt; AA tocando (e não suspenso, e a NWD não em rádio)
 * &gt; rádio (fonte 4) &gt; Bluetooth TOCANDO &gt; sessão local pausada &gt; Bluetooth apenas conectado &gt; tecla do sistema.
 *
 * <p>Regras: Bluetooth conectado e inativo NÃO é fonte tocando: só o cartão genérico (que mostra os controles do BT) o retoma;
 * o volante nunca o acorda. Com chamada o volante não faz nada (telefone e volume seguem nativos), só o cartão abre o telefone.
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
        boolean card = origin != MediaCommand.Origin.STEERING;
        if (call != null && call != NwdMediaDecode.Call.NONE) return card ? MediaCommand.Target.PHONE : null;
        if (sessionPresent && sessionPlaying) return MediaCommand.Target.SESSION;
        if (aaPlaying && !radioSource) return MediaCommand.Target.AA;
        if (radioSource) return MediaCommand.Target.RADIO;
        if (a2dp == NwdMediaDecode.A2dp.PLAYING) return MediaCommand.Target.BLUETOOTH;
        if (sessionPresent) return MediaCommand.Target.SESSION;
        if (a2dp == NwdMediaDecode.A2dp.CONNECTED) return card ? MediaCommand.Target.BLUETOOTH : null;
        return origin == MediaCommand.Origin.CARD_GENERIC ? MediaCommand.Target.SYSTEM_KEY : null;
    }
}
