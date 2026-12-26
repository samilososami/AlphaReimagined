package app.alphareimagined.core

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Los dos extremos bulk del cable. Se abstrae para poder probar el protocolo sin cámara. */
interface UsbPipe : Closeable {
    val packetSize: Int
    /** Cuánto se puede pedir de una sola vez. */
    val gulp: Int get() = 16 * 1024
    fun write(data: ByteArray, len: Int): Int
    /** Bytes leídos (0 = paquete vacío), que pueden ser menos de los pedidos, o -errno si falla. */
    fun read(into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int
    /** Desbloquea un extremo, aquí y en la cámara. Solo el que toca: el otro perdería la cuenta. */
    fun clearHalt(input: Boolean) {}
    /** Reinicio propio de la clase: la cámara olvida la orden a medias. */
    fun resetClass() {}
    /** Reinicio del puerto, como desenchufar y volver a enchufar. false si no se ha podido. */
    fun resetPort(): Boolean = false
    /** Petición de control de entrada dirigida a la interfaz. */
    fun control(type: Int, request: Int, value: Int, into: ByteArray, len: Int): Int = -1
}

/** Reinicio completo de la conversación. */
fun UsbPipe.recover() { resetClass(); clearHalt(true); clearHalt(false) }

internal const val EPIPE = 32
private val ERRORS = mapOf(1 to "EPERM", 5 to "EIO", 6 to "ENXIO", 9 to "EBADF", 11 to "EAGAIN", 12 to "ENOMEM", 16 to "EBUSY", 19 to "ENODEV", 22 to "EINVAL",
    EPIPE to "EPIPE", 71 to "EPROTO", 75 to "EOVERFLOW", 84 to "EILSEQ", 108 to "ESHUTDOWN", 110 to "ETIMEDOUT", 121 to "EREMOTEIO")
/** Nombre del error de usbfs, para el registro. */
internal fun errno(n: Int) = if (n >= 0) "$n bytes" else ERRORS[-n] ?: "error ${-n}"
/** El cable ya no está: no tiene sentido insistir. */
internal fun unplugged(n: Int) = -n in intArrayOf(9, 19, 108)

/**
 * PTP sobre USB. Transporte propio en lugar de android.mtp porque aquel no sabe
 * recibir objetos de más de 4 GB (un clip 4K de seis minutos) ni informa del progreso.
 */
class PtpUsbTransport(private val pipe: UsbPipe) : PtpTransport {
    private val buf = ByteArray(512 * 1024)
    private var pos = 0
    private var end = 0
    private var short = false

    override fun transact(op: Int, tid: Int, params: IntArray, sink: Sink, data: ByteArray?): Reply {
        val n = HEADER + params.size * 4
        val c = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(n).putShort(COMMAND).putShort(op.toShort()).putInt(tid)
        params.forEach { c.putInt(it) }
        pos = 0; end = 0
        if (pipe.write(c.array(), n) != n) {
            pipe.recover()
            val w = pipe.write(c.array(), n)
            if (w != n) { Trace.add("PTP over USB: command ${hex(op)} not accepted (${errno(w)})"); throw Told(say.cableLost) }
        }
        if (data != null) {
            val m = HEADER + data.size
            val d = ByteBuffer.allocate(m).order(ByteOrder.LITTLE_ENDIAN).putInt(m).putShort(DATA).putShort(op.toShort()).putInt(tid).put(data)
            val w = pipe.write(d.array(), m)
            if (w != m) { Trace.add("PTP over USB: data of ${hex(op)} not accepted (${errno(w)})"); throw Told(say.cableLost) }
        }
        while (true) {
            need(HEADER)
            val h = ByteBuffer.wrap(buf, pos, HEADER).order(ByteOrder.LITTLE_ENDIAN)
            val len = h.int.toLong() and 0xFFFFFFFFL
            val type = h.short
            val code = h.short.toInt() and 0xFFFF
            val from = h.int
            pos += HEADER
            if (len < HEADER) throw Told(say.badReply)
            val stale = from != tid && op != Op.OPEN_SESSION
            when (type) {
                DATA -> if (len == UNKNOWN) untilShort(if (stale) NullSink else sink)
                else {
                    if (!stale) sink.begin(len - HEADER)
                    known(len - HEADER, if (stale) NullSink else sink)
                }
                RESPONSE -> {
                    val extra = java.io.ByteArrayOutputStream()
                    known(len - HEADER, object : Sink { override fun write(buf: ByteArray, off: Int, len: Int) = extra.write(buf, off, len) })
                    val b = ByteBuffer.wrap(extra.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
                    if (!stale) return Reply(code, IntArray(b.remaining() / 4) { b.int })
                }
                else -> { Trace.add("PTP over USB: unknown container $type"); throw Told(say.badReply) }
            }
        }
    }

    private fun known(total: Long, sink: Sink) {
        var left = total
        while (left > 0) {
            if (pos == end) fill()
            val n = minOf(left, (end - pos).toLong()).toInt()
            sink.write(buf, pos, n)
            pos += n; left -= n
        }
    }

    /** Tamaño desconocido (más de 4 GB): los datos acaban en el primer paquete corto. */
    private fun untilShort(sink: Sink) {
        sink.begin(-1)
        var first = true
        while (true) {
            val headerOnly = first && end - pos == 0 && end == HEADER
            if (end > pos) sink.write(buf, pos, end - pos)
            pos = end
            if (short && !headerOnly) return
            first = false
            fill(allowEmpty = true)
        }
    }

    private fun need(n: Int) {
        while (end - pos < n) {
            if (pos > 0) { System.arraycopy(buf, pos, buf, 0, end - pos); end -= pos; pos = 0 }
            val r = pull(end, buf.size - end)
            end += r
        }
    }

    private fun fill(allowEmpty: Boolean = false) {
        do { pos = 0; end = pull(0, buf.size) } while (end == 0 && !allowEmpty)
    }

    private val tmp = ByteArray(16 * 1024)
    private fun pull(at: Int, room: Int): Int {
        val n: Int
        if (at == 0) {
            n = pipe.read(buf, 0, room - room % pipe.packetSize, TIMEOUT)
            if (n < 0) lost(n)
        } else {
            n = pipe.read(tmp, 0, tmp.size, TIMEOUT)
            if (n < 0) lost(n)
            System.arraycopy(tmp, 0, buf, at, n)
        }
        short = n % pipe.packetSize != 0 || n == 0
        return n
    }

    private fun lost(n: Int): Nothing { Trace.add("PTP over USB: read failed (${errno(n)})"); throw Told(say.cableLost) }

    override fun close() = pipe.close()

    private companion object {
        const val HEADER = 12
        const val COMMAND: Short = 1
        const val DATA: Short = 2
        const val RESPONSE: Short = 3
        const val UNKNOWN = 0xFFFFFFFFL
        const val TIMEOUT = 20_000
    }
}
