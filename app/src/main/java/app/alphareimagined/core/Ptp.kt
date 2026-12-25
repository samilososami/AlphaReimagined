package app.alphareimagined.core

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Códigos PTP (ISO 15740) y MTP que usamos. */
object Op {
    const val DEVICE_INFO = 0x1001
    const val OPEN_SESSION = 0x1002
    const val CLOSE_SESSION = 0x1003
    const val STORAGE_IDS = 0x1004
    const val OBJECT_HANDLES = 0x1007
    const val OBJECT_INFO = 0x1008
    const val GET_OBJECT = 0x1009
    const val GET_THUMB = 0x100A
    const val PARTIAL = 0x101B
    const val PROP_VALUE = 0x9803
}

const val OK = 0x2001
const val SESSION_ALREADY_OPEN = 0x201E
private const val FMT_FOLDER = 0x3001
private const val PROP_SIZE = 0xDC04
private const val PROP_SONY_THUMB = 0xD8B1
private const val UNKNOWN_32 = 0xFFFFFFFFL

class PtpError(val code: Int, op: Int) :
    IOException("La cámara respondió 0x%04X a la operación 0x%04X".format(code, op))

/** Destino de la fase de datos. Nunca se guarda el archivo entero en memoria. */
interface Sink {
    fun begin(total: Long) {}
    fun write(buf: ByteArray, off: Int, len: Int)
}

class MemorySink : Sink {
    private var out = java.io.ByteArrayOutputStream()
    override fun begin(total: Long) {
        if (total in 1..64_000_000) out = java.io.ByteArrayOutputStream(total.toInt())
    }
    override fun write(buf: ByteArray, off: Int, len: Int) = out.write(buf, off, len)
    val bytes: ByteArray get() = out.toByteArray()
}

object NullSink : Sink {
    override fun write(buf: ByteArray, off: Int, len: Int) {}
}

/**
 * Si el destino falla a mitad (disco lleno, por ejemplo) seguimos vaciando la fase de datos:
 * cortarla dejaría la conversación con la cámara desincronizada.
 */
private class Guard(private val to: Sink) : Sink {
    var failure: Throwable? = null
    private inline fun safely(f: () -> Unit) { if (failure == null) try { f() } catch (e: Exception) { failure = SinkError(e) } }
    override fun begin(total: Long) = safely { to.begin(total) }
    override fun write(buf: ByteArray, off: Int, len: Int) = safely { to.write(buf, off, len) }
}

/** El problema está en el móvil, no en la cámara. */
class SinkError(cause: Throwable) : IOException(cause.message, cause)

/** Un canal por el que viaja una transacción PTP: el cable o la red. */
interface PtpTransport : Closeable {
    fun transact(op: Int, tid: Int, params: IntArray, sink: Sink): Int
}

internal class Reader(bytes: ByteArray) {
    private val b: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val left get() = b.remaining()
    fun u8() = b.get().toInt() and 0xFF
    fun u16() = b.short.toInt() and 0xFFFF
    fun i32() = b.int
    fun u32() = b.int.toLong() and 0xFFFFFFFFL
    fun u64() = b.long
    fun skip(n: Int) { b.position(b.position() + n) }
    fun str(): String {
        val n = u8()
        val sb = StringBuilder(n)
        repeat(n) { val c = b.short.toInt().toChar(); if (c != '\u0000') sb.append(c) }
        return sb.toString()
    }
    fun ints(): IntArray = IntArray(checked(u32(), 4)) { i32() }
    fun shorts(): IntArray = IntArray(checked(u32(), 2)) { u16() }
    private fun checked(n: Long, width: Int): Int {
        if (n * width > left) throw IOException("Lista PTP truncada")
        return n.toInt()
    }
}

/** Cliente PTP sobre cualquier transporte. No es concurrente: lo serializa [Lane]. */
class PtpClient(private val transport: PtpTransport) : Closeable {
    private var tid = 0
    var model = "Cámara Sony"; private set
    var operations: Set<Int> = emptySet(); private set
    private var sonyThumbs = true

    private fun call(op: Int, vararg params: Int, sink: Sink = NullSink) {
        val guard = Guard(sink)
        val code = transport.transact(op, tid++, params, guard)
        guard.failure?.let { throw it }
        if (code != OK) throw PtpError(code, op)
    }

