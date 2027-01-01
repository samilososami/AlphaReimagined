package app.alphareimagined.film

import android.content.Context
import app.alphareimagined.Frame
import app.alphareimagined.core.Trace

/** Fotogramas en pequeño, a esas horas, y cómo venía el color. */
internal fun glimpse(context: Context, c: Clip, at: List<Long>, side: Int): Pair<Signal, List<Frame>> {
    val e = Enlarger(grain = false)
    try {
        val k = side / maxOf(c.width, c.height).toFloat(); val w = (c.width * k).toInt().coerceAtLeast(2); val h = (c.height * k).toInt().coerceAtLeast(2)
        Projector(context, c.uri, e, c.signal).use { p ->
            val out = ArrayList<Frame>()
            p.pick(at) { i, us -> if (i == 0) e.check(p.signal); if (out.none { it.at == us }) out += upright(Frame(us, w, h, e.grab(Recipe(null), p.signal, w, h)), c.turn) }
            // Sin ese camino manda la gráfica, y algunas tratan un vídeo de rango completo como si no lo fuera: se nota en las sombras y en las luces.
            var stretched = false
            if (!e.bare && p.signal.full && c.signal.origin == null) brightness(context, c.uri)?.let { real ->
                p.pick(listOf(0L)) { _, _ ->
                    val x = e.grab(Recipe(null), p.signal, w, h)
                    stretched = stretched(real, spread(FloatArray(x.size) { i -> (.2126f * (x[i] shr 16 and 255) + .7152f * (x[i] shr 8 and 255) + .0722f * (x[i] and 255)) / 255 }))
                }
            }
            if (stretched) Trace.add("The graphics chip ignores the full range of this video: corrected")
            return p.signal.copy(stretched = stretched) to out.sortedBy { it.at }
        }
    } finally { e.close() }
}

private fun upright(f: Frame, turn: Int): Frame = when ((turn % 360 + 360) % 360) {
    90 -> Frame(f.at, f.height, f.width, IntArray(f.pixels.size) { i -> val x = i % f.height; val y = i / f.height; f.pixels[(f.height - 1 - x) * f.width + y] })
    180 -> Frame(f.at, f.width, f.height, f.pixels.reversedArray())
    270 -> Frame(f.at, f.height, f.width, IntArray(f.pixels.size) { i -> val x = i % f.height; val y = i / f.height; f.pixels[x * f.width + f.width - 1 - y] })
    else -> f
}
