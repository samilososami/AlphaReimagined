package app.alphareimagined.ui

import androidx.compose.runtime.CompositionLocalProvider
import app.alphareimagined.link.UsbLink
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.ASIDE
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.Purpose
import app.alphareimagined.core.Shot

sealed interface Screen {
    data object Home : Screen
    data object Usb : Screen
    data object Wifi : Screen
    data object Scan : Screen
    data object Gallery : Screen
    data object Calendar : Screen
    data object Albums : Screen
    data class Viewer(val index: Int) : Screen
    data object Transfer : Screen
    data object Settings : Screen
    data object Shoot : Screen
    data object Webcam : Screen
    data object Blue : Screen
    data object Tidy : Screen
    data object Aside : Screen
    data object Edit : Screen
    data object Lab : Screen
    data object Twice : Screen
    data object Looks : Screen
    data object Storage : Screen
}

/** Pantallas que son imagen: fondo negro y giran con el móvil. */
val DARKROOM = setOf(Screen.Shoot, Screen.Webcam)

class Router {
    private val stack = mutableStateListOf<Screen>(Screen.Home)
    var depth by mutableIntStateOf(1); private set
    val top get() = stack.last()
    fun open(s: Screen) { if (top != s) { stack.add(s); depth = stack.size } }
    fun back() { if (stack.size > 1) { stack.removeAt(stack.lastIndex); depth = stack.size } }
    fun reset(vararg s: Screen) { stack.clear(); stack.add(Screen.Home); stack.addAll(s); depth = stack.size }
}

@Composable
fun Root(hub: Hub, r: Router, nfc: NfcState, askNotify: () -> Unit, openWifi: () -> Unit, openNfc: () -> Unit, small: Boolean, float: (() -> Unit)?, show: (String?) -> Unit) {
    val phase by hub.phase.collectAsStateWithLifecycle()
    val gallery = remember { GalleryState() }
    val hero = remember { HeroState(greet = true) }
    val calendar = remember { CalendarState() }
    val prefs by hub.prefs.flow.collectAsStateWithLifecycle()
    // A dónde se va al terminar de conectar para manejarla.
    var goal by remember { mutableStateOf<Screen>(Screen.Shoot) }
    LaunchedEffect(phase) {
        val on = phase as? Phase.Online ?: return@LaunchedEffect
        if (r.top == Screen.Usb || r.top == Screen.Wifi || r.top == Screen.Scan) {
            gallery.folder = null; gallery.picked = emptySet(); calendar.picked = emptySet()
            r.reset(if (on.remote) goal.also { goal = Screen.Shoot } else Screen.Gallery)
        }
    }
    // En «Transmisión USB» la cámara no enseña su tarjeta: lo que manda es vídeo.
    val usb by hub.usb.flow.collectAsStateWithLifecycle()
    LaunchedEffect(usb) { if (usb is UsbLink.State.Stream && r.top == Screen.Usb) r.reset(Screen.Webcam) }
    /** Las fotos de la tarjeta y manejar la cámara son sesiones distintas: al abrir una pantalla se pide la suya. */
    fun open(s: Screen) {
        when (s) { Screen.Usb, Screen.Wifi, Screen.Gallery -> hub.want(Purpose.CARD); Screen.Shoot -> { goal = Screen.Shoot; hub.want(Purpose.REMOTE) }; else -> {} }
        r.open(s)
    }
    fun download(l: List<Shot>) { askNotify(); hub.transfers.start(l); r.open(Screen.Transfer) }
    BackHandler(r.top != Screen.Home) { r.back() }
    var linking by remember { mutableStateOf(false) }
    val tie by hub.bond.tie.collectAsStateWithLifecycle()
    val tied by hub.prefs.flow.collectAsStateWithLifecycle()
    val linked = remember(tie.on, tie.battery, tied.blue) { tied.blue?.takeIf { tie.on }?.let { Linked(it.name, tie.battery) } }
    if (linking) CompositionLocalProvider(LocalLinked provides linked) { ConnectionSheet(hub, { linking = false }, ::open) { by -> gallery.folder = null; gallery.picked = emptySet(); calendar.picked = emptySet(); by?.let(hero::farewell); r.reset() } }
    CompositionLocalProvider(LocalConnection provides { linking = true }, LocalLinked provides linked) { AnimatedContent(
        r.top, Modifier.fillMaxSize().background(tones.bg), label = "nav",
        // Portada y conexiones son un mismo plató: ahí se mueve la cámara, no la pantalla.
        contentKey = { if (it in STAGE) STAGE else it },
        transitionSpec = {
            val ms = 260
            (fadeIn(tween(ms, 60)) + scaleIn(tween(ms + 60), .96f)) togetherWith (fadeOut(tween(140)) + scaleOut(tween(ms), 1.02f))
        },
    ) { s ->
        when (s) {
            Screen.Home, Screen.Usb, Screen.Wifi -> StageScreens(hub, hero, s, r, nfc, ::open, openWifi, openNfc) { r.open(Screen.Albums) }
            Screen.Scan -> ScanScreen(r::back) { code -> r.back(); hub.connectWifi(code) }
            Screen.Gallery -> GalleryScreen(hub, gallery, r::back, { r.open(Screen.Viewer(it)) }, ::download, { r.open(Screen.Transfer) }, { hub.disconnect(); r.reset(); open(Screen.Usb) }) { r.open(Screen.Calendar) }
            Screen.Calendar -> CalendarScreen(hub, calendar, { keepPairs(it, prefs.pair) }, r::back, { days ->
                gallery.query = gallery.query.copy(days = days); gallery.folder = null; calendar.picked = emptySet(); r.back()
            }, ::download) { r.open(Screen.Transfer) }
            Screen.Albums -> AlbumsScreen(hub, r::back, r::open, show)
            Screen.Tidy -> TidyScreen(hub, r::back) { hub.tidier.close(); r.back(); r.open(Screen.Aside) }
            Screen.Aside -> AsideScreen(hub, r::back)
            is Screen.Viewer -> ViewerScreen(hub, gallery, s.index, r::back, { download(listOf(it)) }, { u -> if (u?.startsWith(ASIDE) == true) r.open(Screen.Aside) else show(u) }, { u -> hub.lab.open(android.net.Uri.parse(u)); r.open(Screen.Lab) }) { shot ->
                // En toda la tarjeta, no solo en lo que se estaba viendo.
                gallery.findLike(shot.key); r.back()
            }
            Screen.Transfer -> { val leave = { if (r.top == Screen.Transfer) r.back() }; TransferScreen(hub, leave, leave) { show(if (it.size == 1) it.first() else null) } }
            Screen.Settings -> SettingsScreen(hub, r::back, { r.open(Screen.Tidy) }, r::open) { r.open(Screen.Albums) }
            Screen.Lab -> CompositionLocalProvider(LocalLooks provides remember { hub.looks.packs.flatMap { it.looks } }) { LabScreen(hub, r::back, { r.open(Screen.Looks) }, askNotify) { show(it) } }
            Screen.Edit -> CompositionLocalProvider(LocalLooks provides remember { hub.looks.packs.flatMap { it.looks } }) { EditScreen(hub, r::back, r::open) }
            Screen.Twice -> TwiceScreen(hub, r::back) { show(it) }
            Screen.Looks -> LooksScreen(hub, r::back)
            Screen.Storage -> StorageScreen(hub, r::back, r::open)
            Screen.Shoot -> ShootScreen(hub, r::back, r::open) { show(it) }
            Screen.Webcam -> WebcamScreen(hub, small, r::back, { goal = Screen.Webcam; hub.want(Purpose.REMOTE); r.open(Screen.Wifi) }, float) { show(it) }
            Screen.Blue -> BlueScreen(hub, r::back) { goal = Screen.Shoot; r.open(it) }
        }
    } }
}

