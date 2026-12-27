package app.alphareimagined.ui

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import android.util.Size
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecyclePauseOrDisposeEffectResult
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.alphareimagined.Advice
import app.alphareimagined.Bench
import app.alphareimagined.Frame
import app.alphareimagined.Grade
import app.alphareimagined.Hub
import app.alphareimagined.core.Cube
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Plate
import app.alphareimagined.core.say
import app.alphareimagined.data.Look
import app.alphareimagined.data.Looks
import app.alphareimagined.film.Clip
import app.alphareimagined.film.Recipe
import app.alphareimagined.film.Screening
import app.alphareimagined.film.Signal
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun LabScreen(hub: Hub, back: () -> Unit, library: () -> Unit, askNotify: () -> Unit, show: (String) -> Unit) {
    val lab = hub.lab
    val state by lab.state.collectAsStateWithLifecycle()
    val wrong by lab.wrong.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) lab.open(u) }
    val choose = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    val leave = { when (state) { is Bench.Printing, is Bench.Thinning -> leaving = true; is Bench.Printed -> lab.again(); is Bench.Empty -> back(); else -> lab.close() } }
    BackHandler { leave() }
    val context = LocalContext.current
    AlphaTheme(true) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when (val s = state) {
                is Bench.Empty -> { val logs by produceState(emptyList<String>()) { value = hub.logs() }; LabDoor(rememberSampler(hub), logs, back, choose) { lab.open(Uri.parse(it)) } }
                is Bench.Opening -> Wait(say.opening, null, leave) { AlphaLoader(Modifier.size(56.dp)) }
                is Bench.Failed -> LabWrong(s.why, leave, choose)
                is Bench.Weighing -> {
                    // Detrás, el vídeo quieto: ponerlo en marcha es justo lo que se está preguntando.
                    rememberSampler(hub)?.let { p -> Image(remember(p) { p.image(null) }, null, Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(p.width / p.height.toFloat()), contentScale = ContentScale.Crop) }
                    Weigh(s.clip, lab::close, lab::weigh)
                }
                is Bench.Thinning -> Wait(say.thinning, say.thinningNote, leave) { Barrel(s.fraction) }
                is Bench.Ready -> LabDesk(hub, s.clip, s.watch, leave, choose, library, askNotify)
                is Bench.Printing -> Wait(say.exportingVideo, listOfNotNull(say.exportingNote, s.left?.let(::eta)).joinToString(" "), leave) { Barrel(s.fraction) }
                is Bench.Printed -> { val frame = rememberBest(hub); LabDone(s, frame, hub.prefs.now.filmsLabel, { show(s.uri.toString()) }, { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("video/mp4").putExtra(android.content.Intent.EXTRA_STREAM, s.uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }, { lab.again() }, { lab.close(); choose() }) }
            }
        }
        if (leaving) Ask(Icons.Film, if (state is Bench.Printing) say.stopExport else say.thinning, if (state is Bench.Printing) say.exportingNote else say.thinningNote, say.stop, { leaving = false }) { lab.stop() }
        wrong?.let { Ask(Icons.Film, say.exportFailed2, it, say.export, { lab.wrongSeen() }) { lab.wrongSeen(); lab.print() } }
    }
}

/** Con qué se enseñan los LUTs cuando no hay vídeo: la última foto del móvil o, si no hay ninguna, una carta de color. */
@Composable
internal fun rememberSampler(hub: Hub): Plate? {
    val frames by hub.lab.frames.collectAsStateWithLifecycle()
    val gamma by hub.lab.gamma.collectAsStateWithLifecycle()
    val stops = hub.lab.grade.value.stops
    val signal = (hub.lab.state.value as? Bench.Ready)?.clip?.signal
    return produceState<Plate?>(null, frames, gamma) {
        value = withContext(Dispatchers.Default) { frames.getOrNull(frames.size / 2)?.plate(gamma, signal)?.exposed(stops) ?: hub.lastPhoto(220)?.let { b -> val x = IntArray(b.width * b.height); b.getPixels(x, 0, b.width, 0, 0, b.width, b.height); Plate.of(x, b.width, b.height, Gamma.PLAIN) } ?: chart() }
    }.value
}

internal fun Frame.plate(g: Gamma, s: Signal?): Plate = Plate.of(pixels, width, height, g, s?.scale(g) ?: (1f to 0f))
internal fun Plate.image(look: Cube?, strength: Float = 1f): ImageBitmap = Bitmap.createBitmap(print(look, strength), width, height, Bitmap.Config.ARGB_8888).asImageBitmap()

