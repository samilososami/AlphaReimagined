package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import app.alphareimagined.core.*
import app.alphareimagined.ui.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild

/** Pasar de una forma de ver la galería a otra: mientras llega la lista nueva se ve la de antes, y no puede fallar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-160dpi", application = App::class)
class GalleryMovesTest {
    @get:Rule val rule = createComposeRule()

    /** Seis días con ocho fotos cada uno; las parecidas entre sí están repartidas por todos los días. */
    private val shots = List(48) { i -> Shot(i, "DSC%05d.JPG".format((i * 29) % 48), 1000L + (i * 17) % 48, 6000, 4000, 1_780_000_000_000 - (i / 8) * 86_400_000L - i * 400_000L, Kind.JPEG) }

    private inner class Cam : CameraSource {
        override val link = Link.WIFI; override val model = "ZV-E10"; override val canPeek = false; override val alive = MutableStateFlow(true)
        override fun list() = flowOf(Batch(shots, shots.size, shots.size))
        override suspend fun thumb(shot: Shot, priority: Lane.Priority): Mini {
            val b = Bitmap.createBitmap(160, 107, Bitmap.Config.ARGB_8888); val c = Canvas(b); val r = java.util.Random(shot.handle % 4L)
            c.drawColor(Color.rgb(r.nextInt(255), r.nextInt(255), r.nextInt(255)))
            repeat(9) { c.drawCircle(r.nextInt(160) + shot.handle / 9f, r.nextInt(107).toFloat(), 6f + r.nextInt(26), Paint().apply { color = Color.rgb(r.nextInt(255), r.nextInt(255), r.nextInt(255)) }) }
            return Mini(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray())
        }
        override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Lane.Priority): ByteArray? = null
        override suspend fun fetch(shot: Shot, sink: Sink, priority: Lane.Priority) {}
        override suspend fun ping() {}
        override fun close() {}
    }

    private fun settle(done: () -> Boolean) { val t = System.currentTimeMillis() + 40_000; while (!done() && System.currentTimeMillis() < t) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }; assertTrue("a tiempo", done()) }

    @Test fun deUnaVistaAOtraSinFallar() {
        ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        val hub = Hub(RuntimeEnvironment.getApplication()); hub.begin(Cam())
        settle { hub.shots.value.size == 48 && hub.shots.value.all { it.key in hub.curator.glances.value } && hub.curator.looking.value == null }
        val st = GalleryState()
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(true) { GalleryScreen(hub, st, {}, {}, {}, {}, {}) {} } }
        // Fotograma a fotograma, para pillar también los instantes en que la lista aún es la anterior.
        fun run(n: Int = 40) = repeat(n) { rule.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(3) }
        run(); assertEquals(48, st.visible.size)
        val key = shots[20].key
        st.grid.requestScrollToItem(23); run(); val at = st.grid.firstVisibleItemIndex; assertTrue("$at", at > 10)
        st.findLike(key); run(); assertEquals(key, st.visible.first().key); assertTrue("${st.visible.size}", st.visible.size in 6..48); assertEquals(0, st.grid.firstVisibleItemIndex)
        st.leaveLike(); run(); assertEquals(48, st.visible.size); assertEquals("en el mismo sitio", at, st.grid.firstVisibleItemIndex)
        for (q in listOf(Query(sort = Sort.NAME), Query(), Query(sort = Sort.SIZE), Query(), Query(group = Group.SUBJECT), Query(), Query(group = Group.ALIKE), Query(group = Group.DAY), Query(), Query(ascending = true), Query(like = key), Query(sort = Sort.NAME), Query())) {
            st.query = q; run(12)
        }
        assertEquals(48, st.visible.size)
        hub.disconnect()
    }
}
