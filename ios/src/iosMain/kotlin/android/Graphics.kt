package android.graphics

import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.cinterop.*
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.impl.use
import platform.CoreFoundation.*
import platform.CoreGraphics.*
import platform.Foundation.CFBridgingRetain
import platform.ImageIO.*
import platform.posix.memcpy

/** Una imagen en memoria, sobre Skia. Por dentro, azul, verde, rojo y alfa: leídos como número son el mismo AARRGGBB de Android. */
class Bitmap internal constructor(val skia: org.jetbrains.skia.Bitmap, val isMutable: Boolean = true) {
    enum class Config { ARGB_8888, RGB_565, ALPHA_8, HARDWARE }
    enum class CompressFormat { JPEG, PNG, WEBP }
    val width = skia.width; val height = skia.height
    val config: Config? get() = Config.ARGB_8888
    val rowBytes get() = skia.rowBytes
    val byteCount get() = rowBytes * height
    val allocationByteCount get() = byteCount
    private val map = skia.peekPixels()!!
    internal val at: CPointer<IntVar> = interpretCPointer(map.addr)!!
    private val solid = skia.alphaType == ColorAlphaType.OPAQUE
    internal fun spot(x: Int, y: Int): CPointer<IntVar> = (at + (y * (rowBytes / 4) + x))!!
    var isRecycled = false; private set
    fun recycle() { if (!isRecycled) { isRecycled = true; skia.close() } }

    fun getPixel(x: Int, y: Int): Int = at[y * (rowBytes / 4) + x].let { if (solid) it or (255 shl 24) else plain(it) }
    fun setPixel(x: Int, y: Int, c: Int) { at[y * (rowBytes / 4) + x] = mixed(c); skia.notifyPixelsChanged() }
    fun getPixels(px: IntArray, off: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) {
        if (w == 0 || h == 0) return
        px.usePinned { p -> for (r in 0 until h) memcpy(p.addressOf(off + r * stride), spot(x, y + r), (w * 4).toULong()) }
        if (!solid) for (r in 0 until h) for (i in off + r * stride until off + r * stride + w) { val c = px[i]; if (c ushr 24 != 255) px[i] = plain(c) }
    }
    fun setPixels(px: IntArray, off: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) {
        if (w == 0 || h == 0) return
        px.usePinned { p -> for (r in 0 until h) memcpy(spot(x, y + r), p.addressOf(off + r * stride), (w * 4).toULong()) }
        for (r in 0 until h) { val o = (y + r) * (rowBytes / 4) + x; for (i in 0 until w) { val c = at[o + i]; if (c ushr 24 != 255) at[o + i] = mixed(c) } }
        skia.notifyPixelsChanged()
    }
    private fun plain(c: Int): Int { val a = c ushr 24; if (a == 255 || a == 0) return if (a == 0) 0 else c
        fun f(s: Int) = minOf(255, ((c shr s and 255) * 255 + a / 2) / a) shl s
        return (a shl 24) or f(16) or f(8) or f(0) }
    private fun mixed(c: Int): Int { val a = c ushr 24; if (a == 255) return c
        fun f(s: Int) = (((c shr s and 255) * a + 127) / 255) shl s
        return (a shl 24) or f(16) or f(8) or f(0) }
    fun copyPixelsToBuffer(b: ByteBuffer) { val n = rowBytes * height; b.array().usePinned { memcpy(it.addressOf(b.arrayOffset() + b.position()), at, n.toULong()) }; b.position(b.position() + n) }
    fun eraseColor(c: Int) { skia.erase(c) }
    fun copy(c: Config, mutable: Boolean) = blank(width, height, solid).also { memcpy(it.at, at, (rowBytes * height).toULong()) }
    fun compress(f: CompressFormat, q: Int, o: OutputStream): Boolean {
        val d = Image.makeFromBitmap(skia).use { it.encodeToData(when (f) { CompressFormat.JPEG -> EncodedImageFormat.JPEG; CompressFormat.PNG -> EncodedImageFormat.PNG; CompressFormat.WEBP -> EncodedImageFormat.WEBP }, q) } ?: return false
        d.use { o.write(it.bytes) }; return true
    }

