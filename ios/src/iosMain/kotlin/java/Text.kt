package kotlin.text

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

class Charset(val name: String)
object Charsets { val UTF_8 = Charset("UTF-8"); val US_ASCII = Charset("US-ASCII"); val ISO_8859_1 = Charset("ISO-8859-1"); val UTF_16LE = Charset("UTF-16LE"); val UTF_16BE = Charset("UTF-16BE") }

fun String.toByteArray(c: Charset = Charsets.UTF_8): ByteArray = when (c) {
    Charsets.UTF_8 -> encodeToByteArray()
    Charsets.UTF_16LE -> ByteArray(length * 2) { i -> (this[i / 2].code shr (8 * (i % 2))).toByte() }
    Charsets.UTF_16BE -> ByteArray(length * 2) { i -> (this[i / 2].code shr (8 * (1 - i % 2))).toByte() }
    else -> ByteArray(length) { this[it].code.let { k -> if (k > (if (c === Charsets.US_ASCII) 127 else 255)) 63 else k }.toByte() }
}
fun ByteArray.toString(c: Charset): String = String(this, 0, size, c)
fun String(b: ByteArray, c: Charset = Charsets.UTF_8): String = String(b, 0, b.size, c)
fun String(b: ByteArray, o: Int, n: Int, c: Charset = Charsets.UTF_8): String = when (c) {
    Charsets.UTF_8 -> b.decodeToString(o, o + n)
    Charsets.UTF_16LE -> CharArray(n / 2) { i -> ((b[o + 2 * i].toInt() and 255) or (b[o + 2 * i + 1].toInt() and 255 shl 8)).toChar() }.concatToString()
    Charsets.UTF_16BE -> CharArray(n / 2) { i -> ((b[o + 2 * i].toInt() and 255 shl 8) or (b[o + 2 * i + 1].toInt() and 255)).toChar() }.concatToString()
    else -> CharArray(n) { (b[o + it].toInt() and 255).toChar() }.concatToString()
}
fun String(c: CharArray): String = c.concatToString()

fun String.format(vararg a: Any?): String = fill(null, this, a)
fun String.format(l: java.util.Locale?, vararg a: Any?): String = fill(l, this, a)
fun String.Companion.format(f: String, vararg a: Any?): String = fill(null, f, a)
fun String.Companion.format(l: java.util.Locale?, f: String, vararg a: Any?): String = fill(l, f, a)

private val SPEC = Regex("%(\\d+\\$)?([-#+ 0,(]*)(\\d+)?(\\.\\d+)?([a-zA-Z%])")
private fun fill(l: java.util.Locale?, f: String, a: Array<out Any?>): String {
    var n = 0; val comma = l?.comma == true
    return SPEC.replace(f) { m ->
        val (at, flags, width, prec, kind) = m.destructured
        if (kind == "%") return@replace "%"; if (kind == "n") return@replace "\n"
        val v = if (at.isNotEmpty()) a[at.dropLast(1).toInt() - 1] else a[n++]; val p = prec.drop(1).toIntOrNull()
        fun group(s: String) = s.reversed().chunked(3).joinToString(if (comma) "." else ",").reversed()
        fun sign(neg: Boolean) = if (neg) "-" else if ('+' in flags) "+" else if (' ' in flags) " " else ""
        val (head, body) = when (kind) {
            "d" -> { val x = (v as Number).toLong(); sign(x < 0) to x.toString().removePrefix("-").let { if (',' in flags) group(it) else it } }
            "x", "X" -> "" to (when (v) { is Byte -> (v.toInt() and 255).toString(16); is Int -> v.toUInt().toString(16); is Long -> v.toULong().toString(16); else -> (v as Number).toInt().toUInt().toString(16) }).let { if (kind == "X") it.uppercase() else it }
            "f" -> { val x = (v as Number).toDouble(); sign(x < 0) to fixed(abs(x), p ?: 6).let { s -> val (i, d) = if ('.' in s) s.split('.') else listOf(s, ""); (if (',' in flags) group(i) else i) + (if (d.isEmpty()) "" else (if (comma) "," else ".") + d) } }
            "c" -> "" to v.toString()
            else -> "" to (v.toString().let { if (p != null) it.take(p) else it }).let { if (kind == "S") it.uppercase() else it }
        }
        val w = width.toIntOrNull() ?: 0
        if ('-' in flags) (head + body).padEnd(w) else if ('0' in flags) head + body.padStart(w - head.length, '0') else (head + body).padStart(w)
    }
}
/** Con decimales fijos y redondeando la mitad hacia arriba, como Java. */
private fun fixed(x: Double, p: Int): String {
    if (x.isNaN() || x.isInfinite()) return x.toString()
    val k = 10.0.pow(p); if (x * k > 9e15) return x.toLong().toString() + (if (p > 0) "." + "0".repeat(p) else "")
    val s = x.toString().let { t -> if ('E' in t) null else t.substringAfter('.', "") }
    // La mitad justa se mira en los decimales escritos, no en el número binario.
    val r = if (s != null && s.length == p + 1 && s.last() == '5') floor(x * k).toLong().let { b -> if ((x * k - b) > .25) b + 1 else b } else floor(x * k + .5).toLong()
    val t = r.toString().padStart(p + 1, '0'); return if (p == 0) t else t.dropLast(p) + "." + t.takeLast(p)
}
fun String.uppercase(l: java.util.Locale) = uppercase()
fun String.lowercase(l: java.util.Locale) = lowercase()
