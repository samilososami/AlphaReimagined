package app.alphareimagined.film

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Rushes
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import java.io.Closeable
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking

/**
 * Un vídeo del móvil. [width] y [height] son los de la imagen guardada, sin girar; [turn], los grados que hay que girarla. [told]
 * es la curva que dice el propio archivo, si la dice.
 */
data class Clip(
    val uri: Uri, val name: String, val size: Long, val width: Int, val height: Int, val turn: Int, val duration: Long, val fps: Float, val mime: String,
    val signal: Signal, val told: Gamma?, val taken: Long = 0, val place: Pair<Float, Float>? = null,
) {
    val upright get() = turn % 180 != 0
    /** Como se ve, ya girada. */
    val wide get() = if (upright) height else width
    val tall get() = if (upright) width else height
    val rate get() = if (duration > 0) (size * 8_000_000.0 / duration).toLong() else 0L
    /** Mover esto con soltura no lo hace cualquier móvil: conviene editar sobre una copia ligera. */
    val heavy get() = minOf(width, height) > 1100 || rate > 60_000_000 || size > 600_000_000 || signal.deep

    companion object {
        fun open(context: Context, uri: Uri): Clip {
            val cr = context.contentResolver
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"; var size = 0L
            runCatching { cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { it.getString(0)?.let { n -> name = n }; size = it.getLong(1) } } }
            // El selector de Android le cambia el nombre por un número. Si el vídeo lo bajó la app, se puede preguntar por el suyo.
            if (Regex("\\d+\\.\\w+").matches(name)) runCatching {
                cr.query(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, name.substringBefore('.').toLong()), arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && (size == 0L || it.getLong(1) == size)) it.getString(0)?.let { n -> name = n } }
            }
            val told = runCatching {
                cr.openFileDescriptor(uri, "r")!!.use { f ->
                    FileInputStream(f.fileDescriptor).channel.use { c ->
                        size = c.size()
                        runBlocking { Rushes.gamma(size) { at, n -> val b = ByteBuffer.allocate(n); while (b.hasRemaining() && c.read(b, at + b.position()) > 0) Unit; b.array().copyOf(b.position()) } }
                    }
                }
            }.getOrNull()
            val x = MediaExtractor()
            try {
                x.setDataSource(context, uri, null)
                val f = x.track("video/") ?: throw Told(say.clipNoVideo)
                val turn = f.int(MediaFormat.KEY_ROTATION) ?: 0
                val r = MediaMetadataRetriever()
                var taken = 0L; var place: Pair<Float, Float>? = null; var fps = f.number(MediaFormat.KEY_FRAME_RATE)
                try {
                    r.setDataSource(context, uri)
                    taken = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.let(::date) ?: 0L
                    place = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.let { Regex("([+-][0-9.]+)([+-][0-9.]+)").find(it) }?.let { (it.groupValues[1].toFloatOrNull() ?: return@let null) to (it.groupValues[2].toFloatOrNull() ?: return@let null) }
                    if (fps <= 0) fps = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toFloatOrNull() ?: 0f) / ((r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toFloatOrNull() ?: 0f) / 1000).coerceAtLeast(.001f)
                } catch (e: RuntimeException) { Trace.add("Video details not readable: ${e.message}") } finally { r.release() }
                val clip = Clip(uri, name, size, f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT), turn, f.long(MediaFormat.KEY_DURATION) ?: 0L, if (fps in 1f..480f) fps else 25f, f.getString(MediaFormat.KEY_MIME)!!, Signal(), told, taken, place)
                val codec = decoder(f) ?: throw Told(say.clipUnreadable)
                Trace.add("Video: ${clip.width}x${clip.height}, ${"%.2f".format(clip.fps)} fps, ${clip.mime}, ${clip.rate / 1_000_000} Mbps, ${told?.title ?: "curve unknown"} ${told?.gamut.orEmpty()}, $codec")
                return clip
            } finally { x.release() }
        }

        /** «20261224T153012.000Z», en hora universal. */
        private fun date(s: String): Long? = runCatching { java.time.LocalDateTime.parse(s.take(15), java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")).toInstant(java.time.ZoneOffset.UTC).toEpochMilli() }.getOrNull()?.takeIf { it > 0 }

        /** Quién puede leer este vídeo. null si nadie en este móvil: casi siempre, por ser 4:2:2 de 10 bits. */
        fun decoder(f: MediaFormat): String? {
            val clean = MediaFormat.createVideoFormat(f.getString(MediaFormat.KEY_MIME)!!, f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT))
            for (k in listOf(MediaFormat.KEY_PROFILE, MediaFormat.KEY_LEVEL)) f.int(k)?.let { clean.setInteger(k, it) }
            val l = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            l.findDecoderForFormat(clean)?.let { return it }
            // El nivel que declara a veces se pasa de lo que admite el móvil aunque luego pueda con él; el perfil, no.
            if (clean.int(MediaFormat.KEY_PROFILE) in setOf(CodecProfileLevel.AVCProfileHigh422, CodecProfileLevel.AVCProfileHigh444)) return null
            clean.removeKey(MediaFormat.KEY_LEVEL)
            return l.findDecoderForFormat(clean)
        }
    }
}

