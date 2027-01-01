package app.alphareimagined.film

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import app.alphareimagined.Frame
import app.alphareimagined.core.Cube
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Plate
import app.alphareimagined.core.Rushes
import app.alphareimagined.core.Told
import app.alphareimagined.core.Tone
import app.alphareimagined.core.say
import app.alphareimagined.data.Roll
import java.io.Closeable
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlinx.cinterop.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.AVFoundation.*
import platform.CoreFoundation.*
import platform.CoreGraphics.*
import platform.CoreImage.*
import platform.CoreMedia.*
import platform.Foundation.*
import platform.Photos.PHImageManager
import platform.Photos.PHVideoRequestOptions
import platform.darwin.NSObjectProtocol

// El vídeo en iPhone: lo abre, lo enseña y lo exporta AVFoundation. El color lo hacen las mismas cuentas que en Android, pasadas a un cubo.

/** Cómo viene el color en el vídeo. Es la de Android, con las mismas reglas. */
data class Signal(val full: Boolean = false, val wide: Boolean = false, val deep: Boolean = false, val stretched: Boolean = false, val origin: Signal? = null) {
    fun scale(g: Gamma?): Pair<Float, Float> { val s = origin ?: this; return if (g == null) 1f to 0f else if (!s.full && (g == Gamma.SLOG2 || g == Gamma.SLOG3 || g == Gamma.SLOG3_CINE)) 876f / 1023f to 64f / 1023f else 1f to 0f }
}
class Recipe(val gamma: Gamma?, val stops: Float = 0f, val look: Cube? = null, val strength: Float = 1f)

data class Clip(
    val uri: Uri, val name: String, val size: Long, val width: Int, val height: Int, val turn: Int, val duration: Long, val fps: Float, val mime: String,
    val signal: Signal, val told: Gamma?, val taken: Long = 0, val place: Pair<Float, Float>? = null,
) {
    val upright get() = turn % 180 != 0
    val wide get() = if (upright) height else width
    val tall get() = if (upright) width else height
    val rate get() = if (duration > 0) (size * 8_000_000.0 / duration).toLong() else 0L
    val heavy get() = minOf(width, height) > 1100 || rate > 60_000_000 || size > 600_000_000 || signal.deep

    companion object {
        fun open(context: Context, uri: Uri): Clip {
            val a = asset(uri); val t = a.tracksWithMediaType(AVMediaTypeVideo).firstOrNull() as? AVAssetTrack ?: throw Told(say.clipNoVideo)
            val f = File(a.URL.path!!); val size = f.length()
            val told = runCatching { RandomAccessFile(f, "r").use { r -> kotlinx.coroutines.runBlocking { Rushes.gamma(size) { at, n -> ByteArray(minOf(n.toLong(), size - at).coerceAtLeast(0).toInt()).also { r.seek(at); r.readFully(it) } } } } }.getOrNull()
            val (w, h) = t.naturalSize.useContents { width.roundToInt() to height.roundToInt() }
            val turn = t.preferredTransform.useContents { (atan2(b, this.a) * 180 / kotlin.math.PI).roundToInt().mod(360) }
            val d = t.formatDescriptions.firstOrNull(); var s = Signal(); var mime = "video/avc"
            if (d != null) {
                @Suppress("UNCHECKED_CAST") val fd = CFBridgingRetain(d) as CMFormatDescriptionRef
                fun ext(k: CFStringRef?) = CMFormatDescriptionGetExtension(fd, k)?.let { CFBridgingRelease(CFRetain(it)) }
                val bits = (ext(kCMFormatDescriptionExtension_BitsPerComponent) as? NSNumber)?.intValue ?: 8; val code = CMFormatDescriptionGetMediaSubType(fd)
                if (code == 0x68766331u || code == 0x68657631u) mime = "video/hevc"
                s = Signal(full = (ext(kCMFormatDescriptionExtension_FullRangeVideo) as? NSNumber)?.boolValue == true, wide = (ext(kCMFormatDescriptionExtension_ColorPrimaries) as? String)?.contains("2020") == true, deep = bits > 8)
                CFRelease(fd)
            }
            val taken = (a.creationDate?.dateValue?.timeIntervalSince1970 ?: .0).let { (it * 1000).toLong() }
            return Clip(uri, Roll.nameOf(uri) ?: "video.mp4", size, w, h, turn, micros(a.duration), t.nominalFrameRate.takeIf { it in 1f..480f } ?: 25f, mime, s, told, taken)
        }
    }
}

