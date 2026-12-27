package app.alphareimagined.film

import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Le pone a un vídeo recién escrito la fecha del original, en los sitios donde la guarda un MP4 (mvhd, tkhd y mdhd). Así la
 * galería lo coloca junto a los de ese día.
 */
fun stamp(fd: FileDescriptor, millis: Long) {
    val c = FileInputStream(fd).channel; val out = FileOutputStream(fd).channel
    fun read(at: Long, n: Int): ByteBuffer { val b = ByteBuffer.allocate(n); while (b.hasRemaining()) if (c.read(b, at + b.position()) <= 0) break; b.flip(); return b }
    val when1904 = millis / 1000 + 2_082_844_800L
    fun walk(from: Long, to: Long) {
        var at = from
        while (at + 8 <= to) {
            val h = read(at, 16); if (h.remaining() < 8) return
            var size = h.getInt(0).toLong() and 0xFFFFFFFFL; val type = String(ByteArray(4) { h.get(4 + it) }, Charsets.ISO_8859_1); var head = 8
            if (size == 1L) { size = h.getLong(8); head = 16 } else if (size == 0L) size = to - at
            if (size < head) throw IOException("box $type of $size bytes")
            when (type) {
                "moov", "trak", "mdia" -> walk(at + head, at + size)
                "mvhd", "tkhd", "mdhd" -> {
                    val v = read(at + head, 1).get(0).toInt()
                    val b = if (v == 1) ByteBuffer.allocate(16).putLong(when1904).putLong(when1904) else ByteBuffer.allocate(8).putInt(when1904.toInt()).putInt(when1904.toInt())
                    b.flip(); out.write(b, at + head + 4)
                }
            }
            at += size
        }
    }
    walk(0, c.size())
}
