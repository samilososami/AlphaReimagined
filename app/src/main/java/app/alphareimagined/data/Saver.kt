package app.alphareimagined.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Shot
import java.io.IOException
import java.io.OutputStream
import java.time.format.DateTimeFormatter

/** Escribe en la galería. Un archivo a medias nunca llega a verse: se publica al terminar. */
class Saver(private val context: Context) {
    private val cr: ContentResolver get() = context.contentResolver

    inner class Pending(val uri: Uri, private val media: Boolean, val out: OutputStream) {
        fun commit() {
            out.close()
            if (media) cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        }
        fun abort() {
            runCatching { out.close() }
            runCatching { if (media) cr.delete(uri, null, null) else DocumentsContract.deleteDocument(cr, uri) }
        }
    }

    fun open(shot: Shot, s: Settings): Pending {
        val sub = if (s.dayFolders) shot.day.format(DateTimeFormatter.ISO_LOCAL_DATE) else null
        val path = mediaPath(s.folder)
        return if (path != null) media(shot, if (sub == null) path else "$path/$sub") else tree(shot, Uri.parse(s.folder), sub)
    }

    private fun media(shot: Shot, path: String): Pending {
        val collection = when (shot.kind) {
            Kind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val uri = cr.insert(collection, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, shot.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime(shot))
            put(MediaStore.MediaColumns.RELATIVE_PATH, path)
            if (shot.takenAt > 0) put(MediaStore.MediaColumns.DATE_TAKEN, shot.takenAt)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }) ?: throw IOException("La galería no ha aceptado ${shot.name}")
        val out = try {
            cr.openOutputStream(uri, "w")
        } catch (e: Exception) {
            cr.delete(uri, null, null); throw e
        } ?: throw IOException("No se pudo escribir ${shot.name}")
        return Pending(uri, true, out)
    }

    private fun tree(shot: Shot, tree: Uri, sub: String?): Pending {
        var dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        if (sub != null) dir = child(tree, dir, sub)
            ?: DocumentsContract.createDocument(cr, dir, DocumentsContract.Document.MIME_TYPE_DIR, sub)
            ?: throw IOException("No se pudo crear la carpeta $sub")
        val uri = DocumentsContract.createDocument(cr, dir, mime(shot), shot.name)
            ?: throw IOException("No se puede escribir en la carpeta elegida")
        return Pending(uri, false, cr.openOutputStream(uri, "w") ?: throw IOException("No se pudo escribir ${shot.name}"))
    }

    private fun child(tree: Uri, dir: Uri, name: String): Uri? {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir))
        cr.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            while (it.moveToNext()) if (it.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
        }
        return null
    }

    /** Qué copias siguen existiendo de verdad (si borras una de la galería, vuelve a contar como nueva). */
    fun existing(uris: Collection<String>): Set<String> {
        val alive = HashSet<String>()
        val byCollection = uris.map(Uri::parse).filter { it.authority == MediaStore.AUTHORITY }.groupBy { Uri.parse(it.toString().substringBeforeLast('/')) }
        for ((collection, list) in byCollection) for (chunk in list.chunked(400)) {
            val ids = chunk.map { ContentUris.parseId(it) }
            runCatching {
                cr.query(collection, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns._ID} IN (${ids.joinToString(",")})", null, null)
                    ?.use { while (it.moveToNext()) alive += ContentUris.withAppendedId(collection, it.getLong(0)).toString() }
            }
        }
        for (u in uris) if (Uri.parse(u).authority != MediaStore.AUTHORITY) {
            val ok = runCatching {
                cr.query(Uri.parse(u), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.count > 0 }
            }.getOrNull() ?: false
            if (ok) alive += u
        }
        return alive
    }

    /** Todo lo que hay en la galería por nombre y tamaño, venga de donde venga. */
    fun gallery(): Map<String, String> = buildMap {
        val collections = listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        for (c in collections) runCatching {
            cr.query(c, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE), null, null, null)?.use {
                while (it.moveToNext()) put("${it.getString(1)?.lowercase()}|${it.getLong(2)}", ContentUris.withAppendedId(c, it.getLong(0)).toString())
            }
        }
    }

    companion object {
        private val ALLOWED = listOf("DCIM", "Pictures", "Movies")

        /** Si la carpeta cae dentro de las de medios, usamos la galería directamente: es más rápido y sale al momento. */
        fun mediaPath(folder: String): String? {
            if (!folder.startsWith("content://")) return folder
            val id = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(folder)) }.getOrNull() ?: return null
            if (!id.startsWith("primary:")) return null
            val path = id.removePrefix("primary:").trim('/')
            // Movies no admite fotos ni Pictures sueltos fuera de su árbol.
            return path.takeIf { p -> ALLOWED.dropLast(1).any { p == it || p.startsWith("$it/") } }
        }

        fun mime(shot: Shot): String {
            val ext = shot.name.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "arw" -> "image/x-sony-arw"
                "jpg", "jpeg" -> "image/jpeg"
                "mp4" -> "video/mp4"
                "mts", "m2ts" -> "video/mp2t"
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                    ?: if (shot.kind == Kind.VIDEO) "video/mp4" else "image/jpeg"
            }
        }
    }
}