/** Piel clara y oscura, cielo, hojas, rojo, naranja y una escala de grises: donde más se nota un LUT. */
internal fun chart(): Plate {
    val w = 216; val h = 144
    val patches = listOf(0xFFE3B79A, 0xFF7A4E38, 0xFF6E9CCB, 0xFF5E7F3C, 0xFFB5352F, 0xFFE08A2E).map { it.toInt() }
    val x = IntArray(w * h) { i ->
        val cx = i % w; val cy = i / w
        if (cy < h * 3 / 4) { val p = patches[cx * 3 / w + (if (cy < h * 3 / 8) 0 else 3)]; val k = .78f + .32f * ((cx * 3f / w) % 1f); (255 shl 24) or listOf(16, 8, 0).fold(0) { a, s -> a or (((p shr s and 255) * k).toInt().coerceAtMost(255) shl s) } }
        else { val v = cx * 255 / w; (255 shl 24) or (v shl 16) or (v shl 8) or v }
    }
    return Plate.of(x, w, h, Gamma.PLAIN)
}

@Composable
private fun rememberBest(hub: Hub): ImageBitmap? {
    val g = hub.lab.grade.value; val frames = hub.lab.frames.value; val signal = (hub.lab.state.value as? Bench.Printed)?.clip?.signal
    return produceState<ImageBitmap?>(null) { value = withContext(Dispatchers.Default) { frames.getOrNull(frames.size / 2)?.plate(hub.lab.gamma.value, signal)?.exposed(g.stops)?.image(hub.lab.cube.value, g.strength / 100f) } }.value
}

// La puerta: aún no hay vídeo.

/** La misma imagen partida en dos: a un lado, como sale en log; al otro, con un LUT distinto cada poco. */
@Composable
fun LabDoor(sample: Plate?, logs: List<String>, back: () -> Unit, choose: () -> Unit, open: (String) -> Unit) {
    val t = tones
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(say.luts, back)
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { if (sample != null) Wipe(sample) }
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
            T(say.lutsTitle, Type.title, modifier = Modifier.padding(horizontal = 6.dp))
            T(say.lutsNote, Type.body, t.soft, Modifier.padding(horizontal = 6.dp).padding(top = 8.dp, bottom = 20.dp))
            if (logs.isNotEmpty()) Clips(logs, open)
            Primary(say.pickVideo, choose, Modifier.fillMaxWidth(), Icons.Film)
        }
    }
}

