package app.alphareimagined.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.core.Link
import app.alphareimagined.data.SavedCamera
import app.alphareimagined.link.CamCode
import app.alphareimagined.link.UsbLink

@Composable
fun TopBar(title: String?, onBack: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icons.Back, "Atrás", onBack)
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
fun MenuPath(vararg steps: String) {
    val t = tones
    FlowRow(verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { i, s ->
            val last = i == steps.lastIndex
            Box(Modifier.clip(RoundedCornerShape(9.dp)).background(if (last) t.ink else t.raised).padding(horizontal = 10.dp, vertical = 6.dp)) {
                T(s, Type.chip, if (last) t.bg else t.ink)
            }
            if (!last) Icon(Icons.Next, null, Modifier.padding(horizontal = 2.dp).size(16.dp), tint = t.soft)
        }
    }
}

@Composable
private fun Help(question: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(question) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.surface).animateContentSize()) {
        Row(Modifier.fillMaxWidth().press({ open = !open }, depth = 1f).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            T(question, Type.label, modifier = Modifier.weight(1f))
            Icon(Icons.Down, null, Modifier.size(20.dp).rotate(if (open) 180f else 0f), tint = tones.soft)
        }
        if (open) Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp), Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
fun UsbScreen(hub: Hub, back: () -> Unit) {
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
    UsbView(usb, phase, back, { hub.usb.ask(it.device) }, hub::retry, rememberReport())
}

@Composable
fun UsbView(usb: UsbLink.State, phase: Phase, back: () -> Unit, ask: (UsbLink.State.NeedsPermission) -> Unit, retry: () -> Unit, report: () -> Unit = {}) {
    val t = tones
    val failed = (phase as? Phase.Failed)?.takeIf { it.link == Link.USB }
    Column(Modifier.fillMaxSize().backdrop(.28f).statusBarsPadding().navigationBarsPadding()) {
        TopBar(null, back)
        Filled(Modifier.weight(1f)) {
            Column {
                CableStage(connected = usb !is UsbLink.State.Empty)
                Column(Modifier.padding(horizontal = 22.dp).padding(top = 10.dp)) {
                AnimatedContent(Triple(usb, failed?.why, phase is Phase.Connecting), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "usb") { (s, why, busy) ->
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when {
                            why != null && s is UsbLink.State.Ready -> {
                                T("No se ha podido abrir", Type.title); T(why, color = t.soft)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Quiet("Enviar registro", report, Modifier.weight(1f)); Primary("Reintentar", retry, Modifier.weight(1f))
                                }
                            }
                            s is UsbLink.State.Ready || busy -> { T("Abriendo la tarjeta", Type.title); T("Un segundo, estoy leyendo lo que hay dentro.", color = t.soft) }
                            s is UsbLink.State.NeedsPermission -> {
                                T("Falta tu permiso", Type.title); T("Android pregunta antes de dejar que una app abra la cámara.", color = t.soft)
                                Primary("Dar permiso", { ask(s) }, Modifier.fillMaxWidth())
                            }
                            s is UsbLink.State.Useless -> {
                                T("La veo, pero no comparte la tarjeta", Type.title); T("Está en modo webcam o de control. Cambia estos dos ajustes y vuelve a enchufar el cable.", color = t.soft)
                                MenuPath("MENU", "Ajustes", "Conexión USB", "Almac.masivo")
                                MenuPath("MENU", "Red", "Función PC remoto", "PC remoto", "Desactivar")
                            }
                            else -> {
                                T("Une la cámara y el móvil", Type.title)
                                T("Con las dos cosas encendidas. En la cámara, Conexión USB en Automático o en Almac.masivo. En cuanto la vea, entro solo.", color = t.soft)
                                MenuPath("MENU", "Ajustes", "Conexión USB", "Almac.masivo")
                            }
                        }
                    }
                }
                }
            }
            Column(Modifier.padding(16.dp).padding(top = 6.dp)) {
                if (usb !is UsbLink.State.Ready) Help("No la detecta") {
                    T("Usa un cable de datos: los que solo cargan no sirven. Si tu cámara lleva micro USB, necesitas un adaptador OTG.", Type.small, t.soft)
                    T("Si el móvil saca un aviso de unidad USB, ciérralo: la app lee la tarjeta por su cuenta.", Type.small, t.soft)
                    T("Con estas dos funciones encendidas, la cámara no comparte la tarjeta. Apágalas:", Type.small, t.soft)
                    MenuPath("MENU", "Red", "Conex. smartphone", "Desactivar")
                    MenuPath("MENU", "Red", "Función PC remoto", "PC remoto", "Desactivar")
                    T("Hay móviles que cortan la corriente al puerto. Busca «OTG» en sus ajustes y actívalo.", Type.small, t.soft)
                }
            }
        }
    }
}

