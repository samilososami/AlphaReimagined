package app.alphareimagined.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Las dobles exposiciones de siempre. Cuatro son las que traen las cámaras que las hacen (sumar, promediar, lo claro, lo oscuro) y
 * las otras, las que se hacían en el laboratorio. [solo], si le basta una foto. [kinds], de cuántas maneras se puede hacer.
 */
enum class Blend(val solo: Boolean = false, val kinds: Int = 1) {
    /** El segundo negativo solo se ve dentro del sujeto del primero, sobre papel claro, sobre negro o con su propio fondo. */
    SILHOUETTE(kinds = 3),
    CLASSIC, ADD, LIGHTS, SHADOWS,
    /** Cada foto, con una tinta. */
    INKS(kinds = 4),
    /** El mismo sujeto varias veces: hacia la derecha, hacia la izquierda o hacia los dos lados. */
    ECHO(true, 3),
    /** La foto con su reflejo: abajo, al lado o los dos. */
    MIRROR(true, 3),
}

/** Cómo se juntan: el estilo, cuánto pesa la segunda (de 0 a 1) y cuál de sus variantes. */
data class Mix(val blend: Blend, val weight: Float = blend.usual, val kind: Int = 0)

/** El peso con el que cada uno suele quedar bien. */
val Blend.usual get() = when (this) { Blend.SILHOUETTE -> .4f; Blend.ECHO -> .6f; else -> .5f }

/**
 * Dónde cae la segunda foto sobre la primera: su centro (de 0 a 1), cuánto se amplía sobre lo justo para cubrirla, cuánto se gira
 * y si va del revés.
 */
data class Place(val x: Float = .5f, val y: Float = .5f, val zoom: Float = 1f, val turn: Float = 0f, val flip: Boolean = false)

/** Un mapa pequeño que se lee estirado a cualquier tamaño. */
class Chart(val width: Int, val height: Int, val v: FloatArray) {
    /** Una fila entera, a la altura [y] de 0 a 1, para una imagen de [out].size puntos de ancho. */
    fun row(y: Float, out: FloatArray) {
        val fy = (y * height - .5f).coerceIn(0f, height - 1f); val y0 = fy.toInt().coerceAtMost(height - 1); val y1 = min(y0 + 1, height - 1); val ty = fy - y0
        val a = y0 * width; val b = y1 * width; val k = width / out.size.toFloat()
        for (i in out.indices) {
            val fx = ((i + .5f) * k - .5f).coerceIn(0f, width - 1f); val x0 = fx.toInt().coerceAtMost(width - 1); val x1 = min(x0 + 1, width - 1); val tx = fx - x0
            val p = v[a + x0] + (v[a + x1] - v[a + x0]) * tx; val q = v[b + x0] + (v[b + x1] - v[b + x0]) * tx
            out[i] = p + (q - p) * ty
        }
    }

    /** La media de los alrededores de cada punto. */
    fun blur(r: Int): Chart {
        val t = FloatArray(v.size); val o = FloatArray(v.size); val n = 2 * r + 1
        for (y in 0 until height) { var s = 0f; val a = y * width; for (k in -r..r) s += v[a + k.coerceIn(0, width - 1)]; for (x in 0 until width) { t[a + x] = s / n; s += v[a + min(x + r + 1, width - 1)] - v[a + max(x - r, 0)] } }
        for (x in 0 until width) { var s = 0f; for (k in -r..r) s += t[k.coerceIn(0, height - 1) * width + x]; for (y in 0 until height) { o[y * width + x] = s / n; s += t[min(y + r + 1, height - 1) * width + x] - t[max(y - r, 0) * width + x] } }
        return Chart(width, height, o)
    }

    inline fun map(f: (Int) -> Float) = Chart(width, height, FloatArray(v.size) { f(it) })
}

/**
 * Lo que se sabe del primer negativo antes de mezclarlo: su luz, dónde está el sujeto y entre qué valores se mueve. Se mide en
 * pequeño y vale para cualquier tamaño, así que lo que se ve al editar es lo que se guarda.
 */
class Negative(small: IntArray, val width: Int, val height: Int, subject: FloatArray?) {
    /** La luz suavizada: lo que se separa de ella son los rasgos. */
    internal val soft: Chart
    /** El recorte se ciñe a los bordes de la foto a la que se aplica: es una recta de su luz en cada sitio. */
    internal val slope: Chart?
    internal val base: Chart?
    internal val rim: Chart?
    internal val low: Float
    internal val high: Float
    /** El recuadro del sujeto, de 0 a 1: izquierda, arriba, derecha y abajo. */
    val box: FloatArray?
    /** Si el recorte es de fiar. En un primerísimo plano no lo hay, y entonces se va por la luz. */
    val cut: Boolean get() = slope != null
    /** Qué parte de la foto ocupa el sujeto. */
    val share: Float
    /** La luz media, y qué parte es casi blanca y casi negra. */
    val key: Float; val bright: Float; val dark: Float

