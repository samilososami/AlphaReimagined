package app.alphareimagined.ui

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.LruCache
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Medidas de la escena que salen del propio render, en unidades de ancho. */
internal class Plan(a: AssetManager) {
    private val j = JSONObject(a.open("scene/plan.json").bufferedReader().use { it.readText() })
    private fun points(k: String) = j.getJSONArray(k).let { l -> List(l.length()) { (l.get(it) as JSONArray).let { p -> Offset(p.getDouble(0).toFloat(), p.getDouble(1).toFloat()) } } }
    val aspect = j.getDouble("aspect").toFloat()
    val last = j.getInt("frames") - 1
    val cable = points("path")
    /** Esquinas de la pantalla del móvil tumbado: arriba izquierda y en el sentido del reloj. */
    val screen = points("screen")
}

internal val Ease = CubicBezierEasing(.45f, 0f, .15f, 1f)
internal fun part(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

// Lienzo de la pantalla del móvil antes de tumbarla en perspectiva.
private const val SW = 1500f
private const val SH = 672f

/**
 * La cámara y el móvil sobre la mesa, unidos por el cable. Esperando, el conector entra y sale; con
 * todo enchufado la luz corre por el cable y la foto se revela en el móvil al ritmo real de los bytes.
 * Sin [link] es la versión inalámbrica.
 */
@Composable
fun CableStage(connected: Boolean, modifier: Modifier = Modifier, link: Boolean = true, photo: ImageBitmap? = null, reveal: Float = 0f, flow: Float = 1f) {
    val assets = LocalContext.current.assets
    val plan = remember { Plan(assets) }
    val cache = remember { LruCache<String, ImageBitmap>(16) }
    val t = tones
    val inf = rememberInfiniteTransition(label = "stage")
    val loop by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "loop")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "pulse")
    val on by animateFloatAsState(if (connected) 1f else 0f, tween(700, easing = Ease), label = "on")
    val shown by animateFloatAsState(reveal, tween(120, easing = LinearEasing), label = "reveal")
    val linked by rememberUpdatedState(link)
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }

    fun plugged() = maxOf(on, Ease.transform(part(loop, .06f, .24f)) - Ease.transform(part(loop, .86f, .98f)))

    suspend fun load(name: String): ImageBitmap? = cache[name] ?: withContext(Dispatchers.IO) {
        assets.open("scene/$name.webp").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }?.also { cache.put(name, it) }

    LaunchedEffect(Unit) {
        snapshotFlow { if (!linked) "c_none" else "c%02d".format((plugged() * plan.last).roundToInt().coerceIn(0, plan.last)) }
            .collectLatest { load(it)?.let { b -> frame = b } }
    }

    Canvas(modifier.fillMaxWidth().aspectRatio(1f / plan.aspect).clipToBounds()) {
        val w = size.width
        if (!link) waves(w, pulse, on * flow, t.accent)
        frame?.let { drawImage(it, dstSize = IntSize(w.toInt(), size.height.toInt()), filterQuality = FilterQuality.High) }
        val lit = maxOf(on, part(loop, .42f, .5f) - part(loop, .82f, .86f))
        if (lit > 0f && frame != null) screen(plan, w, lit, photo, shown, t.accent)
        if (link) {
            val energy = if (on > 0f) on * flow else part(loop, .26f, .3f) * (1 - part(loop, .44f, .5f))
            if (energy > 0f) light(plan, w, energy, if (on > 0f) floatArrayOf(pulse, (pulse + .5f) % 1f) else floatArrayOf(part(loop, .26f, .48f)))
        }
    }
}

/** Destellos que recorren la trenza de la cámara al móvil. */
internal fun DrawScope.light(plan: Plan, w: Float, energy: Float, heads: FloatArray) {
    val p = plan.cable
    val path = Path().apply {
        moveTo(p[0].x * w, p[0].y * w)
        for (i in 1 until p.size - 1) quadraticTo(p[i].x * w, p[i].y * w, (p[i].x + p[i + 1].x) / 2 * w, (p[i].y + p[i + 1].y) / 2 * w)
        lineTo(p.last().x * w, p.last().y * w)
    }
    val m = PathMeasure().apply { setPath(path, false) }
    for (h in heads) for (k in 0..5) {
        // Cola que se apaga: seis tramos cada vez más finos.
        val from = m.length * (h * 1.12f - .012f - k * .017f)
        val seg = Path()
        if (from + m.length * .02f <= 0f || from >= m.length) continue
        m.getSegment(from.coerceAtLeast(0f), (from + m.length * .02f).coerceAtMost(m.length), seg, true)
        val a = energy * (1 - k / 6f)
        drawPath(seg, Color(0xFFFFB38A).copy(alpha = a * .34f), style = Stroke(w * .021f, cap = StrokeCap.Round))
        drawPath(seg, Color(0xFFFFF3EA).copy(alpha = a * .92f), style = Stroke(w * .0075f * (1 - k * .09f), cap = StrokeCap.Round))
    }
}

