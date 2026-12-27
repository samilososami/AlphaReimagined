package app.alphareimagined.core

import java.nio.ByteBuffer

/** Con qué curva se grabó un vídeo de Sony, leyendo solo unos KB: la cámara lo deja escrito dos veces. */
object Rushes {
    private class Box(val at: Long, val size: Long, val head: Int, val type: String)

    private fun box(b: ByteArray, from: Int, at: Long, end: Long): Box? {
        if (from + 16 > b.size) return null
        val n = ByteBuffer.wrap(b, from, 16); val short = n.int.toLong() and 0xFFFFFFFFL; val type = String(b, from + 4, 4, Charsets.ISO_8859_1); n.int
        val long = short == 1L; val size = if (long) n.long else if (short == 0L) end - at else short
        return if (size < 8 || type.any { it !in ' '..'~' }) null else Box(at, size, if (long) 16 else 8, type)
    }

    /**
     * null si no es un vídeo que lo diga. [read] da los bytes que se le piden de donde se le piden, o menos si no hay. Lo primero
     * del vídeo son los datos del primer fotograma, con la curva; si no, está en el texto que la cámara pone al final.
     */
    suspend fun gamma(size: Long, read: suspend (Long, Int) -> ByteArray?): Gamma? {
        val top = read(0, minOf(size, HEAD.toLong()).toInt()) ?: return null
        if (top.size < 16 || String(top, 4, 4, Charsets.ISO_8859_1) != "ftyp") return null
        var at = 0L; var plain = false
        repeat(12) {
            if (at + 16 > size) return if (plain) Gamma.PLAIN else null
            val b = (if (at + 16 <= top.size) box(top, at.toInt(), at, size) else read(at, 16)?.let { box(it, 0, at, size) }) ?: return if (plain) Gamma.PLAIN else null
            when (b.type) {
                "mdat" -> {
                    val from = b.at + b.head; val n = minOf(b.size - b.head, FIRST.toLong()).toInt()
                    val first = if (from + n <= top.size) top.copyOfRange(from.toInt(), from.toInt() + n) else read(from, n)
                    first?.let(::coded)?.let { if (it != Gamma.PLAIN) return it; plain = true }
                }
                "meta" -> if (b.size <= TEXT) read(b.at, b.size.toInt())?.let { named(String(it, Charsets.ISO_8859_1)) }?.let { return it }
            }
            at += b.size
        }
        return if (plain) Gamma.PLAIN else null
    }

    /** La etiqueta 0x3210 del bloque de datos de cada fotograma, con 16 bytes detrás que dicen la curva. */
    internal fun coded(b: ByteArray): Gamma? {
        for (i in 0..b.size - 20) if (b[i] == 0x32.toByte() && b[i + 1] == 0x10.toByte() && b[i + 2] == 0.toByte() && b[i + 3] == 16.toByte() && b[i + 4] == 6.toByte() && b[i + 5] == 0x0e.toByte() && b[i + 6] == 0x2b.toByte() && b[i + 7] == 0x34.toByte())
            return Gamma.coded(ByteBuffer.wrap(b, i + 16, 4).int)
        return null
    }

    /** El texto del final. Las cámaras antiguas no dicen la curva, solo quién son. */
    internal fun named(xml: String): Gamma? {
        if ("NonRealTimeMeta" !in xml) return null
        fun item(n: String) = Regex("name=\"$n\"\\s+value=\"([^\"]*)\"").find(xml)?.groupValues?.get(1)
        return Gamma.named(item("CaptureGammaEquation"), item("CaptureColorPrimaries"))
    }

    private const val HEAD = 4096
    private const val FIRST = 4096
    private const val TEXT = 128 * 1024L
}