private val STAGE = setOf(Screen.Home, Screen.Usb, Screen.Wifi)

@Composable
private fun StageScreens(hub: Hub, hero: HeroState, top: Screen, r: Router, nfc: NfcState, open: (Screen) -> Unit, openWifi: () -> Unit, openNfc: () -> Unit, showAlbum: () -> Unit) {
    val usb by hub.usb.flow.collectAsStateWithLifecycle()
    val phase by hub.phase.collectAsStateWithLifecycle()
    var way by rememberSaveable { mutableStateOf(WifiWay.QR) }
    LaunchedEffect(top) { if (top != Screen.Wifi) way = WifiWay.QR }
    val pose = when (top) { Screen.Usb -> Pose.CABLE; Screen.Wifi -> Pose.WIFI; else -> Pose.HOME }
    StageFrame(hero, pose, usb !is UsbLink.State.Empty, pose != Pose.WIFI || (way == WifiWay.QR && wifiBusy(phase) == null)) {
        AnimatedContent(top, label = "stage", transitionSpec = { fadeIn(tween(320, 260)) togetherWith fadeOut(tween(160)) }) { s ->
            when (s) {
                Screen.Usb -> UsbScreen(hub, hero, r::back)
                Screen.Wifi -> WifiScreen(hub, hero, way, { way = it }, nfc, r::back, { r.open(Screen.Scan) }, openWifi, openNfc)
                else -> HomeScreen(hub, hero, open, showAlbum)
            }
        }
    }
}

/** El plató: fondo, cámara y, por encima, lo que diga cada pantalla. */
@Composable
fun StageFrame(hero: HeroState, pose: Pose, connected: Boolean, visible: Boolean = true, content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().backdrop(.3f).onPlaced { hero.host = it }) {
        Hero(hero, pose, connected, visible)
        content()
    }
