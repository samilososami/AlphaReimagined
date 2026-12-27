package app.alphareimagined.core

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Con qué curva se grabó un vídeo. [title] es como la llama Sony; [log], si hay que revelarlo para que se vea bien. */
enum class Gamma(val title: String, val gamut: String, val log: Boolean) {
    SLOG2("S-Log2", "S-Gamut", true), SLOG3("S-Log3", "S-Gamut3", true), SLOG3_CINE("S-Log3", "S-Gamut3.Cine", true), HLG("HLG", "BT.2020", true), PLAIN("Rec.709", "Rec.709", false);

    companion object {
        /** El nombre que escribe la cámara en los datos del vídeo. */
        fun named(curve: String?, colors: String? = null): Gamma? = when (curve?.trim()?.lowercase()) {
            null, "" -> null
            "s-log2" -> SLOG2
            "s-log3" -> if (colors?.contains("cine", true) == true) SLOG3_CINE else SLOG3
            "s-log3-cine" -> SLOG3_CINE
            "rec2100-hlg", "hlg", "arib-std-b67" -> HLG
            else -> PLAIN
        }

        /** El código que va grabado con cada fotograma (SMPTE RDD 18): los cuatro últimos bytes de su etiqueta. */
        fun coded(tail: Int): Gamma = when (tail) { 0x01010508 -> SLOG2; 0x01010604 -> SLOG3; 0x01010605 -> SLOG3_CINE; 0x01010608, 0x010b0000 -> HLG; else -> PLAIN }
    }
}

/** Matrices de 3x3, por filas. */
internal typealias Mat = FloatArray

internal fun Mat.mul(o: Mat) = FloatArray(9) { i -> val r = i / 3 * 3; val c = i % 3; this[r] * o[c] + this[r + 1] * o[c + 3] + this[r + 2] * o[c + 6] }

internal fun Mat.inverse(): Mat {
    val d = DoubleArray(9) { this[it].toDouble() }
    val a = d[4] * d[8] - d[5] * d[7]; val b = d[5] * d[6] - d[3] * d[8]; val c = d[3] * d[7] - d[4] * d[6]
    val k = 1 / (d[0] * a + d[1] * b + d[2] * c)
    return doubleArrayOf(a, d[2] * d[7] - d[1] * d[8], d[1] * d[5] - d[2] * d[4], b, d[0] * d[8] - d[2] * d[6], d[2] * d[3] - d[0] * d[5], c, d[1] * d[6] - d[0] * d[7], d[0] * d[4] - d[1] * d[3]).let { m -> FloatArray(9) { (m[it] * k).toFloat() } }
}

/**
 * De la señal de la cámara a la luz de la escena, y de ahí a la pantalla. La luz se mide con el gris medio en 0,18 y va siempre
 * en los colores de Rec.709, aunque alguno se salga y sea negativo. Las curvas son las que publica Sony y la de BT.2100.
 *
 * Todo lo de aquí lo hace también la gráfica al pintar un vídeo (`film/Shades.kt`): si se cambia en un sitio, en el otro también.
 */
object Tone {
    private fun primaries(rx: Double, ry: Double, gx: Double, gy: Double, bx: Double, by: Double): Mat {
        fun xyz(x: Double, y: Double) = doubleArrayOf(x / y, 1.0, (1 - x - y) / y)
        val r = xyz(rx, ry); val g = xyz(gx, gy); val b = xyz(bx, by); val w = xyz(.3127, .3290)
        val m = FloatArray(9) { i -> listOf(r, g, b)[i % 3][i / 3].toFloat() }
        val inv = m.inverse(); val s = FloatArray(3) { i -> (inv[i * 3] * w[0] + inv[i * 3 + 1] * w[1] + inv[i * 3 + 2] * w[2]).toFloat() }
        return FloatArray(9) { m[it] * s[it % 3] }
    }

    private val REC709 = primaries(.64, .33, .30, .60, .15, .06)
    private val REC2020 = primaries(.708, .292, .170, .797, .131, .046)
    private val SGAMUT3 = primaries(.730, .280, .140, .855, .100, -.050)
    private val SGAMUT3_CINE = primaries(.766, .275, .225, .800, .089, -.087)
    private val SAME = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    private fun gamut(g: Gamma) = when (g) { Gamma.SLOG2, Gamma.SLOG3 -> SGAMUT3; Gamma.SLOG3_CINE -> SGAMUT3_CINE; Gamma.HLG -> REC2020; Gamma.PLAIN -> REC709 }
    /** De los colores con los que se grabó a los de Rec.709. */
    val home: Map<Gamma, Mat> = Gamma.entries.associateWith { if (it == Gamma.PLAIN) SAME else REC709.inverse().mul(gamut(it)) }
    /** Y al revés: para los LUTs que esperan la señal tal como sale de la cámara. */
    val away: Map<Gamma, Mat> = home.mapValues { it.value.inverse() }

    // Las curvas. La señal va de 0 a 1 sobre los 1023 valores de 10 bits, no sobre el tramo legal.

