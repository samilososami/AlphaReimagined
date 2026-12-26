package app.alphareimagined.core

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Códigos PTP (ISO 15740), MTP y los propios de Sony que usamos. */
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
    const val SONY_CONNECT = 0x9201
    const val SONY_EXT_INFO = 0x9202
    /** Valor de un ajuste, en la fase de datos. */
    const val SONY_SET = 0x9205
    /** Pulsar o soltar un botón, en la fase de datos. */
    const val SONY_PRESS = 0x9207
    /** Todos los ajustes de la cámara, con su valor y los que admite. */
    const val SONY_PROPS = 0x9209
    const val DELETE = 0x100B
    const val SONY_OPEN_SESSION = 0x9210
    const val SONY_TRANSFER_MODE = 0x9212
    /** Lectura por trozos con 64 bits. Según el cuerpo la anuncian con un código u otro. */
    val SONY_PARTIAL = intArrayOf(0x9211, 0x9219)
}

const val OK = 0x2001
const val SESSION_ALREADY_OPEN = 0x201E
const val STORE_NOT_AVAILABLE = 0x2013
private const val DEVICE_BUSY = 0x2019
private const val FMT_FOLDER = 0x3001
private const val PROP_SIZE = 0xDC04
private const val PROP_SONY_THUMB = 0xD8B1
private const val UNKNOWN_32 = 0xFFFFFFFFL
private const val SONY_V3 = 300
/** Almacén virtual con lo que el usuario ha marcado en la cámara. */
private const val STORE_PICKED = 0x00F10001

/** Falla una petición, pero la conexión sigue sirviendo. */
open class CameraError(message: String, cause: Throwable? = null) : Told(message, cause)

class PtpError(val code: Int) : CameraError(say.code(code))

/** La cámara contesta, pero no admite que la manejen. */
class RemoteRefused : CameraError(say.remoteRefused)

/** Conectados, pero la cámara no enseña ninguna tarjeta. */
class NoStoreError(message: String) : CameraError(message)

/** Qué deja ver la cámara: toda la tarjeta o solo lo que se ha marcado en ella. */
enum class Shelf { CARD, PICKED }

/** Destino de la fase de datos. Nunca se guarda el archivo entero en memoria. */
interface Sink {
    fun begin(total: Long) {}
    /** Bytes en camino, aún sin dar por buenos. Solo para enseñar el avance. */
    fun coming(n: Int) {}
    fun write(buf: ByteArray, off: Int, len: Int)
}

open class MemorySink : Sink {
    fun size() = out.size()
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
    override fun coming(n: Int) = to.coming(n)
    override fun write(buf: ByteArray, off: Int, len: Int) = safely { to.write(buf, off, len) }
}

/** El problema está en el móvil, no en la cámara. */
class SinkError(cause: Throwable) : IOException(cause.message, cause)

/** Lo que contesta la cámara al acabar: el código y, según la orden, algún dato más. */
class Reply(val code: Int, val params: IntArray = IntArray(0))

/** Un canal por el que viaja una transacción PTP: el cable o la red. */
interface PtpTransport : Closeable {
    /** Con [data], la orden lleva datos hacia la cámara en lugar de traerlos. */
    fun transact(op: Int, tid: Int, params: IntArray, sink: Sink, data: ByteArray? = null): Reply
}

internal class Reader(bytes: ByteArray) {
    private val b: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val left get() = b.remaining()
    fun u8() = b.get().toInt() and 0xFF
    fun u16() = b.short.toInt() and 0xFFFF
    fun i32() = b.int
    fun u32() = b.int.toLong() and 0xFFFFFFFFL
    fun u64() = b.long
    fun peek16() = b.getShort(b.position()).toInt() and 0xFFFF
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
        if (n * width > left) throw Told(say.badReply)
        return n.toInt()
    }
}

