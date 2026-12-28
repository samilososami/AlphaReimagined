package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.Darkroom
import app.alphareimagined.data.Looks
import app.alphareimagined.data.Scissors
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de editar y de la doble exposición. Con SHOTS=carpeta y DOBLE=fotos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class TwiceShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS"); private val dir = System.getenv("DOBLE")?.let(::File)
    @After fun english() = speak(Tongue.ENGLISH)

    private fun shoot(name: String, act: () -> Unit = {}, ui: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(true) { Box(Modifier.fillMaxSize().background(Color.Black)) { ui() } } }
        fun spin() = repeat(34) { rule.mainClock.advanceTimeBy(60); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(25) }
        spin(); rule.mainClock.autoAdvance = true; act(); rule.mainClock.autoAdvance = false; spin()
        rule.onRoot().captureRoboImage(File(out!!, "$name.png").path)
    }

    private val tool by lazy { org.robolectric.shadows.ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a")); Scissors.open(ApplicationProvider.getApplicationContext())!! }
    private fun sheet(n: Int): Sheet {
        val b = BitmapFactory.decodeFile(File(dir, "pic$n.jpg").path); val g = b.within(640); val x = IntArray(g.width * g.height); g.getPixels(x, 0, g.width, 0, 0, g.width, g.height)
        return Sheet(Uri.EMPTY, "DSC0$n.JPG", b, Negative(x, g.width, g.height, tool.cut(g, g.width, g.height)))
    }
    private fun ideas(a: Sheet, b: Sheet, n: Int = 4) = propose(a.negative, b.negative, a.ratio, b.ratio).take(n).map { p -> val t = if (p.swap) Table(b, a, p.mix, p.place) else Table(a, b, p.mix, p.place); Idea(t, runBlocking { small(t) }) }
    private suspend fun small(t: Table) = Darkroom.develop(t.a!!.tiny, t.b?.tiny, t.a!!.negative, t.mix, t.place)
    private fun big(t: Table) = runBlocking { Darkroom.develop(t.a!!.small, t.b?.small, t.a!!.negative, t.mix, t.place) }.asImageBitmap()

    @Test fun editar() { assumeTrue(out != null && dir != null); speak(Tongue.SPANISH)
        val looks = Looks(ApplicationProvider.getApplicationContext(), CoroutineScope(Dispatchers.IO)); val b = BitmapFactory.decodeFile(File(System.getenv("CLIPS"), "fr/s2.png").path.let { p -> if (File(p).exists()) p else File(System.getenv("CLIPS"), "fr").listFiles()!!.first().path }).let { Bitmap.createScaledBitmap(it, 240, 135, true) }; val x = IntArray(240 * 135); b.getPixels(x, 0, 240, 0, 0, 240, 135)
        shoot("tw_edit_es") { CompositionLocalProvider(LocalLooks provides looks.packs.flatMap { it.looks }) { EditView(Plate.of(x, 240, 135, Gamma.SLOG3_CINE), rememberShow(), {}, {}) {} } } }
    @Test fun puerta() { assumeTrue(out != null && dir != null); shoot("tw_door") { TwiceDoor(rememberShow(), {}) {} } }
    @Test fun mesa() { assumeTrue(out != null && dir != null); speak(Tongue.SPANISH); val l = ideas(sheet(1005), sheet(10)); val t = l[0].table; shoot("tw_desk_es") { TwiceView(t, big(t), Ideas(l, true), null, ::small, TwiceHands()) } }
    @Test fun estilos() { assumeTrue(out != null && dir != null); val l = ideas(sheet(1074), sheet(82)); val t = l[0].table.copy(mix = Mix(Blend.INKS), place = Place()); shoot("tw_styles", { rule.onNodeWithText("Styles").performClick() }) { TwiceView(t, big(t), Ideas(l, true), null, ::small, TwiceHands()) } }
    @Test fun sola() { assumeTrue(out != null && dir != null); speak(Tongue.SPANISH); val t = Table(sheet(447), null, Mix(Blend.ECHO)); shoot("tw_one_es") { TwiceView(t, big(t), null, null, ::small, TwiceHands()) } }
    @Test fun mezcla() { assumeTrue(out != null && dir != null); val l = ideas(sheet(669), sheet(29)); val t = l[0].table; shoot("tw_mix", { rule.onNodeWithText("Mix").performClick() }) { TwiceView(t, big(t), Ideas(l, true), .42f, ::small, TwiceHands()) } }
    @Test fun buscando() { assumeTrue(out != null && dir != null); speak(Tongue.SPANISH); val t = Table(sheet(996), null, Mix(Blend.MIRROR)); shoot("tw_hunt_es") { TwiceView(t, big(t), Ideas(emptyList(), false, 11 to 40), null, ::small, TwiceHands()) } }
    @Test fun guardada() { assumeTrue(out != null && dir != null); speak(Tongue.SPANISH); val t = ideas(sheet(1074), sheet(28))[0].table; val b = runBlocking { Darkroom.develop(t.a!!.small, t.b!!.small, t.a!!.negative, t.mix, t.place) }; shoot("tw_done_es") { TwiceDone(Bath.Saved(Uri.EMPTY, "DSC04971 Silueta.jpg", 9_400_000, b), "Pictures/Alpha Double", {}, {}, {}) {} } }
}
