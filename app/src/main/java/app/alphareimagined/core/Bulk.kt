package app.alphareimagined.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Hasta dónde aguanta una cámara: sectores por orden y si ya se sabe que más no puede. */
data class Reach(val sectors: Int = 0, val top: Boolean = false)

/** El cable ha fallado a mitad de una orden. [gone] si ya no hay nada al otro lado. */
class BulkError(val code: Int, message: String) : Told(message) {
    val gone get() = unplugged(code)
    val late get() = code == -110
}

/**
 * Almacenamiento masivo USB, «Bulk-Only Transport»: orden de 31 bytes, datos y estado de 13.
 * Las cámaras se atascan si no se sigue al pie de la letra, sobre todo al recuperarse de un fallo.
 */
class Bulk(private val pipe: UsbPipe, known: Reach = Reach(), private val learn: (Reach) -> Unit = {}) {
    /**
     * Sectores por orden. Empieza en 64 KB, lo que pide Windows, y baja si a la cámara se le atraganta. Si va bien, crece
     * hasta donde se deje: cuantas menos órdenes, menos tiempo muerto entre una y otra.
     */
    var blocks = minOf(known.sectors, pipe.gulp / 512).coerceAtLeast(START); private set
    private var most = if (known.top) blocks else pipe.gulp / 512
    /** Lo más largo que ha salido bien. Por encima, se espera poco: si se queda muda, se nota enseguida. */
    private var proven = blocks
    private var fine = 0
    private var tag = 1
    private val packet = pipe.packetSize
    private val csw = ByteArray(13)
    private val recent = ArrayDeque<String>()

    /** Cuántas unidades enseña la cámara. */
    fun units(): Int {
        val b = ByteArray(1)
        val n = pipe.control(0xA1, 0xFE, 0, b, 1)
        // Quien solo tiene una puede no saber contestar.
        return if (n == 1) (b[0].toInt() and 0x0F) + 1 else 1
    }

    /** Otra lectura larga sin tropiezos. A las pocas, se prueba con el doble. */
    fun smooth(n: Int) {
        if (n > proven) { proven = n; learn(Reach(n)); Trace.add("Reading in blocks of ${n / 2} KB") }
        if (n < blocks || blocks * 2 > most || ++fine < 12) return
        // Se apunta antes de probar: si la cámara se cuelga del todo, la próxima vez ni se intenta.
        learn(Reach(proven, top = true))
        blocks *= 2; fine = 0
    }

    /** true si la orden ha ido bien y han llegado todos los datos. Con [send], los datos van hacia la cámara. */
    fun run(unit: Int, cdb: ByteArray, into: ByteArray? = null, off: Int = 0, len: Int = 0, send: Boolean = false): Boolean {
        val t = tag++
        val start = System.nanoTime()
        var got = 0
        fun note(end: String) {
            val what = NAMES[cdb[0].toInt() and 0xFF] ?: "%02X".format(cdb[0])
            val where = if (cdb[0].toInt() == 0x28) " ${ByteBuffer.wrap(cdb).getInt(2).toLong() and 0xFFFFFFFFL}+${ByteBuffer.wrap(cdb).getShort(7).toInt() and 0xFFFF}" else ""
            if (recent.size == 8) recent.removeFirst()
            recent += "LUN $unit $what$where: $end, $got/$len bytes, ${(System.nanoTime() - start) / 100_000 / 10.0} ms"
        }
        val patience = if (len > proven * 512) 2500 else TIMEOUT
        fun broken(stage: String, code: Int): Nothing {
            note("$stage ${errno(code)}")
            Trace.add("USB transfer failed. Last commands:\n" + recent.joinToString("\n") { "    $it" })
            recent.clear()
            throw BulkError(code, say.cableLost)
        }
        val cbw = ByteBuffer.allocate(31).order(ByteOrder.LITTLE_ENDIAN).putInt(0x43425355).putInt(t).putInt(len)
            .put(if (len > 0 && !send) 0x80.toByte() else 0).put(unit.toByte()).put(cdb.size.toByte()).put(cdb)
        val w = pipe.write(cbw.array(), 31)
        if (w != 31) broken("command", w)

        var status = -1
        while (send && got < len) {
            val part = into!!.copyOfRange(off + got, off + got + minOf(CHUNK, len - got))
            val n = pipe.write(part, part.size)
            if (n == -EPIPE) { pipe.clearHalt(false); break }
            if (n != part.size) broken("data", n)
            got += n
        }
        while (!send && got < len) {
            // Se piden los bytes justos, como cualquier ordenador: hay quien, si se le pide de más, espera a llenarlo.
            val n = pipe.read(into!!, off + got, minOf(pipe.gulp, len - got), patience)
            if (n == -EPIPE) { pipe.clearHalt(true); break }
            if (n < 0) broken("data", n)
            // Y hay quien se salta los datos y pasa directamente al estado.
            if (n == 13) { status = state(into, off + got, t); if (status >= 0) break }
            got += n
            if (n == 0 || n % packet != 0) break
        }
        var stalls = 0
        var spare = 0
        while (status < 0) {
            val n = pipe.read(csw, 0, 13, patience)
            if (n == -EPIPE && stalls++ == 0) { pipe.clearHalt(true); continue }
            // Si aquí llega más de la cuenta, quedaban datos por leer: los dos extremos se han descolocado.
            if (n < 0) broken("status", n)
            if (n == 13) status = state(csw, 0, t)
            // El estado de una orden anterior que se quedó sin recoger: el nuestro viene detrás.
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
        fine = 0
        if (blocks > START) {
            most = if (blocks > proven) proven else maxOf(START, blocks / 2)
            Trace.add("Reads of ${blocks / 2} KB fail on this camera: back to ${most / 2} KB")
            blocks = most; proven = most
            learn(Reach(most, top = true))
            return
        }
        most = minOf(most, blocks)
        if (blocks <= 1) return
        blocks /= 4
        if (blocks < 1) blocks = 1
        Trace.add("Reading in smaller blocks: $blocks sectors")
    }

    private companion object {
        const val START = 128
        const val CHUNK = 16 * 1024
        const val TIMEOUT = 10_000
        const val SPARE = 8
        val NAMES = mapOf(0x00 to "TEST UNIT READY", 0x03 to "REQUEST SENSE", 0x12 to "INQUIRY", 0x25 to "READ CAPACITY", 0x28 to "READ", 0x2A to "WRITE", 0x35 to "SYNCHRONIZE CACHE")
    }
}
