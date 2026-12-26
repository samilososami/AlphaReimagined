package app.alphareimagined.core

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Un .zip corriente, de los que abre cualquier ordenador, al que se le pueden ir añadiendo archivos sin rehacerlo.
 *
 * Un .zip termina con su índice. Aquí lo nuevo se escribe detrás del índice que haya, y después uno nuevo con todo. El
 * antiguo se queda en medio, donde no molesta: si el móvil se apaga a mitad, basta con volver a él. [large] es a partir de
 * qué tamaño se usan los campos de 64 bits; solo se cambia en las pruebas.
 */
class Zip private constructor(private val file: File, private val io: RandomAccessFile, private val large: Long) : Closeable {
    /** [at] es dónde empieza su cabecera; [packed] lo que ocupa dentro y [size] lo que ocupa fuera. [note] es solo nuestra: va en el índice, donde los demás programas no miran. */
    data class Entry(val name: String, val size: Long, val packed: Long, val crc: Long, val deflated: Boolean, val time: Int, val note: String, internal val at: Long)

    private val live = LinkedHashMap<String, Entry>()
    /** Hasta aquí todo es válido. Lo de detrás, si lo hay, es de una escritura que no terminó. */
    private var sealed = 0L
    val entries: List<Entry> get() = synchronized(this) { live.values.toList() }
    val length: Long get() = io.length()
    /** Lo que ocupan de verdad los archivos que siguen dentro. */
    val used: Long get() = synchronized(this) { live.values.sumOf { it.packed + 30 + it.name.toByteArray().size + EXTRA } }

    operator fun get(name: String): Entry? = synchronized(this) { live[name] }

