package app.alphareimagined.data

import app.alphareimagined.core.say
import app.alphareimagined.core.Told
import app.alphareimagined.core.SuspectError
import java.nio.ByteBuffer
import java.io.InputStream
import app.alphareimagined.core.Trace
import app.alphareimagined.core.Inspector
import kotlin.math.ceil
import kotlin.concurrent.thread
import java.io.OutputStream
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
import app.alphareimagined.core.crispness
import java.io.DataInputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Miniaturas y vistas previas, en memoria y en disco para que reconectar sea instantáneo. */
class Images(context: Context, private val source: () -> CameraSource?, private val learn: (Shot, Meta) -> Unit) {
    private val small = File(context.cacheDir, "mini3").apply { mkdirs() }
    private val full = File(context.cacheDir, "enteras").apply { mkdirs() }
    // Hasta la 1.3 la caché podía guardar fotos a medias.
    init { thread(isDaemon = true) { for (old in listOf("mini", "mini2", "completas")) File(context.cacheDir, old).deleteRecursively() } }

    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 5).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun peekMemory(shot: Shot): Bitmap? = memory["s:${shot.key}"] ?: memory["t:${shot.key}"]

    /** La miniatura que da la cámara: pequeña pero inmediata. */
    suspend fun thumb(shot: Shot, priority: Lane.Priority = Lane.Priority.BROWSE): Bitmap? = withContext(Dispatchers.IO) {
        peekMemory(shot)?.let { return@withContext it }
        val f = File(small, hash(shot.key))
        // El primer byte es el giro; detrás va la miniatura tal cual.
        val old = if (f.exists()) f.readBytes() else null
        val raw = old ?: source()?.thumb(shot, priority)?.let { byteArrayOf(it.turn.toByte()) + it.bytes } ?: return@withContext null
        // Solo se guarda lo que se puede ver.
        val b = if (raw.size > 1) BitmapFactory.decodeByteArray(raw, 1, raw.size - 1) else null
        if (b == null) { f.delete(); return@withContext null }
        if (old == null) keep(f) { it.write(raw) }
        upright(trimBars(b, shot), raw[0].toInt()).also {
            // Lo que se mira de fondo no echa de la memoria lo que hay en pantalla.
            if (priority != Lane.Priority.IDLE) memory.put("t:${shot.key}", it)
        }
    }

    /** Versión nítida para la rejilla. Solo con cable, donde podemos leer trozos sueltos. */
    suspend fun sharp(shot: Shot): Bitmap? = withContext(Dispatchers.IO) {
        memory["s:${shot.key}"]?.let { return@withContext it }
        val f = File(small, hash(shot.key) + "s")
        val b = if (f.exists()) BitmapFactory.decodeFile(f.path) else embedded(shot, 420)?.also { bmp ->
            keep(f) { bmp.compress(Bitmap.CompressFormat.JPEG, 84, it) }
        }
        b?.also { memory.put("s:${shot.key}", it) }
    }

    /** Aparece en la caché entera o no aparece: nadie puede leerla a medio escribir. */
    private fun keep(f: File, write: (OutputStream) -> Unit) {
        val tmp = File.createTempFile("mini", ".tmp", small)
        try { tmp.outputStream().use(write); tmp.renameTo(f) } finally { tmp.delete() }
    }

    /** Tamaño de bloque con el que ya ha llegado entera alguna vista previa. */
    @Volatile private var proven = -1

    /** La vista previa de 1616 px que Sony incrusta en cada JPG y ARW. */
    private suspend fun embedded(shot: Shot, target: Int, priority: Lane.Priority = Lane.Priority.BROWSE): Bitmap? {
        val s = source()?.takeIf { shot.kind != Kind.VIDEO } ?: return null
        while (s.canPeek) {
            val grain = s.grain
            val head = s.peek(shot, 0, minOf(HEAD.toLong(), shot.size).toInt(), priority) ?: return null
            val info = Exif.parse(head) ?: return null
            learn(shot, info.meta)
            val p = info.preview ?: return null
            val jpg = if (p.offset + p.size <= head.size) head.copyOfRange(p.offset.toInt(), p.offset.toInt() + p.size)
            else s.peek(shot, p.offset, p.size, priority) ?: return null
            val b = decode(jpg, target, info.meta.orientation)
            // Solo vale si se ve hasta la última fila.
            if (b != null) { proven = grain; return b }
            val tail = jpg.last(); val same = jpg.size - 1 - jpg.indexOfLast { it != tail }
            Trace.add("${shot.name}: preview of ${p.size} bytes at ${p.offset} is cut. Starts ${"%02X%02X".format(jpg[0], jpg[1])}, last $same bytes are ${"%02X".format(tail)}")
            // Si otras han llegado bien leyendo igual, el problema es de esta foto y no de cómo se lee.
            if (proven == grain || !s.doubt(grain)) return null
        }
        return null
    }

    /** Cómo de nítida es, medido en la vista previa grande. null si la cámara no la da. */
    suspend fun crisp(shot: Shot): Float? = withContext(Dispatchers.IO) {
        embedded(shot, 1620, Lane.Priority.IDLE)?.let(::crisp)
    }

    private fun crisp(b: Bitmap): Float {
        val row = IntArray(b.width); val gray = ByteArray(b.width * b.height)
        for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            for (x in row.indices) { val c = row[x]; gray[y * b.width + x] = ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29 shr 8).toByte() }
        }
        return crispness(gray, b.width, b.height)
    }

    // Lo mismo con archivos que ya están en el móvil. Aquí no hay cámara a la que esperar.

    private fun slice(open: () -> InputStream, at: Long, size: Int): ByteArray? = open().use { i ->
        var left = at
        while (left > 0) { val n = i.skip(left); if (n <= 0) return null; left -= n }
        ByteArray(size).takeIf { runCatching { DataInputStream(i).readFully(it) }.isSuccess }
    }

    /** La miniatura que lleva dentro, tratada igual que las de la cámara: así las huellas de unas y otras se pueden comparar. */
    fun thumbOf(shot: Shot, head: ByteArray, open: () -> InputStream): Bitmap? {
        val e = Exif.parse(head)
        val t = e?.thumb?.let { p -> if (p.offset + p.size <= head.size) head.copyOfRange(p.offset.toInt(), p.offset.toInt() + p.size) else slice(open, p.offset, p.size) }
        val b = t?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: return pictureOf(shot.kind, 420, open)
        return upright(trimBars(b, shot), e?.meta?.orientation ?: 1)
    }

    /** La foto, reducida a unos [target] píxeles de largo. De un RAW, su vista previa. */
    fun pictureOf(kind: Kind, target: Int, open: () -> InputStream): Bitmap? = runCatching {
        val head = slice(open, 0, HEAD) ?: open().use { it.readBytes() }
        val e = Exif.parse(head); val turn = e?.meta?.orientation ?: 1
        if (kind == Kind.RAW) return e?.preview?.let { p -> slice(open, p.offset, p.size) }?.let { decode(it, target, turn) }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = sample(maxOf(o.outWidth, o.outHeight), target); o.inJustDecodeBounds = false
        open().use { BitmapFactory.decodeStream(it, null, o) }?.let { turn(it, turn) }
    }.getOrNull()

    fun crispOf(kind: Kind, open: () -> InputStream): Float? = pictureOf(kind, 1620, open)?.let(::crisp)

    fun hasFull(shot: Shot): File? = File(full, hash(shot.key)).takeIf { it.exists() && (shot.size <= 0 || it.length() == shot.size) }

    /** Imagen para verla a pantalla completa; sin cable hay que bajarla entera (y se aprovecha al descargar). */
    suspend fun large(shot: Shot, progress: (Float) -> Unit): Bitmap? = withContext(Dispatchers.IO) {
        embedded(shot, 1620)?.let { return@withContext it }
        val f = hasFull(shot) ?: run {
            val target = File(full, hash(shot.key))
            val tmp = File(full, target.name + ".tmp")
            var before = -1L
            try {
                for (go in 0..2) {
                    val s = source() ?: return@withContext null
                    val look = Inspector(shot.kind)
                    val why = try {
                        tmp.outputStream().use { out ->
                            var got = 0L
                            var total = shot.size
                            s.fetch(shot, object : Sink {
                                override fun begin(t: Long) { if (t > 0) total = t }
                                override fun coming(n: Int) { if (total > 0) progress((got + n).toFloat() / total) }
                                override fun write(buf: ByteArray, off: Int, len: Int) {
                                    out.write(buf, off, len); look.feed(buf, off, len); got += len
                                    if (total > 0) progress(got.toFloat() / total)
                                }
                            }, Lane.Priority.OPEN)
                        }
                        look.verdict()
                    } catch (e: SuspectError) { e.why }
                    if (why == null || look.checksum == before) break
                    Trace.add("${shot.name}: $why. Requesting it again")
                    if (go == 2) throw Told(say.incomplete(shot.name))
                    before = look.checksum
                    s.distrust()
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
        if (padded(jpg)) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpg, 0, jpg.size, o)
        o.inSampleSize = sample(maxOf(o.outWidth, o.outHeight), target)
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(jpg, 0, jpg.size, o)?.takeIf { !it.cut() }?.let { turn(it, orientation) }
    }

    private fun sample(size: Int, target: Int): Int { var s = 1; while (size / (s * 2) >= target * 0.8) s *= 2; return s }

    /**
     * Relleno en lugar de foto. Dentro de un JPG no puede haber varios FF seguidos. Los ceros sí salen, en zonas lisas
     * como un cielo negro: solo delatan un hueco si además falta la marca de final.
     */
    private fun padded(jpg: ByteArray): Boolean {
        var run = 0
        var zeros = false
        for (i in 1 until jpg.size) {
            if (jpg[i] != jpg[i - 1]) { run = 0; continue }
            run++
            if (jpg[i] == 0xFF.toByte() && run >= 16) return true
            if (jpg[i] == 0.toByte() && run >= 1024) zeros = true
        }
        val ended = jpg.size > 2 && jpg[jpg.size - 2] == 0xFF.toByte() && jpg[jpg.size - 1] == 0xD9.toByte()
        return zeros && !ended
    }

    /** Gira solo si hace falta: hay cámaras que dan ya de pie la miniatura de una foto vertical. */
    private fun upright(b: Bitmap, orientation: Int) = if (orientation in 5..8 && b.height > b.width) b else turn(b, orientation)

    /** Una foto guardada, vista de principio a fin: si le falta un trozo, false. */
    fun sound(kind: Kind, open: () -> InputStream): Boolean {
        val look = Inspector(kind)
        open().use { i -> val b = ByteArray(256 * 1024); while (true) { val n = i.read(b); if (n < 0) break; look.feed(b, 0, n) } }
        val why = look.verdict()
        if (look.holed) return false
        if (kind == Kind.RAW) {
            if (why == null) return true
            // Que no acabe donde se esperaba es una sospecha. La prueba es que la vista previa no se vea entera.
            return open().use { i ->
                val d = DataInputStream(i); val head = ByteArray(HEAD)
                if (runCatching { d.readFully(head) }.isFailure) return false
                val p = Exif.parse(head)?.preview ?: return true
                val jpg = ByteArray(p.size)
                val inside = (head.size - p.offset).coerceIn(0L, p.size.toLong()).toInt()
                if (inside > 0) head.copyInto(jpg, 0, p.offset.toInt(), p.offset.toInt() + inside)
                else { var skip = p.offset - head.size; while (skip > 0) { val n = d.skip(skip); if (n <= 0) return false; skip -= n } }
                runCatching { d.readFully(jpg, inside, p.size - inside) }.isSuccess && decode(jpg, 420, 1) != null
            }
        }
        val b = open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 16 }) } ?: return false
        return !b.cut()
    }

    private fun turn(b: Bitmap, orientation: Int): Bitmap = b.turned(orientation)

    /** Sony mete las fotos 3:2, 16:9 y 1:1 en miniaturas 4:3 con barras negras. Se miden y se quitan. */
    private fun trimBars(b: Bitmap, shot: Shot): Bitmap {
        val long = maxOf(b.width, b.height); val short = minOf(b.width, b.height)
        if (abs(long / short.toFloat() - 4 / 3f) > .02f) return b
        val tall = b.height > b.width
        // Una línea es barra si es negra del todo, no solo oscura.
        fun black(at: Int, along: Boolean): Boolean {
            val n = if (along) long else short
            for (i in 0 until 24) {
                val q = i * (n - 1) / 23
                val c = if (along != tall) b.getPixel(q, at) else b.getPixel(at, q)
                if (maxOf(c shr 16 and 255, c shr 8 and 255, c and 255) > 26) return false
            }
            return true
        }
        fun bars(size: Int, along: Boolean): Int { var n = 0; while (n < size / 6 && black(n, along) && black(size - 1 - n, along)) n++; return n }
        val known = if (shot.width > 0 && shot.height > 0) maxOf(shot.width, shot.height) / minOf(shot.width, shot.height).toFloat() else null
        val found = bars(short, true)
        // De las proporciones que hay en una Sony, la que encaja con las barras que se ven.
        // El borde se mancha un poco al comprimir: basta con pasar de la mitad entre 3:2 (un 5,5 %) y 16:9 (un 12,5 %).
        val ratio = known ?: if (found > short * .072f) 16 / 9f else 3 / 2f
        if (ratio != null && ratio > 1.4f && found > 2) {
            val off = ceil((short - long / ratio) / 2).toInt().coerceIn(0, short / 4)
            return if (tall) Bitmap.createBitmap(b, off, 0, short - off * 2, long) else Bitmap.createBitmap(b, 0, off, long, short - off * 2)
        }
        val side = bars(long, false)
        if (side < long / 8 - 1) return b
        val off = (long - short + 1) / 2
        return if (tall) Bitmap.createBitmap(b, 0, off, short, long - off * 2) else Bitmap.createBitmap(b, off, 0, long - off * 2, short)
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

/** true si el archivo se acabó antes que la foto: Android deja las filas que faltan vacías, sin color ni opacidad. */
internal fun Bitmap.cut(): Boolean {
    if (config != Bitmap.Config.ARGB_8888) return false
    val row = Bitmap.createBitmap(this, 0, height - 1, width, 1)
    val raw = ByteArray(row.rowBytes)
    row.copyPixelsToBuffer(ByteBuffer.wrap(raw))
    return raw.all { it == 0.toByte() }
}

/** La foto derecha, según el giro que apunta la cámara. */
internal fun Bitmap.turned(orientation: Int): Bitmap {
    val deg = when (orientation) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> return this }
    return Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(deg) }, true)
}
