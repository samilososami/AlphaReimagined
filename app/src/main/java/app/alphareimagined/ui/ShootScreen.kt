package app.alphareimagined.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.Pace
import app.alphareimagined.Phase
import app.alphareimagined.Purpose
import app.alphareimagined.Rhythm
import app.alphareimagined.Taken
import app.alphareimagined.core.Focus
import app.alphareimagined.core.Knob
import app.alphareimagined.core.Link
import app.alphareimagined.core.Panel
import app.alphareimagined.core.Value
import app.alphareimagined.core.say
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/** Lo que hay sobre la mesa mientras se maneja la cámara. */
class Desk(
    val model: String, val link: Link, val panel: Panel, val still: State<Still?>, val rolling: Boolean = false,
    val last: Taken? = null, val pace: Pace? = null, val rhythm: Rhythm = Rhythm(), val grid: Boolean = false, val copy: Boolean = true,
)

/** Lo que se le puede pedir. */
class Hands(
    val down: () -> Unit = {}, val up: () -> Unit = {}, val zoom: (Int) -> Unit = {}, val turn: (Knob, Long) -> Unit = { _, _ -> },
    val aim: (Offset) -> Unit = {}, val options: () -> Unit = {}, val last: () -> Unit = {}, val webcam: () -> Unit = {},
)

@Composable
fun ShootScreen(hub: Hub, back: () -> Unit, open: (Screen) -> Unit, show: (String) -> Unit) = AlphaTheme(true) {
    val remote by hub.studio.remote.collectAsStateWithLifecycle()
    val phase by hub.phase.collectAsStateWithLifecycle()
    val s by hub.prefs.flow.collectAsStateWithLifecycle()
    val last by hub.studio.last.collectAsStateWithLifecycle()
    val pace by hub.studio.pace.collectAsStateWithLifecycle()
    val notice by hub.studio.notice.collectAsStateWithLifecycle()
    var rhythm by remember { mutableStateOf(Rhythm()) }
    var options by remember { mutableStateOf(false) }
    val blue = s.blue != null
    val leave = { if (hub.phase.value.let { it is Phase.Offline || it is Phase.Failed }) { hub.clearFailure(); hub.want(Purpose.CARD) }; back() }
    BackHandler(onBack = leave)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val r = remote
        if (r == null) {
            val p = phase
            if (p is Phase.Connecting || p is Phase.Lost || (p is Phase.Online && p.remote)) Waiting(phase, leave, hub::retry)
            else ShootGuide((p as? Phase.Failed)?.why, hub.transfers.active.collectAsState().value, blue, leave, { hub.want(Purpose.REMOTE); open(Screen.Wifi) }) { hub.wake(Purpose.REMOTE) }
        } else {
            LifecycleStartEffect(r) { r.look(true); onStopOrDispose { r.look(false) } }
            val panel by r.panel.collectAsState()
            val still = rememberLive(r.live)
            var finger by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
            fun release() { finger?.complete(Unit); finger = null }
            val desk = Desk(r.model, r.link, panel, still, r.recording, last, pace, rhythm, s.grid, s.remoteCopy)
            ShootView(desk, leave, Hands(
                down = {
                    when {
                        pace != null -> hub.studio.stopPace()
                        panel.movie -> hub.studio.record(!r.recording)
                        !rhythm.plain -> hub.studio.start(rhythm)
                        else -> { val f = CompletableDeferred<Unit>(); finger = f; hub.studio.shoot { f.await() } }
                    }
                },
                up = ::release,
                zoom = { way -> release(); if (way != 0) { val f = CompletableDeferred<Unit>(); finger = f; hub.studio.ask { it.zoom(way > 0) { f.await() }; true } } },
                turn = hub.studio::turn,
                aim = { p -> hub.studio.ask(say.aimRefused) { it.aim(p.x, p.y) } },
                options = { options = true }, last = { last?.uri?.let(show) }, webcam = { open(Screen.Webcam) },
            ))
            if (options) Sheet({ options = false }) {
                Options(panel, rhythm, s.grid, s.remoteCopy, { rhythm = it }, { v -> hub.prefs.update { it.copy(grid = v) } }, { v -> hub.prefs.update { it.copy(remoteCopy = v) } }, hub.studio::turn)
            }
            if (phase is Phase.Lost || phase is Phase.Connecting) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .72f))) { Waiting(phase, leave, hub::retry) }
        }
        notice?.let { n ->
            LaunchedEffect(n) { delay(4000); hub.studio.noticeSeen() }
            Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 62.dp, start = 20.dp, end = 20.dp).clip(RoundedCornerShape(16.dp)).background(tones.raised).padding(horizontal = 16.dp, vertical = 12.dp)) { T(n, Type.small) }
        }
    }
}

