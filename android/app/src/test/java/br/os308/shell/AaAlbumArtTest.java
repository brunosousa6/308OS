package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import br.os308.aaengine.AlbumArtLogic;
import br.os308.shell.projection.AaArtState;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.widget.AaHomeCard;
import br.os308.shell.widget.AaMediaUi;
import br.os308.shell.widget.AaProgressClock;

/** Cockpit V3: capa do AA so vale para a faixa atual; progresso extrapolado; estados do mini-player. Tudo puro/JVM. */
public class AaAlbumArtTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    // ---- chave (paridade :aa <-> Shell) --------------------------------------------------------------------------------------

    @Test public void chaveDoShellIgualADoMotorInclusiveHashNegativo() {
        String[][] c = {{"Faixa", "Artista", "200"}, {"Bohemian Rhapsody", "Queen", "355"}, {"A", "B", "1"}, {"Solo", "", "-1"}};
        for (String[] r : c) {
            int d = Integer.parseInt(r[2]);
            assertEquals(AlbumArtLogic.INSTANCE.trackKey(r[0], r[1], d), AaMediaUi.trackKey(r[0], r[1], d));
        }
        assertEquals("98de5421", AaMediaUi.trackKey("Faixa", "Artista", 200));   // hashCode negativo: complemento de dois, sem "-"
        assertEquals("", AaMediaUi.trackKey("", "x", 1));
    }

    // ---- AaArtState --------------------------------------------------------------------------------------------------------

    @Test public void capaSoSeAChaveCasaComAFaixaAtual() {
        AaArtState s = new AaArtState();
        assertTrue(s.onMedia("A", "x", 100));
        String ka = AaMediaUi.trackKey("A", "x", 100);
        assertTrue(s.onArt(ka, "/c/a.jpg"));
        assertEquals("/c/a.jpg", s.path());
        assertFalse(s.onArt(ka, "/c/a.jpg"));                 // repetida: sem mudança
        assertTrue(s.onMedia("B", "x", 100));                 // faixa nova: capa cai na hora
        assertNull(s.path());
        assertFalse(s.onArt(ka, "/c/a.jpg"));                 // capa tardia da faixa A: descartada
        assertNull(s.path());
        assertTrue(s.onArt(AaMediaUi.trackKey("B", "x", 100), "/c/b.jpg"));
        assertEquals("/c/b.jpg", s.path());
    }

    @Test public void mudarSoArtistaOuDuracaoTambemTrocaAFaixa() {
        AaArtState s = new AaArtState();
        s.onMedia("A", "x", 100);
        s.onArt(AaMediaUi.trackKey("A", "x", 100), "/c/a.jpg");
        assertFalse(s.onMedia("A", "x", 100));                // mesma faixa reenviada: mantém
        assertEquals("/c/a.jpg", s.path());
        assertTrue(s.onMedia("A", "y", 100));
        assertNull(s.path());
        s.onArt(AaMediaUi.trackKey("A", "y", 100), "/c/a2.jpg");
        assertTrue(s.onMedia("A", "y", 101));
        assertNull(s.path());
    }

    @Test public void caminhoVazioOuChaveVaziaSaoPlaceholder() {
        AaArtState s = new AaArtState();
        s.onMedia("A", "x", 1);
        String k = AaMediaUi.trackKey("A", "x", 1);
        s.onArt(k, "/c/a.jpg");
        assertTrue(s.onArt(k, ""));
        assertNull(s.path());
        assertFalse(s.onArt("", "/c/z.jpg"));
        assertFalse(s.onArt(null, "/c/z.jpg"));
        s.onArt(k, "/c/a.jpg");
        s.clear();
        assertNull(s.path());
        assertEquals("", s.key());
    }

    @Test public void soAceitaCaminhoDentroDoCacheAaArt() throws IOException {
        File dir = tmp.newFolder("aa_art");
        File f = new File(dir, "abc.jpg");
        assertTrue(f.createNewFile());
        assertTrue(AaArtState.insideDir(f.getPath(), dir));
        assertFalse(AaArtState.insideDir(new File(dir, "../x.jpg").getPath(), dir));
        assertFalse(AaArtState.insideDir(tmp.newFile("fora.jpg").getPath(), dir));
        assertFalse(AaArtState.insideDir(dir.getPath(), dir));
        assertFalse(AaArtState.insideDir("", dir));
        assertFalse(AaArtState.insideDir(null, dir));
    }

    // ---- EmbeddedAaProjection ----------------------------------------------------------------------------------------------

    private AaCallStateTest.FakeEngine eng;
    private EmbeddedAaProjection p;

    @Before public void setUp() {
        eng = new AaCallStateTest.FakeEngine();
        p = new EmbeddedAaProjection(eng, new AaCallStateTest.FakeTiming());
        p.onSelected();
        p.connect();
        eng.ready();
        p.onBound();
        p.onEngineState(2, "");
    }

    @After public void tearDown() { p.onDeselected(); }

    @Test public void mediaUiPorEstado() {
        assertEquals(AaMediaUi.State.NO_MEDIA, p.mediaUi().state);
        p.onEngineMedia("Faixa", "Artista", 200, 5, 1);
        AaMediaUi m = p.mediaUi();
        assertEquals(AaMediaUi.State.PLAYING, m.state);
        assertEquals("Faixa", m.title);
        assertEquals(AaMediaUi.trackKey("Faixa", "Artista", 200), m.artKey);
        assertFalse(m.simulated);
        p.onEngineMedia("Faixa", "Artista", 200, 6, 2);
        assertEquals(AaMediaUi.State.PAUSED, p.mediaUi().state);
        p.onEngineState(1, "");   // sessao reiniciando
        assertEquals(AaMediaUi.State.CONNECTING, p.mediaUi().state);
    }

    @Test public void capaChegaParaFaixaAtualEFaixaVelhaEDescartada() {
        p.onEngineMedia("A", "x", 100, 1, 1);
        String ka = AaMediaUi.trackKey("A", "x", 100);
        p.onEngineAlbumArt(ka, "/c/a.jpg");
        assertEquals("/c/a.jpg", p.mediaUi().artPath);
        p.onEngineMedia("B", "x", 100, 0, 1);                // faixa muda: placeholder imediato
        assertNull(p.mediaUi().artPath);
        p.onEngineAlbumArt(ka, "/c/a.jpg");                  // retorno atrasado da decodificacao de A
        assertNull(p.mediaUi().artPath);
        String kb = AaMediaUi.trackKey("B", "x", 100);
        p.onEngineAlbumArt(kb, "/c/b.jpg");
        assertEquals("/c/b.jpg", p.mediaUi().artPath);
        assertEquals(kb, p.mediaUi().artKey);
        p.onEngineAlbumArt(kb, "");                          // :aa avisa "sem capa"
        assertNull(p.mediaUi().artPath);
    }

    @Test public void capaCaiNoFimDaSessaoNaMorteDoAaENaDesconexao() {
        p.onEngineMedia("A", "x", 100, 1, 1);
        String ka = AaMediaUi.trackKey("A", "x", 100);
        p.onEngineAlbumArt(ka, "/c/a.jpg");
        p.onEngineState(0, "fim");                           // IDLE
        assertNull(p.mediaUi().artPath);
        p.onEngineState(2, "");
        p.onEngineMedia("A", "x", 100, 1, 1);                // mesma faixa reaparece na sessao nova: sem capa herdada
        assertNull(p.mediaUi().artPath);
        p.onEngineAlbumArt(ka, "/c/a2.jpg");
        assertEquals("/c/a2.jpg", p.mediaUi().artPath);
        p.onEngineDied();
        assertNull(p.mediaUi().artPath);
        assertEquals(AaMediaUi.State.DISCONNECTED, p.mediaUi().state);
    }

    @Test public void capaTardiaDeAaMortoNaoEntra() {
        p.onEngineMedia("A", "x", 100, 1, 1);
        eng.processDied();                                   // sem Binder vivo
        p.onEngineAlbumArt(AaMediaUi.trackKey("A", "x", 100), "/c/a.jpg");
        assertNull(p.mediaUi().artPath);
    }

    // ---- progresso ---------------------------------------------------------------------------------------------------------

    @Test public void progressoExtrapolaSoTocandoEParaPausado() {
        AaProgressClock c = new AaProgressClock();
        c.sync("k", 10, 100, true, 1000);
        assertEquals(10_000, c.positionMs(1000));
        assertEquals(10_500, c.positionMs(1500));
        assertEquals(0.105f, c.fraction(1500), 1e-4f);
        c.sync("k", 10, 100, true, 1600);                    // mesma leitura reenviada: nao reancora
        assertEquals(10_700, c.positionMs(1700));
        c.sync("k", 11, 100, false, 2000);                   // pausou
        assertEquals(11_000, c.positionMs(2000));
        assertEquals(11_000, c.positionMs(9000));
        c.sync("k", 11, 100, true, 9000);                    // voltou a tocar
        assertEquals(11_400, c.positionMs(9400));
    }

    @Test public void progressoCongelaSemAtualizacaoELimitaNaDuracao() {
        AaProgressClock c = new AaProgressClock();
        c.sync("k", 10, 100, true, 0);
        assertEquals(13_000, c.positionMs(60_000));          // telefone parou de reportar: nao inventa progresso
        c.sync("k", 99, 100, true, 100_000);
        assertEquals(100_000, c.positionMs(102_900));        // nunca passa da duracao
    }

    @Test public void progressoNaoRecuaPorArredondamentoMasAceitaSeek() {
        AaProgressClock c = new AaProgressClock();
        c.sync("k", 10, 100, true, 0);
        assertEquals(11_900, c.positionMs(1900));            // extrapolado
        c.sync("k", 11, 100, true, 1900);                    // leitura inteira chega "atrasada" (11,0 < 11,9): a barra segura
        assertEquals(11_900, c.positionMs(1900));
        assertEquals(11_900, c.positionMs(2400));
        assertEquals(12_100, c.positionMs(3000));            // a extrapolacao alcanca e segue
        c.sync("k", 50, 100, true, 3000);                    // busca para frente
        assertEquals(50_000, c.positionMs(3000));
        c.sync("k", 5, 100, true, 4000);                     // busca para tras (grande): aceita, sem segurar
        assertEquals(5_000, c.positionMs(4000));
    }

    @Test public void progressoDesconhecidoEFaixaNovaZera() {
        AaProgressClock c = new AaProgressClock();
        c.sync("k", -1, -1, true, 0);
        assertEquals(-1, c.positionMs(500));
        assertEquals(-1f, c.fraction(500), 0f);
        c.sync("k", 30, 60, true, 0);
        assertEquals(30_400, c.positionMs(400));
        c.sync("k2", 0, 90, true, 500);                      // faixa nova recomeca do zero
        assertEquals(0, c.positionMs(500));
        assertEquals(-1f, new AaProgressClock().fraction(0), 0f);
    }

    @Test public void textoDeTempoELayoutPorAltura() {
        assertEquals("0:05", AaProgressClock.timeText(5));
        assertEquals("3:45", AaProgressClock.timeText(225));
        assertEquals("1:02:03", AaProgressClock.timeText(3723));
        assertEquals("--:--", AaProgressClock.timeText(-1));
        assertEquals(0, AaProgressClock.layoutBucket(230));
        assertEquals(1, AaProgressClock.layoutBucket(190));
        assertEquals(2, AaProgressClock.layoutBucket(140));
        assertNotEquals(0, AaProgressClock.layoutBucket(204));
    }

    @Test public void modeloSimuladoNuncaViraReal() {
        AaMediaUi sim = new AaMediaUi(AaMediaUi.State.PLAYING, "T", "A", 100, 1, "k", null, true);
        assertTrue(sim.simulated);
        assertTrue(sim.hasTrack());
        assertFalse(AaMediaUi.NO_MEDIA.hasTrack());
        assertFalse(p.mediaUi().simulated);
        assertEquals("Nenhuma mídia no telefone", AaHomeCard.mediaLine("", ""));
    }
}
