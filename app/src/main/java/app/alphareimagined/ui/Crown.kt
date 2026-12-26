package app.alphareimagined.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.alphareimagined.core.say
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Un ajuste del dial: entre qué se elige y qué hay puesto. [note] lo explica; si es fijo, dice por qué. */
class Notch(val id: String, val icon: ImageVector, val name: String, val marks: List<String>, val at: Int, val note: String? = null, val set: (Int) -> Unit = {})

private const val DEG = (180 / PI).toFloat()

/** Dónde cae cada marca, en grados. Las palabras largas ocupan más arco que las cortas. */
internal class Spread(widths: List<Float>, radius: Float, gap: Float) {
    private val at = FloatArray(widths.size)
    init { for (i in 1 until widths.size) at[i] = at[i - 1] + ((widths[i - 1] + widths[i]) / 2 + gap) / radius * DEG }
    val last = at.lastIndex

    /** Grados en la posición [p]. Entre dos marcas, y un poco más allá de las puntas, sigue la proporción. */
    fun angle(p: Float): Float {
        if (last <= 0) return p * 24f
        val i = floor(p).toInt().coerceIn(0, last - 1)
        return at[i] + (at[i + 1] - at[i]) * (p - i)
    }
    /** Cuánto gira una marca ahí. */
    fun step(p: Float): Float { if (last <= 0) return 24f; val i = floor(p).toInt().coerceIn(0, last - 1); return (at[i + 1] - at[i]).coerceAtLeast(1f) }
    fun nearest(a: Float) = at.indices.minByOrNull { abs(at[it] - a) } ?: 0
}

/** Una de las dos coronas: su giro, lo que tiene pendiente de guardar y el movimiento que lleva. */
private class Turn(val ring: Ring) { var job: Job? = null; var due = -1; var put: (Int) -> Unit = {} }

/**
 * El dial de arriba de la cámara, visto como al cogerla. Son dos coronas: la de dentro elige el ajuste y la de fuera, su
 * valor. La marca naranja señala lo que está puesto. Deja a la vista la imagen, para ver el efecto mientras se gira.
 * Con [whole] se ve de canto a canto, sin salirse por los lados: es para ponerlo encima de una imagen.
 */