    companion object {
        private var since = 0L
        @OptIn(kotlin.native.runtime.NativeRuntimeApi::class)
        internal fun blank(w: Int, h: Int, solid: Boolean): Bitmap {
            require(w > 0 && h > 0) { "$w x $h" }
            // El recolector de Kotlin no sabe lo que pesan: se le avisa cada pocas decenas de megas.
            since += w * 4L * h; if (since > 96L shl 20) { since = 0; kotlin.native.runtime.GC.schedule() }
            val b = org.jetbrains.skia.Bitmap(); if (!b.allocPixels(ImageInfo(ColorInfo(ColorType.BGRA_8888, if (solid) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL, ColorSpace.sRGB), w, h))) throw OutOfMemoryError("$w x $h")
            b.erase(0); return Bitmap(b)
        }
        fun createBitmap(w: Int, h: Int, c: Config) = blank(w, h, false)
        fun createBitmap(px: IntArray, w: Int, h: Int, c: Config) = blank(w, h, false).also { it.setPixels(px, 0, w, 0, 0, w, h) }
        fun createBitmap(b: Bitmap, x: Int, y: Int, w: Int, h: Int): Bitmap { val o = blank(w, h, b.solid); for (r in 0 until h) memcpy(o.spot(0, r), b.spot(x, y + r), (w * 4).toULong()); return o }
        fun createBitmap(b: Bitmap, x: Int, y: Int, w: Int, h: Int, m: Matrix?, f: Boolean): Bitmap {
            if (m == null) return createBitmap(b, x, y, w, h)
            val c = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat()); m.mapPoints(c)
            val l = (0..3).minOf { c[it * 2] }; val t = (0..3).minOf { c[it * 2 + 1] }; val r = (0..3).maxOf { c[it * 2] }; val d = (0..3).maxOf { c[it * 2 + 1] }
            val o = blank(Math.round(r - l).coerceAtLeast(1), Math.round(d - t).coerceAtLeast(1), b.solid); val k = org.jetbrains.skia.Canvas(o.skia)
            k.translate(-l, -t); k.concat(m.to33()); k.translate(-x.toFloat(), -y.toFloat()); Image.makeFromBitmap(b.skia).use { k.drawImageRect(it, Rect.makeWH(b.width.toFloat(), b.height.toFloat()), Rect.makeWH(b.width.toFloat(), b.height.toFloat()), LINEAR, null, true) }; k.close(); return o
        }
        fun createScaledBitmap(b: Bitmap, w: Int, h: Int, f: Boolean): Bitmap {
            if (b.width == w && b.height == h) return b
            val o = blank(w, h, b.solid); val k = org.jetbrains.skia.Canvas(o.skia)
            Image.makeFromBitmap(b.skia).use { k.drawImageRect(it, Rect.makeWH(b.width.toFloat(), b.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()), LINEAR, null, true) }; k.close(); return o
        }
        internal val LINEAR: SamplingMode = FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE)
    }
}

object BitmapFactory {
    class Options { var inJustDecodeBounds = false; var inSampleSize = 1; var outWidth = -1; var outHeight = -1; var inScaled = true; var inPremultiplied = true; var inPreferredConfig: Bitmap.Config? = null; var inMutable = false; var inBitmap: Bitmap? = null; var outMimeType: String? = null }
    fun decodeFile(p: String, o: Options? = null): Bitmap? = runCatching { java.io.File(p).let { f -> java.io.FileInputStream(f).use { it.readNBytes(f.length().toInt()) } } }.getOrNull()?.let { decodeByteArray(it, 0, it.size, o) }
    fun decodeStream(i: InputStream, r: Any? = null, o: Options? = null): Bitmap? = i.readBytes().let { decodeByteArray(it, 0, it.size, o) }
    fun decodeByteArray(b: ByteArray, off: Int, n: Int, o: Options? = null): Bitmap? {
        if (n < 8) return null
        b.usePinned { p ->
            val d = CFDataCreateWithBytesNoCopy(null, p.addressOf(off).reinterpret(), n.toLong(), kCFAllocatorNull) ?: return null
            try { return decode(d, o)?.also { if (torn(b, off, n)) it.hole() } } finally { CFRelease(d) }
        }
    }
    /** Un JPG sin su marca de final se cortó por el camino. */
    private fun torn(b: ByteArray, off: Int, n: Int): Boolean { if (b[off] != 0xFF.toByte() || b[off + 1] != 0xD8.toByte()) return false; for (i in off + n - 2 downTo maxOf(off, off + n - 65_536)) if (b[i] == 0xFF.toByte() && b[i + 1] == 0xD9.toByte()) return false; return true }
    /** Lo que falta se deja vacío, que es como lo entrega Android: así se nota. */
    private fun Bitmap.hole() { for (x in 0 until width) at[(height - 1) * (rowBytes / 4) + x] = 0 }