    init {
        val l = Chart(width, height, FloatArray(small.size) { luma(small[it]) })
        val r = max(2, width / 80); soft = l.blur(r).blur(r)
        key = l.v.average().toFloat(); bright = l.v.count { it > .78f } / l.v.size.toFloat(); dark = l.v.count { it < .16f } / l.v.size.toFloat()
        val inside = subject?.count { it > .5f } ?: 0; share = inside / l.v.size.toFloat()
        val unsure = subject?.count { it > .1f && it < .9f } ?: 0
        // Medido con fotos: los recortes buenos dudan en menos de la mitad de lo que ocupan, y los malos, en casi todo.
        val good = subject != null && share > .01f && share < .75f && unsure < inside * .65f
        if (!good) { slope = null; base = null; rim = null; box = null } else {
            // Un filtro guiado: el recorte, que viene a bulto, toma los bordes de la foto.
            val m = Chart(width, height, subject!!); val q = max(2, width / 90)
            val ml = l.blur(q); val mm = m.blur(q); val lm = l.map { l.v[it] * m.v[it] }.blur(q); val ll = l.map { l.v[it] * l.v[it] }.blur(q)
            val a = l.map { (lm.v[it] - ml.v[it] * mm.v[it]) / (ll.v[it] - ml.v[it] * ml.v[it] + 4e-4f) }; val b = l.map { mm.v[it] - a.v[it] * ml.v[it] }
            slope = a.blur(q); base = b.blur(q)
            rim = l.map { mask(slope.v[it] * l.v[it] + base.v[it]) }.let { it.blur(max(2, width / 120)).blur(max(2, width / 120)) }
            val xs = ArrayList<Int>(); val ys = ArrayList<Int>(); for (i in subject.indices) if (subject[i] > .5f) { xs += i % width; ys += i / width }
            xs.sort(); ys.sort(); fun ArrayList<Int>.at(p: Float) = this[(p * (size - 1)).toInt()]
            box = floatArrayOf(xs.at(.01f) / width.toFloat(), ys.at(.01f) / height.toFloat(), (xs.at(.99f) + 1) / width.toFloat(), (ys.at(.99f) + 1) / height.toFloat())
        }
        val own = (if (good) FloatArray(inside).also { o -> var n = 0; for (i in l.v.indices) if (subject!![i] > .5f) o[n++] = l.v[i] } else l.v.copyOf()).also { it.sort() }
        low = own[((if (good) .03f else .03f) * (own.size - 1)).toInt()]; high = max(own[((if (good) .97f else .92f) * (own.size - 1)).toInt()], low + .15f)
    }

    /** Dónde poner la segunda para que llene al sujeto y se reconozca dentro de él. [ratio] es su ancho entre su alto. */
    fun fill(ratio: Float): Place {
        val b = box ?: return Place(); val own = width / height.toFloat()
        val w = (b[2] - b[0]) * 1.12f; val h = (b[3] - b[1]) * 1.12f
        // Cuánto mide la segunda cuando cubre justo la primera, en partes de la primera.
        val cw = max(1f, ratio / own); val ch = max(1f, own / ratio)
        return Place((b[0] + b[2]) / 2, (b[1] + b[3]) / 2, max(w / cw, h / ch).coerceIn(.2f, 1f))
    }

    companion object { internal fun mask(v: Float) = ((v - .15f) / .7f).coerceIn(0f, 1f) }
}

internal fun luma(p: Int) = (.2126f * (p shr 16 and 255) + .7152f * (p shr 8 and 255) + .0722f * (p and 255)) / 255f

/** La mesa donde se juntan los dos negativos. La luz se suma como en el sensor: en lineal, no sobre los valores ya codificados. */
object Twice {
    private val LIN = FloatArray(256) { i -> val c = i / 255f; if (c <= .04045f) c / 12.92f else ((c + .055f) / 1.055f).pow(2.4f) }
    private val ENC = IntArray(4097) { i -> val x = i / 4096f; ((if (x <= .0031308f) x * 12.92f else 1.055f * x.pow(1 / 2.4f) - .055f) * 255 + .5f).toInt().coerceIn(0, 255) }
    private val POW = FloatArray(1025) { i -> (i / 1024f + .004f).pow(3.2f) }
    private val TONE = FloatArray(1025) { i -> (i / 1024f).pow(1.45f) }
    private fun enc(x: Float) = ENC[(x.coerceIn(0f, 1f) * 4096 + .5f).toInt()]
    private fun byte(x: Float) = (x.coerceIn(0f, 1f) * 255 + .5f).toInt()
    private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b

