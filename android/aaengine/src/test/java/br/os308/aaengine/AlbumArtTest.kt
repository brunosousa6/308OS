package br.os308.aaengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Capa do AA (v6): chave, limites, descarte de faixa velha, cache atômico/limitado e o fluxo completo com executores falsos. */
class AlbumArtTest {
    @get:Rule val tmp = TemporaryFolder()

    // ---- chave -------------------------------------------------------------------------------------------------------------

    @Test fun chaveIgualAoShellComHashNegativo() {
        // valores calculados com Integer.toHexString (complemento de dois, nunca "-..."); o app confere a paridade com AaMediaUi.trackKey
        assertEquals("98de5421", AlbumArtLogic.trackKey("Faixa", "Artista", 200))   // hashCode negativo
        assertEquals("2b280dde", AlbumArtLogic.trackKey("Bohemian Rhapsody", "Queen", 355))
        assertEquals("3956432", AlbumArtLogic.trackKey("A", "B", 1))
        assertFalse(AlbumArtLogic.trackKey("Faixa", "Artista", 200).startsWith("-"))
    }

    @Test fun chaveVaziaSemTituloEMudaComArtistaOuDuracao() {
        assertEquals("", AlbumArtLogic.trackKey("", "x", 1))
        assertEquals("", AlbumArtLogic.trackKey(null, null, -1))
        assertNotEquals(AlbumArtLogic.trackKey("A", "B", 1), AlbumArtLogic.trackKey("A", "C", 1))
        assertNotEquals(AlbumArtLogic.trackKey("A", "B", 1), AlbumArtLogic.trackKey("A", "B", 2))
    }

    @Test fun nomeDeArquivoEHashDaChaveSemTitulo() {
        val n = AlbumArtLogic.fileName(AlbumArtLogic.trackKey("Meu Titulo Secreto", "Artista", 10))
        assertTrue(n.matches(Regex("[0-9a-f]{16}\\.jpg")))
        assertFalse(n.contains("Titulo", ignoreCase = true))
        assertEquals(n, AlbumArtLogic.fileName(AlbumArtLogic.trackKey("Meu Titulo Secreto", "Artista", 10)))
        assertNotEquals(n, AlbumArtLogic.fileName("outra"))
    }

    // ---- limites -----------------------------------------------------------------------------------------------------------

    @Test fun tamanhoAceito() {
        assertFalse(AlbumArtLogic.acceptSize(0))
        assertTrue(AlbumArtLogic.acceptSize(1))
        assertTrue(AlbumArtLogic.acceptSize(512 * 1024))
        assertFalse(AlbumArtLogic.acceptSize(512 * 1024 + 1))
    }

    @Test fun sampleSizeAteDuzentosECinquentaESeis() {
        assertEquals(1, AlbumArtLogic.sampleSize(256, 200))
        assertEquals(2, AlbumArtLogic.sampleSize(500, 500))
        assertEquals(4, AlbumArtLogic.sampleSize(1024, 800))
        assertEquals(16, AlbumArtLogic.sampleSize(4096, 4096))
        for (w in intArrayOf(1, 100, 257, 640, 1200, 3000, 4096))
            assertTrue(w / AlbumArtLogic.sampleSize(w, w) <= AlbumArtLogic.MAX_THUMB_PX)
        assertEquals(0, AlbumArtLogic.sampleSize(0, 100))
        assertEquals(0, AlbumArtLogic.sampleSize(-1, 100))
        assertEquals(0, AlbumArtLogic.sampleSize(5000, 100))   // excessivo
    }

    // ---- ArtTracker --------------------------------------------------------------------------------------------------------

    @Test fun trackerCapaDaFaixaVelhaEDescartada() {
        val t = ArtTracker()
        val a = t.onMetadata("A", true)
        assertEquals(ArtTracker.Kind.DECODE, a.kind)
        val b = t.onMetadata("B", true)             // faixa seguinte chega antes da decodificação de A terminar
        assertEquals(ArtTracker.Kind.DECODE, b.kind)
        assertFalse(t.complete(a.token))            // A termina tarde: descartada
        assertTrue(t.complete(b.token))
        assertFalse(t.complete(b.token))            // não publica duas vezes
    }

    @Test fun trackerMetadadoSemCapaPublicaVazioImediato() {
        val t = ArtTracker()
        val a = t.onMetadata("A", true)
        val b = t.onMetadata("B", false)
        assertEquals(ArtTracker.Kind.EMPTY, b.kind)
        assertFalse(t.complete(a.token))            // a capa de A nunca vira a de B
        assertFalse(t.fail(a.token))
    }

