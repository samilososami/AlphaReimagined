package app.alphareimagined

import android.os.Looper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.alphareimagined.core.*
import app.alphareimagined.link.UsbLink
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tira de fotogramas de cada giro, de ida y de vuelta. Solo con SHOTS=carpeta. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-160dpi")
class MoveShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS")

    private fun strip(name: String, to: Pose, greet: Boolean = false) {
        assumeTrue(out != null)
        val pose = mutableStateOf(Pose.HOME)
        val hero = HeroState(greet = greet)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            AlphaTheme(false) {
                StageFrame(hero, pose.value, false) {
                    AnimatedContent(pose.value, label = "t", transitionSpec = { fadeIn(tween(320, 260)) togetherWith fadeOut(tween(160)) }) {
                        when (it) {
                            Pose.HOME -> HomeView(null, 0, hero, {}, {})
                            Pose.CABLE -> UsbView(UsbLink.State.Empty, Phase.Offline, hero, {}, {}, {}, {})
                            Pose.WIFI -> WifiView(Phase.Offline, emptyList(), hero, WifiWay.QR, {}, NfcState.NONE, {}, {}, {}, {}, {}, {}, {})
                        }
                    }
                }
            }
        }
        fun run(ms: Int) = repeat(ms / 16) { rule.mainClock.advanceTimeBy(16); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(9) }
        fun take(n: String) = rule.onRoot().captureRoboImage(File(out!!, "${name}_$n.png").path)
        if (greet) { for (i in 0..7) { take("$i"); run(260) }; return }
        run(400)
        pose.value = to
        for (i in 0..7) { take("a$i"); run(180) }
        run(1600)
        pose.value = Pose.HOME
        for (i in 0..7) { take("b$i"); run(180) }
    }

    @Test fun haciaLaMesa() = strip("mv_cable", Pose.CABLE)
    @Test fun haciaLaPantalla() = strip("mv_wifi", Pose.WIFI)
    @Test fun bienvenida() = strip("mv_hola", Pose.HOME, greet = true)

    /** La despedida al desconectar, desde otra pantalla. */
    private fun bye(name: String, link: Link) {
        assumeTrue(out != null)
        val hero = HeroState().apply { farewell(link) }
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(link == Link.WIFI) { StageFrame(hero, Pose.HOME, false) { HomeView(null, 318, hero, {}, {}) } } }
        fun run(ms: Int) = repeat(ms / 16) { rule.mainClock.advanceTimeBy(16); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(9) }
        run(300)
        for (i in 0..7) { rule.onRoot().captureRoboImage(File(out!!, "${name}_$i.png").path); run(330) }
        org.junit.Assert.assertNull(hero.leaving)
    }
    @Test fun adiosCable() = bye("bye_usb", Link.USB)
    @Test fun adiosWifi() = bye("bye_wifi", Link.WIFI)
}