    /** Las parejas de tintas: rojo y azul, naranja y verde azulado, magenta y verde, y sepia y negro. */
    private val INKS = arrayOf(
        floatArrayOf(.93f, .22f, .15f) to floatArrayOf(.04f, .42f, .62f), floatArrayOf(.96f, .50f, .08f) to floatArrayOf(.02f, .46f, .47f),
        floatArrayOf(.88f, .10f, .48f) to floatArrayOf(.16f, .52f, .24f), floatArrayOf(.72f, .47f, .26f) to floatArrayOf(.13f, .14f, .20f),
    )
    private val PAPER = floatArrayOf(.97f, .95f, .92f)

    /** Cuánto se separa cada copia en [Blend.ECHO], en partes del ancho. */
    const val STEP = .11f

    /**
     * Mezcla una fila. [a] es la primera foto y [b], la segunda ya colocada encima; las dos, de [w] puntos, desde [at] en cada matriz.
     * [y] es la altura de la fila, de 0 a 1. Escribe en [out].
     */
    fun row(m: Mix, n: Negative, a: IntArray, b: IntArray, out: IntArray, at: Int, w: Int, y: Float, work: Work) {
        val wa = min(1f, 2 * (1 - m.weight)); val wb = min(1f, 2 * m.weight)
        when (m.blend) {
            Blend.CLASSIC -> { val ka = (1 - m.weight) * 1.24f; val kb = m.weight * 1.24f; each(a, b, out, at, w) { p, q -> val x = p * ka + q * kb; x / (1 + x * .12f) * 1.12f } }
            Blend.ADD -> each(a, b, out, at, w) { p, q -> val x = (p * wa + q * wb) * 1.15f; x * (1 + x / 4.4f) / (1 + x * .62f) }
            Blend.LIGHTS, Blend.MIRROR -> {
                val ka = min(2 * (1 - m.weight), 1.6f); val kb = min(2 * m.weight, 1.6f)
                for (i in at until at + w) {
                    val p = a[i]; val q = b[i]
                    val r0 = LIN[p shr 16 and 255] * ka; val g0 = LIN[p shr 8 and 255] * ka; val b0 = LIN[p and 255] * ka
                    val r1 = LIN[q shr 16 and 255] * kb; val g1 = LIN[q shr 8 and 255] * kb; val b1 = LIN[q and 255] * kb
                    // Gana la más clara, pero el relevo es suave: con un corte seco salen dientes de sierra.
                    val s0 = POW[(min(1f, .2126f * r0 + .7152f * g0 + .0722f * b0) * 1024).toInt()]; val s1 = POW[(min(1f, .2126f * r1 + .7152f * g1 + .0722f * b1) * 1024).toInt()]; val k = s1 / (s0 + s1)
                    out[i] = rgb(enc(r0 + (r1 - r0) * k), enc(g0 + (g1 - g0) * k), enc(b0 + (b1 - b0) * k))
                }
            }
            Blend.SHADOWS -> for (i in at until at + w) {
                val p = a[i]; val q = b[i]
                fun f(s: Int): Int { val u = LIN[(255 - (255 - (p shr s and 255)) * wa).toInt()] * LIN[(255 - (255 - (q shr s and 255)) * wb).toInt()]; return enc(u * 1.35f / (1 + u * .35f)) }
                out[i] = rgb(f(16), f(8), f(0))
            }
            Blend.INKS -> {
                val (i1, i2) = INKS[m.kind.coerceIn(INKS.indices)]
                for (i in at until at + w) {
                    val u = 1 - ((luma(a[i]) - .05f) * 1.15f).coerceIn(0f, 1f); val v = 1 - ((luma(b[i]) - .05f) * 1.15f).coerceIn(0f, 1f)
                    fun f(c: Int) = byte((1 - (1 - i1[c]) * u * wa) * (1 - (1 - i2[c]) * v * wb) * PAPER[c])
                    out[i] = rgb(f(0), f(1), f(2))
                }
            }
            Blend.ECHO -> echo(m, n, a, out, at, w, y, work)
            Blend.SILHOUETTE -> silhouette(m, n, a, b, out, at, w, y, work, wa, wb)
        }
    }