    @Test fun trackerMesmaFaixaNaoRedecodifica() {
        val t = ArtTracker()
        val a = t.onMetadata("A", true)
        assertEquals(ArtTracker.Kind.SKIP, t.onMetadata("A", true).kind)   // pendente
        t.complete(a.token)
        assertEquals(ArtTracker.Kind.SKIP, t.onMetadata("A", true).kind)   // pronta
        val e = ArtTracker()
        assertEquals(ArtTracker.Kind.EMPTY, e.onMetadata("X", false).kind)
        assertEquals(ArtTracker.Kind.SKIP, e.onMetadata("X", false).kind)
        assertEquals(ArtTracker.Kind.DECODE, e.onMetadata("X", true).kind)  // a capa chegou depois do texto
    }

    @Test fun trackerFalhaPublicaVazioSoSeAtual() {
        val t = ArtTracker()
        val a = t.onMetadata("A", true)
        assertTrue(t.fail(a.token))
        val b = t.onMetadata("B", true)
        val c = t.onMetadata("C", true)
        assertFalse(t.fail(b.token))
        assertTrue(t.fail(c.token))
    }

    @Test fun trackerResetInvalidaTudo() {
        val t = ArtTracker()
        val a = t.onMetadata("A", true)
        t.reset()
        assertFalse(t.complete(a.token))
        assertEquals("", t.currentKey())
    }

    // ---- cache -------------------------------------------------------------------------------------------------------------

    private fun cache() = AlbumArtCache(File(tmp.root, "aa_art"))

    @Test fun escritaAtomicaSemTmpResidual() {
        val c = cache()
        val f = c.writeAtomic("k1", byteArrayOf(1, 2, 3))!!
        assertTrue(f.isFile)
        assertEquals(3L, f.length())
        assertEquals(listOf(f.name), c.dir.list()!!.toList())   // sem .tmp
        val f2 = c.writeAtomic("k1", byteArrayOf(9))!!         // sobrescreve
        assertEquals(f.name, f2.name)
        assertEquals(1L, f2.length())
    }

    @Test fun limiteDeSeisArquivosApagaOsMaisAntigosEPreservaAtual() {
        val c = cache()
        for (i in 1..9) {
            val f = c.writeAtomic("k$i", byteArrayOf(i.toByte()))!!
            f.setLastModified(1_000_000L + i * 1000L)
        }
        c.trim("k1")   // k1 é a mais antiga, mas é a faixa atual
        val left = c.dir.list()!!.toSet()
        assertEquals(6, left.size)
        assertTrue(left.contains(AlbumArtLogic.fileName("k1")))
        for (i in 7..9) assertTrue(left.contains(AlbumArtLogic.fileName("k$i")))
        assertFalse(left.contains(AlbumArtLogic.fileName("k2")))
    }

    @Test fun purgeApagaTudoInclusiveTmp() {
        val c = cache()
        c.writeAtomic("a", byteArrayOf(1))
        File(c.dir, "x.jpg.tmp").writeBytes(byteArrayOf(1))
        c.purge()
        assertEquals(0, c.dir.list()!!.size)
    }

    // ---- fluxo -------------------------------------------------------------------------------------------------------------

    private class Harness(root: File) {
        val bg = ArrayDeque<Runnable>()
        val main = ArrayDeque<Runnable>()
        val published = ArrayList<Pair<String, String>>()
        @Volatile var alive = true
        var decodes = 0
        var decoder: (ByteArray) -> ByteArray? = { it }
        val cache = AlbumArtCache(File(root, "aa_art"))
        val pipe = AlbumArtPipeline(
            cache, { decodes++; decoder(it) }, { bg.addLast(it) }, { main.addLast(it) },
            { k, p -> published.add(k to p) }, { alive },
        )
        fun runBg() { while (bg.isNotEmpty()) bg.removeFirst().run() }
        fun runMain() { while (main.isNotEmpty()) main.removeFirst().run() }
    }

    @Test fun fluxoCapaValidaPublicaCaminhoDaChave() {
        val h = Harness(tmp.root)
        h.pipe.onMetadata("kA", 3) { byteArrayOf(1, 2, 3) }
        assertTrue(h.published.isEmpty())           // nada antes da decodificação
        h.runBg(); h.runMain()
        assertEquals(1, h.published.size)
        assertEquals("kA", h.published[0].first)
        assertEquals(h.cache.fileFor("kA").absolutePath, h.published[0].second)
        assertEquals("kA", h.pipe.currentKey)
        assertEquals(h.published[0].second, h.pipe.currentPath)
    }

