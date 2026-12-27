package app.alphareimagined

import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.ui.heaps
import java.io.File
import java.io.RandomAccessFile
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

/** Lo que pasa entre la tarjeta y la galería del móvil: liberar la tarjeta, reunir lo que ya había y las fotos disparadas desde el móvil. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class HomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val card = System.getenv("FAKECAM")?.let(::File)
    private val cards = System.getenv("CARDS")?.let(::File); private val raws = cards?.let { File(it, "raws.img") }?.takeIf { it.exists() }

    @Before fun galeria() {
        GalleryProvider.dir = kotlin.io.path.createTempDirectory("galeria").toFile(); GalleryProvider.rows.clear()
        Robolectric.setupContentProvider(GalleryProvider::class.java, MediaStore.AUTHORITY)
    }
    private fun settle(ms: Long, until: () -> Boolean) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end && !until()) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10)); Thread.sleep(10) } }

    /** CARDS/fotos.img: una tarjeta FAT32 con fotos de verdad. */
    @Test fun liberarLaTarjeta() {
        assumeTrue(cards != null)
        val f = File.createTempFile("tarjeta", ".img").apply { deleteOnExit() }; File(cards, "fotos.img").copyTo(f, true)
        val hub = Hub(app); hub.begin(DiskSource.open(FakeReader(listOf(RandomAccessFile(f, "rw")), writable = true)))
        settle(20_000) { hub.shots.value.isNotEmpty() && hub.reading.value == null }
        val all = hub.shots.value; assertTrue("${all.size}", all.size >= 8)
        val mine = all.filter { it.kind == Kind.JPEG }.take(5)
        hub.transfers.start(mine); settle(30_000) { hub.transfers.flow.value?.active == false }
        assertEquals(5, hub.transfers.flow.value!!.saved.size)
        fun uri(s: Shot) = ContentUris.parseId(Uri.parse(hub.saved.value.getValue(s.key)))
        // Una copia se queda a medias, otra se borra del móvil y otra la había comprimido el usuario.
        GalleryProvider.file(uri(mine[0])).let { x -> x.writeBytes(x.readBytes().let { b -> b.copyOf(b.size / 2) + ByteArray(b.size - b.size / 2) }) }; hub.ledger.writableDatabase.delete("audit", null, null)
        GalleryProvider.rows.remove(uri(mine[1]))
        GalleryProvider.file(uri(mine[2])).let { x -> val b = android.graphics.BitmapFactory.decodeFile(x.path); x.outputStream().use { o -> b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, o) } }
        val now = runBlocking { hub.sweeper.copies(all) }
        assertEquals(Copy.WHOLE, now[mine[0].key]); assertEquals(Copy.NONE, now[mine[1].key]); assertEquals(Copy.SMALLER, now[mine[2].key]); assertEquals(all.size - 4, now.values.count { it == Copy.NONE })
        hub.sweeper.start(all, onlyCopied = true); settle(30_000) { hub.sweeper.flow.value?.state == Sweep.State.DONE }
        val r = hub.sweeper.flow.value!!
        assertEquals("$r", 3, r.gone); assertEquals(all.size - 3, r.kept); assertEquals(mine.drop(2).sumOf { it.size }, r.freed)
        assertEquals((all - mine.drop(2).toSet()).map { it.key }.toSet(), hub.shots.value.map { it.key }.toSet())
        val p = ProcessBuilder("fsck.vfat", "-n", f.path).redirectErrorStream(true).start(); val text = p.inputStream.bufferedReader().readText(); assertEquals(text, 0, p.waitFor())
        assertEquals("las copias del móvil, intactas", 4, GalleryProvider.rows.size)
        hub.disconnect(); settle(500) { false }
    }

    /** Vídeos de tres cámaras en una tarjeta: se sabe cuáles van en log leyendo solo su principio, y se pueden filtrar. */
    @Test fun videosEnLog() {
        val f = System.getenv("CLIPS")?.let { File(it, "videos.img") }; assumeTrue(f?.exists() == true)
        val hub = Hub(app); hub.begin(DiskSource.open(FakeReader(listOf(RandomAccessFile(f!!, "r")))))
        settle(20_000) { hub.shots.value.size == 5 && hub.shots.value.all { it.key in hub.metas.value } }
        val by = hub.shots.value.filter { it.kind == Kind.VIDEO }.associate { it.name to hub.metas.value[it.key]?.gamma }
        assertEquals(mapOf("C0001.MP4" to Gamma.SLOG3_CINE, "C0002.MP4" to Gamma.SLOG2, "C0003.MP4" to Gamma.PLAIN), by)
        assertEquals(setOf("C0001.MP4", "C0002.MP4"), select(hub.shots.value, hub.metas.value, emptySet(), Query(log = true)).map { it.name }.toSet())
        // Al volver a abrir la app sigue sabiéndolo.
        settle(1500) { false }; assertEquals(by, Hub(app).ledger.metas().filterKeys { it.startsWith("c000") }.mapKeys { it.key.substringBefore('|').uppercase() }.mapValues { it.value.gamma })
        hub.disconnect(); settle(500) { false }
    }

    /** Fuera los RAW que tienen su JPG en la tarjeta. El que está solo se queda, y también el de un JPG que no se lee entero. */
    @Test fun borrarLosRaw() {
        assumeTrue(raws != null)
        val f = File.createTempFile("tarjeta", ".img").apply { deleteOnExit() }; raws!!.copyTo(f, true)
        val hub = Hub(app); hub.begin(DiskSource.open(FakeReader(listOf(RandomAccessFile(f, "rw")), writable = true)))
        settle(20_000) { hub.shots.value.isNotEmpty() && hub.reading.value == null }
        val all = hub.shots.value; val h = heaps(emptyList(), null, all, emptySet(), emptyList()).first(); assertEquals(say.sweepPaired, h.title)
        val by = all.groupBy { it.name.substringBefore('.') }
        // 1 y 2, con su JPG. 3, solo RAW. 4, su JPG se cortó. 5, el mismo nombre de otra foto. 6, solo JPG.
        assertEquals(setOf("DSC00001", "DSC00002", "DSC00004", "DSC00005"), h.shots.map { it.name.substringBefore('.') }.toSet()); assertTrue(h.shots.all { it.kind == Kind.RAW })
        hub.sweeper.start(h.shots, onlyCopied = false, partner = h.partner); settle(30_000) { hub.sweeper.flow.value?.state == Sweep.State.DONE }
        val r = hub.sweeper.flow.value!!; assertEquals("$r", 2, r.gone); assertEquals(2, r.alone); assertNull(r.error)
        val gone = listOf("DSC00001", "DSC00002").map { n -> by.getValue(n).first { it.kind == Kind.RAW } }; assertEquals(gone.sumOf { it.size }, r.freed)
        assertEquals((all - gone.toSet()).map { it.key }.toSet(), hub.shots.value.map { it.key }.toSet())
        val p = ProcessBuilder("fsck.vfat", "-n", f.path).redirectErrorStream(true).start(); val text = p.inputStream.bufferedReader().readText(); assertEquals(text, 0, p.waitFor())
        // Lo que dice la tarjeta al volver a leerla.
        hub.disconnect(); settle(500) { false }; hub.begin(DiskSource.open(FakeReader(listOf(RandomAccessFile(f, "rw")), writable = true))); settle(20_000) { hub.shots.value.isNotEmpty() && hub.reading.value == null }
        assertEquals((all - gone.toSet()).map { it.name }.sorted(), hub.shots.value.map { it.name }.sorted())
        // Pidiendo además que estén copiados, no sale ninguno.
        val left = heaps(emptyList(), null, hub.shots.value, emptySet(), emptyList()).first(); hub.sweeper.seen(); hub.sweeper.start(left.shots, onlyCopied = true, partner = left.partner); settle(20_000) { hub.sweeper.flow.value?.state == Sweep.State.DONE }; assertEquals(0, hub.sweeper.flow.value!!.gone)
        hub.disconnect(); settle(500) { false }
    }

    private fun put(name: String, path: String, from: File) { val id = GalleryProvider.rows.size + 100L; GalleryProvider.rows[id] = ContentValues().apply { put("_display_name", name); put("relative_path", "$path/"); put("datetaken", 5L); put("is_pending", 0) }; from.copyTo(GalleryProvider.file(id), true) }

    @Test fun reunir() {
        assumeTrue(card != null)
        val jpg = card!!.listFiles()!!.filter { it.extension == "JPG" && !it.isHidden }.sorted(); val other = File.createTempFile("movil", ".jpg").apply { android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888).let { b -> outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) } } }
        put("DSC00001.JPG", "Pictures/Viaje", jpg[0]); put("DSC00002 (1).JPG", "Download", jpg[1]); put("renombrada.jpg", "Pictures/Viaje", jpg[2])
        put("20261224_101010.jpg", "DCIM/Camera", other); put("DSC09999.JPG", "Download", other)
        put("DSC00003.JPG", "DCIM/Alpha Reimagined", jpg[3]); put("DSC00003.JPG", "Pictures/Viaje", jpg[3])
        // La misma foto revelada en Lightroom: sigue diciendo que la hizo la cámara, pero lleva la firma de quien la editó.
        val xmp = "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta><rdf:Description xmp:CreatorTool=\"Adobe Lightroom 9.1 (Android)\"/></x:xmpmeta>".toByteArray()
        val done = File.createTempFile("revelada", ".jpg").apply { writeBytes(jpg[0].readBytes().let { b -> b.copyOf(2) + byteArrayOf(-1, 0xE1.toByte(), ((xmp.size + 2) shr 8).toByte(), (xmp.size + 2).toByte()) + xmp + b.copyOfRange(2, b.size) }) }
        put("DSC00001.jpg", "Pictures/AdobeLightroom", done)
        val hub = Hub(app)
        hub.gatherer.look(); settle(10_000) { hub.gatherer.flow.value is Gathering.Found }
        val h = (hub.gatherer.flow.value as Gathering.Found).haul
        // El proveedor de prueba enseña lo mismo como fotos y como vídeos: las repetidas no cuentan dos veces.
        assertEquals(setOf("DSC00001.JPG", "DSC00002.JPG", "renombrada.jpg"), h.strays.map { it.shot.name }.toSet()); assertEquals(3, h.strays.size); assertTrue(h.twins >= 1)
        assertEquals("Pictures/Viaje" to 2, h.folders.first())
        assertEquals("$h", listOf("Lightroom"), h.edited.map { it.first }); assertTrue(h.folders.none { it.first == "Pictures/AdobeLightroom" })
        hub.gatherer.move(); settle(10_000) { hub.gatherer.flow.value is Gathering.Done }
        assertEquals(Gathering.Done(3, 0), hub.gatherer.flow.value)
        val now = GalleryProvider.rows.values.groupBy { it.getAsString("relative_path").trim('/') }.mapValues { (_, v) -> v.map { it.getAsString("_display_name") }.toSet() }
        assertEquals(setOf("DSC00001.JPG", "DSC00002.JPG", "renombrada.jpg", "DSC00003.JPG"), now["DCIM/Alpha Reimagined"]); assertEquals(setOf("DSC09999.JPG"), now["Download"]); assertEquals(setOf("DSC00001.jpg"), now["Pictures/AdobeLightroom"])
        for ((a, b) in listOf("Adobe Lightroom 9.1 (Android)" to "Lightroom", "Adobe Photoshop Lightroom Classic 14.0 (Windows)" to "Lightroom", "Adobe Photoshop 26.1 (Macintosh)" to "Photoshop", "Capture One 23 Windows" to "Capture One", "Snapseed 2.0" to "Snapseed", "GIMP 2.10.34" to "GIMP", "darktable" to "darktable")) assertEquals(b, Finds.editor(a))
        assertEquals(3, hub.savedCount.value)
        // Y al conectar la cámara salen como descargadas: el nombre, el tamaño y la fecha de disparo coinciden.
        val e = Exif.parse(jpg[0].readBytes().copyOf(128 * 1024))!!; val k = Known(hub.ledger.saved().map { it.key to it.uri })
        assertNotNull(k.find(Shot(9, "DSC00001.JPG", jpg[0].length(), 0, 0, (e.taken ?: 5L) + 4000, Kind.JPEG)))
        assertEquals(parsePtpDate("20261224T153012"), Exif.date("2026:12:24 15:30:12")); assertNull(Exif.date("    :  :     :  :  ")); assertNull(Exif.date(""))
        hub.gatherer.close(); hub.gatherer.look(); settle(10_000) { hub.gatherer.flow.value is Gathering.Found }; assertTrue((hub.gatherer.flow.value as Gathering.Found).haul.strays.isEmpty())
    }

    /** Disparar desde el móvil: la copia queda en la galería, idéntica, y cuenta como descargada. */
    @Test fun disparar() {
        assumeTrue(card != null)
        val hub = Hub(app); hub.steer(runBlocking { hub.steerHost("127.0.0.1", 15750) })
        settle(3000) { hub.studio.remote.value != null }
        assertTrue((hub.phase.value as Phase.Online).remote)
        hub.studio.shoot(); settle(12_000) { hub.studio.count.value == 1 }
        val t = hub.studio.last.value!!; assertEquals("DSC05001.JPG", t.shot.name); assertNotNull(t.picture); assertNotNull(t.uri)
        assertTrue(card!!.listFiles()!!.any { it.length() == t.shot.size && it.readBytes().contentEquals(GalleryProvider.file(ContentUris.parseId(Uri.parse(t.uri))).readBytes()) })
        assertEquals(t.uri, hub.saved.value[t.shot.key])
        // Dos más con el intervalómetro, sin copias.
        hub.prefs.update { it.copy(remoteCopy = false) }
        hub.studio.start(Rhythm(1, 1, 2)); settle(20_000) { hub.studio.count.value == 3 && hub.studio.pace.value == null }
        assertEquals(3, hub.studio.count.value); assertEquals(1, GalleryProvider.rows.size); assertNull(hub.studio.notice.value)
        hub.disconnect(); settle(1500) { false }; assertNull(hub.studio.remote.value); assertEquals(Phase.Offline, hub.phase.value); assertEquals(Purpose.CARD, hub.purpose.value)
    }
}
