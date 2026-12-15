package br.os308.shell.projection;

/**
 * Decisão PURA do botão "Android Auto" do dock (Cockpit V2/V3): sempre abre o AA, nunca o mapa.
 * Com sessão viva abre a projeção em tela cheia (a guarda de ré/suspensão fica em {@code MainActivity.setAaMode}); sem sessão
 * mostra a tela Auto (estado "aguardando celular"). Sem android.*.
 */
public final class AaDockClick {
    public enum Action { OPEN_PROJECTION_FULL, SHOW_AUTO_SCREEN }

    private AaDockClick() { }

    public static Action decide(boolean sessionLive) {
        return sessionLive ? Action.OPEN_PROJECTION_FULL : Action.SHOW_AUTO_SCREEN;
    }
}
