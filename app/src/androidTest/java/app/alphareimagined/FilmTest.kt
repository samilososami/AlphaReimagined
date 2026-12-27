package app.alphareimagined

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import app.alphareimagined.core.*
import app.alphareimagined.data.Eye
import app.alphareimagined.film.*
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** Lo que solo se puede probar en un Android de verdad: la gráfica, los códecs y el sonido. Los vídeos van en files/clips. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FilmTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(app.filesDir, "clips")
    private fun say(s: String) { Log.i("PRUEBA", s) }
    private fun clip(n: String) = Clip.open(app, Uri.fromFile(File(dir, n)))

    private fun frames(c: Clip, at: List<Long>, r: Recipe?): Pair<Signal, List<Pair<Long, IntArray>>> {
        val e = Enlarger(grain = false); say("directo ${e.bare}")
        try { Projector(app, c.uri, e, c.signal).use { p -> val out = ArrayList<Pair<Long, IntArray>>(); p.pick(at) { _, us -> out += us to e.grab(r ?: Recipe(null), p.signal, W, H) }; return p.signal to out } } finally { e.close() }
    }
    private fun diff(a: IntArray, b: IntArray): Pair<Double, Int> { var s = 0L; var m = 0; for (i in a.indices) for (k in 0..16 step 8) { val d = abs((a[i] shr k and 255) - (b[i] shr k and 255)); s += d; if (d > m) m = d }; return s / (a.size * 3.0) to m }

    /** La gráfica y el procesador, con las mismas cuentas, tienen que dar la misma imagen. */
    @Test fun a_graficaIgualQueProcesador() {
        val c = clip("slog3_1080.mp4"); assertEquals(Gamma.SLOG3_CINE, c.told); say("$c")
        val (s, raw) = frames(c, listOf(1_000_000), null); say("señal $s"); assertTrue(s.full)
        val film = Cube.of(33, Gamma.SLOG3_CINE) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b; Tone.develop(Gamma.SLOG3_CINE, o); View(1.5f, .115f, 1.16f).apply(o) }
        val inv = Cube.of(17, Gamma.PLAIN) { r, g, b, o -> o[0] = b; o[1] = r * .8f; o[2] = g }
        for (g in Gamma.entries) for ((name, look) in listOf("natural" to null, "película" to film, "color" to inv, "slog2" to film.fed(Gamma.SLOG2), "hlg" to film.fed(Gamma.HLG))) {
            val gpu = frames(c, listOf(1_000_000), Recipe(g, .67f, look, .8f)).second.single().second
            val cpu = Plate.of(raw.single().second, W, H, g, s.scale(g)).exposed(.67f).print(look, .8f)
            val (mean, max) = diff(gpu, cpu); say("$g $name media ${"%.3f".format(mean)} máx $max"); assertTrue("$g $name $mean $max", mean < 1.2)
        }
    }

    private fun tracks(f: File): Map<String, MediaFormat> { val x = MediaExtractor(); x.setDataSource(f.path); return (0 until x.trackCount).associate { x.getTrackFormat(it).let { t -> t.getString(MediaFormat.KEY_MIME)!!.substringBefore('/') to t } }.also { x.release() } }

    private fun export(n: String, r: Recipe, cut: (Clip) -> Cut, to: String): File {
        val c = clip(n); val f = File(dir, to); f.delete(); val k = cut(c); val t = System.nanoTime()
        val p = Press(app, c, r, k); var last = 0f; RandomAccessFile(f, "rw").use { x -> p.run(x.fd) { v -> last = v }; if (c.taken > 0) stamp(x.fd, c.taken) }
        assertEquals(1f, last); say("$n -> $to ${k.width}x${k.height} ${k.mime} ${k.rate / 1000} kbps, ${p.frames} fotogramas, ${f.length() / 1000} kB en ${(System.nanoTime() - t) / 1_000_000} ms, original ${c.taken}"); return f
    }

    @Test fun b_exportar() {
        for (n in listOf("slog3_1080.mp4", "vertical.mp4", "a7s_corto.mp4", "mudo.mp4")) {
            val c = clip(n); val g = c.told ?: Gamma.PLAIN; val f = export(n, Recipe(g, .5f), Press::whole, "sale_$n"); val t = tracks(f); val v = t.getValue("video"); val was = tracks(File(dir, n))
            assertEquals(c.width, v.getInteger(MediaFormat.KEY_WIDTH)); assertEquals(c.height, v.getInteger(MediaFormat.KEY_HEIGHT)); assertEquals(c.turn, v.int(MediaFormat.KEY_ROTATION) ?: 0)
            assertEquals(was.containsKey("audio"), t.containsKey("audio")); assertTrue(abs(v.getLong(MediaFormat.KEY_DURATION) - c.duration) < 120_000)
            t["audio"]?.let { a -> say("sonido $a"); assertEquals(MediaFormat.MIMETYPE_AUDIO_AAC, a.getString(MediaFormat.KEY_MIME)); assertTrue(abs(a.getLong(MediaFormat.KEY_DURATION) - was.getValue("audio").getLong(MediaFormat.KEY_DURATION)) < 120_000) }
            assertNull(Clip.open(app, Uri.fromFile(f)).told); if (c.taken > 0) assertEquals(c.taken / 1000, Clip.open(app, Uri.fromFile(f)).taken / 1000)
            // Lo exportado se ve como se veía al editar.
            val (s, raw) = frames(c, listOf(0), null); val want = Plate.of(raw.single().second, W, H, g, s.scale(g)).exposed(.5f).print(null); val got = frames(Clip.open(app, Uri.fromFile(f)), listOf(0), null).second.single().second
            val (mean, max) = diff(want, got); say("$n igual que al editar: media ${"%.2f".format(mean)} máx $max"); assertTrue("$n $mean", mean < 4)
        }
    }

    /** La copia ligera guarda la señal como venía: revelada, da lo mismo que el original. */
    @Test fun c_copiaLigera() {
        for (n in listOf("slog3_1080.mp4", "legal.mp4")) {
            val c = clip(n); val (s, raw) = frames(c, listOf(0), null); val f = export(n, Recipe(null), Press::light, "ligera.mp4"); val l = Clip.open(app, Uri.fromFile(f)).copy(signal = Signal(origin = s)); assertTrue("${l.width}x${l.height}", minOf(l.width, l.height) in 512..720)
            val (z, small) = frames(l, listOf(0), null); say("$n señal $s, copia $z"); val g = Gamma.SLOG3_CINE; assertEquals(s.scale(g), z.scale(g))
            val (mean, max) = diff(Plate.of(raw.single().second, W, H, g, s.scale(g)).print(null), Plate.of(small.single().second, W, H, g, z.scale(g)).print(null)); say("$n copia: media ${"%.2f".format(mean)} máx $max"); assertTrue("$n $mean", mean < 5)
        }
    }

    /** Al abrir un vídeo se descubre si la gráfica lo estira, y al exportar se deshace. */
    @Test fun d_abrir() {
        val lab = (app.applicationContext as App).hub.lab; val n = "slog3_1080.mp4"
        lab.open(Uri.fromFile(File(dir, n))); val end = System.nanoTime() + 90_000_000_000
        while (lab.state.value is Bench.Opening && System.nanoTime() < end) Thread.sleep(200)
        val c = (lab.state.value as Bench.Ready).clip; assertEquals(Gamma.SLOG3_CINE, lab.gamma.value); assertTrue(lab.frames.value.isNotEmpty()); say("abierto ${c.signal}")
        val f = File(dir, "sale_mesa.mp4"); f.delete(); RandomAccessFile(f, "rw").use { Press(app, c, Recipe(Gamma.SLOG3_CINE), Press.whole(c)).run(it.fd) {} }; say("mesa ${f.length() / 1000} kB")
    }

    /** El camino entero de la sugerencia, con lo justo. En un móvil son segundos; en un emulador sin aceleración, más de veinte minutos. */
    @Test fun e_sugerir() {
        val hub = (app.applicationContext as App).hub; val (s, raw) = frames(clip("slog3_1080.mp4"), listOf(0), null); val eye = Eye.open(app)!!; val t = System.nanoTime()
        val a = kotlinx.coroutines.runBlocking { Colorist(eye, app.assets.open("luts/taste.bin").use(::Taste)).think(listOf(Frame(0, W, H, raw.single().second)), Gamma.SLOG3_CINE, s.scale(Gamma.SLOG3_CINE), hub.looks.packs.map { it.looks.first() }.take(2), emptyList()) {} }
        eye.close(); say("sugiere ${a.scene} ${a.looks.map { it.name }} ${a.stops} en ${(System.nanoTime() - t) / 1_000_000} ms"); assertTrue(a.done && a.looks.isNotEmpty())
    }

    private companion object { const val W = 240; const val H = 135 }
}
