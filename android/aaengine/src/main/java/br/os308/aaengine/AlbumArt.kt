package br.os308.aaengine

import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Capa do álbum do Android Auto (Cockpit V3, v6): regras puras (sem Android), testáveis na JVM. A capa chega no MediaMetaData
 * (album_art), é reduzida a uma miniatura (<= 256 px) e gravada no cache privado; só o CAMINHO atravessa o Binder
 * (IAaEngineCallback.onAlbumArt), amarrado à chave da faixa. Nada aqui lê rede nem usa o título como nome de arquivo.
 */
object AlbumArtLogic {
    /** Bytes de capa acima disto são rejeitados sem decodificar (a transação do telefone não deve passar de poucas centenas de KB). */
    const val MAX_BYTES = 512 * 1024
    /** Maior lado da miniatura gravada. */
    const val MAX_THUMB_PX = 256
    /** Lado máximo aceito na imagem de origem (bomba de descompressão). */
    const val MAX_SOURCE_PX = 4096
    /** Arquivos mantidos no cache (os mais antigos saem primeiro). */
    const val MAX_FILES = 6

    /**
     * Chave estável da faixa. DEVE ser igual a br.os308.shell.widget.AaMediaUi.trackKey (o Shell só aceita a capa cuja chave é a
     * da faixa atual): hash de título+artista+duração em hexa de 32 bits; "" sem título.
     */
    fun trackKey(title: String?, artist: String?, durationSec: Int): String {
        if (title.isNullOrEmpty()) return ""
        val t = title + "\u0001" + (artist ?: "") + "\u0001" + durationSec
        return java.lang.Integer.toHexString(t.hashCode())
    }

    /** O tamanho em bytes da capa recebida é aceitável (> 0 e <= [MAX_BYTES])? */
    fun acceptSize(bytes: Int): Boolean = bytes in 1..MAX_BYTES

    /** inSampleSize (potência de 2) para a miniatura caber em [MAX_THUMB_PX]; 0 = dimensões inválidas/excessivas (rejeitar). */
    fun sampleSize(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0 || width > MAX_SOURCE_PX || height > MAX_SOURCE_PX) return 0
        var s = 1
        while (maxOf(width, height) / s > MAX_THUMB_PX) s = s shl 1
        return s
    }

    /** Nome do arquivo: hash da chave (nunca título/artista). */
    fun fileName(key: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(20)
        for (i in 0 until 8) sb.append(String.format("%02x", d[i].toInt() and 0xFF))
        return sb.append(".jpg").toString()
    }
}

/**
 * Decide, por faixa, se a capa deve ser decodificada, publicada vazia ou ignorada, e descarta o resultado de uma faixa que já foi
 * substituída ("token" = geração). Sincronizado: o decodificador roda em outra thread; a decisão final é sempre a da main.
 */
class ArtTracker {
    enum class Kind { SKIP, EMPTY, DECODE }
    class Decision(val kind: Kind, val token: Long)

    private enum class St { NONE, EMPTY, PENDING, READY }

    private var key = ""
    private var token = 0L
    private var st = St.NONE

    @Synchronized fun currentKey(): String = key

    /** Metadado da faixa [newKey]; [hasArt] = capa aceitável presente. */
    @Synchronized fun onMetadata(newKey: String, hasArt: Boolean): Decision {
        if (newKey != key) {
            key = newKey
            token++
            if (newKey.isEmpty() || !hasArt) { st = St.EMPTY; return Decision(Kind.EMPTY, token) }
            st = St.PENDING
            return Decision(Kind.DECODE, token)
        }
        // mesma faixa: não decodifica de novo, salvo se antes não havia capa e agora há
        if (st == St.EMPTY && hasArt && newKey.isNotEmpty()) {
            token++
            st = St.PENDING
            return Decision(Kind.DECODE, token)
        }
        if (st == St.NONE) { st = St.EMPTY; return Decision(Kind.EMPTY, token) }
        return Decision(Kind.SKIP, token)
    }

    @Synchronized fun isCurrent(t: Long): Boolean = t == token && st == St.PENDING

    /** Decodificação concluída: true = ainda é a faixa atual (publicar); false = descartar. */
    @Synchronized fun complete(t: Long): Boolean {
        if (!isCurrent(t)) return false
        st = St.READY
        return true
    }

    /** Falhou: true = era a atual (publicar caminho vazio). */
    @Synchronized fun fail(t: Long): Boolean {
        if (!isCurrent(t)) return false
        st = St.EMPTY
        return true
    }

    @Synchronized fun reset() { key = ""; token++; st = St.NONE }
}

/** Cache de miniaturas em [dir] (cacheDir/aa_art): escrita atômica (tmp + rename), no máximo [AlbumArtLogic.MAX_FILES] arquivos. */
class AlbumArtCache(val dir: File) {
    fun fileFor(key: String): File = File(dir, AlbumArtLogic.fileName(key))

