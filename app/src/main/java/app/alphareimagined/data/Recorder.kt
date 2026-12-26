package app.alphareimagined.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.view.Surface
import app.alphareimagined.core.Trace
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Graba en el móvil lo que llega de la cámara: cada imagen se pinta en la superficie del codificador y el sonido va por su
 * lado, los dos con el reloj del móvil. El archivo se escribe sobre la marcha.
 */
class Recorder(context: Context, to: ParcelFileDescriptor, private val width: Int, private val height: Int, fps: Int, sound: Boolean) {
    private val muxer = MediaMuxer(to.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val video = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val surface: Surface
    private val mic: AudioRecord?
    private var audio: MediaCodec? = null
    private val channels: Int
    private var filmTrack = -1
    private var soundTrack = -1
    private val born = System.nanoTime()
    private var going = false
    private var zero = -1L
    @Volatile private var open = true
    @Volatile private var wrong: String? = null
    private val workers = ArrayList<Thread>()
    /** Los gráficos tienen que ir siempre por el mismo hilo. */
    private val lane = Executors.newSingleThreadExecutor { Thread(it, "film-paint") }
    private var painter: Painter? = null
    val withSound get() = mic != null

    init {
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (width * height * 11).coerceIn(4_000_000, 24_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps.coerceIn(10, 60))
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        video.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        surface = video.createInputSurface()
        val picked = if (sound) runCatching { listen(context) }.onFailure { Trace.add("Sound not available: ${it.message}") }.getOrNull() else null
        mic = picked?.first
        channels = picked?.second ?: 0
        video.start()
        workers += thread(name = "film-video") { drain(video) }
        if (mic != null) {
            val a = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            a.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96_000 * channels)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            a.start(); audio = a
            workers += thread(name = "film-mic") { hear(mic, a) }
            workers += thread(name = "film-audio") { drain(a) }
        }
    }

    /** El sonido de la propia cámara si llega por el cable; si no, el micrófono del móvil. */
    @SuppressLint("MissingPermission")
    private fun listen(context: Context): Pair<AudioRecord, Int> {
        val inputs = context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS)
        val usb = inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
        for (n in listOf(2, 1)) {
            val mask = if (n == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val least = AudioRecord.getMinBufferSize(RATE, mask, AudioFormat.ENCODING_PCM_16BIT)
            if (least <= 0) continue
            val r = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, RATE, mask, AudioFormat.ENCODING_PCM_16BIT, maxOf(least * 4, 32 * 1024))
            if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); continue }
            if (usb != null) r.preferredDevice = usb
            Trace.add("Recording sound from ${usb?.productName ?: "the phone"}, $n channels")
            return r to n
        }
        throw IOException("no microphone")
    }

    private var painted = 0
    private var written = 0

    /** Pinta una imagen con la hora a la que ha llegado. Vuelve cuando ya se puede reutilizar. */
    fun frame(b: Bitmap, mirror: Boolean) {
        if (!open || wrong != null) return
        val at = System.nanoTime()
        try { lane.submit { (painter ?: Painter(surface, width, height).also { painter = it }).paint(b, mirror, at); painted++ }.get() }
        catch (e: java.util.concurrent.ExecutionException) { wrong = e.cause?.message ?: "graphics"; Trace.add("Recording: ${e.cause}") }
    }

    private fun hear(r: AudioRecord, a: MediaCodec) {
        try {
            r.startRecording()
            val start = System.nanoTime() / 1000
            var samples = 0L
            while (true) {
                val i = a.dequeueInputBuffer(20_000)
                if (i < 0) { if (!open) break; continue }
                val b = a.getInputBuffer(i) ?: continue
                b.clear()
                val n = if (open) r.read(b, minOf(b.capacity(), 2048 * 2 * channels)) else 0
                val at = start + samples * 1_000_000 / RATE
                if (n <= 0) { a.queueInputBuffer(i, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM); break }
                samples += n / (2 * channels)
                a.queueInputBuffer(i, 0, n, at, 0)
            }
        } catch (e: RuntimeException) { Trace.add("Sound stopped: ${e.message}") } finally { runCatching { r.stop() } }
    }

    /**
     * El archivo no admite pistas nuevas una vez empezado: se espera un poco al sonido y, si no llega, se graba sin él.
     * Más vale un vídeo mudo que ninguno.
     */
    private fun begin() {
        if (going || filmTrack < 0) return
        if (mic != null && soundTrack < 0 && System.nanoTime() - born < 2_000_000_000L) return
        if (mic != null && soundTrack < 0) Trace.add("No sound is coming in: recording without it")
        muxer.start(); going = true
    }

    private fun drain(c: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var track = -1
        var last = -1L
        try {
            while (true) {
                val i = c.dequeueOutputBuffer(info, 50_000)
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) synchronized(muxer) {
                    if (!going) { track = muxer.addTrack(c.outputFormat); if (c === video) filmTrack = track else soundTrack = track }
                }
                synchronized(muxer) { begin() }
                if (i < 0) continue
                val b: ByteBuffer? = c.getOutputBuffer(i)
                if (b != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) synchronized(muxer) {
                    // Hasta que están las dos pistas no se puede escribir: se pierde un instante del principio.
                    if (going && track >= 0) {
                        if (zero < 0 && c === video && info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) zero = info.presentationTimeUs
                        val at = info.presentationTimeUs - zero
                        if (zero >= 0 && at >= 0 && at > last) { last = at; info.presentationTimeUs = at; muxer.writeSampleData(track, b, info); if (c === video) written++ }
                    }
                }
                val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                c.releaseOutputBuffer(i, false)
                if (end) break
            }
        } catch (e: RuntimeException) { if (open) wrong = wrong ?: e.message; Trace.add("Recording: ${e.javaClass.simpleName} ${e.message}") }
    }

    /** Cierra el archivo. Lanza si no ha quedado nada aprovechable. */
    fun stop() {
        open = false
        lane.submit { runCatching { painter?.close() } }
        lane.shutdown(); lane.awaitTermination(3, TimeUnit.SECONDS)
        runCatching { video.signalEndOfInputStream() }
        workers.forEach { it.join(5000) }
        runCatching { video.stop() }; video.release(); surface.release()
        audio?.let { runCatching { it.stop() }; it.release() }
        mic?.release()
        val done = runCatching { if (going && zero >= 0) { muxer.stop(); true } else false }.getOrDefault(false)
        runCatching { muxer.release() }
        Trace.add("Recorded ${width}x$height: $painted frames drawn, $written written, ${if (soundTrack >= 0) "with" else "without"} sound")
        if (!done) throw IOException(wrong ?: "nothing recorded, picture ${filmTrack >= 0}, sound ${soundTrack >= 0}, first frame ${zero >= 0}")
    }

    private companion object { const val RATE = 48_000 }
}