private fun micros(t: CValue<CMTime>): Long = CMTimeGetSeconds(t).let { if (it.isNaN()) 0L else (it * 1e6).toLong() }
private fun time(us: Long) = CMTimeMake(us, 1_000_000)

internal fun asset(u: Uri): AVURLAsset {
    val a = Roll.asset(u) ?: return AVURLAsset(uRL = NSURL.fileURLWithPath(u.path), options = mapOf<Any?, Any>(AVURLAssetPreferPreciseDurationAndTimingKey to true))
    val done = CountDownLatch(1); var out: AVAsset? = null
    PHImageManager.defaultManager().requestAVAssetForVideo(a, PHVideoRequestOptions().apply { networkAccessAllowed = true }) { v, _, _ -> out = v; done.countDown() }
    done.await(); return out as? AVURLAsset ?: throw IOException("no video")
}

/** Fotogramas en pequeño, a esas horas. Los valores son los del vídeo, sin que iOS los interprete. */
internal fun glimpse(context: Context, c: Clip, at: List<Long>, side: Int): Pair<Signal, List<Frame>> {
    val g = AVAssetImageGenerator(asset(c.uri)); g.appliesPreferredTrackTransform = true; g.maximumSize = CGSizeMake(side.toDouble(), side.toDouble()); val near = CMTimeMake(1, 4); g.requestedTimeToleranceBefore = near; g.requestedTimeToleranceAfter = near
    val out = ArrayList<Frame>()
    for (us in at) {
        val im = g.copyCGImageAtTime(time(us), null, null) ?: continue
        val b = BitmapFactory.paint(im, true); CGImageRelease(im); out += Frame(us, b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) })
    }
    return c.signal to out
}

private const val SIDE = 64
/** Toda la receta (curva, luz, LUT y fuerza) en un solo cubo de color. */
internal fun bake(r: Recipe, s: Signal): FloatArray? {
    val g = r.gamma ?: return null; val (k, b) = s.scale(g); val n = SIDE * SIDE * SIDE; val l = FloatArray(n * 3); val v = FloatArray(3); var i = 0
    for (z in 0 until SIDE) for (y in 0 until SIDE) for (x in 0 until SIDE) { v[0] = x / (SIDE - 1f) * k + b; v[1] = y / (SIDE - 1f) * k + b; v[2] = z / (SIDE - 1f) * k + b; Tone.develop(g, v); v.copyInto(l, i); i += 3 }
    val p = Plate(SIDE * SIDE, SIDE, l).exposed(r.stops); val base = p.feed(Gamma.PLAIN); val look = r.look; val x = look?.let { p.feed(it.takes) }; val o = FloatArray(n * 4)
    for (q in 0 until n) { val a = q * 3; if (look != null) look.at(x!![a], x[a + 1], x[a + 2], v); for (c in 0..2) o[q * 4 + c] = (if (look == null) base[a + c] else base[a + c] + (v[c] - base[a + c]) * r.strength).coerceIn(0f, 1f); o[q * 4 + 3] = 1f }
    return o
}
private fun filter(r: Recipe, s: Signal): CIFilter? {
    val f = bake(r, s) ?: return null; val d = f.usePinned { NSData.dataWithBytes(it.addressOf(0), (f.size * 4).toULong()) }
    return CIFilter.filterWithName("CIColorCube")?.apply { setValue(NSNumber(int = SIDE), "inputCubeDimension"); setValue(d, "inputCubeData") }
}
/** Sin gestión de color: lo que entra son los números del vídeo, y la receta ya sabe qué significan. */
private val lens by lazy { CIContext.contextWithOptions(mapOf<Any?, Any>(kCIContextWorkingColorSpace to NSNull())) }

/** Cada fotograma por el cubo. De 0 a [edge] del ancho se enseña tal como se grabó. */
private fun film(a: AVAsset, f: CIFilter?, edge: () -> Float, each: () -> Unit = {}): AVVideoComposition = AVVideoComposition.videoCompositionWithAsset(a) { q ->
    val src = q!!.sourceImage as CIImage; each()
    val out = if (f == null) src else { val k = f.copy() as CIFilter; k.setValue(src, "inputImage"); val done = k.outputImage ?: src; val e = edge(); if (e <= 0f) done else src.extent.useContents { done.imageByCroppingToRect(CGRectMake(origin.x + size.width * e, origin.y, size.width * (1 - e), size.height)).imageByCompositingOverImage(src) } }
    q.finishWithImage(out as objcnames.classes.CIImage, lens as objcnames.classes.CIContext)
}

