package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Surface;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.aaengine.EngineState;
import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.AaModeController;
import br.os308.shell.projection.AaViewport;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.widget.AaTripColumn;

/** 0.6.0: modos de apresentação do AA (minimizado/dividido/tela cheia): máquina de estados, geometria/toque e ponte com o motor. */
public class AaPresentationModeTest {

    private final AaModeController c = AaModeController.get();

    @Before public void limpa() { c.configure(null, false, "release", "crop"); c.onSessionEnded(); }

    // ---- máquina de estados modo x sessão x Surface ----

    @Test public void padraoEMinimizadoEIdsDesconhecidosCaemNele() {
        assertEquals(AaMode.MINIMIZED, AaMode.fromId(null));
        assertEquals(AaMode.MINIMIZED, AaMode.fromId("xyz"));
        assertEquals(AaMode.SPLIT, AaMode.fromId("split"));
        assertEquals(AaMode.FULL, AaMode.fromId("full"));
        assertEquals(AaMode.MINIMIZED, c.mode());
    }

    @Test public void minimizadoNuncaPermiteSurfaceNemRaise() {
        assertFalse(c.surfaceAllowed(true, false));
        assertFalse(c.mayRaise("home"));
        assertFalse(c.mayRaise("auto"));
    }

    @Test public void minimizadoPedeSessaoSemSurfaceAoMotor() {
        assertEquals(EngineState.SURFACELESS_RELEASE_FOCUS, c.engineStrategy());
        c.configure("min", false, "keep", "crop");
        c.onAutoSessionStart();
        assertEquals(EngineState.SURFACELESS_KEEP_FOCUS, c.engineStrategy());   // chave alternativa de campo
    }

    @Test public void divididoETelaCheiaMantemOHandshakeLegado() {
        c.configure("full", false, "release", "crop");
        c.onAutoSessionStart();
        assertEquals(EngineState.SURFACELESS_OFF, c.engineStrategy());
        assertTrue(c.surfaceAllowed(true, false));
        assertTrue(c.mayRaise("home"));
        assertFalse(c.mayRaise("music"));        // não rouba a tela de quem usa outra aba
        c.configure("split", false, "release", "crop");
        c.onAutoSessionStart();
        assertEquals(EngineState.SURFACELESS_OFF, c.engineStrategy());
        assertTrue(c.surfaceAllowed(true, false));
    }

    @Test public void reSobreescreveQualquerModoSemDerrubarOModo() {
        c.configure("full", false, "release", "crop");
        c.onAutoSessionStart();
        assertFalse(c.surfaceAllowed(true, true));    // ré/chamada: sem Surface (a câmera tem prioridade)
        assertFalse(c.surfaceAllowed(false, false));  // sessão ainda sem pedir Surface
        assertEquals(AaMode.FULL, c.mode());          // o modo continua: volta quando a ré termina
        assertTrue(c.surfaceAllowed(true, false));
    }

    @Test public void botoesMudamSoOModoDaSessaoEReplugVoltaAoEscolhido() {
        c.configure("min", false, "release", "crop");
        c.onAutoSessionStart();
        c.setMode(AaMode.SPLIT);
        assertTrue(c.surfaceAllowed(true, false));
        c.setMode(AaMode.FULL);
        c.onSessionEnded();                           // queda/replug
        assertEquals(AaMode.MINIMIZED, c.mode());
        assertEquals(AaMode.MINIMIZED, c.pref());
        assertEquals(EngineState.SURFACELESS_RELEASE_FOCUS, c.engineStrategy());
    }

    @Test public void conectarManualPedeAProjecaoMasRespeitaOModoEscolhido() {
        c.configure("min", false, "release", "crop");
        c.onManualSessionStart();
        assertEquals(AaMode.MINIMIZED, c.mode());
        c.configure("split", false, "release", "crop");
        c.onManualSessionStart();
        assertEquals(AaMode.SPLIT, c.mode());
    }