    fun linear(g: Gamma, v: Float): Float = when (g) {
        Gamma.SLOG3, Gamma.SLOG3_CINE -> (v * 1023f).let { c -> if (c >= CUT3) 10f.pow((c - 420f) / 261.5f) * .19f - .01f else (c - 95f) * .01125f / (CUT3 - 95f) }
        Gamma.SLOG2 -> ((v * 1023f - 64f) / 876f).let { t -> (if (t >= CUT2) 10f.pow((t - .646596f) / .432699f) - .037584f else (t - CUT2) / 5f) * (219f / 155f * .9f) }
        // El blanco de BT.2100 está en el 26,5 % de la señal lineal: ahí se pone el 90 % de reflexión.
        Gamma.HLG -> (if (v <= .5f) v * v / 3f else (exp((v - .55991073f) / .17883277f) + .28466892f) / 12f) * (.9f / .2650f)
        Gamma.PLAIN -> v
    }

    fun code(g: Gamma, x: Float): Float = when (g) {
        Gamma.SLOG3, Gamma.SLOG3_CINE -> (if (x >= .01125f) 420f + log10((x + .01f) / .19f) * 261.5f else x * (CUT3 - 95f) / .01125f + 95f) / 1023f
        Gamma.SLOG2 -> (x / (219f / 155f * .9f)).let { r -> (if (r >= 0f) .432699f * log10(r + .037584f) + .646596f else r * 5f + CUT2) * 876f / 1023f + 64f / 1023f }
        Gamma.HLG -> (x / (.9f / .2650f)).coerceAtLeast(0f).let { e -> if (e <= 1f / 12f) kotlin.math.sqrt(3f * e) else .17883277f * ln(12f * e - .28466892f) + .55991073f }
        Gamma.PLAIN -> x
    }

    private fun log10(x: Float) = ln(x) * .4342944819f
    internal const val CUT3 = 171.21029f
    internal const val CUT2 = .030001223f

    /** La señal de un punto, en [rgb], pasa a ser luz. */
    fun develop(g: Gamma, rgb: FloatArray) {
        if (g == Gamma.PLAIN) { NATURAL.undo(rgb); return }
        for (i in 0..2) rgb[i] = linear(g, rgb[i])
        turn(home.getValue(g), rgb)
    }

    /** La luz pasa a ser la señal que habría grabado la cámara con esa curva. */
    fun record(g: Gamma, rgb: FloatArray) {
        if (g == Gamma.PLAIN) { NATURAL.apply(rgb); return }
        turn(away.getValue(g), rgb)
        for (i in 0..2) rgb[i] = code(g, rgb[i])
    }

    fun turn(m: Mat, v: FloatArray) {
        val r = v[0]; val g = v[1]; val b = v[2]
        v[0] = m[0] * r + m[1] * g + m[2] * b; v[1] = m[3] * r + m[4] * g + m[5] * b; v[2] = m[6] * r + m[7] * g + m[8] * b
    }

    /** El revelado sin gracias: colores ciertos y contraste de foto normal. Sobre él van los LUTs que esperan Rec.709. */
    val NATURAL = View(1.28f, .125f, 1f)
}

/**
 * De la luz de la escena a la pantalla: una curva en S con hombro largo, para que las luces fuertes se apaguen hacia el blanco
 * sin cortarse. [contrast] es la pendiente en el centro; [grey], dónde queda el gris medio; [color], cuánto color.
 */
class View(val contrast: Float, val grey: Float, val color: Float) {
    internal val knee = .18f.pow(contrast) * (1f / grey - 1f)

    fun apply(v: FloatArray) {
        Tone.turn(IN, v)
        for (i in 0..2) { val x = max(v[i], 0f).pow(contrast); v[i] = x / (x + knee) }
        Tone.turn(OUT, v)
        val l = .2126f * v[0] + .7152f * v[1] + .0722f * v[2]
        for (i in 0..2) v[i] = l + (v[i] - l) * color
        // Lo que se sale de la pantalla se acerca a su gris hasta que cabe: mantiene el tono.
        val low = min(v[0], min(v[1], v[2]))
        val k = if (low < 0f) l / max(l - low, 1e-9f) else 1f
        for (i in 0..2) v[i] = ((l + (v[i] - l) * k) / TOP).coerceIn(0f, 1f).pow(1f / 2.4f)
    }

    /** El camino contrario: de una imagen normal a la luz que la habría dado. */
    fun undo(v: FloatArray) {
        for (i in 0..2) v[i] = v[i].coerceIn(0f, 1f).pow(2.4f) * TOP
        Tone.turn(OUT_BACK, v)
        for (i in 0..2) { val y = v[i].coerceIn(1e-6f, .985f); v[i] = (knee * y / (1f - y)).pow(1f / contrast) }
        Tone.turn(IN_BACK, v)
    }

    companion object {
        /** El blanco de la pantalla llega un poco antes que el infinito. */
        internal const val TOP = .955f
        /** Antes de la curva se mezclan un poco los colores: así uno muy vivo se aclara en vez de quemarse. Después se separan casi igual. */
        private fun blend(by: Float): Mat {
            val m = floatArrayOf(.86f, .09f, .05f, .075f, .86f, .065f, .065f, .095f, .84f)
            return FloatArray(9) { (if (it % 4 == 0) 1 - by else 0f) + m[it] * by }.let { a -> FloatArray(9) { i -> a[i] / (a[i / 3 * 3] + a[i / 3 * 3 + 1] + a[i / 3 * 3 + 2]) } }
        }
        internal val IN = blend(.75f)
        internal val OUT_BACK = blend(.6f)
        internal val OUT = OUT_BACK.inverse()
        internal val IN_BACK = IN.inverse()
    }
}