/** Cómo conectar la cámara para manejarla. */
@Composable
fun ShootGuide(why: String?, busy: Boolean, blue: Boolean, back: () -> Unit, wifi: () -> Unit, wake: () -> Unit) = Column(Modifier.fillMaxSize().background(tones.bg).systemBarsPadding()) {
    TopBar(say.shoot, back)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
        if (why != null) Card(null, say.remoteFailed, why) { Quiet(say.shareLog, rememberReport(), Modifier.fillMaxWidth()) }
        if (busy) Card(Icons.Download, say.finishFirst, say.finishFirstNote)
        else {
            if (blue) Card(Icons.Bluetooth, say.shootBlue, say.shootBlueNote) { Primary(say.wakeAndConnect, wake, Modifier.fillMaxWidth()) }
            Card(Icons.Wifi, say.shootWifi, say.shootWifiNote) { if (blue) Quiet(say.connect, wifi, Modifier.fillMaxWidth()) else Primary(say.connect, wifi, Modifier.fillMaxWidth()) }
            Card(Icons.Cable, say.shootCable, say.shootCableNote) { MenuPath(say.menuRemoteOn) }
        }
    }
}

/** Entrando, o con la conexión perdida. */
@Composable
internal fun Waiting(phase: Phase, back: () -> Unit, retry: () -> Unit) = Column(Modifier.fillMaxSize().systemBarsPadding()) {
    val t = tones
    TopBar(null, back)
    Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        val center = Type.body.copy(textAlign = TextAlign.Center)
        val why = (phase as? Phase.Failed)?.why
        if (phase is Phase.Lost || why != null) {
            T(if (why != null) say.remoteFailed else say.connectionLost, Type.head.copy(textAlign = TextAlign.Center))
            if (why != null) T(why, center, t.soft, Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Quiet(say.shareLog, rememberReport()); Primary(say.reconnect, retry) }
        } else {
            AlphaLoader(Modifier.size(84.dp)); Spacer(Modifier.height(20.dp))
            T((phase as? Phase.Connecting)?.what ?: say.remoteOpening, Type.head.copy(textAlign = TextAlign.Center))
        }
    }
}

@Composable
fun ShootView(d: Desk, back: () -> Unit, h: Hands, start: Knob? = null) {
    val p = d.panel
    val free = remember(p) { Knob.DIALS.filter { k -> p[k]?.let { it.shown && Value.valid(k, it.now) } == true } }
    var knob by rememberSaveable { mutableStateOf(start ?: Knob.SHUTTER) }
    val on = if (knob in free) knob else free.firstOrNull { p[it]?.free == true } ?: free.firstOrNull()
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
                Finder(d, h, Modifier.weight(1f).fillMaxHeight(), back, tall = false)
                Column(Modifier.width(340.dp).fillMaxHeight().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.SpaceBetween) {
                    Readout(p, free, on) { knob = it }
                    Turner(p, on, h.turn)
                    Deck(d, h, 132)
                }
            } else Column(Modifier.fillMaxSize()) {
                Status(d, back, h.options)
                Finder(d, h, Modifier.fillMaxWidth().weight(1f), null, tall = true)
                Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 10.dp), Arrangement.spacedBy(12.dp)) {
                    Readout(p, free, on) { knob = it }
                    Turner(p, on, h.turn)
                    Deck(d, h, 156)
                }
            }
        }
    }
}

@Composable
private fun Status(d: Desk, back: () -> Unit, options: () -> Unit) {
    val soft = Color.White.copy(alpha = .66f)
    TopBar(null, back, Modifier) {
        Row(Modifier.padding(end = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Facts(d, soft)
            IconBtn(Icons.Settings, say.shootOptions, options)
        }
    }
}

/** Modelo, batería y sitio en la tarjeta: lo que se mira de reojo. */
@Composable
private fun Facts(d: Desk, soft: Color) = Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
    d.panel.shotsLeft?.let { T(say.shotsLeft(it), Type.num, soft) }
    d.panel.battery?.let { b -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Cell(b); T("$b %", Type.num, soft) } }
    Icon(iconOf(d.link), say.linkState(d.link), Modifier.size(19.dp), tint = soft)
}

