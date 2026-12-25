package app.alphareimagined.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.alphareimagined.core.say
import app.alphareimagined.data.Squeeze
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SUB = 4
/** Cuánto gira el anillo por cada marca, en partes de su ancho. */
private const val STEP = .235f

/**
 * El giro: va pegado al dedo, al soltarlo sigue con el impulso que llevaba y se frena justo en una marca, sin rebotar.
 * Avisa de cada raya que pasa bajo el índice, y de si es una marca con número.
 */
internal class Ring(at: Int, private val last: Int) {
    var pos by mutableFloatStateOf(at.toFloat()); private set
    var gliding by mutableStateOf(false); private set
    var passed: (strong: Boolean) -> Unit = {}
    var near: (Int) -> Unit = {}
    private var line = at * SUB
    private var mark = at

    private fun move(to: Float) {
        pos = to
        val now = (to * SUB).roundToInt().coerceIn(0, last * SUB)
        if (now != line) {
            // En un fotograma pueden pasar varias rayas: suena una vez, y manda la marca si la había.
            val from = minOf(line, now); val until = maxOf(line, now)
            val strong = (if (now > line) from + 1..until else from until until).any { it % SUB == 0 }
            line = now
            passed(strong)
        }
        val m = to.roundToInt().coerceIn(0, last)
        if (m != mark) { mark = m; near(m) }
    }

    /** Pasado el tope cede un poco, como una goma. */
    fun drag(by: Float) {
        val over = (pos < 0f && by < 0f) || (pos > last && by > 0f)
        move((pos + if (over) by * .3f else by).coerceIn(-.4f, last + .4f))
    }

    /** Dónde acabaría con ese impulso, en marcas por segundo. */
    fun landing(speed: Float) = (pos + speed.coerceIn(-MAX, MAX) * COAST).roundToInt().coerceIn(0, last)

    suspend fun glide(to: Int, speed: Float = 0f) {
        gliding = true
        try {
            animate(pos, to.toFloat(), speed.coerceIn(-MAX, MAX), spring(1f, 130f, .0008f)) { v, _ -> move(v.coerceIn(-.4f, last + .4f)) }
        } finally { gliding = false }
    }

    private companion object { const val MAX = 22f; const val COAST = .15f }
}

/** El anillo de un objetivo que se gira con el dedo. [near] va diciendo por qué marca pasa; [set], dónde se queda. */
@Composable
fun Dial(marks: List<String>, at: Int, name: String, modifier: Modifier = Modifier, near: (Int) -> Unit = {}, set: (Int) -> Unit) {
    val t = tones
    val tick = rememberTick()
    val click = rememberClick()
    val tm = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    val ring = remember(marks.size) { Ring(at, marks.lastIndex) }
    val done by rememberUpdatedState(set)
    var wide by remember { mutableFloatStateOf(1f) }
    // La marca elegida que aún no se ha guardado, por si se sale de la pantalla con el anillo girando.
    val due = remember { intArrayOf(-1) }
    val job = remember { arrayOfNulls<Job>(1) }
    ring.near = near
    ring.passed = { strong -> click(strong); if (strong) tick(false) }

    fun go(to: Int, speed: Float = 0f) {
        job[0]?.cancel()
        due[0] = to
        job[0] = scope.launch { ring.glide(to, speed); due[0] = -1; done(to) }
    }
    DisposableEffect(Unit) { onDispose { if (due[0] >= 0) done(due[0]) } }
    LaunchedEffect(at) { if (due[0] < 0 && ring.pos.roundToInt() != at) ring.glide(at) }

    Spacer(modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(18.dp)).onSizeChanged { wide = it.width.toFloat().coerceAtLeast(1f) }.semantics {
        contentDescription = name; stateDescription = marks[at]
        progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..marks.lastIndex.toFloat(), marks.size - 2)
        setProgress { go(it.roundToInt().coerceIn(0, marks.lastIndex)); true }
    }.pointerInput(ring) {
        detectTapGestures { p -> go((ring.pos + (p.x - size.width / 2f) / (size.width * STEP)).roundToInt().coerceIn(0, marks.lastIndex)) }
    }.draggable(
        rememberDraggableState { dx -> ring.drag(-dx / (wide * STEP)) }, Orientation.Horizontal,
        // Con el anillo en marcha, basta con poner el dedo para pararlo.
        startDragImmediately = ring.gliding,
        onDragStarted = { job[0]?.cancel() },
        onDragStopped = { v -> val speed = -v / (wide * STEP); go(ring.landing(speed), speed) },
    ).drawWithCache {
        // Todo lo que no cambia al girar se prepara una sola vez. En cada fotograma solo se coloca.
        val w = size.width; val h = size.height; val cx = w / 2
        val r = w * .56f; val turn = (PI / 180 * 24.5f).toFloat(); val half = (PI / 2).toFloat()
        val scaleH = h * .60f; val top = scaleH + 4.dp.toPx(); val rib = (PI / 180 * 3.1f).toFloat()
        val body = Brush.horizontalGradient(listOf(Color(0xFF070708), Color(0xFF222325), Color(0xFF3C3E41), Color(0xFF292A2C), Color(0xFF0A0A0B)))
        val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = .16f), Color.Transparent), 0f, 4.dp.toPx())
        val shade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .5f), Color.Transparent, Color.Black.copy(alpha = .45f)), top, h)
        val sheen = Brush.horizontalGradient(listOf(Color(0xFF4A4C4F), Color(0x004A4C4F)), 0f, 1f)
        val texts = marks.map { tm.measure(it, Type.num.copy(fontSize = 15.sp), softWrap = false) }
        onDrawBehind {
            val p = ring.pos
            drawRect(body)
            drawRect(rim, size = Size(w, 4.dp.toPx()))
            for (i in 0..marks.lastIndex * SUB) {
                val a = (i / SUB.toFloat() - p) * turn
                if (a < -half || a > half) continue
                val x = cx + r * sin(a); val c = cos(a); val major = i % SUB == 0
                val base = if (i / SUB.toFloat() <= p + .02f) t.accent else Color.White
                drawLine(base.copy(alpha = c * (if (major) 1f else .45f)), Offset(x, scaleH - scaleH * (if (major) .26f else .14f)), Offset(x, scaleH), (if (major) 2.2f else 1.3f).dp.toPx() * (.35f + .65f * c))
                if (major && c > .15f) {
                    val l = texts[i / SUB]
                    scale(c, 1f, Offset(x, 0f)) { drawText(l, base.copy(alpha = c), Offset(x - l.size.width / 2, scaleH * .47f - l.size.height / 2)) }
                }
            }
            drawRect(Color.Black.copy(alpha = .8f), Offset(0f, scaleH + 1.dp.toPx()), Size(w, h - scaleH))
            var a = -half - (p * turn) % rib
            while (a < half) {
                val x1 = cx + r * sin(a.coerceIn(-half, half)); val x2 = cx + r * sin((a + rib * .62f).coerceIn(-half, half)); val c = cos((a + rib * .3f).coerceIn(-half, half))
                if (x2 > 0 && x1 < w) {
                    val thick = (x2 - x1).coerceAtLeast(.5f)
                    drawRect(Color(0xFF1B1C1D), Offset(x1, top), Size(thick, h - top))
                    withTransform({ translate(x1, top); scale(thick, 1f, Offset.Zero) }) { drawRect(sheen, Offset.Zero, Size(1f, h - top), alpha = c.coerceIn(0f, 1f)) }
                }
                a += rib
            }
            drawRect(shade, Offset(0f, top), Size(w, h - top))
            drawRect(t.accent, Offset(cx - 1.6.dp.toPx(), 0f), Size(3.2.dp.toPx(), 10.dp.toPx()))
        }
    })
}