/** Cliente PTP sobre cualquier transporte. No es concurrente: lo serializa [Lane]. */
class PtpClient(private val transport: PtpTransport) : Closeable {
    private var tid = 0
    private var name = ""
    val model get() = name.ifEmpty { say.genericCamera }
    var operations: Set<Int> = emptySet(); private set
    private var sonyThumbs = true
    private var picking = 0
    private var transfer = false
    private var stores: List<Int> = emptyList()
    private val sony get() = Op.SONY_CONNECT in operations || Op.SONY_OPEN_SESSION in operations
    private var partialOps: List<Int> = emptyList()
    val canPeek get() = partialOps.isNotEmpty()

    private fun call(op: Int, vararg params: Int, sink: Sink = NullSink, data: ByteArray? = null): Reply {
        val guard = Guard(sink)
        val reply = transport.transact(op, tid++, params, guard, data)
        val code = reply.code
        if (op !in QUIET || (code != OK && !(op == Op.STORAGE_IDS && code == STORE_NOT_AVAILABLE))) Trace.add("${hex(op)} (${params.joinToString { if (it in 0..9999) "$it" else "0x%X".format(it) }}) -> ${hex(code)}")
        guard.failure?.let { throw it }
        if (code != OK) throw PtpError(code)
        return reply
    }

    private fun read(op: Int, vararg params: Int): ByteArray =
        MemorySink().also { call(op, *params, sink = it) }.bytes

    private fun attempt(op: Int, vararg params: Int): Boolean = try { call(op, *params); true } catch (_: PtpError) { false }

    /**
     * Por Wi-Fi, una sesión PTP normal deja a las Sony en modo control remoto y la tarjeta no
     * existe para nosotros. Con [contents] pedimos la sesión de transferencia de Sony, que es
     * lo que hace la app oficial: abrir en modo 1 y presentarse en tres fases.
     */
    fun open(contents: Boolean) {
        tid = 0
        identify()
        transfer = contents && sony
        Trace.add(if (transfer) "Opening a Sony transfer session" else "Opening a standard session")
        if (transfer) {
            if (!session(Op.SONY_OPEN_SESSION, 1, 1)) if (!session(Op.OPEN_SESSION, 1)) throw NoStoreError(say.sessionRefused)
            handshake()
        } else if (!session(Op.OPEN_SESSION, 1)) throw NoStoreError(say.sessionRefused)
        partialOps = (Op.SONY_PARTIAL.toList() + Op.PARTIAL).filter { it in operations }
    }

    // Control remoto

    /** Sabe dejarse manejar desde fuera. Lo que no dice es si ahora mismo está en ese modo. */
    val steerable get() = Op.SONY_CONNECT in operations && Op.SONY_PROPS in operations

    /** Sesión corriente y presentación de Sony: a partir de aquí la cámara obedece y manda lo que ve. */
    fun openRemote() {
        tid = 0
        identify()
        if (!steerable) throw RemoteRefused()
        Trace.add("Opening a remote control session")
        if (!session(Op.OPEN_SESSION, 1)) throw NoStoreError(say.sessionRefused)
        handshake()
    }

    fun props(): ByteArray = read(Op.SONY_PROPS)
    fun set(code: Int, value: ByteArray) { call(Op.SONY_SET, code, data = value) }
    fun press(code: Int, value: ByteArray) { call(Op.SONY_PRESS, code, data = value) }
    fun raw(handle: Int): ByteArray = read(Op.GET_OBJECT, handle)

    val canDelete get() = Op.DELETE in operations
    fun delete(handle: Int) { call(Op.DELETE, handle, 0) }

    private fun identify() {
        val r = Reader(read(Op.DEVICE_INFO))
        r.skip(2 + 4 + 2); r.str(); r.skip(2)
        operations = r.shorts().toSet()
        repeat(4) { r.shorts() }
        r.str()
        r.str().trim().takeIf { it.isNotEmpty() }?.let { name = it }
        val version = if (r.left > 0) r.str() else ""
        Trace.add("Camera $model, firmware $version, operations ${operations.sorted().joinToString(" ") { "%04X".format(it) }}")
    }

    private fun session(op: Int, vararg params: Int): Boolean {
        repeat(2) {
            tid = 0
            try {
                call(op, *params)
                return true
            } catch (e: PtpError) {
                // La cámara aún guarda la sesión anterior: la cerramos y repetimos.
                if (e.code != SESSION_ALREADY_OPEN) return false
                attempt(Op.CLOSE_SESSION)
            }
        }
        return false
    }