    /**
     * Añade un archivo. No cuenta como guardado hasta [seal]. Con [deflate] se intenta encoger; las fotos ya vienen
     * comprimidas y no merece la pena.
     */
    @Synchronized fun add(name: String, time: Long, deflate: Boolean, input: InputStream, note: String = ""): Entry {
        require(name.isNotEmpty() && name !in live) { "repetido: $name" }
        val at = io.length(); val label = name.toByteArray()
        io.seek(at)
        // El hueco de la cabecera: los tamaños se saben al terminar.
        io.write(ByteArray(30 + label.size + EXTRA))
        val crc = CRC32(); var size = 0L; var packed = 0L
        val buf = ByteArray(1 shl 16)
        if (deflate) {
            val z = Deflater(Deflater.BEST_COMPRESSION, true); val out = ByteArray(1 shl 16)
            try {
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    crc.update(buf, 0, n); size += n; z.setInput(buf, 0, n)
                    while (!z.needsInput()) { val k = z.deflate(out); io.write(out, 0, k); packed += k }
                }
                z.finish()
                while (!z.finished()) { val k = z.deflate(out); io.write(out, 0, k); packed += k }
            } finally { z.end() }
        } else while (true) { val n = input.read(buf); if (n < 0) break; crc.update(buf, 0, n); io.write(buf, 0, n); size += n; packed += n }
        val e = Entry(name, size, packed, crc.value, deflate, dos(time), note, at)
        io.seek(at); io.write(head(e, label)); io.seek(io.length())
        live[name] = e
        return e
    }

    private fun wide(v: Long) = v >= large

    /** Los tamaños van siempre también en 64 bits: así la cabecera mide lo mismo y no hay que mover nada. */
    private fun head(e: Entry, label: ByteArray) = ByteBuffer.allocate(30 + label.size + EXTRA).order(ByteOrder.LITTLE_ENDIAN).apply {
        val big = wide(e.size) || wide(e.packed)
        putInt(LOCAL).putShort(if (big) 45 else 20).putShort(UTF8).putShort(if (e.deflated) 8 else 0).putInt(e.time).putInt(e.crc.toInt())
        putInt(if (big) -1 else e.packed.toInt()).putInt(if (big) -1 else e.size.toInt()).putShort(label.size.toShort()).putShort(EXTRA.toShort()).put(label)
        // Sin tamaños grandes, el hueco lo ocupa una etiqueta que nadie usa: 0x0001 solo puede ir si hace falta.
        putShort(if (big) 1 else FILLER).putShort(16).putLong(if (big) e.size else 0).putLong(if (big) e.packed else 0)
    }.array()

    /** Escribe el índice y espera a que esté en el disco de verdad. Desde aquí, lo añadido no se pierde. */
    @Synchronized fun seal() {
        val from = io.length(); io.seek(from)
        val out = java.io.ByteArrayOutputStream()
        for (e in live.values) {
            val label = e.name.toByteArray(); val note = e.note.toByteArray()
            val extra = buildList { if (wide(e.size)) add(e.size); if (wide(e.packed)) add(e.packed); if (wide(e.at)) add(e.at) }
            val room = (if (extra.isEmpty()) 0 else 4 + extra.size * 8) + if (note.isEmpty()) 0 else 4 + note.size
            out.write(ByteBuffer.allocate(46 + label.size + room).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(CENTRAL).putShort(45).putShort(if (extra.isNotEmpty()) 45 else 20).putShort(UTF8).putShort(if (e.deflated) 8 else 0).putInt(e.time).putInt(e.crc.toInt())
                putInt(if (wide(e.packed)) -1 else e.packed.toInt()).putInt(if (wide(e.size)) -1 else e.size.toInt())
                putShort(label.size.toShort()).putShort(room.toShort()).putShort(0).putShort(0).putShort(0).putInt(0).putInt(if (wide(e.at)) -1 else e.at.toInt()).put(label)
                if (extra.isNotEmpty()) { putShort(1).putShort((extra.size * 8).toShort()); extra.forEach(::putLong) }
                if (note.isNotEmpty()) putShort(NOTE).putShort(note.size.toShort()).put(note)
            }.array())
        }
        val n = live.size; val size = out.size().toLong()
        val big = n >= 0xFFFF || wide(from) || wide(size)
        if (big) out.write(ByteBuffer.allocate(76).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(END64).putLong(44).putShort(45).putShort(45).putInt(0).putInt(0).putLong(n.toLong()).putLong(n.toLong()).putLong(size).putLong(from)
            putInt(FIND64).putInt(0).putLong(from + size).putInt(1)
        }.array())
        out.write(ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(END).putShort(0).putShort(0).putShort(if (big) -1 else n.toShort()).putShort(if (big) -1 else n.toShort())
            putInt(if (big) -1 else size.toInt()).putInt(if (big) -1 else from.toInt()).putShort(0)
        }.array())
        io.write(out.toByteArray())
        io.fd.sync()
        sealed = io.length()
    }

    /** Deja las cosas como en el último [seal]. */
    @Synchronized fun undo() { io.setLength(sealed); live.clear(); read() }

    /** Lee lo que se guardó y comprueba que es lo que tenía que ser. */
    fun sound(e: Entry): Boolean = runCatching {
        val crc = CRC32(); var n = 0L; val b = ByteArray(1 shl 16)
        open(e).use { i -> while (true) { val k = i.read(b); if (k < 0) break; crc.update(b, 0, k); n += k } }
        n == e.size && crc.value == e.crc
    }.getOrDefault(false)

    fun open(e: Entry): InputStream {
        val raw = Slice(start(e), e.packed)
        return if (e.deflated) object : InflaterInputStream(raw, Inflater(true), 1 shl 15) { override fun close() { super.close(); inf.end() } } else raw
    }

    private fun start(e: Entry): Long = synchronized(this) {
        val h = ByteArray(30); io.seek(e.at); io.readFully(h)
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        if (b.getInt(0) != LOCAL) throw IOException("cabecera perdida: ${e.name}")
        e.at + 30 + b.getShort(26).u() + b.getShort(28).u()
    }

    /** Un tramo del archivo. Varios pueden leer a la vez: cada lectura vuelve a su sitio. */
    private inner class Slice(private var at: Long, private var left: Long) : InputStream() {
        override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xFF }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (left <= 0) return -1
            val n = synchronized(this@Zip) { io.seek(at); io.read(b, off, minOf(len.toLong(), left).toInt()) }
            if (n < 0) return -1
            at += n; left -= n
            return n
        }
        override fun available() = minOf(left, Int.MAX_VALUE.toLong()).toInt()
    }

    /** Quita archivos del índice. El sitio no se recupera hasta [tidy]. */
    @Synchronized fun remove(names: Collection<String>) { names.forEach { live.remove(it) }; seal() }

    /** Bytes que ya no son de nadie. */
    val waste: Long get() = (length - used).coerceAtLeast(0)

    /** Rehace el archivo solo con lo que sigue dentro. El de antes no se toca hasta que el nuevo está entero. */
    @Synchronized fun tidy(): Zip {
        val fresh = File(file.path + ".nuevo"); fresh.delete()
        val z = open(fresh, large)
        try {
            val b = ByteArray(1 shl 18)
            for (e in live.values) {
                val at = z.io.length(); val label = e.name.toByteArray()
                val copy = e.copy(at = at)
                z.io.seek(at); z.io.write(z.head(copy, label))
                Slice(start(e), e.packed).let { s -> while (true) { val n = s.read(b, 0, b.size); if (n < 0) break; z.io.write(b, 0, n) } }
                z.live[e.name] = copy
            }
            z.seal()
        } catch (x: Throwable) { z.close(); fresh.delete(); throw x }
        z.close(); close()
        if (!fresh.renameTo(file)) throw IOException("no se ha podido sustituir")
        return open(file, large)
    }

    override fun close() = io.close()

    // Leer el índice

    private fun read() {
        val n = io.length()
        if (n == 0L) return
        // Lo normal es que el índice esté justo al final. Si no, se busca hacia atrás el último que esté entero.
        if (n >= 22 && index(n - 22)) { sealed = n; return }
        val step = 1 shl 20; val b = ByteArray(step + 21)
        var to = n
        while (to > 0) {
            val from = maxOf(0, to - step); val k = (minOf(n, to + 21) - from).toInt()
            io.seek(from); io.readFully(b, 0, k)
            for (i in k - 22 downTo 0) if (b[i] == 0x50.toByte() && b[i + 1] == 0x4B.toByte() && b[i + 2] == 5.toByte() && b[i + 3] == 6.toByte() && index(from + i)) {
                sealed = from + i + 22; io.setLength(sealed); return
            }
            to = from
        }
        throw IOException("no es un .zip o ha perdido su índice")
    }

    /** Lee el índice que termina en [at]. false si ahí no hay uno que cuadre. */
    private fun index(at: Long): Boolean = runCatching {
        val e = bytes(at, 22)
        if (e.getInt(0) != END || e.getShort(20).toInt() != 0) return false
        var count = e.getShort(10).u().toLong(); var size = e.getInt(12).u(); var from = e.getInt(16).u()
        if (count == 0xFFFFL || size == 0xFFFFFFFFL || from == 0xFFFFFFFFL) {
            val f = bytes(at - 20, 20); if (f.getInt(0) != FIND64) return false
            val g = bytes(f.getLong(8), 56); if (g.getInt(0) != END64) return false
            count = g.getLong(32); size = g.getLong(40); from = g.getLong(48)
        }
        if (from < 0 || size < 0 || from + size > at || size > MOST) return false
        val d = bytes(from, size.toInt()); val found = LinkedHashMap<String, Entry>()
        var i = 0
        for (k in 0 until count) {
            if (i + 46 > size || d.getInt(i) != CENTRAL) return false
            val name = d.getShort(i + 28).u(); val extra = d.getShort(i + 30).u(); val note = d.getShort(i + 32).u()
            var packed = d.getInt(i + 20).u(); var full = d.getInt(i + 24).u(); var where = d.getInt(i + 42).u()
            val label = ByteArray(name).also { for (x in it.indices) it[x] = d.get(i + 46 + x) }
            var x = i + 46 + name; val end = x + extra; var words = ""
            while (x + 4 <= end) {
                val tag = d.getShort(x).u(); val n = d.getShort(x + 2).u(); var y = x + 4
                if (tag == 1) { if (full == 0xFFFFFFFFL) { full = d.getLong(y); y += 8 }; if (packed == 0xFFFFFFFFL) { packed = d.getLong(y); y += 8 }; if (where == 0xFFFFFFFFL) where = d.getLong(y) }
                if (tag == NOTE.toInt()) words = String(ByteArray(n) { k -> d.get(y + k) })
                x += 4 + n
            }
            if (where + 30 + packed > from) return false
            val s = String(label); found[s] = Entry(s, full, packed, d.getInt(i + 16).u(), d.getShort(i + 10).u() == 8, d.getInt(i + 12), words, where)
            i = end + note
        }
        live.clear(); live.putAll(found)
        true
    }.getOrDefault(false)

    private fun bytes(at: Long, n: Int): ByteBuffer { val b = ByteArray(n); io.seek(at); io.readFully(b); return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN) }

    companion object {
        private const val LOCAL = 0x04034B50; private const val CENTRAL = 0x02014B50; private const val END = 0x06054B50; private const val END64 = 0x06064B50; private const val FIND64 = 0x07064B50
        private const val UTF8: Short = 0x0800
        /** La que usa Android para alinear sus APK: todo el mundo la conoce y la salta. */
        private const val FILLER = 0xD935.toShort()
        private const val NOTE: Short = 0x5341
        private const val EXTRA = 20
        private const val MOST = 256L shl 20

        private fun Short.u() = toInt() and 0xFFFF
        private fun Int.u() = toLong() and 0xFFFFFFFFL

        /** Abre el archivo o lo crea. Si quedó a medias, vuelve al último estado bueno. */
        fun open(file: File, large: Long = 0xFFFFFFFFL): Zip {
            file.parentFile?.mkdirs()
            val io = RandomAccessFile(file, "rw")
            return try { Zip(file, io, large).also { it.read() } } catch (e: Throwable) { io.close(); throw e }
        }

        /** Fecha de los .zip: pasos de dos segundos desde 1980, en hora local. */
        private fun dos(ms: Long): Int {
            val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
            if (t.year !in 1980..2107) return (1 shl 21) or (1 shl 16)
            return ((t.year - 1980) shl 25) or (t.monthValue shl 21) or (t.dayOfMonth shl 16) or (t.hour shl 11) or (t.minute shl 5) or (t.second / 2)
        }
    }
}
