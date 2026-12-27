package app.alphareimagined.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lector EXIF que tolera cabeceras a medias: con los primeros 128 KB de un JPG o un ARW
 * basta para saber el objetivo, la exposición, el GPS y dónde está la vista previa grande.
 */
object Exif {
    /** Dónde está la vista previa de 1616x1080 que Sony mete dentro de cada foto. */
    data class Preview(val offset: Long, val size: Int)
    data class Result(val meta: Meta, val preview: Preview?, val thumb: Preview? = null, val model: String? = null, val make: String? = null, val taken: Long? = null, val software: String? = null, val tool: String? = null) {
        /** El programa por el que ha pasado la foto. La cámara firma con su modelo y su versión: si firma otro, es ese; si no, el que diga el XMP. */
        val editor get() = software?.takeIf { model != null && !it.startsWith(model, true) } ?: tool
        val edited get() = editor != null
    }

    fun parse(b: ByteArray): Result? = runCatching {
        if (b.isJpeg(0)) jpeg(b) else if (b.size > 8 && (b[0] == 'I'.code.toByte() || b[0] == 'M'.code.toByte())) tiff(b, 0, raw = true) else null
    }.getOrNull()

    private fun jpeg(b: ByteArray): Result? {
        var p = 2
        var meta: Meta? = null
        var preview: Preview? = null
        var exif: Result? = null
        var tool: String? = null
        while (p + 4 < b.size && b[p] == 0xFF.toByte()) {
            val marker = b[p + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) break
            val len = ((b[p + 2].toInt() and 0xFF) shl 8) or (b[p + 3].toInt() and 0xFF)
            val body = p + 4
            if (marker == 0xE1 && b.ascii(body, "Exif")) runCatching { tiff(b, body + 6, raw = false) }.getOrNull()?.let { exif = it; meta = it.meta }
            // Las cámaras de Sony solo apuntan ahí la puntuación; quien se nombra es un editor.
            if (marker == 0xE1 && b.ascii(body, "http://ns.adobe.com/xap")) tool = TOOL.find(String(b, body, minOf(len - 2, b.size - body), Charsets.ISO_8859_1))?.let { it.groupValues[1] + it.groupValues[2] }?.trim()?.takeIf { it.isNotEmpty() }
            if (marker == 0xE2 && b.ascii(body, "MPF")) preview = runCatching { mpf(b, body + 4) }.getOrNull()
            p += 2 + len
        }
        return if (meta == null && preview == null) null else Result(meta ?: Meta(), preview, exif?.thumb, exif?.model, exif?.make, exif?.taken, exif?.software, tool)
    }

    private val TOOL = Regex("""xmp:CreatorTool(?:="([^"]*)"|>([^<]*)<)""")

    private fun ByteArray.ascii(at: Int, s: String) =
        at + s.length <= size && s.indices.all { this[at + it] == s[it].code.toByte() }

    private class Ifd(val b: ByteBuffer, val base: Int, at: Int) {
        val tags = HashMap<Int, Int>()
        val next: Int
        init {
            val n = b.getShort(base + at).toInt() and 0xFFFF
            var last = 0
            for (i in 0 until n) {
                val e = base + at + 2 + i * 12
                if (e + 12 > b.limit()) break
                tags[b.getShort(e).toInt() and 0xFFFF] = e
                last = i + 1
            }
            val q = base + at + 2 + n * 12
            next = if (last == n && q + 4 <= b.limit()) b.getInt(q) else 0
        }
        private fun width(t: Int) = when (t) { 3, 8 -> 2; 4, 9, 11 -> 4; 5, 10, 12 -> 8; else -> 1 }
        private fun data(e: Int): Int {
            val bytes = width(b.getShort(e + 2).toInt()) * b.getInt(e + 4)
            return if (bytes <= 4) e + 8 else base + b.getInt(e + 8)
        }
        fun int(tag: Int): Int? = tags[tag]?.let { e ->
            runCatching { if (width(b.getShort(e + 2).toInt()) == 2) b.getShort(data(e)).toInt() and 0xFFFF else b.getInt(data(e)) }.getOrNull()
        }
        fun rational(tag: Int, i: Int = 0): Double? = tags[tag]?.let { e ->
            runCatching {
                val d = data(e) + i * 8
                val den = b.getInt(d + 4).toLong() and 0xFFFFFFFFL
                if (den == 0L) null else (b.getInt(d).toLong() and 0xFFFFFFFFL).toDouble() / den
            }.getOrNull()
        }
        fun text(tag: Int): String? = tags[tag]?.let { e ->
            runCatching {
                val d = data(e)
                val n = b.getInt(e + 4)
                String(ByteArray(n) { b.get(d + it) }, Charsets.US_ASCII).trim('\u0000', ' ').takeIf { it.isNotEmpty() }
            }.getOrNull()
        }
        fun bytes(tag: Int): Pair<Int, Int>? = tags[tag]?.let { data(it) to b.getInt(it + 4) }
    }

