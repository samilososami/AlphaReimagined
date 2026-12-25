package app.alphareimagined

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.alphareimagined.ui.AlphaTheme
import app.alphareimagined.ui.Dial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El anillo con toques de verdad, dentro de una pantalla que también se desplaza, como en Ajustes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi", application = Application::class)
class DialTest {
    @get:Rule val rule = createComposeRule()
    private val marks = listOf("Original", "95", "90", "85", "80", "75", "70", "60", "50")
    private var at by mutableIntStateOf(0)
    private var here by mutableStateOf(true)
    private val saved = mutableListOf<Int>()
    private val near = mutableListOf<Int>()

    @Before fun pantalla() = rule.setContent {
        AlphaTheme(true) { Column(Modifier.verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(200.dp))
            Box(Modifier.fillMaxWidth()) { if (here) Dial(marks, at, "anillo", near = { near += it }) { saved += it; at = it } }
            Spacer(Modifier.height(1500.dp))
        } }
    }

    private fun touch(f: TouchInjectionScope.() -> Unit) = rule.onNodeWithContentDescription("anillo").performTouchInput(f)
    /** Arrastra [steps] marcas en [ms]; al final se queda quieto [rest] ms antes de soltar. */
    private fun TouchInjectionScope.pull(steps: Float, ms: Long, rest: Long = 0) {
        val dx = -steps * width * .235f; val n = (ms / 8).toInt().coerceAtLeast(2); val from = center - Offset(dx / 2, 0f)
        down(from)
        for (i in 1..n) moveTo(from + Offset(dx * i / n, 0f), 8)
        if (rest > 0) { advanceEventTime(rest); move(1) }
        up()
    }

    @Test fun despacioVaPegadoAlDedo() {
        touch { pull(2.15f, 900, 200) }; rule.waitForIdle()
        assertEquals(listOf(2), saved); assertEquals(listOf(1, 2), near)
        touch { pull(-1.15f, 700, 200) }; rule.waitForIdle()
        assertEquals(1, at)
    }

    @Test fun lanzadoLlegaMasLejosYVuelve() {
        touch { pull(1.5f, 100) }; rule.waitForIdle()
        assertTrue("$at", at in 3..5)
        repeat(3) { touch { pull(-2f, 100) }; rule.waitForIdle() }
        assertEquals(0, at)
    }

    @Test fun elDedoLoParaEnMarcha() {
        rule.mainClock.autoAdvance = false
        touch { pull(1.5f, 100) }
        rule.mainClock.advanceTimeBy(60)
        touch { down(center) }; rule.mainClock.advanceTimeBy(600)
        val stopped = near.last()
        rule.mainClock.advanceTimeBy(600); assertEquals(stopped, near.last())
        touch { up() }; rule.mainClock.autoAdvance = true; rule.waitForIdle()
        assertTrue("$stopped $at", at in stopped - 1..stopped + 1); assertEquals(1, saved.size)
    }

    @Test fun tocarUnNumeroLoTrae() {
        touch { click(center + Offset(width * .235f, 0f)) }; rule.waitForIdle()
        assertEquals(1, at)
    }

    @Test fun alSalirEnPlenoGiroTambienSeGuarda() {
        rule.mainClock.autoAdvance = false
        touch { pull(1.5f, 100) }; rule.mainClock.advanceTimeBy(48)
        assertTrue(saved.isEmpty())
        here = false; rule.mainClock.advanceTimeBy(64); rule.waitForIdle()
        assertEquals(1, saved.size); assertTrue("$saved", saved[0] in 3..5)
    }
}
