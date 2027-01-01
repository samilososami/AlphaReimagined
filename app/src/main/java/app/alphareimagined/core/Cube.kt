package app.alphareimagined.core

import java.io.IOException
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Un LUT: una rejilla de colores con [side] puntos por lado, el rojo primero. [takes] es la señal que espera a la entrada; la salida es siempre Rec.709. */
class Cube(val side: Int, val data: ShortArray, val takes: Gamma) {
    init { require(side in 2..129 && data.size == side * side * side * 3) }

    fun fed(g: Gamma) = Cube(side, data, g)

    /** El color de salida de uno de entrada, repartiendo entre los ocho puntos de alrededor. */
    fun at(r: Float, g: Float, b: Float, out: FloatArray) {
        val n = side - 1
        val x = r.coerceIn(0f, 1f) * n; val y = g.coerceIn(0f, 1f) * n; val z = b.coerceIn(0f, 1f) * n
        val i = x.toInt().coerceAtMost(n - 1); val j = y.toInt().coerceAtMost(n - 1); val k = z.toInt().coerceAtMost(n - 1)
        val u = x - i; val v = y - j; val w = z - k
        val row = side * 3; val sheet = side * row; val o = k * sheet + j * row + i * 3
        for (c in 0..2) {
            fun p(at: Int) = (data[at + c].toInt() and 0xFFFF).toFloat()
            val a = p(o) + (p(o + 3) - p(o)) * u; val d = p(o + row) + (p(o + row + 3) - p(o + row)) * u
            val e = p(o + sheet) + (p(o + sheet + 3) - p(o + sheet)) * u; val f = p(o + sheet + row) + (p(o + sheet + row + 3) - p(o + sheet + row)) * u
            val m = a + (d - a) * v; val q = e + (f - e) * v
            out[c] = (m + (q - m) * w) / 65535f
        }
    }

