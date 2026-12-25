package app.alphareimagined.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** El anillo de un objetivo que se gira con el dedo y encaja en cada marca con un clic. */
@Composable
fun Dial(marks: List<String>, at: Int, name: String, modifier: Modifier = Modifier, set: (Int) -> Unit) {
    val t = tones
    val tick = rememberTick()
    val tm = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    val pos = remember { Animatable(at.toFloat()) }
    var click by remember { mutableIntStateOf(at) }
    val done by rememberUpdatedState(set)
    LaunchedEffect(at) { if (!pos.isRunning && pos.value.roundToInt() != at) pos.animateTo(at.toFloat(), spring(.8f, 300f)) }
    LaunchedEffect(pos.value.roundToInt()) { pos.value.roundToInt().let { if (it != click) { click = it; tick(false) } } }
    fun settle(to: Int) = scope.launch { pos.animateTo(to.coerceIn(0, marks.lastIndex).toFloat(), spring(.72f, 420f)); done(pos.value.roundToInt()) }

    Canvas(modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(18.dp)).semantics {
        contentDescription = name; stateDescription = marks[at]
        progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..marks.lastIndex.toFloat(), marks.size - 2)
        setProgress { settle(it.roundToInt()); true }
    }.pointerInput(marks.size) {
        val step = size.width * .235f
        detectHorizontalDragGestures(onDragEnd = { settle(pos.value.roundToInt()) }, onDragCancel = { settle(pos.value.roundToInt()) }) { c, dx ->
            c.consume(); scope.launch { pos.snapTo((pos.value - dx / step).coerceIn(-.35f, marks.lastIndex + .35f)) }
        }
    }.pointerInput(marks.size) {
        detectTapGestures { p -> settle((pos.value + (p.x - size.width / 2f) / (size.width * .235f)).roundToInt()) }
    }) {
        val w = size.width; val h = size.height; val cx = w / 2
        val r = w * .56f; val turn = (PI / 180 * 24.5f).toFloat(); val p = pos.value
        fun x(a: Float) = cx + r * sin(a)
        val scaleH = h * .60f
        drawRect(Brush.horizontalGradient(listOf(Color(0xFF070708), Color(0xFF222325), Color(0xFF3C3E41), Color(0xFF292A2C), Color(0xFF0A0A0B))), size = Size(w, h))
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .16f), Color.Transparent), 0f, 4.dp.toPx()), size = Size(w, 4.dp.toPx()))
        for (i in 0..marks.lastIndex * SUB) {
            val a = (i / SUB.toFloat() - p) * turn
            if (a < -PI / 2 || a > PI / 2) continue
            val c = cos(a); val major = i % SUB == 0; val passed = i / SUB.toFloat() <= p + .02f
            val col = (if (passed) t.accent else Color.White).copy(alpha = c * (if (major) 1f else .45f))
            drawLine(col, Offset(x(a), scaleH - scaleH * (if (major) .26f else .14f)), Offset(x(a), scaleH), (if (major) 2.2f else 1.3f).dp.toPx() * (.35f + .65f * c))
            if (major && c > .15f) {
                val l = tm.measure(marks[i / SUB], Type.num.copy(fontSize = 15.sp), softWrap = false)
                scale(c, 1f, Offset(x(a), 0f)) { drawText(l, (if (passed) t.accent else Color.White).copy(alpha = c), Offset(x(a) - l.size.width / 2, scaleH * .47f - l.size.height / 2)) }
            }
        }
        val top = scaleH + 4.dp.toPx()
        drawRect(Color.Black.copy(alpha = .8f), Offset(0f, scaleH + 1.dp.toPx()), Size(w, h - scaleH))
        val rib = (PI / 180 * 3.1f).toFloat()
        var a = -(PI / 2).toFloat() - (p * turn) % rib
        while (a < PI / 2) {
            val x1 = x(a.coerceIn(-1.57f, 1.57f)); val x2 = x((a + rib * .62f).coerceIn(-1.57f, 1.57f)); val c = cos((a + rib * .3f).coerceIn(-1.57f, 1.57f))
            if (x2 > 0 && x1 < w) drawRect(Brush.horizontalGradient(listOf(Color(0xFF4A4C4F).copy(alpha = c), Color(0xFF1B1C1D)), x1, x2 + .1f), Offset(x1, top), Size((x2 - x1).coerceAtLeast(.5f), h - top))
            a += rib
        }
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .5f), Color.Transparent, Color.Black.copy(alpha = .45f)), top, h), Offset(0f, top), Size(w, h - top))
        drawRect(t.accent, Offset(cx - 1.6.dp.toPx(), 0f), Size(3.2.dp.toPx(), 10.dp.toPx()))
    }
}

private const val SUB = 4

/** Compresión de los JPG: el anillo, lo que ocuparía tu última foto y un trozo suyo a tamaño real. */
@Composable
fun Compression(quality: Int, sample: Squeeze.Sample?, set: (Int) -> Unit) {
    val t = tones
    val look by produceState<Pair<Long, Bitmap>?>(null, sample, quality) {
        val s = sample ?: return@produceState
        delay(60)
        value = withContext(Dispatchers.Default) { s.at(quality) }.let { it.size to it.crop }
    }
    Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Lead(Icons.Squeeze)
            Column(Modifier.weight(1f)) {
                T(say.compression, Type.label)
                T(if (quality == Squeeze.ORIGINAL) say.compressionOff else say.compressionOn(quality), Type.small, t.soft, Modifier.padding(top = 2.dp))
                val l = look
                if (sample != null && l != null) T(if (quality == Squeeze.ORIGINAL) say.lastPhoto(sizeText(sample.size)) else say.lastPhotoAt(sizeText(sample.size), sizeText(l.first)), Type.small, if (quality == Squeeze.ORIGINAL) t.soft else t.accentInk, Modifier.padding(top = 2.dp))
            }
            look?.second?.let { Box(Modifier.padding(start = 12.dp).size(68.dp).clip(RoundedCornerShape(14.dp))) { Image(remember(it) { it.asImageBitmap() }, say.compressionCrop, Modifier.size(68.dp), contentScale = ContentScale.None) } }
        }
        Dial(Squeeze.STEPS.map { if (it == Squeeze.ORIGINAL) say.original else "$it" }, Squeeze.STEPS.indexOf(quality).coerceAtLeast(0), say.compression, Modifier.padding(top = 12.dp)) { set(Squeeze.STEPS[it]) }
    }
}
