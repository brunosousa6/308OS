package br.os308.shell;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import br.os308.shell.widget.AaHomeCard;
import br.os308.shell.widget.AaTripColumn;

/** Textos puros do cartão da Home e do computador de bordo do AA (0.6.0). */
public class AaHomeCardTextTest {
    @Test public void navegacaoMontaDistanciaAcaoEVia() {
        assertEquals("300 m · Vire à direita · Av. Exemplo", AaHomeCard.navText("Vire à direita", 300, "Av. Exemplo"));
        assertEquals("1.2 km · Siga em frente", AaHomeCard.navText("Siga em frente", 1234, ""));
        assertEquals("Vire à esquerda", AaHomeCard.navText("Vire à esquerda", -1, null));
        assertEquals("300 m · Av. X", AaHomeCard.navText("", 300, "Av. X"));
        assertEquals("", AaHomeCard.navText("", -1, ""));
        assertEquals("", AaHomeCard.navText(null, 100, null));
    }

    @Test public void linhaDeMidia() {
        assertEquals("Faixa · Artista", AaHomeCard.mediaLine("Faixa", "Artista"));
        assertEquals("Faixa", AaHomeCard.mediaLine("Faixa", ""));
        assertEquals("Nenhuma mídia no telefone", AaHomeCard.mediaLine("", "Artista"));
    }

    @Test public void duracaoDaViagem() {
        assertEquals("0 min", AaTripColumn.duration(-5));
        assertEquals("12 min", AaTripColumn.duration(12 * 60000L + 5000));
        assertEquals("1h05", AaTripColumn.duration(65 * 60000L));
        assertEquals("2h30", AaTripColumn.duration(150 * 60000L));
    }

    @Test public void linhaDoCartaoVemDoModeloTipado() {
        br.os308.shell.navigation.NavigationSnapshot n = new br.os308.shell.navigation.NavigationSnapshot(
                br.os308.shell.navigation.NavigationSnapshot.Source.ANDROID_AUTO, br.os308.shell.navigation.NavigationSnapshot.Status.ACTIVE,
                br.os308.shell.navigation.NavigationSnapshot.Maneuver.LEFT, 320, "", "Av. Exemplo", 0, 1000L, 1L, false);
        assertEquals("Em 320 m · Vire à esquerda · Av. Exemplo",
                AaHomeCard.navLine(br.os308.shell.navigation.NavigationUiPolicy.render(n, 2000L, 1L, true, false)));
        assertEquals("", AaHomeCard.navLine(br.os308.shell.navigation.NavigationUiPolicy.render(n, 2000L, 1L, true, true)));   // ré/chamada
        assertEquals("", AaHomeCard.navLine(br.os308.shell.navigation.NavigationUiPolicy.Model.HIDDEN));
        assertEquals("", AaHomeCard.navLine(null));
    }
}
