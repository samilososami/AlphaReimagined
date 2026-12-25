package app.alphareimagined.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * El progreso es el anillo de un objetivo visto de lado: gira bajo el índice naranja
 * de 0 a 100 y da un golpecito en cada marca.
 */
@Composable
fun Barrel(fraction: Float, modifier: Modifier = Modifier) {
    val t = tones
    val tick = rememberTick()
    val tm = rememberTextMeasurer()
    val p by animateFloatAsState(fraction * 100f, spring(Spring.DampingRatioNoBouncy, 60f), label = "barrel")
    var mark by remember { mutableIntStateOf((fraction * 10).toInt()) }
    LaunchedEffect(fraction) { (fraction * 10).toInt().let { if (it != mark) { mark = it; tick(false) } } }

    Canvas(modifier.fillMaxWidth().height(132.dp).clipToBounds().semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }) {
        val w = size.width; val h = size.height
        val r = w * .56f // el barril asoma un poco más que la pantalla
        val cx = w / 2
        fun x(a: Float) = cx + r * sin(a)
        val scaleH = h * .52f
        // Metal: más claro en el centro, cae hacia los bordes como un cilindro
        val body = listOf(Color(0xFF070708), Color(0xFF222325), Color(0xFF3C3E41), Color(0xFF292A2C), Color(0xFF0A0A0B))
        drawRect(Brush.horizontalGradient(body), size = Size(w, h))
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .16f), Color.Transparent), 0f, 4.dp.toPx()), size = Size(w, 4.dp.toPx()))

        val perUnit = (PI / 180 * 2.35f).toFloat() // grados de giro por cada 1 %
        for (i in 0..100) {
            val a = (i - p) * perUnit
            if (a < -PI / 2 || a > PI / 2) continue
            val c = cos(a)
            val major = i % 10 == 0; val mid = i % 5 == 0
            val passed = i <= p
            val len = scaleH * (if (major) .30f else if (mid) .22f else .14f)
            val col = (if (passed) t.accent else Color.White).copy(alpha = c * (if (major) 1f else .55f))
            drawLine(col, Offset(x(a), scaleH - len), Offset(x(a), scaleH), (if (major) 2.2f else 1.4f).dp.toPx() * (.35f + .65f * c))
            if (major && c > .12f) {
                val l = tm.measure("$i", Type.num.copy(fontSize = 19.sp))
                scale(c, 1f, Offset(x(a), 0f)) {
                    drawText(l, (if (passed) t.accent else Color.White).copy(alpha = c), Offset(x(a) - l.size.width / 2, scaleH * .5f - l.size.height * .62f))
                }
            }
        }
        // Moleteado de goma que gira con la escala
        val top = scaleH + 5.dp.toPx()
        drawRect(Color.Black.copy(alpha = .8f), Offset(0f, scaleH + 1.dp.toPx()), Size(w, h - scaleH))
        val rib = (PI / 180 * 3.1f).toFloat()
        val shift = (p * perUnit) % rib
        var a = -(PI / 2).toFloat() - shift
        while (a < PI / 2) {
            val x1 = x(a.coerceIn(-1.57f, 1.57f)); val x2 = x((a + rib * .62f).coerceIn(-1.57f, 1.57f))
            val c = cos((a + rib * .3f).coerceIn(-1.57f, 1.57f))
            if (x2 > 0 && x1 < w) drawRect(
                Brush.horizontalGradient(listOf(Color(0xFF4A4C4F).copy(alpha = c), Color(0xFF1B1C1D)), x1, x2 + .1f), Offset(x1, top), Size((x2 - x1).coerceAtLeast(.5f), h - top - 6.dp.toPx()))
            a += rib
        }
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .55f), Color.Transparent, Color.Black.copy(alpha = .5f)), top, h), Offset(0f, top), Size(w, h - top))
        // Índice fijo
        drawRect(t.accent, Offset(cx - 1.6.dp.toPx(), 0f), Size(3.2.dp.toPx(), 13.dp.toPx()))
    }
}
