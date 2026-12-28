package app.alphareimagined

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.Images
import app.alphareimagined.data.Squeeze
import app.alphareimagined.data.cut
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La galería del móvil, lo justo para guardar, publicar, renombrar y borrar. */
class GalleryProvider : ContentProvider() {
    companion object { val rows = LinkedHashMap<Long, ContentValues>(); /** Las que no se dejan borrar. */ val stuck = HashSet<Long>(); lateinit var dir: File; /** Cuántas veces se ha abierto algo. */ @Volatile var opened = 0; fun file(id: Long) = File(dir, "$id"); fun live() = rows.filterValues { it.getAsInteger("is_pending") != 1 } }
    private fun id(u: Uri) = ContentUris.parseId(u)
    override fun onCreate() = true
    override fun insert(uri: Uri, v: ContentValues?): Uri { val id = rows.size + 1L + (rows.keys.maxOrNull() ?: 0); rows[id] = ContentValues(v); file(id).createNewFile(); return ContentUris.withAppendedId(uri, id) }
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int { rows[id(uri)]?.putAll(v) ?: return 0; return 1 }
    override fun delete(uri: Uri, s: String?, a: Array<String>?): Int { if (id(uri) in stuck) throw SecurityException("no"); file(id(uri)).delete(); return if (rows.remove(id(uri)) != null) 1 else 0 }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = run { opened++; ParcelFileDescriptor.open(file(id(uri)), ParcelFileDescriptor.parseMode(mode)) }
    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = MatrixCursor(p).also { c -> for ((id, v) in rows) if (uri.lastPathSegment?.toLongOrNull()?.let { it == id } ?: true) if (s == null || !s.contains("IN (") || "$id" in s.substringAfter("IN (").substringBefore(")").split(",")) c.addRow(p!!.map { if (it == "_id") id else if (it == "_size") file(id).length() else v[it] }) }
}