@Composable
fun WifiScreen(hub: Hub, nfc: NfcState, back: () -> Unit, scan: () -> Unit, openWifi: () -> Unit, openNfc: () -> Unit) {
    val s by hub.prefs.flow.collectAsStateWithLifecycle()
    val phase by hub.phase.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        // Si ya estás en la red de la cámara (o te unes desde ajustes), entramos sin preguntar.
        hub.wifi.watch().collect { r ->
            val p = hub.phase.value
            if (r != null && p !is Phase.Online && p !is Phase.Connecting && p !is Phase.Failed) hub.connectWifi(null)
        }
    }
    LaunchedEffect(Unit) {
        hub.clearFailure()
        val last = s.cameras.firstOrNull()
        if (s.autoConnect && last != null && hub.wifi.wifiOn && hub.phase.value is Phase.Offline && hub.wifi.current() == null)
            hub.connectWifi(CamCode(last.ssid, last.password, last.model))
    }
    WifiView(phase, s.cameras, nfc, { if (phase is Phase.Connecting) hub.cancelConnecting() else back() }, scan, openWifi, openNfc,
        { hub.connectWifi(it) }, hub::cancelConnecting, hub::retry, report = rememberReport())
}

enum class NfcState { NONE, OFF, READY }

@Composable
fun WifiView(
    phase: Phase, cameras: List<SavedCamera>, nfc: NfcState, back: () -> Unit, scan: () -> Unit, openWifi: () -> Unit, openNfc: () -> Unit,
    connect: (CamCode) -> Unit, cancel: () -> Unit, retry: () -> Unit, start: WifiWay = WifiWay.QR, report: () -> Unit = {},
) {
    val t = tones
    var way by rememberSaveable { mutableStateOf(start) }
    var typing by rememberSaveable { mutableStateOf(false) }
    // Ya dentro seguimos en esta vista hasta que entra la galería, para que no asome otra vez el código QR.
    val busy = when (phase) {
        is Phase.Connecting -> phase.what.takeIf { phase.link == Link.WIFI }
        is Phase.Online -> "Conectada".takeIf { phase.link == Link.WIFI }
        else -> null
    }
    val failed = (phase as? Phase.Failed)?.takeIf { it.link == Link.WIFI }
    Column(Modifier.fillMaxSize().backdrop(.28f).statusBarsPadding().navigationBarsPadding().imePadding()) {
        TopBar(null, back)
        if (busy != null) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 22.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                CableStage(connected = true, link = false)
                Spacer(Modifier.size(18.dp))
                T(busy, Type.title)
                T("Si Android te pregunta, acepta la conexión.", color = t.soft, modifier = Modifier.padding(top = 8.dp))
            }
            Quiet("Cancelar", cancel, Modifier.fillMaxWidth().padding(16.dp))
            return
        }
        Filled(Modifier.weight(1f)) {
            Column {
            AnimatedContent(way, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "way") { WifiStage(it) }
            Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp), Arrangement.spacedBy(16.dp)) {
                Segments(listOf(Triple(WifiWay.QR, "Código QR", Icons.Qr), Triple(WifiWay.NFC, "NFC", Icons.Nfc), Triple(WifiWay.SETTINGS, "Ajustes", Icons.Wifi)), way, { way = it })
                if (failed != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(t.raised).padding(18.dp), Arrangement.spacedBy(12.dp)) {
                    T("No he podido entrar", Type.label)
                    T(failed.why, Type.small, t.soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Quiet("Enviar registro", report, Modifier.weight(1f)); Primary("Reintentar", retry, Modifier.weight(1f))
                    }
                }
                Column(Modifier.padding(horizontal = 6.dp), Arrangement.spacedBy(12.dp)) {
                    when (way) {
                        WifiWay.QR -> {
                            T("Escanea el código de la cámara", Type.title)
                            T("Sale en su pantalla con este menú. Antes activa Conex. smartphone, justo encima.", color = t.soft)
                            MenuPath("MENU", "Red", "Conex. smartphone", "Conexión")
                        }
                        WifiWay.NFC -> {
                            T("Acerca el móvil a la N", Type.title)
                            T("Junta la parte trasera del móvil con la N grabada en la empuñadura o el lateral de la cámara, con una foto abierta en ella.", color = t.soft)
                            T("Si tu cámara no tiene esa N (la ZV-E10, por ejemplo), usa el código QR.", Type.small, t.soft)
                        }
                        WifiWay.SETTINGS -> {
                            T("Únete a su red a mano", Type.title)
                            T("Con el código QR en la cámara, pulsa su papelera y verás la red, que empieza por DIRECT, y la clave. Al volver, entro solo.", color = t.soft)
                        }
                    }
                }
            }
            }
            Column(Modifier.padding(16.dp).padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                when (way) {
                    WifiWay.QR -> Primary("Escanear código", scan, Modifier.fillMaxWidth(), Icons.Qr)
                    WifiWay.NFC -> when (nfc) {
                        NfcState.READY -> Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(18.dp)).background(t.surface).padding(horizontal = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                            AlphaLoader(Modifier.size(30.dp)); T("Esperando a que las juntes", Type.label)
                        }
                        NfcState.OFF -> Primary("Activar NFC", openNfc, Modifier.fillMaxWidth(), Icons.Nfc)
                        NfcState.NONE -> T("Este móvil no tiene NFC.", color = t.soft, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                    WifiWay.SETTINGS -> Primary("Abrir ajustes de Wi-Fi", openWifi, Modifier.fillMaxWidth(), Icons.Wifi)
                }
                if (cameras.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(t.surface)) {
                    for (c in cameras.take(3)) Row2(c.model, c.ssid, { connect(CamCode(c.ssid, c.password, c.model)) })
                }
                if (way != WifiWay.NFC) {
                    if (!typing) Quiet("Escribir la red y la clave", { typing = true }, Modifier.fillMaxWidth())
                    AnimatedVisibility(typing) { Manual(connect) }
                }
            }
        }
    }
}

@Composable
private fun Manual(connect: (CamCode) -> Unit) {
    var ssid by rememberSaveable { mutableStateOf("DIRECT-") }
    var pass by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field("Red", ssid) { ssid = it }
        Field("Clave", pass) { pass = it }
        Primary("Conectar", { connect(CamCode(ssid.trim(), pass.trim(), ssid.substringAfter(':', "").ifEmpty { null })) }, Modifier.fillMaxWidth(), enabled = ssid.length > 7 && pass.length >= 8)
    }
}

@Composable
private fun Field(name: String, value: String, onChange: (String) -> Unit) {
    val t = tones
    BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = name }, singleLine = true, textStyle = Type.label.copy(color = t.ink), cursorBrush = SolidColor(t.accent)) { inner ->
        Row(Modifier.clip(RoundedCornerShape(16.dp)).background(t.raised).heightIn(min = 54.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            T(name, Type.small, t.soft, Modifier.width(62.dp))
            Box(Modifier.weight(1f)) { inner() }
        }
    }
}