internal fun MediaExtractor.track(kind: String): MediaFormat? {
    for (i in 0 until trackCount) { val f = getTrackFormat(i); if (f.getString(MediaFormat.KEY_MIME)?.startsWith(kind) == true) { selectTrack(i); return f } }
    return null
}
internal fun MediaFormat.int(k: String): Int? = if (containsKey(k)) runCatching { getInteger(k) }.getOrNull() else null
internal fun MediaFormat.long(k: String): Long? = if (containsKey(k)) runCatching { getLong(k) }.getOrNull() else null
internal fun MediaFormat.number(k: String): Float = if (!containsKey(k)) 0f else runCatching { getInteger(k).toFloat() }.getOrElse { runCatching { getFloat(k) }.getOrDefault(0f) }

/** Cómo viene el color, según el que lee el vídeo: es quien ha mirado dentro. */
internal fun MediaFormat.signal(was: Signal): Signal {
    val standard = int(MediaFormat.KEY_COLOR_STANDARD)
    return was.copy(full = int(MediaFormat.KEY_COLOR_RANGE)?.let { it == MediaFormat.COLOR_RANGE_FULL } ?: was.full, wide = standard == MediaFormat.COLOR_STANDARD_BT2020)
}

internal fun MediaFormat.deep(): Boolean = when (getString(MediaFormat.KEY_MIME)) {
    MediaFormat.MIMETYPE_VIDEO_HEVC -> int(MediaFormat.KEY_PROFILE).let { it != null && it != CodecProfileLevel.HEVCProfileMain && it != CodecProfileLevel.HEVCProfileMainStill }
    MediaFormat.MIMETYPE_VIDEO_AVC -> int(MediaFormat.KEY_PROFILE) in setOf(CodecProfileLevel.AVCProfileHigh10, CodecProfileLevel.AVCProfileHigh422)
    else -> false
}

/** Cómo se reparte el brillo, de sombras a luces: con cinco puntos basta para comparar dos copias de la misma imagen. */
internal fun spread(l: FloatArray): FloatArray { l.sort(); return FloatArray(5) { l[((.05f + .225f * it) * (l.size - 1)).toInt()] } }

/** Si a la imagen [seen] le han estirado el tramo legal hasta ocuparlo todo, sabiendo cómo venía de verdad, [real]. */
internal fun stretched(real: FloatArray, seen: FloatArray): Boolean {
    fun off(f: (Float) -> Float) = real.indices.sumOf { kotlin.math.abs(f(real[it]) - seen[it]).toDouble() }
    return off { ((it * 255 - 16) / 219).coerceIn(0f, 1f) } < off { it }
}

/**
 * El brillo del primer fotograma, leído sin pasar por la gráfica: de 0 a 1 sobre todos los valores. null si no se puede.
 */
