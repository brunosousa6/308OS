package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.core.Palette;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.widget.AskPanel;

/**
 * C35: modelo puro do AskPanel (janela do próprio 308 OS no lugar da do Android) — decisão sem android.*:
 * voltar, toque fora, botão Cancelar, ré e chamada fecham SEMPRE como cancelar; a ação que não volta só
 * dispara com "segure para confirmar" contínuo; abre e fecha em 160 ms (padrão C31; dirigindo 100 ms de
 * transparência; modo leve nada). Contraste WCAG >= 4,5:1 dia e noite, CALCULADO aqui a partir das cores do
 * tema (composição das superfícies reais do painel — não é foto). Só textos sintéticos: nome, número e texto
 * de mensagem reais nunca entram em fixture.
 */
public class AskPanelModelTest {

    // ------------------------------------------------------------------ cancelamento

    @Test public void voltarEToqueForaSempreCancelam() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(false);
        assertTrue(m.isOpen());
        assertTrue(m.back());
        assertFalse(m.isOpen());
        assertEquals(AskPanel.Model.Why.BACK, m.why());
        m.open(false);
        assertTrue(m.outside());
        assertEquals(AskPanel.Model.Why.OUTSIDE, m.why());
        assertFalse(m.isOpen());
    }

    @Test public void botaoCancelarFechaComoCancelar() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(true);
        assertTrue(m.cancelButton());
        assertEquals(AskPanel.Model.Why.CANCEL, m.why());
    }

    @Test public void reEChamadaFechamComoCancelar() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(false);
        assertTrue(m.interrupt(true, false));
        assertFalse(m.isOpen());
        assertEquals(AskPanel.Model.Why.REVERSE, m.why());
        m.open(false);
        assertTrue(m.interrupt(false, true));
        assertEquals(AskPanel.Model.Why.CALL, m.why());
    }

    @Test public void semReNemChamadaOPainelSegueAberto() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(false);
        assertFalse(m.interrupt(false, false));
        assertTrue(m.isOpen());
    }

    @Test public void fechadoNaoTemMaisOQueCancelar() {
        AskPanel.Model m = new AskPanel.Model();
        assertFalse(m.back());
        assertFalse(m.outside());
        assertFalse(m.cancelButton());
        assertFalse(m.gone());
        assertFalse(m.interrupt(true, true));
        m.open(false);
        assertTrue(m.back());
        assertFalse(m.back());
        assertFalse(m.outside());
        assertFalse(m.interrupt(true, true));
    }

    // ------------------------------------------------------------------ segure para confirmar (ação que não volta)

    @Test public void acaoQueNaoVoltaNaoDisparaNoToque() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(true);
        assertTrue(m.isHoldRequired());
        assertFalse(m.confirmTap());   // o toque curto não apaga nada
        assertTrue(m.isOpen());
    }

    @Test public void soltarAntesDoTempoNaoDisparaENaoAcumula() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(true);
        m.beginHold(100);
        assertFalse(m.endHold(100 + AskPanel.Model.HOLD_MS - 1));   // 1 ms antes: nada
        assertTrue(m.isOpen());
        m.beginHold(500);   // segunda segurada começa do zero
        assertFalse(m.endHold(500 + AskPanel.Model.HOLD_MS - 1));
        assertTrue(m.isOpen());
    }

    @Test public void segurarCompletoDisparaUmaVez() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(true);
        m.beginHold(1_000);
        assertTrue(m.endHold(1_000 + AskPanel.Model.HOLD_MS));
        assertFalse(m.isOpen());
        assertEquals(AskPanel.Model.Why.CONFIRM, m.why());
        assertFalse(m.endHold(2_000 + AskPanel.Model.HOLD_MS * 2));   // já fechou: não dispara de novo
        assertFalse(m.confirmTap());
    }

    @Test public void reNoMeioDoSegurarCancelaSemDisparar() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(true);
        m.beginHold(100);
        assertTrue(m.interrupt(true, false));
        assertFalse(m.endHold(100 + AskPanel.Model.HOLD_MS * 10));   // cancelado: segurar demais não dispara
        assertEquals(AskPanel.Model.Why.REVERSE, m.why());
    }

    @Test public void chamadaNoMeioDoSegurarCancelaSemDisparar() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(true);
        m.beginHold(100);
        assertTrue(m.interrupt(false, true));
        assertFalse(m.endHold(100 + AskPanel.Model.HOLD_MS * 10));
        assertEquals(AskPanel.Model.Why.CALL, m.why());
    }

    @Test public void abortarOSegurarDescartaSemDisparar() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(true);
        m.beginHold(100);
        m.abortHold();
        assertFalse(m.endHold(100 + AskPanel.Model.HOLD_MS * 2));
        assertTrue(m.isOpen());
    }

    @Test public void acaoReversivelConfirmaNoToque() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(false);
        assertFalse(m.isHoldRequired());
        assertTrue(m.confirmTap());
        assertEquals(AskPanel.Model.Why.CONFIRM, m.why());
        assertFalse(m.isOpen());
    }

    @Test public void linhaDaListaConfirmaUmaVezEDepoisSoCancela() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(false);
        assertTrue(m.confirmDirect());
        assertFalse(m.confirmDirect());
        assertFalse(m.isOpen());
    }

    @Test public void telaQueSaiFechaSemDisparar() {
        AskPanel.Model m = new AskPanel.Model();
        m.open(true);
        m.beginHold(100);
        assertTrue(m.gone());
        assertFalse(m.endHold(100 + AskPanel.Model.HOLD_MS * 3));   // o painel saiu com a tela: não dispara
        assertEquals(AskPanel.Model.Why.GONE, m.why());
    }

    // ------------------------------------------------------------------ movimento (C31/C35: abre em 240 ms, fecha em 160 ms)

    @Test public void abreEm240EFechaEm160Ms() {
        assertEquals(240, AskPanel.Model.OPEN_MS);
        assertEquals(160, AskPanel.Model.CLOSE_MS);
        AskPanel.Model.Plan open = AskPanel.Model.openPlan(false, false);
        assertTrue(open.animated && open.slide);
        assertEquals(240L, open.durationMs);
        AskPanel.Model.Plan close = AskPanel.Model.closePlan(false, false);
        assertTrue(close.animated && !close.slide);
        assertEquals(160L, close.durationMs);
    }

    @Test public void dirigindoSoTransparenciaEm120Ms() {
        AskPanel.Model.Plan open = AskPanel.Model.openPlan(true, false);
        assertTrue(open.animated && !open.slide);
        assertEquals(120L, open.durationMs);
        AskPanel.Model.Plan close = AskPanel.Model.closePlan(true, false);
        assertTrue(close.animated && !close.slide);
        assertEquals(120L, close.durationMs);
    }

    @Test public void modoLeveNemAnimaNada() {
        assertFalse(AskPanel.Model.openPlan(false, true).animated);
        assertFalse(AskPanel.Model.closePlan(false, true).animated);
        assertFalse(AskPanel.Model.openPlan(true, true).animated);
        assertFalse(AskPanel.Model.closePlan(true, true).animated);
    }

    @Test public void temposVemDoPadraoC31ESegurarECivilizado() {
        assertEquals(br.os308.shell.core.Motion.Time.ENTER, AskPanel.Model.OPEN_MS);
        assertEquals(br.os308.shell.core.Motion.Time.DRIVE, AskPanel.Model.DRIVE_MS);
        assertTrue("segurar deve ficar entre 0,5 e 1,5 s",
                AskPanel.Model.HOLD_MS >= 500 && AskPanel.Model.HOLD_MS <= 1500);
    }

    // ------------------------------------------------------------------ contraste WCAG (calculado das cores do tema)

    private static final double MIN = 4.5;

    /** Composição source-over de {@code fg} (com alfa) sobre {@code bg} opaco (mesma da validação C10). */
    static int over(int fg, int bg) {
        int a = fg >>> 24;
        int r = ((fg >> 16 & 0xFF) * a + (bg >> 16 & 0xFF) * (255 - a) + 127) / 255;
        int g = ((fg >> 8 & 0xFF) * a + (bg >> 8 & 0xFF) * (255 - a) + 127) / 255;
        int b = ((fg & 0xFF) * a + (bg & 0xFF) * (255 - a) + 127) / 255;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Mesma clareada do vidro noturno do cartão (Ui.cardBg: canto superior esquerdo). */
    static int lighten(int c) {
        int r = Math.min(255, (c >> 16 & 0xFF) + 22), g = Math.min(255, (c >> 8 & 0xFF) + 26), b = Math.min(255, (c & 0xFF) + 32);
        return (c & 0xFF000000) | r << 16 | g << 8 | b;
    }

    /**
     * Pior caso real sob o texto do painel: o cartão é opaco sobre o fundo ({@code Palette.opaque(bgTop)}),
     * à noite com o canto clareado do vidro; e o botão neutro (surface2 translúcido) sobre esse cartão.
     */
    static double worst(int fg, Palette p) {
        int solid = Palette.opaque(p.bgTop);
        int[] grounds = p.dark ? new int[] {solid, lighten(solid)} : new int[] {solid};
        double w = Double.MAX_VALUE;
        for (int g : grounds) {
            w = Math.min(w, ThemeSpec.contrast(fg, g));
            w = Math.min(w, ThemeSpec.contrast(fg, over(p.surface2, g)));
        }
        return w;
    }

    private static void all(String where, Palette p) {
        assertTrue(where + " título/frase/linha/botão neutro " + String.format(java.util.Locale.ROOT, "%.2f", worst(p.text, p)),
                worst(p.text, p) >= MIN);
        assertTrue(where + " dica do segurar " + String.format(java.util.Locale.ROOT, "%.2f", worst(p.text, p)),
                worst(p.text, p) >= MIN);
        assertTrue(where + " texto do botão de ação " + String.format(java.util.Locale.ROOT, "%.2f",
                        ThemeSpec.contrast(p.accentText, p.accent)),
                ThemeSpec.contrast(p.accentText, p.accent) >= MIN);
    }

    @Test public void contrasteDiaENoiteNoTemaPadrao() {
        all("dia ", Palette.DAY);
        all("noite ", Palette.NIGHT);
    }

    @Test public void contrasteDiaENoiteNosPresetsDeAparencia() {
        for (String name : ThemeSpec.PRESETS) {
            all(name + " dia ", Palette.of(ThemeSpec.preset(name), false));
            all(name + " noite ", Palette.of(ThemeSpec.preset(name), true));
        }
    }

    @Test public void formulaWcagConhecida() {
        assertTrue(Math.abs(ThemeSpec.contrast(0xFF000000, 0xFFFFFFFF) - 21.0) < 0.01);
    }
}