    private fun handshake() {
        try {
            read(Op.SONY_CONNECT, 1, 0, 0)
            read(Op.SONY_CONNECT, 2, 0, 0)
            for (n in 0 until 20) {
                val b = read(Op.SONY_EXT_INFO, SONY_V3)
                if (b.size >= 2 && Reader(b).u16() == SONY_V3) break
                Thread.sleep(60)
            }
            read(Op.SONY_CONNECT, 3, 0, 0)
        } catch (e: PtpError) {
            Trace.add("Sony handshake incomplete: ${hex(e.code)}")
        }
    }

    private fun storageIds(): List<Int> = try {
        Reader(read(Op.STORAGE_IDS)).ints().toList().also { l -> Trace.add("Storages: ${l.joinToString { "0x%08X".format(it) }.ifEmpty { "none" }}") }
    } catch (e: PtpError) {
        if (e.code != STORE_NOT_AVAILABLE && e.code != DEVICE_BUSY) throw e
        Trace.add("No storage available yet")
        emptyList()
    }

    /** Consigue que la cámara enseñe algo. null si no hay manera. */
    fun reveal(waitMs: Long = 12_000): Shelf? {
        val ids = storageIds()
        if (STORE_PICKED in ids) {
            if (transfer && attempt(Op.SONY_TRANSFER_MODE, 1, 1, 0)) picking = 1
            stores = listOf(STORE_PICKED)
            return Shelf.PICKED
        }
        if (ids.isNotEmpty()) return settle(ids)
        return if (wholeCard(waitMs)) Shelf.CARD else null
    }

    /** «Elige el smartphone»: la cámara tarda un poco en montar la tarjeta para nosotros. */
    fun wholeCard(waitMs: Long = 12_000): Boolean {
        if (!transfer) return false
        if (picking == 1) attempt(Op.SONY_TRANSFER_MODE, 1, 0, 1)
        picking = if (attempt(Op.SONY_TRANSFER_MODE, 2, 1, 0)) 2 else return false
        val until = System.nanoTime() + waitMs * 1_000_000
        while (System.nanoTime() < until) {
            val ids = storageIds().filter { it != STORE_PICKED }
            if (ids.isNotEmpty()) { settle(ids); return true }
            Thread.sleep(300)
        }
        return false
    }

    private fun settle(ids: List<Int>): Shelf {
        // Con los 16 bits bajos a cero, la ranura está vacía. Si solo hay de esas, probamos igualmente.
        stores = ids.filter { it and 0xFFFF != 0 }.ifEmpty { ids }
        return Shelf.CARD
    }

    data class Ref(val store: Int, val handle: Int)

    private fun handles(store: Int, parent: Int): List<Int> = try {
        Reader(read(Op.OBJECT_HANDLES, store, 0, parent)).ints().toList()
    } catch (_: PtpError) {
        emptyList()
    }

    /** Punto de partida del listado, lo más nuevo primero. */
    fun roots(): List<Ref> = stores.flatMap { s ->
        // 0 = todo a cualquier profundidad; si la cámara no lo admite, empezamos por la raíz.
        val all = handles(s, 0).ifEmpty { handles(s, -1) }
        Trace.add("Storage 0x%08X: ${all.size} objects".format(s))
        all.asReversed().map { Ref(s, it) }
        // Último recurso: preguntar por todos los almacenes a la vez.
    }.ifEmpty { handles(-1, 0).also { Trace.add("All storages: ${it.size} objects") }.asReversed().map { Ref(-1, it) } }

    fun children(folder: Ref): List<Ref> = handles(folder.store, folder.handle).asReversed().map { Ref(folder.store, it) }