/** Los que se han bajado de la cámara y están en log, a un toque. */
@Composable
private fun Clips(l: List<String>, open: (String) -> Unit) {
    val cr = LocalContext.current.contentResolver
    LazyRow(Modifier.padding(bottom = 14.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Base).drawBehind { val n = (size.width / 15.dp.toPx()).toInt(); holes(5.dp.toPx(), n); holes(size.height - 11.dp.toPx(), n) }.padding(vertical = 15.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
        itemsIndexed(l, { _, u -> u }) { _, u ->
            val b by produceState<Bitmap?>(null, u) { value = withContext(Dispatchers.IO) { runCatching { cr.loadThumbnail(Uri.parse(u), Size(320, 320), null) }.getOrNull() } }
            Box(Modifier.height(64.dp).aspectRatio(1.6f).clip(RoundedCornerShape(3.dp)).background(Color.Black).press({ open(u) }).semantics { contentDescription = say.pickVideo }) { b?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        }
    }
}

@Composable
private fun Wipe(p: Plate) {
    val hub = LocalLooks.current
    val grey = remember(p) { Bitmap.createBitmap(p.feed(Gamma.SLOG3_CINE).let { f -> IntArray(p.width * p.height) { i -> (255 shl 24) or listOf(0, 1, 2).fold(0) { a, c -> a or ((f[i * 3 + c] * 255).toInt().coerceIn(0, 255) shl (16 - 8 * c)) } } }, p.width, p.height, Bitmap.Config.ARGB_8888).asImageBitmap() }
    val picks = remember(hub) { DOOR.mapNotNull { n -> hub.firstOrNull { it.id == n } } }
    var i by remember { mutableIntStateOf(0) }
    LaunchedEffect(picks) { while (picks.size > 1) { delay(2600); i = (i + 1) % picks.size } }
    val at by androidx.compose.animation.core.rememberInfiniteTransition(label = "wipe").animateFloat(.3f, .62f, androidx.compose.animation.core.infiniteRepeatable(tween(5200, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "wipe")
    val ratio = p.width / p.height.toFloat()
    Box(Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(.9f, 2f)).clipToBounds()) {
        AnimatedContent(i, transitionSpec = { fadeIn(tween(900)) togetherWith fadeOut(tween(900)) }, label = "look") { n ->
            val look = picks.getOrNull(n); val b = remember(p, look) { p.image(look?.mini) }
            Box(Modifier.fillMaxSize()) {
                Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                look?.let { T(it.name, Type.num, Color.White, Modifier.align(Alignment.BottomEnd).padding(14.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = .5f)).padding(horizontal = 9.dp, vertical = 5.dp)) }
            }
        }
        Image(grey, null, Modifier.fillMaxSize().drawWithContent { clipRect(right = size.width * at) { this@drawWithContent.drawContent() }; drawLine(Color.White, Offset(size.width * at, 0f), Offset(size.width * at, size.height), 1.6.dp.toPx()) }, contentScale = ContentScale.Crop)
        T("S-Log3", Type.num, Color.White, Modifier.align(Alignment.BottomStart).padding(14.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = .5f)).padding(horizontal = 9.dp, vertical = 5.dp))
    }
}

/** Los que se enseñan en la puerta: muy distintos entre sí. */
private val DOOR = listOf("cinema/vision3-250d", "portrait/portra-400", "landscape/velvia-50", "night/cinestill-800t", "vintage/kodachrome-64", "mono/tri-x-400")
val LocalLooks = androidx.compose.runtime.staticCompositionLocalOf<List<Look>> { emptyList() }

@Composable
private fun Wait(title: String, note: String?, back: () -> Unit, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    TopBar(null, back)
    Column(Modifier.weight(1f).fillMaxWidth().padding(bottom = 60.dp), Arrangement.Center) {
        T(title, Type.title, modifier = Modifier.padding(horizontal = 22.dp))
        if (note != null) T(note, Type.body, tones.soft, Modifier.padding(horizontal = 22.dp).padding(top = 8.dp))
        Box(Modifier.padding(top = 28.dp).padding(horizontal = if (note == null) 22.dp else 0.dp)) { content() }
    }
}

@Composable
private fun LabWrong(why: String, back: () -> Unit, choose: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    TopBar(say.luts, back)
    Column(Modifier.weight(1f).padding(horizontal = 22.dp), Arrangement.Center) { Icon(Icons.Film, null, Modifier.size(44.dp), tint = tones.soft); T(why, Type.head, modifier = Modifier.padding(top = 18.dp)) }
    Primary(say.otherVideo, choose, Modifier.padding(16.dp).fillMaxWidth(), Icons.Film)
}

/** La pregunta de la copia ligera. */
@Composable
fun Weigh(c: Clip, close: () -> Unit, go: (Boolean) -> Unit) = androidx.compose.ui.window.Dialog(close) { WeighCard(c, go) }

@Composable
fun WeighCard(c: Clip, go: (Boolean) -> Unit) {
    val t = tones
    val what = when { minOf(c.width, c.height) >= 2100 -> "4K"; minOf(c.width, c.height) >= 1400 -> "${c.width} x ${c.height}"; else -> "${minOf(c.width, c.height)}p" } + if (c.fps > 45) ", ${c.fps.roundToInt()} fps" else ""
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides t.ink) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(t.surface).padding(16.dp)) {
            Column(Modifier.padding(horizontal = 6.dp).padding(top = 6.dp)) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(t.raised), Alignment.Center) { Icon(Icons.Film, null, Modifier.size(24.dp), tint = t.accentInk) }
                T(say.heavyTitle, Type.head, modifier = Modifier.padding(top = 16.dp))
                T(say.heavyNote(what, sizeText(c.size)), Type.body, t.soft, Modifier.padding(top = 6.dp, bottom = 22.dp))
            }
            Primary(say.heavyLight, { go(true) }, Modifier.fillMaxWidth())
            Quiet(say.heavyWhole, { go(false) }, Modifier.padding(top = 8.dp).fillMaxWidth())
        }
    }
}

// La mesa

