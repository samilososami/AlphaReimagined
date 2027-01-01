package app.alphareimagined.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import app.alphareimagined.core.say
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.collapse
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Here
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.core.Link
import app.alphareimagined.data.SavedCamera
import app.alphareimagined.link.CamCode
import app.alphareimagined.link.UsbLink

@Composable
fun TopBar(title: String?, onBack: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icons.Back, say.back, onBack)
        if (title != null) T(title, Type.head, modifier = Modifier.padding(start = 4.dp))
        Spacer(Modifier.weight(1f))
        end()
    }
}

/** Contenido que ocupa la pantalla entera y, si no cabe, se desplaza: lo primero arriba, las acciones abajo. */
@Composable
private fun Filled(modifier: Modifier, content: @Composable () -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight), Arrangement.SpaceBetween) { content() }
}

/** Ruta de menús tal y como se lee en la pantalla de la cámara. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuPath(steps: List<String>) {
    val t = tones
    FlowRow(verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { i, s ->
            val last = i == steps.lastIndex
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(if (last) t.ink else t.raised).padding(horizontal = 10.dp, vertical = 6.dp)) {
                T(s, Type.chip, if (last) t.bg else t.ink)
            }
            if (!last) Icon(Icons.Next, null, Modifier.padding(horizontal = 2.dp).size(16.dp), tint = t.soft)
        }
    }
}

/** Los pasos en el menú de la cámara, plegados en una línea que se abre al tocarla: quien ya se los sabe no los ve. */
@Composable
fun Guide(vararg paths: List<String>, modifier: Modifier = Modifier) {
    val t = tones
    var open by rememberSaveable(paths.first().joinToString()) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "guide")
    Column(modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).press({ open = !open }, depth = .98f).heightIn(min = 44.dp).semantics { if (open) collapse { open = false; true } else expand { open = true; true } },
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) { T(say.inCameraMenu, Type.chip, t.soft); Icon(Icons.Down, null, Modifier.size(16.dp).rotate(turn), tint = t.soft) }
        if (open) Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(12.dp)) { for (p in paths) MenuPath(p) }
    }
}

@Composable
internal fun Help(question: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(question) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tones.surface).animateContentSize()) {
        Row(Modifier.fillMaxWidth().press({ open = !open }, depth = 1f).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            T(question, Type.label, modifier = Modifier.weight(1f))
            Icon(Icons.Down, null, Modifier.size(20.dp).rotate(if (open) 180f else 0f), tint = tones.soft)
        }
        if (open) Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp), Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
fun UsbScreen(hub: Hub, hero: HeroState, back: () -> Unit) {
    val usb by hub.usb.flow.collectAsStateWithLifecycle()
    val phase by hub.phase.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { hub.clearFailure(); hub.usb.scan() }
    LaunchedEffect(usb) {
        when (val s = usb) {
            is UsbLink.State.Ready -> if (phase !is Phase.Online && phase !is Phase.Connecting) hub.connectUsb(s.device)
            is UsbLink.State.NeedsPermission -> if (!s.denied) hub.usb.ask(s.device)
            else -> {}
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { hub.useFolder(it.data?.data) }
    UsbView(usb, phase, hero, back, { hub.usb.ask(it.device) }, { pick.launch(it.intent) }, hub::retry, rememberReport())
}

@Composable
fun UsbView(
    usb: UsbLink.State, phase: Phase, hero: HeroState, back: () -> Unit, ask: (UsbLink.State.NeedsPermission) -> Unit,
    pick: (Phase.Grant) -> Unit, retry: () -> Unit, report: () -> Unit = {},
) {
    val t = tones
    val failed = (phase as? Phase.Failed)?.takeIf { it.link == Link.USB }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(null, back)
        Filled(Modifier.weight(1f)) {
            Column {
                Spacer(Modifier.fillMaxWidth().aspectRatio(1 / 1.06f).heroTab(hero))
                Column(Modifier.padding(horizontal = 22.dp).padding(top = 10.dp)) {
                AnimatedContent(listOf(usb, failed?.why, phase), contentKey = { l -> l[0]!!::class to (l[2]!!::class to (l[2] as? Phase.Connecting)?.what) },
                    transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "usb") { (s, why, p) ->
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when {
                            p is Phase.Grant -> {
                                T(say.grantTitle, Type.title); T(if (p.wrong) say.grantWrong else say.grantNote, color = t.soft)
                                Primary(say.grantAsk, { pick(p) }, Modifier.fillMaxWidth())
                            }
                            why != null && s is UsbLink.State.Ready -> {
                                T(say.cardFailed, Type.title); T(why as String, color = t.soft)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Quiet(say.shareLog, report, Modifier.weight(1f)); Primary(say.retry, retry, Modifier.weight(1f))
                                }
                            }
                            s is UsbLink.State.Ready || p is Phase.Connecting -> {
                                T((p as? Phase.Connecting)?.what ?: say.cardOpening, Type.title); T((p as? Phase.Connecting)?.note ?: say.cardOpeningNote, color = t.soft)
                            }
                            s is UsbLink.State.NeedsPermission -> {
                                T(say.permissionTitle, Type.title); T(say.permissionNote, color = t.soft)
                                Primary(say.permissionAsk, { ask(s) }, Modifier.fillMaxWidth())
                            }
                            s is UsbLink.State.Useless -> {
                                T(say.uselessTitle, Type.title); T(say.uselessNote, color = t.soft)
                                Guide(say.menuUsb, say.menuRemoteOff)
                            }
                            else -> { T(say.usbTitle, Type.title); T(say.usbNote, color = t.soft); Guide(say.menuUsb) }
                        }
                    }
                }
                }
            }
            Column(Modifier.padding(16.dp).padding(top = 6.dp)) {
                if (usb !is UsbLink.State.Ready || failed != null) Help(say.usbHelp) {
                    T(say.usbHelpCable, Type.small, t.soft)
                    T(say.usbHelpModes, Type.small, t.soft)
                    MenuPath(say.menuPhoneOff); MenuPath(say.menuRemoteOff)
                    if (Here.DISK) {
                        T(say.usbHelpLun, Type.small, t.soft)
                        MenuPath(say.menuLun)
                        T(say.usbHelpOtg, Type.small, t.soft)
                    }
                }
            }
        }
    }
}

