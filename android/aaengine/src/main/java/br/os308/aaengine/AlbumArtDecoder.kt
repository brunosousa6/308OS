package br.os308.aaengine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/**
 * Reduz a capa recebida do telefone a uma miniatura JPEG (<= [AlbumArtLogic.MAX_THUMB_PX] px). Roda só na thread "aa-art":
 * primeiro lê as dimensões (inJustDecodeBounds), rejeita o que for inválido/excessivo, decodifica com inSampleSize e recomprime.
 * Qualquer falha devolve null (placeholder no Shell).
 */
object AlbumArtDecoder {
    fun toThumbnailJpeg(src: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(src, 0, src.size, bounds)
        val sample = AlbumArtLogic.sampleSize(bounds.outWidth, bounds.outHeight)
        if (sample == 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565   // metade da memória; capa é opaca na prática
        }
        val bmp = BitmapFactory.decodeByteArray(src, 0, src.size, opts) ?: return null
        try {
            val out = ByteArrayOutputStream(32 * 1024)
            return if (bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)) out.toByteArray() else null
        } finally {
            bmp.recycle()
        }
    }
}
