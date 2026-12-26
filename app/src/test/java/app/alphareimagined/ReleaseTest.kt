package app.alphareimagined

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.alphareimagined.core.say
import app.alphareimagined.ui.AlphaTheme
import app.alphareimagined.ui.Release
import app.alphareimagined.ui.Trigger
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El disparador, con el dedo: un toque, medio disparo y del todo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi", application = Application::class)
class ReleaseTest {
    @get:Rule val rule = createComposeRule()
    private var stages by mutableStateOf(true)
    private val log = mutableListOf<String>()

    @Before fun pantalla() { rule.mainClock.autoAdvance = false; rule.setContent { AlphaTheme(true) {
        Release(false, false, true, width = 156.dp, stages = stages, half = { log += if (it) "medio" else "fin" }, trigger = Trigger({ log += "apoya" }, { log += "foto" }, { log += "suelta" }), pull = { log += "zoom$it" })
    } } }
    private fun touch(f: TouchInjectionScope.() -> Unit) { rule.onNodeWithContentDescription(say.shutterButton).performTouchInput(f); rule.mainClock.advanceTimeBy(32) }
    private fun pass(ms: Long) = rule.mainClock.advanceTimeBy(ms)
    private fun seen(vararg s: String) { assertEquals(s.toList(), log); log.clear() }

    @Test fun unToqueEsUnaFoto() { touch { down(center) }; pass(120); seen("apoya"); touch { up() }; seen("foto", "suelta") }

    @Test fun mantenerSoloEnfoca() {
        touch { down(center) }; pass(500); seen("apoya", "medio"); pass(5000); seen()
        touch { up() }; seen("fin", "suelta")
        // Y con el dedo temblando, igual.
        touch { down(center) }; for (i in 1..30) { touch { moveTo(center + Offset(i % 3f, 1f), 16) } }; touch { up() }; seen("apoya", "medio", "fin", "suelta")
    }

    @Test fun deslizarHaciaArribaDispara() {
        touch { down(center) }; pass(500); touch { moveTo(center - Offset(0f, 40f), 50) }; seen("apoya", "medio")
        touch { moveTo(center - Offset(0f, 90f), 50) }; seen("fin", "foto"); pass(900); touch { moveTo(center, 50) }; seen()
        touch { up() }; seen("suelta")
        // Hacia abajo no es nada, y deprisa también vale.
        touch { down(center) }; pass(500); touch { moveTo(center + Offset(0f, 120f), 50) }; touch { up() }; seen("apoya", "medio", "fin", "suelta")
        touch { down(center); moveTo(center - Offset(0f, 90f), 60) }; seen("apoya", "fin", "foto"); touch { up() }; seen("suelta")
    }

    @Test fun sinDosTiemposRespondeAlApoyar() { rule.runOnUiThread { stages = false; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; pass(50); touch { down(center) }; seen("apoya", "foto"); pass(2000); touch { up() }; seen("suelta") }

    @Test fun laPalancaSigueSiendoElZoom() { touch { down(center + Offset(0f, height * .33f)) }; touch { moveTo(center + Offset(width * .3f, height * .33f), 60) }; touch { up() }; seen("zoom1", "zoom0") }

    @Test fun conLectorDePantalla() { rule.onNodeWithContentDescription(say.shutterButton).performSemanticsAction(SemanticsActions.OnClick); seen("apoya", "foto", "suelta") }
}