    /** Grava [jpeg] para [key]; null em falha. Nunca deixa arquivo parcial no nome final. */
    fun writeAtomic(key: String, jpeg: ByteArray): File? {
        try {
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) return null
            val dst = fileFor(key)
            val tmp = File(dir, dst.name + ".tmp")
            FileOutputStream(tmp).use { it.write(jpeg); it.flush() }
            if (!tmp.renameTo(dst)) { dst.delete(); if (!tmp.renameTo(dst)) { tmp.delete(); return null } }
            return dst
        } catch (_: Exception) {
            return null
        }
    }

    /** Apaga os mais antigos até restarem [AlbumArtLogic.MAX_FILES]; nunca apaga o arquivo de [keepKey]. */
    fun trim(keepKey: String) {
        val files = (dir.listFiles { f -> f.name.endsWith(".jpg") } ?: return).sortedWith(compareBy({ it.lastModified() }, { it.name }))
        val keep = if (keepKey.isEmpty()) "" else AlbumArtLogic.fileName(keepKey)
        var excess = files.size - AlbumArtLogic.MAX_FILES
        for (f in files) {
            if (excess <= 0) break
            if (f.name == keep) continue
            if (f.delete()) excess--
        }
    }

    /** Apaga tudo (fim de sessão, IDLE, onDestroy, órfãos de um :aa morto), inclusive .tmp. */
    fun purge() {
        dir.listFiles()?.forEach { try { it.delete() } catch (_: Exception) {} }
    }

    /** Apaga o arquivo de [key] se ele não for o da faixa atual [currentKey]. */
    fun deleteIfNotCurrent(key: String, currentKey: String) {
        if (key != currentKey) try { fileFor(key).delete() } catch (_: Exception) {}
    }
}

/**
 * Fluxo da capa: metadado (main) -> decodificação em thread própria -> volta à main -> descarta se a faixa mudou -> [publish].
 * [runBg] executa fora da thread do leitor AAP; [runMain] volta à main (RemoteCallbackList não admite broadcasts concorrentes).
 * [decode] devolve a miniatura JPEG (ou null se inválida). [publish] (main): path "" = sem capa (placeholder).
 */
class AlbumArtPipeline(
    private val cache: AlbumArtCache,
    private val decode: (ByteArray) -> ByteArray?,
    private val runBg: (Runnable) -> Unit,
    private val runMain: (Runnable) -> Unit,
    private val publish: (key: String, path: String) -> Unit,
    private val alive: () -> Boolean = { true },
) {
    /** Par chave+caminho publicado, imutável: o replay no registerCallback (thread Binder) lê UMA referência e nunca mistura chaves. */
    class ArtRef(val key: String, val path: String)

    private val tracker = ArtTracker()
    @Volatile var current = ArtRef("", "")
        private set
    val currentKey: String get() = current.key
    val currentPath: String get() = current.path

    /** Main. [artSize] = bytes da capa recebida (0 = sem capa); [artBytes] só é chamado se o tamanho for aceitável. */
    fun onMetadata(key: String, artSize: Int, artBytes: () -> ByteArray) {
        val ok = AlbumArtLogic.acceptSize(artSize)
        val d = tracker.onMetadata(key, ok)
        when (d.kind) {
            ArtTracker.Kind.SKIP -> {}
            ArtTracker.Kind.EMPTY -> setAndPublish(key, "")
            ArtTracker.Kind.DECODE -> {
                current = ArtRef(key, "")
                val bytes = artBytes()
                val token = d.token
                runBg(Runnable { work(key, token, bytes) })
            }
        }
    }

    private fun work(key: String, token: Long, bytes: ByteArray) {
        if (!alive() || !tracker.isCurrent(token)) return   // faixa já trocada: nem decodifica
        val jpeg = try { decode(bytes) } catch (_: Throwable) { null }   // OutOfMemoryError incluso: sem capa, nunca derruba o :aa
        var file: java.io.File? = null
        if (jpeg != null && alive() && tracker.isCurrent(token)) file = cache.writeAtomic(key, jpeg)
        val written = file
        runMain(Runnable {
            if (!alive()) { written?.delete(); return@Runnable }
            if (written != null && tracker.complete(token)) {
                setAndPublish(key, written.absolutePath)
                cache.trim(key)
            } else {
                if (written != null) cache.deleteIfNotCurrent(key, tracker.currentKey())   // chegou depois da faixa seguinte
                if (tracker.fail(token)) setAndPublish(key, "")
            }
        })
    }

    private fun setAndPublish(key: String, path: String) {
        current = ArtRef(key, path)
        publish(key, path)
    }

    /** Fim de sessão/IDLE (main): apaga o cache, esquece a faixa e avisa o Shell (caminho vazio). */
    fun clear() {
        reset()
        publish("", "")
    }

    /** onCreate/onDestroy: apaga tudo sem notificar. */
    fun reset() {
        tracker.reset()
        current = ArtRef("", "")
        cache.purge()
    }
}
