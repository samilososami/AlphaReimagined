package app.alphareimagined

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.Fetching
import app.alphareimagined.data.Look
import app.alphareimagined.data.Looks
import app.alphareimagined.film.Clip
import app.alphareimagined.film.Signal
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de la mesa de color, la estantería y el almacenamiento. Con SHOTS=carpeta y CLIPS=fotogramas de vídeo en log. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class LabShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS")
    private val clips = System.getenv("CLIPS")?.let(::File)
    @After fun ingles() = speak(Tongue.ENGLISH)

    private fun shoot(name: String, dark: Boolean = true, act: () -> Unit = {}, ui: @Composable () -> Unit) {
        assumeTrue(out != null && clips != null)
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(dark) { Box(Modifier.fillMaxSize().background(if (dark && name.startsWith("lab")) Color.Black else tones.bg)) { ui() } } }
        fun spin() = repeat(30) { rule.mainClock.advanceTimeBy(60); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(25) }
        spin(); rule.mainClock.autoAdvance = true; act(); rule.mainClock.autoAdvance = false; spin()
        rule.onRoot().captureRoboImage(File(out!!, "$name.png").path)
    }

    private val looks by lazy { Looks(ApplicationProvider.getApplicationContext(), CoroutineScope(Dispatchers.IO)) }
    private fun frame(n: String, at: Long = 0): Frame { val b = BitmapFactory.decodeFile(File(clips, "fr/$n.png").path); val s = android.graphics.Bitmap.createScaledBitmap(b, 256, 144, true); val x = IntArray(256 * 144); s.getPixels(x, 0, 256, 0, 0, 256, 144); return Frame(at, 256, 144, x) }
    private fun frames(n: String) = List(9) { frame(if (n == "s3") listOf("s3_1", "s3_5", "s3_9", "s3_13", "s3_17", "s3_20")[it * 6 / 9] else n, (it * 2 + 1) * 1_000_000L) }
    private fun clip(g: Gamma, w: Int = 3840, h: Int = 2160, turn: Int = 0) = Clip(Uri.EMPTY, "C0012.MP4", 1_840_000_000, w, h, turn, 18_000_000, 25f, "video/avc", Signal(full = true), g)
    private val racks get() = listOf(Looks.BASE to looks.base) + looks.packs.map { it.id to it.looks }
    private fun look(id: String) = looks.packs.flatMap { it.looks }.first { it.id == id }

    /** Lo que en el móvil pinta la gráfica, aquí lo pinta el procesador con las mismas cuentas. */
    @Composable private fun Screen(n: String, g: Gamma, grade: Grade, edge: Float = 0f) {
        val b = BitmapFactory.decodeFile(File(clips, "fr/$n.png").path); val x = IntArray(b.width * b.height); b.getPixels(x, 0, b.width, 0, 0, b.width, b.height); val p = Plate.of(x, b.width, b.height, g).exposed(grade.stops).print(grade.look?.mini, grade.strength / 100f)
        for (i in x.indices) if (i % b.width > edge * b.width) x[i] = p[i]
        Image(android.graphics.Bitmap.createBitmap(x, b.width, b.height, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
    }

    @Composable private fun Desk(n: String, g: Gamma, grade: Grade, advice: Advice? = null, playing: Boolean = false, edge: Float = 0f, lack: Pair<String, Long>? = null, fetching: Float? = null, racks: List<Pair<String, List<Look>>> = this.racks) =
        LabView(clip(g), g, grade, frames(if (n.startsWith("s3")) "s3" else n), racks, advice, playing, .32f, edge, fetching, lack, true, LabHands()) { Screen(n, g, grade, edge) }

    @Test fun puerta() { speak(Tongue.SPANISH); shoot("lab_door_es") { CompositionLocalProvider(LocalLooks provides looks.packs.flatMap { it.looks }) { LabDoor(frame("s2_0").plate(Gamma.SLOG2, Signal(full = true)), emptyList(), {}, {}) {} } } }
    @Test fun mesa() { speak(Tongue.SPANISH); shoot("lab_desk_es") { Desk("s2_0", Gamma.SLOG2, Grade(look("cinema/vision3-250d"), 100, .333f)) } }
    @Test fun mesaComparar() = shoot("lab_split") { Desk("s3_5", Gamma.SLOG3_CINE, Grade(look("landscape/velvia-50"), 80, 1f), playing = true, edge = .46f) }
    @Test fun mesaSugeridos() { speak(Tongue.SPANISH); shoot("lab_tips_es") { Desk("s3_5", Gamma.SLOG3_CINE, Grade(look("golden/golden-hour"), 100, .667f), Advice(listOf("forest", "day"), listOf(look("golden/golden-hour"), look("landscape/rainforest"), look("vivid/velvia-100")), .667f), lack = "Hora dorada" to 2_010_000) } }
    @Test fun mesaPensando() = shoot("lab_think") { Desk("s2_0", Gamma.SLOG2, Grade(), Advice(listOf("city", "overcast"), emptyList(), 0f, look("cinema/nordic-slate"), false)) }
    @Test fun mesaFuerza() { speak(Tongue.SPANISH); shoot("lab_strength_es", act = { rule.onNodeWithText("Fuerza").performClick() }) { Desk("s2_0", Gamma.SLOG2, Grade(look("vintage/polaroid-690"), 70)) } }
    @Test fun mesaLuz() { shoot("lab_light", act = { rule.onNodeWithText("Light").performClick() }) { Desk("s3_9", Gamma.SLOG3_CINE, Grade(look("portrait/pro-400h"), 100, 1f)) } }
    @Test fun pesado() { speak(Tongue.SPANISH); shoot("lab_heavy_es") { Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) { WeighCard(clip(Gamma.SLOG3_CINE)) {} } } }
    @Test fun curva() { speak(Tongue.SPANISH); shoot("lab_curve_es") { Column(Modifier.background(tones.surface).padding(vertical = 30.dp)) { Curves(Gamma.SLOG3_CINE, Gamma.SLOG3_CINE, {}) {} } } }
    @Test fun hecho() { speak(Tongue.SPANISH); shoot("lab_done_es") { LabDone(Bench.Printed(clip(Gamma.SLOG2), clip(Gamma.SLOG2), Uri.EMPTY, "C0012 Vision3 250D.mp4", 812_000_000), frame("s2_0").plate(Gamma.SLOG2, Signal(full = true)).exposed(.33f).image(look("cinema/vision3-250d").mini), "Movies/Alpha Color", {}, {}, {}, {}) } }

    private fun shelf(name: String, dark: Boolean, here: Set<String>, coming: Map<String, Fetching>, mine: List<Look> = emptyList(), size: Long, act: () -> Unit = {}) = shoot(name, dark, act) { LooksView(looks.packs, here, coming, mine, frame("s2_0").plate(Gamma.SLOG2, Signal(full = true)), size, null, {}, {}, {}, {}, {}, { _, _ -> }, {}) }
    @Test fun estanteria() { speak(Tongue.SPANISH); shelf("lk_shelf_es", false, setOf("cinema", "night"), mapOf("portrait" to Fetching(1_210_000)), listOf(Look("mine/a", "Boda de Marta", "mine", look("golden/amber").mini)), 5_700_000) }
    @Test fun estanteriaNoche() = shelf("lk_shelf_d", true, emptySet(), emptyMap(), size = 0)
    @Test fun estanteriaAutores() { speak(Tongue.SPANISH); shelf("lk_makers_es", false, looks.packs.map { it.id }.toSet(), emptyMap(), size = 20_200_000) { rule.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction())[0].performScrollToIndex(9) } }

    private fun shares() = listOf(
        Share(say.kindApp, say.kindAppNote, 48_000_000, Icons.Phone), Share(say.kindEye, say.kindEyeNote, 58_000_000, Icons.Subjects), Share(say.luts, say.lutsHave(38, 101), 10_300_000, Icons.Film, say.manage), Share(say.kindAside, say.files(214), 186_000_000, Icons.Zip, say.manage),
        Share(say.kindPreviews, say.kindPreviewsNote, 84_000_000, Icons.Image, say.clear), Share(say.kindLight, say.kindLightNote, 0, Icons.Resize), Share(say.kindData, say.kindDataNote, 6_100_000, Icons.Clock),
    )
    @Test fun almacen() { speak(Tongue.SPANISH); shoot("st_all_es", false) { StorageView(shares(), 212_000_000_000) {} } }
    @Test fun almacenElegido() { shoot("st_one", true, { rule.onNodeWithText("Photos set aside").performClick() }) { StorageView(shares(), 212_000_000_000) {} } }
    @Test fun portada() { speak(Tongue.SPANISH); shoot("st_home_es", false) { HomeView(null, 1018, remember_(), {}, {}) } }
    @Composable private fun remember_() = androidx.compose.runtime.remember { HeroState() }
}
