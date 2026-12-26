package app.alphareimagined.ui

import android.Manifest
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.OnAir
import app.alphareimagined.core.Knob
import app.alphareimagined.core.say
import app.alphareimagined.link.UsbLink
import kotlinx.coroutines.delay

/** Lo que se puede hacer con la imagen. */
class Booth(
    val record: () -> Unit = {}, val cast: () -> Unit = {}, val mirror: () -> Unit = {}, val sound: () -> Unit = {}, val float: (() -> Unit)? = null, val fill: () -> Unit = {}, val tune: (() -> Unit)? = null,
)

@Composable
fun WebcamScreen(hub: Hub, small: Boolean, back: () -> Unit, viaWifi: () -> Unit, float: (() -> Unit)?, show: (String) -> Unit) = AlphaTheme(true) {
    val feed by hub.webcam.feed.collectAsStateWithLifecycle()
    val usb by hub.usb.flow.collectAsStateWithLifecycle()
    val trouble by hub.webcam.trouble.collectAsStateWithLifecycle()
    val opening by hub.webcam.opening.collectAsStateWithLifecycle()
    val film by hub.webcam.film.collectAsStateWithLifecycle()
    val air by hub.webcam.air.collectAsStateWithLifecycle()
    val saved by hub.webcam.saved.collectAsStateWithLifecycle()
    val remote by hub.studio.remote.collectAsStateWithLifecycle()
    var mirror by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(false) }
    var sound by remember { mutableStateOf(true) }
    var casting by remember { mutableStateOf(false) }
    var tuning by remember { mutableStateOf(false) }
    BackHandler { if (tuning) tuning = false else back() }
    val panel = remote?.panel?.collectAsState()?.value
    // Para abrir una webcam por USB, Android pide el permiso de cámara además del del propio cable.
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) (hub.usb.flow.value as? UsbLink.State.Stream)?.let { hub.usb.ask(it.device) } }
    LaunchedEffect(usb) { (usb as? UsbLink.State.Stream)?.let { if (it.granted) hub.webcam.start(it) else camera.launch(Manifest.permission.CAMERA) } }
    LifecycleStartEffect(remote) { val r = remote; r?.look(true); onStopOrDispose { r?.look(false) } }
    // Al salir, o si se cierra la ventanita, se deja la cámara tranquila; lo que se estuviera grabando se guarda.
    LifecycleStartEffect(Unit) { (hub.usb.flow.value as? UsbLink.State.Stream)?.takeIf { it.granted }?.let(hub.webcam::start); onStopOrDispose { hub.webcam.stop() } }
    fun roll() = hub.webcam.record(sound) { mirror }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) sound = false; roll() }
    val still = rememberLive(feed?.frames)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (feed == null) WebcamGuide(opening, trouble, back, viaWifi) { hub.webcam.troubleSeen(); (usb as? UsbLink.State.Stream)?.let { if (it.granted) hub.webcam.start(it) else camera.launch(Manifest.permission.CAMERA) } ?: hub.usb.scan() }
        else if (small) LiveImage(still, Modifier.fillMaxSize(), fill = true, flip = mirror)
        else {
            WebcamView(still, feed!!.name, film, air, mirror, fill, sound, back, Booth(
                record = { if (film != null) hub.webcam.stopRecording() else if (sound && !hub.webcam.canHear()) mic.launch(Manifest.permission.RECORD_AUDIO) else roll() },
                cast = { if (air == null) hub.webcam.cast(); casting = true }, mirror = { mirror = !mirror }, sound = { sound = !sound }, float = float, fill = { fill = !fill },
                // Por Wi-Fi la cámara se deja manejar mientras manda la imagen. Por cable, como webcam, no.
                tune = if (panel?.known == true) ({ tuning = !tuning }) else null,
            ), if (tuning && panel != null) knobs(panel, Knob.DIALS + ON_AIR, hub.studio::turn) else null)
            val note = trouble ?: saved?.let { say.recordingSaved }
            if (note != null) Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp, start = 16.dp, end = 16.dp).clip(RoundedCornerShape(16.dp)).background(tones.raised).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                LaunchedEffect(note) { delay(6000); hub.webcam.troubleSeen(); hub.webcam.savedSeen() }
                T(note, Type.small, modifier = Modifier.weight(1f, false).padding(vertical = 13.dp))
                if (trouble == null) saved?.let { u -> Box(Modifier.clip(RoundedCornerShape(12.dp)).press({ show(u) }).padding(horizontal = 14.dp, vertical = 12.dp)) { T(say.open, Type.chip, tones.accentInk) } } else Spacer(Modifier.size(12.dp))
            }
        }
        if (casting) Sheet({ casting = false }) { CastCard(air, { casting = false }) { hub.webcam.stopCast(); casting = false } }
    }
}

