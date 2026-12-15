package br.os308.shell.audio;

import br.os308.shell.screens.audio.SourceStatus;

/**
 * Rota de áudio corrente vista pelo 308 Audio (pura, imutável): fonte, se o DSP do app está no caminho e a cadeia
 * "Origem → Efeito → PT2313 → RCA/Taramps" mostrada no rodapé. Uma única política por fonte: este objeto só descreve,
 * quem aplica continua sendo o coordenador existente (NativeAudioBootCoordinator / AudioEngine).
 */
public final class AudioRouteState {
    public final AudioCapability.Route route;
    /** null = desconhecido (sem telemetria): nunca mostrado como "ativo". */
    public final Boolean dspInPath;
    public final boolean callActive;
    public final boolean reverseActive;

    public AudioRouteState(AudioCapability.Route route, Boolean dspInPath, boolean callActive, boolean reverseActive) {
        this.route = route;
        this.dspInPath = route == AudioCapability.Route.PHONE_SCO || route == AudioCapability.Route.FM
                || route == AudioCapability.Route.BT_A2DP ? Boolean.FALSE : dspInPath;
        this.callActive = callActive;
        this.reverseActive = reverseActive;
    }

    /** Mapeia a fonte da tela de DSP existente (sem chamada → rota de mídia). */
    public static AudioCapability.Route routeOf(SourceStatus.Source s) {
        if (s == null) return null;
        switch (s) {
            case LOCAL_PLAYER: return AudioCapability.Route.LOCAL_PLAYER;
            case ANDROID_AUTO: return AudioCapability.Route.ANDROID_AUTO_MEDIA;
            case BLUETOOTH: return AudioCapability.Route.BT_A2DP;
            case RADIO: return AudioCapability.Route.FM;
            default: return null;
        }
    }

    /** Cadeia do rodapé. */
    public String chain() {
        String origin = route == null ? "?" : route.name();
        String effect = Boolean.TRUE.equals(dspInPath) ? "DSP 308" : dspInPath == null ? "DSP ?" : "sem DSP";
        return origin + " → " + effect + " → PT2313 → RCA/Taramps";
    }

    /** Um controle pode ser alterado agora (capacidade oferecida, sem chamada nem ré, DSP só com caminho provado). */
    public boolean canChange(AudioCapability caps, AudioCapability.Control c) {
        if (route == null || callActive || reverseActive || caps == null) return false;
        if (!caps.offered(route, c)) return false;
        return c.nativeControl || Boolean.TRUE.equals(dspInPath);
    }
}
