package app.alphareimagined.data

import java.io.InputStream
import java.io.IOException
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import android.webkit.MimeTypeMap
import app.alphareimagined.core.Album
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.time.LocalDate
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

    /** Un vídeo que se va escribiendo: hace falta el archivo abierto, no solo por dónde echar bytes. */
    inner class Film(uri: Uri, private val media: Boolean, val file: ParcelFileDescriptor, private val another: () -> Film) {
        var uri = uri; private set
        /** Cómo se llama al final: si ya había otro igual, la galería le añade un número. */
        val name: String? get() = nameOf(uri)

        fun commit() {
            if (!media) { file.close(); return }
            runCatching { file.fileDescriptor.sync() }
            try {
                cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); file.close()
            } catch (e: SQLiteConstraintException) {
                // La galería aún apunta un vídeo con ese nombre que alguien borró por su cuenta. Este no se pierde: va con otro nombre.
                Trace.add("The gallery still lists a deleted video with this name: saved under another one")
                val f = another()
                try {
                    Os.lseek(file.fileDescriptor, 0, OsConstants.SEEK_SET)
                    FileInputStream(file.fileDescriptor).channel.use { a -> FileOutputStream(f.file.fileDescriptor).channel.let { b -> var at = 0L; val n = a.size(); while (at < n) at += a.transferTo(at, n - at, b).also { if (it <= 0) throw IOException("copy stopped at $at of $n") } } }
                    f.commit()
                } catch (x: Exception) { f.abort(); throw x }
                abort(); this.uri = f.uri
            }
        }
        fun abort() { runCatching { file.close() }; runCatching { if (media) cr.delete(uri, null, null) else DocumentsContract.deleteDocument(cr, uri) } }
    }

    fun nameOf(u: Uri): String? = runCatching { cr.query(u, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()

    fun film(shot: Shot, s: Settings, turn: Int = 2): Film {
        val p = open(shot, s)
        p.out.close()
        return Film(p.uri, p.uri.authority == MediaStore.AUTHORITY, cr.openFileDescriptor(p.uri, "rw") ?: throw Told(say.cannotWrite(shot.name))) {
            if (turn > 9) throw Told(say.cannotWrite(shot.name))
            film(shot.copy(name = "${shot.name.substringBeforeLast('.').let { if (turn > 2) it.removeSuffix(" ${turn - 1}") else it }} $turn.${shot.name.substringAfterLast('.')}"), s, turn + 1)
        }
    }

    /** Subcarpeta que le toca a una foto: la de su álbum, la de su día o ninguna. */
    internal fun sub(day: LocalDate, s: Settings, album: Album?) = album?.name ?: if (s.dayFolders) day.format(DateTimeFormatter.ISO_LOCAL_DATE) else null

    fun open(shot: Shot, s: Settings, album: Album? = null): Pending {
        val sub = sub(shot.day, s, album)
        val path = mediaPath(s.folder)
        return if (path != null) media(shot, if (sub == null) path else "$path/$sub") else tree(shot, Uri.parse(s.folder), sub)
    }

    /**
     * Pone cada copia en la carpeta de su álbum. Solo mueve lo que está donde lo dejó la app: ni toca lo que hayas
     * llevado a otro sitio desde la galería ni reordena lo antiguo por haber cambiado otro ajuste. [former] son los
     * nombres de álbum que dejan de usarse. Devuelve las copias que han cambiado de dirección.
     */
    fun arrange(rows: List<Triple<String, String, Shot>>, s: Settings, former: Set<String>, album: (Shot) -> Album?): Map<String, String> {
        val moved = HashMap<String, String>()
        val names = former.mapTo(HashSet()) { it.lowercase() }
        val base = mediaPath(s.folder)
        fun target(shot: Shot, now: String): String? {
            val to = album(shot)
            // Sin álbum se queda donde esté, salvo que esté en la carpeta de uno que ya no existe.
            if (to == null && now.lowercase() !in names) return null
            return (sub(shot.day, s, to) ?: "").takeIf { !it.equals(now, true) || (it != now) }
        }
        if (base != null) {
            val where = HashMap<String, String>()
            for ((collection, list) in rows.map { Uri.parse(it.second) }.filter { it.authority == MediaStore.AUTHORITY }.groupBy { Uri.parse(it.toString().substringBeforeLast('/')) })
                for (ids in list.map { ContentUris.parseId(it) }.chunked(400)) runCatching {
                    cr.query(collection, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH), "${MediaStore.MediaColumns._ID} IN (${ids.joinToString(",")})", null, null)
                        ?.use { while (it.moveToNext()) where[ContentUris.withAppendedId(collection, it.getLong(0)).toString()] = it.getString(1).orEmpty().trim('/') }
                }
            for ((_, uri, shot) in rows) {
                val now = where[uri]?.takeIf { it.equals(base, true) || it.startsWith("$base/", true) }?.drop(base.length)?.trim('/') ?: continue
                val to = target(shot, now) ?: continue
                runCatching { cr.update(Uri.parse(uri), ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, if (to.isEmpty()) "$base/" else "$base/$to/") }, null, null) }
                    .onFailure { Trace.add("Not moved to $to: ${it.javaClass.simpleName} ${it.message}") }
            }
            // La carpeta del nombre anterior, si se ha quedado vacía. Con algo dentro, esto no hace nada.
            for (n in former) runCatching { File(Environment.getExternalStorageDirectory(), "$base/$n").delete() }
        } else runCatching {
            val tree = Uri.parse(s.folder)
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
            val dirs = HashMap<String, Uri?>()
            for ((key, uri, shot) in rows) {
                val u = Uri.parse(uri)
                if (u.authority != tree.authority) continue
                val id = DocumentsContract.getDocumentId(u)
                if (!id.startsWith(rootId)) continue
                val now = id.drop(rootId.length).trim('/').substringBeforeLast('/', "")
                val to = target(shot, now) ?: continue
                val dir = dirs.getOrPut(to) { if (to.isEmpty()) root else child(tree, root, to) ?: DocumentsContract.createDocument(cr, root, DocumentsContract.Document.MIME_TYPE_DIR, to) } ?: continue
                runCatching {
                    DocumentsContract.moveDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, id), DocumentsContract.buildDocumentUriUsingTree(tree, id.substringBeforeLast('/')), dir)
                }.onFailure { Trace.add("Not moved to $to: ${it.javaClass.simpleName} ${it.message}") }.getOrNull()?.let { moved[key] = it.toString() }
            }
        }
        return moved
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
        }) ?: throw Told(say.galleryRefused(shot.name))
        val out = try {
            cr.openOutputStream(uri, "w")
        } catch (e: Exception) {
            cr.delete(uri, null, null); throw e
        } ?: throw Told(say.cannotWrite(shot.name))
        return Pending(uri, true, out)
    }

    private fun tree(shot: Shot, tree: Uri, sub: String?): Pending {
        var dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        if (sub != null) dir = child(tree, dir, sub)
            ?: DocumentsContract.createDocument(cr, dir, DocumentsContract.Document.MIME_TYPE_DIR, sub)
            ?: throw Told(say.cannotWriteFolder)
        val uri = DocumentsContract.createDocument(cr, dir, mime(shot), shot.name)
            ?: throw Told(say.cannotWriteFolder)
        return Pending(uri, false, cr.openOutputStream(uri, "w") ?: throw Told(say.cannotWrite(shot.name)))
    }

    private fun child(tree: Uri, dir: Uri, name: String): Uri? {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir))
        cr.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            while (it.moveToNext()) if (it.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
        }
        return null
    }

    fun read(uri: String): InputStream = cr.openInputStream(Uri.parse(uri)) ?: throw IOException("no stream")

    /** Un archivo abierto para leer de él por donde haga falta. */
    fun file(uri: String): ParcelFileDescriptor = cr.openFileDescriptor(Uri.parse(uri), "r") ?: throw IOException("no file")

    /** Tres trozos del archivo: el principio, el centro y el final. Si no coinciden, no son el mismo. */
    fun gist(uri: String, size: Long): String? = runCatching {
        file(uri).use { f ->
            java.io.FileInputStream(f.fileDescriptor).channel.use { c ->
                val d = java.security.MessageDigest.getInstance("SHA-256"); val b = java.nio.ByteBuffer.allocate(GIST)
                for (at in listOf(0L, (size - GIST) / 2, size - GIST).map { it.coerceAtLeast(0) }.distinct()) {
                    b.clear(); while (b.hasRemaining() && c.read(b, at + b.position()) > 0) Unit
                    d.update(b.array(), 0, b.position())
                }
                d.digest().joinToString("") { "%02x".format(it) }
            }
        }
    }.getOrNull()

    /** La copia buena ocupa el sitio de una nuestra que estaba incompleta, con su mismo nombre. */
    fun replace(old: String, new: Uri, name: String) {
        val was = Uri.parse(old)
        runCatching {
            if (was.authority == MediaStore.AUTHORITY) cr.delete(was, null, null) else DocumentsContract.deleteDocument(cr, was)
            if (new.authority == MediaStore.AUTHORITY) cr.update(new, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }, null, null)
        }.onFailure { Trace.add("Incomplete copy of $name not replaced: ${it.javaClass.simpleName} ${it.message}") }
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

    /** Lo que ocupa cada copia que sigue en el móvil. Las que ya no están no salen. */
    fun sizes(uris: Collection<String>): Map<String, Long> = buildMap {
        val byCollection = uris.map(Uri::parse).filter { it.authority == MediaStore.AUTHORITY }.groupBy { Uri.parse(it.toString().substringBeforeLast('/')) }
        for ((collection, list) in byCollection) for (chunk in list.chunked(400)) runCatching {
            cr.query(collection, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE), "${MediaStore.MediaColumns._ID} IN (${chunk.joinToString(",") { "${ContentUris.parseId(it)}" }})", null, null)
                ?.use { while (it.moveToNext()) put(ContentUris.withAppendedId(collection, it.getLong(0)).toString(), it.getLong(1)) }
        }
        for (u in uris) if (Uri.parse(u).authority != MediaStore.AUTHORITY) runCatching {
            cr.query(Uri.parse(u), arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { if (it.moveToFirst()) put(u, it.getLong(0)) }
        }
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
        private const val GIST = 32 * 1024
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
