package app.alphareimagined.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.LruCache
import app.alphareimagined.core.CameraSource
import app.alphareimagined.core.Exif
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Lane
import app.alphareimagined.core.Meta
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Sink
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Miniaturas y vistas previas, en memoria y en disco para que reconectar sea instantáneo. */
class Images(context: Context, private val source: () -> CameraSource?, private val learn: (Shot, Meta) -> Unit) {
    private val small = File(context.cacheDir, "mini").apply { mkdirs() }
    private val full = File(context.cacheDir, "completas").apply { mkdirs() }
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 5).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun peekMemory(shot: Shot): Bitmap? = memory["s:${shot.key}"] ?: memory["t:${shot.key}"]

    /** La miniatura que da la cámara: pequeña pero inmediata. */
    suspend fun thumb(shot: Shot): Bitmap? = withContext(Dispatchers.IO) {
        peekMemory(shot)?.let { return@withContext it }
        val f = File(small, hash(shot.key))
        val bytes = if (f.exists()) f.readBytes() else source()?.thumb(shot)?.also { f.writeBytes(it) }
        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let { trimBars(it, shot) }?.also { memory.put("t:${shot.key}", it) }
    }

    /** Versión nítida para la rejilla. Solo con cable, donde podemos leer trozos sueltos. */
    suspend fun sharp(shot: Shot): Bitmap? = withContext(Dispatchers.IO) {
        memory["s:${shot.key}"]?.let { return@withContext it }
        val f = File(small, hash(shot.key) + "s")
        val b = if (f.exists()) BitmapFactory.decodeFile(f.path) else embedded(shot, 420)?.also { bmp ->
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 84, it) }
        }
        b?.also { memory.put("s:${shot.key}", it) }
    }

    /** La vista previa de 1616 px que Sony incrusta en cada JPG y ARW. */
    private suspend fun embedded(shot: Shot, target: Int): Bitmap? {
        val s = source()?.takeIf { it.canPeek && shot.kind != Kind.VIDEO } ?: return null
        val head = s.peek(shot, 0, minOf(HEAD.toLong(), shot.size).toInt()) ?: return null
        val info = Exif.parse(head) ?: return null
        learn(shot, info.meta)
        val p = info.preview ?: return null
        val jpg = if (p.offset + p.size <= head.size) head.copyOfRange(p.offset.toInt(), p.offset.toInt() + p.size)
        else s.peek(shot, p.offset, p.size) ?: return null
        return decode(jpg, target, info.meta.orientation)
    }

    fun hasFull(shot: Shot): File? = File(full, hash(shot.key)).takeIf { it.exists() && (shot.size <= 0 || it.length() == shot.size) }

    /** Imagen para verla a pantalla completa; sin cable hay que bajarla entera (y se aprovecha al descargar). */
    suspend fun large(shot: Shot, progress: (Float) -> Unit): Bitmap? = withContext(Dispatchers.IO) {
        embedded(shot, 1620)?.let { return@withContext it }
        val f = hasFull(shot) ?: run {
            val target = File(full, hash(shot.key))
            val tmp = File(full, target.name + ".tmp")
            try {
                tmp.outputStream().use { out ->
                    var got = 0L
                    var total = shot.size
                    (source() ?: return@withContext null).fetch(shot, object : Sink {
                        override fun begin(t: Long) { if (t > 0) total = t }
                        override fun write(buf: ByteArray, off: Int, len: Int) {
                            out.write(buf, off, len); got += len
                            if (total > 0) progress(got.toFloat() / total)
                        }
                    }, Lane.Priority.OPEN)
                }
                tmp.renameTo(target)
            } finally {
                tmp.delete()
            }
            trimDisk()
            target
        }
        file(f, shot)
    }

    private fun file(f: File, shot: Shot): Bitmap? {
        val head = ByteArray(minOf(HEAD.toLong(), f.length()).toInt())
        RandomAccessFile(f, "r").use { r ->
            r.readFully(head)
            val info = Exif.parse(head)
            info?.let { learn(shot, it.meta) }
            if (shot.kind == Kind.RAW) {
                val p = info?.preview ?: return null
                val jpg = ByteArray(p.size)
                r.seek(p.offset); r.readFully(jpg)
                return decode(jpg, 1620, info.meta.orientation)
            }
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            o.inSampleSize = sample(maxOf(o.outWidth, o.outHeight), 2600)
            o.inJustDecodeBounds = false
            return BitmapFactory.decodeFile(f.path, o)?.let { turn(it, info?.meta?.orientation ?: 1) }
        }
    }

    private fun decode(jpg: ByteArray, target: Int, orientation: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpg, 0, jpg.size, o)
        o.inSampleSize = sample(maxOf(o.outWidth, o.outHeight), target)
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(jpg, 0, jpg.size, o)?.let { turn(it, orientation) }
    }

    private fun sample(size: Int, target: Int): Int { var s = 1; while (size / (s * 2) >= target * 0.8) s *= 2; return s }

    private fun turn(b: Bitmap, orientation: Int): Bitmap {
        val deg = when (orientation) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> return b }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg) }, true)
    }

    /** Sony mete fotos 3:2 y vídeos 16:9 en miniaturas 4:3 con barras negras: se las quitamos. */
    private fun trimBars(b: Bitmap, shot: Shot): Bitmap {
        val portrait = b.height > b.width
        val long = maxOf(b.width, b.height); val short = minOf(b.width, b.height)
        if (abs(long / short.toFloat() - 4 / 3f) > .02f) return b
        fun dark(at: Int): Boolean {
            var sum = 0
            for (i in 0 until 16) {
                val q = i * (long - 1) / 15
                val c = if (portrait) b.getPixel(at, q) else b.getPixel(q, at)
                sum += (c shr 16 and 255) + (c shr 8 and 255) + (c and 255)
            }
            return sum < 16 * 3 * 14
        }
        if (!dark(1) || !dark(short - 2)) return b
        val ratio = if (shot.width > 0 && shot.height > 0) maxOf(shot.width, shot.height) / minOf(shot.width, shot.height).toFloat()
        else if (shot.kind == Kind.VIDEO) 16 / 9f else 3 / 2f
        val inner = (long / ratio).toInt().coerceIn(short / 2, short)
        val off = (short - inner + 1) / 2
        val keep = short - off * 2
        return if (portrait) Bitmap.createBitmap(b, off, 0, keep, long) else Bitmap.createBitmap(b, 0, off, long, keep)
    }

    private fun trimDisk() {
        var used = 0L
        for (f in full.listFiles().orEmpty().sortedByDescending { it.lastModified() }) {
            used += f.length()
            if (used > 400L shl 20) f.delete()
        }
    }

    private fun files() = listOf(small, full).flatMap { it.listFiles()?.toList().orEmpty() }
    fun diskSize(): Long = files().sumOf { it.length() }
    fun clear() {
        files().forEach { it.delete() }
        memory.evictAll()
    }

    private fun hash(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object { const val HEAD = 128 * 1024 }
}
