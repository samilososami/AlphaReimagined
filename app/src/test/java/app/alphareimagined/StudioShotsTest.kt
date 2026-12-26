package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.alphareimagined.core.*
import app.alphareimagined.data.SavedBlue
import app.alphareimagined.link.Nearby
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de manejar la cámara: toma remota, webcam y Bluetooth. Solo con SHOTS=carpeta. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class StudioShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS")
    private val sample: Bitmap? by lazy { System.getenv("SAMPLE")?.let { BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = 4 }) } }
    @After fun ingles() = speak(Tongue.ENGLISH)

    private fun shoot(name: String, dark: Boolean = true, at: Long = 900, ui: @Composable () -> Unit) {
        assumeTrue(out != null)
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(dark) { Box(Modifier.fillMaxSize().background(tones.bg)) { ui() } } }
        repeat(12) { rule.mainClock.advanceTimeBy(at / 12); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
        rule.onRoot().captureRoboImage(File(out!!, "$name.png").path)
    }

    private fun prop(code: Int, now: Long, values: List<Long> = emptyList(), type: Int = Prop.U32, state: Int = 1) = Prop(code, type, values.isNotEmpty(), state, now, null, values, null)
    private fun panel(mode: Long = 1, rolling: Boolean = false, extra: List<Prop> = emptyList()) = Panel(listOf(
        prop(0x500E, mode, listOf(1, 2, 3, 4)), prop(0x5007, 280, listOf(180, 200, 220, 250, 280, 320, 350, 400, 450, 500, 560, 630, 710, 800)), prop(0xD20D, 0x100FA, listOf(0x1001E, 0x1003C, 0x1007D, 0x100A0, 0x100C8, 0x100FA, 0x10140, 0x10190, 0x101F4, 0x103E8)),
        prop(0xD21E, 400, listOf(0xFFFFFF, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1600)), prop(0x5010, 300, listOf(-1000, -700, -300, 0, 300, 700, 1000), Prop.I16), prop(0x5005, 4, listOf(2, 4, 0x8011, 0x8010, 6)),
        prop(0xD218, 68, state = 2), prop(0xD249, 1893, state = 2), prop(0xD25B, 1, state = 2), prop(0xD25C, 1400, state = 2), prop(0xD21D, if (rolling) 1 else 0, state = 2), prop(0xD261, 74, state = 2),
        prop(0x5013, 1, listOf(1, 0x10002, 0x18012, 0x38005, 0x48337)), prop(0x500A, 2, listOf(1, 2, 0x8004, 0x8006)), prop(0xD22C, 1, listOf(1, 2, 3, 0x101, 0x102, 0x103)), prop(0xD253, 3, listOf(1, 2, 3)), prop(0xD252, 2, listOf(1, 2, 3)), prop(0xD211, 1, listOf(1, 2, 3, 4)), prop(0x500B, 0x8001, listOf(0x8001, 0x8002, 0x8004)),
    ).filter { p -> extra.none { it.code == p.code } } + extra)
    private fun still() = mutableStateOf(sample?.let { Still(it) })
    private fun taken() = sample?.let { Taken(Shot(1, "DSC05001.JPG", 1, 0, 0, 0, Kind.JPEG), it, "x") }

    @Test fun disparar() = shoot("st_shoot") { ShootView(Desk("ZV-E10", Link.WIFI, panel(), still(), last = taken()), {}, Hands()) }
    @Test fun dispararEnfocada() { speak(Tongue.SPANISH); shoot("st_focus_es") { ShootView(Desk("ZV-E10", Link.USB, panel(extra = listOf(prop(0xD213, 2, state = 2))), still(), grid = true), {}, Hands(), Knob.APERTURE) } }
    @Test fun grabando() { speak(Tongue.SPANISH); shoot("st_movie_es") { ShootView(Desk("ZV-E10", Link.USB, panel(0x8053, true), still(), rolling = true, last = taken()), {}, Hands(), Knob.EV) } }
    @Test fun cuentaAtras() = shoot("st_count") { ShootView(Desk("ZV-E10", Link.WIFI, panel(), still(), pace = Pace(7, 12, 60), rhythm = Rhythm(10, 10, 60)), {}, Hands(), Knob.WB) }
    @Test fun sinPoderTocarlo() = shoot("st_fixed") { ShootView(Desk("ZV-E10", Link.WIFI, panel(2, extra = listOf(prop(0x5007, 280, state = 2), prop(0xD25B, 0, state = 2))), still()), {}, Hands(), Knob.APERTURE) }
    @Test @Config(qualifiers = "w915dp-h412dp-land-420dpi") fun apaisada() = shoot("st_land") { ShootView(Desk("ZV-E10", Link.USB, panel(), still(), last = taken(), grid = true), {}, Hands(), Knob.ISO) }
    @Test fun opciones() { speak(Tongue.SPANISH); shoot("st_options_es", at = 2400) { ShootView(Desk("ZV-E10", Link.WIFI, panel(), still(), last = taken()), {}, Hands(), dial = notches(panel(), Rhythm(2, 10, 30), true, true, {}, {}, {}) { _, _ -> }) } }
    private fun dial(name: String, first: String, land: Boolean = false, p: Panel = panel()) = shoot(name, at = 2400) { Box(Modifier.fillMaxSize(), androidx.compose.ui.Alignment.BottomCenter) { Crown(notches(p, Rhythm(), false, true, {}, {}, {}) { _, _ -> }, {}, start = first) } }
    @Test fun dialEnfoque() { speak(Tongue.SPANISH); dial("st_dial_area_es", "AREA") }
    @Test fun dialFormato() = dial("st_dial_format", "FORMAT")
    @Test fun dialCopia() { speak(Tongue.SPANISH); dial("st_dial_copy_es", "copy") }
    @Test @Config(qualifiers = "w915dp-h412dp-land-420dpi") fun dialApaisado() = shoot("st_dial_land", at = 2400) { ShootView(Desk("ZV-E10", Link.USB, panel(), still(), last = taken()), {}, Hands(), Knob.ISO, notches(panel(), Rhythm(), false, true, {}, {}, {}) { _, _ -> }) }
    @Test fun guia() { speak(Tongue.SPANISH); shoot("st_guide_es") { ShootGuide(null, false, true, {}, {}) {} } }

    @Test fun webcam() = shoot("wc_live") { WebcamView(still(), "ZV-E10", android.os.SystemClock.elapsedRealtime() - 83_000, OnAir(listOf("http://192.168.1.34:8088/k3h7pq"), 1), false, false, true, {}, Booth(float = {})) }
    @Test @Config(qualifiers = "w915dp-h412dp-land-420dpi") fun webcamAjustes() { speak(Tongue.SPANISH); shoot("wc_dial_es", at = 2400) { WebcamView(still(), "ZV-E10", null, null, false, true, true, {}, Booth(float = {}, tune = {}), knobs(panel(), Knob.DIALS + Knob.LISTS) { _, _ -> }) } }
    @Test @Config(qualifiers = "w915dp-h412dp-land-420dpi") fun webcamApaisada() = shoot("wc_land") { WebcamView(still(), "ZV-E10", null, null, false, true, true, {}, Booth(float = {})) }
    @Test fun webcamGuia() { speak(Tongue.SPANISH); shoot("wc_guide_es") { WebcamGuide(false, null, {}, {}) {} } }
    @Test fun emitir() { speak(Tongue.SPANISH); shoot("wc_cast_es") { Box(Modifier.background(tones.surface).padding(vertical = 40.dp)) { CastCard(OnAir(listOf("http://192.168.1.34:8088/k3h7pq", "http://10.42.0.1:8088/k3h7pq"), 1), {}) {} } } }

    private fun blue(name: String, camera: SavedBlue? = null, tie: Tie = Tie(), geo: Boolean = false, near: List<Nearby>? = null, dark: Boolean = false, on: Boolean = true) =
        shoot(name, dark) { BlueView(true, true, on, camera, tie, geo, near, null, null, {}, Ties()) }
    @Test fun bluetoothBuscando() = blue("bt_find", near = listOf(Nearby("1", "ZV-E10", Advert(true, true, true, true), -50), Nearby("2", "ILCE-7M4", Advert(false, true, true, true), -70)))
    @Test fun bluetoothLista() { speak(Tongue.SPANISH); blue("bt_ready_es", SavedBlue("1", "ZV-E10"), Tie(true, 68, false, Commander.READY, true, true, android.os.SystemClock.elapsedRealtime() - 3000, 6), true, dark = true) }
    @Test fun bluetoothMando() { speak(Tongue.SPANISH); blue("bt_remote_es", SavedBlue("1", "ZV-E10"), Tie(true, 68, commander = Commander.READY, taken = 3, focused = true)) }
    @Test fun bluetoothRechazo() { speak(Tongue.SPANISH); blue("bt_refused_es", SavedBlue("1", "ZV-E10"), Tie(true, 68, commander = Commander.REFUSED, code = 144)) }
    @Test fun bluetoothDesactivado() { speak(Tongue.SPANISH); blue("bt_off_es", SavedBlue("1", "ZV-E10"), Tie(true, 68, commander = Commander.OFF, wifi = true, location = true), dark = true) }
    @Test fun bluetoothEsperando() { speak(Tongue.SPANISH); blue("bt_wait_es", SavedBlue("1", "ZV-E10"), Tie(refusal = Spanish.locationOff), true) }
}