internal fun brightness(context: Context, uri: Uri): FloatArray? = runCatching {
    val x = MediaExtractor(); var codec: MediaCodec? = null
    try {
        x.setDataSource(context, uri, null)
        val f = x.track("video/")!!; val c = MediaCodec.createByCodecName(Clip.decoder(f)!!).also { codec = it }
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible); c.configure(f, null, null, 0); c.start()
        val info = MediaCodec.BufferInfo(); var fed = false
        repeat(600) {
            if (!fed) { val i = c.dequeueInputBuffer(5_000); if (i >= 0) { val n = x.readSampleData(c.getInputBuffer(i)!!, 0); if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { c.queueInputBuffer(i, 0, n, x.sampleTime, 0); x.advance() } } }
            val o = c.dequeueOutputBuffer(info, 5_000)
            if (o >= 0) {
                val im = c.getOutputImage(o) ?: return@runCatching null
                val y = im.planes[0]; val b = y.buffer; val l = ArrayList<Float>()
                for (r in 0 until im.height step 8) for (k in 0 until im.width step 8) l += (b.get(r * y.rowStride + k * y.pixelStride + y.pixelStride - 1).toInt() and 255) / 255f
                im.close(); c.releaseOutputBuffer(o, false)
                return@runCatching spread(l.toFloatArray())
            }
        }
        null
    } finally { codec?.let { runCatching { it.stop() }; it.release() }; x.release() }
}.getOrNull()

/**
 * El proyector: saca los fotogramas de un vídeo y los deja en la ampliadora, uno a uno. [shown] recibe cada uno ya puesto, con su
 * hora; el siguiente no sale hasta que vuelve.
 */
class Projector(context: Context, uri: Uri, private val e: Enlarger, known: Signal = Signal(), fast: Boolean = false) : Closeable {
    private val x = MediaExtractor()
    private val codec: MediaCodec
    var signal = known; private set
    val format: MediaFormat

    init {
        try {
            x.setDataSource(context, uri, null)
            format = x.track("video/") ?: throw Told(say.clipNoVideo)
            signal = signal.copy(deep = format.deep())
            val name = Clip.decoder(format) ?: throw Told(say.clipUnreadable)
            // El giro lo pone cada uno a su manera: aquí la imagen sale siempre como está guardada.
            format.setInteger(MediaFormat.KEY_ROTATION, 0)
            if (android.os.Build.VERSION.SDK_INT >= 31) format.setInteger(MediaFormat.KEY_ALLOW_FRAME_DROP, 0)
            if (fast) { format.setInteger(MediaFormat.KEY_PRIORITY, 1); format.setInteger(MediaFormat.KEY_OPERATING_RATE, 240) }
            codec = MediaCodec.createByCodecName(name)
        } catch (e: Throwable) { x.release(); throw e }
        try {
            e.size(format.getInteger(MediaFormat.KEY_WIDTH), format.getInteger(MediaFormat.KEY_HEIGHT))
            codec.configure(format, e.input, null, 0); codec.start()
        } catch (t: Exception) { codec.release(); x.release(); throw t as? IOException ?: Told(say.clipUnreadable, t) }
    }

    private var fed = false
    private var warm = false

    /** Va dando fotogramas hasta el final, o hasta que [shown] devuelve false. */
    fun roll(from: Long = 0, shown: (Long) -> Boolean) {
        val info = MediaCodec.BufferInfo(); var idle = 0
        while (true) {
            if (!fed) {
                val i = codec.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val n = x.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { codec.queueInputBuffer(i, 0, n, x.sampleTime, 0); x.advance() }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 5_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { signal = codec.outputFormat.signal(signal); continue }
            if (o < 0) { if (++idle > 1500) throw IOException("the decoder stopped answering"); continue }
            idle = 0
            val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            val show = info.size > 0 && info.presentationTimeUs >= from
            codec.releaseOutputBuffer(o, show)
            if (show) { if (!e.await()) throw IOException("a frame never arrived"); if (!shown(info.presentationTimeUs)) return }
            if (end) return
        }
    }

    /** El fotograma clave más cercano a cada hora: son los que salen al momento. */
    fun pick(at: List<Long>, shown: (Int, Long) -> Unit) {
        for ((i, t) in at.withIndex()) {
            x.seekTo(t, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            // Recién abierto no hay nada que vaciar, y hacerlo le borra las instrucciones con las que empieza.
            if (warm) codec.flush()
            fed = false; roll { us -> shown(i, us); false }; warm = true
        }
    }

    override fun close() { runCatching { codec.stop() }; codec.release(); x.release() }
}
