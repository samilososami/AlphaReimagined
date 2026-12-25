package app.alphareimagined.ui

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
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.core.Shot

sealed interface Screen {
    data object Home : Screen
    data object Usb : Screen
    data object Wifi : Screen
    data object Scan : Screen
    data object Gallery : Screen
    data class Viewer(val index: Int) : Screen
    data object Transfer : Screen
    data object Settings : Screen
}

class Router {
    private val stack = mutableStateListOf<Screen>(Screen.Home)
    var depth by mutableIntStateOf(1); private set
    val top get() = stack.last()
    fun open(s: Screen) { if (top != s) { stack.add(s); depth = stack.size } }
    fun back() { if (stack.size > 1) { stack.removeAt(stack.lastIndex); depth = stack.size } }
    fun reset(vararg s: Screen) { stack.clear(); stack.add(Screen.Home); stack.addAll(s); depth = stack.size }
}

@Composable
fun Root(hub: Hub, r: Router, nfc: NfcState, askNotify: () -> Unit, openWifi: () -> Unit, openNfc: () -> Unit, show: (String?) -> Unit) {
    val phase by hub.phase.collectAsStateWithLifecycle()
    val gallery = remember { GalleryState() }
    LaunchedEffect(phase) {
        if (phase is Phase.Online && (r.top == Screen.Usb || r.top == Screen.Wifi || r.top == Screen.Scan)) {
            gallery.folder = null; gallery.picked = emptySet()
            r.reset(Screen.Gallery)
        }
    }
    fun download(l: List<Shot>) { askNotify(); hub.transfers.start(l); r.open(Screen.Transfer) }
    BackHandler(r.top != Screen.Home) { r.back() }
    AnimatedContent(
        r.top, Modifier.fillMaxSize().background(tones.bg), label = "nav",
        transitionSpec = {
            val ms = 260
            (fadeIn(tween(ms, 60)) + scaleIn(tween(ms + 60), .96f)) togetherWith (fadeOut(tween(140)) + scaleOut(tween(ms), 1.02f))
        },
    ) { s ->
        when (s) {
            Screen.Home -> HomeScreen(hub, r::open) { show(null) }
            Screen.Usb -> UsbScreen(hub, r::back)
            Screen.Wifi -> WifiScreen(hub, nfc, r::back, { r.open(Screen.Scan) }, openWifi, openNfc)
            Screen.Scan -> ScanScreen(r::back) { code -> r.back(); hub.connectWifi(code) }
            Screen.Gallery -> GalleryScreen(hub, gallery, r::back, { r.open(Screen.Viewer(it)) }, ::download) { r.open(Screen.Transfer) }
            is Screen.Viewer -> ViewerScreen(hub, gallery, s.index, r::back, { download(listOf(it)) }, show)
            Screen.Transfer -> { val leave = { if (r.top == Screen.Transfer) r.back() }; TransferScreen(hub, leave, leave) { show(if (it.size == 1) it.first() else null) } }
            Screen.Settings -> SettingsScreen(hub, r::back)
        }
    }
}
