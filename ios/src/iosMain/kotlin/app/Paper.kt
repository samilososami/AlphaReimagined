package app.alphareimagined.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.data as nsdata
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.cinterop.*
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.ImageIO.*

/** Abre las fotos del iPhone y firma las que salen de la app. */
internal object Paper {
    fun nameOf(app: Context, u: Uri): String = Roll.nameOf(u) ?: "Alpha"

    /** Derecha, en sRGB y con el lado largo de [side] como mucho. iOS sabe abrir también los RAW de Sony. */
    fun decode(app: Context, u: Uri, side: Int, mutable: Boolean): Bitmap {
        @Suppress("UNCHECKED_CAST") val s = CGImageSourceCreateWithURL(CFBridgingRetain(NSURL.fileURLWithPath(Roll.file(u).path)) as CFURLRef, null) ?: throw IOException("unreadable")
        try { val im = BitmapFactory.thumb(s, side, true) ?: throw IOException("unreadable"); try { return BitmapFactory.paint(im) } finally { platform.CoreGraphics.CGImageRelease(im) } } finally { CFRelease(s) }
    }

    /** El lado más largo con el que puede este iPhone: hacen falta dos copias enteras en memoria. */
    fun room(app: Context): Int = when (val m = NSProcessInfo.processInfo.physicalMemory.toLong() shr 20) { in 5500..Long.MAX_VALUE -> 9600; in 3500..5500 -> 6000; else -> if (m > 0) 4000 else 4000 }

    /** Lleva la cámara, el objetivo y los ajustes de la primera, y la fecha de hoy. La imagen no se vuelve a comprimir. */
    @Suppress("UNCHECKED_CAST")
    fun sign(from: InputStream, to: File) {
        val a = CGImageSourceCreateWithData(CFBridgingRetain(from.use { it.readBytes() }.nsdata()) as CFDataRef, null) ?: return
        val p = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(a, 0uL, null)) as? Map<Any?, Any?> ?: return
        val tiff = p["{TIFF}"] as? Map<Any?, Any?> ?: emptyMap<Any?, Any?>(); val exif = p["{Exif}"] as? Map<Any?, Any?> ?: emptyMap<Any?, Any?>()
        val date = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date()); val m = CGImageMetadataCreateMutable()
        fun put(d: String, k: String, v: Any?) { if (v != null) CGImageMetadataSetValueMatchingImageProperty(m, CFBridgingRetain(d) as CFStringRef, CFBridgingRetain(k) as CFStringRef, CFBridgingRetain(v)) }
        for (k in listOf("Make", "Model")) put("{TIFF}", k, tiff[k])
        for (k in listOf("LensModel", "LensMake", "FNumber", "ExposureTime", "ISOSpeedRatings", "FocalLength", "FocalLenIn35mmFilm")) put("{Exif}", k, exif[k])
        put("{TIFF}", "DateTime", date); put("{TIFF}", "Software", "Alpha Reimagined"); put("{TIFF}", "Orientation", 1); put("{Exif}", "DateTimeOriginal", date); put("{Exif}", "DateTimeDigitized", date)
        val b = CGImageSourceCreateWithData(CFBridgingRetain(to.readBytes().nsdata()) as CFDataRef, null); val out = NSMutableData()
        val d = CGImageDestinationCreateWithData(CFBridgingRetain(out) as CFMutableDataRef, CFBridgingRetain("public.jpeg") as CFStringRef, 1uL, null)
        val o = mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCGImageDestinationMetadata)) to CFBridgingRelease(CFRetain(m)), CFBridgingRelease(CFRetain(kCGImageDestinationMergeMetadata)) to true)
        if (CGImageDestinationCopyImageSource(d, b, CFBridgingRetain(o) as CFDictionaryRef, null)) out.writeToFile(to.path, true) else throw IOException("metadata not written")
    }
}
