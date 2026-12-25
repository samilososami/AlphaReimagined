package app.alphareimagined.ui

import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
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
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

enum class WifiWay { QR, NFC, SETTINGS }

private fun ramp(t: Float, a: Float, b: Float) = EaseInOutCubic.transform(((t - a) / (b - a)).coerceIn(0f, 1f))

/** Las tres formas de entrar en el Wi-Fi de la cámara, contadas con las mismas piezas. */
@Composable
fun WifiStage(way: WifiWay, modifier: Modifier = Modifier) {
    val props = rememberProps()
    val t = tones
    val tm = rememberTextMeasurer()
    val qr = remember { QRCodeWriter().encode("W01:S:AR16;P:reimagined;C:ALPHA;", BarcodeFormat.QR_CODE, 0, 0).let { m -> List(m.height) { y -> BooleanArray(m.width) { x -> m.get(x, y) } } } }
    val loop by rememberInfiniteTransition(label = "wifi").animateFloat(0f, 1f, infiniteRepeatable(tween(4400, easing = LinearEasing)), label = "l")
    Canvas(modifier.fillMaxWidth().aspectRatio(1f).clipToBounds().fadeBottom(.09f)) {
        val sh = if (t.dark) .6f else .33f
        when (way) {
            WifiWay.QR -> {
                val u = size.width / 14.6f
                val cam = Offset(7.3f * u, 4.7f * u)
                shadow(box(cam.x, cam.y + 2.6f * u, 11f * u, 1.6f * u, .8f * u), .7f * u, .8f * u, sh)
                sprite(props.back, cam, 13.4f * u, 8.933f * u)
                val lcd = Offset(cam.x - 1.45f * u, cam.y + .1f * u)
                clipPath(box(lcd.x, lcd.y, 7.5f * u, 4.92f * u, .12f * u)) {
                    drawRect(Color(0xFF101112), Offset(lcd.x - 4 * u, lcd.y - 3 * u), Size(8 * u, 6 * u))
                    code(qr, Offset(lcd.x - 3.3f * u, lcd.y - 1.7f * u), 3.4f * u)
                    label(tm, "Enviar a\nsmartphone", Offset(lcd.x + .5f * u, lcd.y - 1.1f * u), .52f * u, Color.White)
                    label(tm, "DIRECT-AR16", Offset(lcd.x + .5f * u, lcd.y + .55f * u), .38f * u, Color(0xFFA2A5A9))
                }
                // El móvil sube, encuadra y reconoce.
                val up = ramp(loop, .04f, .3f) - ramp(loop, .9f, 1f)
                val got = ramp(loop, .5f, .58f) - ramp(loop, .9f, .97f)
                val ph = Offset(cam.x + (1.9f - 2.2f * up) * u, (16.4f - 2.2f * up) * u)
                rotate(8f * (1 - up), ph) {
                    shadow(box(ph.x, ph.y, 7.2f * u, 15.4f * u, 1.1f * u), .45f * u, .7f * u, sh)
                    sprite(props.phone, ph, 8.3f * u, 16.6f * u)
                    val scr = box(ph.x, ph.y, 6.74f * u, 15.04f * u, .86f * u)
                    drawPath(scr, Color(0xFF17181A))
                    clipPath(scr) {
                        val s = 3.9f * u; val c = Offset(ph.x, ph.y - 4.05f * u)
                        code(qr, Offset(c.x - s / 2 + (1 - up) * 1.3f * u, c.y - s / 2 + (1 - up) * 1.2f * u), s)
                        val b = (5.9f - .9f * ramp(loop, .34f, .5f)) * u
                        corners(c, b, .16f * u, lerp(Color.White, t.accent, got))
                    }
                }
            }
            WifiWay.NFC -> {
                val u = size.width / 16.4f
                val cam = Offset(9.2f * u, 5.6f * u)
                shadow(box(cam.x, cam.y + 2.6f * u, 11f * u, 1.6f * u, .8f * u), .7f * u, .8f * u, sh)
                sprite(props.front, cam, 13.4f * u, 8.933f * u)
                val near = ramp(loop, .06f, .36f) - ramp(loop, .86f, 1f)
                val touch = Offset(cam.x - 4.6f * u, cam.y + .3f * u)
                val ring = ((loop - .4f) / .42f)
                if (ring in 0f..1f) for (k in 0..2) {
                    val p = (ring * 1.5f - k * .22f)
                    if (p in 0f..1f) drawCircle(t.accent.copy(alpha = (1 - p) * .9f), (1.2f + p * 6.5f) * u, touch, style = Stroke((.3f - .18f * p) * u))
                }
                val ph = Offset(touch.x + (-1.2f + .5f * near) * u, touch.y + (11.2f - 3.6f * near) * u)
                rotate(-14f + 6f * near, ph) {
                    shadow(box(ph.x, ph.y, 7.2f * u, 15.4f * u, 1.1f * u), .5f * u, .8f * u, sh)
                    sprite(props.phone, ph, 8.3f * u, 16.6f * u)
                    val lit = ramp(loop, .4f, .5f) - ramp(loop, .86f, .94f)
                    drawPath(box(ph.x, ph.y, 6.74f * u, 15.04f * u, .86f * u), lerp(Color(0xFF0A0B0C), Color(0xFF17181A), lit))
                    check(Offset(ph.x, ph.y - 3.2f * u), 1.5f * u, lit, t.accent)
                }
            }
            WifiWay.SETTINGS -> {
                val u = size.width / 13f
                val ph = Offset(6.5f * u, 9.2f * u)
                shadow(box(ph.x, ph.y, 7.2f * u, 15.4f * u, 1.1f * u), .5f * u, .9f * u, sh)
                sprite(props.phone, ph, 8.3f * u, 16.6f * u)
                val scr = box(ph.x, ph.y, 6.74f * u, 15.04f * u, .86f * u)
                drawPath(scr, Color(0xFF17181A))
                val tap = ramp(loop, .3f, .4f) - ramp(loop, .92f, 1f)
                val ok = ramp(loop, .55f, .63f) - ramp(loop, .92f, 1f)
                clipPath(scr) {
                    val x = ph.x - 2.85f * u; var y = ph.y - 6.2f * u
                    label(tm, "Wi-Fi", Offset(x, y), .72f * u, Color.White)
                    y += 1.75f * u
                    for ((i, name) in listOf("Casa", "DIRECT-AR16", "Vecinos 5G", "Cafetería").withIndex()) {
                        val mine = i == 1
                        val h = 1.45f * u
                        drawRoundRect(if (mine) lerp(Color(0xFF242628), t.accent, tap) else Color(0xFF242628), Offset(x, y), Size(5.7f * u, h), CornerRadius(.42f * u))
                        val fg = if (mine) lerp(Color.White, t.onAccent, tap) else Color(0xFF8D9094)
                        label(tm, name, Offset(x + .42f * u, y + .42f * u), .46f * u, fg)
                        if (mine) check(Offset(x + 5f * u, y + h / 2), .42f * u, ok, t.onAccent)
                        y += h + .22f * u
                    }
                }
            }
        }
    }
}

private fun lerp(a: Color, b: Color, f: Float) = androidx.compose.ui.graphics.lerp(a, b, f.coerceIn(0f, 1f))

private fun DrawScope.code(m: List<BooleanArray>, at: Offset, side: Float) {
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

private fun DrawScope.check(c: Offset, r: Float, p: Float, color: Color) {
    if (p <= 0f) return
    drawPath(Path().apply { moveTo(c.x - r, c.y); lineTo(c.x - r * .3f, c.y + r * .7f); lineTo(c.x + r, c.y - r * .75f) },
        color.copy(alpha = p.coerceIn(0f, 1f)), style = Stroke(r * .34f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.label(tm: TextMeasurer, s: String, at: Offset, px: Float, color: Color) {
    val size = TextUnit(px / density / fontScale, TextUnitType.Sp)
    drawText(tm.measure(s, Type.label.copy(fontSize = size, lineHeight = size * 1.2f)), color, at)
}