@Composable
fun WebcamView(still: State<Still?>, name: String, film: Long?, air: OnAir?, mirror: Boolean, fill: Boolean, sound: Boolean, back: () -> Unit, b: Booth, dial: List<Notch>? = null) {
    var chrome by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    // Los mandos se quitan solos: lo que queda es la imagen limpia, para capturar o compartir pantalla.
    LaunchedEffect(chrome, touched, film, dial != null) { if (chrome && dial == null) { delay(4500); chrome = false } }
    val soft = Color.White.copy(alpha = .75f)
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { chrome = !chrome } }) {
            val wide = maxWidth > maxHeight
            LiveImage(still, Modifier.fillMaxSize().semantics { contentDescription = say.liveView }, fill = fill, flip = mirror)
            if (still.shape() == null) AlphaLoader(Modifier.align(Alignment.Center).size(56.dp))
            // Grabando queda una luz, aunque no haya mandos.
            if (film != null) Clock(film, Modifier.align(Alignment.TopStart).systemBarsPadding().padding(start = 20.dp, top = if (chrome) 64.dp else 14.dp))
            AnimatedVisibility(chrome, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                TopBar(name, back, Modifier.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .65f), Color.Transparent))).statusBarsPadding()) {
                    if (b.tune != null) IconBtn(Icons.Settings, say.shootOptions, { touched++; b.tune() }, tint = if (dial != null) tones.accentInk else Color.White)
                    if (b.float != null) IconBtn(Icons.Minimize, say.floating, b.float)
                    IconBtn(Icons.Focal, say.fillScreen, { touched++; b.fill() }, tint = if (fill) tones.accentInk else Color.White)
                }
            }
            val side: @Composable (Boolean) -> Unit = { even ->
                IconBtn(Icons.Mirror, say.mirror, { touched++; b.mirror() }, tint = if (mirror) tones.accentInk else soft, bg = Color.Black.copy(alpha = .45f))
                IconBtn(Icons.Mic, if (sound) say.soundOn else say.soundOff, { if (film == null) { touched++; b.sound() } }, tint = if (sound) tones.accentInk else soft, bg = Color.Black.copy(alpha = .45f))
                Shoot(film != null) { touched++; b.record() }
                IconBtn(Icons.Broadcast, say.cast, { touched++; b.cast() }, tint = if (air != null) tones.accentInk else soft, bg = Color.Black.copy(alpha = .45f))
                // Abajo, el botón de grabar va en el centro.
                if (even) Spacer(Modifier.size(48.dp))
            }
            AnimatedVisibility(chrome && dial == null, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                if (wide) Column(Modifier.fillMaxHeight().background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .6f)))).systemBarsPadding().padding(horizontal = 18.dp).padding(top = 56.dp, bottom = 10.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) { side(false) }
                else Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .7f)))).systemBarsPadding().padding(horizontal = 14.dp, vertical = 18.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) { side(true) }
            }
            val last = remember { arrayOf(dial) }.apply { if (dial != null) this[0] = dial }
            AnimatedVisibility(dial != null, Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).then(if (wide) Modifier.width(420.dp) else Modifier), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) { last[0]?.let { Crown(it, { b.tune?.invoke() }, whole = wide) } }
        }
    }
}

/** De los de lista, los que se notan en la imagen en directo. */
private val ON_AIR = listOf(Knob.FOCUS, Knob.AREA, Knob.METER, Knob.DRO, Knob.EFFECT, Knob.LIVE_QUALITY)

