package app.alphareimagined

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import app.alphareimagined.core.*
import app.alphareimagined.core.Plan
import app.alphareimagined.core.Strip
import app.alphareimagined.data.Aside
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de ordenar el móvil y de las apartadas. Con SHOTS=carpeta y CARDIA=sesión de fotos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class TidyShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS")
    private val session = System.getenv("TIDY")?.let(::File)
    @After fun ingles() = speak(Tongue.ENGLISH)

    private fun shoot(name: String, dark: Boolean = false, act: () -> Unit = {}, ui: @Composable () -> Unit) {
        assumeTrue(out != null && session != null)
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(dark) { Box(Modifier.fillMaxSize().background(tones.bg)) { ui() } } }
        fun spin() = repeat(26) { rule.mainClock.advanceTimeBy(60); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(25) }
        spin(); rule.mainClock.autoAdvance = true; act(); rule.mainClock.autoAdvance = false; spin()
        rule.onRoot().captureRoboImage(File(out!!, "$name.png").path)
    }

    private val prints get() = Prints({ u -> BitmapFactory.decodeFile(File(session, u.substringAfterLast('/').substringBefore('#')).path, BitmapFactory.Options().apply { inSampleSize = 8 }) }, { h -> BitmapFactory.decodeFile(File(session, h.shot.name).path) })
    private val at = java.time.LocalDate.now().minusDays(1).atTime(18, 32).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun held(name: String, size: Long, sec: Int = 0, fav: Boolean = false) = Held(File(session, name).path, Shot(0, name, size, 0, 0, at + sec * 1000L, kindOf(0, name)), starred = fav)
    private fun plan(): Plan {
        val series = listOf(listOf(71, 72, 73, 74), listOf(63, 64, 65), listOf(57, 58, 59), listOf(48, 49, 50, 51), listOf(44, 45, 46)).mapIndexed { s, l ->
            val c = l.mapIndexed { i, n -> Cell(listOfNotNull(held("DSC049$n.JPG", 11_400_000L, -s * 4000 + i, s == 2 && i == 2), held("DSC049$n.ARW", 24_800_000L, -s * 4000 + i).takeIf { s == 0 || i == 1 })) }
            Strip(c, setOfNotNull(c[1].id, c.firstOrNull { it.starred }?.id))
        }
        return Plan(listOf(Twins(held("DSC04923.JPG", 11_400_000), List(17) { held("DSC04923.JPG#$it", 11_400_000) })), series, 2113)
    }

    private val past = listOf(app.alphareimagined.data.Ledger.Tidied(at - 9 * 86_400_000L, 1894, 17, 112, 1_640_000_000), app.alphareimagined.data.Ledger.Tidied(at - 31 * 86_400_000L, 1502, 0, 64, 702_000_000))
    private fun found(p: Plan = plan(), past: List<app.alphareimagined.data.Ledger.Tidied> = emptyList(), fresh: Int = 219) = Tidying.Found(p, .21f, fresh, past)
    @Test fun ordenar() { speak(Tongue.SPANISH); shoot("ti_found_es") { TidyView(found(past = past), prints, {}, {}) {} } }
    @Test fun ordenarOscuro() { shoot("ti_whole", true, { rule.onNodeWithText("Originals").performClick() }) { TidyView(found(), prints, {}, {}) {} } }
    @Test fun unaAUna() { speak(Tongue.SPANISH); val p = plan(); var keep by mutableStateOf(p.strips.flatMap { it.keep }.toSet()); shoot("ti_cull_es", true) { Culling(p.strips, keep, prints, {}) { keep = it } } }
    @Test fun unaAUnaFavorita() { val p = plan().let { Plan(it.twins, it.strips.drop(2), it.seen) }; shoot("ti_cull", true) { Culling(p.strips, p.strips.flatMap { it.keep }.toSet(), prints, {}) {} } }
    @Test fun mirando() { speak(Tongue.SPANISH); shoot("ti_look_es") { TidyView(Tidying.Looking(Tidying.Step.SEE, 212, 640), prints, {}, {}) {} } }
    @Test fun ordenando() { speak(Tongue.SPANISH); shoot("ti_work_es", true) { TidyView(Tidying.Working(118, 214), prints, {}, {}) {} } }
    @Test fun ordenado() { speak(Tongue.SPANISH); shoot("ti_done_es") { TidyView(Tidying.Done(17, 212, 1_640_000_000, 2), prints, {}, {}) {} } }
    @Test fun enOrden() { shoot("ti_none", true) { TidyView(found(Plan(emptyList(), emptyList(), 2113), past, 0), prints, {}, {}) {} } }

    private fun aside() = listOf(23..38, 44..51, 57..59).flatten().map { n -> Aside("2026-12-25/DSC049$n.JPG", Shot(0, "DSC049$n.JPG", 11_400_000, 0, 0, at + n * 1000L, Kind.JPEG), 2_300_000) }
    @Test fun apartadas() { speak(Tongue.SPANISH); shoot("as_grid_es") { AsideView(aside(), 214_000_000, prints, null, null, {}, {}, {}) {} } }
    @Test fun apartadasElegidas() { speak(Tongue.SPANISH); shoot("as_pick_es", true, { for (n in listOf(58, 50, 47)) rule.onNode(hasContentDescription("DSC049$n.JPG", substring = true)).performClick() }) { AsideView(aside(), 214_000_000, prints, null, null, {}, {}, {}) {} } }
    @Test fun apartadasVacio() { shoot("as_none") { AsideView(emptyList(), 0, prints, null, null, {}, {}, {}) {} } }
    @Test fun acceso() { speak(Tongue.SPANISH); shoot("ti_strip_es") { Box(Modifier.padding(14.dp)) { TidyStrip(212, 214_000_000, {}) {} } } }

    /** En el resumen no salen las fotos; una a una se cambia cuáles se quedan, y lo que se pide es justo lo que se ha dejado. */
    @Test fun seElige() {
        assumeTrue(session != null)
        var c: Chores? = null; val p = plan(); val five = say.tidySeries(5)
        rule.setContent { AlphaTheme(false) { TidyView(found(p), prints, {}, {}) { c = it } } }
        rule.onNode(hasContentDescription("DSC04971.JPG", substring = true)).assertDoesNotExist()
        rule.onNodeWithText("Tidy up").performClick(); rule.waitForIdle()
        assertEquals(17, c!!.twins.sumOf { it.spare.size }); assertEquals(p.strips.sumOf { it.frames.size } - 6, c!!.aside.size); assertTrue(c!!.small && c!!.raws); assertEquals(p.strips.map { it.keep }, c!!.kept)
        // El primer toque la enseña; el segundo la elige.
        rule.onNodeWithText(five).performClick(); rule.waitForIdle()
        val one = rule.onNode(hasContentDescription("DSC04971.JPG, ", substring = true)); one.performClick(); one.performClick(); rule.onNodeWithText(say.nextSeries).performClick(); rule.waitForIdle()
        rule.onNodeWithText(say.keepAll).performClick(); rule.onNode(hasContentDescription(say.close)).performClick(); rule.waitForIdle()
        rule.onNodeWithText("Tidy up").performClick(); rule.waitForIdle()
        assertEquals(p.strips.sumOf { it.frames.size } - 6 - 1 - 2, c!!.aside.size); assertTrue(c!!.aside.none { it.cover.shot.name == "DSC04971.JPG" }); assertEquals(3, c!!.kept[1].size)
    }
}