    private fun buffer(b: ByteArray, base: Int) = ByteBuffer.wrap(b).apply {
        order(if (b[base] == 'I'.code.toByte()) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
    }

    private fun tiff(b: ByteArray, base: Int, raw: Boolean): Result {
        val bb = buffer(b, base)
        val root = Ifd(bb, base, bb.getInt(base + 4))
        val exif = root.int(0x8769)?.let { runCatching { Ifd(bb, base, it) }.getOrNull() }
        val gps = root.int(0x8825)?.let { runCatching { Ifd(bb, base, it) }.getOrNull() }
        fun coord(tag: Int, ref: Int, neg: String): Double? {
            val g = gps ?: return null
            val v = (g.rational(tag, 0) ?: return null) + (g.rational(tag, 1) ?: 0.0) / 60 + (g.rational(tag, 2) ?: 0.0) / 3600
            return if (g.text(ref) == neg) -v else v
        }
        val lat = coord(2, 1, "S")
        val lon = coord(4, 3, "W")
        val placed = lat != null && lon != null && (lat != 0.0 || lon != 0.0)
        val meta = Meta(
            lens = exif?.text(0xA434)?.takeIf { it != "----" },
            iso = exif?.int(0x8827)?.takeIf { it in 1..65534 } ?: exif?.int(0x8832),
            aperture = exif?.rational(0x829D)?.takeIf { it > 0 },
            exposure = exif?.rational(0x829A),
            focal = exif?.rational(0x920A)?.takeIf { it > 0 },
            lat = lat.takeIf { placed }, lon = lon.takeIf { placed },
            orientation = root.int(0x0112)?.takeIf { it in 1..8 } ?: 1,
        )
        fun picture(d: Ifd?): Preview? {
            val at = d?.int(0x0201) ?: return null
            val n = d.int(0x0202) ?: return null
            return if (n > 0) Preview((base + at).toLong() and 0xFFFFFFFFL, n) else null
        }
        val second = if (root.next > 0) runCatching { Ifd(bb, base, root.next) }.getOrNull() else null
        return Result(meta, if (raw) picture(root) else null, picture(second) ?: if (raw) picture(root) else null, root.text(0x0110), root.text(0x010F), (exif?.text(0x9003) ?: root.text(0x0132))?.let(::date), root.text(0x0131))
    }

    /** "2026:12:24 15:30:12", hora local de la cámara. */
    internal fun date(s: String): Long? = if (s.length < 19) null else parsePtpDate(s.substring(0, 10).replace(":", "") + "T" + s.substring(11, 19).replace(":", ""))

    /** Índice multi-imagen (CIPA DC-007): la entrada más grande que no sea la foto principal. */
    private fun mpf(b: ByteArray, base: Int): Preview? {
        val bb = buffer(b, base)
        val (at, len) = Ifd(bb, base, bb.getInt(base + 4)).bytes(0xB002) ?: return null
        return (1 until len / 16).mapNotNull { i ->
            val e = at + i * 16
            val size = bb.getInt(e + 4)
            val off = bb.getInt(e + 8).toLong() and 0xFFFFFFFFL
            if (size in 1..8_000_000 && off > 0) Preview(base + off, size) else null
        }.maxByOrNull { it.size }
    }
}