    @Test public void colunaMotorMantemRotulosAlinhadosAosValoresSelecionados() {
        assertEquals(0, AaTripColumn.motorRowForDisplay(0)); // RPM
        assertEquals(2, AaTripColumn.motorRowForDisplay(1)); // temperatura
        assertEquals(4, AaTripColumn.motorRowForDisplay(2)); // tensao
    }

    @Test public void decodificaSoComSurfaceVisivel() {
        assertTrue(AaModeController.shouldDecode(true));
        assertFalse(AaModeController.shouldDecode(false));
    }

    @Test public void ladosInvertiveisELarguraDe65Por100() {
        int[] w = AaModeController.splitWidths(1000);
        assertEquals(650, w[0]); assertEquals(350, w[1]);
        int[] t = AaModeController.splitWidths(1024);
        assertEquals(666, t[0]); assertEquals(358, t[1]); assertEquals(1024, t[0] + t[1]);
        assertFalse(c.inverted());
        c.setInverted(true);
        assertTrue(c.inverted());
    }

    // ---- geometria e toque (65% e tela cheia) ----

    @Test public void telaCheiaIntacta() {
        AaViewport v = AaViewport.fit(1280, 720, 1024, 600);
        assertEquals(-128, v.left); assertEquals(-60, v.top); assertEquals(1f, v.scale, 0f);
        assertEquals(v.left, v.touchLeft); assertEquals(v.top, v.touchTop);
    }

    @Test public void dividido65PorCentoRecortaUmParaUmSemEsticar() {
        int box = AaModeController.splitWidths(1024)[0];          // 666
        AaViewport v = AaViewport.fit(1280, 720, box, 600);
        assertEquals(1280, v.width); assertEquals(720, v.height);  // vídeo inteiro, 1:1
        assertEquals(-307, v.left); assertEquals(-60, v.top);      // miolo centrado
        assertEquals(box, v.boxW); assertEquals(600, v.boxH);
        // borda esquerda/direita do contêiner viram 0 e boxW (o motor soma as margens do vídeo)
        assertEquals(0f, AaViewport.toBox(307f, v.touchLeft, v.boxW, v.scale), 0f);
        assertEquals((float) box, AaViewport.toBox(307f + box, v.touchLeft, v.boxW, v.scale), 0f);
        assertEquals(333f, AaViewport.toBox(640f, v.touchLeft, v.boxW, v.scale), 0f);   // centro do vídeo = centro do contêiner
        assertEquals(0f, AaViewport.toBox(10f, v.touchLeft, v.boxW, v.scale), 0f);     // fora do miolo: limitado
    }

    @Test public void letterboxEscaladoUsaAMesmaEscalaNosDoisEixos() {
        // alternativa (chave aa_split_fit=scale): o motor enxerga 1024x600; contêiner 666x600
        AaViewport v = AaViewport.fitScaled(1280, 720, AaViewport.REF_W, AaViewport.REF_H, 666, 600);
        float s = v.scale;
        assertEquals(666f / 1024f, s, 1e-6f);                       // limitado pela largura
        assertEquals(Math.round(1280 * s), v.width); assertEquals(Math.round(720 * s), v.height);
        assertEquals(1024, v.boxW); assertEquals(600, v.boxH);      // sem re-anúncio de margens: mesma tela de referência
        // o miolo de referência (1024x600 escalado) fica centrado no contêiner com barras em cima/embaixo
        int refH = Math.round(600 * s);
        assertEquals((600 - refH) / 2, v.top - v.touchTop, 1);
        // toque no canto superior esquerdo do miolo escalado = (0,0) da referência; no inferior direito = (1024,600)
        float lx = -v.touchLeft, ly = -v.touchTop;
        assertEquals(0f, AaViewport.toBox(lx, v.touchLeft, v.boxW, s), 0.5f);
        assertEquals(0f, AaViewport.toBox(ly, v.touchTop, v.boxH, s), 0.5f);
        assertEquals(1024f, AaViewport.toBox(lx + 1024f * s, v.touchLeft, v.boxW, s), 0.5f);
        assertEquals(600f, AaViewport.toBox(ly + 600f * s, v.touchTop, v.boxH, s), 0.5f);
    }

