package app.alphareimagined.data

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.system.ErrnoException
import android.system.Os
import app.alphareimagined.core.Node
import app.alphareimagined.core.Sink
import app.alphareimagined.core.Store
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import java.io.Closeable

/** La tarjeta montada por Android, a través de la carpeta que ha autorizado el usuario. */
class TreeStore(private val cr: ContentResolver, private val tree: Uri) : Store, Closeable {
    private class Doc(val id: String, name: String, dir: Boolean, size: Long, time: Long) : Node(name, dir, size, time)

    private var last: Pair<String, ParcelFileDescriptor>? = null

    override val root: Node = DocumentsContract.getTreeDocumentId(tree).let { Doc(it, it.substringAfter(':').substringAfterLast('/'), true, 0, 0) }

    private fun <T> guard(f: () -> T): T = try {
        f()
    } catch (e: Exception) {
        if (e is Told || (e !is SecurityException && e !is IllegalArgumentException && e !is ErrnoException && e !is java.io.IOException && e !is IllegalStateException)) throw e
        Trace.add("Card read by Android failed: ${e.javaClass.simpleName} ${e.message}")
        throw Told(say.cardGone, e)
    }

    override fun list(dir: Node): List<Node> = guard {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, (dir as Doc).id)
        val out = ArrayList<Node>()
        (cr.query(kids, COLUMNS, null, null, null) ?: throw Told(say.cardGone)).use { c ->
            while (c.moveToNext()) out += Doc(c.getString(0), c.getString(1).orEmpty(), c.getString(2) == Document.MIME_TYPE_DIR, c.getLong(3), c.getLong(4))
        }
        out
    }

    override fun read(n: Node, offset: Long, length: Long, sink: Sink) {
        val buf = ByteArray(256 * 1024)
        var at = offset
        val end = offset + length
        while (at < end) {
            val got = guard { Os.pread(file(n as Doc).fileDescriptor, buf, 0, minOf(buf.size.toLong(), end - at).toInt(), at) }
            if (got <= 0) throw Told(say.fileDamaged)
            sink.write(buf, 0, got)
            at += got
        }
    }

    override val erasable get() = cr.persistedUriPermissions.any { it.uri == tree && it.isWritePermission }

    override fun erase(dir: Node, nodes: List<Node>): List<Node> = guard {
        last?.second?.close(); last = null
        nodes.filter { n -> runCatching { DocumentsContract.deleteDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, (n as Doc).id)) }.getOrElse { Trace.add("${n.name}: Android did not delete it, ${it.message}"); false } }
    }

    /** Un archivo se pide por tramos: lo dejamos abierto entre uno y otro. */
    private fun file(d: Doc): ParcelFileDescriptor {
        last?.let { (id, fd) -> if (id == d.id) return fd else fd.close() }
        last = null
        val fd = cr.openFileDescriptor(DocumentsContract.buildDocumentUriUsingTree(tree, d.id), "r") ?: throw Told(say.cardGone)
        last = d.id to fd
        return fd
    }

    override fun close() { last?.second?.close(); last = null }

    private companion object {
        val COLUMNS = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
    }
}
