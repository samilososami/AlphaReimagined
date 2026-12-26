package app.alphareimagined.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Una cámara que se ofrece como webcam (UVC), tal y como se describe en sus descriptores USB. */
class Uvc private constructor(val face: Int, val version: Int, val formats: List<Picture>, val pipes: List<Pipe>) {
    /** Un tamaño de imagen y cada cuánto puede mandarla, en cienmilésimas de milisegundo. */
    data class Picture(val format: Int, val frame: Int, val width: Int, val height: Int, val intervals: List<Int>, val usual: Int) {
        val fps get() = 1e7 / (intervals.minOrNull() ?: usual)
    }
    /** Una manera de recibirla: cuánto cabe en cada paquete. */
    data class Pipe(val alternate: Int, val endpoint: Int, val bytes: Int, val bulk: Boolean)

    /** Lo acordado con la cámara antes de empezar. */
    class Deal(val picture: Picture, val interval: Int, val frameBytes: Int, val payload: Int)

    /** La mejor imagen que manda: primero el tamaño y luego los fotogramas. */
    val best: Picture? get() = formats.maxWithOrNull(compareBy({ it.width * it.height }, { it.fps }))

    /** El paquete más pequeño en el que quepa lo acordado: pedir de más puede no caber en el puerto. */
    fun pipe(payload: Int): Pipe? {
        pipes.firstOrNull { it.bulk }?.let { return it }
        return pipes.filter { it.bytes >= payload }.minByOrNull { it.bytes } ?: pipes.maxByOrNull { it.bytes }
    }

    val probeSize get() = if (version >= 0x150) 48 else if (version >= 0x110) 34 else 26

    fun ask(p: Picture, interval: Int): ByteArray = ByteBuffer.allocate(probeSize).order(ByteOrder.LITTLE_ENDIAN).putShort(1).put(p.format.toByte()).put(p.frame.toByte()).putInt(interval).array()

    fun deal(p: Picture, answer: ByteArray): Deal {
        val b = ByteBuffer.wrap(answer).order(ByteOrder.LITTLE_ENDIAN)
        val got = formats.firstOrNull { it.format == answer[2].toInt() and 0xFF && it.frame == answer[3].toInt() and 0xFF } ?: p
        return Deal(got, b.getInt(4), b.getInt(18), b.getInt(22))
    }

    companion object {
        const val VIDEO = 14
        private const val STREAMING = 2

        /** null si ahí no hay vídeo en JPEG. */
        fun parse(d: ByteArray): Uvc? {
            var i = 0
            var here = -1; var alt = 0; var kind = 0
            var face = -1; var version = 0x100
            val formats = ArrayList<Picture>(); val pipes = ArrayList<Pipe>()
            var jpeg = -1
            fun u8(k: Int) = if (i + k < d.size) d[i + k].toInt() and 0xFF else 0
            fun u16(k: Int) = u8(k) or (u8(k + 1) shl 8)
            fun u32(k: Int) = u16(k) or (u16(k + 2) shl 16)
            while (i + 2 <= d.size) {
                val n = u8(0)
                if (n < 2) break
                when (u8(1)) {
                    0x04 -> { here = u8(2); alt = u8(3); kind = if (u8(5) == VIDEO) u8(6) else 0; if (kind == STREAMING && face < 0) face = here }
                    0x05 -> if (kind == STREAMING && here == face && u8(2) and 0x80 != 0) {
                        val w = u16(4)
                        // En USB 2 caben hasta tres paquetes por turno; en USB 3 lo dice el descriptor que viene detrás.
                        var bytes = (w and 0x7FF) * (1 + (w shr 11 and 3))
                        val next = i + n
                        if (next + 6 <= d.size && d[next + 1].toInt() == 0x30) bytes = maxOf(bytes, (d[next + 4].toInt() and 0xFF) or (d[next + 5].toInt() and 0xFF shl 8))
                        val type = u8(3) and 3
                        if (type == 1 || type == 2) pipes += Pipe(alt, u8(2), bytes, type == 2)
                    }
                    0x24 -> if (kind == 1 && u8(2) == 1) version = u16(3) else if (kind == STREAMING && here == face) when (u8(2)) {
                        6 -> jpeg = u8(3)
                        4, 16 -> jpeg = -1
                        7 -> if (jpeg >= 0) {
                            val steps = u8(25)
                            formats += Picture(jpeg, u8(3), u16(5), u16(7), if (steps == 0) listOf(u32(26)) else List(steps) { u32(26 + it * 4) }, u32(21))
                        }
                    }
                }
                i += n
            }
            return if (face < 0 || formats.isEmpty() || pipes.isEmpty()) null else Uvc(face, version, formats, pipes)
        }
    }
}

