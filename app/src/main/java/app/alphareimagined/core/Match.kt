package app.alphareimagined.core

import kotlin.math.abs

/**
 * Reconoce el mismo archivo aunque llegue por otro camino. Por cable la fecha es la de escritura en
 * la tarjeta y por Wi-Fi la de disparo: coinciden el nombre y el tamaño exacto, pero no el segundo.
 */
class Known<T>(rows: Iterable<Pair<String, T>>) {
    private class Row<T>(val key: String, val second: Long, val value: T)

    private val bySize = HashMap<String, MutableList<Row<T>>>()
    private val byName = HashMap<String, MutableList<Row<T>>>()

    init {
        for ((key, value) in rows) {
            val f = key.split('|')
            if (f.size != 3) continue
            val row = Row(key, f[2].toLongOrNull() ?: 0, value)
            bySize.getOrPut(f[0] + "|" + f[1]) { ArrayList(1) } += row
            byName.getOrPut(f[0]) { ArrayList(1) } += row
        }
    }

    fun find(shot: Shot): T? {
        val name = shot.name.lowercase()
        val sec = shot.takenAt / 1000
        val sized = shot.size > 0 && !shot.reduced
        val rows = (if (sized) bySize["$name|${shot.size}"] else byName[name]) ?: return null
        // Un clip con el mismo nombre y los mismos bytes es el mismo clip.
        if (sized && shot.kind == Kind.VIDEO) return rows.first().value
        return rows.minBy { abs(it.second - sec) }.takeIf { abs(it.second - sec) <= SLACK }?.value
    }

    private companion object { const val SLACK = 180L }
}