    private fun decode(d: CFDataRef, o: Options?): Bitmap? = memScoped {
        val s = CGImageSourceCreateWithData(d, null) ?: return null
        try {
            if (CGImageSourceGetCount(s) == 0uL) return null
            val p = CGImageSourceCopyPropertiesAtIndex(s, 0uL, null) ?: return null
            fun num(k: CFStringRef?): Int { val v = CFDictionaryGetValue(p, k) ?: return 0; val x = alloc<IntVar>(); CFNumberGetValue(v.reinterpret(), kCFNumberIntType, x.ptr); return x.value }
            val w = num(kCGImagePropertyPixelWidth); val h = num(kCGImagePropertyPixelHeight); CFRelease(p); if (w <= 0 || h <= 0) return null
            if (o?.inJustDecodeBounds == true) { o.outWidth = w; o.outHeight = h; return null }
            val k = (o?.inSampleSize ?: 1).coerceAtLeast(1)
            val im = if (k == 1) CGImageSourceCreateImageAtIndex(s, 0uL, null) else thumb(s, maxOf(w, h) / k)
            im ?: return null
            try { paint(im).also { o?.outWidth = it.width; o?.outHeight = it.height } } finally { CGImageRelease(im) }
        } finally { CFRelease(s) }
    }
    internal fun thumb(s: CGImageSourceRef, side: Int, upright: Boolean = false): CGImageRef? = memScoped {
        val n = alloc<IntVar>(); n.value = side; val size = CFNumberCreate(null, kCFNumberIntType, n.ptr)
        val m = CFDictionaryCreateMutable(null, 4, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionarySetValue(m, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue); CFDictionarySetValue(m, kCGImageSourceCreateThumbnailWithTransform, if (upright) kCFBooleanTrue else kCFBooleanFalse); CFDictionarySetValue(m, kCGImageSourceThumbnailMaxPixelSize, size)
        try { CGImageSourceCreateThumbnailAtIndex(s, 0uL, m) } finally { CFRelease(m); CFRelease(size) }
    }
    /** La imagen de iOS, pasada a las nuestras y en sRGB. */
    internal fun paint(im: CGImageRef, raw: Boolean = false): Bitmap {
        val w = CGImageGetWidth(im).toInt(); val h = CGImageGetHeight(im).toInt(); val a = CGImageGetAlphaInfo(im)
        val solid = a == CGImageAlphaInfo.kCGImageAlphaNone || a == CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst || a == CGImageAlphaInfo.kCGImageAlphaNoneSkipLast
        val b = Bitmap.blank(w, h, solid); val own = if (raw) CGImageGetColorSpace(im) else null; val sp = if (own != null) CGColorSpaceRetain(own) else CGColorSpaceCreateWithName(kCGColorSpaceSRGB)
        val c = CGBitmapContextCreate(b.at, w.toULong(), h.toULong(), 8uL, b.rowBytes.toULong(), sp, CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little)
        CGContextSetBlendMode(c, CGBlendMode.kCGBlendModeCopy); CGContextDrawImage(c, CGRectMake(.0, .0, w.toDouble(), h.toDouble()), im); CGContextRelease(c); CGColorSpaceRelease(sp); b.skia.notifyPixelsChanged(); return b
    }
}

/** Nueve números, por filas. Las cuentas son las de Android: «post» se aplica después de lo que ya había. */
class Matrix {
    internal var m = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    private fun times(a: FloatArray, b: FloatArray) = FloatArray(9) { i -> val r = i / 3; val c = i % 3; a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c] }
    private fun post(a: FloatArray): Boolean { m = times(a, m); return true }
    private fun pre(a: FloatArray): Boolean { m = times(m, a); return true }
    private fun move(x: Float, y: Float) = floatArrayOf(1f, 0f, x, 0f, 1f, y, 0f, 0f, 1f)
    private fun size(x: Float, y: Float) = floatArrayOf(x, 0f, 0f, 0f, y, 0f, 0f, 0f, 1f)
    private fun turn(d: Float): FloatArray { val a = d / 180.0 * kotlin.math.PI; val c = cos(a).toFloat(); val s = sin(a).toFloat(); return floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f) }
    private fun around(a: FloatArray, x: Float, y: Float) = times(move(x, y), times(a, move(-x, -y)))
    fun reset() { m = move(0f, 0f) }
    fun setTranslate(x: Float, y: Float) { m = move(x, y) }
    fun setScale(x: Float, y: Float) { m = size(x, y) }
    fun setScale(x: Float, y: Float, px: Float, py: Float) { m = around(size(x, y), px, py) }
    fun setRotate(d: Float, px: Float = 0f, py: Float = 0f) { m = around(turn(d), px, py) }
    fun postTranslate(x: Float, y: Float) = post(move(x, y)); fun postScale(x: Float, y: Float) = post(size(x, y)); fun postRotate(d: Float) = post(turn(d)); fun postScale(x: Float, y: Float, px: Float, py: Float) = post(around(size(x, y), px, py)); fun postRotate(d: Float, px: Float, py: Float) = post(around(turn(d), px, py))
    fun preTranslate(x: Float, y: Float) = pre(move(x, y)); fun preScale(x: Float, y: Float) = pre(size(x, y)); fun preRotate(d: Float) = pre(turn(d))
    fun postConcat(o: Matrix) = post(o.m)
    fun mapPoints(p: FloatArray) { for (i in 0 until p.size / 2) { val x = p[i * 2]; val y = p[i * 2 + 1]; val w = m[6] * x + m[7] * y + m[8]; p[i * 2] = (m[0] * x + m[1] * y + m[2]) / w; p[i * 2 + 1] = (m[3] * x + m[4] * y + m[5]) / w } }
    /** Lleva cuatro puntos a otros cuatro, con su perspectiva. */
    fun setPolyToPoly(s: FloatArray, si: Int, d: FloatArray, di: Int, n: Int): Boolean {
        require(n == 4); val a = Array(8) { DoubleArray(9) }
        for (i in 0..3) { val x = s[si + 2 * i].toDouble(); val y = s[si + 2 * i + 1].toDouble(); val u = d[di + 2 * i].toDouble(); val v = d[di + 2 * i + 1].toDouble(); a[2 * i] = doubleArrayOf(x, y, 1.0, .0, .0, .0, -u * x, -u * y, u); a[2 * i + 1] = doubleArrayOf(.0, .0, .0, x, y, 1.0, -v * x, -v * y, v) }
        for (c in 0..7) { val p = (c..7).maxByOrNull { kotlin.math.abs(a[it][c]) }!!; if (kotlin.math.abs(a[p][c]) < 1e-12) return false; val t = a[c]; a[c] = a[p]; a[p] = t; for (r in 0..7) if (r != c) { val k = a[r][c] / a[c][c]; for (j in c..8) a[r][j] -= k * a[c][j] } }
        m = FloatArray(9) { if (it == 8) 1f else (a[it][8] / a[it][it]).toFloat() }; return true
    }
    fun to33() = Matrix33(m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], m[8])
}

