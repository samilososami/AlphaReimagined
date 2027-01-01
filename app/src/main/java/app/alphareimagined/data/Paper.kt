package app.alphareimagined.data

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Abre las fotos del móvil y firma las que salen de la app. */
internal object Paper {
    fun nameOf(app: Context, u: Uri): String {
        val cr = app.contentResolver
        val n = runCatching { cr.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: u.lastPathSegment ?: "Alpha"
        // El selector de Android le cambia el nombre por un número: se pregunta por el suyo.
        if (Regex("\\d+\\.\\w+").matches(n)) runCatching {
            cr.query(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, n.substringBefore('.').toLong()), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.let { real -> return real } }
        }
        return n
    }

    /** Derecha, en sRGB y con el lado largo de [side] como mucho. Falla con lo que el sistema no sabe abrir. */
    fun decode(app: Context, u: Uri, side: Int, mutable: Boolean): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, u)) { d, info, _ ->
            val k = side / maxOf(info.size.width, info.size.height).toFloat()
            if (k < 1) d.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(1), (info.size.height * k).roundToInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = mutable; d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, mutable) }

    /** El lado más largo con el que puede este móvil: hacen falta dos copias enteras en memoria. */
    fun room(app: Context): Int {
        val m = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return when { m.availMem > 1800L shl 20 -> 9600; m.availMem > 900L shl 20 -> 6000; else -> 4000 }
    }

    /** Lleva la cámara, el objetivo y los ajustes de la primera, y la fecha de hoy. */
    fun sign(from: InputStream, to: File) {
        val was = from.use { ExifInterface(it) }; val now = ExifInterface(to.path)
        for (k in KEEP) was.getAttribute(k)?.let { now.setAttribute(k, it) }
        val date = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
        for (k in listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED)) now.setAttribute(k, date)
        now.setAttribute(ExifInterface.TAG_SOFTWARE, "Alpha Reimagined"); now.setAttribute(ExifInterface.TAG_ORIENTATION, "1"); now.saveAttributes()
    }

    private val KEEP = listOf(ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, "LensModel", "LensMake", ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME, "PhotographicSensitivity", ExifInterface.TAG_FOCAL_LENGTH, "FocalLengthIn35mmFilm")
}