/** Compresión de los JPG: el anillo, lo que ocuparía tu última foto y un trozo suyo a tamaño real. */
@Composable
fun Compression(quality: Int, sample: Squeeze.Sample?, set: (Int) -> Unit) {
    val t = tones
    // Mientras gira, el texto y el recorte van diciendo por dónde pasa.
    var shown by remember(quality) { mutableIntStateOf(quality) }
    // Los niveles se calculan todos de antemano, empezando por el elegido: así al girar no hay que esperar a ninguno.
    val looks by produceState(emptyMap<Int, Pair<Long, Bitmap>>(), sample) {
        val s = sample ?: return@produceState
        for (q in listOf(quality) + (Squeeze.STEPS - quality)) value = value + (q to withContext(Dispatchers.Default) { s.at(q) }.let { it.size to it.crop })
    }
    val marks = remember(say) { Squeeze.STEPS.map { if (it == Squeeze.ORIGINAL) say.original else "$it" } }
    fun note(q: Int) = if (q == Squeeze.ORIGINAL) say.compressionOff else say.compressionOn(q)
    fun last(q: Int) = if (sample == null) "" else if (q == Squeeze.ORIGINAL) say.lastPhoto(sizeText(sample.size)) else looks[q]?.let { say.lastPhotoAt(sizeText(sample.size), sizeText(it.first)) }.orEmpty()
    fun widest(q: Int) = if (sample == null || q == Squeeze.ORIGINAL) last(q) else say.lastPhotoAt(sizeText(sample.size), sizeText(sample.size))
    Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Lead(Icons.Squeeze)
            Column(Modifier.weight(1f)) {
                T(say.compression, Type.label)
                // Ocupa siempre lo que el más largo: así el anillo no se mueve bajo el dedo al cambiar el texto.
                Box {
                    for (q in listOf(Squeeze.ORIGINAL, Squeeze.STEPS[1])) Words(note(q), widest(q), q, Modifier.alpha(0f).clearAndSetSemantics {})
                    Words(note(shown), last(shown), shown)
                }
            }
            if (sample != null) Box(Modifier.padding(start = 12.dp).size(68.dp).clip(RoundedCornerShape(14.dp))) {
                (looks[shown] ?: looks[quality])?.second?.let { Image(remember(it) { it.asImageBitmap() }, say.compressionCrop, Modifier.size(68.dp), contentScale = ContentScale.None) }
            }
        }
        Dial(marks, Squeeze.STEPS.indexOf(quality).coerceAtLeast(0), say.compression, Modifier.padding(top = 12.dp), { shown = Squeeze.STEPS[it] }) { set(Squeeze.STEPS[it]) }
    }
}

@Composable
private fun Words(note: String, last: String, q: Int, modifier: Modifier = Modifier) = Column(modifier.padding(top = 2.dp)) {
    T(note, Type.small, tones.soft)
    if (last.isNotEmpty()) T(last, Type.small, if (q == Squeeze.ORIGINAL) tones.soft else tones.accentInk, Modifier.padding(top = 2.dp))
}