@Composable
private fun LabDesk(hub: Hub, clip: Clip, watch: Clip, back: () -> Unit, choose: () -> Unit, library: () -> Unit, askNotify: () -> Unit) {
    val lab = hub.lab
    val context = LocalContext.current
    val gamma by lab.gamma.collectAsStateWithLifecycle()
    val grade by lab.grade.collectAsStateWithLifecycle()
    val cube by lab.cube.collectAsStateWithLifecycle()
    val frames by lab.frames.collectAsStateWithLifecycle()
    val advice by lab.advice.collectAsStateWithLifecycle()
    val here by hub.looks.here.collectAsStateWithLifecycle()
    val mine by hub.looks.mine.collectAsStateWithLifecycle()
    val coming by hub.looks.coming.collectAsStateWithLifecycle()
    val view = remember(watch.uri) { Screening(context, watch) }
    DisposableEffect(view) { onDispose { view.close() } }
    LifecycleResumeEffect(view) { onPauseOrDispose { view.pause() } }
    var edge by remember(watch.uri) { mutableFloatStateOf(0f) }
    LaunchedEffect(view, gamma, grade.stops, grade.strength, cube) { view.develop(Recipe(gamma, grade.stops, cube, grade.strength / 100f)) }
    LaunchedEffect(view, edge) { view.split(edge) }
    // En cuanto llega el paquete que faltaba, el LUT entero ocupa el sitio de la muestra.
    LaunchedEffect(here) { lab.fill() }
    val playing by view.playing.collectAsStateWithLifecycle()
    val shown by view.shown.collectAsStateWithLifecycle()
    var at by remember(watch.uri) { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(playing, view) { while (playing) withFrameMillis { if (!dragging) at = (view.at / clip.duration.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) } }
    val racks = remember(here, mine, say) { listOf(Looks.BASE to hub.looks.base) + (if (mine.isEmpty()) emptyList() else listOf(Looks.MINE to mine)) + hub.looks.packs.filter { it.id in here }.map { it.id to it.looks } }
    val lack = grade.look?.takeIf { !hub.looks.ready(it) }?.let { hub.looks.pack(it.pack) }
    LabView(clip, gamma, grade, frames, racks, advice, playing, at, edge, coming[lack?.id]?.let { it.done / lack!!.size.toFloat() }, lack?.let { say.packName(it.id) to it.size }, hub.curator.able,
        LabHands(back, choose, library, lab::develop, lab::wear, lab::strength, lab::stops, lab::suggest, lab::forgetAdvice, view::toggle, { on, x -> dragging = on; view.scrub(on); at = x; view.seek((x * clip.duration).toLong()) }, { edge = it }, { lack?.let { hub.looks.get(listOf(it)) } }, { view.pause(); askNotify(); lab.print() })) {
        AndroidView({ c ->
            TextureView(c).apply {
                isOpaque = true
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) = view.screen(s, w, h)
                    override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) { view.resize(w, h) }
                    override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { view.leave(s); return false }
                    override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
                }
            }
        }, Modifier.fillMaxSize().graphicsLayer { alpha = if (shown) 1f else 0f })
    }
}

/** Todo lo que se puede hacer en la mesa. */
class LabHands(
    val back: () -> Unit = {}, val choose: () -> Unit = {}, val library: () -> Unit = {}, val develop: (Gamma) -> Unit = {}, val wear: (Look?) -> Unit = {}, val strength: (Int) -> Unit = {}, val stops: (Float) -> Unit = {},
    val suggest: () -> Unit = {}, val forget: () -> Unit = {}, val toggle: () -> Unit = {}, val scrub: (Boolean, Float) -> Unit = { _, _ -> }, val split: (Float) -> Unit = {}, val fetch: () -> Unit = {}, val export: () -> Unit = {},
)

private enum class Tray { LUTS, STRENGTH, LIGHT }
private const val TIPS = "tips"
private val STOPS = (-6..6).map { it / 3f }
internal fun stopText(v: Float) = if (abs(v) < .01f) "0" else String.format(say.locale, "%+.1f", v)