class Cut(val width: Int, val height: Int, val mime: String, val rate: Int, val light: Boolean)

/** Revela el vídeo entero a un archivo. */
class Press(private val context: Context, private val c: Clip, private val r: Recipe, private val cut: Cut) {
    @Volatile var stopped = false; set(v) { field = v; if (v) s?.cancelExport() }
    var frames = 0; private set
    private var s: AVAssetExportSession? = null
    class Stopped : IOException("stopped")

    fun run(to: FileDescriptor, step: (Float) -> Unit) {
        val a = asset(c.uri); val f = filter(r, c.signal); val tmp = File.createTempFile("press", ".mp4", context.cacheDir).also { it.delete() }
        val can = AVAssetExportSession.exportPresetsCompatibleWithAsset(a)
        val want = (if (cut.light) listOf(AVAssetExportPreset1280x720) else listOf(AVAssetExportPresetHEVCHighestQuality)) + AVAssetExportPresetHighestQuality
        val e = AVAssetExportSession(asset = a, presetName = want.first { it in can }); s = e
        if (f != null) e.videoComposition = film(a, f, { 0f }) { frames++ }
        e.outputURL = NSURL.fileURLWithPath(tmp.path); e.outputFileType = AVFileTypeMPEG4; e.shouldOptimizeForNetworkUse = true
        val done = CountDownLatch(1); e.exportAsynchronouslyWithCompletionHandler { done.countDown() }
        try {
            while (!done.await(200, TimeUnit.MILLISECONDS)) { if (stopped) e.cancelExport(); step(e.progress * .98f) }
            if (stopped) throw Stopped()
            if (e.status != AVAssetExportSessionStatusCompleted) throw IOException(e.error?.let { "${it.domain} ${it.code} ${it.localizedDescription}" } ?: "export")
            tmp.inputStream().use { it.copyTo(FileOutputStream(to), 1 shl 20) }; step(1f)
        } finally { tmp.delete(); s = null }
    }

    companion object {
        fun whole(c: Clip) = Cut(c.width, c.height, "video/hevc", minOf(c.width.toLong() * c.height * c.fps * .22, c.rate * 1.1).toInt().coerceAtLeast(8_000_000), false)
        fun light(c: Clip): Cut { val k = (720f / minOf(c.width, c.height)).coerceAtMost(1f); return Cut((c.width * k).toInt(), (c.height * k).toInt(), "video/avc", 8_000_000, true) }
    }
}

/** La fecha de la cámara, en la cabecera: la pone el propio iOS al exportar, así que no hay nada que corregir. */
fun stamp(fd: FileDescriptor, millis: Long) {}

/** El vídeo en marcha. Cambiar el LUT o la luz repinta el que hay delante, también en pausa. */
class Screening(context: Context, private val clip: Clip) : Closeable {
    private val a = asset(clip.uri); private val item = AVPlayerItem(asset = a)
    internal val player = AVPlayer(playerItem = item)
    private val _playing = MutableStateFlow(false); val playing: StateFlow<Boolean> = _playing
    private val _shown = MutableStateFlow(false); val shown: StateFlow<Boolean> = _shown
    private var edge = 0f; private var f: CIFilter? = null; private var aim: Long? = null; private var busy = false
    private val loop: NSObjectProtocol
    init {
        loop = NSNotificationCenter.defaultCenter.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, item, NSOperationQueue.mainQueue) { player.seekToTime(time(0)); player.play() }
        paint()
    }
    private fun paint() { item.videoComposition = film(a, f, { edge }) { if (!_shown.value) _shown.value = true }; if (!_playing.value) player.seekToTime(player.currentTime(), time(0), time(0)) }
    fun develop(r: Recipe) { f = filter(r, clip.signal); paint() }
    fun split(x: Float) { edge = x; if (!_playing.value) paint() }
    val at: Long get() = micros(player.currentTime())
    fun toggle() { if (_playing.value) pause() else { player.play(); _playing.value = true } }
    fun pause() { player.pause(); _playing.value = false }
    fun scrub(on: Boolean) { if (on) pause() }
    /** Arrastrando llegan muchas: se atiende una, y luego la última. */
    fun seek(us: Long) { aim = us; if (!busy) chase() }
    private fun chase() { val to = aim ?: return; aim = null; busy = true; player.seekToTime(time(to), time(0), time(0)) { _ -> app.alphareimagined.onMain { busy = false; chase() } } }
    override fun close() { player.pause(); NSNotificationCenter.defaultCenter.removeObserver(loop); player.replaceCurrentItemWithPlayerItem(null) }
}
