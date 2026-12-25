package app.alphareimagined.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import app.alphareimagined.core.say

enum class WifiWay { QR, NFC, SETTINGS }

internal fun ramp(t: Float, a: Float, b: Float) = EaseInOutCubic.transform(((t - a) / (b - a)).coerceIn(0f, 1f))

/** Lo que dura contar una de las tres formas de entrar, y dónde se queda: con la cámara ya conectada. */
private const val TALE = 4400
internal val WifiWay.end get() = when (this) { WifiWay.QR -> .89f; WifiWay.NFC -> .80f; WifiWay.SETTINGS -> .90f }

/** Se cuenta una vez y se queda en el final. Vuelve a empezar al volver a la pestaña. */
internal suspend fun Animatable<Float, AnimationVector1D>.tell(way: WifiWay) { snapTo(0f); animateTo(way.end, tween((TALE * way.end).toInt(), easing = LinearEasing)) }

/** Cómo se entra por NFC y a mano, contado con las mismas piezas. */
@Composable
fun WifiStage(way: WifiWay, modifier: Modifier = Modifier) {
    val props = rememberProps()
    val t = tones
    val tm = rememberTextMeasurer()
    val tale = remember(way) { Animatable(0f) }
    LaunchedEffect(way) { tale.tell(way) }
    Canvas(modifier.fillMaxWidth().aspectRatio(1f).clipToBounds().fadeBottom(.09f)) {
        val loop = tale.value
        val sh = if (t.dark) .6f else .33f
        when (way) {
            // El código lo enseña la propia cámara en la escena común.
            WifiWay.QR -> {}
            WifiWay.NFC -> {
                val u = size.width / 15.2f
                // Se acerca, choca un instante y se queda conectado.
                val near = ramp(loop, .05f, .30f)
                val hit = part(loop, .30f, .36f)
                val kick = kotlin.math.sin(hit * Math.PI).toFloat() * .22f
                val linked = ramp(loop, .40f, .50f)
                val cam = Offset((8.6f + kick) * u, 5.5f * u)
                shadow(box(cam.x, cam.y + 2.6f * u, 11f * u, 1.6f * u, .8f * u), .7f * u, .8f * u, sh)
                sprite(props.front, cam, 13.4f * u, 8.933f * u)
                val touch = Offset(cam.x - 4.55f * u, cam.y + .55f * u)
                // La marca de la cámara, que llama antes de que llegue el móvil.
                val call = (1 - near).coerceIn(0f, 1f)
                val beat = (loop * 6f) % 1f
                if (call > 0f) waves(touch, 1.05f * u, call * (.35f + .65f * (1 - beat)), Color.White)
                val ring = part(loop, .31f, .74f)
                if (ring > 0f && ring < 1f) for (k in 0..3) {
                    val p = ring * 1.5f - k * .17f
                    if (p in 0f..1f) { val e = 1 - (1 - p) * (1 - p); drawCircle(t.accent.copy(alpha = (1 - p) * .85f), (.9f + e * 4.7f) * u, touch, style = Stroke((.34f - .24f * p) * u)) }
                }
                val ph = Offset(touch.x + (-2.3f + 2.15f * near + kick) * u, touch.y + (13.2f - 5.9f * near) * u)
                rotate(-20f + 13f * near - 5f * kick, ph) {
                    shadow(box(ph.x, ph.y, 7.2f * u, 15.4f * u, 1.1f * u), .5f * u, .8f * u, sh)
                    sprite(props.phone, ph, 8.3f * u, 16.6f * u)
                    val scr = box(ph.x, ph.y, 6.74f * u, 15.04f * u, .86f * u)
                    drawPath(scr, lerp(Color(0xFF0A0B0C), Color(0xFF17181A), linked))
                    clipPath(scr) {
                        // Destello que baja desde donde ha tocado.
                        val glow = part(loop, .32f, .5f)
                        if (glow > 0f && glow < 1f) drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(t.accent.copy(alpha = .55f * (1 - glow)), Color.Transparent), Offset(ph.x + 1.4f * u, ph.y - 7f * u), (2f + 12f * glow) * u), (2f + 12f * glow) * u, Offset(ph.x + 1.4f * u, ph.y - 7f * u))
                        if (linked > 0f) {
                            val y = ph.y + (-5.6f - 1.4f * (1 - linked)) * u
                            drawRoundRect(Color(0xFF26282B).copy(alpha = linked), Offset(ph.x - 2.85f * u, y), Size(5.7f * u, 2.5f * u), CornerRadius(.6f * u))
                            drawCircle(t.accent.copy(alpha = linked), .72f * u, Offset(ph.x - 1.85f * u, y + 1.25f * u)); check(Offset(ph.x - 1.85f * u, y + 1.25f * u), .34f * u, part(loop, .48f, .56f) * linked, t.onAccent)
                            label(tm, "Alpha", Offset(ph.x - .85f * u, y + .48f * u), .58f * u, Color.White.copy(alpha = linked)); label(tm, "DIRECT-AR16", Offset(ph.x - .85f * u, y + 1.32f * u), .4f * u, Color(0xFF9A9DA1).copy(alpha = linked))
                        }
                    }
                }
            }
            WifiWay.SETTINGS -> {
                val u = size.width / 13f
                val ph = Offset(6.5f * u, 9.2f * u)
                shadow(box(ph.x, ph.y, 7.2f * u, 15.4f * u, 1.1f * u), .5f * u, .9f * u, sh)
                sprite(props.phone, ph, 8.3f * u, 16.6f * u)
                val scr = box(ph.x, ph.y, 6.74f * u, 15.04f * u, .86f * u)
                drawPath(scr, Color(0xFF17181A))
                val tap = part(loop, .20f, .27f)                       // el dedo
                val open = ramp(loop, .26f, .36f)                       // se abre la fila
                val typed = part(loop, .38f, .58f)                      // la contraseña
                val link = part(loop, .60f, .78f)                       // se conecta
                val ok = ramp(loop, .78f, .84f)
                clipPath(scr) {
                    val x = ph.x - 2.85f * u; var y = ph.y - 6.2f * u; val w = 5.7f * u
                    label(tm, "Wi-Fi", Offset(x, y), .72f * u, Color.White)
                    y += 1.75f * u
                    for ((i, name) in say.wifiNames.withIndex()) {
                        val mine = i == 1
                        val h = (1.3f + if (mine) 1.35f * open else 0f) * u
                        // Las que van llegando: cada red entra un poco después que la anterior.
                        val seen = ramp(loop, .01f + i * .025f, .09f + i * .025f)
                        val bg = if (mine) lerp(Color(0xFF242628), t.accent, ok) else Color(0xFF242628)
                        drawRoundRect(bg.copy(alpha = seen), Offset(x, y + (1 - seen) * .5f * u), Size(w, h), CornerRadius(.42f * u))
                        val fg = (if (mine) lerp(Color.White, t.onAccent, ok) else Color(0xFF8D9094)).copy(alpha = seen * if (mine) 1f else 1 - .45f * open)
                        label(tm, name, Offset(x + .42f * u, y + (.36f + (1 - seen) * .5f) * u), .44f * u, fg)
                        val icon = Offset(x + w - .72f * u, y + .78f * u)
                        // Mientras conecta, los arcos se van encendiendo.
                        for (k in 0..2) { val lit = if (!mine || link <= 0f || ok > 0f) 1f else if ((link * 6f).toInt() % 3 >= k) 1f else .25f; arc(icon, (.1f + k * .16f) * u, fg.copy(alpha = fg.alpha * lit * if (mine) 1f else .7f), .085f * u) }
                        if (mine && open > .5f) {
                            val a = (open - .5f) * 2
                            drawRoundRect(Color.Black.copy(alpha = .28f * a * (1 - ok)), Offset(x + .35f * u, y + 1.28f * u), Size(w - .7f * u, 1f * u), CornerRadius(.3f * u))
                            if (ok < 1f) { val n = (typed * 8).toInt(); for (k in 0 until n) drawCircle(Color.White.copy(alpha = a * (1 - ok)), .115f * u, Offset(x + (.72f + k * .36f) * u, y + 1.78f * u))
                                if (typed < 1f && (loop * 26).toInt() % 2 == 0) drawLine(t.accent.copy(alpha = a), Offset(x + (.62f + n * .36f) * u, y + 1.5f * u), Offset(x + (.62f + n * .36f) * u, y + 2.06f * u), .06f * u) }
                            if (ok > 0f) { check(Offset(x + .85f * u, y + 1.75f * u), .28f * u, ok, t.onAccent); label(tm, say.connected, Offset(x + 1.4f * u, y + 1.5f * u), .42f * u, t.onAccent.copy(alpha = ok)) }
                        }
                        if (mine && tap > 0f && tap < 1f) { val c = Offset(x + w * .42f, y + h * .5f); drawCircle(Color.White.copy(alpha = .34f * (1 - tap)), (.35f + 1.9f * tap) * u, c); drawCircle(Color.White.copy(alpha = .5f * (1 - tap)), .34f * u, c) }
                        y += h + .2f * u
                    }
                }
            }
        }
    }
}

