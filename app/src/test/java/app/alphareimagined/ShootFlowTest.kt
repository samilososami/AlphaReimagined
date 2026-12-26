package app.alphareimagined

import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.ui.ShootScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La pantalla de disparo entera contra la cámara simulada (FAKECAM), con el dedo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi", application = android.app.Application::class)
class ShootFlowTest {
    @get:Rule val rule = createComposeRule()
    /** Pinta la pantalla de verdad: sin esto, lo que pase al dibujar no lo ve nadie. */
    private fun paint() = rule.runOnUiThread { val v = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view; v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888))) }

    private fun until(ms: Long = 8000, ok: () -> Boolean): Boolean { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)); rule.mainClock.advanceTimeBy(32); if (ok()) return true; Thread.sleep(10) }; return false }
    private fun shows(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()

    @Test fun enfocarDispararYAjustar() {
        assumeTrue(System.getenv("FAKECAM") != null)
        val hub = Hub(ApplicationProvider.getApplicationContext()); hub.prefs.update { it.copy(remoteCopy = false) }
        hub.steer(runBlocking { hub.steerHost("127.0.0.1", 15751) })
        rule.mainClock.autoAdvance = false
        rule.setContent { ShootScreen(hub, {}, {}, {}) }
        assertTrue(until { shows("Wide") && hub.studio.remote.value?.marks?.value?.isNotEmpty() == true }); val r = hub.studio.remote.value!!
        until(3200) { false }
        val button = rule.onNodeWithContentDescription(say.shutterButton)
        // Medio disparo: enfoca y no hay foto.
        button.performTouchInput { down(center) }; assertTrue(until { r.panel.value.focus == Focus.LOCKED && shows(say.slideToShoot) })
        button.performTouchInput { up() }; assertTrue(until { r.panel.value.focus == Focus.NONE }); assertEquals(0, hub.studio.count.value)
        // Del todo.
        button.performTouchInput { down(center) }; until(600) { false }; button.performTouchInput { moveTo(center - Offset(0f, 120f)) }; until(300) { false }; button.performTouchInput { up() }
        assertTrue(until(12_000) { hub.studio.count.value == 1 })
        // La etiqueta abre el dial por la zona de enfoque.
        rule.onNodeWithText("Wide").performClick(); assertTrue(until { shows("Focus area") }); assertFalse(shows("Self-timer"))
        // Pintándose de verdad, sigue abierto y por el mismo sitio.
        repeat(4) { paint(); until(120) { false } }; assertTrue(shows("Focus area")); assertFalse(shows("Self-timer"))
        rule.onNodeWithContentDescription("Close").performClick(); until(60) { false }
        // Y nada más cerrarlo, con el dial aún bajando, ya se puede disparar.
        rule.onNodeWithContentDescription(say.shutterButton).performTouchInput { down(center) }; until(80) { false }; rule.onNodeWithContentDescription(say.shutterButton).performTouchInput { up() }
        assertTrue(until(12_000) { hub.studio.count.value == 2 }); assertFalse(shows("Focus area"))
        hub.disconnect(); until(1500) { false }
    }
}
