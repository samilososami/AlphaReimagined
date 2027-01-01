package java.nio

/** Lo justo de java.nio para que el código compartido con Android compile en iPhone sin tocarlo. */
class ByteOrder private constructor(private val n: String) {
    override fun toString() = n
    companion object { val BIG_ENDIAN = ByteOrder("BIG_ENDIAN"); val LITTLE_ENDIAN = ByteOrder("LITTLE_ENDIAN"); fun nativeOrder() = LITTLE_ENDIAN }
}
class BufferUnderflowException : RuntimeException("buffer underflow")
class BufferOverflowException : RuntimeException("buffer overflow")

abstract class Buffer(protected var cap: Int) {
    protected var pos = 0; protected var lim = cap; private var mk = 0
    fun position() = pos
    fun limit() = lim
    fun capacity() = cap
    fun remaining() = lim - pos
    fun hasRemaining() = pos < lim
    protected fun go(n: Int) { require(n in 0..lim) { "position $n of $lim" }; pos = n }
    protected fun top(n: Int) { require(n in 0..cap) { "limit $n of $cap" }; lim = n; if (pos > n) pos = n }
    protected fun note() { mk = pos }
    protected fun recall() { pos = mk }
    protected fun take(n: Int): Int { if (pos + n > lim) throw BufferUnderflowException(); return pos.also { pos += n } }
    protected fun room(n: Int): Int { if (pos + n > lim) throw BufferOverflowException(); return pos.also { pos += n } }
}

class ByteBuffer internal constructor(internal val a: ByteArray, internal val off: Int, n: Int) : Buffer(n) {
    internal var big = true
    internal var origin: String? = null
    fun order() = if (big) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
    fun order(o: ByteOrder): ByteBuffer { big = o === ByteOrder.BIG_ENDIAN; return this }
    fun position(n: Int): ByteBuffer { go(n); return this }
    fun limit(n: Int): ByteBuffer { top(n); return this }
    fun clear(): ByteBuffer { pos = 0; lim = cap; return this }
    fun flip(): ByteBuffer { lim = pos; pos = 0; return this }
    fun rewind(): ByteBuffer { pos = 0; return this }
    fun mark(): ByteBuffer { note(); return this }
    fun reset(): ByteBuffer { recall(); return this }
    fun array() = a
    fun arrayOffset() = off
    fun hasArray() = true
    fun duplicate() = ByteBuffer(a, off, cap).also { it.pos = pos; it.lim = lim }
    fun slice() = ByteBuffer(a, off + pos, remaining())
    fun compact(): ByteBuffer { a.copyInto(a, off, off + pos, off + lim); pos = remaining(); lim = cap; return this }

    private fun rd(i: Int, n: Int): Long { var v = 0L; for (k in 0 until n) { val b = a[off + i + k].toLong() and 255; v = if (big) v shl 8 or b else v or (b shl (8 * k)) }; return v }
    private fun wr(i: Int, n: Int, v: Long) { for (k in 0 until n) a[off + i + k] = (v shr (8 * (if (big) n - 1 - k else k))).toByte() }
    private fun chk(i: Int, n: Int): Int { if (i < 0 || i + n > lim) throw IndexOutOfBoundsException("$i+$n of $lim"); return i }

