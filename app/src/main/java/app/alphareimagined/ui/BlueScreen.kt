package app.alphareimagined.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Commander
import app.alphareimagined.Hub
import app.alphareimagined.Purpose
import app.alphareimagined.Tie
import app.alphareimagined.core.Focus
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import app.alphareimagined.data.SavedBlue
import app.alphareimagined.link.BlueLink
import app.alphareimagined.link.Nearby
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun BlueScreen(hub: Hub, back: () -> Unit, open: (Screen) -> Unit) {
    val s by hub.prefs.flow.collectAsStateWithLifecycle()
    val tie by hub.bond.tie.collectAsStateWithLifecycle()
    val trouble by hub.bond.trouble.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(hub.bond.link.allowed()) }
    var on by remember { mutableStateOf(hub.bond.link.on) }
    var near by remember { mutableStateOf<List<Nearby>?>(null) }
    var pairing by remember { mutableStateOf<String?>(null) }
    var why by remember { mutableStateOf<String?>(null) }
    var round by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    BackHandler(onBack = back)
    DisposableEffect(Unit) { hub.bond.watch(true); onDispose { hub.bond.watch(false) } }
    LaunchedEffect(Unit) { while (true) { on = hub.bond.link.on; delay(1000) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = hub.bond.link.allowed() }
    val turnOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { on = hub.bond.link.on }
    val locate = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (hub.bond.canLocate()) hub.bond.geotag(true) else why = say.locationNeeded }
    // Se busca solo mientras se está aquí y no hay cámara todavía.
    LaunchedEffect(allowed, on, s.blue == null, pairing == null, round) {
        near = null
        if (allowed && on && s.blue == null && pairing == null) try { hub.bond.search().collect { near = it } } catch (e: IOException) { why = e.explain() } catch (e: SecurityException) { allowed = false }
    }
    var finger by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    fun release() { finger?.complete(Unit); finger = null }
    fun hold(): suspend () -> Unit { release(); val f = CompletableDeferred<Unit>(); finger = f; return { f.await() } }
    var grip by remember { mutableStateOf<Grip?>(null) }
    BlueView(
        hub.bond.link.exists, allowed, on, s.blue, tie, s.geotag, near, pairing, trouble ?: why, back,
        Ties(
            allow = { ask.launch(BlueLink.permissions().toTypedArray()) }, turnOn = { turnOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            pair = { n -> pairing = n.address; scope.launch { hub.bond.pair(n); pairing = null } }, again = { round++ }, seen = { why = null; hub.bond.troubleSeen() },
            geotag = { v -> if (!v) hub.bond.geotag(false) else if (hub.bond.canLocate()) hub.bond.geotag(true) else locate.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
            card = { hub.wake(Purpose.CARD); open(Screen.Wifi) }, steer = { hub.wake(Purpose.REMOTE); open(Screen.Shoot) }, sleep = hub.bond::sleep, forget = hub.bond::forget, renew = hub.bond::forget,
            trigger = Trigger(press = { val g = Grip(); grip = g; hub.bond.shoot(g::full, g::held) }, fire = { grip?.fire() }, lift = { grip?.lift(); grip = null }), roll = hub.bond::roll, zoom = { way -> release(); if (way != 0) hub.bond.zoom(way > 0, hold()) },
        ),
    )
}

class Ties(
    val allow: () -> Unit = {}, val turnOn: () -> Unit = {}, val pair: (Nearby) -> Unit = {}, val again: () -> Unit = {}, val seen: () -> Unit = {}, val geotag: (Boolean) -> Unit = {},
    val card: () -> Unit = {}, val steer: () -> Unit = {}, val sleep: () -> Unit = {}, val forget: () -> Unit = {}, val renew: () -> Unit = {}, val trigger: Trigger = Trigger(), val roll: () -> Unit = {}, val zoom: (Int) -> Unit = {},
)

@Composable
fun BlueView(exists: Boolean, allowed: Boolean, on: Boolean, camera: SavedBlue?, tie: Tie, geotag: Boolean, near: List<Nearby>?, pairing: String?, trouble: String?, back: () -> Unit, d: Ties) {
    val t = tones
    var forgetting by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding()) {
        TopBar("Bluetooth", back)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 30.dp).animateContentSize(), Arrangement.spacedBy(12.dp)) {
            if (trouble != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.raised).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                T(trouble, Type.small, modifier = Modifier.weight(1f).padding(vertical = 12.dp)); IconBtn(Icons.Close, say.close, d.seen)
            }
            when {
                !exists -> Card(Icons.Bluetooth, say.blueNone, say.blueNoneNote)
                !allowed -> Card(Icons.Bluetooth, say.blueAllow, say.blueAllowNote) { Primary(say.permissionAsk, d.allow, Modifier.fillMaxWidth()) }
                !on -> Card(Icons.Bluetooth, say.blueOff, say.blueOffNote) { Primary(say.blueTurnOn, d.turnOn, Modifier.fillMaxWidth()) }
                camera == null -> Finding(near, pairing, d)
                else -> Tied(camera, tie, geotag, d) { forgetting = true }
            }
        }
    }
    if (forgetting && camera != null) Ask(Icons.Bluetooth, say.unpair(camera.name), say.unpairNote, say.remove, { forgetting = false }, d.forget)
}