    sealed interface Entry
    data object Folder : Entry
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
        val created = if (r.left > 0) r.str() else ""
        val modified = if (r.left > 0) r.str() else ""
        if (format == FMT_FOLDER) return Folder
        if (size == UNKNOWN_32) size = bigSize(handle) ?: size
        val date = parsePtpDate(created) ?: parsePtpDate(modified) ?: 0L
        return File(Shot(handle, name, size, w, h, date, kindOf(format, name)))
    }

    /** PTP solo tiene 32 bits para el tamaño; los clips de más de 4 GB lo dan por MTP. */
    private fun bigSize(handle: Int): Long? =
        if (Op.PROP_VALUE !in operations) null
        else runCatching { Reader(read(Op.PROP_VALUE, handle, PROP_SIZE)).u64() }.getOrNull()?.takeIf { it > 0 }

    class Thumb(val bytes: ByteArray, val upright: Boolean)

    fun thumb(handle: Int): Thumb? {
        if (sonyThumbs && Op.PROP_VALUE in operations) {
            // Miniatura propia de Sony: ya viene girada en las verticales.
            try {
                val raw = read(Op.PROP_VALUE, handle, PROP_SONY_THUMB)
                val body = when {
                    raw.isJpeg(0) -> raw
                    raw.size > 6 && raw.isJpeg(4) -> raw.copyOfRange(4, raw.size)
                    else -> null
                }
                if (body != null) return Thumb(body, true)
            } catch (e: PtpError) {
                if (e.code != 0x2009) sonyThumbs = false
            }
        }
        return try { read(Op.GET_THUMB, handle).takeIf { it.size > 64 }?.let { Thumb(it, false) } } catch (_: PtpError) { null }
    }

    /**
     * Lee un trozo de hasta [size] bytes. Devuelve solo los que la cámara dice haber leído: el resto del paquete, si
     * lo hay, es relleno. null si esta cámara no sabe, después de probar todas las variantes que anuncia.
     */
    fun partial(handle: Int, offset: Long, size: Int, coming: (Int) -> Unit = {}): ByteArray? {
        while (true) {
            val op = partialOps.firstOrNull { it != Op.PARTIAL || offset + size <= UNKNOWN_32 } ?: return null
            val m = object : MemorySink() { override fun write(buf: ByteArray, off: Int, len: Int) { super.write(buf, off, len); coming(size()) } }
            var why = "no data"
            try {
                val r = if (op == Op.PARTIAL) call(op, handle, offset.toInt(), size, sink = m)
                else call(op, handle, offset.toInt(), (offset ushr 32).toInt(), size, sink = m)
                val b = m.bytes
                val said = r.params.firstOrNull()?.toLong()?.and(0xFFFFFFFFL)
                if (chatty > 0) { chatty--; Trace.add("${hex(op)}: asked $size at $offset, received ${b.size}, declared ${said ?: "nothing"}") }
                if (b.isNotEmpty()) return if (said != null && said in 1 until b.size) b.copyOf(said.toInt()) else b
            } catch (e: PtpError) {
                if (m.bytes.isNotEmpty()) throw e
                why = hex(e.code)
            }
            Trace.add("Partial reads with ${hex(op)} do not work on this camera: $why")
            partialOps = partialOps - op
        }
    }

    /** Las primeras lecturas parciales se apuntan enteras: es lo que hace falta para saber qué hace cada cámara. */
    private var chatty = 6

    fun fetch(handle: Int, sink: Sink) { call(Op.GET_OBJECT, handle, sink = sink) }

    /** Latido: mantiene viva la conexión y detecta si se ha caído. */
    fun ping() { try { read(Op.STORAGE_IDS) } catch (_: PtpError) {} }

    /** Devuelve la cámara a su sitio: quita «Operando desde el smartphone» de su pantalla. */
    fun leave() {
        if (picking > 0) attempt(Op.SONY_TRANSFER_MODE, picking, 0, 0)
        picking = 0
        attempt(Op.CLOSE_SESSION)
    }

    override fun close() = transport.close()

    private companion object {
        /** Se repiten cientos de veces: solo interesan en el registro si fallan. */
        val QUIET = setOf(Op.OBJECT_INFO, Op.GET_THUMB, Op.PROP_VALUE, Op.PARTIAL, Op.STORAGE_IDS, Op.GET_OBJECT, Op.SONY_PROPS, 0x9211, 0x9219)
    }
}

internal fun ByteArray.isJpeg(at: Int) =
    size > at + 2 && this[at] == 0xFF.toByte() && this[at + 1] == 0xD8.toByte()
