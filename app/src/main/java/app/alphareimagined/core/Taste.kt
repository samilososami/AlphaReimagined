package app.alphareimagined.core

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ln

/**
 * El criterio para elegir LUT (`tools/taste.py`). Sobre la huella que da el modelo de reconocer fotos, una capa que aprendió de
 * fotos retocadas a mano qué color queda mejor, y unas frases que dicen qué hay en la escena.
 */
class Taste(input: InputStream) {
    private class Scene(val name: String, val usual: Float, val spread: Float, val words: FloatArray)
    private val weights: FloatArray
    private val spread: Float
    private val scenes: List<Scene>

    init {
        val b = ByteBuffer.wrap(input.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val n = b.int; val d = b.int; spread = b.float
        fun row() = FloatArray(d) { b.float }
        weights = row()
        scenes = List(n) { val name = ByteArray(12).also(b::get); Scene(String(name).trimEnd('\u0000'), b.float, b.float, row()) }
    }

    private fun dot(p: ShortArray, w: FloatArray): Float { var s = 0f; for (i in w.indices) s += p[i] * w[i]; return s / 32000f }

    /** Cuánto gusta una imagen. Solo sirve para comparar versiones de la misma. */
    fun like(p: ShortArray) = dot(p, weights) / spread

    /** Lo que hay en la escena: por encima de 1, claramente; por debajo de 0, no. Para que sea de noche tiene que haber poca luz ([dark]). */
    fun scene(prints: List<ShortArray>, dark: Boolean): Map<String, Float> {
        val m = scenes.associateTo(HashMap()) { s -> s.name to (prints.sumOf { dot(it, s.words).toDouble() }.toFloat() / prints.size - s.usual) / s.spread }
        val night = (m["night"] ?: 0f).let { if (dark) it else minOf(it, .3f) }
        m["night"] = night; m["neon"] = minOf(m["neon"] ?: 0f, night + .3f)
        return m
    }

    companion object {
        /** Cómo encaja un LUT con lo que hay. Lo primero que se dice de él pesa más. */
        fun fit(fits: List<String>, scene: Map<String, Float>): Float {
            var sum = 0f; var all = 0f
            for ((i, f) in fits.withIndex()) { val w = if (i == 0) 1f else .6f; sum += w * (scene[f] ?: 0f).coerceIn(-1.5f, 2.5f); all += w }
            // Quitar el color o envejecer la imagen no es algo que se espere sin pedirlo: tiene que venir muy a cuento. Y los de noche, de noche.
            val odd = when (fits.firstOrNull()) { "mono" -> 1.6f; "vintage" -> .7f; "night", "neon" -> if ((scene["night"] ?: 0f) > .3f) 0f else 1.3f; else -> 0f }
            return (if (all == 0f) 0f else sum / all) - odd
        }

        /**
         * Cuántos pasos de luz conviene sumar. En log se suele exponer de más a propósito, y otras veces falta: se lleva la luz media
         * hacia su sitio sin llegar del todo, y a una escena de noche se la deja ser de noche.
         */
        fun stops(light: List<FloatArray>, night: Boolean): Float {
            val y = lumas(light); if (y.isEmpty()) return 0f
            fun log2(x: Double) = ln(x) / ln(2.0)
            y.sort(); val high = y[(y.size * .95).toInt().coerceAtMost(y.lastIndex)].toDouble()
            var s = (log2(if (night) .035 else .115) - log2(key(light).toDouble())) * .7
            // La nieve es blanca: no se oscurece más de lo que haga falta para que las luces quepan, ni se aclara hasta quemarlas.
            s = s.coerceIn(minOf(0.0, log2(1.15 / high)).coerceAtLeast(-2.0), maxOf(0.0, log2(2.6 / high)).coerceAtMost(if (night) .7 else 1.7))
            return if (kotlin.math.abs(s) < .3) 0f else (Math.round(s * 3) / 3.0).toFloat()
        }

        private fun lumas(light: List<FloatArray>): FloatArray { val o = FloatArray(light.sumOf { it.size / 3 }); var n = 0; for (l in light) for (i in 0 until l.size / 3 * 3 step 3) o[n++] = (.2126f * l[i] + .7152f * l[i + 1] + .0722f * l[i + 2]).coerceIn(.0008f, 6f); return o }

        /** La luz media de la escena. Un gris medio bien expuesto es 0,18. */
        fun key(light: List<FloatArray>): Float { val y = lumas(light); if (y.isEmpty()) return .18f; var s = 0.0; for (v in y) s += ln(v.toDouble()); return kotlin.math.exp(s / y.size).toFloat() }

        /** Por debajo de esto, la luz es de noche o casi. */
        const val DARK = .07f

        /** Lo que se resta a un LUT que cambia mucho la imagen: para proponerlo sin que nadie lo pida, mejor que respete lo que hay. */
        fun far(from: IntArray, to: IntArray): Float {
            var sum = 0L; for (i in from.indices) for (c in 0..16 step 8) sum += kotlin.math.abs((from[i] shr c and 255) - (to[i] shr c and 255))
            return 14f * (sum / (from.size * 3f * 255f) - .05f).coerceAtLeast(0f)
        }
    }
}