@Composable
fun WifiScreen(hub: Hub, hero: HeroState, way: WifiWay, setWay: (WifiWay) -> Unit, nfc: NfcState, back: () -> Unit, scan: () -> Unit, openWifi: () -> Unit, openNfc: () -> Unit) {
    val s by hub.prefs.flow.collectAsStateWithLifecycle()
    val phase by hub.phase.collectAsStateWithLifecycle()
    var here by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Si te unes a la red de la cámara desde los ajustes del móvil, entramos sin preguntar.
        var first = true
        hub.wifi.watch().collect { r ->
            val p = hub.phase.value
            here = r != null
            // Si ya lo estabas al abrir, lo decides tú, salvo que hayas pedido conexión automática.
            val fresh = !first || s.autoConnect
            first = false
            if (r != null && fresh && p !is Phase.Online && p !is Phase.Connecting && p !is Phase.Failed) hub.connectWifi(null)
        }
    }
    LaunchedEffect(Unit) {
        hub.clearFailure()
        val last = s.cameras.firstOrNull()
        if (s.autoConnect && last != null && hub.wifi.wifiOn && hub.phase.value is Phase.Offline && hub.wifi.current() == null)
            hub.connectWifi(CamCode(last.ssid, last.password, last.model))
    }
    WifiView(phase, s.cameras, hero, way, setWay, nfc, { if (phase is Phase.Connecting) hub.cancelConnecting() else back() }, scan, openWifi, openNfc,
        { hub.connectWifi(it) }, hub::cancelConnecting, hub::retry, report = rememberReport(), here = if (here) ({ hub.connectWifi(null) }) else null)
}

enum class NfcState { NONE, OFF, READY }

/** Qué se está haciendo por Wi-Fi, o null si todavía hay que elegir cómo entrar. */
fun wifiBusy(p: Phase): String? = when (p) {
    is Phase.Connecting -> p.what.takeIf { p.link == Link.WIFI }
    // Ya dentro seguimos en esta vista hasta que entra la galería, para que no asome otra vez el código QR.
    is Phase.Online -> say.connected.takeIf { p.link == Link.WIFI }
    else -> null
}

