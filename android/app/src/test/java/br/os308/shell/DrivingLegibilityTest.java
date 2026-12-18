package br.os308.shell;

import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;

import org.junit.Test;

import br.os308.shell.core.UiTokens;
import br.os308.shell.screens.BordoScreen;
import br.os308.shell.screens.MapScreen;
import br.os308.shell.widget.AaHomeCard;
import br.os308.shell.widget.AaTripColumn;

/**
 * C32 (F18): letra maior e toque maior onde se usa dirigindo. Nas telas de dirigir (Início, Painel, Mapa, coluna do
 * Android Auto) nenhuma letra desce abaixo do mínimo — nota (rótulo, unidade, origem, legenda) >= 14 sp e texto lido
 * >= 17 sp — e os botões do Mapa >= 56 dp. Teste JVM puro (JUnit 4, sem Robolectric, sem view do Android): varre as
 * listas de tamanhos declaradas nos layouts; {@code CockpitV3Layout} é package-private e entra por reflexão. A
 * conferência "fonte do sistema em 1,15 não corta número nem botão" é medição de campo (F18), não entra aqui.
 */
public class DrivingLegibilityTest {

    @Test public void tokensGuardamOsMinimosDeDirigir() {
        assertTrue("nota de dirigir deve ser >= 14 sp (C32)", UiTokens.DRIVE_FONT_NOTE >= 14);
        assertTrue("texto de dirigir deve ser >= 17 sp (C32)", UiTokens.DRIVE_FONT_TEXT >= 17);
        assertTrue("toque de dirigir deve ser >= 56 dp (C32)", UiTokens.DRIVE_TOUCH >= 56);
    }

    @Test public void inicioCockpitNaoDesceAbaixoDoMinimo() throws Exception {
        Class<?> c = Class.forName("br.os308.shell.screens.CockpitV3Layout");   // package-private: só por reflexão
        assertLetras((int[]) valor(c, "DRIVE_NOTE_SP"), (int[]) valor(c, "DRIVE_TEXT_SP"));
    }

    @Test public void painelNaoDesceAbaixoDoMinimo() {
        assertLetras(BordoScreen.DRIVE_NOTE_SP, BordoScreen.DRIVE_TEXT_SP);
    }

    @Test public void mapaNaoDesceAbaixoDoMinimoEBotaoFicaEm56() {
        assertLetras(MapScreen.DRIVE_NOTE_SP, MapScreen.DRIVE_TEXT_SP);
        assertMinimo("botão do Mapa", MapScreen.DRIVE_TOUCH_DP, UiTokens.DRIVE_TOUCH);
    }

    @Test public void cartaoDoAndroidAutoNaoDesceAbaixoDoMinimo() {
        assertLetras(AaHomeCard.DRIVE_NOTE_SP, AaHomeCard.DRIVE_TEXT_SP);
    }

    @Test public void colunaDoAndroidAutoNaoDesceAbaixoDoMinimo() {
        assertLetras(AaTripColumn.DRIVE_NOTE_SP, AaTripColumn.DRIVE_TEXT_SP);
    }

    /** Cada tela declara suas letras; falha com qualquer uma abaixo do mínimo (nota >= 14, texto >= 17). */
    private static void assertLetras(int[] notas, int[] textos) {
        assertMinimo("nota", notas, UiTokens.DRIVE_FONT_NOTE);
        assertMinimo("texto", textos, UiTokens.DRIVE_FONT_TEXT);
    }

    private static void assertMinimo(String oQue, int[] tamanhos, int minimo) {
        assertTrue(oQue + " da tela de dirigir não pode ser lista vazia (C32)", tamanhos != null && tamanhos.length > 0);
        for (int t : tamanhos) {
            assertTrue(oQue + " de dirigir abaixo do mínimo: " + t + " < " + minimo + " (C32)", t >= minimo);
        }
    }

    private static Object valor(Class<?> c, String campo) throws Exception {
        Field f = c.getField(campo);
        f.setAccessible(true);   // CockpitV3Layout é package-private: o campo é público, a classe não
        return f.get(null);
    }
}