@Composable
fun LabView(clip: Clip, gamma: Gamma, grade: Grade, frames: List<Frame>, racks: List<Pair<String, List<Look>>>, advice: Advice?, playing: Boolean, at: Float, edge: Float, fetching: Float?, lack: Pair<String, Long>?, able: Boolean, hands: LabHands, screen: @Composable () -> Unit) {
    val t = tones
    var tray by remember { mutableStateOf(Tray.LUTS) }
    var rack by rememberSaveable { mutableStateOf(Looks.BASE) }
    var asking by remember { mutableStateOf(false) }
    LaunchedEffect(advice?.done, advice?.looks?.size) { if (advice != null && !advice.done) { rack = TIPS; tray = Tray.LUTS } else if (advice != null && advice.looks.isNotEmpty()) rack = TIPS }
    // Los LUTs se prueban en el fotograma que se está viendo, no en uno cualquiera.
    val near = frames.indices.minByOrNull { abs(frames[it].at / clip.duration.coerceAtLeast(1).toFloat() - at) } ?: 0
    val plate by produceState<Plate?>(null, frames, near, gamma, grade.stops) { value = withContext(Dispatchers.Default) { frames.getOrNull(near)?.plate(gamma, clip.signal)?.exposed(grade.stops) } }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Back, say.back, hands.back)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp).clip(RoundedCornerShape(12.dp)).press({ asking = true }).padding(horizontal = 6.dp, vertical = 5.dp)) {
                T(clip.name, Type.label, lines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) { T(if (gamma.log) gamma.title + ", " + gamma.gamut else say.curvePlain, Type.small, if (gamma.log) t.accentInk else t.soft, lines = 1); Icon(Icons.Down, say.curveTitle, Modifier.padding(start = 4.dp).size(14.dp), tint = t.soft) }
            }
            Row(Modifier.clip(RoundedCornerShape(15.dp)).background(if (lack == null) t.accent else t.raised).press(hands.export, lack == null).heightIn(min = 44.dp).padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically) { T(say.export, Type.label, if (lack == null) t.onAccent else t.soft) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            val ratio = clip.wide / clip.tall.toFloat()
            val w = minOf(maxWidth, maxHeight * ratio)
            Picture(Modifier.size(w, w / ratio), playing, edge, gamma.log, hands, screen)
        }
        Reelbar(frames, clip, gamma, grade, at, hands.scrub)
        AnimatedVisibility(lack != null) { if (lack != null) Row(Modifier.padding(horizontal = 12.dp).padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.raised).padding(start = 14.dp, end = 5.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            T(say.lutMissing(lack.first, sizeText(lack.second)), Type.small, modifier = Modifier.weight(1f).padding(end = 8.dp))
            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (fetching == null) t.accent else t.surface).press(hands.fetch, fetching == null).heightIn(min = 40.dp).padding(horizontal = 14.dp), Alignment.Center) { T(if (fetching == null) say.getPack else "${(fetching * 100).toInt()} %", Type.chip.copy(fontFeatureSettings = "tnum"), if (fetching == null) t.onAccent else t.ink) }
        } }
        Box(Modifier.fillMaxWidth().height(TRAY)) {
            AnimatedContent(tray, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "tray") { now ->
                when (now) {
                    Tray.LUTS -> Column(Modifier.fillMaxSize()) {
                        Racks(racks.map { it.first }, rack, advice, able, { rack = it }, hands)
                        if (rack == TIPS && advice != null && advice.looks.isEmpty()) Thinking(advice)
                        else Contacts(if (rack == TIPS) advice?.looks.orEmpty() else racks.firstOrNull { it.first == rack }?.second ?: racks.first().second, plate, grade.look, rack, advice?.takeIf { rack == TIPS }, hands)
                    }
                    Tray.STRENGTH -> Turn(say.strength, (0..10).map { "${it * 10}" }, (grade.strength / 10f).roundToInt(), { hands.strength(it * 10) }) { tray = Tray.LUTS }
                    Tray.LIGHT -> Turn(say.light, STOPS.map { if (abs(it - it.roundToInt()) < .01f) stopText(it.roundToInt().toFloat()).removeSuffix(".0").removeSuffix(",0") else "" }, STOPS.indices.minBy { abs(STOPS[it] - grade.stops) }, { hands.stops(STOPS[it]) }) { tray = Tray.LUTS }
                }
            }
        }
        Row(Modifier.padding(horizontal = 12.dp).padding(top = 2.dp, bottom = 10.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            val worn = grade.look != null && grade.look.id != "${Looks.BASE}/natural"
            Knob(Icons.Blend, say.strength, if (worn) "${grade.strength} %" else "", tray == Tray.STRENGTH, worn, Modifier.weight(1f)) { tray = if (tray == Tray.STRENGTH) Tray.LUTS else Tray.STRENGTH }
            Knob(Icons.Expose, say.light, stopText(grade.stops), tray == Tray.LIGHT, true, Modifier.weight(1f)) { tray = if (tray == Tray.LIGHT) Tray.LUTS else Tray.LIGHT }
        }
    }
    if (asking) Sheet({ asking = false }) { Curves(gamma, clip.told, { hands.develop(it); asking = false }) { asking = false; hands.choose() } }
}