    fun get() = a[off + take(1)]
    fun get(i: Int) = a[off + chk(i, 1)]
    fun get(d: ByteArray) = get(d, 0, d.size)
    fun get(d: ByteArray, o: Int, n: Int): ByteBuffer { val p = take(n); a.copyInto(d, o, off + p, off + p + n); return this }
    fun put(b: Byte): ByteBuffer { a[off + room(1)] = b; return this }
    fun put(i: Int, b: Byte): ByteBuffer { a[off + chk(i, 1)] = b; return this }
    fun put(s: ByteArray) = put(s, 0, s.size)
    fun put(s: ByteArray, o: Int, n: Int): ByteBuffer { val p = room(n); s.copyInto(a, off + p, o, o + n); return this }
    fun put(s: ByteBuffer): ByteBuffer { val n = s.remaining(); val q = s.take(n); val p = room(n); s.a.copyInto(a, off + p, s.off + q, s.off + q + n); return this }
    fun getShort() = rd(take(2), 2).toShort(); fun getShort(i: Int) = rd(chk(i, 2), 2).toShort(); val short get() = getShort()
    fun getInt() = rd(take(4), 4).toInt(); fun getInt(i: Int) = rd(chk(i, 4), 4).toInt(); val int get() = getInt()
    fun getLong() = rd(take(8), 8); fun getLong(i: Int) = rd(chk(i, 8), 8); val long get() = getLong()
    fun getFloat() = Float.fromBits(getInt()); fun getFloat(i: Int) = Float.fromBits(getInt(i)); val float get() = getFloat()
    fun getDouble() = Double.fromBits(getLong()); fun getDouble(i: Int) = Double.fromBits(getLong(i)); val double get() = getDouble()
    fun putShort(v: Short): ByteBuffer { wr(room(2), 2, v.toLong()); return this }
    fun putShort(i: Int, v: Short): ByteBuffer { wr(chk(i, 2), 2, v.toLong()); return this }
    fun putInt(v: Int): ByteBuffer { wr(room(4), 4, v.toLong()); return this }
    fun putInt(i: Int, v: Int): ByteBuffer { wr(chk(i, 4), 4, v.toLong()); return this }
    fun putLong(v: Long): ByteBuffer { wr(room(8), 8, v); return this }
    fun putLong(i: Int, v: Long): ByteBuffer { wr(chk(i, 8), 8, v); return this }
    fun putFloat(v: Float) = putInt(v.toRawBits())
    fun putFloat(i: Int, v: Float) = putInt(i, v.toRawBits())
    fun asShortBuffer() = ShortBuffer(slice().order(order()), remaining() / 2)
    fun asFloatBuffer() = FloatBuffer(slice().order(order()), remaining() / 4)
    fun asIntBuffer() = IntBuffer(slice().order(order()), remaining() / 4)

    companion object {
        fun allocate(n: Int) = ByteBuffer(ByteArray(n), 0, n)
        fun allocateDirect(n: Int) = allocate(n)
        fun wrap(a: ByteArray) = ByteBuffer(a, 0, a.size)
        fun wrap(a: ByteArray, o: Int, n: Int) = ByteBuffer(a, 0, a.size).limit(o + n).position(o)
    }
}

class ShortBuffer internal constructor(private val b: ByteBuffer, n: Int) : Buffer(n) {
    fun get() = b.getShort(take(1) * 2); fun get(i: Int) = b.getShort(i * 2)
    fun get(d: ShortArray): ShortBuffer { val p = take(d.size); for (i in d.indices) d[i] = b.getShort((p + i) * 2); return this }
    fun put(v: Short): ShortBuffer { b.putShort(room(1) * 2, v); return this }
    fun put(s: ShortArray): ShortBuffer { val p = room(s.size); for (i in s.indices) b.putShort((p + i) * 2, s[i]); return this }
    fun rewind(): ShortBuffer { pos = 0; return this }
}
class IntBuffer internal constructor(private val b: ByteBuffer, n: Int) : Buffer(n) {
    fun get() = b.getInt(take(1) * 4); fun get(i: Int) = b.getInt(i * 4)
    fun put(v: Int): IntBuffer { b.putInt(room(1) * 4, v); return this }
    fun rewind(): IntBuffer { pos = 0; return this }
}
/** Los números se guardan ya como números: es lo que piden los modelos, y convertir uno a uno sería lentísimo. */
class FloatBuffer internal constructor(private val b: ByteBuffer?, n: Int, private val own: FloatArray? = null) : Buffer(n) {
    private val f: FloatArray = own ?: FloatArray(n) { b!!.getFloat(it * 4) }
    fun get() = f[take(1)]; fun get(i: Int) = f[i]
    fun get(d: FloatArray): FloatBuffer { val p = take(d.size); f.copyInto(d, 0, p, p + d.size); return this }
    fun put(v: Float): FloatBuffer { set(room(1), v); return this }
    fun put(i: Int, v: Float): FloatBuffer { set(i, v); return this }
    private fun set(i: Int, v: Float) { f[i] = v; b?.putFloat(i * 4, v) }
    fun put(s: FloatArray): FloatBuffer { val p = room(s.size); for (i in s.indices) set(p + i, s[i]); return this }
    fun rewind(): FloatBuffer { pos = 0; return this }
    fun array() = f
    companion object { fun wrap(a: FloatArray) = FloatBuffer(null, a.size, a); fun allocate(n: Int) = wrap(FloatArray(n)) }
}
