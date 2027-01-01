package java.util.zip

import java.io.*
import kotlinx.cinterop.*
import platform.zlib.*

class DataFormatException(m: String? = null) : Exception(m)
class CRC32 {
    private var c = crc32(0u, null, 0u)
    fun update(b: ByteArray) = update(b, 0, b.size)
    fun update(b: ByteArray, o: Int, n: Int) { if (n > 0) c = b.usePinned { crc32(c, it.addressOf(o).reinterpret(), n.toUInt()) } }
    fun update(b: Int) = update(byteArrayOf(b.toByte()))
    val value: Long get() = c.toLong()
    fun reset() { c = crc32(0u, null, 0u) }
}
/** Un flujo de zlib, para comprimir o para descomprimir. [raw], sin cabecera, como va dentro de un .zip. */
private class Flow(private val pack: Boolean, level: Int, raw: Boolean) {
    private val arena = Arena(); val s = arena.alloc<z_stream>(); private var open = true
    private var src: Pinned<ByteArray>? = null
    init {
        s.zalloc = null; s.zfree = null; s.opaque = null; s.next_in = null; s.avail_in = 0u
        val r = if (pack) deflateInit2_(s.ptr, level, Z_DEFLATED, if (raw) -15 else 15, 8, Z_DEFAULT_STRATEGY, ZLIB_VERSION, sizeOf<z_stream>().toInt()) else inflateInit2_(s.ptr, if (raw) -15 else 15, ZLIB_VERSION, sizeOf<z_stream>().toInt())
        if (r != Z_OK) throw IOException("zlib $r")
    }
    fun feed(b: ByteArray, o: Int, n: Int) { src?.unpin(); val p = b.pin(); src = p; s.next_in = if (n > 0) p.addressOf(o).reinterpret() else null; s.avail_in = n.toUInt() }
    /** Cuánto ha escrito, y el código de zlib. */
    fun run(b: ByteArray, o: Int, n: Int, flush: Int): Pair<Int, Int> = b.usePinned { s.next_out = it.addressOf(o).reinterpret(); s.avail_out = n.toUInt(); val r = if (pack) deflate(s.ptr, flush) else inflate(s.ptr, flush); (n - s.avail_out.toInt()) to r }
    val left get() = s.avail_in.toInt()
    fun end() { if (open) { open = false; if (pack) deflateEnd(s.ptr) else inflateEnd(s.ptr); src?.unpin(); arena.clear() } }
}
class Inflater(raw: Boolean = false) {
    private val f = Flow(false, 0, raw); private var over = false
    fun setInput(b: ByteArray) = f.feed(b, 0, b.size); fun setInput(b: ByteArray, o: Int, n: Int) = f.feed(b, o, n)
    fun inflate(b: ByteArray) = inflate(b, 0, b.size)
    fun inflate(b: ByteArray, o: Int, n: Int): Int { if (over || n == 0) return 0; val (k, r) = f.run(b, o, n, Z_NO_FLUSH); if (r == Z_STREAM_END) over = true else if (r != Z_OK && r != Z_BUF_ERROR) throw DataFormatException("zlib $r"); return k }
    fun finished() = over; fun needsInput() = f.left == 0; val remaining get() = f.left; fun end() = f.end()
}
class Deflater(level: Int = -1, raw: Boolean = false) {
    private val f = Flow(true, level, raw); private var last = false; private var over = false
    fun setInput(b: ByteArray, o: Int, n: Int) = f.feed(b, o, n); fun setInput(b: ByteArray) = f.feed(b, 0, b.size)
    fun finish() { last = true }; fun finished() = over; fun needsInput() = f.left == 0
    fun deflate(b: ByteArray) = deflate(b, 0, b.size)
    fun deflate(b: ByteArray, o: Int, n: Int): Int { val (k, r) = f.run(b, o, n, if (last) Z_FINISH else Z_NO_FLUSH); if (r == Z_STREAM_END) over = true else if (r != Z_OK && r != Z_BUF_ERROR) throw IOException("zlib $r"); return k }
    fun end() = f.end()
    companion object { const val DEFAULT_COMPRESSION = -1; const val BEST_COMPRESSION = 9; const val BEST_SPEED = 1 }
}
open class InflaterInputStream(i: InputStream, protected val inf: Inflater = Inflater(), size: Int = 65536) : FilterInputStream(i) {
    private val z get() = inf
    private val b = ByteArray(size)
    override fun read(): Int { val o = ByteArray(1); return if (read(o, 0, 1) < 0) -1 else o[0].toInt() and 255 }
    override fun read(b: ByteArray, o: Int, n: Int): Int {
        if (n == 0) return 0
        while (true) {
            val k = try { z.inflate(b, o, n) } catch (e: DataFormatException) { throw IOException(e.message) }
            if (k > 0) return k; if (z.finished()) return -1
            if (z.needsInput()) { val r = i.read(this.b, 0, this.b.size); if (r < 0) throw EOFException("Unexpected end of ZLIB input stream"); z.setInput(this.b, 0, r) }
        }
    }
    override fun skip(n: Long): Long { val t = ByteArray(8192); var left = n; while (left > 0) { val k = read(t, 0, minOf(left, 8192L).toInt()); if (k < 0) break; left -= k }; return n - left }
    override fun available() = if (z.finished()) 0 else 1
    override fun close() { z.end(); i.close() }
}
/** Un .zip para leer: lo que hace falta de los paquetes de LUTs. */
class ZipEntry(val name: String, val size: Long, internal val packed: Long, internal val how: Int, internal val at: Long) { val isDirectory get() = name.endsWith('/') }
class ZipFile(f: File) : Closeable {
    private val r = RandomAccessFile(f, "r"); private val l = ArrayList<ZipEntry>()
    init {
        val n = r.length(); val tail = ByteArray(minOf(n, 66_000L).toInt()); r.seek(n - tail.size); r.readFully(tail)
        fun u(b: ByteArray, o: Int, k: Int): Long { var v = 0L; for (i in 0 until k) v = v or ((b[o + i].toLong() and 255) shl (8 * i)); return v }
        val e = (tail.size - 22 downTo 0).firstOrNull { u(tail, it, 4) == 0x06054b50L } ?: throw IOException("not a zip")
        val dir = ByteArray(u(tail, e + 12, 4).toInt()); r.seek(u(tail, e + 16, 4)); r.readFully(dir); var o = 0
        while (o + 46 <= dir.size && u(dir, o, 4) == 0x02014b50L) { val a = u(dir, o + 28, 2).toInt(); l += ZipEntry(dir.decodeToString(o + 46, o + 46 + a), u(dir, o + 24, 4), u(dir, o + 20, 4), u(dir, o + 10, 2).toInt(), u(dir, o + 42, 4)); o += 46 + a + u(dir, o + 30, 2).toInt() + u(dir, o + 32, 2).toInt() }
    }
    fun entries(): List<ZipEntry> = l
    fun getEntry(n: String) = l.firstOrNull { it.name == n }
    fun getInputStream(e: ZipEntry): InputStream { val h = ByteArray(30); r.seek(e.at); r.readFully(h); val skip = (h[26].toInt() and 255) + (h[27].toInt() and 255 shl 8) + (h[28].toInt() and 255) + (h[29].toInt() and 255 shl 8); val b = ByteArray(e.packed.toInt()); r.seek(e.at + 30 + skip); r.readFully(b); return if (e.how == 0) ByteArrayInputStream(b) else InflaterInputStream(ByteArrayInputStream(b), Inflater(true)) }
    override fun close() = r.close()
}
