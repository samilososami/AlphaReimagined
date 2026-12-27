package app.alphareimagined

import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.Eye
import app.alphareimagined.data.Looks
import app.alphareimagined.film.spread
import app.alphareimagined.film.stretched
import app.alphareimagined.film.Signal
import app.alphareimagined.link.Exit
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import java.util.zip.ZipFile
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** El color: las curvas de Sony, los LUTs y con qué criterio se sugieren. Con CLIPS=carpeta, sobre vídeos de cámaras de verdad. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ColorTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val clips = System.getenv("CLIPS")?.let(::File)
    private val packs = File("../luts/v1")
    private fun near(a: Float, b: Float, e: Float = .0015f, what: String = "") = assertTrue("$what $a no es $b", abs(a - b) <= e)
    private fun near(a: List<Float>, b: FloatArray, e: Float = .0015f) { for (i in a.indices) near(b[i], a[i], e, "$i:") }

    /** Los valores de la tabla de la nota técnica de Sony: negro, gris medio y blanco, sobre 1023. */
    @Test fun curvasDeSony() {
        for ((g, l) in mapOf(Gamma.SLOG3 to listOf(0f to 95f, .18f to 420f, .9f to 598f), Gamma.SLOG2 to listOf(0f to 90f, .18f to 347f, .9f to 582f))) for ((x, c) in l) near(Tone.code(g, x) * 1023, c, .7f, "$g $x")
        for (g in Gamma.entries) for (x in listOf(.0f, .004f, .05f, .18f, .9f, 3f)) if (g != Gamma.PLAIN) near(Tone.linear(g, Tone.code(g, x)), x, .002f + x * .001f, "$g")
        for (g in Gamma.entries) for (v in listOf(floatArrayOf(.18f, .18f, .18f), floatArrayOf(.5f, .1f, .05f), floatArrayOf(.02f, .05f, .3f))) { val w = v.copyOf(); Tone.record(g, w); Tone.develop(g, w); near(v.toList(), w, .004f) }
    }

    /** Los mismos números que da `tools/`, con el que se eligieron los LUTs. */
    @Test fun igualQueLaHerramienta() {
        for ((x, y) in VIEW) { val v = x.toFloatArray(); Tone.NATURAL.apply(v); near(y, v) }
        val a = floatArrayOf(.41f, .5f, .6f); Tone.develop(Gamma.SLOG3_CINE, a); near(S3, a, .003f)
        val b = floatArrayOf(.41f, .5f, .6f); Tone.develop(Gamma.SLOG2, b); near(S2, b, .006f)
        // Una gráfica que estira se distingue aunque la imagen, como casi todas en log, tenga la media justo donde estirar no cambia nada.
        val log = FloatArray(999) { .24f + .4f * it / 998 }; val much = FloatArray(999) { ((log[it] * 255 - 16) / 219).coerceIn(0f, 1f) }
        fun told(x: FloatArray) = stretched(spread(log.copyOf()), spread(x.map { it + .006f }.toFloatArray()))
        assertTrue(told(much)); assertFalse(told(log))
        // Una señal en el tramo legal se lleva a la escala de la curva; una entera, y su copia ligera, se dejan.
        near(Signal().scale(Gamma.SLOG3).let { (k, m) -> .5f * k + m }, (438 + 64) / 1023f); assertEquals(1f to 0f, Signal(full = true).scale(Gamma.SLOG3)); assertEquals(1f to 0f, Signal(origin = Signal(full = true)).scale(Gamma.SLOG3)); assertEquals(1f to 0f, Signal().scale(Gamma.PLAIN)); assertEquals(1f to 0f, Signal().scale(null)); near(Signal(full = true, stretched = true).scale(Gamma.HLG).let { (k, m) -> 0f * k + m }, 64 / 1023f)
    }

    @Test fun curvaDeCadaVideo() {
        assumeTrue(clips != null)
        fun gamma(n: String, max: Int = Int.MAX_VALUE): Pair<Gamma?, Long> { var sum = 0L; val g = RandomAccessFile(File(clips, n), "r").use { f -> runBlocking { Rushes.gamma(f.length()) { at, k -> if (k > max) null else { sum += k; f.seek(at); ByteArray(k).let { b -> val r = f.read(b); if (r < 0) null else b.copyOf(r) } } } } }; return g to sum }
        val s3 = gamma("slog3.mp4"); assertEquals(Gamma.SLOG3_CINE, s3.first); assertTrue("lee ${s3.second}", s3.second < 10_000)
        assertEquals(Gamma.SLOG2, gamma("slog2s.mp4").first); assertEquals(Gamma.PLAIN, gamma("a7s.mp4").first)
        // Sin los datos del primer fotograma, el texto del final.
        assertEquals(Gamma.SLOG3_CINE, gamma("slog3_1080.mp4").first)
        assertNull(runBlocking { Rushes.gamma(5000) { _, n -> ByteArray(n) } }); assertNull(runBlocking { Rushes.gamma(5000) { _, _ -> null } })
        assertEquals(Gamma.HLG, Rushes.named("<NonRealTimeMeta><Item name=\"CaptureGammaEquation\" value=\"rec2100-hlg\"/>")); assertEquals(Gamma.SLOG3, Gamma.named("s-log3", "s-gamut3")); assertEquals(Gamma.PLAIN, Gamma.named("s-cinetone")); assertEquals(Gamma.PLAIN, Gamma.named("rec709"))
    }

    private fun looks(exit: (suspend () -> Exit)? = null, home: String = "") = Looks(app, CoroutineScope(Dispatchers.IO), exit, home)

    /** Los cien están, se leen enteros, y la miniatura con la que se enseñan es la misma imagen. */
    @Test fun losCien() {
        val l = looks(); assertEquals(8, l.packs.size); assertEquals(100, l.packs.sumOf { it.looks.size }); assertEquals(100, l.packs.flatMap { it.looks }.map { it.id }.toSet().size)
        val v = FloatArray(3); val w = FloatArray(3); var worst = 0f to ""; val wrong = ArrayList<String>()
        for (p in l.packs) {
            val f = File(packs, p.id + ".zip"); assertEquals(p.id, p.size, f.length())
            ZipFile(f).use { z ->
                assertNotNull(z.getEntry("CREDITS.txt"))
                for (k in p.looks) {
                    assertNotNull(k.id, k.maker); assertTrue(k.fits.isNotEmpty())
                    val c = z.getInputStream(z.getEntry(k.id.substringAfter('/') + ".cube")).use { Cube.read(it, k.name, k.mini.takes) }; assertEquals(33, c.side)
                    var d = 0f; var n = 0
                    for (a in 1..8) for (b in 1..8) for (e in 1..8) if (abs(a - b) < 4 && abs(b - e) < 4) { c.at(a / 9f, b / 9f, e / 9f, v); k.mini.at(a / 9f, b / 9f, e / 9f, w); for (i in 0..2) d += abs(v[i] - w[i]); n += 3 }
                    if (d / n > worst.first) worst = d / n to k.id
                    // Sin que el nombre ayude: para qué señal parece hecho.
                    if ((Cube.diet("x", c) == Gamma.PLAIN) != (c.takes == Gamma.PLAIN)) wrong += k.id
                }
            }
        }
        println("miniatura más distinta $worst, señal mal adivinada en $wrong"); assertTrue("$worst", worst.first < .012f); assertTrue("$wrong", wrong.size <= 4)
    }

    @Test fun leerLuts() {
        val inv = "TITLE \"Neg\"\n# nota\nLUT_3D_SIZE 2\nDOMAIN_MIN 0 0 0\nDOMAIN_MAX 1.0 1.0 1.0\n1 1 1\n0 1 1\n1 0 1\n0 0 1\n1 1 0\n0 1 0\n1 0 0\n0 0 0\n"
        val v = FloatArray(3); Cube.read(inv.byteInputStream(), "a.cube").also { assertEquals(Gamma.PLAIN, it.takes) }.at(.25f, .5f, 1f, v); near(listOf(.75f, .5f, 0f), v)
        // Con curva previa, con otro rango y con notación científica.
        Cube.read(("LUT_1D_SIZE 2\nLUT_3D_SIZE 2\n0 0 0\n.5 .5 .5\n" + inv.substringAfter("1.0 1.0 1.0\n")).byteInputStream(), "a").at(1f, 1f, 0f, v); near(listOf(.5f, .5f, 1f), v)
        Cube.read(inv.replace("DOMAIN_MAX 1.0 1.0 1.0", "DOMAIN_MAX 2 2 2").replace("0 0 0\n", "0 0 1e-7\n").byteInputStream(), "a").at(1f, .5f, 0f, v); near(listOf(.5f, .75f, 1f), v)
        Cube.read("LUT_1D_SIZE 3\n0 0 0\n.25 .25 .25\n1 1 1\n".byteInputStream(), "a").at(.5f, .25f, 1f, v); near(listOf(.25f, .125f, 1f), v, .01f)
        // En un .3dl el azul va primero y son enteros.
        Cube.read(("0 512 1023\n" + (0..26).joinToString("\n") { "${it / 9 * 2047} ${it / 3 % 3 * 2047} ${it % 3 * 2047}" }).byteInputStream(), "a.3dl").at(1f, .5f, .25f, v); near(listOf(1f, .5f, .25f), v, .002f)
        Cube.hald(IntArray(64) { i -> (255 shl 24) or (i % 4 * 85 shl 16) or (i / 4 % 4 * 85 shl 8) or i / 16 * 85 }, Gamma.PLAIN).at(.3f, .6f, .9f, v); near(listOf(.3f, .6f, .9f), v)
        for (bad in listOf("", "hola", "LUT_3D_SIZE 2\n0 0 0\n", "LUT_3D_SIZE 999\n0 0 0", "LUT_3D_SIZE x")) try { Cube.read(bad.byteInputStream(), "a"); fail(bad) } catch (_: Told) {}
        val c = Cube.read(inv.byteInputStream(), "a"); for ((n, g) in listOf("SLog3SGamut3.CineToLC-709" to Gamma.SLOG3_CINE, "Slog3-S-Gamut3.Cine To s709 V200" to Gamma.SLOG3_CINE, "S-Log2 warm" to Gamma.SLOG2, "slog3_sgamut3_to_709" to Gamma.SLOG3, "Teal" to Gamma.PLAIN)) assertEquals(n, g, Cube.diet(n, c))
    }

    /** Descargar, cortar a medias, importar, cambiar para qué señal es y borrar. */
    @Test fun estanteria() {
        val asked = Collections.synchronizedList(ArrayList<String>()); val server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1")); var cut = true; var bad = false
        thread(isDaemon = true) { while (true) { val c = try { server.accept() } catch (_: Exception) { break }; thread(isDaemon = true) { c.use { s -> runCatching {
            val h = s.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine() }.takeWhile { it.isNotEmpty() }.toList() }; val name = h[0].split(' ')[1].removePrefix("/"); val from = h.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            asked += "$name $from"; val b = File(packs, name).readBytes().also { if (bad) it[9000] = 0 }; val o = s.getOutputStream(); o.write("HTTP/1.1 ${if (from > 0) 206 else 200} X\r\nContent-Length: ${b.size - from}\r\nConnection: close\r\n\r\n".toByteArray())
            val n = if (cut) { cut = false; 400_000 } else b.size - from; o.write(b, from, n); o.flush()
        } } } } }
        val l = looks({ Exit({ it.openConnection() as HttpURLConnection }) }, "http://127.0.0.1:${server.localPort}/"); l.load()
        fun wait(until: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (System.nanoTime() < end && !until()) Thread.sleep(20); assertTrue("$asked ${l.coming.value.mapValues { it.value.why }}", until()) }
        val two = l.packs.filter { it.id == "night" || it.id == "mono" }; val k = l.pack("night")!!.looks.first(); assertFalse(l.ready(k))
        l.get(two); wait { l.here.value.size == 2 }; assertEquals(listOf("night.zip 0", "night.zip 400000", "mono.zip 0"), asked); assertTrue(l.coming.value.isEmpty())
        assertTrue(l.ready(k)); assertEquals(33, l.cube(k)!!.side); assertEquals(Gamma.SLOG3_CINE, l.cube(k)!!.takes); assertEquals(two.sumOf { it.size }, l.size)
        // Al volver a abrir siguen ahí; uno estropeado no se da por bueno.
        looks().also { it.load(); assertEquals(setOf("night", "mono"), it.here.value) }
        bad = true; l.get(listOf(l.pack("vivid")!!)); wait { l.coming.value["vivid"]?.why != null }; assertEquals(say.updateDamaged, l.coming.value["vivid"]!!.why); assertFalse("vivid" in l.here.value); bad = false
        l.drop(listOf("night")); assertEquals(setOf("mono"), l.here.value); assertFalse(l.ready(k)); assertEquals(l.pack("mono")!!.size, l.size)
        val dir = kotlin.io.path.createTempDirectory("luts").toFile(); val a = File(dir, "Mi look.cube").apply { writeText("LUT_3D_SIZE 2\n1 1 1\n0 1 1\n1 0 1\n0 0 1\n1 1 0\n0 1 0\n1 0 0\n0 0 0\n") }; val b = File(dir, "foto.jpg").apply { writeBytes(ByteArray(900) { it.toByte() }) }
        assertEquals(1, runBlocking { l.add(listOf(android.net.Uri.fromFile(a), android.net.Uri.fromFile(b))) }); val m = l.mine.value.single(); assertEquals("Mi look", m.name); assertTrue(l.ready(m)); assertEquals(Gamma.PLAIN, l.cube(m)!!.takes)
        l.feed(m, Gamma.SLOG2); assertEquals(Gamma.SLOG2, l.mine.value.single().mini.takes); l.remove(l.mine.value.single()); assertTrue(l.mine.value.isEmpty()); server.close()
    }

    /** Los ocho paquetes, desde GitHub de verdad (EN_LINEA=1). */
    @Test fun desdeGitHub() {
        assumeTrue(System.getenv("EN_LINEA") != null)
        val l = Looks(RuntimeEnvironment.getApplication(), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), { Exit({ it.openConnection() as HttpURLConnection }) }); l.load(); l.get(l.packs)
        val end = System.nanoTime() + 90_000_000_000; while (System.nanoTime() < end && l.here.value.size < 8 && l.coming.value.none { it.value.why != null }) Thread.sleep(50)
        assertTrue("${l.coming.value.mapValues { it.value.why }}", l.here.value.size == 8); val all = l.packs.flatMap { it.looks }; assertEquals(100, all.size); for (k in all) assertEquals(33, l.cube(k)!!.side)
    }

    private fun frames(n: String): List<Frame> { val b = BitmapFactory.decodeFile(File(clips, "fr/$n.png").path); val s = android.graphics.Bitmap.createScaledBitmap(b, 256, 144, true); val x = IntArray(256 * 144); s.getPixels(x, 0, 256, 0, 0, 256, 144); return listOf(Frame(0, 256, 144, x)) }

    /** La ia, con metraje de una A7S III en S-Log3 y de una A7S II en S-Log2: qué ve y qué propone. */
    @Test fun sugerencias() {
        assumeTrue(clips != null)
        val eye = Eye.open(File("src/main/assets/vision/eye.onnx").let { f -> java.io.FileInputStream(f).channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, f.length()) })
        val taste = File("src/main/assets/luts/taste.bin").inputStream().use(::Taste); val all = looks().packs.flatMap { it.looks }
        fun go(n: String, g: Gamma) = runBlocking { Colorist(eye, taste).think(frames(n), g, 1f to 0f, all, emptyList()) {} }.also { a -> println("$n: ${a.scene} ${a.stops} -> ${a.looks.map { it.name }}") }
        val forest = go("s3_5", Gamma.SLOG3_CINE); assertTrue("forest" in forest.scene); assertTrue("${forest.stops}", forest.stops in .3f..1.4f); assertEquals(3, forest.looks.size); assertTrue(forest.looks.none { it.pack == "night" || it.pack == "mono" })
        val city = go("s2_0", Gamma.SLOG2); assertTrue("city" in city.scene); assertTrue(city.looks.none { it.pack == "night" }); eye.close()
    }

    private companion object {
        val VIEW = listOf(listOf(.18f, .18f, .18f) to listOf(.4286f, .4286f, .4286f), listOf(.9f, .9f, .9f) to listOf(.7815f, .7815f, .7815f), listOf(.5f, .1f, .05f) to listOf(.6534f, .3313f, .2383f), listOf(.02f, .05f, .3f) to listOf(.1407f, .2295f, .5329f), listOf(4f, 3f, 2f) to listOf(.9684f, .9484f, .9126f), listOf(-.01f, .2f, .02f) to listOf(0f, .4404f, .172f))
        val S3 = listOf(-.023f, .3086f, 1.1967f)
        val S2 = listOf(.0284f, .5238f, 1.2016f)
    }
}