@Composable
fun WifiView(
    phase: Phase, cameras: List<SavedCamera>, hero: HeroState, way: WifiWay, setWay: (WifiWay) -> Unit, nfc: NfcState, back: () -> Unit, scan: () -> Unit,
    openWifi: () -> Unit, openNfc: () -> Unit, connect: (CamCode) -> Unit, cancel: () -> Unit, retry: () -> Unit, report: () -> Unit = {}, here: (() -> Unit)? = null,
) {
    val t = tones
    var typing by rememberSaveable { mutableStateOf(false) }
    val busy = wifiBusy(phase)
    val failed = (phase as? Phase.Failed)?.takeIf { it.link == Link.WIFI }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        TopBar(null, back)
        if (busy != null) {
            Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
                CableStage(connected = true, link = false)
                T(busy, Type.title.copy(textAlign = TextAlign.Center), modifier = Modifier.padding(horizontal = 22.dp).padding(top = 18.dp))
                T(say.acceptPrompt, Type.body.copy(textAlign = TextAlign.Center), t.soft, Modifier.padding(horizontal = 22.dp).padding(top = 8.dp))
            }
            Quiet(say.cancel, cancel, Modifier.fillMaxWidth().padding(16.dp))
            return
        }
        Filled(Modifier.weight(1f)) {
            Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).heroTab(hero)) {
                AnimatedContent(way, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "way") { if (it != WifiWay.QR) WifiStage(it) else Spacer(Modifier.fillMaxSize()) }
            }
            Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp), Arrangement.spacedBy(16.dp)) {
                Segments(listOfNotNull(Triple(WifiWay.QR, say.wayQr, Icons.Qr), if (Here.NFC) Triple(WifiWay.NFC, "NFC", Icons.Nfc) else null, Triple(WifiWay.SETTINGS, say.waySettings, Icons.Wifi)), way, setWay)
                if (failed != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.raised).padding(18.dp), Arrangement.spacedBy(12.dp)) {
                    T(say.wifiFailed, Type.label)
                    T(failed.why, Type.small, t.soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Quiet(say.shareLog, report, Modifier.weight(1f)); Primary(say.retry, retry, Modifier.weight(1f))
                    }
                }
                AnimatedContent(way, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "words") { w ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp)) {
                        T(when (w) { WifiWay.QR -> say.qrTitle; WifiWay.NFC -> say.nfcTitle; WifiWay.SETTINGS -> say.manualTitle }, Type.title)
                        T(when (w) { WifiWay.QR -> say.qrShort; WifiWay.NFC -> say.nfcShort; WifiWay.SETTINGS -> say.manualShort }, color = t.soft)
                    }
                }
            }
            }
            Column(Modifier.padding(16.dp).padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
                when (way) {
                    WifiWay.QR -> Primary(say.scan, scan, Modifier.fillMaxWidth(), Icons.Qr)
                    WifiWay.NFC -> when (nfc) {
                        NfcState.READY -> Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(18.dp)).background(t.surface).padding(horizontal = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                            AlphaLoader(Modifier.size(30.dp)); T(say.nfcWaiting, Type.label)
                        }
                        NfcState.OFF -> Primary(say.nfcEnable, openNfc, Modifier.fillMaxWidth(), Icons.Nfc)
                        NfcState.NONE -> T(say.nfcMissing, color = t.soft, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                    WifiWay.SETTINGS -> {
                        Primary(say.openWifi, openWifi, Modifier.fillMaxWidth(), Icons.Wifi)
                        if (!typing) Quiet(say.typeIt, { typing = true }, Modifier.fillMaxWidth())
                        AnimatedVisibility(typing) { Manual(connect) }
                    }
                }
                if (cameras.isNotEmpty() || here != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface)) {
                    if (here != null) Row2(say.hereTitle, null, here, Icons.Wifi)
                    for (c in cameras.take(3)) Row2(c.model, c.ssid, { connect(CamCode(c.ssid, c.password, c.model)) }, Icons.Camera)
                }
                // Los menús de la cámara, para quien los necesite.
                when (way) {
                    WifiWay.QR -> Help(say.howQr) { Steps(say.qrNote to say.menuPhoneOn, say.qrThen to say.menuConnection) }
                    WifiWay.NFC -> Help(say.howNfc) { T(say.nfcNote, Type.small, t.soft); T(say.nfcNone, Type.small, t.soft) }
                    WifiWay.SETTINGS -> Help(say.howQr) { Steps(say.qrNote to say.menuPhoneOn, say.qrThen to say.menuConnection); T(say.manualNote, Type.small, t.soft) }
                }
            }
        }
    }
}

/** Pasos numerados, cada uno con su ruta de menús. */
@Composable
private fun Steps(vararg steps: Pair<String, List<String>>) = Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
    val t = tones
    for ((i, s) in steps.withIndex()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(9.dp)).background(t.accent), Alignment.Center) { T("${i + 1}", Type.num, t.onAccent) }
        Column(Modifier.weight(1f).padding(top = 3.dp), Arrangement.spacedBy(9.dp)) { T(s.first, Type.small); MenuPath(s.second) }
    }
}

@Composable
private fun Manual(connect: (CamCode) -> Unit) {
    var ssid by rememberSaveable { mutableStateOf("DIRECT-") }
    var pass by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(say.network, ssid) { ssid = it }
        Field(say.password, pass) { pass = it }
        Primary(say.connect, { connect(CamCode(ssid.trim(), pass.trim(), ssid.substringAfter(':', "").ifEmpty { null })) }, Modifier.fillMaxWidth(), enabled = ssid.length > 7 && pass.length >= 8)
    }
}

@Composable
private fun Field(name: String, value: String, onChange: (String) -> Unit) {
    val t = tones
    BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = name }, singleLine = true, textStyle = Type.label.copy(color = t.ink), cursorBrush = SolidColor(t.accent)) { inner ->
        Row(Modifier.clip(RoundedCornerShape(16.dp)).background(t.raised).heightIn(min = 54.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            T(name, Type.small, t.soft, Modifier.width(88.dp))
            Box(Modifier.weight(1f)) { inner() }
        }
    }
}