@Composable
internal fun Cell(percent: Int) {
    val t = tones
    Canvas(Modifier.size(22.dp, 12.dp).semantics { contentDescription = say.battery(percent) }) {
        val w = size.width - 3.dp.toPx(); val r = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
        val c = Color.White.copy(alpha = .7f); val e = 1.3.dp.toPx()
        drawRoundRect(c, Offset(e / 2, e / 2), Size(w - e, size.height - e), r, style = androidx.compose.ui.graphics.drawscope.Stroke(e))
        drawRoundRect(c, Offset(w + 1.dp.toPx(), size.height * .32f), Size(2.dp.toPx(), size.height * .36f), androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()))
        val m = 3.dp.toPx()
        drawRoundRect(if (percent <= 15) t.accent else Color.White, Offset(m, m), Size((w - 2 * m) * percent / 100f, size.height - 2 * m), androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()))
    }
}

/** La imagen en directo, y encima lo que hace falta ver al disparar: enfoque, tiempo y cuenta atrás. */
@Composable
private fun Finder(d: Desk, h: Hands, modifier: Modifier, back: (() -> Unit)?, tall: Boolean) {
    val t = tones
    var mark by remember { mutableStateOf<Offset?>(null) }
    val pop = remember { Animatable(0f) }
    val aim by rememberUpdatedState(h.aim)
    val still = d.still
    LaunchedEffect(mark) { if (mark != null) { pop.snapTo(1f); pop.animateTo(0f, spring(.55f, 380f)); delay(2600); mark = null } }
    Box(modifier, Alignment.Center) {
        LiveImage(still, Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures { p -> spot(p, Size(size.width.toFloat(), size.height.toFloat()), still.value?.ratio ?: return@detectTapGestures)?.let { mark = it; aim(it) } }
        }.semantics { contentDescription = say.liveView }, grid = d.grid)
        if (still.value == null) Column(horizontalAlignment = Alignment.CenterHorizontally) { AlphaLoader(Modifier.size(56.dp)); T(say.waitingPicture, Type.small, Color.White.copy(alpha = .66f), Modifier.padding(top = 14.dp)) }
        // El recuadro: donde se ha tocado o, si no, en el centro mientras enfoca.
        val spot = mark ?: Offset(.5f, .5f).takeIf { d.panel.focus != Focus.NONE }
        val seen by animateFloatAsState(if (spot != null) 1f else 0f, tween(180), label = "focus")
        val keep = remember { mutableStateOf(Offset(.5f, .5f)) }.apply { if (spot != null) value = spot }
        val tint = when (d.panel.focus) { Focus.LOCKED -> t.accent; Focus.FAILED -> Color.White.copy(alpha = .45f); else -> Color.White }
        if (seen > 0f) Canvas(Modifier.fillMaxSize()) {
            val ratio = still.value?.ratio ?: 1.5f
            val w = minOf(size.width, size.height * ratio); val hh = w / ratio
            val c = Offset((size.width - w) / 2 + keep.value.x * w, (size.height - hh) / 2 + keep.value.y * hh)
            val s = 34.dp.toPx() * (1 + .5f * pop.value); val k = s * .42f; val e = 2.2.dp.toPx()
            val path = Path().apply { for (x in listOf(-1, 1)) for (y in listOf(-1, 1)) { moveTo(c.x + x * s, c.y + y * (s - k)); lineTo(c.x + x * s, c.y + y * s); lineTo(c.x + x * (s - k), c.y + y * s) } }
            drawPath(path, Color.Black.copy(alpha = .35f * seen), style = androidx.compose.ui.graphics.drawscope.Stroke(e * 2, cap = StrokeCap.Round))
            drawPath(path, tint.copy(alpha = tint.alpha * seen), style = androidx.compose.ui.graphics.drawscope.Stroke(e, cap = StrokeCap.Round))
        }
        if (back != null) Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconBtn(Icons.Back, say.back, back); Row(verticalAlignment = Alignment.CenterVertically) { Facts(d, Color.White.copy(alpha = .8f)); IconBtn(Icons.Settings, say.shootOptions, h.options) }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
            if (d.rolling) Badge { Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp)).background(t.accent)); T(d.panel.recorded?.let(::clock) ?: say.recording, Type.num, Color.White) }
            if (d.panel.hot) Badge { T(say.cameraHot, Type.num, Color.White) }
            d.panel.zoomScale?.takeIf { it > 1.01f }?.let { z -> Badge { T(String.format(say.locale, "%.1f×", z), Type.num, Color.White) } }
        }
        d.pace?.let { c -> Countdown(c) }
    }
}