    @Test public void letterboxComContêinerDaTelaCheiaNaoEscala() {
        AaViewport v = AaViewport.fitScaled(1280, 720, 1024, 600, 1024, 600);
        assertEquals(1f, v.scale, 0f);
        assertEquals(-128, v.left); assertEquals(-60, v.top);
        AaViewport grande = AaViewport.fitScaled(1280, 720, 1024, 600, 2000, 1200);   // nunca amplia
        assertEquals(1f, grande.scale, 0f);
    }

    // ---- ponte com o motor (Binder simulado) ----

    private static final class Fake implements EmbeddedAaProjection.Engine {
        boolean bound;
        final List<String> calls = new ArrayList<>();
        @Override public boolean present() { return true; }
        @Override public boolean bind(EmbeddedAaProjection t) { calls.add("bind"); bound = true; return true; }
        @Override public void unbind() { calls.add("unbind"); bound = false; }
        @Override public boolean bound() { return bound; }
        @Override public void connectUsb() { calls.add("connectUsb"); }
        @Override public void releaseUpdateHold() { }
        @Override public void disconnect() { calls.add("disconnect"); }
        @Override public void suspendForReverse(boolean on) { calls.add("reverse:" + on); }
        @Override public void suspendForCall(boolean on) { }
        @Override public void setNightMode(String m) { }
        @Override public void sendKey(int code) { calls.add("key:" + code); }
        @Override public void attachSurface(Surface s, int w, int h, int dpi) { }
        @Override public void detachSurface() { }
        @Override public void sendTouches(int a, int i, int[] ids, float[] xs, float[] ys, int n) { }
        @Override public void setSurfaceless(int s) { calls.add("surfaceless:" + s); }
    }

    @Test public void estrategiaSaiAntesDoConnectUsbEACadaReligacao() {
        Fake f = new Fake();
        EmbeddedAaProjection p = new EmbeddedAaProjection(f);
        p.onSelected();
        p.setSurfaceless(EngineState.SURFACELESS_RELEASE_FOCUS);   // sem Binder: só guarda
        assertEquals(0, f.calls.size());
        p.connect();                                               // liga ao :aa
        p.onBound();                                               // o :aa pode ter sido recriado: reenvia ANTES do connectUsb
        int sl = f.calls.indexOf("surfaceless:1"), cu = f.calls.indexOf("connectUsb");
        assertTrue(sl >= 0 && cu > sl);
        // sessão caiu e o :aa morreu: a religação repete a estratégia
        p.onEngineDied();
        f.calls.clear();
        p.connect();
        p.onBound();
        assertTrue(f.calls.indexOf("surfaceless:1") >= 0 && f.calls.indexOf("connectUsb") > f.calls.indexOf("surfaceless:1"));
    }

