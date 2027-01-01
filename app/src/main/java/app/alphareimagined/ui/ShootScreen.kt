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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Here
import app.alphareimagined.Hub
import app.alphareimagined.Pace
import app.alphareimagined.Phase
import app.alphareimagined.Purpose
import app.alphareimagined.Rhythm
import app.alphareimagined.Taken
import app.alphareimagined.core.Focus
import app.alphareimagined.core.Knob
import app.alphareimagined.core.Link
import app.alphareimagined.core.Mark
import app.alphareimagined.core.Panel
import app.alphareimagined.core.Value
import app.alphareimagined.core.say
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/** Lo que hay sobre la mesa mientras se maneja la cámara. */
class Desk(
    val model: String, val link: Link, val panel: Panel, val still: State<Still?>, val rolling: Boolean = false,
    val last: Taken? = null, val pace: Pace? = null, val rhythm: Rhythm = Rhythm(), val grid: Boolean = false, val copy: Boolean = true,
    /** Los recuadros de enfoque que manda la cámara, si los manda. */
    val marks: List<Mark> = emptyList(),
) {
    /** El disparador tiene dos tiempos cuando un toque es una foto: ni grabando ni con el temporizador puesto. */
    val stages get() = !panel.movie && pace == null && rhythm.plain
}

/** Lo que se le puede pedir. */
class Hands(
    val trigger: Trigger = Trigger(), val stop: () -> Unit = {}, val zoom: (Int) -> Unit = {}, val turn: (Knob, Long) -> Unit = { _, _ -> },
    val aim: (Offset) -> Unit = {}, val options: () -> Unit = {}, val tune: (Knob) -> Unit = {}, val last: () -> Unit = {}, val webcam: () -> Unit = {},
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
    var options by rememberSaveable { mutableStateOf(false) }
    /** Por qué ajuste se abre el dial, si se ha llegado tocando uno. */
    var first by remember { mutableStateOf<Knob?>(null) }
    val blue = s.blue != null
    val leave = { if (hub.phase.value.let { it is Phase.Offline || it is Phase.Failed }) { hub.clearFailure(); hub.want(Purpose.CARD) }; back() }
    BackHandler { if (options) options = false else leave() }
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
            var grip by remember { mutableStateOf<Grip?>(null) }
            val marks by r.marks.collectAsState()
            val desk = Desk(r.model, r.link, panel, still, r.recording, last, pace, rhythm, s.grid, s.remoteCopy, marks)
            ShootView(desk, leave, Hands(
                Trigger(
                    press = { if (desk.stages) { val g = Grip(); grip = g; hub.studio.shoot(g::full, g::held) } },
                    fire = {
                        val g = grip
                        when {
                            g != null -> g.fire()
                            pace != null -> hub.studio.stopPace()
                            panel.movie -> hub.studio.record(!r.recording)
                            else -> hub.studio.start(rhythm)
                        }
                    },
                    lift = { grip?.lift(); grip = null },
                ),
                stop = hub.studio::stopPace,
                zoom = { way -> release(); if (way != 0) { val f = CompletableDeferred<Unit>(); finger = f; hub.studio.ask { it.zoom(way > 0) { f.await() }; true } } },
                turn = hub.studio::turn,
                aim = { p -> hub.studio.ask(say.aimRefused) { it.aim(p.x, p.y) } },
                options = { first = null; options = !options }, tune = { k -> first = k; options = true }, last = { last?.uri?.let(show) }, webcam = { open(Screen.Webcam) },
            ), dial = if (options) notches(panel, rhythm, s.grid, s.remoteCopy, { rhythm = it }, { v -> hub.prefs.update { it.copy(grid = v) } }, { v -> hub.prefs.update { it.copy(remoteCopy = v) } }, hub.studio::turn) else null, from = first)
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
            Card(Icons.Cable, say.shootCable, say.shootCableNote, say.menuRemoteOn)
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
fun ShootView(d: Desk, back: () -> Unit, h: Hands, start: Knob? = null, dial: List<Notch>? = null, from: Knob? = null) {
    val p = d.panel
    val free = remember(p) { Knob.DIALS.filter { k -> p[k]?.let { it.shown && Value.valid(k, it.now) } == true } }
    var knob by rememberSaveable { mutableStateOf(start ?: Knob.SHUTTER) }
    val on = if (knob in free) knob else free.firstOrNull { p[it]?.free == true } ?: free.firstOrNull()
    var half by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
                Finder(d, h, Modifier.weight(1f).fillMaxHeight(), back, half, dial != null)
                Under(dial, from, h.options, Modifier.width(340.dp).fillMaxHeight()) { m ->
                    Column(m.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.SpaceBetween) {
                        Readout(p, free, on) { knob = it }
                        Turner(p, on, h.turn)
                        Deck(d, h, 132) { half = it }
                    }
                }
            } else Column(Modifier.fillMaxSize()) {
                Status(d, back, h.options, dial != null)
                Finder(d, h, Modifier.fillMaxWidth().weight(1f), null, half)
                Under(dial, from, h.options, Modifier.fillMaxWidth()) { m ->
                    Column(m.padding(horizontal = 14.dp).padding(bottom = 10.dp), Arrangement.spacedBy(12.dp)) {
                        Readout(p, free, on) { knob = it }
                        Turner(p, on, h.turn)
                        Deck(d, h, 156) { half = it }
                    }
                }
            }
        }
    }
}

