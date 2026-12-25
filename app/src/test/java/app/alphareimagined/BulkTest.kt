package app.alphareimagined

import app.alphareimagined.core.*
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

private const val STALL = -32
private const val PROTO = -71
private const val OVERFLOW = -75
private const val GONE = -19

/** Qué le pasa a la cámara. */
private class Flaws(
    /** Se atasca del todo, hasta un reinicio, si le piden más sectores de estos de golpe. */
    val most: Int = 65535,
    /** Unidad que falla en cuanto se lee. */
    val broken: Int = -1,
    /** Cada cuántas lecturas falla una por el cable. */
    val glitch: Int = 0,
    /** Solo se recupera reiniciando el puerto. */
    val stubborn: Boolean = false,
    /** Contesta «no» sin mandar datos ni atascar el extremo. */
    val terse: Boolean = false,
    /** Lecturas que aguanta antes de que se desenchufe. */
    val until: Int = Int.MAX_VALUE,
)

/** Extremos bulk al pie de la letra: pedir menos de lo que hay es un error, y un atasco dura hasta que alguien lo quita. */
private class Strict(private val images: List<RandomAccessFile>, private val f: Flaws, override val packetSize: Int = 512) : UsbPipe {
    private var data: ByteArray? = null
    private var csw: ByteArray? = null
    private var inHalt = false
    private var outHalt = false
    private var dead = false
    private var sense = 0
    private var reads = 0
    var resets = 0; private set
    var ports = 0; private set
    var largest = 0; private set
    val asked = HashSet<Int>()
    val touched = HashSet<Int>()

    override fun control(type: Int, request: Int, value: Int, into: ByteArray, len: Int): Int { into[0] = (images.size - 1).toByte(); return 1 }
    override fun resetClass() { resets++; if (!f.stubborn) { dead = false; data = null; csw = null } }
    override fun resetPort(): Boolean { ports++; dead = false; data = null; csw = null; inHalt = false; outHalt = false; return true }
    override fun clearHalt(input: Boolean) { if (dead) return; if (input) inHalt = false else outHalt = false }

    override fun write(bytes: ByteArray, len: Int): Int {
        if (reads >= f.until) return GONE
        if (dead || outHalt) return STALL
        assertNull("orden nueva sin terminar la anterior", csw)
        assertEquals(31, len)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x43425355, b.int)
        val tag = b.int; val want = b.int; val dir = b.get(); val unit = b.get().toInt(); val size = b.get().toInt()
        val c = ByteBuffer.wrap(ByteArray(16).also { b.get(it) })
        val op = c.get(0).toInt() and 0xFF
        assertEquals("dirección", if (want > 0) 0x80.toByte() else 0.toByte(), dir)
        assertEquals("largo de la orden", if (op >= 0x20) 10 else 6, size)
        asked += op
        var status = 0
        when (op) {
            0x00 -> {}
            0x03 -> data = ByteArray(18).also { it[2] = (sense shr 16).toByte(); it[12] = (sense shr 8).toByte(); it[13] = sense.toByte() }
            0x12 -> data = ByteArray(36).also { "Sony    ILCE            1.00".toByteArray().copyInto(it, 8) }
            0x25 -> data = ByteBuffer.allocate(8).putInt((images[unit].length() / 512 - 1).toInt()).putInt(512).array()
            0x28 -> {
                val lba = c.getInt(2).toLong() and 0xFFFFFFFFL; val n = c.getShort(7).toInt() and 0xFFFF
                assertEquals(want, n * 512); reads++; largest = maxOf(largest, n); touched += unit
                if (n > f.most) { dead = true; return len }
                if (f.glitch > 0 && reads % f.glitch == 0) { data = null; dead = true; return len }
                if (unit == f.broken) { sense = 0x031100; status = 1; if (!f.terse) inHalt = true }
                else data = ByteArray(n * 512).also { images[unit].seek(lba * 512); images[unit].readFully(it) }
            }
            else -> fail("la app no debe mandar la orden %02X".format(op))
        }
        csw = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN).putInt(0x53425355).putInt(tag).putInt(want - (data?.size ?: 0)).put(status.toByte()).array()
        return len
    }

    override fun read(into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int {
        if (reads >= f.until) return GONE
        assertTrue("más de 16 KB de golpe", len <= 16384)
        if (dead) return if (f.glitch > 0) PROTO else STALL
        if (inHalt) return STALL
        val d = data ?: csw ?: error("lectura sin nada pendiente")
        val packet = minOf(packetSize, d.size)
        if (len < packet) return OVERFLOW
        assertTrue("se piden los bytes justos: $len de ${d.size}", len <= d.size || (f.terse && data == null))
        val n = minOf(d.size, len)
        d.copyInto(into, off, 0, n)
        if (data != null) data = d.copyOfRange(n, d.size).takeIf { it.isNotEmpty() } else csw = null
        return n
    }

    override fun close() {}
}