@Composable
private fun Badge(content: @Composable () -> Unit) = Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = .58f)).padding(horizontal = 11.dp, vertical = 7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { content() }

internal fun clock(s: Int) = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)

@Composable
private fun Countdown(p: Pace) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    AnimatedContent(p.left, transitionSpec = { (fadeIn(tween(160)) + scaleIn(tween(220), 1.35f)) togetherWith (fadeOut(tween(160)) + scaleOut(tween(200), .8f)) }, label = "count") { n ->
        T(if (n > 0) if (n > 59) clock(n) else "$n" else "", Type.huge.copy(fontSize = 104.sp, lineHeight = 104.sp, shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = .6f), blurRadius = 24f)), Color.White)
    }
    if (p.times != 1) Badge { T(if (p.times == 0) say.shotsDone(p.done) else say.of(p.done, p.times), Type.num, Color.White) }
}

/** Los valores de la exposición, como en la pantalla superior de una cámara. Al tocar uno, el anillo pasa a girarlo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Readout(p: Panel, shown: List<Knob>, on: Knob?, pick: (Knob) -> Unit) {
    val t = tones
    val tick = rememberTick()
    val scroll = rememberScrollState()
    val spots = remember { HashMap<Knob, IntRange>() }
    var wide by remember { mutableIntStateOf(0) }
    // El que se está girando, siempre a la vista.
    LaunchedEffect(on, wide) { spots[on]?.let { s -> if (s.first < scroll.value) scroll.animateScrollTo(s.first) else if (s.last > scroll.value + wide) scroll.animateScrollTo(s.last - wide) } }
    Row(Modifier.fillMaxWidth().onSizeChanged { wide = it.width }.horizontalScroll(scroll), Arrangement.spacedBy(4.dp)) {
        for (k in shown) {
            val prop = p[k] ?: continue
            val here = k == on
            val fade by animateFloatAsState(if (here) 1f else 0f, label = "knob")
            Column(
                Modifier.onPlaced { val x = it.positionInParent().x.toInt(); spots[k] = x..x + it.size.width }.clip(RoundedCornerShape(14.dp)).press({ tick(false); pick(k) }).drawBehind {
                    if (fade > 0f) {
                        drawRect(t.raised.copy(alpha = fade))
                        // El mismo índice naranja del anillo, señalando al que manda.
                        val w = 5.dp.toPx(); drawPath(Path().apply { moveTo(size.width / 2 - w, size.height); lineTo(size.width / 2 + w, size.height); lineTo(size.width / 2, size.height - w * 1.1f); close() }, t.accent.copy(alpha = fade))
                    }
                }.padding(horizontal = 13.dp).padding(top = 8.dp, bottom = 11.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                T(say.title(k), Type.small.copy(fontSize = 12.sp, lineHeight = 15.sp), t.soft, lines = 1)
                T(Value.text(k, prop.now), Type.head.copy(fontSize = 19.sp, fontFeatureSettings = "tnum"), if (prop.free) t.ink else t.soft, Modifier.padding(top = 2.dp), lines = 1)
            }
        }
    }
}

/** El anillo del ajuste elegido. Si la cámara no deja tocarlo, dice por qué en su sitio. */
@Composable
private fun Turner(p: Panel, k: Knob?, turn: (Knob, Long) -> Unit) = Box(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(18.dp)).background(tones.surface), Alignment.Center) {
    val prop = k?.let { p[it] }
    val list = remember(k, prop?.values, prop?.range) { if (k != null && prop != null && prop.free) Panel.choices(k, prop) else emptyList() }
    if (k == null || prop == null || list.size < 2) T(if (k == null) "" else say.fixedBy(say.title(k), k), Type.small.copy(textAlign = TextAlign.Center), tones.soft, Modifier.padding(horizontal = 24.dp))
    else androidx.compose.runtime.key(k, list) { Dial(list.map { Value.text(k, it) }, list.indexOf(prop.now).coerceAtLeast(0), say.title(k), set = { i -> if (list[i] != prop.now) turn(k, list[i]) }) }
}