/** El dial sale desde abajo y tapa los mandos, que se quedan en su sitio: así la imagen no cambia de tamaño al abrirlo. */
@Composable
private fun Under(dial: List<Notch>?, from: Knob?, close: () -> Unit, modifier: Modifier, content: @Composable (Modifier) -> Unit) = Box(modifier, Alignment.BottomCenter) {
    val up by animateFloatAsState(if (dial != null) 1f else 0f, spring(.86f, 380f), label = "dial")
    // Mientras baja, se sigue viendo lo último que había en él.
    val last = remember { arrayOf(dial) }.apply { if (dial != null) this[0] = dial }
    // Al cerrarse, los mandos pasan delante: se puede disparar sin esperar a que el dial termine de irse.
    content(if (up > .02f) Modifier.zIndex(if (dial == null) 1f else 0f).graphicsLayer { alpha = (1 - up * 1.6f).coerceIn(0f, 1f); val s = 1 - .05f * up; scaleX = s; scaleY = s }.then(if (dial != null) Modifier.clearAndSetSemantics {} else Modifier) else Modifier)
    if (up > .02f) last[0]?.let { l ->
        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { close() } })
        androidx.compose.runtime.key(from) { Crown(l, close, Modifier.graphicsLayer { translationY = (1 - up) * size.height; alpha = (up * 1.5f).coerceIn(0f, 1f) }, start = from?.name?.takeIf { n -> l.any { it.id == n } }) }
    }
}

