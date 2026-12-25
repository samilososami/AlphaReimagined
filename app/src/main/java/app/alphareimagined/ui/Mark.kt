package app.alphareimagined.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform

/** La α de la app: un cable que hace un lazo. Coordenadas del render del icono (y hacia abajo). */
private fun loop() = Path().apply {
    moveTo(3.25f, -2.55f)
    cubicTo(2.75f, -1.5f, 1.05f, 2.25f, -1.0f, 2.25f)
    cubicTo(-2.35f, 2.25f, -3.35f, 1.3f, -3.35f, 0f)
    cubicTo(-3.35f, -1.3f, -2.35f, -2.25f, -1.0f, -2.25f)
    cubicTo(1.05f, -2.25f, 2.75f, 1.5f, 3.25f, 2.55f)
}

private fun DrawScope.alpha(path: Path, color: Color, bold: Float) {
    val s = size.minDimension / 8f
    withTransform({ translate(size.width / 2, size.height / 2); scale(s, s, androidx.compose.ui.geometry.Offset.Zero) }) {
        drawPath(path, color, style = Stroke(bold, cap = StrokeCap.Round))
    }
}

@Composable
fun AlphaMark(modifier: Modifier = Modifier, color: Color = tones.accent, bold: Float = 1.05f) {
    val p = remember { loop() }
    Canvas(modifier) { alpha(p, color, bold) }
}

/** Espera: un pulso recorre el cable. */
@Composable
fun AlphaLoader(modifier: Modifier = Modifier, bold: Float = .8f) {
    val t = tones
    val p = remember { loop() }
    val m = remember { PathMeasure().apply { setPath(p, false) } }
    val at by rememberInfiniteTransition(label = "loader").animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "at")
    Canvas(modifier) {
        alpha(p, t.line, bold)
        val seg = Path()
        val head = at * 1.35f
        m.getSegment(m.length * (head - .35f).coerceAtLeast(0f), m.length * head.coerceAtMost(1f), seg, true)
        alpha(seg, t.accent, bold)
    }
}
