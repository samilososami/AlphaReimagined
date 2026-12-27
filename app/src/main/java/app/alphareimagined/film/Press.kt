package app.alphareimagined.film

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import app.alphareimagined.core.Trace
import java.io.FileDescriptor
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Cómo sale el vídeo. [every], cada cuántos segundos va un fotograma completo: cuantos más, más suave se mueve y más ocupa. */
class Cut(val width: Int, val height: Int, val mime: String, val rate: Int, val every: Float)

/**
 * La positivadora: revela el vídeo entero y lo guarda. El sonido se copia tal cual si se puede; el de Sony va sin comprimir y no
 * todos lo leen, así que se pasa a AAC.
 */
class Press(private val context: Context, private val clip: Clip, private val recipe: Recipe, private val cut: Cut) {
    @Volatile var stopped = false
    var frames = 0; private set

    /** [step] recibe por dónde va, de 0 a 1. Bloquea hasta terminar; lanza si no ha salido bien. */
    fun run(to: FileDescriptor, step: (Float) -> Unit) {
        val e = Enlarger()
        var encoder: Pair<MediaCodec, android.view.Surface>? = null; var film: Projector? = null; var sound: Sound? = null; var muxer: MediaMuxer? = null
        try {
            val video = open(cut).also { encoder = it }
            e.aim(video.second); video.first.start()
            film = Projector(context, clip.uri, e, known = clip.signal, fast = true)
            sound = runCatching { Sound(context, clip) }.onFailure { Trace.add("Sound not readable: ${it.message}") }.getOrNull()
            val m = MediaMuxer(to, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            m.setOrientationHint(clip.turn)
            clip.place?.let { (a, b) -> runCatching { m.setLocation(a, b) } }
            var track = -1; var last = -1L; var going = false; val info = MediaCodec.BufferInfo()

            fun drain(end: Boolean) {
                var idle = 0
                while (true) {
                    val o = video.first.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = m.addTrack(video.first.outputFormat); sound?.prepare(m); m.start(); going = true; continue }
                    if (o < 0) { if (!end) return; if (++idle > 1500) throw IOException("the encoder stopped answering"); continue }
                    val b = video.first.getOutputBuffer(o)!!
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && going) {
                        if (info.presentationTimeUs <= last) info.presentationTimeUs = last + 1
                        last = info.presentationTimeUs; m.writeSampleData(track, b, info)
                        // El sonido va al paso de la imagen: así el archivo se puede empezar a ver sin leerlo entero.
                        sound?.upTo(m, last)
                    }
                    val done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    video.first.releaseOutputBuffer(o, false)
                    if (done) return
                }
            }
            film.roll { us ->
                if (stopped) return@roll false
                e.draw(recipe, film.signal, 0, 0, cut.width, cut.height); e.show(us * 1000); frames++
                drain(false); step((us / clip.duration.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f))
                true
            }
            if (stopped) throw Stopped()
            if (frames == 0) throw IOException("no frames")
            video.first.signalEndOfInputStream(); drain(true)
            sound?.upTo(m, Long.MAX_VALUE)
            m.stop(); step(1f)
        } finally {
            runCatching { film?.close() }; runCatching { sound?.close() }
            encoder?.let { (c, s) -> runCatching { e.aim(null) }; runCatching { c.stop() }; c.release(); s.release() }
            runCatching { muxer?.release() }; runCatching { e.close() }
        }
    }

    private fun open(c: Cut): Pair<MediaCodec, android.view.Surface> {
        val f = MediaFormat.createVideoFormat(c.mime, c.width, c.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, c.rate); setFloat(MediaFormat.KEY_FRAME_RATE, clip.fps); setFloat(MediaFormat.KEY_I_FRAME_INTERVAL, c.every)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709); setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_PRIORITY, 1)
        }
        val k = MediaCodec.createEncoderByType(c.mime)
        try {
            try { k.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) } catch (e: Exception) {
                // Hay codificadores que no admiten decimales en estos dos.
                k.reset(); f.setInteger(MediaFormat.KEY_FRAME_RATE, Math.round(clip.fps)); f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1); f.removeKey(MediaFormat.KEY_PRIORITY)
                k.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            return k to k.createInputSurface()
        } catch (e: Exception) { k.release(); throw IOException("this phone cannot encode ${c.width}x${c.height} ${c.mime}", e) }
    }

    class Stopped : IOException("stopped")

    companion object {
        /** El mismo tamaño que el original y calidad de sobra. HEVC si el móvil lo hace; si no, H.264. */
        fun whole(c: Clip): Cut {
            val w = c.width / 2 * 2; val h = c.height / 2 * 2
            val mime = listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC).firstOrNull { able(it, w, h, c.fps) } ?: MediaFormat.MIMETYPE_VIDEO_AVC
            val hevc = mime == MediaFormat.MIMETYPE_VIDEO_HEVC
            // Bits por punto con los que no se distingue del original, y nunca más de lo que traía.
            val good = w.toLong() * h * c.fps * if (hevc) .22 else .34
            val had = c.rate * if (hevc && c.mime == MediaFormat.MIMETYPE_VIDEO_AVC) .75 else 1.1
            return Cut(w, h, mime, top(mime, good.coerceAtMost(had.coerceAtLeast(good / 3)).toInt().coerceAtLeast(8_000_000)), 1f)
        }

        /** Pequeña y con un fotograma completo cada poco, para que ir de un lado a otro sea inmediato. */
        fun light(c: Clip): Cut {
            val k = (720f / minOf(c.width, c.height)).coerceAtMost(1f); val w = (c.width * k / 16).toInt() * 16; val h = (c.height * k / 16).toInt() * 16
            return Cut(w, h, MediaFormat.MIMETYPE_VIDEO_AVC, top(MediaFormat.MIMETYPE_VIDEO_AVC, (w * h * minOf(c.fps, 60f) * .4f).toInt()), .3f)
        }

        private fun caps(mime: String) = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }.mapNotNull { i -> i.supportedTypes.firstOrNull { it.equals(mime, true) }?.let { i.getCapabilitiesForType(it).videoCapabilities } }
        private fun able(mime: String, w: Int, h: Int, fps: Float) = runCatching { caps(mime).any { it.isSizeSupported(w, h) && fps <= it.getSupportedFrameRatesFor(w, h).upper * 4 } }.getOrDefault(false)
        private fun top(mime: String, rate: Int) = runCatching { rate.coerceAtMost(caps(mime).maxOf { it.bitrateRange.upper }) }.getOrDefault(rate)
    }
}