/** Tres arcos, como la marca de sin contacto. */
private fun DrawScope.waves(c: Offset, r: Float, a: Float, color: Color) {
    for (k in 0..2) drawArc(color.copy(alpha = a * (1f - .22f * k)), -48f, 96f, false, Offset(c.x - r * (.35f + .4f * k), c.y - r * (.35f + .4f * k)), Size(r * (.7f + .8f * k), r * (.7f + .8f * k)), style = Stroke(r * .13f, cap = StrokeCap.Round))
}

private fun DrawScope.arc(c: Offset, r: Float, color: Color, w: Float) {
    if (r < w * 1.6f) drawCircle(color, w * .95f, c) else drawArc(color, 225f, 90f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(w, cap = StrokeCap.Round))
}

internal fun lerp(a: Color, b: Color, f: Float) = androidx.compose.ui.graphics.lerp(a, b, f.coerceIn(0f, 1f))

internal fun DrawScope.code(m: List<BooleanArray>, at: Offset, side: Float) {
    val pad = side * .06f
    drawRoundRect(Color.White, at, Size(side, side), CornerRadius(side * .03f))
    val n = m.size
    var a = 0
    while (a < n && m[a].none { it }) a++
    val inner = n - 2 * a
    val s = (side - 2 * pad) / inner
    for (y in 0 until inner) for (x in 0 until inner) if (m[y + a][x + a]) drawRect(Color.Black, Offset(at.x + pad + x * s, at.y + pad + y * s), Size(s * 1.03f, s * 1.03f))
}

internal fun DrawScope.corners(c: Offset, side: Float, w: Float, color: Color) {
    val h = side / 2; val l = side * .2f; val r = side * .09f
    for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) {
        val x = c.x + sx * h; val y = c.y + sy * h
        drawPath(Path().apply { moveTo(x - sx * l, y); lineTo(x - sx * r, y); quadraticTo(x, y, x, y - sy * r); lineTo(x, y - sy * l) }, color, style = Stroke(w, cap = StrokeCap.Round))
    }
}

internal fun DrawScope.check(c: Offset, r: Float, p: Float, color: Color) {
    if (p <= 0f) return
    drawPath(Path().apply { moveTo(c.x - r, c.y); lineTo(c.x - r * .3f, c.y + r * .7f); lineTo(c.x + r, c.y - r * .75f) },
        color.copy(alpha = p.coerceIn(0f, 1f)), style = Stroke(r * .34f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

internal fun DrawScope.label(tm: TextMeasurer, s: String, at: Offset, px: Float, color: Color) {
    val size = TextUnit(px / density / fontScale, TextUnitType.Sp)
    drawText(tm.measure(s, Type.label.copy(fontSize = size, lineHeight = size * 1.2f)), color, at)
}