private val TRAY = 194.dp

@Composable
private fun Knob(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, value: String, on: Boolean, able: Boolean, modifier: Modifier, tap: () -> Unit) {
    val t = tones
    Row(modifier.clip(RoundedCornerShape(16.dp)).background(if (on) t.ink else t.surface).press(tap, able).heightIn(min = 50.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        val c = if (on) t.bg else if (able) t.ink else t.soft.copy(alpha = .5f)
        Icon(icon, null, Modifier.size(20.dp), tint = c); T(name, Type.chip, c, Modifier.weight(1f), lines = 1); T(value, Type.num, if (on) t.bg else t.soft, lines = 1)
    }
}

/** El anillo del objetivo, para la fuerza o la luz. La marca que tenía al abrirlo no se pierde. */
@Composable
private fun Turn(name: String, marks: List<String>, at: Int, set: (Int) -> Unit, done: () -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 12.dp).padding(top = 14.dp)) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { T(name, Type.label, modifier = Modifier.weight(1f).padding(start = 6.dp)); IconBtn(Icons.Check, say.done, done) }
    Dial(marks, at.coerceIn(marks.indices), name, near = set, set = set)
}

/** La imagen. Un toque la pone en marcha; el tirador de la izquierda descubre lo que grabó la cámara. */
@Composable
private fun Picture(modifier: Modifier, playing: Boolean, edge: Float, log: Boolean, hands: LabHands, screen: @Composable () -> Unit) {
    var wide by remember { mutableIntStateOf(1) }
    val seen by animateFloatAsState(if (playing) 0f else 1f, tween(220), label = "play")
    // El estado tarda un fotograma en volver: mientras se arrastra, manda el dedo.
    val finger = remember { floatArrayOf(0f) }; val start by androidx.compose.runtime.rememberUpdatedState(edge)
    Box(modifier.background(Color(0xFF0C0C0D)).onSizeChanged { wide = it.width.coerceAtLeast(1) }) {
        screen()
        Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClickLabel = if (playing) say.pause else say.play, role = Role.Button, onClick = hands.toggle))
        if (seen > 0f) Box(Modifier.align(Alignment.Center).graphicsLayer { alpha = seen }.size(58.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = .45f)), Alignment.Center) { Icon(Icons.Play, null, Modifier.size(28.dp), tint = Color.White) }
        if (log) {
            val x = with(LocalDensity.current) { (edge * wide).toDp() }
            if (edge > 0f) Box(Modifier.offset(x - .8.dp).width(1.6.dp).fillMaxHeight().background(Color.White))
            if (edge > .22f) T(say.asShot, Type.num.copy(fontSize = 12.5.sp), Color.White, Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(7.dp)).background(Color.Black.copy(alpha = .5f)).padding(horizontal = 8.dp, vertical = 4.dp))
            // Con la línea recogida, el tirador asoma por el borde.
            Box(Modifier.align(Alignment.BottomStart).offset((x - 22.dp).coerceIn(0.dp, (with(LocalDensity.current) { wide.toDp() } - 44.dp).coerceAtLeast(0.dp))).padding(bottom = 6.dp).size(44.dp).draggable(rememberDraggableState { dx -> finger[0] = (finger[0] + dx / wide).coerceIn(0f, 1f); hands.split(finger[0]) }, Orientation.Horizontal, onDragStarted = { finger[0] = start }, onDragStopped = { if (finger[0] < .06f) hands.split(0f) })
                .semantics { contentDescription = say.asShot }, Alignment.Center) {
                Canvas(Modifier.size(30.dp, 26.dp)) {
                    drawRoundRect(Color.White, cornerRadius = androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()))
                    val c = center; val a = 3.6.dp.toPx(); val g = 4.dp.toPx(); val w = 1.8.dp.toPx()
                    for (s in listOf(-1f, 1f)) { drawLine(Color.Black, Offset(c.x + s * g, c.y - a), Offset(c.x + s * (g + a), c.y), w, androidx.compose.ui.graphics.StrokeCap.Round); drawLine(Color.Black, Offset(c.x + s * g, c.y + a), Offset(c.x + s * (g + a), c.y), w, androidx.compose.ui.graphics.StrokeCap.Round) }
                }
            }
        }
    }
}

