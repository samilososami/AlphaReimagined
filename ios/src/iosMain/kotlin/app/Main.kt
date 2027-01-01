package app.alphareimagined

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.ui.AlphaTheme
import app.alphareimagined.ui.DARKROOM
import app.alphareimagined.ui.LocalHaptics
import app.alphareimagined.ui.LocalSounds
import app.alphareimagined.ui.NfcState
import app.alphareimagined.ui.Root
import app.alphareimagined.ui.Router
import app.alphareimagined.ui.Screen
import app.alphareimagined.ui.isDark
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIStatusBarStyleDarkContent
import platform.UIKit.UIStatusBarStyleLightContent
import platform.UIKit.UIViewController
import platform.UIKit.setNeedsUpdateOfSupportedInterfaceOrientations
import platform.UIKit.setStatusBarStyle

/** Lo primero que llama Swift. [brain] es quien ejecuta los modelos, si los hay. */
fun start(brain: ai.onnxruntime.Brain?) { ai.onnxruntime.Brains.one = brain; me = App(); me.onCreate()
    me.hub.scope.launch { combine(me.hub.transfers.active, me.hub.lab.state, me.hub.twofold.state) { a, _, _ -> a || me.hub.lab.busy || me.hub.twofold.busy }.distinctUntilChanged().collect(::hold) }
    (platform.Foundation.NSProcessInfo.processInfo.environment["ALPHA_CAMERA"] as? String)?.let { app.alphareimagined.link.WifiLink.test = it }
}

/** Al salir de la app con algo a medias, iOS da un rato para terminarlo. Lo que no dé tiempo sigue al volver. */
private var held = UIBackgroundTaskInvalid
private fun hold(on: Boolean) {
    fun drop() { if (held != UIBackgroundTaskInvalid) { UIApplication.sharedApplication.endBackgroundTask(held); held = UIBackgroundTaskInvalid } }
    if (on) held = UIApplication.sharedApplication.beginBackgroundTaskWithName("alpha") { drop() } else drop()
}

private val router = Router()

/** Con la imagen de la cámara delante, el iPhone se puede girar. En el resto, no. */
var turns = false; private set

/** Lo mismo que MainActivity en Android: el tema, la barra de arriba y la pantalla despierta. */
fun screen(): UIViewController = ComposeUIViewController {
    val hub = me.hub
    val s by hub.prefs.flow.collectAsStateWithLifecycle()
    val copying by hub.transfers.active.collectAsStateWithLifecycle()
    val dark = isDark(s.theme)
    val room = router.top in DARKROOM
    val over = router.top is Screen.Viewer || router.top == Screen.Scan || router.top == Screen.Lab || router.top == Screen.Edit || router.top == Screen.Twice || room
    LaunchedEffect(dark, over) { @Suppress("DEPRECATION") UIApplication.sharedApplication.setStatusBarStyle(if (dark || over) UIStatusBarStyleLightContent else UIStatusBarStyleDarkContent) }
    LaunchedEffect(room) { turns = room; front()?.setNeedsUpdateOfSupportedInterfaceOrientations() }
    val awake = room || copying
    LaunchedEffect(awake) { UIApplication.sharedApplication.idleTimerDisabled = awake }
    CompositionLocalProvider(LocalHaptics provides s.haptics, LocalSounds provides s.sounds) {
        AlphaTheme(dark) {
            Root(hub, router, NfcState.NONE, {}, { browse(UIApplicationOpenSettingsURLString) }, {}, false, null) { u -> launch(android.content.Intent(android.content.Intent.ACTION_VIEW, u?.let(android.net.Uri::parse))) }
        }
    }
}
