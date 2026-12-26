package app.alphareimagined.core

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/** La cámara contesta pero exige emparejarse con la app oficial (cuerpos recientes con Creators' App). */
class RefusedError : Told(say.refused)

/** PTP/IP: así hablan por Wi-Fi la ZV-E10 y su generación (puerto 15740, sin emparejar). */
class PtpIpTransport(host: String, port: Int = PORT, timeoutMs: Int = 6000) : PtpTransport {
    private val command = Socket()
    private val events = Socket()
    private val cin: InputStream
    private val buf = ByteArray(128 * 1024)
    @Volatile private var closed = false

    init {
        try {
            command.tcpNoDelay = true
            command.receiveBufferSize = 1 shl 20
            command.connect(InetSocketAddress(host, port), timeoutMs)
            // La primera vez hay cámaras que preguntan en su pantalla antes de contestar.
            command.soTimeout = 30_000
            cin = BufferedInputStream(command.getInputStream(), 1 shl 16)
            val name = "Alpha Reimagined\u0000".toByteArray(Charsets.UTF_16LE)
            send(command, INIT_CMD, le(16 + name.size + 4).put(GUID).put(name).putInt(0x00010000))
            val ack = header(cin)
            if (ack.type != INIT_CMD_ACK) {
                val why = runCatching { le32(body(cin, ack.len)) }.getOrNull()
                Trace.add("PTP/IP refused: packet ${ack.type}, reason $why")
                // Ocupada: todavía no ha soltado la conexión anterior. Basta con esperar.
                throw if (why == BUSY) IOException("busy") else RefusedError()
            }
            val connection = le32(body(cin, ack.len))
            events.connect(InetSocketAddress(host, port), timeoutMs)
            send(events, INIT_EVT, le(4).putInt(connection))
            val evIn = events.getInputStream()
            events.soTimeout = timeoutMs
            val eack = header(evIn)
            if (eack.type != INIT_EVT_ACK) throw IOException("event channel refused, packet ${eack.type}")
            body(evIn, eack.len)
            events.soTimeout = 0
            thread(isDaemon = true, name = "ptpip-events") { listen(evIn) }
        } catch (e: Throwable) {
            close(); throw e
        }
    }

    /** La cámara pregunta de vez en cuando si seguimos aquí. */
    private fun listen(input: InputStream) = try {
        while (!closed) {
            val h = header(input)
            val b = body(input, h.len)
            if (h.type == EVENT && b.size >= 2) Trace.add("Event ${hex((b[0].toInt() and 0xFF) or (b[1].toInt() and 0xFF shl 8))}")
            if (h.type == PROBE) send(events, PROBE_ACK, le(0))
        }
    } catch (_: IOException) {
    }

    override fun transact(op: Int, tid: Int, params: IntArray, sink: Sink, data: ByteArray?): Reply {
        // Con miles de fotos, a la cámara le cuesta hacer la lista.
        command.soTimeout = if (op == Op.OBJECT_HANDLES) 120_000 else 20_000
        val p = le(10 + params.size * 4).putInt(if (data == null) 1 else 2).putShort(op.toShort()).putInt(tid)
        params.forEach { p.putInt(it) }
        send(command, REQUEST, p)
        if (data != null) {
            send(command, DATA_START, le(12).putInt(tid).putLong(data.size.toLong()))
            send(command, DATA_END, le(4 + data.size).putInt(tid).put(data))
        }
        while (true) {
            val h = header(cin)
            when (h.type) {
                RESPONSE -> {
                    val b = ByteBuffer.wrap(body(cin, h.len)).order(ByteOrder.LITTLE_ENDIAN)
                    val code = b.short.toInt() and 0xFFFF
                    if (b.remaining() >= 4) b.int
                    return Reply(code, IntArray(b.remaining() / 4) { b.int })
                }
                DATA_START -> {
                    val b = ByteBuffer.wrap(body(cin, h.len)).order(ByteOrder.LITTLE_ENDIAN)
                    b.int
                    sink.begin(if (b.remaining() >= 8) b.long else b.int.toLong() and 0xFFFFFFFFL)
                }
                DATA, DATA_END -> {
                    var left = h.len - 4
                    exact(cin, buf, 4)
                    while (left > 0) {
                        val n = cin.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                        if (n < 0) throw IOException("closed by the camera")
                        sink.write(buf, 0, n)
                        left -= n
                    }
                }
                PROBE -> { body(cin, h.len); send(command, PROBE_ACK, le(0)) }
                else -> body(cin, h.len)
            }
        }
    }

    override fun close() {
        closed = true
        runCatching { command.close() }
        runCatching { events.close() }
    }

    private class Header(val type: Int, val len: Long)

    private fun header(i: InputStream): Header {
        val h = ByteArray(8)
        exact(i, h, 8)
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        val len = (b.int.toLong() and 0xFFFFFFFFL) - 8
        if (len < 0) throw IOException("invalid packet")
        return Header(b.int, len)
    }

    private fun body(i: InputStream, len: Long): ByteArray {
        if (len > 1 shl 20) throw IOException("unexpected packet of $len bytes")
        return ByteArray(len.toInt()).also { exact(i, it, it.size) }
    }

    private fun exact(i: InputStream, b: ByteArray, n: Int) = DataInputStream(i).readFully(b, 0, n)

    private fun send(s: Socket, type: Int, payload: ByteBuffer) {
        val n = payload.position()
        val out = le(8 + n).putInt(8 + n).putInt(type).put(payload.array(), 0, n)
        synchronized(s) { s.getOutputStream().write(out.array()) }
    }

    companion object {
        const val PORT = 15740
        private const val BUSY = 2
        internal const val INIT_CMD = 1
        internal const val INIT_CMD_ACK = 2
        internal const val INIT_EVT = 3
        internal const val INIT_EVT_ACK = 4
        internal const val REQUEST = 6
        internal const val RESPONSE = 7
        internal const val EVENT = 8
        internal const val DATA_START = 9
        internal const val DATA = 10
        internal const val DATA_END = 12
        internal const val PROBE = 13
        internal const val PROBE_ACK = 14
        private val GUID = ByteArray(16).also { it[8] = -1; it[9] = -1; it[15] = 0x0A }
        private fun le(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        private fun le32(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int
    }
}