/** El vídeo entero en una tira de película, ya con su color. El dedo la recorre. */
@Composable
private fun Reelbar(frames: List<Frame>, clip: Clip, gamma: Gamma, grade: Grade, at: Float, scrub: (Boolean, Float) -> Unit) {
    val t = tones
    val prints by produceState(emptyList<ImageBitmap>(), frames, gamma, grade) { delay(60); value = withContext(Dispatchers.Default) { frames.map { f -> f.plate(gamma, clip.signal).exposed(grade.stops).image(grade.look?.mini?.takeIf { grade.look.id != "${Looks.BASE}/natural" }, grade.strength / 100f) } } }
    val now by androidx.compose.runtime.rememberUpdatedState(scrub)
    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(62.dp).background(Base)
        .pointerInput(clip.uri) {
            awaitEachGesture {
                val down = awaitFirstDown(); var x = down.position.x
                fun spot() = (x / size.width).coerceIn(0f, 1f)
                now(true, spot())
                while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (!c.pressed) break; if (c.position.x != x) { x = c.position.x; c.consume(); now(true, spot()) } }
                now(false, spot())
            }
        }
        .semantics { contentDescription = clip.name }
        .drawWithContent {
            drawContent()
            val n = (size.width / 15.dp.toPx()).toInt(); holes(3.dp.toPx(), n); holes(size.height - 9.dp.toPx(), n)
            val x = (at * size.width).coerceIn(1.5.dp.toPx(), size.width - 1.5.dp.toPx())
            drawLine(Color.Black.copy(alpha = .5f), Offset(x, 0f), Offset(x, size.height), 5.dp.toPx()); drawLine(t.accent, Offset(x, 0f), Offset(x, size.height), 2.6.dp.toPx())
        }) {
        Row(Modifier.fillMaxSize().padding(vertical = 12.dp), Arrangement.spacedBy(2.dp)) {
            for (i in frames.indices) Box(Modifier.weight(1f).fillMaxHeight().background(Color.Black)) { prints.getOrNull(i)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        }
    }
}

/** Las categorías, con la ia delante. */
@Composable
private fun Racks(ids: List<String>, now: String, advice: Advice?, able: Boolean, pick: (String) -> Unit, hands: LabHands) {
    val t = tones
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (able) {
            val on = now == TIPS && advice != null
            Row(Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) t.ink else t.accent).press({ if (advice == null) hands.suggest() else if (advice.done && on) hands.suggest() else pick(TIPS) }, role = Role.Tab).height(38.dp).padding(horizontal = 13.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                Icon(Icons.Aperture, null, Modifier.size(18.dp), tint = if (on) t.bg else t.onAccent); T(if (advice == null) say.suggest else say.suggested, Type.chip, if (on) t.bg else t.onAccent, lines = 1)
            }
        }
        for (id in ids) Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (id == now) t.ink else Color.Transparent).press({ pick(id) }, role = Role.Tab).height(38.dp).padding(horizontal = 12.dp).semantics { selected = id == now }, Alignment.Center) { T(say.packName(id), Type.chip, if (id == now) t.bg else t.soft, lines = 1) }
        Row(Modifier.clip(RoundedCornerShape(12.dp)).press(hands.library).height(38.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Icons.Download, null, Modifier.size(17.dp), tint = t.ink); T(say.moreLuts, Type.chip, lines = 1) }
    }
}

/** Lo que va haciendo la ia, con el nombre del LUT que tiene entre manos. */
@Composable
private fun Thinking(a: Advice) = Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 22.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    if (!a.done) AlphaLoader(Modifier.size(46.dp)) else Icon(Icons.Aperture, null, Modifier.size(30.dp), tint = tones.soft)
    Column {
        T(if (a.done) say.noAdvice else if (a.scene.isEmpty()) say.suggesting else say.seen(a.scene.map(say::scene)), Type.label)
        if (!a.done) T(a.trying?.let { say.trying(say.lookName(it.id, it.name)) } ?: "", Type.small, tones.soft, Modifier.padding(top = 3.dp), lines = 1)
    }
}

