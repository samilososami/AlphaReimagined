package app.alphareimagined.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** El cable ha fallado a mitad de una orden. [gone] si ya no hay nada al otro lado. */
class BulkError(val code: Int, message: String) : Told(message) {
    val gone get() = unplugged(code)
    val late get() = code == -110
}

/**
 * Almacenamiento masivo USB, «Bulk-Only Transport»: orden de 31 bytes, datos y estado de 13.
 * Las cámaras se atascan si no se sigue al pie de la letra, sobre todo al recuperarse de un fallo.
 */
class Bulk(private val pipe: UsbPipe) {
    /** Sectores por orden. Empieza en 64 KB, lo que pide Windows, y baja si a la cámara se le atraganta. */
    var blocks = 128; private set
    private var tag = 1
    private val packet = pipe.packetSize
    private val scratch = ByteArray(maxOf(CHUNK, packet))
    private val recent = ArrayDeque<String>()

    /** Cuántas unidades enseña la cámara. */
    fun units(): Int {
        val b = ByteArray(1)
        val n = pipe.control(0xA1, 0xFE, 0, b, 1)
        // Quien solo tiene una puede no saber contestar.
        return if (n == 1) (b[0].toInt() and 0x0F) + 1 else 1
    }

    /** true si la orden ha ido bien y han llegado todos los datos. */
    fun run(unit: Int, cdb: ByteArray, into: ByteArray? = null, off: Int = 0, len: Int = 0): Boolean {
        val t = tag++
        val start = System.nanoTime()
        var got = 0
        fun note(end: String) {
            val what = NAMES[cdb[0].toInt() and 0xFF] ?: "%02X".format(cdb[0])
            val where = if (cdb[0].toInt() == 0x28) " ${ByteBuffer.wrap(cdb).getInt(2).toLong() and 0xFFFFFFFFL}+${ByteBuffer.wrap(cdb).getShort(7).toInt() and 0xFFFF}" else ""
            if (recent.size == 8) recent.removeFirst()
            recent += "LUN $unit $what$where: $end, $got/$len bytes, ${(System.nanoTime() - start) / 100_000 / 10.0} ms"
        }
        fun broken(stage: String, code: Int): Nothing {
            note("$stage ${errno(code)}")
            Trace.add("USB transfer failed. Last commands:\n" + recent.joinToString("\n") { "    $it" })
            recent.clear()
            throw BulkError(code, say.cableLost)
        }
        val cbw = ByteBuffer.allocate(31).order(ByteOrder.LITTLE_ENDIAN).putInt(0x43425355).putInt(t).putInt(len)
            .put(if (len > 0) 0x80.toByte() else 0).put(unit.toByte()).put(cdb.size.toByte()).put(cdb)
        val w = pipe.write(cbw.array(), 31)
        if (w != 31) broken("command", w)

        var status = -1
        while (got < len) {
            // Nunca se pide menos de un paquete: si la cámara manda más de lo pedido, el puerto da error.
            val whole = minOf(CHUNK, len - got) / packet * packet
            val n = if (whole > 0) pipe.read(into!!, off + got, whole, TIMEOUT) else pipe.read(scratch, 0, packet, TIMEOUT)
            if (n == -EPIPE) { pipe.clearHalt(true); break }
            if (n < 0) broken("data", n)
            val from = if (whole > 0) into!! else scratch
            // Hay quien se salta los datos y pasa directamente al estado.
            if (n == 13) { status = state(from, if (whole > 0) off + got else 0, t); if (status >= 0) break }
            if (whole == 0) scratch.copyInto(into!!, off + got, 0, minOf(n, len - got))
            got += minOf(n, len - got)
            if (n == 0 || n % packet != 0) break
        }
        var stalls = 0
        var spare = 0
        while (status < 0) {
            val n = pipe.read(scratch, 0, packet, TIMEOUT)
            if (n == -EPIPE && stalls++ == 0) { pipe.clearHalt(true); continue }
            if (n < 0) broken("status", n)
            if (n == 13) status = state(scratch, 0, t)
            // Restos de una orden anterior: se vacían hasta dar con nuestro estado.
            if (status < 0 && ++spare > SPARE) broken("status", 0)
        }
        if (status == 2) broken("phase", 0)
        note(if (status == 0) "ok" else "refused")
        return status == 0 && got == len
    }

    /** Estado de la orden [t], o -1 si eso no es su respuesta. */
    private fun state(b: ByteArray, at: Int, t: Int): Int {
        val s = ByteBuffer.wrap(b, at, 13).order(ByteOrder.LITTLE_ENDIAN)
        if (s.int != 0x53425355 || s.int != t) return -1
        s.int
        return s.get().toInt() and 0xFF
    }

    /** Pone de nuevo de acuerdo a los dos extremos. Cada intento es más drástico que el anterior. */
    fun recover(attempt: Int) {
        if (attempt < 3) {
            Trace.add("USB recovery $attempt: storage reset")
            pipe.recover()
            Thread.sleep(60)
        } else {
            val ok = pipe.resetPort()
            Trace.add("USB recovery $attempt: port reset ${if (ok) "done" else "not possible"}")
            if (!ok) pipe.recover()
            Thread.sleep(600)
        }
    }

    fun shrink() {
        if (blocks <= 1) return
        blocks /= 4
        if (blocks < 1) blocks = 1
        Trace.add("Reading in smaller blocks: $blocks sectors")
    }

    private companion object {
        /** Por encima de esto hay móviles que no encuentran memoria seguida y la lectura falla al instante. */
        const val CHUNK = 16 * 1024
        const val TIMEOUT = 10_000
        const val SPARE = 1024
        val NAMES = mapOf(0x00 to "TEST UNIT READY", 0x03 to "REQUEST SENSE", 0x12 to "INQUIRY", 0x25 to "READ CAPACITY", 0x28 to "READ")
    }
}
