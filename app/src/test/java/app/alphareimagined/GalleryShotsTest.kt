package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.alphareimagined.core.*
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tarjeta leída de una carpeta del ordenador (CARD=ruta). */
class FolderSource(private val dir: File, override val link: Link = Link.USB) : CameraSource {
    override val model = "ZV-E10"
    override val canPeek = link == Link.USB
    override val alive = MutableStateFlow(true)
    val all = dir.listFiles()!!.filter { !it.name.startsWith(".") }.sortedByDescending { it.lastModified() }.mapIndexed { i, f ->
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(cover(f).path, it) }
        Shot(i, f.name, f.length(), o.outWidth, o.outHeight, f.lastModified(), kindOf(0, f.name))
    }
    private fun cover(f: File) = if (f.extension == "JPG") f else File(dir, ".${f.name}.jpg")
    /** Se queda a medio leer, para ver la barra. */
    var stuck = false
    override fun list() = flow { if (stuck) { emit(Batch(all.take(20), 20, 48)); kotlinx.coroutines.awaitCancellation() } else emit(Batch(all, all.size, all.size)) }
    override suspend fun thumb(shot: Shot): Mini {
        val o = BitmapFactory.Options().apply { inSampleSize = 8 }
        return Mini(ByteArrayOutputStream().also { BitmapFactory.decodeFile(cover(File(dir, shot.name)).path, o).compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray())
    }
    override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Lane.Priority) =
        RandomAccessFile(File(dir, shot.name), "r").use { r -> r.seek(offset); ByteArray(size).also { r.readFully(it) } }
    override suspend fun fetch(shot: Shot, sink: Sink, priority: Lane.Priority) { File(dir, shot.name).readBytes().let { sink.begin(it.size.toLong()); sink.write(it, 0, it.size) } }
    override suspend fun ping() {}
    override fun close() {}
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi", application = App::class)
class GalleryShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS")
    private val card = System.getenv("CARD")

    private fun shoot(name: String, dark: Boolean = false, link: Link = Link.USB, stuck: Boolean = false, before: (Hub, List<Shot>) -> Unit = { _, _ -> }, ui: @Composable (Hub) -> Unit) {
        assumeTrue(out != null && card != null)
        val hub = Hub(RuntimeEnvironment.getApplication())
        val src = FolderSource(File(card!!), link)
        src.stuck = stuck
        hub.begin(src)
        fun spin(n: Int) = repeat(n) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); rule.mainClock.advanceTimeBy(40) }
        rule.mainClock.autoAdvance = false
        spin(25)
        src.all.filterIndexed { i, _ -> i % 9 == 3 }.forEach { hub.markSaved(it, "content://x/${it.handle}") }
        before(hub, src.all)
        rule.setContent { AlphaTheme(dark) { ui(hub) } }
        spin(70)
        rule.onRoot().captureRoboImage(File(out!!, "$name.png").path)
    }

    @Before fun ingles() = speak(Tongue.ENGLISH)

    private fun GalleryState.with(q: Query) = apply { query = q }
    @Composable private fun G(hub: Hub, st: GalleryState) = GalleryScreen(hub, st, {}, {}, {}, {}, {})

    @Test fun rejilla() = GalleryState().let { st -> shoot("g_grid") { G(it, st) } }
    @Test fun eligiendo() = GalleryState().let { st -> shoot("g_pick", true, before = { _, l -> st.picked = l.slice(2..8).map { it.key }.toSet() }) { G(it, st) } }
    @Test fun carpetas() = GalleryState().with(Query(group = Group.DAY)).let { st -> shoot("g_days") { G(it, st) } }
    @Test fun objetivos() = GalleryState().with(Query(group = Group.LENS)).let { st -> shoot("g_lens", true) { G(it, st) } }
    @Test fun visor() = GalleryState().let { st -> shoot("g_view", true, before = { _, l -> st.visible = l.filter { it.kind == Kind.JPEG } }) { ViewerScreen(it, st, 5, {}, {}, {}) } }
    @Test fun leyendo() = GalleryState().let { st -> shoot("g_read", true, Link.WIFI, stuck = true) { G(it, st) } }
}