    @Test fun fluxoFaixaNDepoisDeN1EDescartadaENaoVazaArquivo() {
        val h = Harness(tmp.root)
        h.pipe.onMetadata("kN", 1) { byteArrayOf(1) }
        h.runBg()                                   // N decodificada e gravada, ainda não publicada
        h.pipe.onMetadata("kN1", 0) { byteArrayOf() }   // N+1 sem capa: placeholder imediato
        assertEquals(listOf("kN1" to ""), h.published)
        h.runMain()                                 // o retorno de N chega depois: descartado
        assertEquals(listOf("kN1" to ""), h.published)
        assertEquals("", h.pipe.currentPath)
        assertFalse(h.cache.fileFor("kN").exists())
    }

    @Test fun fluxoDuasCapasRapidasSoAUltimaPublica() {
        val h = Harness(tmp.root)
        h.pipe.onMetadata("k1", 1) { byteArrayOf(1) }
        h.pipe.onMetadata("k2", 1) { byteArrayOf(2) }
        h.runBg(); h.runMain()
        assertEquals(1, h.decodes)                  // a de k1 nem foi decodificada
        assertEquals(1, h.published.size)
        assertEquals("k2", h.published[0].first)
    }

    @Test fun fluxoImagemInvalidaOuGrandeViraPlaceholder() {
        val h = Harness(tmp.root)
        h.decoder = { null }
        h.pipe.onMetadata("kA", 3) { byteArrayOf(1, 2, 3) }
        h.runBg(); h.runMain()
        assertEquals(listOf("kA" to ""), h.published)
        val g = Harness(File(tmp.root, "g").also { it.mkdirs() })
        g.pipe.onMetadata("kB", 600 * 1024) { throw AssertionError("não deve ler bytes acima do limite") }
        assertEquals(listOf("kB" to ""), g.published)
        assertEquals(0, g.decodes)
        val e = Harness(File(tmp.root, "e").also { it.mkdirs() })
        e.decoder = { throw OutOfMemoryError() }
        e.pipe.onMetadata("kC", 2) { byteArrayOf(1, 2) }
        e.runBg(); e.runMain()
        assertEquals(listOf("kC" to ""), e.published)
    }

    @Test fun fluxoMesmaFaixaRepetidaNaoRedecodifica() {
        val h = Harness(tmp.root)
        h.pipe.onMetadata("kA", 1) { byteArrayOf(1) }
        h.pipe.onMetadata("kA", 1) { byteArrayOf(1) }
        h.runBg(); h.runMain()
        h.pipe.onMetadata("kA", 1) { byteArrayOf(1) }
        h.runBg(); h.runMain()
        assertEquals(1, h.decodes)
        assertEquals(1, h.published.size)
    }

    @Test fun fluxoFimDeSessaoApagaCacheENotificaVazio() {
        val h = Harness(tmp.root)
        h.pipe.onMetadata("kA", 1) { byteArrayOf(1) }
        h.runBg(); h.runMain()
        assertTrue(h.cache.fileFor("kA").exists())
        h.pipe.clear()
        assertFalse(h.cache.fileFor("kA").exists())
        assertEquals("" to "", h.published.last())
        assertEquals("", h.pipe.currentKey)
    }

    @Test fun fluxoServicoDestruidoNaoGravaNemPublica() {
        val h = Harness(tmp.root)
        h.pipe.onMetadata("kA", 1) { byteArrayOf(1) }
        h.alive = false
        h.runBg(); h.runMain()
        assertTrue(h.published.isEmpty())
        assertNull(h.cache.dir.list()?.firstOrNull())
    }

    @Test fun fluxoLimiteDeSeisArquivosAposPublicar() {
        val h = Harness(tmp.root)
        for (i in 1..9) {
            h.pipe.onMetadata("k$i", 1) { byteArrayOf(i.toByte()) }
            h.runBg(); h.runMain()
            h.cache.fileFor("k$i").setLastModified(2_000_000L + i * 1000L)
        }
        assertTrue(h.cache.dir.list()!!.size <= AlbumArtLogic.MAX_FILES)
        assertTrue(h.cache.fileFor("k9").exists())
    }
}
