package app.alphareimagined.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.alphareimagined.core.say
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/** Cuánto gira la palanca del zoom hasta el tope. */
private const val THROW = 26f

/**
 * El disparador de la ZV-E10 visto desde arriba, con la palanca W/T del zoom alrededor. La palanca se lleva a un lado y
 * vuelve sola al soltarla, como la de verdad. En vídeo, el botón graba.
 */
@Composable
fun Release(
    movie: Boolean, rolling: Boolean, zoom: Boolean, modifier: Modifier = Modifier, width: Dp = 156.dp,
    down: () -> Unit, up: () -> Unit, pull: (Int) -> Unit,
) {
    val t = tones
    val tick = rememberTick()
    val tm = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }
    val sink by animateFloatAsState(if (held) 1f else 0f, spring(.7f, 1400f), label = "sink")
    val roll by animateFloatAsState(if (rolling) 1f else 0f, spring(.8f, 420f), label = "roll")
    val film by animateFloatAsState(if (movie) 1f else 0f, spring(.9f, 420f), label = "film")
    val lever = remember { Animatable(0f) }
    val zooms by rememberUpdatedState(zoom)
    val press by rememberUpdatedState(down); val lift by rememberUpdatedState(up); val turn by rememberUpdatedState(pull)
    val name = if (!movie) say.shutterButton else if (rolling) say.stopRecording else say.startRecording

    Canvas(modifier.size(width).semantics {
        contentDescription = name; role = Role.Button
        onClick { press(); lift(); true }
        if (zooms) customActions = listOf(CustomAccessibilityAction(say.zoomIn) { turn(1); turn(0); true }, CustomAccessibilityAction(say.zoomOut) { turn(-1); turn(0); true })
    }.pointerInput(Unit) {
        awaitEachGesture {
            val first = awaitFirstDown()
            val c = Offset(size.width / 2f, size.height / 2f)
            first.consume()
            if ((first.position - c).getDistance() < size.width * CAP * 1.12f || !zooms) {
                held = true; tick(true); press()
                try { do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }) } finally { held = false; lift() }
            } else {
                // En la palanca: a la derecha acerca, a la izquierda aleja.
                var way = 0
                try {
                    do {
                        val e = awaitPointerEvent()
                        val p = e.changes.first()
                        val a = ((p.position.x - first.position.x) / (size.width * .30f) * THROW).coerceIn(-THROW, THROW)
                        scope.launch { lever.snapTo(a) }
                        val now = if (abs(a) < THROW * .35f) 0 else if (a > 0) 1 else -1
                        if (now != way) { way = now; if (now != 0) tick(false); turn(now) }
                        e.changes.forEach { it.consume() }
                    } while (e.changes.any { it.pressed })
                } finally {
                    if (way != 0) turn(0)
                    scope.launch { lever.animateTo(0f, spring(.42f, 900f)) }
                }
            }
        }
    }) {
        val c = center; val u = size.width
        // El hueco del cuerpo donde encaja todo.
        drawCircle(Brush.radialGradient(listOf(Color(0xFF050506), Color(0xFF151617)), c, u * .47f), u * .47f, c)
        drawCircle(Color.White.copy(alpha = .07f), u * .47f, c, style = Stroke(1.dp.toPx()))
        rotate(-lever.value, c) { collar(c, u, zoom) }
        if (zoom) for ((mark, x) in listOf("W" to -1, "T" to 1)) {
            val l = tm.measure(mark, Type.num.copy(fontSize = 12.sp))
            val a = PI / 2 - x * PI * .23
            val lit = (lever.value / THROW * x).coerceIn(0f, 1f)
            drawText(l, androidx.compose.ui.graphics.lerp(Color(0xFF8E9195), t.accent, lit), Offset(c.x + (cos(a) * u * .425).toFloat() - l.size.width / 2, c.y + (sin(a) * u * .425).toFloat() - l.size.height / 2))
        }
        cap(c, u * CAP * (1 - .035f * sink), sink)
        // Lo que hace: un aro para la foto, un punto que se vuelve cuadrado al grabar para el vídeo.
        if (film < 1f) drawCircle(t.accent.copy(alpha = 1 - film), u * .150f * (1 - .035f * sink), c, style = Stroke(2.6.dp.toPx()))
        if (film > 0f) {
            val s = u * .088f * (1 - .18f * roll)
            drawRoundRect(t.accent.copy(alpha = film), Offset(c.x - s, c.y - s), Size(s * 2, s * 2), CornerRadius(s * (1 - .72f * roll)))
        }
    }
}

private const val CAP = .235f

/** El aro giratorio, con su lengüeta hacia quien dispara. */
private fun DrawScope.collar(c: Offset, u: Float, zoom: Boolean) {
    val r = u * .335f
    if (zoom) {
        // La lengüeta sobresale hacia abajo, que es hacia ti con la cámara en la mano.
        val w = u * .125f; val top = c.y + r * .62f; val h = u * .225f
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3A3C3F), Color(0xFF7C8084), Color(0xFF3A3C3F)), top, top + h), Offset(c.x - w / 2, top), Size(w, h), CornerRadius(w * .36f))
        for (i in 0..2) { val y = top + h * (.64f + i * .105f); drawLine(Color.Black.copy(alpha = .55f), Offset(c.x - w * .28f, y), Offset(c.x + w * .28f, y), u * .008f, StrokeCap.Round) }
    }
    drawCircle(Brush.sweepGradient(listOf(Color(0xFF3B3D40), Color(0xFF1A1B1C), Color(0xFF4A4D50), Color(0xFF222325), Color(0xFF3B3D40)), c), r, c)
    drawCircle(Color.Black.copy(alpha = .6f), r, c, style = Stroke(u * .006f))
    drawCircle(Color.White.copy(alpha = .16f), r * .985f, c, style = Stroke(u * .005f))
    val n = 72
    for (i in 0 until n) {
        val a = 2 * PI * i / n; val x = cos(a).toFloat(); val y = sin(a).toFloat()
        drawLine(Color.Black.copy(alpha = .5f), Offset(c.x + x * r * .87f, c.y + y * r * .87f), Offset(c.x + x * r * .975f, c.y + y * r * .975f), u * .0075f)
    }
}

/** El botón: metal torneado, con el centro hundido para el dedo. */
private fun DrawScope.cap(c: Offset, r: Float, sink: Float) {
    drawCircle(Color.Black.copy(alpha = .55f), r * 1.13f, c + Offset(0f, r * (.10f - .07f * sink)))
    drawCircle(Brush.linearGradient(listOf(Color(0xFFF2F3F4), Color(0xFF8D9094)), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), r * 1.04f, c)
    drawCircle(Brush.sweepGradient(0f to Color(0xFFDFE1E3), .13f to Color(0xFFB3B6B9), .27f to Color(0xFFECEDEE), .5f to Color(0xFFBDC0C3), .64f to Color(0xFFF0F1F2), .8f to Color(0xFFAEB1B5), 1f to Color(0xFFDFE1E3), center = c), r * .965f, c)
    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = .20f + .10f * sink), Color.Black.copy(alpha = .03f), Color.White.copy(alpha = .10f)), c + Offset(0f, -r * .15f), r), r * .965f, c)
}
