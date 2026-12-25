package app.alphareimagined.ui

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.alphareimagined.R

/** Fondo de estudio: un foco suave sobre papel gris. */
@Composable
fun Modifier.backdrop(y: Float = .3f): Modifier {
    val t = tones
    return drawBehind {
        drawRect(t.bg)
        drawRect(Brush.radialGradient(listOf(t.glow, t.glow.copy(alpha = 0f)), Offset(size.width * .5f, size.height * y), size.width * .95f))
    }
}

/** Deshace el borde inferior de la escena para que no se corte en seco. */
fun Modifier.fadeBottom(part: Float = .16f): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height * (1 - part), size.height), blendMode = BlendMode.DstIn)
}

/** Todas las piezas se dibujan a la misma escala real: u = 1 cm. */
class Props(val front: ImageBitmap, val back: ImageBitmap, val phone: ImageBitmap, val plug: ImageBitmap)

@Composable
fun rememberProps(): Props {
    val f = ImageBitmap.imageResource(R.drawable.cam_front)
    val b = ImageBitmap.imageResource(R.drawable.cam_back)
    val p = ImageBitmap.imageResource(R.drawable.phone)
    val c = ImageBitmap.imageResource(R.drawable.plug)
    return remember { Props(f, b, p, c) }
}

internal fun DrawScope.sprite(img: ImageBitmap, center: Offset, w: Float, h: Float, alpha: Float = 1f) = drawImage(
    img, dstOffset = IntOffset((center.x - w / 2).toInt(), (center.y - h / 2).toInt()), dstSize = IntSize(w.toInt(), h.toInt()),
    alpha = alpha, filterQuality = FilterQuality.High,
)

internal fun DrawScope.shadow(path: Path, dy: Float, blur: Float, alpha: Float) = drawIntoCanvas {
    val p = android.graphics.Paint().apply {
        isAntiAlias = true
        color = Color.Black.copy(alpha = alpha).toArgb()
        maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
    }
    it.nativeCanvas.save(); it.nativeCanvas.translate(0f, dy); it.nativeCanvas.drawPath(path.asAndroidPath(), p); it.nativeCanvas.restore()
}

internal fun box(cx: Float, cy: Float, w: Float, h: Float, r: Float) =
    Path().apply { addRoundRect(RoundRect(Rect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), CornerRadius(r))) }

/** Cable de goma: varias pasadas para dar volumen al tubo. */
internal fun DrawScope.cable(path: Path, u: Float, dark: Boolean) {
    val w = .5f * u
    drawIntoCanvas {
        val p = android.graphics.Paint().apply {
            isAntiAlias = true; style = android.graphics.Paint.Style.STROKE; strokeWidth = w
            color = Color.Black.copy(alpha = if (dark) .55f else .26f).toArgb(); maskFilter = BlurMaskFilter(.32f * u, BlurMaskFilter.Blur.NORMAL)
        }
        it.nativeCanvas.save(); it.nativeCanvas.translate(-.12f * u, .4f * u); it.nativeCanvas.drawPath(path.asAndroidPath(), p); it.nativeCanvas.restore()
    }
    drawPath(path, Color(0xFFA93A0C), style = Stroke(w, cap = StrokeCap.Round))
    translate(-.03f * u, -.03f * u) { drawPath(path, Color(0xFFD85417), style = Stroke(w * .8f, cap = StrokeCap.Round)) }
    translate(-.06f * u, -.06f * u) { drawPath(path, Color(0xFFEE7435), style = Stroke(w * .48f, cap = StrokeCap.Round)) }
    translate(-.09f * u, -.09f * u) { drawPath(path, Color(0xFFF9A277).copy(alpha = .8f), style = Stroke(w * .15f, cap = StrokeCap.Round)) }
}

