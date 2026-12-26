package app.alphareimagined

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import app.alphareimagined.ui.AlphaTheme
import app.alphareimagined.ui.Crown
import app.alphareimagined.ui.Icons
import app.alphareimagined.ui.Notch
import app.alphareimagined.ui.Spread
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** El dial de dos coronas, con el dedo girando alrededor de su centro. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi", application = Application::class)
class CrownTest {
    @get:Rule val rule = createComposeRule()
    /** Pinta la pantalla de verdad: sin esto, lo que pase al dibujar no lo ve nadie. */
    private fun paint() = rule.runOnUiThread { val v = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view; v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888))) }
    private var a by mutableIntStateOf(1)
    private var b by mutableIntStateOf(0)
    private var more by mutableStateOf(true)
    private var here by mutableStateOf(true)
    private val saved = mutableListOf<String>()
    private var closed = 0

    @Before fun pantalla() = rule.setContent {
        AlphaTheme(true) { Box { if (here) Crown(listOfNotNull(
            Notch("a", Icons.Clock, "Temporizador", listOf("No", "2 s", "5 s", "10 s"), a) { saved += "a$it"; a = it },
            Notch("x", Icons.Tally, "Cuantas", listOf("Una", "Dos"), 0) { saved += "x$it" }.takeIf { more },
            Notch("b", Icons.Image, "Formato", listOf("RAW", "RAW + JPEG", "JPEG"), b) { saved += "b$it"; b = it },
            Notch("f", Icons.Focus, "Fijo", listOf("AF-S"), 0, "No se puede cambiar") { saved += "f$it" },
        ), { closed++ }) } }
    }

    private val inner = 271.9f - 62 - 30; private val outer = 271.9f - 62 * .47f
    /** Un paso de la corona de dentro, en grados. */
    private val step = 50f / inner * (180 / PI).toFloat()
    private fun turn(radius: Float, from: Float, to: Float, ms: Long, rest: Long = 200) = rule.onRoot().performTouchInput {
        fun at(deg: Float): Offset { val r = deg / 180 * PI; return Offset((206 + radius * sin(r)).toFloat() * density, (20 + 271.9 - radius * cos(r)).toFloat() * density) }
        val n = (ms / 8).toInt().coerceAtLeast(2)
        down(at(from)); for (i in 1..n) moveTo(at(from + (to - from) * i / n), 8); if (rest > 0) { advanceEventTime(rest); move(1) }; up()
    }
    private fun tap(radius: Float, deg: Float) = rule.onRoot().performTouchInput { val r = deg / 180 * PI; val p = Offset((206 + radius * sin(r)).toFloat() * density, (20 + 271.9 - radius * cos(r)).toFloat() * density); down(p); advanceEventTime(60); up() }
    private fun shows(name: String) = rule.onNodeWithText(name).assertExists()

    @Test fun laDeDentroEligeElAjuste() {
        shows("Temporizador")
        turn(inner, 20f, 20f - step * 2, 500); rule.waitForIdle(); shows("Formato"); assertEquals(emptyList<String>(), saved)
        tap(inner, step); rule.waitForIdle(); shows("Fijo"); shows("No se puede cambiar")
        // Pasado el tope no hay nada más: vuelve.
        turn(inner, 20f, -60f, 300, 0); rule.waitForIdle(); shows("Fijo")
        turn(outer, 10f, -20f, 300); rule.waitForIdle(); assertEquals("un ajuste fijo no se toca", emptyList<String>(), saved.filter { it != "f0" })
    }

    /** Como en el móvil, con un fotograma entre toque y toque: cambiar de ajuste a mitad de giro no suelta el dedo. */
    @Test fun elGiroNoSeCorta() {
        fun at(deg: Float, k: Float): Offset { val r = deg / 180 * PI; return Offset((206 + inner * sin(r)).toFloat() * k, (20 + 271.9 - inner * cos(r)).toFloat() * k) }
        rule.onRoot().performTouchInput { down(at(20f, density)) }; rule.waitForIdle()
        for (i in 1..30) { rule.onRoot().performTouchInput { moveTo(at(20f - step * 3 * i / 30, density), 16) }; rule.waitForIdle() }
        rule.onRoot().performTouchInput { advanceEventTime(200); move(1); up() }; rule.waitForIdle()
        shows("Fijo"); assertEquals(emptyList<String>(), saved)
    }

    @Test fun laDeFueraEligeElValor() {
        turn(outer, 30f, -40f, 600); rule.waitForIdle(); assertEquals("a3", saved.last()); assertEquals(3, a)
        turn(outer, -30f, 60f, 300, 0); rule.waitForIdle(); assertEquals(0, a)
        tap(outer, 12f); rule.waitForIdle(); assertEquals(1, a)
        // Tocar el valor que ya está no lo cambia de sitio.
        tap(outer, 0f); rule.waitForIdle(); assertEquals(1, a)
    }

    @Test fun alCerrarConLaCoronaGirandoSeGuarda() {
        rule.mainClock.autoAdvance = false
        turn(outer, 30f, -40f, 200, 0); rule.mainClock.advanceTimeBy(40); here = false; rule.mainClock.advanceTimeBy(100)
        assertEquals("a3", saved.last())
    }

    /** Al quitar el intervalo desaparece el ajuste de cuántas fotos: se queda en el que se estaba tocando. */
    @Test fun apareceYDesapareceUnAjuste() {
        turn(inner, 20f, 20f - step * 2, 500); rule.waitForIdle(); shows("Formato")
        more = false; rule.waitForIdle(); shows("Formato")
        turn(inner, 0f, step, 400); rule.waitForIdle(); shows("Temporizador")
        // Y si la cámara cambia el valor por su cuenta, la corona la sigue.
        a = 3; rule.waitForIdle(); tap(outer, 0f); rule.waitForIdle(); assertEquals(3, a)
    }

    /** Pintarlo no hace nada más que pintarlo. Una vez, cerrar el trazo de la marca llamaba a cerrar el dial. */
    @Test fun pintarloNoLoCierra() {
        repeat(3) { paint() }; assertEquals(0, closed); assertEquals(emptyList<String>(), saved)
        turn(inner, 20f, 20f - step * 2, 300); paint(); rule.waitForIdle(); shows("Formato"); assertEquals(0, closed)
    }

    @Test fun conLectorDePantalla() {
        rule.onNodeWithContentDescription("Temporizador").performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }; rule.waitForIdle(); assertEquals(2, a)
        rule.onNodeWithContentDescription(app.alphareimagined.core.say.close).performTouchInput { down(center); up() }; rule.waitForIdle(); assertEquals(1, closed)
    }

    @Test fun reparto() {
        val s = Spread(listOf(20f, 100f, 40f), 200f, 20f)
        assertEquals(0f, s.angle(0f), .001f); assertTrue(s.angle(1f) in 22.8f..23f); assertEquals(s.angle(1f) / 2, s.angle(.5f), .001f); assertTrue(s.angle(2.2f) > s.angle(2f)); assertTrue(s.angle(-.3f) < 0)
        assertEquals(1, s.nearest(20f)); assertEquals(2, s.nearest(90f)); assertEquals(24f, Spread(listOf(30f), 200f, 20f).step(0f), 0f)
    }
}
