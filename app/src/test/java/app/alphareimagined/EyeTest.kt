package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.alphareimagined.core.*
import app.alphareimagined.data.Eye
import app.alphareimagined.data.Ledger
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild

/** El modelo de verdad, el mismo archivo que va en la app, ejecutado en el ordenador. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class EyeTest {
    private val app = RuntimeEnvironment.getApplication()

    /** Fotos etiquetadas a mano: ETIQUETADAS=carpeta con NNN_LETRAS.png y las huellas que da el original. */
    @Test fun aciertaConLasEtiquetadas() {
        val dir = System.getenv("ETIQUETADAS"); assumeTrue(dir != null)
        val files = File(dir!!).listFiles()!!.filter { it.extension == "png" }.sortedBy { it.name }
        val want = ByteBuffer.wrap(File(dir, "huellas.f32").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val themes = Themes(app.assets.open("vision/subjects.bin")); val letters = "RGSPMCINAXFDVO"
        var good = 0; var said = 0; var twin = 1f; var ms = 0L
        Eye.open(app)!!.use { eye ->
            for (f in files) {
                val b = BitmapFactory.decodeFile(f.path); val t = System.nanoTime(); val p = eye.look(b); ms += System.nanoTime() - t
                twin = minOf(twin, Glance(p).like(Glance(Glance.of(FloatArray(768).also { want.get(it) }))))
                val s = themes.of(p) ?: continue
                said++; if (letters[s.ordinal] in f.name.substringAfter('_')) good++
            }
        }
        println("Reconoce $said de ${files.size}, bien $good (${100 * good / said} %), ${ms / files.size / 1_000_000} ms por foto. Peor parecido con el original: $twin")
        assertTrue("$good de $said", good >= said * .9); assertTrue("$said", said >= files.size * .85); assertTrue("$twin", twin > .97f)
    }

    private fun scene(seed: Int, dx: Float = 0f) = Bitmap.createBitmap(160, 107, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val r = java.util.Random(seed.toLong())
        c.drawColor(Color.rgb(r.nextInt(255), r.nextInt(255), r.nextInt(255)))
        repeat(9) { c.drawCircle(r.nextInt(160) + dx, r.nextInt(107).toFloat(), 6f + r.nextInt(26), Paint().apply { color = Color.rgb(r.nextInt(255), r.nextInt(255), r.nextInt(255)) }) }
    }

    @Test fun laMismaEscenaSeParece() {
        Eye.open(app)!!.use { eye ->
            val a = Glance(eye.look(scene(1))); val near = Glance(eye.look(scene(1, 3f))); val other = Glance(eye.look(scene(2)))
            assertEquals(1f, a.like(Glance(eye.look(scene(1)))), .001f)
            assertTrue("${a.like(near)} ${a.like(other)}", a.like(near) > .9f && a.like(near) > a.like(other) + .05f)
        }
    }

    /** Cámara de mentira que solo da miniaturas. */
    private inner class Cam(val shots: List<Shot>, val asked: MutableList<String> = mutableListOf()) : CameraSource {
        override val link = Link.WIFI; override val model = "ZV-E10"; override val canPeek = false; override val alive = MutableStateFlow(true)
        override fun list() = flowOf(Batch(shots, shots.size, shots.size))
        override suspend fun thumb(shot: Shot, priority: Lane.Priority): Mini {
            synchronized(asked) { asked += shot.name }
            return Mini(java.io.ByteArrayOutputStream().also { scene(shot.handle).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray())
        }
        override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Lane.Priority): ByteArray? = null
        override suspend fun fetch(shot: Shot, sink: Sink, priority: Lane.Priority) {}
        override suspend fun ping() {}
        override fun close() {}
    }

    private fun settle(ms: Long = 40_000, done: () -> Boolean) { val t = System.currentTimeMillis() + ms; while (!done() && System.currentTimeMillis() < t) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(15) }; assertTrue("a tiempo", done()) }
    private fun shot(n: Int, name: String, size: Long, sec: Long = n * 300L) = Shot(n, name, size, 6000, 4000, 1_780_000_000_000 + sec * 1000, kindOf(0, name))

    @Test fun miraCadaTomaUnaVezYLoRecuerda() {
        ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        val l = listOf(shot(1, "DSC1.JPG", 10), shot(1, "DSC1.ARW", 20), shot(2, "DSC2.JPG", 11), shot(3, "DSC3.JPG", 12), shot(4, "C4.MP4", 13))
        val hub = Hub(app); assertTrue(hub.curator.able)
        val cam = Cam(l); hub.begin(cam)
        settle { hub.curator.glances.value.size == 5 && hub.curator.looking.value == null }
        assertEquals("el RAW y su JPG, una sola vez", listOf("C4.MP4", "DSC1.JPG", "DSC2.JPG", "DSC3.JPG"), cam.asked.sorted())
        hub.disconnect()
        // Otra sesión, por el otro camino: la hora baila unos segundos, pero son las mismas fotos.
        settle { Ledger(app).glances(Eye.VERSION).size == 5 }
        val again = Hub(app); val b = Cam(l.map { shot(it.handle, it.name, it.size, it.handle * 300L + 2) } + shot(9, "DSC9.JPG", 19))
        again.begin(b); settle { again.shots.value.size == 6 && again.shots.value.all { it.key in again.curator.glances.value } && again.curator.looking.value == null }
        assertEquals(listOf("DSC9.JPG"), b.asked)
        assertTrue("las de otro modelo no valen", Ledger(app).glances(Eye.VERSION + 1).isEmpty())
        // Apagado, no mira nada; al encenderlo, sí.
        again.curator.forget(); settle { Ledger(app).glances(Eye.VERSION).isEmpty() }
        again.recognize(false); again.disconnect(); val c = Cam(l); again.begin(c); settle { again.shots.value.size == 5 && again.reading.value == null }
        repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(15) }
        assertTrue(again.curator.glances.value.isEmpty())
        again.recognize(true); settle { again.curator.glances.value.size == 5 }
        again.disconnect()
    }

    /** De la 1.4.1 a esta: la memoria de la app crece sin perder lo que ya había. */
    @Test fun alActualizarNoSePierdeNada() {
        val f = app.getDatabasePath("ledger.db").also { it.parentFile!!.mkdirs(); it.delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(f, null).use { d ->
            for (t in listOf("saved(key TEXT PRIMARY KEY, loose TEXT, uri TEXT, at INTEGER)", "meta(key TEXT PRIMARY KEY, lens TEXT, iso INTEGER, f REAL, exp REAL, focal REAL, lat REAL, lon REAL, orient INTEGER, place TEXT)",
                "album(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT)", "album_shot(key TEXT PRIMARY KEY, album INTEGER)", "album_day(day TEXT PRIMARY KEY, album INTEGER)", "audit(uri TEXT PRIMARY KEY, key TEXT, sound INTEGER)")) d.execSQL("CREATE TABLE $t")
            d.execSQL("INSERT INTO saved VALUES('dsc1.jpg|10|5','dsc1.jpg|5','content://a',1)"); d.execSQL("INSERT INTO album(name) VALUES('Lisboa')"); d.version = 3
        }
        val l = Ledger(app)
        assertEquals("content://a", l.saved().single().uri); assertEquals("Lisboa", l.shelves().albums.single().name)
        assertTrue(l.glances(Eye.VERSION).isEmpty())
        val g = Glance(Glance.of(FloatArray(768) { it / 768f - .4f }), Subject.CITY)
        l.putGlances(mapOf("a" to g, "b" to g.with(.7f)), Eye.VERSION)
        val back = Ledger(app).glances(Eye.VERSION)
        assertNull(back["a"]!!.crisp); assertEquals(.7f, back["b"]!!.crisp!!, .001f); assertEquals(1f, back["a"]!!.like(g), .001f)
    }

    @Test fun enUnMovilQueNoPuedeNoSeOfrece() {
        ShadowBuild.setSupportedAbis(arrayOf("armeabi-v7a"))
        val hub = Hub(app); assertTrue(!hub.curator.able)
        val cam = Cam(listOf(shot(1, "DSC1.JPG", 10))); hub.begin(cam); settle { hub.shots.value.size == 1 }
        repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue(hub.curator.glances.value.isEmpty()); hub.disconnect()
    }
}
