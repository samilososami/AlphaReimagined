package app.alphareimagined

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.TreeStore
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Una tarjeta montada por Android, servida como lo hace su selector de carpetas. */
class CardProvider : ContentProvider() {
    companion object { lateinit var root: File; const val AUTHORITY = "com.android.externalstorage.documents" }
    private fun file(id: String) = File(root, id.substringAfter(':'))
    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = MatrixCursor(p).also { c ->
        val id = DocumentsContract.getDocumentId(uri)
        for (f in file(id).listFiles().orEmpty()) c.addRow(p!!.map { k -> when (k) {
            Document.COLUMN_DOCUMENT_ID -> if (id.endsWith(":")) id + f.name else "$id/${f.name}"
            Document.COLUMN_DISPLAY_NAME -> f.name
            Document.COLUMN_MIME_TYPE -> if (f.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream"
            Document.COLUMN_SIZE -> f.length()
            else -> f.lastModified()
        } })
    }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor { assertEquals("solo se lee", "r", mode); return ParcelFileDescriptor.open(file(DocumentsContract.getDocumentId(uri)), ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri = error("no se escribe")
    override fun delete(uri: Uri, s: String?, a: Array<String>?): Int = error("no se borra")
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int = error("no se cambia")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class TreeStoreTest {
    private val files = mapOf("DCIM/100MSDCF/DSC00001.JPG" to 300_001, "DCIM/100MSDCF/DSC00001.ARW" to 700_000, "DCIM/101MSDCF/DSC00002.JPG" to 12, "PRIVATE/M4ROOT/CLIP/C0001.MP4" to 900_123, "PRIVATE/M4ROOT/THMBNL/C0001T01.JPG" to 5000, "PRIVATE/M4ROOT/CLIP/C0001M01.XML" to 90)

    @Before fun tarjeta() {
        CardProvider.root = kotlin.io.path.createTempDirectory("tarjeta").toFile()
        for ((p, n) in files) File(CardProvider.root, p).apply { parentFile!!.mkdirs(); writeBytes(Random(n).nextBytes(n)); setLastModified(1_798_000_000_000) }
        Robolectric.setupContentProvider(CardProvider::class.java, CardProvider.AUTHORITY)
    }
    private fun store(id: String) = TreeStore(ApplicationProvider.getApplicationContext<android.app.Application>().contentResolver, DocumentsContract.buildTreeDocumentUri(CardProvider.AUTHORITY, id))

    @Test fun laTarjetaEntera() = runBlocking {
        val st = store("ABCD-1234:"); assertTrue(DiskSource.hasPhotos(st))
        val s = DiskSource.of(st, st); val shots = s.list().toList().flatMap { it.shots }
        assertEquals(setOf("DSC00001.JPG", "DSC00001.ARW", "DSC00002.JPG", "C0001.MP4"), shots.map { it.name }.toSet())
        for (shot in shots) {
            val path = files.keys.first { it.endsWith(shot.name) }; val want = File(CardProvider.root, path).readBytes()
            val m = MemorySink(); s.fetch(shot, m); assertArrayEquals(path, want, m.bytes); assertEquals(1_798_000_000_000, shot.takenAt)
            if (shot.size > 70_000) assertArrayEquals(want.copyOfRange(65_000, 66_000), s.peek(shot, 65_000, 1000))
        }
        assertEquals("carátula del vídeo", 5000, s.thumb(shots.first { it.kind == Kind.VIDEO })!!.bytes.size)
        s.close(); assertFalse(s.alive.value)
    }

    @Test fun siSeEligeSoloDcim() = runBlocking {
        val st = store("ABCD-1234:DCIM"); assertTrue(DiskSource.hasPhotos(st))
        assertEquals(3, DiskSource.of(st, st).list().toList().sumOf { it.shots.size })
    }

    @Test fun otraCarpetaNoVale() { assertFalse(DiskSource.hasPhotos(store("ABCD-1234:PRIVATE/M4ROOT/THMBNL"))) }
}