    private fun read(op: Int, vararg params: Int): ByteArray =
        MemorySink().also { call(op, *params, sink = it) }.bytes

    fun open() {
        tid = 0
        try {
            call(Op.OPEN_SESSION, 1)
        } catch (e: PtpError) {
            if (e.code != SESSION_ALREADY_OPEN) throw e
            runCatching { call(Op.CLOSE_SESSION) }
            tid = 0
            call(Op.OPEN_SESSION, 1)
        }
        val r = Reader(read(Op.DEVICE_INFO))
        r.skip(2 + 4 + 2); r.str(); r.skip(2)
        operations = r.shorts().toSet()
        repeat(4) { r.shorts() }
        r.str()
        r.str().trim().takeIf { it.isNotEmpty() }?.let { model = it }
    }

    /** Todos los handles de todas las tarjetas, los más nuevos primero. */
    fun handles(): List<Int> {
        val out = LinkedHashSet<Int>()
        for (storage in Reader(read(Op.STORAGE_IDS)).ints()) {
            if (storage and 0xFFFF == 0) continue // ranura vacía
            out += Reader(read(Op.OBJECT_HANDLES, storage, 0, 0)).ints().toList()
        }
        return out.toList().asReversed()
    }

    fun children(folder: Int): List<Int> = Reader(read(Op.OBJECT_HANDLES, -1, 0, folder)).ints().toList()

    sealed interface Entry
    data class Folder(val handle: Int) : Entry
    data class File(val shot: Shot) : Entry

    fun info(handle: Int): Entry {
        val r = Reader(read(Op.OBJECT_INFO, handle))
        r.skip(4)
        val format = r.u16()
        r.skip(2)
        var size = r.u32()
        r.skip(2 + 4 + 4 + 4)
        val w = r.i32(); val h = r.i32()
        r.skip(4 + 4 + 2 + 4 + 4)
        val name = r.str()
        val created = r.str()
        val modified = if (r.left > 0) r.str() else ""
        if (format == FMT_FOLDER) return Folder(handle)
        if (size == UNKNOWN_32) size = bigSize(handle) ?: size
        val date = parsePtpDate(created) ?: parsePtpDate(modified) ?: 0L
        return File(Shot(handle, name, size, w, h, date, kindOf(format, name)))
    }

    /** PTP solo tiene 32 bits para el tamaño; los clips de más de 4 GB lo dan por MTP. */
    private fun bigSize(handle: Int): Long? =
        if (Op.PROP_VALUE !in operations) null
        else runCatching { Reader(read(Op.PROP_VALUE, handle, PROP_SIZE)).u64() }.getOrNull()?.takeIf { it > 0 }

    fun thumb(handle: Int): ByteArray? {
        if (sonyThumbs && Op.PROP_VALUE in operations) {
            // Miniatura propia de Sony: ya viene girada en las verticales.
            try {
                val raw = read(Op.PROP_VALUE, handle, PROP_SONY_THUMB)
                val body = when {
                    raw.isJpeg(0) -> raw
                    raw.size > 6 && raw.isJpeg(4) -> raw.copyOfRange(4, raw.size)
                    else -> null
                }
                if (body != null) return body
            } catch (e: PtpError) {
                if (e.code != 0x2009) sonyThumbs = false
            }
        }
        return try { read(Op.GET_THUMB, handle).takeIf { it.size > 64 } } catch (_: PtpError) { null }
    }

    fun partial(handle: Int, offset: Long, size: Int, sink: Sink) =
        call(Op.PARTIAL, handle, offset.toInt(), size, sink = sink)

    fun fetch(handle: Int, sink: Sink) = call(Op.GET_OBJECT, handle, sink = sink)

    /** Latido: mantiene viva la conexión y detecta si se ha caído. */
    fun ping() { read(Op.STORAGE_IDS) }

    fun closeSession() { runCatching { call(Op.CLOSE_SESSION) } }
    override fun close() = transport.close()
}

internal fun ByteArray.isJpeg(at: Int) =
    size > at + 2 && this[at] == 0xFF.toByte() && this[at + 1] == 0xD8.toByte()
