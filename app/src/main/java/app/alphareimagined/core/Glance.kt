package app.alphareimagined.core

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** De qué va una foto. En el mismo orden que las frases de `tools/vision.py`. */
enum class Subject { PORTRAIT, PEOPLE, ACTION, LANDSCAPE, WATER, CITY, INDOOR, NIGHT, SUNSET, ANIMAL, FOOD, PLANT, VEHICLE, OBJECT }

/**
 * Lo que se ha visto en una foto. [print] es su huella: 768 números que se parecen entre sí cuando se parecen las fotos.
 * [subject] es null si no está claro. [crisp] dice cómo de nítida es; solo se mide donde hace falta comparar.
 */
class Glance(val print: ShortArray, val subject: Subject? = null, val crisp: Float? = null) {
    /** De 0, nada que ver, a 1, la misma. */
    fun like(o: Glance): Float {
        var dot = 0L
        for (i in print.indices) dot += print[i] * o.print[i]
        return dot / (UNIT * UNIT)
    }

    fun with(crisp: Float) = Glance(print, subject, crisp)
    fun bytes(): ByteArray = ByteBuffer.allocate(print.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(print) }.array()

    companion object {
        private const val UNIT = 32000f

        fun of(raw: FloatArray): ShortArray {
            var sum = 0.0
            for (v in raw) sum += v * v
            val k = (UNIT / sqrt(sum).coerceAtLeast(1e-9)).toFloat()
            return ShortArray(raw.size) { (raw[it] * k).roundToInt().toShort() }
        }

        fun of(b: ByteArray): ShortArray = ShortArray(b.size / 2).also { ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }
}

/** Las frases que describen cada tema, ya convertidas en huellas. */
class Themes(input: InputStream) {
    private val owner: ByteArray
    private val prints: Array<Glance>

    init {
        val head = ByteArray(8)
        val d = DataInputStream(input.buffered())
        d.readFully(head)
        val n = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).let { it.getInt(0) to it.getInt(4) }
        owner = ByteArray(n.first).also(d::readFully)
        val row = ByteArray(n.second * 4)
        prints = Array(n.first) { d.readFully(row); Glance(Glance.of(FloatArray(n.second).also { f -> ByteBuffer.wrap(row).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(f) })) }
    }

    /** El tema que más encaja, o null si el segundo le pisa los talones. */
    fun of(print: ShortArray): Subject? {
        val g = Glance(print)
        val sum = DoubleArray(Subject.entries.size); val count = IntArray(sum.size)
        for ((i, p) in prints.withIndex()) { val k = owner[i].toInt(); sum[k] += exp(g.like(p) * SHARP.toDouble()); count[k]++ }
        var best = -1; var top = Double.NEGATIVE_INFINITY; var next = Double.NEGATIVE_INFINITY
        for (k in sum.indices) {
            val v = ln(sum[k] / count[k]) / SHARP
            if (v > top) { next = top; top = v; best = k } else if (v > next) next = v
        }
        return if (top - next < CLEAR) null else Subject.entries[best]
    }

    private companion object {
        /** Cuánto manda, dentro de un tema, la frase que mejor encaja. */
        const val SHARP = 60f
        /** Con menos ventaja que esta se calla: calla una de cada diez y acierta más en el resto. */
        const val CLEAR = .005
    }
}

/**
 * Lo aprendido de las correcciones: una foto que se parece mucho a otra corregida hereda su tema. Con este parecido, dos
 * fotos cualesquiera son del mismo tema el 97 % de las veces.
 */
fun taught(g: Glance, lessons: Collection<Glance>): Subject? = lessons.maxByOrNull { it.like(g) }?.takeIf { it.like(g) >= HEIR }?.subject

private const val HEIR = .78f

/** Un disparo: el RAW y el JPG de la misma toma son uno. */
class Take(val shots: List<Shot>, val glance: Glance) { val at get() = shots.first().takenAt }