/**
 * Junta los paquetes de vídeo en fotogramas. Cada uno lleva delante una cabecera corta que dice a qué fotograma pertenece
 * y si es el último. Si se pierde alguno por el camino, el fotograma entero se descarta: medio JPEG es una imagen rota.
 */
class Reel(max: Int, private val out: (ByteArray) -> Unit) {
    private var buf = ByteArray(max.coerceIn(64 * 1024, 16 shl 20))
    private var n = 0
    private var turn = -1
    private var bad = false
    var dropped = 0; private set

    fun packet(b: ByteArray, at: Int, len: Int) {
        if (len < 2) return
        val head = b[at].toInt() and 0xFF
        if (head < 2 || head > len) return
        val flags = b[at + 1].toInt()
        val id = flags and 1
        // Cambia el turno sin haber visto el final: el anterior acaba aquí.
        if (turn != id) { if (turn >= 0 && n > 0) finish(); turn = id; n = 0; bad = false }
        if (flags and 0x40 != 0) bad = true
        val more = len - head
        if (n + more > buf.size) { if (buf.size < 16 shl 20) buf = buf.copyOf(minOf(16 shl 20, maxOf(buf.size * 2, n + more))) else bad = true }
        if (n + more <= buf.size) { System.arraycopy(b, at + head, buf, n, more); n += more }
        if (flags and 2 != 0) { finish(); n = 0; bad = false; turn = id xor 1 }
    }

    private fun finish() {
        var end = n
        // Algunas rellenan con ceros después del final.
        while (end > 2 && !(buf[end - 2] == 0xFF.toByte() && buf[end - 1] == 0xD9.toByte()) && n - end < 1024) end--
        if (bad || n < 200 || !buf.isJpeg(0) || end <= 2 || buf[end - 1] != 0xD9.toByte()) { if (n > 0) dropped++; return }
        out(dress(buf, end))
    }

    companion object {
        /** El MJPEG de webcam suele venir sin las tablas de Huffman, que se dan por sabidas. Se le ponen. */
        fun dress(b: ByteArray, n: Int): ByteArray {
            var p = 2
            while (p + 4 < n && b[p] == 0xFF.toByte()) {
                val m = b[p + 1].toInt() and 0xFF
                if (m == 0xC4) return b.copyOf(n)
                if (m == 0xDA) break
                p += 2 + ((b[p + 2].toInt() and 0xFF shl 8) or (b[p + 3].toInt() and 0xFF))
            }
            val o = ByteArray(n + TABLES.size)
            System.arraycopy(b, 0, o, 0, 2); System.arraycopy(TABLES, 0, o, 2, TABLES.size); System.arraycopy(b, 2, o, 2 + TABLES.size, n - 2)
            return o
        }

        /** Tablas de ejemplo del estándar JPEG (anexo K.3), las que usan todas las webcams. */
        private val TABLES: ByteArray = run {
            fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            val dcCounts = "00010501010101010100000000000000"; val dcCounts2 = "00030101010101010101010000000000"
            val dc = "000102030405060708090a0b"
            val ac1 = "0002010303020403050504040000017d" + "01020300041105122131410613516107227114328191a1082342b1c11552d1f02433627282090a161718191a25262728292a3435363738393a434445464748494a535455565758595a636465666768696a737475767778797a838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae1e2e3e4e5e6e7e8e9eaf1f2f3f4f5f6f7f8f9fa"
            val ac2 = "00020102040403040705040400010277" + "000102031104052131061241510761711322328108144291a1b1c109233352f0156272d10a162434e125f11718191a262728292a35363738393a434445464748494a535455565758595a636465666768696a737475767778797a82838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae2e3e4e5e6e7e8e9eaf2f3f4f5f6f7f8f9fa"
            val body = hex("00$dcCounts$dc" + "10$ac1" + "01$dcCounts2$dc" + "11$ac2")
            val len = body.size + 2
            byteArrayOf(0xFF.toByte(), 0xC4.toByte(), (len shr 8).toByte(), len.toByte()) + body
        }
    }
}