    @Test public void midiaENavegacaoChegamEMorrerDoMotorLimpa() {
        Fake f = new Fake();
        EmbeddedAaProjection p = new EmbeddedAaProjection(f);
        p.onSelected();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        int[] pings = {0};
        p.addInfoListener(() -> pings[0]++);
        p.onEngineMedia("Faixa", "Artista", 200, 42, EngineState.MEDIA_PLAYING);
        assertEquals("Faixa", p.mediaTitle()); assertEquals("Artista", p.mediaArtist());
        assertEquals(200, p.mediaDuration()); assertEquals(42, p.mediaPosition()); assertEquals(1, p.mediaState());
        p.onEngineNavigation("Vire à direita", 300, "Av. Exemplo");
        assertEquals(300, p.navDistance());
        assertEquals(2, pings[0]);
        assertTrue(p.sessionLive());
        p.sendMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);   // minimizado: não depende de Surface
        assertTrue(f.calls.contains("key:" + android.view.KeyEvent.KEYCODE_MEDIA_NEXT));
        p.onEngineDied();
        assertEquals("", p.mediaTitle()); assertEquals(-1, p.navDistance()); assertEquals(0, p.mediaState());
        p.onEngineMedia("Tarde", "x", 1, 1, 1);                      // callback tardio do :aa morto
        assertEquals("", p.mediaTitle());
    }

    @Test public void sessaoMinimizadaNaoQuerSurfaceDeNinguem() {
        // o motor sem Surface fica CONNECTED sem awaitingSurface: wantsSurface vem do estado, o modo decide em AaModeController
        Fake f = new Fake();
        EmbeddedAaProjection p = new EmbeddedAaProjection(f);
        p.onSelected();
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        assertTrue(p.wantsSurface());
        assertFalse(AaModeController.get().surfaceAllowed(p.wantsSurface(), p.isSuspended()));   // minimizado (padrão)
    }

    @Test public void quedaDaSessaoVoltaAoModoEscolhidoMesmoComActivityPausada() {
        // usuário abriu em tela cheia (estratégia OFF no :aa); a sessão cai com a Activity pausada (sem MainActivity/ouvintes):
        // o próprio backend reenvia a estratégia do modo escolhido ANTES de o :aa reconectar
        Fake f = new Fake();
        EmbeddedAaProjection p = new EmbeddedAaProjection(f);
        p.onSelected();
        c.configure("min", false, "release", "crop");
        c.onAutoSessionStart();
        c.setMode(AaMode.FULL);
        p.setSurfaceless(c.engineStrategy());
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.RUNNING, "");
        assertEquals(0, p.surfaceless());
        f.calls.clear();
        p.onEngineState(EngineState.IDLE, "Sessão terminou");     // queda
        assertEquals(AaMode.MINIMIZED, c.mode());
        assertEquals(EngineState.SURFACELESS_RELEASE_FOCUS, p.surfaceless());
        assertTrue(f.calls.contains("surfaceless:1"));
    }

    @Test public void autoConexaoEmConnectingNaoReiniciaOModo() {
        assertFalse(br.os308.shell.projection.AaAutoConnect.startsNewSession(br.os308.shell.projection.ProjectionBackend.State.CONNECTING));
        assertFalse(br.os308.shell.projection.AaAutoConnect.startsNewSession(br.os308.shell.projection.ProjectionBackend.State.CONNECTED));
        assertTrue(br.os308.shell.projection.AaAutoConnect.startsNewSession(br.os308.shell.projection.ProjectionBackend.State.IDLE));
        assertTrue(br.os308.shell.projection.AaAutoConnect.startsNewSession(br.os308.shell.projection.ProjectionBackend.State.DISCONNECTED));
        assertTrue(br.os308.shell.projection.AaAutoConnect.startsNewSession(br.os308.shell.projection.ProjectionBackend.State.FAILED));
    }

    @Test public void erroEIdleTransitoriosNaoResetamOModoMasFimDeSessaoConectadaReseta() {
        Fake f = new Fake();
        EmbeddedAaProjection p = new EmbeddedAaProjection(f);
        p.onSelected();
        c.configure("min", false, "release", "crop");
        c.onManualSessionStart();                       // manual respeita a preferência MINIMIZED
        p.setSurfaceless(c.engineStrategy());
        p.connect();
        p.onBound();
        p.onEngineState(EngineState.ERROR, "usb");       // erro transitório antes de CONNECTED
        p.onEngineState(EngineState.IDLE, "tentando");
        assertEquals(AaMode.MINIMIZED, c.mode());
        assertEquals(1, p.surfaceless());
        p.onEngineState(EngineState.RUNNING, "");
        p.onEngineState(EngineState.IDLE, "Sessão terminou");   // fim de sessão que chegou a CONNECTED: UM reset
        assertEquals(AaMode.MINIMIZED, c.mode());
        assertEquals(1, p.surfaceless());
        c.setMode(AaMode.FULL);
        p.onEngineState(EngineState.ERROR, "x");        // sem nova sessão conectada: não reseta de novo
        assertEquals(AaMode.FULL, c.mode());
    }
}
