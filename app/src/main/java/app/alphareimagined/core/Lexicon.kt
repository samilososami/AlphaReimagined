package app.alphareimagined.core

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer

/**
 * Buscar fotos por palabras. El modelo que entiende frases pesa mil veces más que esto y no viaja en la app: aquí van
 * unas trescientas cosas que se suelen fotografiar, con sus nombres en inglés y en español, ya convertidas en huellas.
 */
class Lexicon(input: InputStream) {
    class Word internal constructor(internal val at: Int, private val en: List<String>, private val es: List<String>, internal val forms: Set<String>) {
        val title get() = (if (say.locale.language == "es") es else en).first()
    }

    private val rows: Array<ByteArray>
    private val scale: FloatArray
    /** Cuánto se tiene que parecer una foto a cada palabra. Medido con mil fotos de COCO: unas puntúan siempre más alto que otras. */
    private val least: FloatArray
    val words: List<Word>
    /** Cada forma de decirlo, sin acentos, y qué es. */
    private val index = HashMap<String, Word>()

    init {
        val d = DataInputStream(input.buffered(1 shl 16))
        fun bytes(n: Int) = ByteArray(n).also(d::readFully)
        fun le(n: Int) = ByteBuffer.wrap(bytes(n)).order(ByteOrder.LITTLE_ENDIAN)
        val head = le(8); val n = head.int; val dim = head.int
        fun names() = String(bytes(le(2).short.toInt()), Charsets.UTF_8).split(',')
        scale = FloatArray(n); least = FloatArray(n)
        val list = ArrayList<Word>(n)
        rows = Array(n) { i ->
            val en = names(); val es = names()
            list += Word(i, en, es, (en + es).mapTo(LinkedHashSet(), ::plain))
            le(8).let { scale[i] = it.float; least[i] = it.float }
            bytes(dim)
        }
        words = list
        for (w in list) for (f in w.forms) index.putIfAbsent(f, w)
    }

    private fun score(w: Word, g: Glance): Float {
        val r = rows[w.at]; val p = g.print
        var dot = 0L
        for (i in r.indices) dot += r[i] * p[i].toInt()
        return dot * scale[w.at] / UNIT
    }

    /** Tal cual, en plural o en singular. */
    private fun look(l: List<String>): Word? = index[l.joinToString(" ")] ?: index[l.joinToString(" ") { it + "s" }]
        ?: index[l.joinToString(" ") { it.removeSuffix("s") }] ?: index[l.joinToString(" ") { it.removeSuffix("es") }]

    /** Qué cosas se han nombrado. Vacío si no se reconoce ninguna. */
    fun read(text: String): List<Word> {
        val all = plain(text).split(' ').filter { it.isNotEmpty() }
        val out = LinkedHashSet<Word>()
        var i = 0
        while (i < all.size) {
            // Primero lo más largo: «luna llena» antes que «luna».
            val n = (minOf(3, all.size - i) downTo 1).firstOrNull { k -> look(all.subList(i, i + k)) != null }
            if (n != null) { out += look(all.subList(i, i + n))!!; i += n } else i++
        }
        return out.toList()
    }

    /** Lo que encaja con lo que se lleva escrito. */
    fun suggest(text: String): List<Word> {
        val t = plain(text).trim()
        if (t.length < 2) return emptyList()
        return words.filter { w -> w.forms.any { it.startsWith(t) } }.sortedBy { w -> w.forms.filter { it.startsWith(t) }.minOf { it.length } }.take(8)
    }

    /** Las fotos donde sale todo lo nombrado, de más a menos claro. */
    fun search(text: String, glances: Map<String, Glance>): Map<String, Float> {
        val l = read(text)
        if (l.isEmpty()) return emptyMap()
        // Con varias cosas en la misma foto cada una se ve menos: se le pide menos a cada una, y que entre todas sumen.
        val ease = if (l.size > 1) .4f else 1f
        val all = l.map { w -> glances.mapValues { score(w, it.value) }.filterValues { it >= least[w.at] * ease } }
            .reduce { a, b -> a.filterKeys { it in b }.mapValues { (k, v) -> v + b.getValue(k) } }.filterValues { v -> v >= l.sumOf { least[it.at].toDouble() } * if (l.size > 1) .75 else 1.0 }
        // Se mide con las mejores: si hay perros clarísimos, no se cuelan los que solo lo parecen.
        val top = all.values.sortedDescending().let { it.getOrNull(minOf(2, it.lastIndex)) } ?: return emptyMap()
        return all.filterValues { it >= top * SHARE }
    }

    /** Lo que más hay en estas fotos, para no buscar a ciegas. */
    fun common(glances: Map<String, Glance>, most: Int = 14): List<Pair<Word, Int>> {
        if (glances.isEmpty()) return emptyList()
        // Cada foto vota por las tres cosas que mejor la describen.
        val votes = IntArray(words.size)
        for (g in glances.values.distinct()) words.map { it to score(it, g) }.filter { it.second >= least[it.first.at] * 1.25f }.sortedByDescending { it.second }.take(3).forEach { votes[it.first.at]++ }
        return words.map { it to votes[it.at] }.filter { it.second > 0 }.sortedByDescending { it.second }.take(most)
    }

    private companion object {
        const val UNIT = 32000f
        const val SHARE = .6f

        /** Sin acentos ni mayúsculas. */
        fun plain(s: String): String = Normalizer.normalize(s.lowercase().replace("ñ", "\u0001"), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace("\u0001", "ñ")
            .replace(Regex("[^\\p{L}\\p{Nd} ]"), " ").replace(Regex(" +"), " ").trim()
    }
}