fun takes(shots: List<Shot>, glances: Map<String, Glance>): List<Take> =
    shots.groupBy { it.stem }.values.mapNotNull { l -> l.firstNotNullOfOrNull { glances[it.key] }?.let { Take(l, it) } }

/**
 * Fotos casi iguales: seguidas en el tiempo y de la misma escena. Cuanto más rato pasa entre dos, más se tienen que parecer.
 * Cada una se compara con la anterior y también con la primera, para que una serie larga no acabe lejos de donde empezó.
 */
fun series(shots: List<Shot>, glances: Map<String, Glance>): List<List<Take>> {
    return runs(takes(shots.filter { it.kind != Kind.VIDEO }, glances)).filter { it.size > 1 }
}

/** Reparte todos los disparos en series. La de uno solo es la de una foto que no se parece a sus vecinas. */
fun runs(takes: List<Take>): List<List<Take>> {
    val out = ArrayList<MutableList<Take>>()
    for (t in takes.sortedBy { it.at }) {
        val run = out.lastOrNull()
        val gap = if (run == null) 0 else (t.at - run.last().at) / 1000
        val need = when { gap <= 90 -> .91f; gap <= 900 -> .95f; else -> 2f }
        if (run != null && t.glance.like(run.last().glance) >= need && t.glance.like(run.first().glance) >= need - .04f) run += t else out += mutableListOf(t)
    }
    return out
}

/** La más nítida de una serie, si ya se han medido todas. */
fun finest(run: List<Take>): Take? = if (run.all { it.glance.crisp != null }) run.maxByOrNull { it.glance.crisp!! } else null

/** Las que más se parecen a [key], de más a menos; la propia, delante. */
fun alike(key: String, shots: List<Shot>, glances: Map<String, Glance>): List<Shot> {
    val me = glances[key] ?: return emptyList()
    return shots.mapNotNull { s -> glances[s.key]?.let { s to if (s.key == key) 2f else it.like(me) } }.filter { it.second >= AKIN }
        .sortedByDescending { it.second }.take(MOST).map { it.first }
}

private const val AKIN = .70f
private const val MOST = 90

/**
 * Nitidez de una vista previa en grises. Mira la foto a cuadros y se queda con los que más detalle tienen: así un fondo
 * desenfocado a propósito no resta. El grano, que sale por igual en las zonas lisas, se descuenta; lo quemado, también.
 */
fun crispness(gray: ByteArray, w: Int, h: Int): Float {
    val n = 12
    val edge = FloatArray(n * n); val light = FloatArray(n * n)
    var lost = 0; var seen = 0
    for (ty in 0 until n) for (tx in 0 until n) {
        var e = 0L; var sum = 0L; var c = 0
        for (y in maxOf(2, ty * h / n) until minOf(h - 2, (ty + 1) * h / n)) {
            val row = y * w
            for (i in row + maxOf(2, tx * w / n) until row + minOf(w - 2, (tx + 1) * w / n)) {
                // Entre medias de dos píxeles: el grano fino pesa menos que un borde de verdad.
                val gx = gray.v(i + 1) + gray.v(i + 2) - gray.v(i - 1) - gray.v(i - 2)
                val gy = gray.v(i + w) + gray.v(i + 2 * w) - gray.v(i - w) - gray.v(i - 2 * w)
                e += gx * gx + gy * gy
                val v = gray.v(i); sum += v; if (v >= 253 || v <= 2) lost++
                c++
            }
        }
        val k = ty * n + tx
        if (c > 0) { edge[k] = e / c.toFloat(); light[k] = sum / c.toFloat() + 12f } else light[k] = 1f
        seen += c
    }
    val grain = edge.sorted()[edge.size / 10]
    val best = FloatArray(edge.size) { (edge[it] - grain).coerceAtLeast(0f) / (light[it] * light[it]) }.sortedDescending().take(edge.size / 8)
    return sqrt(best.average()).toFloat() * (1f - (lost / seen.coerceAtLeast(1).toFloat() - .02f).coerceIn(0f, .5f))
}

private fun ByteArray.v(i: Int) = this[i].toInt() and 0xFF