/** Ondas que salen de la cámara mientras se busca. */
@Composable
private fun Waves(modifier: Modifier) {
    val t = tones
    val p by rememberInfiniteTransition(label = "waves").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "w")
    Box(modifier, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            for (i in 0..2) { val k = (p + i / 3f) % 1f; drawCircle(t.accent.copy(alpha = (1 - k) * .55f), size.minDimension / 2 * (.28f + .72f * k), style = Stroke(1.8.dp.toPx())) }
        }
        Box(Modifier.size(58.dp).clip(RoundedCornerShape(20.dp)).background(t.accent), Alignment.Center) { Icon(Icons.Bluetooth, null, Modifier.size(28.dp), tint = t.onAccent) }
    }
}

@Composable
private fun Finding(near: List<Nearby>?, pairing: String?, d: Ties) {
    val t = tones
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Waves(Modifier.size(190.dp))
        T(if (pairing != null) say.pairing else say.blueSearching, Type.title, modifier = Modifier.padding(top = 14.dp))
        T(if (pairing != null) say.pairingNote else say.blueSearchingNote, Type.body.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), t.soft, Modifier.padding(horizontal = 14.dp).padding(top = 6.dp))
    }
    if (pairing == null) for (n in near.orEmpty()) Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface).press({ d.pair(n) }).padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Lead(Icons.Camera)
        Column(Modifier.weight(1f)) { T(n.name, Type.label); T(if (n.advert.pairing) say.readyToPair else say.notReadyToPair, Type.small, if (n.advert.pairing) t.accentInk else t.soft, Modifier.padding(top = 2.dp)) }
        Icon(Icons.Next, null, Modifier.size(20.dp), tint = t.soft)
    }
    if (pairing == null) Help(say.bluePrepare) {
        MenuPath(say.menuBlueOn); MenuPath(say.menuBlueRemote); MenuPath(say.menuBluePair)
        T(say.blueChoose, Type.small, t.soft)
    }
}

@Composable
private fun Tied(c: SavedBlue, tie: Tie, geotag: Boolean, d: Ties, forget: () -> Unit) {
    val t = tones
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(c.name, Type.title)
            T(if (tie.on) listOfNotNull(say.blueConnected, tie.battery?.let(say::battery)).joinToString(", ") else if (tie.asleep) say.blueAsleep else say.blueWaiting, Type.small, if (tie.on) t.accentInk else t.soft, Modifier.padding(top = 3.dp))
        }
        if (!tie.on && !tie.asleep) AlphaLoader(Modifier.size(30.dp))
    }
    val handset = tie.on && tie.commander == Commander.READY
    if (handset) Handset(tie, d)
    // Lo mejor del Bluetooth: entrar en la cámara sin sacarla de la mochila. Con el mando activado, ella no lo permite.
    if (tie.on && !tie.wifi) Card(Icons.Wifi, say.wakeTitle, say.wakeBlocked)
    else Card(Icons.Wifi, say.wakeTitle, say.wakeNote, say.menuBlueSleep.takeIf { !tie.on }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Quiet(say.wakeShoot, d.steer, Modifier.weight(1f)); Primary(say.wakeCard, d.card, Modifier.weight(1f)) }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface).padding(vertical = 4.dp)) {
        SwitchRow(say.geotag, say.geotagNote, geotag, Icons.Place, d.geotag)
        if (geotag) Sent(tie)
    }
    if (tie.on && !handset) Handset(tie, d)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface).padding(vertical = 4.dp)) {
        Row2(say.sleepCamera, say.sleepCameraNote, if (tie.on) d.sleep else null, Icons.Power, {})
        Row2(say.unpairAction, null, forget, Icons.Close, {})
    }
}