@Composable
private fun Shoot(on: Boolean, go: () -> Unit) {
    val t = tones
    val k by animateFloatAsState(if (on) 1f else 0f, spring(.75f, 420f), label = "rec")
    Canvas(Modifier.size(78.dp).press(go, depth = .93f).semantics { contentDescription = if (on) say.stopRecording else say.startRecording }) {
        drawCircle(Color.White, size.minDimension / 2 - 2.dp.toPx(), style = Stroke(3.dp.toPx()))
        val r = size.minDimension * (.37f - .15f * k)
        drawRoundRect(t.accent, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), CornerRadius(r * (1 - .68f * k)))
    }
}

@Composable
private fun Clock(since: Long, modifier: Modifier) {
    var s by remember { mutableIntStateOf(0) }
    LaunchedEffect(since) { while (true) { s = ((SystemClock.elapsedRealtime() - since) / 1000).toInt(); delay(250) } }
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = .55f)).padding(horizontal = 11.dp, vertical = 7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp)).background(tones.accent)); T(clock(s), Type.num, Color.White)
    }
}

/** Qué hacer para que la cámara mande imagen: por cable, con mejor calidad, o por Wi-Fi. */
@Composable
fun WebcamGuide(opening: Boolean, trouble: String?, back: () -> Unit, viaWifi: () -> Unit, again: () -> Unit) = Column(Modifier.fillMaxSize().background(tones.bg).systemBarsPadding()) {
    val t = tones
    TopBar(say.webcam, back)
    if (opening) return@Column Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) { AlphaLoader(Modifier.size(84.dp)); T(say.webcamOpening, Type.head, modifier = Modifier.padding(top = 20.dp)) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
        if (trouble != null) Card(null, say.webcamFailed, trouble) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Quiet(say.shareLog, rememberReport(), Modifier.weight(1f)); Primary(say.retry, again, Modifier.weight(1f)) } }
        Card(Icons.Cable, say.webcamCable, say.webcamCableNote, say.menuStreaming)
        Card(Icons.Wifi, say.webcamWifi, say.webcamWifiNote) { Primary(say.connect, viaWifi, Modifier.fillMaxWidth()) }
        T(say.webcamLimit, Type.small, t.soft, Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
    }
}

@Composable
internal fun Card(icon: androidx.compose.ui.graphics.vector.ImageVector?, title: String, note: String?, menu: List<String>? = null, content: (@Composable () -> Unit)? = null) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tones.surface).padding(18.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { if (icon != null) Icon(icon, null, Modifier.padding(end = 14.dp).size(24.dp), tint = tones.soft); T(title, Type.head) }
    if (note != null) T(note, Type.body, tones.soft, Modifier.padding(top = 8.dp))
    if (content != null) { Spacer(Modifier.height(16.dp)); content() }
    if (menu != null) Guide(menu, modifier = Modifier.padding(top = 4.dp))
}

/** Las direcciones para abrir la imagen en otro equipo. */
@Composable
fun CastCard(air: OnAir?, close: () -> Unit, stop: () -> Unit) = Column(Modifier.padding(horizontal = 18.dp)) {
    val t = tones
    val clip = LocalClipboardManager.current
    var copied by remember { mutableStateOf<String?>(null) }
    T(say.cast, Type.title, modifier = Modifier.padding(horizontal = 6.dp))
    T(if (air != null && air.addresses.isEmpty()) say.castNoNetwork else say.castNote, Type.body, t.soft, Modifier.padding(horizontal = 6.dp).padding(top = 8.dp, bottom = 16.dp))
    for (a in air?.addresses.orEmpty()) Row(
        Modifier.padding(bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.raised).press({ clip.setText(AnnotatedString(a)); copied = a }).padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically,
    ) { T(a.removePrefix("http://"), Type.label.copy(fontFeatureSettings = "tnum"), modifier = Modifier.weight(1f)); T(if (copied == a) say.copiedAddress else say.copyAddress, Type.chip, t.accentInk) }
    if (air != null) T(say.viewers(air.viewers), Type.small, t.soft, Modifier.padding(horizontal = 6.dp).padding(bottom = 14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Quiet(say.stopCast, stop, Modifier.weight(1f)); Primary(say.done, close, Modifier.weight(1f)) }
}