/** Ondas sobre la mesa, de la cámara al móvil, con la misma perspectiva que la escena. */
private fun DrawScope.waves(w: Float, pulse: Float, energy: Float, color: Color) {
    if (energy <= 0f) return
    val c = Offset(w * .27f, w * .37f)
    for (k in 0..4) {
        val p = (pulse + k) / 5f
        val r = w * (.2f + p * .62f)
        val fade = energy * (1 - p) * part(p, 0f, .08f)
        drawArc(color.copy(alpha = fade), 2f, 62f, false, Offset(c.x - r, c.y - r * .74f), Size(r * 2, r * 1.48f), style = Stroke(w * (.017f - p * .009f), cap = StrokeCap.Round))
    }
}

internal fun DrawScope.screen(plan: Plan, w: Float, lit: Float, photo: ImageBitmap?, reveal: Float, accent: Color) {
    val q = plan.screen
    val to = FloatArray(8) { if (it % 2 == 0) q[it / 2].x * w else q[it / 2].y * w }
    val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, SW, 0f, SW, SH, 0f, SH), 0, to, 0, 4) }
    drawIntoCanvas { it.nativeCanvas.save(); it.nativeCanvas.concat(m) }
    val area = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, SW, SH), CornerRadius(86f))) }
    clipPath(area) {
        drawRect(Color(0xFF0A0B0C), size = Size(SW, SH))
        if (photo == null) {
            drawRect(Brush.radialGradient(listOf(Color(0xFF4A1A08).copy(alpha = lit), Color.Transparent), Offset(SW * .54f, SH / 2), SH * 1.1f), size = Size(SW, SH))
            translate(SW * .54f - SH * .32f, SH * .18f) { mark(SH * .64f, accent.copy(alpha = lit)) }
        } else {
            val s = maxOf(SW / photo.width, SH / photo.height)
            val src = IntSize((SW / s).toInt().coerceAtLeast(1), (SH / s).toInt().coerceAtLeast(1))
            val at = IntOffset((photo.width - src.width) / 2, (photo.height - src.height) / 2)
            val dst = IntSize(SW.toInt(), SH.toInt())
            drawImage(photo, at, src, IntOffset.Zero, dst, alpha = .15f * lit, filterQuality = FilterQuality.High)
            val edge = SH * reveal
            clipRect(0f, 0f, SW, edge) { drawImage(photo, at, src, IntOffset.Zero, dst, alpha = lit, filterQuality = FilterQuality.High) }
            if (reveal > .001f && reveal < .999f) {
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = .6f)), edge - 95f, edge), Offset(0f, edge - 95f), Size(SW, 95f))
                drawRect(Color(0xFFFFE0CF), Offset(0f, edge - 5f), Size(SW, 10f))
            }
        }
        // Reflejo del foco en el cristal
        drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = .13f), Color.Transparent), Offset(SW * .2f, 0f), Offset(SW * .62f, SH)), size = Size(SW, SH))
    }
    drawIntoCanvas { it.nativeCanvas.restore() }
}

internal fun DrawScope.mark(side: Float, color: Color) = translate(side / 2, side / 2) {
    val s = side / 8f
    val p = Path().apply {
        moveTo(3.25f * s, -2.55f * s); cubicTo(2.75f * s, -1.5f * s, 1.05f * s, 2.25f * s, -s, 2.25f * s); cubicTo(-2.35f * s, 2.25f * s, -3.35f * s, 1.3f * s, -3.35f * s, 0f)
        cubicTo(-3.35f * s, -1.3f * s, -2.35f * s, -2.25f * s, -s, -2.25f * s); cubicTo(1.05f * s, -2.25f * s, 2.75f * s, 1.5f * s, 3.25f * s, 2.55f * s)
    }
    drawPath(p, color, style = Stroke(.95f * s, cap = StrokeCap.Round))
}