/** Si la ubicación está llegando, desde cuándo y con qué precisión. */
@Composable
private fun Sent(tie: Tie) {
    val t = tones
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { while (true) { now = SystemClock.elapsedRealtime(); delay(1000) } }
    Column(Modifier.padding(start = 58.dp, end = 18.dp, bottom = 14.dp)) {
        when {
            tie.refusal != null -> { T(tie.refusal, Type.small, t.accentInk); Guide(say.menuLocation) }
            tie.sent > 0 -> T(say.locationSent(((now - tie.sent) / 1000).toInt().coerceAtLeast(0), tie.within), Type.small, t.accentInk)
            !tie.on -> T(say.locationLater, Type.small, t.soft)
            !tie.location -> { T(say.locationUnable, Type.small, t.soft); Guide(say.menuLocation) }
            else -> T(say.locating, Type.small, t.soft)
        }
    }
}

/** El mando: el mismo disparador que en la toma remota, sin imagen pero sin Wi-Fi y con mucho menos gasto. */
@Composable
private fun Handset(tie: Tie, d: Ties) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tones.surface).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val t = tones
    val tick = rememberTick()
    var movie by remember { mutableStateOf(false) }
    // Un toque cuando la cámara dice que la foto está hecha: con el móvil en la mano y sin imagen, es lo que lo confirma.
    LaunchedEffect(tie.taken) { if (tie.taken > 0) tick(true) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Shoot, null, Modifier.padding(end = 14.dp).size(24.dp), tint = t.soft); T(say.commander, Type.head, modifier = Modifier.weight(1f))
        if (tie.commander == Commander.CHECKING) AlphaLoader(Modifier.size(24.dp))
    }
    val note = when (tie.commander) { Commander.READY -> say.commanderNote; Commander.CHECKING -> say.commanderChecking; Commander.OFF -> say.commanderOff; Commander.REFUSED -> say.commanderRefused(tie.code) }
    T(note, Type.body, t.soft, Modifier.fillMaxWidth().padding(top = 8.dp))
    when (tie.commander) {
        Commander.CHECKING -> {}
        Commander.READY -> {
            Box(Modifier.padding(top = 14.dp).clip(RoundedCornerShape(18.dp)).background(t.bg)) { Segments(listOf(Triple(false, say.photoMode, Icons.Image), Triple(true, say.videoMode, Icons.Film)), movie, { movie = it }) }
            var half by remember { mutableStateOf(false) }
            Release(
                movie, tie.rolling, true, Modifier.padding(top = 14.dp), width = 190.dp, stages = !movie, focus = if (tie.focused) Focus.LOCKED else Focus.NONE, half = { half = it },
                trigger = if (movie) Trigger(fire = d.roll) else d.trigger, pull = d.zoom,
            )
            // Sin imagen, esto es lo que dice si ha enfocado.
            val words = when { movie -> null; half && tie.focused -> say.focusedSlide; half -> say.focusing; tie.taken > 0 -> say.shotsDone(tie.taken); else -> say.holdToFocus }
            T(words.orEmpty(), Type.num, if (half && tie.focused) t.accentInk else t.soft, Modifier.padding(top = 10.dp))
        }
        Commander.OFF -> Guide(say.menuBlueRemote, modifier = Modifier.padding(top = 4.dp))
        Commander.REFUSED -> {
            Guide(say.menuBlueRemote, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { Quiet(say.shareLog, rememberReport(), Modifier.weight(1f)); Primary(say.pairAgain, d.renew, Modifier.weight(1f)) }
        }
    }
}
