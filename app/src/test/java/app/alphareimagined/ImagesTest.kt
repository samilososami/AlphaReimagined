package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.Images
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Miniaturas: de pie, sin barras negras y nunca a medias. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ImagesTest {
    /** Rojo arriba y azul abajo, con la foto a la proporción pedida dentro de un marco negro de w x h. */
    private fun jpeg(w: Int, h: Int, ratio: Float = w / h.toFloat()): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.BLACK)
        val ih = minOf(h.toFloat(), w / ratio); val iw = minOf(w.toFloat(), h * ratio); val x = (w - iw) / 2; val y = (h - ih) / 2
        c.drawRect(x, y, x + iw, y + ih / 2, Paint().apply { color = Color.RED }); c.drawRect(x, y + ih / 2, x + iw, y + ih, Paint().apply { color = Color.BLUE })
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    }

    /** Un ARW mínimo: IFD con el giro y la vista previa detrás. */
    private fun raw(orientation: Int, preview: ByteArray): ByteArray {
        val at = 200_000
        val b = ByteBuffer.allocate(at + preview.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("II".toByteArray()).putShort(42).putInt(8).putShort(3)
        b.putShort(0x0112).putShort(3).putInt(1).putInt(orientation); b.putShort(0x0201).putShort(4).putInt(1).putInt(at); b.putShort(0x0202).putShort(4).putInt(1).putInt(preview.size); b.putInt(0)
        b.position(at); b.put(preview); return b.array()
    }

    private class Fake(val mini: Mini?, val file: ByteArray = ByteArray(0), override val canPeek: Boolean = false) : CameraSource {
        override val link = Link.USB; override val model = "x"; override val alive = MutableStateFlow(true)
        override fun list() = emptyFlow<Batch>()
        override suspend fun thumb(shot: Shot, priority: Lane.Priority) = mini
        override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Lane.Priority) = file.copyOfRange(offset.toInt(), offset.toInt() + size)
        override suspend fun fetch(shot: Shot, sink: Sink, priority: Lane.Priority) {}
        override suspend fun ping() {}
        override fun close() {}
    }

    private fun shot(n: String, size: Long = 1000, kind: Kind = Kind.JPEG) = Shot(1, n, size, 0, 0, 1000, kind)
    private fun images(s: CameraSource?) = Images(ApplicationProvider.getApplicationContext(), { s }, { _, _ -> })
    private fun thumb(n: String, m: Mini) = runBlocking { images(Fake(m)).thumb(shot(n))!! }
    private fun near(what: String, want: Int, got: Int) = assertTrue("$what: ${Integer.toHexString(got)}", kotlin.math.abs(Color.red(want) - Color.red(got)) < 40 && kotlin.math.abs(Color.blue(want) - Color.blue(got)) < 40)

    @Test fun laVerticalSaleDePie() {
        // Girada 270: lo que era arriba queda a la izquierda.
        val b = thumb("v.jpg", Mini(jpeg(160, 120, 1.5f), 8))
        assertTrue("${b.width}x${b.height}", b.height > b.width)
        near("izquierda", Color.RED, b.getPixel(4, b.height / 2)); near("derecha", Color.BLUE, b.getPixel(b.width - 5, b.height / 2))
    }

    @Test fun laQueYaVieneDePieNoSeGiraOtraVez() { val b = thumb("p.jpg", Mini(jpeg(120, 160, 1 / 1.5f), 8)); assertTrue(b.height > b.width); near("arriba", Color.RED, b.getPixel(b.width / 2, 20)) }

    @Test fun sinBarrasEnNingunaProporcion() {
        for ((name, ratio) in listOf("a" to 1.5f, "b" to 16 / 9f, "c" to 1f, "d" to 4 / 3f)) {
            val b = thumb("$name.jpg", Mini(jpeg(160, 120, ratio)))
            assertEquals(name, ratio, b.width / b.height.toFloat(), .07f)
            near("$name arriba", Color.RED, b.getPixel(b.width / 2, 1)); near("$name abajo", Color.BLUE, b.getPixel(b.width / 2, b.height - 2)); near("$name lado", Color.RED, b.getPixel(1, 5))
        }
    }

    @Test fun unaFotoDeNocheNoSeRecortaDeMas() { val b = thumb("n.jpg", Mini(jpeg(160, 120, 1.5f).let { Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888).run { eraseColor(Color.BLACK); ByteArrayOutputStream().also { o -> compress(Bitmap.CompressFormat.JPEG, 90, o) }.toByteArray() } })); assertTrue("${b.width}x${b.height}", b.width == 160 && b.height >= 88) }

    @Test fun laCacheConservaElGiro() {
        thumb("k.jpg", Mini(jpeg(160, 120, 1.5f), 6))
        val b = runBlocking { images(null).thumb(shot("k.jpg"))!! }; assertTrue(b.height > b.width)
    }

    /** La luna: casi todo negro liso. Ni en miniatura ni ya guardada puede parecer una foto rota. */
    @Test fun unaFotoCasiNegraNoEstaRota() {
        val b = Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }; Canvas(b).drawCircle(1500f, 1000f, 40f, Paint().apply { color = Color.LTGRAY })
        val big = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 96, it) }.toByteArray(); val small = ByteArrayOutputStream().also { Bitmap.createScaledBitmap(b, 1616, 1080, true).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        assertTrue(images(null).sound(Kind.JPEG) { big.inputStream() })
        val f = raw(1, small); assertNotNull(runBlocking { images(Fake(null, f, true)).sharp(shot("luna.arw", f.size.toLong(), Kind.RAW)) })
    }

    @Test fun loQueNoSeVeNoSeGuarda() {
        assertNull(runBlocking { images(Fake(Mini(ByteArray(300)))).thumb(shot("mala.jpg")) })
        assertNotNull(thumb("mala.jpg", Mini(jpeg(160, 120))))
    }

    @Test fun laNitidaEnteraYGirada() {
        val f = raw(8, jpeg(1616, 1080)); val s = shot("r.arw", f.size.toLong(), Kind.RAW)
        val b = runBlocking { images(Fake(null, f, true)).sharp(s)!! }
        assertTrue(b.height > b.width); near("derecha", Color.BLUE, b.getPixel(b.width - 3, b.height / 2)); assertEquals(255, Color.alpha(b.getPixel(b.width - 3, b.height / 2)))
        val again = runBlocking { images(null).sharp(s)!! }; assertEquals(b.width, again.width)
    }

    @Test fun seOlvidaLaCacheVieja() {
        val old = File(ApplicationProvider.getApplicationContext<android.app.Application>().cacheDir, "mini").apply { mkdirs() }; File(old, "x").writeText("a medias")
        images(null); repeat(40) { if (old.exists()) Thread.sleep(25) }; assertFalse(old.exists())
    }
}