/**
 * Cámaras que dicen haber mandado un trozo entero y no lo han hecho, con un RAW auténtico de una ZV-E10 y un JPG
 * con su misma estructura. Pase lo que pase, lo que se ve y lo que se guarda tiene que estar entero.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class WholePhotosTest {
    private val dir = System.getenv("REALCARD")?.let(::File)
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun galeria() {
        GalleryProvider.dir = kotlin.io.path.createTempDirectory("galeria").toFile(); GalleryProvider.rows.clear()
        Robolectric.setupContentProvider(GalleryProvider::class.java, MediaStore.AUTHORITY)
    }

    private fun settle(ms: Long, until: () -> Boolean) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end && !until()) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) } }

    private fun all(port: Int, peeks: Boolean) {
        assumeTrue(dir != null)
        val hub = Hub(app); hub.begin(runBlocking { hub.openHost("127.0.0.1", port) })
        settle(20_000) { hub.shots.value.size == dir!!.listFiles { f -> !f.isHidden }!!.size && hub.reading.value == null }
        val shots = hub.shots.value; assertEquals(2, shots.size)
        for (s in shots) {
            val b = runBlocking { hub.images.sharp(s) }
            if (peeks) { assertNotNull("${s.name}: vista", b); assertFalse(b!!.cut()) } else assertNull(b)
        }
        assertEquals(peeks, hub.source!!.canPeek)
        hub.transfers.start(shots); settle(60_000) { hub.transfers.flow.value?.active == false }
        val t = hub.transfers.flow.value!!; assertEquals("${t.failed.map { it.second }}", 2, t.saved.size)
        for (u in t.saved) { val id = ContentUris.parseId(Uri.parse(u)); val name = GalleryProvider.rows[id]!!.getAsString("_display_name"); assertArrayEquals(name, File(dir!!, name).readBytes(), GalleryProvider.file(id).readBytes()) }
        assertEquals("nada a medias en la galería", 2, GalleryProvider.rows.size)
        hub.disconnect(); settle(1500) { false }
    }

    @Test fun diceCuantoHaLeido() = all(15745, true)
    @Test fun rellenaSinDecirloAlCruzarUnBloque() = all(15746, true)
    @Test fun rellenaSiempre() = all(15747, false)

    @Test fun loRealPasaElExamen() {
        assumeTrue(dir != null)
        for (f in dir!!.listFiles { f -> !f.isHidden }!!) {
            val kind = kindOf(0, f.name); val b = f.readBytes()
            assertNull(f.name, Inspector(kind).apply { feed(b, 0, b.size) }.verdict())
            // Con cualquier troceado sale lo mismo.
            assertNull(f.name, Inspector(kind).apply { var i = 0; while (i < b.size) { val n = minOf(7777, b.size - i); feed(b, i, n); i += n } }.verdict())
            val images = Images(app, { null }, { _, _ -> })
            assertTrue(f.name, images.sound(kind) { f.inputStream() })
            // Otras cámaras cuentan el relleno de detrás como parte de la vista previa: se ve entera, no es una foto rota.
            if (kind == Kind.RAW) {
                val odd = b.copyOf(); val r = java.nio.ByteBuffer.wrap(odd).order(java.nio.ByteOrder.LITTLE_ENDIAN); val n = r.getShort(8)
                for (i in 0 until n) { val e = 10 + i * 12; if (r.getShort(e).toInt() == 0x0202) r.putInt(e + 8, r.getInt(e + 8) + 64) }
                assertNotNull(Inspector(kind).apply { feed(odd, 0, odd.size) }.verdict()); assertTrue(images.sound(kind) { odd.inputStream() })
            }
            for ((from, len) in listOf(b.size / 2 to 40_000, 3 * 1024 * 1024 + 128 * 1024 to 2_000_000)) {
                val bad = b.copyOf().also { it.fill(0xFF.toByte(), from, from + len) }
                assertNotNull("${f.name} con un hueco en $from", Inspector(kind).apply { feed(bad, 0, bad.size) }.verdict())
                assertFalse(f.name, images.sound(kind) { bad.inputStream() })
            }
        }
    }

    @Test fun lasCopiasIncompletasSeRepasanYSeSustituyen() {
        assumeTrue(dir != null)
        // Una galería de la 1.3: la foto figura como guardada, pero le falta un trozo.
        val f = File(dir!!, "DSC00003.JPG"); val first = Hub(app)
        first.begin(runBlocking { first.openHost("127.0.0.1", 15745) }); settle(20_000) { first.shots.value.size == 2 && first.reading.value == null }
        val shot = first.shots.value.first { it.name == f.name }; first.disconnect(); settle(1500) { false }
        val uri = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put("_display_name", f.name); put("is_pending", 0) })!!
        val whole = f.readBytes(); app.contentResolver.openOutputStream(uri)!!.use { it.write(whole.copyOf().also { b -> b.fill(0xFF.toByte(), 3_000_000, 5_000_000) }) }
        first.ledger.remember(shot, uri.toString())

        val hub = Hub(app); settle(15_000) { hub.notice.value != null }
        assertEquals(say.brokenCopies(1), hub.notice.value); assertTrue(hub.ledger.saved().isEmpty()); assertEquals("no se borra hasta tener otra", 1, GalleryProvider.rows.size)
        hub.begin(runBlocking { hub.openHost("127.0.0.1", 15745) }); settle(20_000) { hub.shots.value.size == 2 && hub.reading.value == null }
        assertFalse(shot.key in hub.saved.value)
        hub.transfers.start(listOf(shot)); settle(30_000) { hub.transfers.flow.value?.active == false }
        val row = GalleryProvider.rows.entries.single(); assertEquals(f.name, row.value.getAsString("_display_name")); assertArrayEquals(whole, GalleryProvider.file(row.key).readBytes())
        assertTrue(hub.ledger.broken().isEmpty()); assertTrue(hub.broken.isEmpty()); hub.disconnect(); settle(500) { false }
    }

    /** Comprimir: pesa menos, se ve entera y conserva los datos de disparo. RAW y calidad original, intactos. */
    @Test fun laCompresionSoloTocaLosJpg() {
        assumeTrue(dir != null)
        val hub = Hub(app); hub.prefs.update { it.copy(quality = 70) }
        hub.begin(runBlocking { hub.openHost("127.0.0.1", 15745) }); settle(20_000) { hub.shots.value.size == 2 && hub.reading.value == null }
        hub.transfers.start(hub.shots.value); settle(60_000) { hub.transfers.flow.value?.active == false }
        assertEquals(70, hub.transfers.flow.value!!.quality); assertEquals(2, GalleryProvider.rows.size)
        for ((id, row) in GalleryProvider.rows) {
            val name = row.getAsString("_display_name"); val was = File(dir!!, name).readBytes(); val now = GalleryProvider.file(id).readBytes()
            if (name.endsWith("ARW")) { assertArrayEquals(was, now); continue }
            assertTrue("${now.size}", now.size < was.size * .7)
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeByteArray(now, 0, now.size, o); assertEquals(6000 to 4000, o.outWidth to o.outHeight)
            assertEquals("el giro se conserva", 8, Exif.parse(now)!!.meta.orientation); assertEquals("ZV-E10", Exif.parse(now)!!.model)
            assertTrue(hub.images.sound(Kind.JPEG) { now.inputStream() })
            val s = Squeeze.sample(app, Uri.fromFile(File(dir!!, name)).toString()) ?: error(Trace.text().takeLast(300))
            assertEquals("lo que se anuncia se parece a lo que sale", now.size.toDouble(), s.at(70).size.toDouble(), now.size * .3); assertEquals(was.size.toLong(), s.at(100).size)
        }
        assertTrue("sin restos", app.cacheDir.listFiles()!!.none { it.name.startsWith("foto") }); hub.disconnect(); settle(500) { false }
    }
}
