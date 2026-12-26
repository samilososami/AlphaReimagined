package app.alphareimagined.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.alphareimagined.core.Sights
import app.alphareimagined.core.Focus
import app.alphareimagined.core.Knob
import app.alphareimagined.core.Mark
import app.alphareimagined.core.Panel
import app.alphareimagined.core.Value
import app.alphareimagined.core.say

/**
 * Dónde enfoca la cámara, encima de la imagen. Con [marks] son sus propios recuadros; si no los manda, los de la zona que
 * tiene puesta. En reposo se ven tenues, porque es hacia donde va a mirar; al enfocar se encienden.
 *
 * [ratio] es la proporción de la imagen, [touched] el punto que se ha tocado y [held] si se está apretando a medias.
 */
@Composable
fun Reticle(p: Panel, marks: List<Mark>, ratio: Float, touched: Offset?, held: Boolean, modifier: Modifier = Modifier) {
    val t = tones
    if (p.manualFocus && touched == null) return
    val own = marks.isNotEmpty()
    val area = p[Knob.AREA]?.now
    // Con la zona ancha la cámara no enseña nada hasta que se le pide que enfoque.
    val wide = area?.toInt() == 1 || area?.toInt() == 0x201
    val list = if (own) marks else Sights.of(area, touched?.x ?: .5f, touched?.y ?: .5f).ifEmpty { if (touched != null || held) Sights.of(0x102, touched?.x ?: .5f, touched?.y ?: .5f) else emptyList() }
    val busy = held || p.focus != Focus.NONE || touched != null
    val seen by animateFloatAsState(if (busy) 1f else if (wide && !own) 0f else .5f, tween(180), label = "seen")
    val lock by animateFloatAsState(if (p.focus == Focus.LOCKED) 1f else 0f, spring(.5f, 700f), label = "lock")
    val follows = p[Knob.FOCUS]?.now == 0x8004L
    val beat = if (held || (follows && p.focus == Focus.LOCKED)) rememberInfiniteTransition(label = "beat").animateFloat(0f, 1f, infiniteRepeatable(tween(if (follows) 520 else 260), RepeatMode.Reverse), label = "b") else null
    // No ha podido: niega con la cabeza.
    val shake = remember { Animatable(0f) }
    LaunchedEffect(p.focus == Focus.FAILED) { if (p.focus == Focus.FAILED) for (x in listOf(1f, -1f, .6f, -.4f, 0f)) shake.animateTo(x, tween(55)) }
    Canvas(modifier) {
        if (seen <= 0f) return@Canvas
        val w = minOf(size.width, size.height * ratio); val h = w / ratio
        val left = (size.width - w) / 2; val top = (size.height - h) / 2
        val thin = 1.7.dp.toPx(); val seeking = held && p.focus != Focus.LOCKED && p.focus != Focus.FAILED
        val pulse = beat?.value ?: 0f
        for ((i, m) in list.withIndex()) {
            val on = if (own) m.focus == Focus.LOCKED else p.focus == Focus.LOCKED && i == 0
            // Al enfocar se cierra un poco sobre el sujeto; mientras busca, respira. En continuo no llega a pararse del todo.
            val k = 1f + (if (on) -.07f * lock + (if (follows) .025f * pulse else 0f) else if (seeking) .05f * pulse else 0f)
            val c = Offset(left + m.x * w + shake.value * 6.dp.toPx(), top + m.y * h); val x = m.w * w / 2 * k; val y = m.h * h / 2 * k
            val tint = if (on) t.accent else Color.White.copy(alpha = if (p.focus == Focus.FAILED) .72f else if (i > 0 && !own) .45f else .95f)
            val path = Path()
            if (m.cross) { path.moveTo(c.x - x, c.y); path.lineTo(c.x + x, c.y); path.moveTo(c.x, c.y - y); path.lineTo(c.x, c.y + y) }
            else {
                // Las esquinas; enfocado, los lados casi se juntan.
                val e = minOf(minOf(x, y) * (if (on) .9f else .5f), 26.dp.toPx()); val r = minOf(e * .45f, 5.dp.toPx())
                for (a in listOf(-1, 1)) for (b in listOf(-1, 1)) {
                    path.moveTo(c.x + a * x, c.y + b * (y - e)); path.lineTo(c.x + a * x, c.y + b * (y - r))
                    path.quadraticTo(c.x + a * x, c.y + b * y, c.x + a * (x - r), c.y + b * y); path.lineTo(c.x + a * (x - e), c.y + b * y)
                }
            }
            drawPath(path, Color.Black.copy(alpha = .32f * seen), style = Stroke(thin * 2.3f, cap = StrokeCap.Round))
            drawPath(path, tint.copy(alpha = tint.alpha * seen), style = Stroke(if (on) thin * 1.35f else thin, cap = StrokeCap.Round))
        }
    }
}

/** Con qué enfoca: el modo y la zona, como en una esquina de la pantalla de la cámara. Al tocarlo se cambia en el dial. */
@Composable
fun FocusTag(p: Panel, modifier: Modifier = Modifier, open: (Knob) -> Unit) {
    val mode = p[Knob.FOCUS]?.now?.takeIf { Value.named(Knob.FOCUS, it) } ?: return
    val area = p[Knob.AREA]?.now?.takeIf { !p.manualFocus && Value.named(Knob.AREA, it) }
    val words = listOfNotNull(Value.text(Knob.FOCUS, mode), area?.let { Value.text(Knob.AREA, it) })
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = .58f)).press({ open(if (p.manualFocus) Knob.FOCUS else Knob.AREA) }).heightIn(min = 32.dp).padding(horizontal = 11.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${say.title(Knob.FOCUS)}, ${words.joinToString(", ")}" },
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        T(words[0], Type.num, if (p.focus == Focus.LOCKED) tones.accentInk else Color.White)
        if (words.size > 1) T(words[1], Type.num, Color.White.copy(alpha = .7f))
    }
}