/** El sonido del vídeo, camino del archivo nuevo. */
private class Sound(context: Context, clip: Clip) {
    private val x = MediaExtractor()
    private val format: MediaFormat
    private var track = -1
    private val info = MediaCodec.BufferInfo()
    /** Sin comprimir: primero lo lee uno y después lo comprime otro. */
    private val reader: MediaCodec?
    private val writer: MediaCodec?
    private val copy: ByteBuffer
    private var over = false
    private var last = -1L

    init {
        x.setDataSource(context, clip.uri, null)
        val f = x.track("audio/")
        if (f == null) { x.release(); throw IOException("no sound") }
        format = f
        val aac = f.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
        copy = ByteBuffer.allocateDirect((f.int(MediaFormat.KEY_MAX_INPUT_SIZE) ?: 0).coerceAtLeast(256 * 1024)).order(ByteOrder.nativeOrder())
        if (aac) { reader = null; writer = null } else {
            reader = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
            val n = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); val w = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            try {
                reader.configure(f, null, null, 0); reader.start()
                w.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, f.getInteger(MediaFormat.KEY_SAMPLE_RATE), n).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 128_000 * n); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); w.start()
            } catch (e: Exception) { reader.release(); w.release(); x.release(); throw e }
            writer = w
        }
    }

    /** Apunta la pista antes de empezar el archivo. */
    fun prepare(m: MediaMuxer) {
        if (writer == null) { track = m.addTrack(format); return }
        // Hasta que ha comprimido algo no se sabe cómo es la pista.
        var tries = 0
        while (track < 0 && tries++ < 400) { feed(); val o = writer.dequeueOutputBuffer(info, 5_000); if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) track = m.addTrack(writer.outputFormat) else if (o >= 0) { hold(o) } }
        if (track < 0) { Trace.add("The sound could not be converted: exporting without it"); over = true }
    }

    private class Bit(val b: ByteArray, val at: Long, val flags: Int)
    private val early = ArrayDeque<Bit>()
    private fun hold(o: Int) { if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) early += Bit(ByteArray(info.size).also { writer!!.getOutputBuffer(o)!!.get(it) }, info.presentationTimeUs, info.flags); writer!!.releaseOutputBuffer(o, false) }

    private var read = false
    private var rest: ByteBuffer? = null; private var restAt = 0L; private var restIndex = -1; private var closing = false
    private val rate get() = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).toLong() * format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) * 2

    private fun feed() {
        val r = reader!!; val w = writer!!; val inf = MediaCodec.BufferInfo()
        if (!read) { val i = r.dequeueInputBuffer(0); if (i >= 0) { val n = x.readSampleData(r.getInputBuffer(i)!!, 0); if (n < 0) { r.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); read = true } else { r.queueInputBuffer(i, 0, n, x.sampleTime, 0); x.advance() } } }
        if (rest == null && !closing) { val o = r.dequeueOutputBuffer(inf, 0); if (o >= 0) { if (inf.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) closing = true; if (inf.size > 0) { rest = r.getOutputBuffer(o); restAt = inf.presentationTimeUs; restIndex = o } else r.releaseOutputBuffer(o, false) } }
        val i = if (rest != null || (closing && !sent)) w.dequeueInputBuffer(0) else -1
        if (i < 0) return
        val s = rest
        if (s != null) {
            val d = w.getInputBuffer(i)!!; d.clear(); val n = minOf(d.capacity(), s.remaining()) / 2 * 2; val part = s.duplicate().apply { limit(position() + n) }; d.put(part); s.position(s.position() + n)
            w.queueInputBuffer(i, 0, n, restAt, 0); restAt += n * 1_000_000L / rate
            if (!s.hasRemaining()) { r.releaseOutputBuffer(restIndex, false); rest = null }
        } else { w.queueInputBuffer(i, 0, 0, restAt, MediaCodec.BUFFER_FLAG_END_OF_STREAM); sent = true }
    }
    private var sent = false

    private fun put(m: MediaMuxer, b: ByteBuffer) { if (info.presentationTimeUs <= last) info.presentationTimeUs = last + 1; last = info.presentationTimeUs; m.writeSampleData(track, b, info) }

    /** Escribe todo lo que suena hasta esa hora. */
    fun upTo(m: MediaMuxer, us: Long) {
        if (over) return
        if (writer == null) {
            while (x.sampleTime.let { it in 0..us }) { copy.clear(); val n = x.readSampleData(copy, 0); if (n < 0) break; info.set(0, n, x.sampleTime, if (x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); put(m, copy); x.advance() }
            if (x.sampleTime < 0) over = true
            return
        }
        while (early.isNotEmpty()) { val e = early.removeFirst(); info.set(0, e.b.size, e.at, e.flags); put(m, ByteBuffer.wrap(e.b)) }
        var idle = 0
        while (last < us && idle < 2000) {
            feed()
            val o = writer.dequeueOutputBuffer(info, if (us == Long.MAX_VALUE) 2_000 else 0)
            if (o < 0) { idle++; if (us != Long.MAX_VALUE && idle > 40) return; continue }
            idle = 0
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) put(m, writer.getOutputBuffer(o)!!)
            val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0; writer.releaseOutputBuffer(o, false)
            if (end) { over = true; return }
        }
    }

    fun close() { reader?.let { runCatching { it.stop() }; it.release() }; writer?.let { runCatching { it.stop() }; it.release() }; x.release() }
}
