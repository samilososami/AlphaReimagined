package app.alphareimagined.data

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import app.alphareimagined.Gatherer
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Trace
import app.alphareimagined.core.kindOf

/** Lo que hay en la galería, para ordenarlo: qué es cada archivo, qué deja tocar el sistema y cómo se quita. */
object Stock {
    /** Si el sistema pregunta cada vez que se borra. Entonces se junta todo en una sola pregunta. */
    const val ONCE = false
    val able get() = Build.VERSION.SDK_INT >= 30

    class Row(val uri: String, val name: String, val size: Long, val path: String, val taken: Long, val stamp: Long, val starred: Boolean, val mine: Boolean, val video: Boolean)

    fun rows(app: Context, base: String): List<Row> = buildList {
        for ((c, video) in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false, MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true)) runCatching {
            app.contentResolver.query(c, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.IS_FAVORITE, MediaStore.MediaColumns.OWNER_PACKAGE_NAME), null, null, null)?.use {
                while (it.moveToNext()) {
                    val path = it.getString(3).orEmpty().trim('/')
                    if (!path.equals(base, true) && !path.startsWith("$base/", true)) continue
                    val name = it.getString(1) ?: continue
                    // El proveedor puede enseñar lo mismo por los dos lados.
                    if ((kindOf(0, name) == Kind.VIDEO) != video) continue
                    add(Row(ContentUris.withAppendedId(c, it.getLong(0)).toString(), name, it.getLong(2), path.drop(base.length).trim('/'), it.getLong(4), it.getLong(5), it.getInt(6) == 1, it.getString(7) == app.packageName, video))
                }
            }
        }.onFailure { Trace.add("Gallery not readable: ${it.message}") }
    }

    /** Como mucho, dos mil de cada vez. */
    fun permission(app: Context, l: List<String>, from: Int): IntentSender? {
        if (Build.VERSION.SDK_INT < 30 || from >= l.size) return null
        return MediaStore.createWriteRequest(app.contentResolver, l.subList(from, minOf(l.size, from + Gatherer.BATCH)).map(Uri::parse)).intentSender
    }

    /** Quita [uris] y devuelve las que de verdad ya no están. */
    fun drop(app: Context, uris: List<String>): Set<String> = uris.filterTo(HashSet()) { u ->
        runCatching { app.contentResolver.delete(Uri.parse(u), null, null) > 0 }.getOrElse { Trace.add("Not removed from the phone: ${it.javaClass.simpleName} ${it.message}"); false }
    }
}