    companion object {
        private fun pack(v: Float) = (v.coerceIn(0f, 1f) * 65535f).roundToInt().toShort()

        fun of(side: Int, takes: Gamma, at: (Float, Float, Float, FloatArray) -> Unit): Cube {
            val d = ShortArray(side * side * side * 3); val v = FloatArray(3); val n = (side - 1).toFloat(); var o = 0
            for (b in 0 until side) for (g in 0 until side) for (r in 0 until side) { at(r / n, g / n, b / n, v); for (c in 0..2) d[o++] = pack(v[c]) }
            return Cube(side, d, takes)
        }

        /** De una tanda de bytes, uno por color: así van las miniaturas dentro de la app. */
        fun small(b: ByteArray, from: Int, side: Int, takes: Gamma) = Cube(side, ShortArray(side * side * side * 3) { ((b[from + it].toInt() and 255) * 257).toShort() }, takes)

        /** Una imagen Hald: los mismos colores, puestos en fila en un PNG cuadrado. */
        fun hald(pixels: IntArray, takes: Gamma): Cube {
            val side = Math.cbrt(pixels.size.toDouble()).roundToInt()
            if (side < 2 || side * side * side != pixels.size) throw Told(say.lutUnreadable)
            val d = ShortArray(pixels.size * 3)
            for ((i, p) in pixels.withIndex()) for (c in 0..2) d[i * 3 + c] = ((p shr (16 - 8 * c) and 255) * 257).toShort()
            // Las hay de 144 por lado: de sobra, y ocho veces más memoria.
            return if (side <= 65) Cube(side, d, takes) else { val big = d; of(33, takes) { r, g, b, v -> pick(big, side, r, g, b, v) } }
        }

        private fun pick(d: ShortArray, side: Int, r: Float, g: Float, b: Float, v: FloatArray) {
            val n = side - 1; val x = r * n; val y = g * n; val z = b * n
            v.fill(0f)
            for (m in 0..7) {
                val i = (x.toInt() + (m and 1)).coerceAtMost(n); val j = (y.toInt() + (m shr 1 and 1)).coerceAtMost(n); val k = (z.toInt() + (m shr 2)).coerceAtMost(n)
                val w = (if (m and 1 == 1) x - x.toInt() else 1 - x + x.toInt()) * (if (m and 2 == 2) y - y.toInt() else 1 - y + y.toInt()) * (if (m and 4 == 4) z - z.toInt() else 1 - z + z.toInt())
                for (c in 0..2) v[c] += w * (d[((k * side + j) * side + i) * 3 + c].toInt() and 0xFFFF) / 65535f
            }
        }

        /** Lee un .cube (con o sin curva previa) o un .3dl. [name] ayuda a saber para qué señal está hecho. */
        fun read(s: InputStream, name: String, takes: Gamma? = null): Cube {
            val b = s.readNBytesUpTo(LIMIT)
            var at = 0; var three = 0; var one = 0; var title = ""; val low = floatArrayOf(0f, 0f, 0f); val high = floatArrayOf(1f, 1f, 1f)
            var v = FloatArray(33 * 33 * 33 * 3); var n = 0; var first = 0
            while (at < b.size) {
                while (at < b.size && b[at] <= 32) at++
                if (at >= b.size) break
                val c = b[at].toInt().toChar()
                if (c.isDigit() || c == '-' || c == '+' || c == '.') {
                    val was = n
                    while (at < b.size && b[at] != '\n'.code.toByte() && b[at] != '\r'.code.toByte()) {
                        while (at < b.size && (b[at] == 32.toByte() || b[at] == 9.toByte())) at++
                        val from = at; while (at < b.size && b[at] > 32) at++
                        if (at == from) break
                        if (n == v.size) v = v.copyOf(v.size * 2)
                        v[n++] = number(b, from, at) ?: throw Told(say.lutUnreadable)
                    }
                    // Un .3dl empieza con la fila de los puntos de la rejilla.
                    if (was == 0 && (n > 3 || (n == 3 && v[0] == 0f && v[1] > 1f && v[2] > v[1]))) first = n
                } else {
                    val from = at; while (at < b.size && b[at] != '\n'.code.toByte() && b[at] != '\r'.code.toByte()) at++
                    if (c == '#') continue
                    val w = String(b, from, at - from, Charsets.UTF_8).trim().split(Regex("\\s+"))
                    fun f(i: Int) = w.getOrNull(i)?.toFloatOrNull() ?: throw Told(say.lutUnreadable)
                    when (w[0].uppercase()) {
                        "TITLE" -> title = w.drop(1).joinToString(" ").trim('"')
                        "LUT_3D_SIZE" -> three = f(1).toInt(); "LUT_1D_SIZE" -> one = f(1).toInt()
                        "DOMAIN_MIN" -> for (i in 0..2) low[i] = f(i + 1); "DOMAIN_MAX" -> for (i in 0..2) high[i] = f(i + 1)
                        "LUT_3D_INPUT_RANGE", "LUT_1D_INPUT_RANGE" -> { low.fill(f(1)); high.fill(f(2)) }
                    }
                }
            }
            val raw = when {
                first > 0 && three == 0 && one == 0 -> threeDl(v, first, n)
                three == 0 && one == 0 || three !in 0..129 || one !in 0..65536 || n < one * 3 + three * three * three * 3 -> throw Told(say.lutUnreadable)
                else -> {
                    val whole = low.all { it == 0f } && high.all { it == 1f }
                    fun curve(x: Float, c: Int): Float { val p = x * (one - 1); val i = p.toInt().coerceIn(0, one - 2); val f = p - i; return v[i * 3 + c] * (1 - f) + v[i * 3 + 3 + c] * f }
                    val base = one * 3
                    val core = if (three >= 2) Cube(three, ShortArray(three * three * three * 3) { pack(v[base + it]) }, Gamma.PLAIN) else null
                    if (core != null && one == 0 && whole) core else of(if (core == null) 33 else max(33, three).coerceAtMost(65), Gamma.PLAIN) { r, g, bl, o ->
                        fun e(x: Float, c: Int) = ((x - low[c]) / (high[c] - low[c])).coerceIn(0f, 1f)
                        val x = e(r, 0); val y = e(g, 1); val z = e(bl, 2)
                        if (one > 1) { o[0] = curve(x, 0); o[1] = curve(y, 1); o[2] = curve(z, 2) } else { o[0] = x; o[1] = y; o[2] = z }
                        core?.at(o[0], o[1], o[2], o)
                    }
                }
            }
            return raw.fed(takes ?: diet("$name $title", raw))
        }

        private fun InputStream.readNBytesUpTo(max: Int): ByteArray { val o = java.io.ByteArrayOutputStream(1 shl 20); val b = ByteArray(1 shl 16); while (true) { val k = read(b); if (k < 0) break; o.write(b, 0, k); if (o.size() > max) throw Told(say.lutUnreadable) }; return o.toByteArray() }

        /** Como toFloat, pero sin crear un texto por número: un LUT trae más de cien mil. */
        private fun number(b: ByteArray, from: Int, to: Int): Float? {
            var i = from; var neg = false
            if (b[i] == '-'.code.toByte()) { neg = true; i++ } else if (b[i] == '+'.code.toByte()) i++
            var whole = 0L; var scale = 1.0; var dot = false; var digits = 0
            while (i < to) {
                val c = b[i].toInt()
                if (c in 48..57) { if (digits < 17) { whole = whole * 10 + (c - 48); if (dot) scale *= 10 } else if (!dot) return null; digits++ }
                else if (c == '.'.code && !dot) dot = true
                else return String(b, from, to - from, Charsets.US_ASCII).toFloatOrNull()
                i++
            }
            return if (digits == 0) null else ((if (neg) -whole else whole) / scale).toFloat()
        }

        /** En los .3dl los números son enteros y el azul es el que cambia primero. */
        private fun threeDl(v: FloatArray, first: Int, n: Int): Cube {
            val side = first; if (side !in 2..65 || n - first < side * side * side * 3) throw Told(say.lutUnreadable)
            var top = 0f; for (i in first until first + side * side * side * 3) top = max(top, v[i])
            val full = listOf(255f, 1023f, 4095f, 16383f, 65535f).firstOrNull { top <= it } ?: throw Told(say.lutUnreadable)
            val d = ShortArray(side * side * side * 3); var i = first
            for (r in 0 until side) for (g in 0 until side) for (b in 0 until side) { val o = ((b * side + g) * side + r) * 3; for (c in 0..2) d[o + c] = pack(v[i++] / full) }
            return Cube(side, d, Gamma.PLAIN)
        }

        /**
         * Para qué señal está hecho un LUT. Lo suele decir su nombre; si no, se ve en lo que hace: uno para log le da al centro mucho
         * más contraste y sube las luces, porque entra una imagen gris.
         */
        fun diet(name: String, c: Cube): Gamma {
            val t = name.lowercase().replace(Regex("[ _.\\-]"), "")
            if ("slog2" in t) return Gamma.SLOG2
            if ("slog3" in t) return if ("sgamut3" in t && "cine" !in t) Gamma.SLOG3 else Gamma.SLOG3_CINE
            if ("hlg" in t) return Gamma.HLG
            val v = FloatArray(3)
            fun luma(x: Float): Float { c.at(x, x, x, v); return .2126f * v[0] + .7152f * v[1] + .0722f * v[2] }
            val steep = (luma(.5f) - luma(.3f)) / .2f; val lift = luma(.6f) - .6f
            return if (steep > 1.45f && lift > .12f) Gamma.SLOG3_CINE else Gamma.PLAIN
        }

        private const val LIMIT = 64 shl 20
    }
}

