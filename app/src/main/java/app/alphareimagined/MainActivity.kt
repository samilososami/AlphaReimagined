package app.alphareimagined

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.core.say
import app.alphareimagined.link.CamCode
import app.alphareimagined.ui.AlphaTheme
import app.alphareimagined.ui.LocalHaptics
import app.alphareimagined.ui.LocalSounds
import app.alphareimagined.ui.NfcState
import app.alphareimagined.ui.Root
import app.alphareimagined.ui.Router
import app.alphareimagined.ui.DARKROOM
import app.alphareimagined.link.UsbLink
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.util.Rational
import kotlinx.coroutines.launch
import app.alphareimagined.ui.Screen
import app.alphareimagined.ui.isDark

class MainActivity : ComponentActivity() {
    private val hub by lazy { (application as App).hub }
    private val router = Router()
    private var nfcState by mutableStateOf(NfcState.NONE)
    /** En una ventanita flotante solo cabe la imagen. */
    private var small by mutableStateOf(false)
    private val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        // Con la app ya abierta, el aviso de que se ha actualizado sobra, haya llegado o no.
        Updater.arrived(this)
        getSystemService(android.app.NotificationManager::class.java).cancel(Updater.NOTICE)
        setContent {
            val s by hub.prefs.flow.collectAsStateWithLifecycle()
            val copying by hub.transfers.active.collectAsStateWithLifecycle()
            val dark = isDark(s.theme)
            val room = router.top in DARKROOM
            val over = router.top is Screen.Viewer || router.top == Screen.Scan || router.top == Screen.Lab || router.top == Screen.Edit || router.top == Screen.Twice || room
            // La imagen de la cámara es apaisada: ahí el móvil se puede girar. En el resto, no.
            LaunchedEffect(room) { requestedOrientation = if (room) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT }
            LaunchedEffect(dark, over) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark || over) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(style, style)
            }
            val awake = room || (s.keepScreen && copying && router.top == Screen.Transfer)
            LaunchedEffect(awake) {
                if (awake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            CompositionLocalProvider(LocalHaptics provides s.haptics, LocalSounds provides s.sounds) {
                AlphaTheme(dark) {
                    Root(hub, router, nfcState, ::askNotify, { go(Intent(Settings.Panel.ACTION_WIFI), Intent(Settings.ACTION_WIFI_SETTINGS)) }, { go(Intent(Settings.ACTION_NFC_SETTINGS)) }, small, if (canFloat) ::float else null, ::show)
                }
            }
        }
    }

    private val canFloat by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }

    /** La imagen en una ventanita por encima de otras apps: compartiendo pantalla, se ve en cualquier videollamada. */
    private fun float() {
        hub.scope.launch {
            val f = hub.webcam.feed.value
            val ratio = if (f != null && f.width > 0) Rational(f.width, f.height) else Rational(16, 9)
            runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(ratio).build()) }
        }
    }

    override fun onPictureInPictureModeChanged(on: Boolean, config: Configuration) {
        super.onPictureInPictureModeChanged(on, config)
        small = on
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        hub.usb.scan()
        hub.bond.serve()
        val nfc = NfcAdapter.getDefaultAdapter(this)
        nfcState = when { nfc == null -> NfcState.NONE; nfc.isEnabled -> NfcState.READY; else -> NfcState.OFF }
        // Con la app abierta leemos la etiqueta directamente, sin que Android pregunte con qué abrirla.
        if (nfcState == NfcState.READY) nfc.enableReaderMode(this, ::onTag, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V, null)
    }

    // Con la app abierta se mantiene el enlace Bluetooth, para que se vea arriba y responda al momento.
    override fun onStart() { super.onStart(); hub.bond.near(true) }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) hub.bond.near(false) }

    override fun onPause() {
        super.onPause()
        NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this)
    }

    private fun onTag(tag: Tag) {
        val message = runCatching {
            Ndef.get(tag)?.use { n -> n.cachedNdefMessage ?: run { n.connect(); n.ndefMessage } }
        }.getOrNull()
        runOnUiThread { read(message) ?: Toast.makeText(this, say.nfcWrong, Toast.LENGTH_SHORT).show() }
    }

    private fun read(m: NdefMessage?): Unit? {
        val code = m?.records?.firstOrNull { it.toMimeType() == CamCode.NFC_MIME }?.let { CamCode.fromNfc(it.payload) } ?: return null
        router.reset(Screen.Wifi)
        hub.connectWifi(code)
        return Unit
    }

    @Suppress("DEPRECATION")
    private fun handle(i: Intent?) {
        when (i?.action) {
            NfcAdapter.ACTION_NDEF_DISCOVERED -> read(i.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)?.firstOrNull() as? NdefMessage)
            "android.hardware.usb.action.USB_DEVICE_ATTACHED" -> {
                hub.usb.scan()
                if (hub.usb.flow.value is UsbLink.State.Stream) { if (router.top != Screen.Webcam) router.reset(Screen.Webcam) }
                else if (hub.transfers.flow.value?.active != true && router.top != Screen.Gallery) router.reset(Screen.Usb)
            }
            else -> if (hub.transfers.flow.value?.active == true && router.top != Screen.Transfer) router.reset(Screen.Gallery, Screen.Transfer)
        }
        i?.action = null
    }

    private fun askNotify() {
        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun go(vararg options: Intent) {
        for (i in options) try { startActivity(i); return } catch (_: ActivityNotFoundException) {}
    }

    /** Abre una copia concreta, o la galería si no se dice cuál. */
    private fun show(uri: String?) {
        if (uri != null) {
            val u = Uri.parse(uri)
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(u, contentResolver.getType(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { startActivity(i); return } catch (_: ActivityNotFoundException) {}
        }
        go(Intent(Intent.ACTION_VIEW).setType("vnd.android.cursor.dir/image"), Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
    }
}