private val Push = CubicBezierEasing(.5f, 0f, .15f, 1f)
private fun ramp(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

private const val STAGE_U = 17.1f

/**
 * Cámara, cable y móvil. Sin conectar repite el gesto de enchufar; conectada, el pulso corre
 * de la cámara al móvil y la foto se revela en la pantalla al ritmo real de los bytes.
 * [photo] y [reveal] solo se usan durante la descarga.
 */
@Composable
fun CableStage(connected: Boolean, modifier: Modifier = Modifier, link: Boolean = true, photo: ImageBitmap? = null, reveal: Float = 0f, flow: Float = 1f) {
    val props = rememberProps()
    val t = tones
    val inf = rememberInfiniteTransition(label = "stage")
    val loop by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4600, easing = LinearEasing)), label = "loop")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1150, easing = LinearEasing)), label = "pulse")
    val on by animateFloatAsState(if (connected) 1f else 0f, tween(650, easing = EaseInOutCubic), label = "on")
    val shown by animateFloatAsState(reveal, tween(120, easing = LinearEasing), label = "reveal")

    Canvas(modifier.fillMaxWidth().aspectRatio(1f / 1.03f).clipToBounds()) {
        val u = size.width / STAGE_U
        val cam = Offset(6.55f * u, 4.55f * u)
        val phone = Offset(4.2f * u, 12.75f * u)
        val phoneEnd = phone.x + 7.8f * u

        val leave = Push.transform(ramp(loop, .88f, 1f))
        val a = maxOf(on, Push.transform(ramp(loop, .04f, .22f)) - leave)
        val b = maxOf(on, Push.transform(ramp(loop, .28f, .46f)) - leave)
        val lit = maxOf(on, ramp(loop, .56f, .66f) - ramp(loop, .85f, .9f))

        // Sombras de contacto
        shadow(box(cam.x, cam.y + 2.6f * u, 11f * u, 1.6f * u, .8f * u), .7f * u, .8f * u, if (t.dark) .6f else .33f)
        shadow(box(phone.x, phone.y, 15.4f * u, 7.1f * u, 1.1f * u), .45f * u, .5f * u, if (t.dark) .6f else .34f)

        val portA = Offset(cam.x + 5.82f * u, cam.y + .1f * u)
        val portB = Offset(phoneEnd, phone.y)
        if (link) {
            val ax = portA.x + (1f - a) * 1.25f * u
            val bx = portB.x + (1f - b) * 1.7f * u
            val path = Path().apply {
                moveTo(ax + 2.8f * u, portA.y)
                cubicTo(ax + 5.3f * u, portA.y, bx + 5.55f * u, portB.y, bx + 2.8f * u, portB.y)
            }
            cable(path, u, t.dark)
            val energy = if (on > 0f) on * flow else ramp(loop, .48f, .52f) * (1 - ramp(loop, .78f, .84f))
            if (energy > 0f) {
                val m = PathMeasure().apply { setPath(path, false) }
                val at = if (on > 0f) pulse else ramp(loop, .48f, .62f)
                repeat(if (on > 0f) 2 else 1) { k ->
                    val h = (at + k * .5f) % 1f
                    val seg = Path()
                    m.getSegment(m.length * (h - .13f).coerceAtLeast(0f), m.length * h, seg, true)
                    drawPath(seg, Color(0xFFFFE9DC).copy(alpha = .95f * energy), style = Stroke(.17f * u, cap = StrokeCap.Round))
                }
            }
            for (o in listOf(Offset(ax, portA.y), Offset(bx, portB.y))) withTransform({ rotate(-90f, o) }) {
                // El cuerpo del conector empieza 1 cm por encima del centro del sprite; el metal queda dentro del puerto.
                sprite(props.plug, Offset(o.x, o.y + 1.03f * u), 1.8f * u, 4.2f * u)
            }
        } else waves(Offset(cam.x + 3.4f * u, cam.y + 2.9f * u), u, pulse, on * flow, t.accent)

        sprite(props.front, cam, 13.4f * u, 8.933f * u)
        rotate(-90f, phone) { sprite(props.phone, phone, 8.3f * u, 16.6f * u) }
        screen(phone, u, lit, photo, shown, t.accent)
    }
}

/** Sin cable, las fotos viajan en ondas de la cámara al móvil. */
private fun DrawScope.waves(from: Offset, u: Float, pulse: Float, energy: Float, color: Color) {
    if (energy <= 0f) return
    for (k in 0..3) {
        val p = (pulse + k) / 4f
        val r = (1f + p * 7.5f) * u
        drawArc(color.copy(alpha = energy * (1 - p) * .95f), 22f, 74f, false, Offset(from.x - r, from.y - r), Size(r * 2, r * 2), style = Stroke((.34f - p * .2f) * u, cap = StrokeCap.Round))
    }
}

private fun DrawScope.screen(c: Offset, u: Float, lit: Float, photo: ImageBitmap?, reveal: Float, accent: Color) {
    val w = 15.02f * u; val h = 6.72f * u
    val area = box(c.x, c.y, w, h, .86f * u)
    drawPath(area, Color(0xFF0A0B0C))
    if (lit <= 0f) return
    clipPath(area) {
        // Zona visible del móvil: su extremo izquierdo se sale del encuadre.
        val right = c.x + w / 2
        val left = 0f
        if (photo == null) {
            drawRect(Brush.radialGradient(listOf(Color(0xFF3B1507).copy(alpha = lit), Color.Transparent), Offset(right * .56f, c.y), h * 1.2f), Offset(0f, c.y - h / 2), Size(right, h))
            withTransform({ translate(right * .52f - h * .34f, c.y - h * .34f) }) { mark(h * .68f, accent.copy(alpha = lit)) }
            return@clipPath
        }
        val top = c.y - h / 2
        val vw = right - left
        val s = maxOf(vw / photo.width, h / photo.height)
        val sw = vw / s; val sh = h / s
        val src = IntOffset(((photo.width - sw) / 2).toInt(), ((photo.height - sh) / 2).toInt())
        val srcSize = IntSize(sw.toInt().coerceAtLeast(1), sh.toInt().coerceAtLeast(1))
        val dst = IntOffset(left.toInt(), top.toInt()); val dstSize = IntSize(vw.toInt(), h.toInt())
        drawImage(photo, src, srcSize, dst, dstSize, alpha = .16f, filterQuality = FilterQuality.High)
        val edge = top + h * reveal
        clipRect(left, top, right, edge) { drawImage(photo, src, srcSize, dst, dstSize, filterQuality = FilterQuality.High) }
        if (reveal > .001f && reveal < .999f) {
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = .55f)), edge - .9f * u, edge), Offset(left, edge - .9f * u), Size(vw, .9f * u))
            drawRect(Color(0xFFFFD9C6), Offset(left, edge - .05f * u), Size(vw, .1f * u))
        }
    }
}

internal fun DrawScope.mark(side: Float, color: Color) {
    val s = side / 8f
    val p = Path().apply {
        moveTo(3.25f, -2.55f); cubicTo(2.75f, -1.5f, 1.05f, 2.25f, -1f, 2.25f); cubicTo(-2.35f, 2.25f, -3.35f, 1.3f, -3.35f, 0f)
        cubicTo(-3.35f, -1.3f, -2.35f, -2.25f, -1f, -2.25f); cubicTo(1.05f, -2.25f, 2.75f, 1.5f, 3.25f, 2.55f)
    }
    withTransform({ translate(side / 2, side / 2); scale(s, s, Offset.Zero) }) { drawPath(p, color, style = Stroke(.95f, cap = StrokeCap.Round)) }
}