/**
 * Un fotograma ya revelado, listo para probarle LUTs: [light] es la luz de la escena, tres números por punto. Lo que necesita cada
 * tipo de LUT se calcula una vez y sirve para todos los suyos.
 */
class Plate(val width: Int, val height: Int, val light: FloatArray) {
    private val feeds = HashMap<Gamma, FloatArray>()
    /** Como la grabaría una cámara con esa curva; con [Gamma.PLAIN], como se ve sin ningún LUT. */
    fun feed(g: Gamma): FloatArray = synchronized(feeds) { feeds.getOrPut(g) {
        val o = FloatArray(light.size); val v = FloatArray(3)
        for (i in light.indices step 3) { for (c in 0..2) v[c] = light[i + c]; Tone.record(g, v); for (c in 0..2) o[i + c] = v[c] }
        o
    } }

    /** La imagen con el LUT puesto. Sin LUT, el revelado natural. */
    fun print(look: Cube?, strength: Float = 1f): IntArray {
        val base = feed(Gamma.PLAIN); val out = IntArray(width * height)
        if (look == null) { for (i in out.indices) out[i] = argb(base[i * 3], base[i * 3 + 1], base[i * 3 + 2]); return out }
        val x = feed(look.takes); val v = FloatArray(3)
        for (i in out.indices) {
            val o = i * 3; look.at(x[o], x[o + 1], x[o + 2], v)
            out[i] = argb(base[o] + (v[0] - base[o]) * strength, base[o + 1] + (v[1] - base[o + 1]) * strength, base[o + 2] + (v[2] - base[o + 2]) * strength)
        }
        return out
    }

    fun exposed(stops: Float): Plate = if (abs(stops) < .001f) this else { val k = Math.pow(2.0, stops.toDouble()).toFloat(); Plate(width, height, FloatArray(light.size) { light[it] * k }) }

    companion object {
        private fun byte(x: Float) = (x * 255f + .5f).toInt().coerceIn(0, 255)
        private fun argb(r: Float, g: Float, b: Float): Int = (255 shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)

        /** De los puntos tal como salen del vídeo a la luz de la escena. [scale], si hay que llevarlos antes a la escala de la curva. */
        fun of(pixels: IntArray, width: Int, height: Int, g: Gamma, scale: Pair<Float, Float> = 1f to 0f): Plate {
            val l = FloatArray(pixels.size * 3); val v = FloatArray(3); val (k, b) = scale
            for ((i, p) in pixels.withIndex()) { v[0] = (p shr 16 and 255) / 255f * k + b; v[1] = (p shr 8 and 255) / 255f * k + b; v[2] = (p and 255) / 255f * k + b; Tone.develop(g, v); v.copyInto(l, i * 3) }
            return Plate(width, height, l)
        }
    }
}
