package app.alphareimagined.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.alphareimagined.core.Trace
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

/** Comprime los JPG al guardarlos. Nunca toca RAW ni vídeo, y ante cualquier duda deja el original. */
object Squeeze {
    const val ORIGINAL = 100
    /** De menos a más compresión. El primero es el archivo de la cámara, byte a byte. */
    val STEPS = listOf(ORIGINAL, 95, 90, 85, 80, 75, 70, 60, 50)

    /** Escribe [src] en [out] con calidad [quality] y sus datos de disparo. false si no se ha podido: no se ha escrito nada. */
    fun jpeg(src: File, out: OutputStream, quality: Int): Boolean {
        val small = try {
            val b = BitmapFactory.decodeFile(src.path) ?: return false
            if (b.cut()) return false
            ByteArrayOutputStream((src.length() / 2).toInt()).also { b.compress(Bitmap.CompressFormat.JPEG, quality, it); b.recycle() }.toByteArray()
        } catch (_: OutOfMemoryError) {
            return false
        }
        val exif = exif(src) ?: return false
        if (small.size + exif.size >= src.length()) return false
        out.write(small, 0, 2)
        out.write(exif)
        // Detrás del EXIF, lo comprimido sin su cabecera JFIF, que sobra.
        var at = 2
        if (small[2] == 0xFF.toByte() && small[3] == 0xE0.toByte()) at += 2 + ((small[4].toInt() and 0xFF shl 8) or (small[5].toInt() and 0xFF))
        out.write(small, at, small.size - at)
        return true
    }

    /** El tramo EXIF tal cual: objetivo, exposición, fecha, giro, GPS y la miniatura. */
    private fun exif(f: File): ByteArray? = f.inputStream().buffered().use { i ->
        if (i.read() != 0xFF || i.read() != 0xD8) return null
        while (true) {
            if (i.read() != 0xFF) return null
            val m = i.read()
            if (m == 0xDA || m < 0) return null
            val hi = i.read(); val lo = i.read()
            val body = ByteArray((hi shl 8 or lo) - 2)
            if (java.io.DataInputStream(i).runCatching { readFully(body) }.isFailure) return null
            if (m == 0xE1 && body.size > 6 && String(body, 0, 4, Charsets.US_ASCII) == "Exif") return byteArrayOf(0xFF.toByte(), 0xE1.toByte(), hi.toByte(), lo.toByte()) + body
        }
        @Suppress("UNREACHABLE_CODE") null
    }

    /** Trozos de una foto tuya para enseñar qué hace cada nivel antes de elegirlo. */
    class Sample(val size: Long, private val pixels: Long, private val tiles: List<Bitmap>) {
        class Look(val size: Long, val crop: Bitmap)
        fun at(quality: Int): Look {
            if (quality == ORIGINAL) return Look(size, tiles[0])
            var bytes = 0L
            var crop = tiles[0]
            for ((i, t) in tiles.withIndex()) {
                val j = ByteArrayOutputStream().also { t.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
                // Cada trozo lleva sus propias tablas, que en la foto entera solo van una vez.
                bytes += (j.size - 620).coerceAtLeast(0)
                if (i == 0) crop = BitmapFactory.decodeByteArray(j, 0, j.size) ?: crop
            }
            return Look((bytes * pixels / tiles.sumOf { it.width.toLong() * it.height } + 40_000).coerceAtMost(size), crop)
        }
    }

    private const val TILE = 512

    fun sample(context: Context, uri: String): Sample? = runCatching {
        val u = Uri.parse(uri)
        val size = context.contentResolver.openAssetFileDescriptor(u, "r")!!.use { it.length }
        val b = context.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it) } ?: return null
        if (b.width < TILE * 3 || b.height < TILE * 3) return null
        val tiles = listOf(.5f to .5f, .2f to .25f, .8f to .3f, .3f to .78f, .75f to .8f).map { (x, y) ->
            // Copias sueltas: la foto entera se suelta enseguida.
            Bitmap.createBitmap(b, (b.width * x - TILE / 2).toInt(), (b.height * y - TILE / 2).toInt(), TILE, TILE)
        }
        Sample(size, b.width.toLong() * b.height, tiles).also { b.recycle() }
    }.onFailure { Trace.add("Compression sample: ${it.javaClass.simpleName} ${it.message}") }.getOrNull()
}