    private inline fun each(a: IntArray, b: IntArray, out: IntArray, at: Int, w: Int, f: (Float, Float) -> Float) {
        for (i in at until at + w) { val p = a[i]; val q = b[i]; out[i] = rgb(enc(f(LIN[p shr 16 and 255], LIN[q shr 16 and 255])), enc(f(LIN[p shr 8 and 255], LIN[q shr 8 and 255])), enc(f(LIN[p and 255], LIN[q and 255]))) }
    }

    /** Sitio para las cuentas de una fila. Cada hilo, el suyo. */
    class Work(w: Int) { internal val a = FloatArray(w); internal val b = FloatArray(w); internal val c = FloatArray(w); internal val d = FloatArray(w); internal val mask = FloatArray(w) }

    private fun mask(n: Negative, a: IntArray, at: Int, w: Int, y: Float, k: Work) {
        val s = n.slope; if (s == null) { k.mask.fill(1f, 0, w); return }
        s.row(y, k.a); n.base!!.row(y, k.b)
        for (i in 0 until w) k.mask[i] = Negative.mask(k.a[i] * luma(a[at + i]) + k.b[i])
    }

    private fun silhouette(m: Mix, n: Negative, a: IntArray, b: IntArray, out: IntArray, at: Int, w: Int, y: Float, k: Work, wa: Float, wb: Float) {
        mask(n, a, at, w, y, k); n.soft.row(y, k.c); n.rim?.row(y, k.d)
        val span = 1 / (n.high - n.low); val whole = if (n.cut) .82f else 1f; val paper = if (m.kind == 1) .035f else .965f
        for (i in 0 until w) {
            val p = a[at + i]; val q = b[at + i]; val l = luma(p); val s = k.mask[i]
            // Los rasgos del primero se ven también donde manda el segundo.
            val trait = ((l - k.c[i]) * 1.5f).coerceIn(-.35f, .25f) * (.35f + .65f * wa)
            // Y el contorno no se pierde aunque el segundo sea tan claro como el papel.
            val edge = if (n.rim == null || m.kind == 2) 1f else if (m.kind == 1) 1 + .25f * (1 - k.d[i]).coerceIn(0f, 1f) * s else 1 - .45f * (1 - k.d[i]).coerceIn(0f, 1f) * s
            fun f(sh: Int): Int {
                val c = (p shr sh and 255) / 255f; val t = TONE[((l + (c - l) * .5f - n.low) * span).coerceIn(0f, 1f).times(1024).toInt()] * whole * wa
                var x = 1 - (1 - t) * (1 - (q shr sh and 255) / 255f * .92f * wb); x = (x + trait * (1 - .3f * x)) * edge
                return byte(x.coerceIn(0f, 1f) * s + (if (m.kind == 2) c else paper) * (1 - s))
            }
            out[at + i] = rgb(f(16), f(8), f(0))
        }
    }

    private fun echo(m: Mix, n: Negative, a: IntArray, out: IntArray, at: Int, w: Int, y: Float, k: Work) {
        mask(n, a, at, w, y, k)
        // Sin sujeto que recortar se repite la foto entera, más tenue.
        val full = if (n.cut) 1f else .55f; val gone = m.weight * 1.25f
        val steps = when (m.kind) { 0 -> intArrayOf(3, 2, 1); 1 -> intArrayOf(-3, -2, -1); else -> intArrayOf(2, -2, 1, -1) }
        val far = IntArray(steps.size) { (steps[it] * STEP * w).toInt() }; val part = FloatArray(steps.size) { (gone * (1 - .22f * (kotlin.math.abs(steps[it]) - 1))).coerceIn(0f, 1f) * full }
        for (i in 0 until w) {
            val p = a[at + i]; val s = if (n.cut) k.mask[i] else 0f
            if (s >= .999f) { out[at + i] = p or (255 shl 24); continue }
            var r = LIN[p shr 16 and 255]; var g = LIN[p shr 8 and 255]; var b = LIN[p and 255]; val r0 = r; val g0 = g; val b0 = b
            for (j in far.indices) {
                val x = i - far[j]; if (x < 0 || x >= w) continue
                val t = k.mask[x] * part[j]; if (t <= 0f) continue
                val q = a[at + x]; r += (LIN[q shr 16 and 255] - r) * t; g += (LIN[q shr 8 and 255] - g) * t; b += (LIN[q and 255] - b) * t
            }
            // El de verdad, siempre delante.
            out[at + i] = rgb(enc(r + (r0 - r) * s), enc(g + (g0 - g) * s), enc(b + (b0 - b) * s))
        }
    }
}