@Composable
private fun Status(d: Desk, back: () -> Unit, options: () -> Unit, open: Boolean) {
    val soft = Color.White.copy(alpha = .66f)
    TopBar(null, back, Modifier) {
        Row(Modifier.padding(end = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Facts(d, soft)
            IconBtn(Icons.Settings, say.shootOptions, options, tint = if (open) tones.accentInk else LocalContentColor.current)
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
private fun Finder(d: Desk, h: Hands, modifier: Modifier, back: (() -> Unit)?, half: Boolean, open: Boolean = false) {
    val t = tones
    var mark by remember { mutableStateOf<Offset?>(null) }
    val aim by rememberUpdatedState(h.aim)
    val still = d.still
    val shape = still.shape()
    LaunchedEffect(mark) { if (mark != null) { delay(3000); mark = null } }
    Box(modifier, Alignment.Center) {
        LiveImage(still, Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures { p -> spot(p, Size(size.width.toFloat(), size.height.toFloat()), still.value?.ratio ?: return@detectTapGestures)?.let { mark = it; aim(it) } }
        }.semantics { contentDescription = say.liveView }, grid = d.grid)
        if (shape == null) Column(horizontalAlignment = Alignment.CenterHorizontally) { AlphaLoader(Modifier.size(56.dp)); T(say.waitingPicture, Type.small, Color.White.copy(alpha = .66f), Modifier.padding(top = 14.dp)) }
        shape?.let { Reticle(d.panel, d.marks, it, mark, half, Modifier.fillMaxSize()) }
        if (back != null) Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconBtn(Icons.Back, say.back, back); Row(verticalAlignment = Alignment.CenterVertically) { Facts(d, Color.White.copy(alpha = .8f)); IconBtn(Icons.Settings, say.shootOptions, h.options, tint = if (open) tones.accentInk else LocalContentColor.current) }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            // A medias, lo que falta para la foto. En reposo, con qué enfoca.
            if (half) Badge { T(say.slideToShoot, Type.num, Color.White) } else if (!d.rolling && d.pace == null) FocusTag(d.panel, open = h.tune)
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
private fun Deck(d: Desk, h: Hands, size: Int, half: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.weight(1f), Alignment.Center) { Last(d.last, h.last) }
    Release(d.panel.movie, d.rolling, d.panel.zoom, width = size.dp, stages = d.stages, focus = d.panel.focus, half = half, trigger = h.trigger, pull = h.zoom)
    Box(Modifier.weight(1f), Alignment.Center) {
        if (!Here.WEBCAM && d.pace == null) Spacer(Modifier.size(48.dp)) else IconBtn(if (d.pace != null) Icons.Close else Icons.Webcam, if (d.pace != null) say.stop else say.webcam, if (d.pace != null) h.stop else h.webcam, bg = tones.surface)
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

/** Lo que se ajusta en el dial al disparar: primero lo de la app, después lo de la cámara. */
fun notches(p: Panel, r: Rhythm, grid: Boolean, copy: Boolean, setRhythm: (Rhythm) -> Unit, setGrid: (Boolean) -> Unit, setCopy: (Boolean) -> Unit, turn: (Knob, Long) -> Unit): List<Notch> = buildList {
    fun <E> among(id: String, icon: ImageVector, name: String, list: List<E>, now: E, text: (E) -> String, note: String? = null, set: (E) -> Unit) = add(Notch(id, icon, name, list.map(text), list.indexOf(now).coerceAtLeast(0), note) { i -> if (list[i] != now) set(list[i]) })
    val either: (Boolean) -> String = { if (it) say.on else say.off }
    among("wait", Icons.Clock, say.selfTimer, listOf(0, 2, 5, 10), r.wait, { if (it == 0) say.off else say.seconds(it) }) { setRhythm(r.copy(wait = it)) }
    among("every", Icons.Interval, say.interval, listOf(0, 2, 5, 10, 30, 60, 300), r.every, { if (it == 0) say.off else if (it < 60) say.seconds(it) else say.minutes(it / 60) }) { setRhythm(if (it == 0) r.copy(every = 0, times = 1) else r.copy(every = it, times = if (r.every == 0) 0 else r.times)) }
    if (r.every > 0) among("times", Icons.Tally, say.howMany, listOf(0, 10, 30, 60, 120, 300), r.times, { if (it == 0) say.noLimit else "$it" }) { setRhythm(r.copy(times = it)) }
    addAll(knobs(p, Knob.LISTS, turn))
    among("copy", Icons.Phone, say.remoteCopyShort, listOf(false, true), copy, either, say.remoteCopyNote, setCopy)
    among("grid", Icons.Thirds, say.grid, listOf(false, true), grid, either, null, setGrid)
}

/** Los ajustes de la cámara que ahora mismo existen. Los que no deja tocar salen con su valor y el motivo. */
fun knobs(p: Panel, which: List<Knob>, turn: (Knob, Long) -> Unit): List<Notch> = which.mapNotNull { k ->
    val prop = p[k]?.takeIf { it.shown } ?: return@mapNotNull null
    // Los de exposición son números. De los demás, solo los que tienen nombre.
    val plain = k in Knob.DIALS
    if (plain && !Value.valid(k, prop.now)) return@mapNotNull null
    val list = Panel.choices(k, prop).filter { plain || it == prop.now || Value.named(k, it) }
    if (!plain && !Value.named(k, prop.now) && list.size < 2) return@mapNotNull null
    if (prop.free && list.size > 1) Notch(k.name, iconOf(k), say.title(k), list.map { Value.text(k, it) }, list.indexOf(prop.now).coerceAtLeast(0)) { i -> if (list[i] != prop.now) turn(k, list[i]) }
    else Notch(k.name, iconOf(k), say.title(k), listOf(Value.text(k, prop.now)), 0, say.fixedBy(say.title(k), k))
}

internal fun iconOf(k: Knob): ImageVector = when (k) {
    Knob.MODE -> Icons.Camera; Knob.APERTURE -> Icons.Aperture; Knob.SHUTTER -> Icons.Shutter; Knob.ISO -> Icons.Iso; Knob.EV -> Icons.Expose; Knob.WB -> Icons.Sun; Knob.KELVIN -> Icons.Warmth
    Knob.DRIVE -> Icons.Alike; Knob.FOCUS -> Icons.Focus; Knob.AREA -> Icons.Zone; Knob.METER -> Icons.Meter; Knob.FLASH -> Icons.Flash
    Knob.FORMAT, Knob.PACKING -> Icons.Image; Knob.QUALITY -> Icons.Squeeze; Knob.SIZE -> Icons.Resize; Knob.ASPECT -> Icons.Wide
    Knob.MOVIE_FORMAT -> Icons.Film; Knob.MOVIE_RATE -> Icons.Rate; Knob.DRO -> Icons.Curve; Knob.EFFECT -> Icons.Blend; Knob.COPY_SIZE -> Icons.Download; Knob.LIVE_QUALITY -> Icons.Webcam; Knob.SAVE_TO -> Icons.Card
}
