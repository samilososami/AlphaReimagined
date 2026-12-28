package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.Darkroom
import app.alphareimagined.data.Eye
import java.io.File
import kotlin.math.abs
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

/** La doble exposición de principio a fin, con el recorte y el reconocimiento de verdad. Con DOBLE=carpeta de fotos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class TwiceTest {
    private val dir = System.getenv("DOBLE")?.let(::File)
    private val out = System.getenv("SHOTS")
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun galeria() {
        GalleryProvider.dir = kotlin.io.path.createTempDirectory("galeria").toFile(); GalleryProvider.rows.clear(); GalleryProvider.stuck.clear()
        Robolectric.setupContentProvider(GalleryProvider::class.java, MediaStore.AUTHORITY)
        org.robolectric.shadows.ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
    }

    private fun settle(ms: Long, until: () -> Boolean) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end && !until()) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) } }
    private fun pic(n: Int) = Uri.fromFile(File(dir, "pic$n.jpg"))
    private fun open(hub: Hub, vararg n: Int): Table { hub.twofold.open(n.map(::pic)); settle(30_000) { hub.twofold.state.value is Bath.Ready || hub.twofold.state.value is Bath.Failed }; assertEquals("${Trace.text().takeLast(400)}", Bath.Ready, hub.twofold.state.value); return hub.twofold.table.value }
    private fun Bitmap.dots() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    private fun far(a: Bitmap, b: Bitmap): Double { val x = a.dots(); val y = b.dots(); assertEquals(x.size, y.size); var s = 0L; for (i in x.indices) for (c in 0..16 step 8) s += abs((x[i] shr c and 255) - (y[i] shr c and 255)); return s / (x.size * 3.0) }

    /** Con dos fotos, lo primero que sale ya tiene sentido; y todos los estilos, a la vista en una hoja. */
    @Test fun propuestas() {
        assumeTrue(dir != null)
        val hub = Hub(app); val sheets = ArrayList<List<Bitmap>>()
        val best = listOf(listOf(1005, 10), listOf(10, 1005), listOf(1074, 28), listOf(669, 29), listOf(84, 43), listOf(447, 25), listOf(1027, 82), listOf(58, 54)).associateWith { (a, b) ->
            val t = open(hub, a, b); val l = hub.twofold.ideas.value!!.list
            assertEquals(4, l.size); assertEquals(4, l.map { it.table.mix.blend }.toSet().size)
            sheets += listOf(t.a!!.tiny, t.b!!.tiny) + l.map { it.image } + Blend.entries.map { x -> runBlocking { hub.twofold.wear(x); hub.twofold.sample(hub.twofold.table.value) } }
            l.map { it.table.mix.blend }
        }
        println("propuestas " + best.entries.joinToString("\n") { "${it.key} ${it.value}" })
        // Alguien de espaldas y un bosque: la silueta, y con la persona delante aunque se eligiera la segunda.
        assertEquals(Blend.SILHOUETTE, best.getValue(listOf(1005, 10))[0]); assertEquals(Blend.SILHOUETTE, best.getValue(listOf(10, 1005))[0]); assertEquals(Blend.SILHOUETTE, best.getValue(listOf(1074, 28))[0])
        open(hub, 10, 1005).let { assertEquals("pic1005.jpg", it.a!!.name) }
        // Un puente de noche: las luces, entre las propuestas. Ramas contra el cielo: sombras, entre las primeras.
        assertTrue(Blend.LIGHTS in best.getValue(listOf(84, 43))); assertTrue(Blend.SHADOWS in best.getValue(listOf(447, 25)).take(3))
        if (out != null) {
            val w = 232; val h = 156; val b = Bitmap.createBitmap(w * sheets[0].size, h * sheets.size, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b)
            for ((y, r) in sheets.withIndex()) for ((x, i) in r.withIndex()) c.drawBitmap(i, x * w + 1f, y * h + 1f, null)
            File(out, "doble_hoja.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Lo que se guarda es lo que se veía, a toda la resolución de la primera y con los datos de su cámara. */
    @Test fun guardar() {
        assumeTrue(dir != null)
        val card = File(System.getenv("CARD") ?: return); val hub = Hub(app)
        val a = card.listFiles()!!.first { it.name == "DSC04096.JPG" }; val was = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(a.path, it) }
        for (x in Blend.entries) {
            hub.twofold.open(listOf(Uri.fromFile(a), pic(82))); settle(30_000) { hub.twofold.state.value is Bath.Ready }
            if (hub.twofold.table.value.a!!.name != a.name) hub.twofold.swap(); hub.twofold.wear(x)
            hub.twofold.move(.06f, -.04f, 1.2f, 11f); val seen = runBlocking { hub.twofold.preview(hub.twofold.table.value, false) }; val rough = runBlocking { hub.twofold.preview(hub.twofold.table.value, true) }
            assertTrue(rough.width <= 540); hub.twofold.save(); settle(60_000) { hub.twofold.state.value is Bath.Saved || hub.twofold.wrong.value != null }
            assertNull("$x ${Trace.text().takeLast(300)}", hub.twofold.wrong.value); val s = hub.twofold.state.value as Bath.Saved
            val id = android.content.ContentUris.parseId(s.uri); val row = GalleryProvider.rows[id]!!; val f = GalleryProvider.file(id)
            assertEquals("Pictures/Alpha Double", row.getAsString("relative_path")); assertEquals("DSC04096 ${say.blend(x)}.jpg", s.name); assertEquals(0, row.getAsInteger("is_pending"))
            val b = BitmapFactory.decodeFile(f.path); assertEquals(was.outWidth, b.width); assertEquals(was.outHeight, b.height)
            val d = far(Bitmap.createScaledBitmap(seen, 270, 180, true), Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, seen.width, seen.height, true), 270, 180, true)); println("$x ${b.width}x${b.height} difiere $d"); assertTrue("$x $d", d < 4.5)
            hub.twofold.again(); assertEquals(Bath.Ready, hub.twofold.state.value)
        }
        assertEquals(Blend.entries.size, GalleryProvider.rows.size)
    }

    /** Con una sola foto, busca pareja entre las que hay en el móvil. */
    @Test fun buscaPareja() {
        assumeTrue(dir != null)
        val hub = Hub(app)
        for ((i, f) in dir!!.listFiles()!!.filter { it.name != "pic1005.jpg" }.sortedBy { it.name }.withIndex()) {
            val u = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, android.content.ContentValues().apply { put("_display_name", f.name); put("relative_path", "DCIM/Alpha Reimagined/"); put("is_pending", 0); put("_size", f.length()) })!!
            GalleryProvider.file(android.content.ContentUris.parseId(u)).writeBytes(f.readBytes()); hub.ledger.remember(Shot(0, f.name.replace("pic", "DSC0").replace("jpg", "JPG"), f.length(), 0, 0, 1_798_000_000_000 + i * 60_000, Kind.JPEG), u.toString())
        }
        val t = open(hub, 1005); assertNull(t.b); assertTrue(t.mix.blend.solo); assertNull(hub.twofold.ideas.value)
        var steps = 0; val start = System.nanoTime(); hub.twofold.seek(); settle(100_000) { hub.twofold.ideas.value?.let { if (it.step != null) steps++; it.done } == true }
        val l = hub.twofold.ideas.value!!; println("parejas " + l.list.joinToString { "${it.table.a!!.name}+${it.table.b!!.name} ${it.table.mix.blend} ${it.table.b!!.subject ?: it.table.a!!.subject}" } + " en ${(System.nanoTime() - start) / 1_000_000} ms")
        assertTrue(l.done); assertTrue(steps > 0); assertTrue("${l.list.size}", l.list.size >= 4); assertTrue(l.list.all { "pic1005.jpg" in listOf(it.table.a!!.name, it.table.b!!.name) }); assertTrue(l.list.map { it.table.mix.blend }.toSet().size >= 2)
        // Elegir una la pone en la mesa, y lo mirado queda apuntado para la próxima.
        hub.twofold.wear(l.list[1]); assertSame(l.list[1].table, hub.twofold.table.value); assertTrue(hub.ledger.glances(Eye.VERSION).size >= 15)
        if (out != null) { val b = Bitmap.createBitmap(232 * l.list.size, 156, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); for ((x, i) in l.list.withIndex()) c.drawBitmap(i.image, x * 232f, 0f, null); File(out, "doble_parejas.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        hub.twofold.close(); assertEquals(Bath.Empty, hub.twofold.state.value)
    }

    @Test fun ilegible() {
        val hub = Hub(app); val f = File.createTempFile("ilegible", ".jpg").apply { writeBytes(ByteArray(900) { it.toByte() }) }
        hub.twofold.open(listOf(Uri.fromFile(f))); settle(10_000) { hub.twofold.state.value is Bath.Failed }; assertTrue("${hub.twofold.state.value}", hub.twofold.state.value is Bath.Failed)
    }

    /** Cada estilo cumple lo que dice, con dos grises lisos. */
    @Test fun cuentas() {
        fun flat(v: Int) = Bitmap.createBitmap(IntArray(64 * 48) { (255 shl 24) or (v * 0x10101) }, 64, 48, Bitmap.Config.ARGB_8888)
        fun mix(a: Int, b: Int, x: Blend, w: Float = .5f): Int = runBlocking { val p = flat(a); Darkroom.develop(p, flat(b), Negative(p.dots(), 64, 48, null), Mix(x, w), Place()) }.getPixel(30, 20) and 255
        assertEquals(200, mix(40, 200, Blend.LIGHTS), 3); assertEquals(200, mix(200, 40, Blend.LIGHTS), 3); assertTrue(mix(40, 200, Blend.SHADOWS) < 40); assertEquals(60, mix(60, 255, Blend.SHADOWS), 12)
        assertTrue(mix(90, 90, Blend.ADD) > 110); assertTrue(mix(60, 180, Blend.CLASSIC) in 100..160)
        // Sin peso, la segunda no está.
        assertEquals(mix(120, 0, Blend.CLASSIC, 0f), mix(120, 255, Blend.CLASSIC, 0f)); assertEquals(mix(120, 0, Blend.INKS, 0f), mix(120, 255, Blend.INKS, 0f))
    }
    private fun assertEquals(a: Int, b: Int, d: Int) = assertTrue("$a $b", abs(a - b) <= d)
}