/** La última foto, el disparador y la webcam. */
@Composable
private fun Deck(d: Desk, h: Hands, size: Int) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.weight(1f), Alignment.Center) { Last(d.last, h.last) }
    Release(d.panel.movie, d.rolling, d.panel.zoom, width = size.dp, down = h.down, up = h.up, pull = h.zoom)
    Box(Modifier.weight(1f), Alignment.Center) {
        IconBtn(if (d.pace != null) Icons.Close else Icons.Webcam, if (d.pace != null) say.stop else say.webcam, if (d.pace != null) h.down else h.webcam, bg = tones.surface)
    }
}

@Composable
private fun Last(k: Taken?, open: () -> Unit) {
    val drop = remember { Animatable(1f) }
    LaunchedEffect(k) { if (k != null) { drop.snapTo(.6f); drop.animateTo(1f, spring(.5f, 420f)) } }
    val b: Bitmap? = k?.picture
    Box(Modifier.size(62.dp).graphicsLayer { scaleX = drop.value; scaleY = drop.value }.clip(RoundedCornerShape(16.dp)).background(tones.surface).then(if (k?.uri != null) Modifier.press(open) else Modifier).semantics { contentDescription = say.lastShot }, Alignment.Center) {
        if (b != null) Image(remember(b) { b.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Image, null, tint = tones.soft)
    }
}

/** Todo lo demás: lo que se elige de una lista, el temporizador y las copias. */
@Composable
fun Options(p: Panel, r: Rhythm, grid: Boolean, copy: Boolean, setRhythm: (Rhythm) -> Unit, setGrid: (Boolean) -> Unit, setCopy: (Boolean) -> Unit, turn: (Knob, Long) -> Unit) = Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
    T(say.shootOptions, Type.title, modifier = Modifier.padding(horizontal = 24.dp))
    Pick(Icons.Clock, say.selfTimer, listOf(0, 2, 5, 10), r.wait, { if (it == 0) say.off else say.seconds(it) }) { setRhythm(r.copy(wait = it)) }
    Pick(Icons.Interval, say.interval, listOf(0, 2, 5, 10, 30, 60, 300), r.every, { if (it == 0) say.off else if (it < 60) say.seconds(it) else say.minutes(it / 60) }) { setRhythm(if (it == 0) r.copy(every = 0, times = 1) else r.copy(every = it, times = if (r.every == 0) 0 else r.times)) }
    AnimatedVisibility(r.every > 0) { Pick(null, say.howMany, listOf(0, 10, 30, 60, 120, 300), r.times, { if (it == 0) say.noLimit else "$it" }) { setRhythm(r.copy(times = it)) } }
    SwitchRow(say.remoteCopy, say.remoteCopyNote, copy, Icons.Phone, setCopy)
    SwitchRow(say.grid, null, grid, Icons.Thirds, setGrid)
    for (k in Knob.LISTS) {
        val prop = p[k] ?: continue
        if (!prop.shown) continue
        val list = Panel.choices(k, prop).filter { it == prop.now || Value.named(k, it) }
        if (!Value.named(k, prop.now) && list.size < 2) continue
        if (prop.free && list.size > 1) Pick(iconOf(k), say.title(k), list, prop.now, { Value.text(k, it) }) { turn(k, it) }
        else Row2(say.title(k), Value.text(k, prop.now), null, iconOf(k)) {}
    }
}

@Composable
private fun <E> Pick(icon: ImageVector?, title: String, options: List<E>, value: E, text: (E) -> String, set: (E) -> Unit) = Column(Modifier.padding(vertical = 10.dp)) {
    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) { if (icon != null) Lead(icon) else Spacer(Modifier.width(40.dp)); T(title, Type.label) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 9.dp, start = 40.dp), Arrangement.spacedBy(7.dp)) {
        for (o in options) Chip(text(o), o == value, { if (o != value) set(o) })
    }
}

internal fun iconOf(k: Knob): ImageVector = when (k) {
    Knob.DRIVE -> Icons.Alike; Knob.FOCUS -> Icons.Focus; Knob.AREA -> Icons.Focus; Knob.METER -> Icons.Meter; Knob.FLASH -> Icons.Flash
    Knob.FORMAT, Knob.PACKING -> Icons.Image; Knob.QUALITY -> Icons.Squeeze; Knob.SIZE -> Icons.Focal; Knob.ASPECT -> Icons.Wide
    Knob.MOVIE_FORMAT, Knob.MOVIE_RATE -> Icons.Film; Knob.DRO, Knob.EFFECT -> Icons.Theme; Knob.COPY_SIZE -> Icons.Phone; Knob.LIVE_QUALITY -> Icons.Webcam; else -> Icons.Settings
}
