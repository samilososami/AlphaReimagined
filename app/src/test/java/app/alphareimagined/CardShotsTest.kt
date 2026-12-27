package app.alphareimagined

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.alphareimagined.core.*
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de liberar la tarjeta, reunir y buscar. Solo con SHOTS=carpeta. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class CardShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS")
    @After fun ingles() = speak(Tongue.ENGLISH)

    private fun shoot(name: String, dark: Boolean = false, ui: @Composable () -> Unit) {
        assumeTrue(out != null)
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(dark) { Box(Modifier.fillMaxSize().background(tones.bg)) { Box(Modifier.background(tones.surface).padding(vertical = 26.dp)) { ui() } } } }
        repeat(14) { rule.mainClock.advanceTimeBy(80); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(25) }
        rule.onRoot().captureRoboImage(File(out!!, "$name.png").path)
    }
    private fun shots(n: Int, from: Int = 0) = List(n) { Shot(from + it, "DSC%05d.JPG".format(from + it), 11_400_000, 0, 0, System.currentTimeMillis() - it * 86_400_000L, Kind.JPEG) }
    private fun heaps(): List<Heap> { val all = shots(620); return heaps(all.take(12), null, all, all.drop(40).map { it.key }.toSet(), all.filterIndexed { i, _ -> i % 7 == 1 }) }

    @Test fun liberar() { speak(Tongue.SPANISH); val h = heaps(); shoot("cl_sheet_es") { CleanCard(h.drop(1), h.flatMap { it.shots }.associate { it.key to if (it.handle < 40) Copy.NONE else Copy.WHOLE }, 31_400_000_000) { _, _, _ -> } } }
    private fun paired(): List<Heap> { val all = shots(420) + shots(260).map { it.copy(name = it.name.replace("JPG", "ARW"), size = 24_800_000, kind = Kind.RAW) }; return heaps(emptyList(), null, all, all.drop(120).map { it.key }.toSet(), emptyList(), raw = true) }
    @Test fun borrarRaw() { speak(Tongue.SPANISH); val h = paired(); shoot("cl_raw_es", true) { CleanCard(h, h.flatMap { it.shots }.associate { it.key to if (it.handle < 40) Copy.NONE else Copy.WHOLE }, 31_400_000_000) { _, _, _ -> } } }
    @Test fun rawBorrados() { speak(Tongue.SPANISH); shoot("cl_rawdone_es") { Sweeping(Sweep(258, 260, 258, 258, 6_400_000_000, state = Sweep.State.DONE, alone = 2)) {} } }
    @Test fun porCable() { speak(Tongue.SPANISH); shoot("cl_cable_es") { CableCard(paired().filter { it.partner.isNotEmpty() || it.title == say.sweepCopied }) {} } }
    @Test fun botonLiberar() { speak(Tongue.SPANISH); shoot("cl_button_es") { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(horizontal = 12.dp, vertical = 60.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) { FreeStrip(12_400_000_000, 214, .4f) {}; FreeStrip(3_100_000_000, 214, 1f) {}; FreeStrip(0, 0, 0f) {}; androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) { FreeChip(12_400_000_000) {}; FreeChip(340_000_000) {}; FreeChip(0) {} } } } }
    @Test fun liberarElegidas() { val h = heaps(); shoot("cl_sheet_d", true) { CleanCard(h, h.flatMap { it.shots }.associate { it.key to if (it.handle % 3 == 0) Copy.SMALLER else Copy.WHOLE }, 31_400_000_000) { _, _, _ -> } } }
    @Test fun borrando() { speak(Tongue.SPANISH); shoot("cl_run_es") { Sweeping(Sweep(580, 580, 360, state = Sweep.State.DELETING)) {} } }
    @Test fun borrado() { speak(Tongue.SPANISH); shoot("cl_done_es") { Sweeping(Sweep(580, 580, 580, 577, 8_213_000_000, 3, Sweep.State.DONE)) {} } }
    @Test fun reunir() { speak(Tongue.SPANISH); shoot("ga_found_es") { GatherCard(Gathering.Found(Haul(shots(506).mapIndexed { i, s -> Stray(android.net.Uri.EMPTY, s, if (i % 5 == 0) "Download" else if (i % 11 == 0) "Pictures/Viaje a Menorca" else "DCIM/Cámara Sony", null) }, 120, 14, listOf("Lightroom" to 9))), "DCIM/Alpha Reimagined", {}, {}) {} } }
    @Test fun buscar() { speak(Tongue.SPANISH); val l = Lexicon(File("src/main/assets/vision/words.bin").inputStream()); val c = listOf("playa", "atardecer", "perro", "retrato", "comida", "calle", "barco").map { l.read(it).first() to 5 }; shoot("se_find_es") { SearchCard(l, emptyMap(), c, "mont", focus = false) {} } }
    @Test fun corregir() { speak(Tongue.SPANISH); shoot("se_fix_es", true) { SubjectChoice(Subject.CITY) {} } }

    /** Lo que se ofrece borrar nunca incluye la más nítida, y no se repiten montones vacíos. */
    @Test fun montones() {
        val all = shots(10); val h = heaps(emptyList(), null, all, all.map { it.key }.toSet(), all.take(3))
        assertEquals(listOf(3, 10), h.map { it.shots.size }); assertEquals(0, heaps(emptyList(), null, emptyList(), emptySet(), emptyList()).size)
        val old = all + Shot(99, "DSC99999.JPG", 1, 0, 0, 1000L, Kind.JPEG); assertEquals(listOf(1, 11), heaps(emptyList(), null, old, emptySet(), emptyList()).map { it.shots.size })
    }
}
