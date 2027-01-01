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
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIStatusBarStyleDarkContent
import platform.UIKit.UIStatusBarStyleLightContent
import platform.UIKit.UIViewController
import platform.UIKit.setStatusBarStyle

/** Lo primero que llama Swift. [brain] es quien ejecuta los modelos, si los hay. */
fun start(brain: ai.onnxruntime.Brain?) { ai.onnxruntime.Brains.one = brain; me = App(); me.onCreate()
    (platform.Foundation.NSProcessInfo.processInfo.environment["ALPHA_CAMERA"] as? String)?.let { app.alphareimagined.link.WifiLink.test = it }
}

private val router = Router()

/** Lo mismo que MainActivity en Android: el tema, la barra de arriba y la pantalla despierta. */
fun screen(): UIViewController = ComposeUIViewController {
    val hub = me.hub
    val s by hub.prefs.flow.collectAsStateWithLifecycle()
    val copying by hub.transfers.active.collectAsStateWithLifecycle()
    val dark = isDark(s.theme)
    val room = router.top in DARKROOM
    val over = router.top is Screen.Viewer || router.top == Screen.Scan || router.top == Screen.Lab || router.top == Screen.Edit || router.top == Screen.Twice || room
    LaunchedEffect(dark, over) { @Suppress("DEPRECATION") UIApplication.sharedApplication.setStatusBarStyle(if (dark || over) UIStatusBarStyleLightContent else UIStatusBarStyleDarkContent) }
    val awake = room || copying
    LaunchedEffect(awake) { UIApplication.sharedApplication.idleTimerDisabled = awake }
    CompositionLocalProvider(LocalHaptics provides s.haptics, LocalSounds provides s.sounds) {
        AlphaTheme(dark) {
            Root(hub, router, NfcState.NONE, {}, { browse(UIApplicationOpenSettingsURLString) }, {}, false, null) { u -> launch(android.content.Intent(android.content.Intent.ACTION_VIEW, u?.let(android.net.Uri::parse))) }
        }
    }
}
