package app.alphareimagined.core

import java.util.zip.CRC32

/** El archivo ha llegado con el tamaño bueno pero no con el contenido: hay que volver a pedirlo de otra manera. */
class SuspectError(val why: String) : Told(say.incompleteFile)

/**
 * Mira un archivo mientras pasa, sin guardarlo ni releerlo. El tamaño no basta: hay cámaras que rellenan lo que
 * no han leído. Busca dos cosas que en una foto entera no pasan: que una de las imágenes que lleva dentro no
 * termine donde dice, y un tramo largo con el mismo byte repetido.
 */
class Inspector(private val kind: Kind) {
    private val crc = CRC32()
    private var at = 0L
    private var head: ByteArray? = ByteArray(HEAD)
    private var headLen = 0
    /** Dónde deben estar los dos últimos bytes de cada imagen, y lo que se ha visto ahí. */
    private var ends: List<Long> = emptyList()
    private val seen = HashMap<Long, Int>()
    private val block = ByteArray(BLOCK)
    private var fill = 0
    private var flat = 0
    private var flatByte: Byte = 0
    private var hole: String? = null
    private var holeByte: Byte = 0

    val checksum get() = crc.value
    /** Con seguridad, no solo sospechoso: en un JPG los ceros seguidos pueden ser un cielo negro. */
    val holed get() = hole != null && (kind != Kind.JPEG || holeByte == 0xFF.toByte())

    fun feed(b: ByteArray, off: Int, len: Int) {
        crc.update(b, off, len)
        if (kind != Kind.VIDEO) {
            head?.let { h ->
                val n = minOf(len, h.size - headLen)
                System.arraycopy(b, off, h, headLen, n); headLen += n
                if (headLen == h.size) opened()
            }
            for (e in ends) for (k in 0..1) { val p = e + k; if (p >= at && p < at + len) seen[p] = b[off + (p - at).toInt()].toInt() and 0xFF }
            var i = 0
            while (i < len) {
                val n = minOf(len - i, BLOCK - fill)
                System.arraycopy(b, off + i, block, fill, n); fill += n; i += n
                if (fill == BLOCK) { flatness(at + i); fill = 0 }
            }
        }
        at += len
    }

    private fun opened() {
        val h = head ?: return
        head = null
        ends = Exif.parse(if (headLen == h.size) h else h.copyOf(headLen))?.preview?.let { listOf(it.offset + it.size - 2) }.orEmpty()
        // Por si la imagen acababa dentro de la propia cabecera.
        for (e in ends) for (k in 0..1) if (e + k < headLen) seen[e + k] = h[(e + k).toInt()].toInt() and 0xFF
    }

    private fun flatness(end: Long) {
        val v = block[0]
        for (i in 1 until BLOCK) if (block[i] != v) { flat = 0; return }
        flat = if (flat > 0 && v == flatByte) flat + 1 else 1
        flatByte = v
        if (flat == LIMIT && (hole == null || v == 0xFF.toByte())) holeByte = v
        if (flat == LIMIT && hole == null) hole = "%02X repeated from %d".format(v, end - LIMIT * BLOCK)
    }

    /** null si no hay nada raro. */
    fun verdict(): String? {
        if (kind == Kind.VIDEO) return null
        opened()
        hole?.let { return it }
        for (e in ends) if (seen[e] != 0xFF || seen[e + 1] != 0xD9) return "the preview does not end at ${e + 2}"
        return null
    }

    private companion object {
        const val HEAD = 128 * 1024
        const val BLOCK = 4096
        /** 16 KB seguidos. En los RAW de la ZV-E10 y la a6400, la racha más larga no llega a 4. */
        const val LIMIT = 4
    }
}