@Composable
fun Crown(items: List<Notch>, shut: () -> Unit, modifier: Modifier = Modifier, start: String? = null, whole: Boolean = false) {
    if (items.isEmpty()) return
    val t = tones
    val tick = rememberTick(); val click = rememberClick()
    val scope = rememberCoroutineScope()
    val tm = rememberTextMeasurer()
    var chosen by rememberSaveable { mutableStateOf(start ?: items.first().id) }
    val on = items.indexOfFirst { it.id == chosen }.coerceAtLeast(0)
    val item = items[on]
    val ids = items.map { it.id }

    val inner = remember(ids) { Turn(Ring(on, items.lastIndex)) }
    val outer = key(item.id, item.marks) { remember { Turn(Ring(item.at.coerceIn(0, item.marks.lastIndex.coerceAtLeast(0)), item.marks.lastIndex.coerceAtLeast(0))) } }
    SideEffect { outer.put = item.set }
    val snap: (Boolean) -> Unit = { strong -> if (strong) { click(true); tick(false) } }
    inner.ring.passed = snap; outer.ring.passed = snap
    inner.ring.near = { i -> chosen = ids[i] }

    fun go(turn: Turn, to: Int, speed: Float = 0f) {
        turn.job?.cancel()
        turn.due = to
        turn.job = scope.launch { turn.ring.glide(to, speed); turn.due = -1; turn.put(to) }
    }
    // Si se cambia de ajuste o se cierra con la corona aún girando, vale lo que se había elegido.
    DisposableEffect(outer) { onDispose { if (outer.due >= 0) { outer.put(outer.due); outer.due = -1 } } }
    LaunchedEffect(outer, item.at) { if (outer.due < 0 && outer.ring.pos.roundToInt() != item.at) outer.ring.glide(item.at) }

    // Al cambiar de ajuste, sus valores se abren en abanico desde la marca.
    val fan = remember(outer) { Animatable(0f) }
    LaunchedEffect(fan) { fan.animateTo(1f, spring(.78f, 420f)) }

    val painters = items.map { rememberVectorPainter(it.icon) }
    BoxWithConstraints(modifier.fillMaxWidth(), Alignment.TopCenter) {
        val wide = minOf(maxWidth, 460.dp)
        val r = wide * if (whole) .5f else .66f; val top = 20.dp; val rim = 62.dp; val band = 60.dp
        val tall = top + rim + band + 102.dp
        // Dónde cae cada marca, el mismo reparto para el dibujo y para el dedo.
        val d = LocalDensity.current
        val valueAt = with(d) { (r - rim * .47f).toPx() }; val iconAt = with(d) { (r - rim - band * .5f).toPx() }
        val texts = remember(item.marks, tm) { item.marks.map { tm.measure(it, Type.label.copy(fontSize = 16.5.sp), softWrap = false, maxLines = 1) } }
        val values = remember(texts, valueAt) { Spread(texts.map { it.size.width.toFloat() }, valueAt, with(d) { 26.dp.toPx() }) }
        val icons = remember(ids, iconAt) { Spread(ids.map { with(d) { 24.dp.toPx() } }, iconAt, with(d) { 26.dp.toPx() }) }
        // Al girar la de dentro va cambiando la de fuera: el gesto no se puede reiniciar por eso.
        val live by rememberUpdatedState(Triple(outer, values, icons to inner))
        Box(Modifier.width(wide).height(tall).clipToBounds()) {
            Spacer(
                Modifier.matchParentSize().pointerInput(r) {
                    val c = Offset(size.width / 2f, (top + r).toPx()); val far = r.toPx()
                    fun bearing(p: Offset) = atan2(p.x - c.x, c.y - p.y) * DEG
                    awaitEachGesture {
                        val first = awaitFirstDown()
                        val away = hypot(first.position.x - c.x, first.position.y - c.y)
                        val (turn, spread) = when { away > far + 14.dp.toPx() -> return@awaitEachGesture; away > far - rim.toPx() -> live.first to live.second; away > far - (rim + band).toPx() -> live.third.second to live.third.first; else -> return@awaitEachGesture }
                        first.consume()
                        val moving = turn.ring.gliding
                        turn.job?.cancel()
                        val track = VelocityTracker(); var last = bearing(first.position); var gone = 0f
                        track.addPosition(first.uptimeMillis, Offset(0f, 0f))
                        while (true) {
                            val e = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                            val now = bearing(e.position); val by = now - last; last = now; gone += by
                            // La corona va pegada al dedo: gira lo mismo que él alrededor del centro.
                            if (by != 0f) turn.ring.drag(-by / spread.step(turn.ring.pos))
                            track.addPosition(e.uptimeMillis, Offset(gone, 0f)); e.consume()
                            if (!e.pressed) break
                        }
                        // Sin apenas moverse es un toque: va a la marca que hay debajo, o para la que venía girando.
                        val to = if (abs(gone) < 1.6f && !moving) spread.nearest(spread.angle(turn.ring.pos) + last) else null
                        if (to != null) go(turn, to) else { val v = -track.calculateVelocity().x / spread.step(turn.ring.pos); go(turn, turn.ring.landing(v), v) }
                    }
                }.drawWithCache {
                    val c = Offset(size.width / 2, (top + r).toPx()); val far = r.toPx()
                    val hub = far - (rim + band).toPx()
                    val metal = Brush.radialGradient(0f to Color(0xFF1A1B1D), .74f to Color(0xFF1D1E20), .765f to Color(0xFF2B2D30), .93f to Color(0xFF232527), 1f to Color(0xFF17181A), center = c, radius = far)
                    val inset = Brush.radialGradient(0f to Color(0xFF161719), .86f to Color(0xFF1A1B1D), 1f to Color(0xFF101112), center = c, radius = far - rim.toPx())
                    val cap = Brush.radialGradient(0f to Color(0xFF2E3033), .9f to Color(0xFF26282A), 1f to Color(0xFF1C1D1F), center = c, radius = hub)
                    val glow = Brush.radialGradient(listOf(t.accent.copy(alpha = .20f), Color.Transparent), Offset(c.x, c.y - valueAt), rim.toPx() * .47f)
                    val s = 24.dp.toPx(); val tooth = 1.6.dp.toPx(); val deep = 7.dp.toPx()
                    onDrawBehind {
                        val vp = outer.ring.pos; val sp = inner.ring.pos
                        val va = values.angle(vp); val sa = icons.angle(sp); val open = fan.value
                        drawCircle(metal, far, c)
                        // El moleteado del canto gira con la corona de fuera.
                        teeth(c, far, deep, tooth, 2.2f, va)
                        drawCircle(glow, rim.toPx() * .47f, Offset(c.x, c.y - valueAt))
                        drawCircle(Color.Black.copy(alpha = .55f), far - rim.toPx(), c, style = Stroke(2.dp.toPx()))
                        drawCircle(inset, far - rim.toPx() - 1.dp.toPx(), c)
                        for (i in texts.indices) {
                            val a = (values.angle(i.toFloat()) - va) * (.35f + .65f * open)
                            if (abs(a) > 84f) continue
                            val near = (1 - abs(i - vp)).coerceIn(0f, 1f)
                            val l = texts[i]
                            // El elegido crece un poco al llegar a la marca.
                            rotate(a, c) { scale(1f + .16f * near, Offset(c.x, c.y - valueAt)) { drawText(l, Color.White.copy(alpha = ((.62f + .38f * near) * open * (1 - (abs(a) / 84f).let { it * it * .7f })).coerceIn(0f, 1f)), Offset(c.x - l.size.width / 2, c.y - valueAt - l.size.height / 2)) } }
                        }
                        for (i in items.indices) {
                            val a = icons.angle(i.toFloat()) - sa
                            if (abs(a) > 88f) continue
                            val near = (1 - abs(i - sp)).coerceIn(0f, 1f)
                            rotate(a, c) { translate(c.x - s / 2, c.y - iconAt - s / 2) { with(painters[i]) { draw(Size(s, s), alpha = .55f + .45f * near, colorFilter = ColorFilter.tint(lerp(Color.White, t.accent, near))) } } }
                        }
                        drawCircle(Color.Black.copy(alpha = .55f), hub + 1.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                        drawCircle(cap, hub, c)
                        drawCircle(Color.White.copy(alpha = .10f), hub - 1.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                        // La marca fija del cuerpo, que muerde el canto.
                        drawPath(Path().apply { val w = 7.dp.toPx(); moveTo(c.x - w, c.y - far - 12.dp.toPx()); lineTo(c.x + w, c.y - far - 12.dp.toPx()); lineTo(c.x, c.y - far + 5.dp.toPx()); this.close() }, t.accent)
                    }
                },
            )
            // Lo que se está girando, escrito en el centro.
            Column(Modifier.align(Alignment.TopCenter).padding(top = top + rim + band + 18.dp).width(r - rim - band + 70.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                AnimatedContent(item.name to item.note, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }, label = "name", contentAlignment = Alignment.TopCenter) { (name, note) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        T(name, Type.head.copy(textAlign = TextAlign.Center), Color.White, lines = 1)
                        if (note != null) T(note, Type.small.copy(fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center), t.soft, Modifier.padding(top = 2.dp), lines = 3)
                    }
                }
            }
            // Para quien usa un lector de pantalla, dos controles deslizantes.
            Reader(say.shootOptions, item.name, on, items.lastIndex, Modifier.align(Alignment.TopCenter).padding(top = top + rim).height(band)) { go(inner, it) }
            if (item.marks.isNotEmpty()) Reader(item.name, item.marks[item.at.coerceIn(item.marks.indices)], item.at, item.marks.lastIndex, Modifier.align(Alignment.TopCenter).padding(top = top).height(rim)) { go(outer, it) }
            IconBtn(Icons.Down, say.close, shut, Modifier.align(Alignment.TopEnd), tint = if (whole) Color.White else t.soft, bg = if (whole) Color.Black.copy(alpha = .45f) else Color.Transparent)
        }
    }
}

private fun DrawScope.teeth(c: Offset, r: Float, deep: Float, thick: Float, step: Float, turned: Float) {
    var a = -90f + (-turned % step)
    while (a < 90f) { rotate(a, c) { drawLine(Color.Black.copy(alpha = .5f), Offset(c.x, c.y - r + 1f), Offset(c.x, c.y - r + deep), thick); drawLine(Color.White.copy(alpha = .13f), Offset(c.x + thick, c.y - r + 1f), Offset(c.x + thick, c.y - r + deep), thick * .5f) }; a += step }
}

@Composable
private fun Reader(name: String, value: String, at: Int, last: Int, modifier: Modifier, go: (Int) -> Unit) = Spacer(modifier.fillMaxWidth().semantics {
    contentDescription = name; stateDescription = value
    if (last > 0) { progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..last.toFloat(), last - 1); setProgress { go(it.roundToInt().coerceIn(0, last)); true } }
})