class BulkTest {
    private fun image(name: String): RandomAccessFile {
        val f = File.createTempFile("tarjeta", ".img").apply { deleteOnExit() }
        GZIPInputStream(javaClass.getResourceAsStream("/$name")!!).use { i -> f.outputStream().use { i.copyTo(it) } }
        return RandomAccessFile(f, "r")
    }

    private fun allRight(pipe: UsbPipe) = runBlocking {
        val s = DiskSource.open(pipe)
        val shots = s.list().toList().flatMap { it.shots }
        assertEquals(4, shots.size)
        for (shot in shots) {
            val m = MemorySink(); s.fetch(shot, m)
            assertArrayEquals(shot.name, ByteArray(shot.size.toInt()) { (it * 31 + it / 251).toByte() }, m.bytes)
        }
        assertTrue(s.alive.value)
    }

    @Test fun camaraSana() {
        for (packet in listOf(512, 1024)) for (name in listOf("exfat.img.gz", "fat32.img.gz")) {
            val p = Strict(listOf(image(name)), Flaws(), packet)
            allRight(p); assertEquals(0, p.resets); assertEquals("bloques de 64 KB", 128, p.largest)
            assertTrue("se presenta antes de leer", 0x12 in p.asked)
        }
    }

    /** Lo que apunta el registro de la ZV-E10: contesta a lo pequeño y se cierra en banda con lo grande. */
    @Test fun rechazaBloquesGrandes() {
        for (most in listOf(64, 8, 1)) { val p = Strict(listOf(image("exfat.img.gz")), Flaws(most = most)); allRight(p); assertTrue(p.resets > 0) }
    }

    @Test fun fallosSueltos() { for (n in listOf(3, 7)) allRight(Strict(listOf(image("exfat.img.gz")), Flaws(glitch = n))) }

    @Test fun soloSaleReiniciandoElPuerto() { val p = Strict(listOf(image("fat32.img.gz")), Flaws(most = 32, stubborn = true)); allRight(p); assertTrue(p.ports > 0) }

    /** La memoria interna no se toca si ya hay tarjeta, y si es la primera y falla, se sigue con la otra. */
    @Test fun unidadInternaRota() {
        for (terse in listOf(false, true)) {
            allRight(Strict(listOf(image("exfat.img.gz"), image("fat32.img.gz")), Flaws(broken = 1, terse = terse)))
            allRight(Strict(listOf(image("fat32.img.gz"), image("exfat.img.gz")), Flaws(broken = 0, terse = terse)))
        }
        val p = Strict(listOf(image("exfat.img.gz"), image("fat32.img.gz")), Flaws(broken = 1))
        allRight(p); assertEquals(setOf(0), p.touched)
    }

    @Test fun seDesenchufa() {
        val t0 = System.nanoTime()
        val e = runCatching { allRight(Strict(listOf(image("exfat.img.gz")), Flaws(until = 6))) }.exceptionOrNull()
        assertTrue("$e", e is BulkError && e.gone)
        assertTrue("no insiste sin cable", System.nanoTime() - t0 < 3e9)
        assertTrue(Trace.text(), "ENODEV" in Trace.text())
    }
}
