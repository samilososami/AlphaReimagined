package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.alphareimagined.core.*
import app.alphareimagined.data.SavedCamera
import app.alphareimagined.data.Settings
import app.alphareimagined.data.Squeeze
import app.alphareimagined.link.UsbLink
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.LocalDate
import org.junit.Assume.assumeTrue
import org.junit.Before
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

    /** Una pantalla de conexión con la cámara ya colocada en su sitio. */
    private fun stage(name: String, at: Long, pose: Pose, dark: Boolean = false, connected: Boolean = false, visible: Boolean = true, ui: @Composable (HeroState) -> Unit) {
        val hero = HeroState(pose)
        shoot(name, at, dark) { StageFrame(hero, pose, connected, visible) { ui(hero) } }
    }
    private fun usb(name: String, at: Long, s: UsbLink.State = UsbLink.State.Empty, p: Phase = Phase.Offline, dark: Boolean = false, connected: Boolean = false) =
        stage(name, at, Pose.CABLE, dark, connected) { UsbView(s, p, it, {}, {}, {}, {}) }
    private fun wifi(name: String, at: Long, way: WifiWay = WifiWay.QR, p: Phase = Phase.Offline, dark: Boolean = false, cameras: List<SavedCamera> = emptyList()) =
        stage(name, at, Pose.WIFI, dark, visible = way == WifiWay.QR && wifiBusy(p) == null) { WifiView(p, cameras, it, way, {}, NfcState.READY, {}, {}, {}, {}, {}, {}, {}) }

    @Before fun ingles() = speak(Tongue.ENGLISH)

    @Test fun inicioClaro() = stage("home", 600, Pose.HOME) { HomeView(null, 318, it, {}, {}) }
    @Test fun inicioOscuro() { speak(Tongue.SPANISH); stage("home_es_d", 600, Pose.HOME, true) { HomeView(Phase.Online(Link.USB, "ZV-E10"), 0, it, {}, {}) } }
    @Test fun usbEspera() = usb("usb_a", 100)
    @Test fun usbPulso() { speak(Tongue.SPANISH); usb("usb_b_es_d", 1500, dark = true) }
    @Test fun usbPermisoDeCarpeta() = usb("usb_grant", 1800, p = Phase.Grant(android.content.Intent()), connected = true)
    @Test fun wifiQr() = wifi("wifi_qr", 2500, cameras = listOf(SavedCamera("DIRECT-AB12:ZV-E10", "", "ZV-E10")))
    @Test fun wifiQrEspanol() { speak(Tongue.SPANISH); wifi("wifi_qr_es_d", 2500, dark = true) }
    @Test fun wifiFallo() = wifi("wifi_fail", 1500, p = Phase.Failed(Link.WIFI, English.noStoreWifi))
    @Test fun wifiEntrando() = wifi("wifi_busy", 1500, p = Phase.Connecting(Link.WIFI, English.joining("DIRECT-AB12:ZV-E10")))
    @Test fun wifiNfc() = wifi("wifi_nfc", 2300, WifiWay.NFC, dark = true)
    @Test fun wifiAjustes() = wifi("wifi_set", 2900, WifiWay.SETTINGS)
    @Test fun bajando() = shoot("tr_usb", 3300) { TransferView(tr(17, .62f), sample, {}, {}, {}, {}) }
    @Test fun bajandoWifi() = shoot("tr_wifi", 3000, true) { TransferView(tr(3, .35f, Link.WIFI), sample, {}, {}, {}, {}) }
    @Test fun hecho() = shoot("tr_done", 3000, true) { TransferView(tr(42, 0f, state = Transfer.State.DONE), sample, {}, {}, {}, {}) }
    @Test fun ajustes() = shoot("settings", 500) { SettingsView(Settings(), 318, 84_000_000, {}, {}, {}, {}, {}) }
    @Test fun actualizar() {
        speak(Tongue.SPANISH); val e = app.alphareimagined.core.Edition("1.10", "", 85_300_000, null)
        shoot("update_es", 500, true) { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(14.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            for (u in listOf(null, Updating.Checking, Updating.Latest, Updating.Fresh(e), Updating.Loading(e, 36_000_000), Updating.Installing(e), Updating.Ready(e), Updating.Failed(say.updateOffline)))
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).background(tones.surface)) { UpdateRow(u, false, {}) {} }
        } }
    }
    @Test fun ajustesEspanol() { speak(Tongue.SPANISH); shoot("settings_es_d", 500, true) { SettingsView(Settings(language = Tongue.SPANISH), 318, 84_000_000, {}, {}, {}, {}, {}) } }

    private fun month(): List<Shot> = (1..23).flatMap { d ->
        List(if (d % 4 == 0) 0 else (d * 7) % 23) { i -> item.copy(handle = d * 100 + i, name = "D$d$i.JPG", takenAt = LocalDate.of(2026, 12, d).atTime(12, i).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    }
    @Test fun filtros() = shoot("filter", 500, true) {
        val m = month(); FilterSheet(Query(sort = Sort.DATE, lenses = setOf("E 11mm F1.8")), m, m.withIndex().associate { (i, s) -> s.key to Meta(lens = if (i % 3 == 0) "E 11mm F1.8" else "E PZ 16-50mm F3.5-5.6 OSS", iso = 100 shl (i % 7)) }, null, true) {}
    }

    // Dos años de disparos con sus rachas, sus viajes y sus meses flojos.
    private val today = LocalDate.now()
    private val per: Map<LocalDate, Tally> = java.util.Random(7).let { r ->
        (0..640).mapNotNull { k ->
            val d = today.minusDays(k.toLong()); val trip = k / 23 % 5 == 1
            if (r.nextInt(100) > (if (trip) 82 else if (d.dayOfWeek.value > 5) 55 else 22)) return@mapNotNull null
            val n = 1 + (r.nextInt(if (trip) 150 else 40) * r.nextDouble()).toInt()
            val saved = when { k < 9 -> 0; k % 11 == 3 -> n / 3; k > 60 || k % 3 != 0 -> n; else -> 0 }
            d to Tally(n, saved, (n - saved) * 11_400_000L)
        }.toMap()
    }
    private val taken: List<Shot> = java.util.Random(3).let { r -> per.entries.sortedByDescending { it.key }.flatMap { (d, n) ->
        List(n.total) { i -> Shot(d.dayOfYear * 7 + i, "D$d$i.JPG", 11_400_000, 6000, 4000, d.atTime(((17.5 + r.nextGaussian() * 3.6).toInt() + 24) % 24, i % 60).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), Kind.JPEG) }
    } }
    private val pictures by lazy { System.getenv("CARD")?.let { c -> File(c).listFiles()!!.filter { it.extension == "JPG" }.sorted().take(30).map { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 8 }).asImageBitmap() } }.orEmpty() }
    private val shelves = Shelves(listOf(Album(1, "Lisboa"), Album(2, "Street"), Album(3, "Studio")), emptyMap(), per.keys.sortedDescending().slice(2..6).associateWith { 1L })
    private fun calendar(name: String, view: CalView, dark: Boolean = false, picked: Int = 0) = shoot(name, 700, dark) {
        CalendarView(taken, per, shelves, CalendarState(view).apply { this.picked = per.keys.sortedDescending().slice(1..picked).toSet() }, Phase.Online(Link.USB, "ZV-E10"), true, { s, m -> pictures.getOrNull(s.handle % 30)?.let { androidx.compose.foundation.Image(it, null, m, contentScale = androidx.compose.ui.layout.ContentScale.Crop) } }, {}, {}, {}, {})
    }
    @Test fun calDias() = calendar("cal_days", CalView.DAYS)
    @Test fun calDiasElegidos() { speak(Tongue.SPANISH); calendar("cal_pick_es_d", CalView.DAYS, true, 6) }
    @Test fun calMeses() = calendar("cal_months", CalView.MONTHS)
    @Test fun calMesesOscuro() = calendar("cal_months_d", CalView.MONTHS, true)
    @Test fun calAnos() = calendar("cal_years", CalView.YEARS)
    @Test fun calActividad() = calendar("cal_act", CalView.ACTIVITY)
    @Test fun calActividadOscuro() { speak(Tongue.SPANISH); calendar("cal_act_es_d", CalView.ACTIVITY, true) }
    @Composable private fun picture(s: Shot, m: Modifier) { pictures.getOrNull(s.handle % 30)?.let { androidx.compose.foundation.Image(it, null, m, contentScale = androidx.compose.ui.layout.ContentScale.Crop) } }
    private fun activity(name: String, dark: Boolean, byMonth: Boolean) { org.robolectric.RuntimeEnvironment.setQualifiers("+h1240dp"); shoot(name, 900, dark) { Activity(taken, per, { s, m -> picture(s, m) }, {}, byMonth) } }
    @Test fun actividadEntera() = activity("act_all", false, true)
    @Test fun actividadEnteraOscura() { speak(Tongue.SPANISH); activity("act_all_es_d", true, false) }
    // Con la letra grande de los ajustes de accesibilidad.
    private fun big() = org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
    @Test fun grandeCalendario() { big(); speak(Tongue.SPANISH); calendar("big_cal", CalView.DAYS, false, 3) }
    @Test fun grandeMeses() { big(); calendar("big_months", CalView.MONTHS) }
    @Test fun grandeInicio() { big(); stage("big_home", 600, Pose.HOME) { HomeView(null, 318, it, {}, {}) } }
    @Test fun grandeActividad() { big(); speak(Tongue.SPANISH); calendar("big_act", CalView.ACTIVITY) }
    @Test fun agrupar() = shoot("group", 500) { GroupSheet(Group.ALBUM) {} }
    private fun card(name: String, p: Phase, busy: Boolean = false, dark: Boolean = false) = shoot(name, 500, dark) { androidx.compose.foundation.layout.Column(Modifier.padding(vertical = 40.dp)) { ConnectionCard(p, 620, busy, {}, {}, {}) } }
    @Test fun conexionWifi() = card("link_wifi", Phase.Online(Link.WIFI, "ZV-E10"))
    @Test fun conexionUsb() { speak(Tongue.SPANISH); card("link_usb_es_d", Phase.Online(Link.USB, "ZV-E10"), true, true) }
    @Test fun conexionPerdida() = card("link_lost", Phase.Lost(Link.WIFI, "ZV-E10"), dark = true)
    @Test fun conexionNinguna() = card("link_none", Phase.Offline)
    @Test fun inicioBluetooth() { speak(Tongue.SPANISH); stage("home_blue_es", 600, Pose.HOME) { androidx.compose.runtime.CompositionLocalProvider(LocalLinked provides Linked("ZV-E10", 68)) { HomeView(null, 318, it, {}, {}) } } }
    @Test fun fichaBluetooth() { speak(Tongue.SPANISH); shoot("link_blue_es", 500, false) { androidx.compose.runtime.CompositionLocalProvider(LocalLinked provides Linked("ZV-E10", 68)) { androidx.compose.foundation.layout.Column(Modifier.background(tones.surface).padding(vertical = 40.dp)) { ConnectionCard(Phase.Offline, 0, false, {}, {}, {}) } } } }
    @Test fun inicioConectada() = stage("home_live", 600, Pose.HOME) { HomeView(Phase.Online(Link.WIFI, "ZV-E10"), 318, it, {}, {}) }
    @Test fun wifiYaEnSuRed() = stage("wifi_here", 2500, Pose.WIFI) { WifiView(Phase.Offline, listOf(SavedCamera("DIRECT-AB12:ZV-E10", "", "ZV-E10")), it, WifiWay.QR, {}, NfcState.NONE, {}, {}, {}, {}, {}, {}, {}, here = {}) }

    /** La descarga con varias fotos: cómo entra cada copia en el montón. */
    private fun landing(name: String, link: Link) {
        assumeTrue(System.getenv("SHOTS") != null)
        val n = androidx.compose.runtime.mutableIntStateOf(0); rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(link == Link.WIFI) { TransferView(tr(17 + n.intValue, .3f + .2f * n.intValue, link), pictures.getOrNull(n.intValue * 3)?.let { it.asAndroidBitmap() }, {}, {}, {}, {}) } }
        rule.mainClock.advanceTimeBy(1500); Thread.sleep(300)
        for (k in 1..2) { n.intValue = k; rule.mainClock.advanceTimeBy(900) }
        n.intValue = 3
        for (k in 0..3) { rule.mainClock.advanceTimeBy(if (k == 0) 64 else 110); Thread.sleep(120); rule.onRoot().captureRoboImage("${System.getenv("SHOTS")}/${name}_$k.png") }
    }
    @Test fun montonCable() = landing("land_usb", Link.USB)
    @Test fun montonWifi() = landing("land_wifi", Link.WIFI)
    // Ajustes: compresión con una foto de verdad, avisos y créditos.
    private fun squeeze(q: Int, name: String, dark: Boolean) {
        assumeTrue(System.getenv("CARD") != null)
        val f = File(System.getenv("CARD")!!, "../cardreal/DSC00003.JPG"); val app = org.robolectric.RuntimeEnvironment.getApplication()
        val s = Squeeze.sample(app, android.net.Uri.fromFile(f).toString())
        shoot(name, 900, dark) { androidx.compose.foundation.layout.Column(Modifier.padding(vertical = 40.dp, horizontal = 14.dp)) { Box(Modifier.background(tones.surface)) { Compression(q, s) {} }; Credits() } }
    }
    @Test fun ajustesEnteros() { org.robolectric.RuntimeEnvironment.setQualifiers("+h2050dp"); shoot("settings_all", 900, true) { SettingsView(Settings(cameras = listOf(SavedCamera("DIRECT-ujE1:ZV-E10", "", "ZV-E10"))), 318, 84_000_000, {}, {}, {}, {}, {}) } }
    @Test fun compresionOriginal() = squeeze(100, "cmp_orig", false)
    @Test fun compresionAlta() { speak(Tongue.SPANISH); squeeze(70, "cmp_70_es_d", true) }
    @Test fun avisoCamara() = shoot("ask_cam", 300, true) { Box(Modifier.padding(28.dp)) { AskCard(Icons.Camera, say.removeCamera("ZV-E10"), say.removeCameraNote, say.remove, {}, {}) } }
    @Test fun cargando() = shoot("reading", 900) { androidx.compose.foundation.layout.Column(Modifier.padding(20.dp)) { for (n in listOf(0, 56, 290, 640)) ReadingBar(Count(n, 650), Modifier.padding(vertical = 14.dp)) } }

    // El escáner, sobre una foto de la trasera de la cámara.
    private fun scan(name: String, state: app.alphareimagined.core.Aim.State, hit: app.alphareimagined.link.CamCode? = null, k: Float = 1f, at: Long = 1400) = shoot(name, at, true) {
        val sight = androidx.compose.runtime.remember { Sight().apply { ready = true; darkest = -4f; brightest = 2f; ev = -1f; this.state = state } }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
            // Dónde cae el código dibujado abajo.
            val q = listOf(.335f to .345f, .60f to .372f, .592f to .488f, .332f to .47f).map { (x, y) -> androidx.compose.ui.geometry.Offset(w * (.5f + (x - .5f) * k), h * (.41f + (y - .41f) * k)) }
            if (state != app.alphareimagined.core.Aim.State.SEARCH) sight.quad = q
            ScanView(sight, hit, false, {}, null) { androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { drawRect(androidx.compose.ui.graphics.Color(0xFF30343A)); drawPath(rounded(q.map { it }, 6f), androidx.compose.ui.graphics.Color(0xFFE9E9E9)) } }
        }
    }
    @Test fun escanerBuscando() = scan("scan_a", app.alphareimagined.core.Aim.State.SEARCH)
    @Test fun escanerLocalizado() = scan("scan_b", app.alphareimagined.core.Aim.State.SEEN)
    @Test fun escanerLeido() { speak(Tongue.SPANISH); scan("scan_c", app.alphareimagined.core.Aim.State.READ, app.alphareimagined.link.CamCode("DIRECT-ujE1:ZV-E10", "x", "ZV-E10"), 1.5f) }

    /** Una animación en bucle, en ocho momentos. */
    private fun reel(name: String, ms: Int, ui: @Composable () -> Unit) {
        assumeTrue(System.getenv("SHOTS") != null)
        rule.mainClock.autoAdvance = false
        rule.setContent { AlphaTheme(true) { Box(Modifier.fillMaxSize().background(tones.bg)) { ui() } } }
        fun run(n: Int) = repeat(n / 16) { rule.mainClock.advanceTimeBy(16); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(4) }
        run(200)
        for (i in 0..7) { rule.onRoot().captureRoboImage("${System.getenv("SHOTS")}/${name}_$i.png"); run(ms / 8) }
    }
    @Test fun tiraNfc() = reel("an_nfc", 4400) { WifiStage(WifiWay.NFC) }
    @Test fun tiraAMano() = reel("an_man", 4400) { WifiStage(WifiWay.SETTINGS) }
    @Test fun tiraQr() { val hero = HeroState(Pose.WIFI); reel("an_qr", 4400) { StageFrame(hero, Pose.WIFI, false) { androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 60.dp).heroTab(hero)) } } }
    /** Las tres se cuentan una vez: pasado el final, la imagen ya no cambia. Al volver a la pestaña empiezan de nuevo. */
    @Test fun seCuentanUnaSolaVez() {
        rule.mainClock.autoAdvance = false
        val way = androidx.compose.runtime.mutableStateOf(WifiWay.NFC); val hero = HeroState(Pose.WIFI)
        rule.setContent { AlphaTheme(true) { StageFrame(hero, Pose.WIFI, false, way.value == WifiWay.QR) { WifiView(Phase.Offline, emptyList(), hero, way.value, {}, NfcState.READY, {}, {}, {}, {}, {}, {}, {}) } } }
        fun run(ms: Int) = repeat(ms / 16) { rule.mainClock.advanceTimeBy(16); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        fun see(): Int {
            val v = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
            val b = android.graphics.Bitmap.createBitmap(v.width, v.height / 2, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
            return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.contentHashCode()
        }
        for (w in listOf(WifiWay.NFC, WifiWay.SETTINGS, WifiWay.QR, WifiWay.NFC)) {
            way.value = w; run(1600); val middle = see()
            run(3600); val end = see(); org.junit.Assert.assertNotEquals("$w", middle, end)
            for (k in 0..3) { run(1500); org.junit.Assert.assertEquals("$w", end, see()) }
        }
    }
    @Test fun albumElegir() = shoot("album_pick", 500) { androidx.compose.foundation.layout.Column { AlbumChoice(shelves, setOf(shelves.albums[0]), true) { _, _ -> } } }
    @Test fun albumEditar() = shoot("album_edit", 500, true) { androidx.compose.foundation.layout.Column { AlbumEditor(shelves.albums[0], shelves, {}) {} } }
    @Test fun albumes() = shoot("albums", 500) { AlbumsView(listOf(Stack(null, List(214) { "" }), Stack(shelves.albums[0], List(87) { "" }), Stack(shelves.albums[1], List(31) { "" }), Stack(shelves.albums[2], emptyList())), shelves, {}, {}, {}) {} }
}