class Point(val x: Int, val y: Int)
open class Shader { internal var make: (Matrix33?) -> org.jetbrains.skia.Shader = { error("") }; private var local: Matrix33? = null; internal val skia by lazy { make(local) }; fun setLocalMatrix(m: Matrix?) { local = m?.to33() }
    enum class TileMode(internal val k: FilterTileMode) { CLAMP(FilterTileMode.CLAMP), REPEAT(FilterTileMode.REPEAT), MIRROR(FilterTileMode.MIRROR) } }
class BitmapShader(b: Bitmap, x: TileMode, y: TileMode) : Shader() { init { val im = Image.makeFromBitmap(b.skia); make = { im.makeShader(x.k, y.k, Bitmap.LINEAR, it) } } }
class BlurMaskFilter(internal val r: Float, s: Blur) { enum class Blur { NORMAL } }
class Paint(flags: Int = 0) {
    val skia = org.jetbrains.skia.Paint()
    var isAntiAlias: Boolean get() = skia.isAntiAlias; set(v) { skia.isAntiAlias = v }
    var color: Int get() = skia.color; set(v) { skia.color = v }
    var shader: Shader? = null; set(v) { field = v; skia.shader = v?.skia }
    var maskFilter: BlurMaskFilter? = null; set(v) { field = v; skia.maskFilter = v?.let { org.jetbrains.skia.MaskFilter.makeBlur(org.jetbrains.skia.FilterBlurMode.NORMAL, it.r * .57735f + .5f) } }
    companion object { const val FILTER_BITMAP_FLAG = 2; const val ANTI_ALIAS_FLAG = 1 }
}
class Canvas(b: Bitmap) { private val k = org.jetbrains.skia.Canvas(b.skia); fun save() { k.save() }; fun restore() { k.restore() }; fun translate(x: Float, y: Float) { k.translate(x, y) }; fun drawPaint(p: Paint) { k.drawPaint(p.skia) }; fun drawBitmap(b: Bitmap, x: Float, y: Float, p: Paint?) { Image.makeFromBitmap(b.skia).use { k.drawImage(it, x, y, p?.skia) } }; fun drawBitmap(b: Bitmap, m: Matrix, p: Paint?) { k.save(); k.concat(m.to33()); drawBitmap(b, 0f, 0f, p); k.restore() } }
