package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.alphareimagined.core.*
import app.alphareimagined.data.SavedCamera
import app.alphareimagined.data.Settings
import app.alphareimagined.link.UsbLink
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.LocalDate
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de las pantallas. Solo se generan con SHOTS=carpeta. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class ShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS")
    private val sample: Bitmap? by lazy { System.getenv("SAMPLE")?.let { BitmapFactory.decodeFile(it) } }

    private fun shoot(name: String, at: Long, dark: Boolean = false, ui: @Composable () -> Unit) {
        assumeTrue(out != null)
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(dark) { Box(Modifier.fillMaxSize().background(tones.bg)) { ui() } } }
        repeat(12) { rule.mainClock.advanceTimeBy(at / 12); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(30) }
        repeat(3) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(40) }
        rule.onRoot().captureRoboImage(File(out!!, "$name.png").path)
    }

    private val item = Shot(1, "DSC04118.JPG", 11_400_000, 6000, 4000, 0, Kind.JPEG)
    private fun tr(i: Int, f: Float, link: Link = Link.USB, state: Transfer.State = Transfer.State.RUNNING) = Transfer(
        List(48) { item }, link, i, List(i) { "" }, 6, bytes = i * item.size, itemBytes = (item.size * f).toLong(), itemTotal = item.size, total = 48 * item.size, speed = if (link == Link.USB) 38.4e6 else 4.1e6, state = state)

    @Test fun usbEspera() = shoot("usb_a", 100) { UsbView(UsbLink.State.Empty, Phase.Offline, {}, {}, {}) }
    @Test fun usbPulso() = shoot("usb_b", 2000, true) { UsbView(UsbLink.State.Empty, Phase.Offline, {}, {}, {}) }
    @Test fun wifiQr() = shoot("wifi_qr", 2500) { WifiView(Phase.Offline, listOf(SavedCamera("DIRECT-AB12:ZV-E10", "", "ZV-E10")), NfcState.READY, {}, {}, {}, {}, {}, {}, {}) }
    @Test fun wifiNfc() = shoot("wifi_nfc", 2300, true) { WifiView(Phase.Offline, emptyList(), NfcState.READY, {}, {}, {}, {}, {}, {}, {}, WifiWay.NFC) }
    @Test fun wifiAjustes() = shoot("wifi_set", 2900) { WifiView(Phase.Offline, emptyList(), NfcState.READY, {}, {}, {}, {}, {}, {}, {}, WifiWay.SETTINGS) }
    @Test fun bajando() = shoot("tr_usb", 3300) { TransferView(tr(17, .62f), sample, {}, {}, {}, {}) }
    @Test fun bajandoWifi() = shoot("tr_wifi", 3000, true) { TransferView(tr(3, .35f, Link.WIFI), sample, {}, {}, {}, {}) }
    @Test fun hecho() = shoot("tr_done", 3000, true) { TransferView(tr(42, 0f, state = Transfer.State.DONE), sample, {}, {}, {}, {}) }
    @Test fun usbDesconocida() = shoot("usb_fail", 900) { UsbView(UsbLink.State.Empty, Phase.Failed(app.alphareimagined.core.Link.USB, "x"), {}, {}, {}) }
    @Test fun ajustes() = shoot("settings", 500) { SettingsView(Settings(), 318, 84_000_000, {}, {}, {}, {}, {}) }
    @Test fun ajustesOscuro() = shoot("settings_d", 500, true) { SettingsView(Settings(), 318, 84_000_000, {}, {}, {}, {}, {}) }

    private fun month(): List<Shot> = (1..23).flatMap { d ->
        List(if (d % 4 == 0) 0 else (d * 7) % 23) { i -> item.copy(handle = d * 100 + i, name = "D$d$i.JPG", takenAt = LocalDate.of(2026, 12, d).atTime(12, i).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    }
    @Test fun calendario() = shoot("dates", 500) { DateSheet(Query(from = LocalDate.of(2026, 12, 9), to = LocalDate.of(2026, 12, 14)), month(), { _, _ -> }, {}) }
    @Test fun filtros() = shoot("filter", 500, true) {
        val m = month(); FilterSheet(Query(sort = Sort.DATE, lenses = setOf("E 11mm F1.8")), m, m.withIndex().associate { (i, s) -> s.key to Meta(lens = if (i % 3 == 0) "E 11mm F1.8" else "E PZ 16-50mm F3.5-5.6 OSS", iso = 100 shl (i % 7)) }, null, true) {}
    }
}