/** La hoja de contactos: el mismo fotograma con cada LUT. El elegido lleva el aro a lápiz. */
@Composable
private fun Contacts(l: List<Look>, plate: Plate?, worn: Look?, rack: String, tips: Advice?, hands: LabHands) {
    val t = tones
    val tick = rememberTick()
    val state = rememberLazyListState()
    val on = worn?.id ?: "${Looks.BASE}/natural"
    LaunchedEffect(rack) { state.scrollToItem((l.indexOfFirst { it.id == on } - 1).coerceAtLeast(0)) }
    Column {
        LazyRow(Modifier.fillMaxWidth().background(Base), state) {
            itemsIndexed(l, { _, k -> k.id }) { i, k ->
                val picked = k.id == on
                val ring by animateFloatAsState(if (picked) 1f else 0f, tween(if (picked) 420 else 160), label = "ring")
                Contact(k, i, plate, Modifier.drawWithContent { drawContent(); if (ring > 0f) wax(t.accent, ring, i, 20f, 11f) }.clickable(role = Role.RadioButton) { tick(true); hands.wear(k) }.semantics { selected = picked })
            }
        }
        if (tips != null) T(if (tips.scene.isEmpty()) say.seenNothing else say.seen(tips.scene.map(say::scene)), Type.small, t.soft, Modifier.padding(horizontal = 18.dp).padding(top = 5.dp), lines = 1)
    }
}

/** Un fotograma de la hoja, con el nombre del LUT impreso en el borde como en la película de verdad. */
@Composable
internal fun Contact(k: Look, i: Int, plate: Plate?, modifier: Modifier = Modifier, wide: Dp = 128.dp) {
    val b by produceState<ImageBitmap?>(null, k.id, plate) { if (plate != null) value = withContext(Dispatchers.Default) { plate.image(if (k.id == "${Looks.BASE}/natural") null else k.mini) } }
    Column(modifier.width(wide).drawBehind { val n = (wide / 14.dp).roundToInt(); holes(size.height - 8.dp.toPx(), n) }.semantics(mergeDescendants = true) { contentDescription = say.lookName(k.id, k.name) }) {
        T(say.lookName(k.id, k.name), Type.num.copy(fontSize = 11.sp, lineHeight = 14.sp), Color(0xFFFF8A55), Modifier.padding(horizontal = 8.dp).padding(top = 3.dp).height(17.dp), lines = 1)
        Box(Modifier.padding(horizontal = 3.dp).fillMaxWidth().aspectRatio(1.55f).clip(RoundedCornerShape(3.dp)).background(Color.Black)) { b?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        Spacer(Modifier.height(11.dp))
    }
}

/** Con qué curva se grabó, por si el vídeo no lo dice o lo dice mal. */
@Composable
fun Curves(now: Gamma, told: Gamma?, pick: (Gamma) -> Unit, other: () -> Unit) = Column {
    val t = tones
    T(say.curveTitle, Type.title, modifier = Modifier.padding(horizontal = 18.dp))
    T(say.curveNote, Type.small, t.soft, Modifier.padding(horizontal = 18.dp).padding(top = 6.dp, bottom = 8.dp))
    for (g in listOf(Gamma.SLOG3_CINE, Gamma.SLOG3, Gamma.SLOG2, Gamma.HLG, Gamma.PLAIN)) Row2(if (g.log) g.title else say.curvePlain, if (g.log) g.gamut else say.curvePlainNote, { pick(g) }, if (g == told) Icons.Camera else Icons.Curve) { if (g == now) Icon(Icons.Check, null, Modifier.size(22.dp), tint = t.accentInk) }
    Row2(say.otherVideo, null, other, Icons.Film)
}

@Composable
fun LabDone(s: Bench.Printed, frame: ImageBitmap?, folder: String, open: () -> Unit, share: () -> Unit, back: () -> Unit, other: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    val t = tones
    TopBar(null, back)
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { frame?.let { Image(it, null, Modifier.fillMaxWidth().aspectRatio((s.clip.wide / s.clip.tall.toFloat()).coerceAtLeast(.8f)), contentScale = ContentScale.Crop) } }
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
        T(say.videoSaved, Type.title, modifier = Modifier.padding(horizontal = 6.dp))
        T(s.name, Type.label, modifier = Modifier.padding(horizontal = 6.dp).padding(top = 10.dp), lines = 2)
        T(say.videoSavedIn(folder) + ", " + sizeText(s.size), Type.body, t.soft, Modifier.padding(horizontal = 6.dp).padding(top = 2.dp, bottom = 22.dp))
        Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) { Quiet(say.shareVideo, share, Modifier.weight(1f)); Primary(say.openVideo, open, Modifier.weight(1f)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Quiet(say.keepEditing, back, Modifier.weight(1f)); Quiet(say.otherVideo, other, Modifier.weight(1f)) }
    }
}
