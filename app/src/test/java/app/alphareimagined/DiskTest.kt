package app.alphareimagined

import app.alphareimagined.core.*
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Lector de tarjetas al otro lado del cable, con las manías de los de verdad. */
class FakeReader(
    private val images: List<RandomAccessFile?>, override val packetSize: Int = 512, private val shortStall: Boolean = true, private val writable: Boolean = false,
    /** Lo máximo que aguanta de una vez, en sectores: por encima, la cámara se queda muda. */
    private val limit: Int = 128, override val gulp: Int = 16 * 1024,
    /** Se tira del cable al llegar a esta escritura. */
    var unplugAt: Int = Int.MAX_VALUE, var locked: Boolean = false,
) : UsbPipe {
    var writes = 0; private set
    var biggest = 0; private set
    var stuck = 0; private set
    private var pending: Triple<RandomAccessFile, Long, Int>? = null
    private val sent = java.io.ByteArrayOutputStream()
    private var tagNow = 0
    private var dead = false
    private var mute = false

    private val out = ArrayDeque<ByteArray>()
    private var halted = false
    private val attention = BooleanArray(images.size) { true }
    private var sense = 0
    var commands = 0; private set

    override fun control(type: Int, request: Int, value: Int, into: ByteArray, len: Int): Int {
        if (type == 0xA1 && request == 0xFE) { into[0] = (images.size - 1).toByte(); return 1 }
        return -1
    }

    private fun answer(status: Int, left: Int) { out += ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN).putInt(0x53425355).putInt(tagNow).putInt(left).put(status.toByte()).array() }

    override fun resetClass() { mute = false; out.clear(); pending = null }

    override fun write(data: ByteArray, len: Int): Int {
        if (dead) return -19
        pending?.let { (img, at, want) ->
            sent.write(data, 0, len)
            if (sent.size() == want) { img.seek(at); img.write(sent.toByteArray()); sent.reset(); pending = null; answer(0, 0) }
            return len
        }
        // Orden rechazada: no quiere los datos que venían detrás.
        if (halted && len != 31) return -32
        assertEquals(31, len); commands++
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x43425355, b.int)
        val tag = b.int; val want = b.int; tagNow = tag; b.get(); val lun = b.get().toInt(); b.get()
        val cdb = ByteBuffer.wrap(ByteArray(16).also { b.get(it) })
        val img = images[lun]
        var status = 0
        val op = cdb.get(0).toInt() and 0xFF
        val reply: ByteArray? = when {
            op == 0x12 -> ByteArray(36)
            op == 0x03 -> ByteArray(18).also { it[2] = (sense shr 16).toByte(); it[12] = (sense shr 8).toByte(); it[13] = sense.toByte() }
            attention[lun] -> { attention[lun] = false; sense = 0x062800; status = 1; null }
            img == null -> { sense = 0x023A00; status = 1; null }
            op == 0x00 -> null
            op == 0x25 -> ByteBuffer.allocate(8).putInt((img.length() / 512 - 1).toInt()).putInt(512).array()
            op == 0x2A && writable -> {
                if (++writes >= unplugAt) { dead = true; return -19 }
                if (locked) { sense = 0x072700; status = 1; null } else {
                    val n = cdb.getShort(7).toInt() and 0xFFFF; assertEquals(want, n * 512); assertTrue("de poco en poco", n <= 8)
                    pending = Triple(img, (cdb.getInt(2).toLong() and 0xFFFFFFFFL) * 512, want); return len
                }
            }
            op == 0x35 && writable -> null
            op == 0x28 -> {
                val lba = cdb.getInt(2).toLong() and 0xFFFFFFFFL; val n = cdb.getShort(7).toInt() and 0xFFFF
                if (n > limit) { mute = true; stuck++; return len }
                biggest = maxOf(biggest, n)
                assertEquals(want, n * 512)
                ByteArray(n * 512).also { img.seek(lba * 512); img.readFully(it) }
            }
            else -> fail("la app no debe mandar la orden %02X: solo se lee".format(op)).let { null }
        }
        if (reply != null) out += reply else if (want > 0 && shortStall) halted = true
        out += ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN).putInt(0x53425355).putInt(tag).putInt(if (reply == null) want else 0).put(status.toByte()).array()
        return len
    }

    override fun read(into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int {
        if (dead) return -19
        if (mute) return -110
        if (halted) return -32
        val t = out.removeFirst()
        val n = minOf(t.size, len)
        t.copyInto(into, off, 0, n)
        if (n < t.size) out.addFirst(t.copyOfRange(n, t.size))
        return n
    }

    override fun clearHalt(input: Boolean) { if (input) halted = false }
    override fun close() {}
}

class DiskTest {
    private fun image(name: String): RandomAccessFile {
        val f = File.createTempFile("tarjeta", ".img").apply { deleteOnExit() }
        GZIPInputStream(javaClass.getResourceAsStream("/$name")!!).use { i -> f.outputStream().use { i.copyTo(it) } }
        return RandomAccessFile(f, "r")
    }

    private fun small(name: String) = runBlocking {
        // La segunda ranura está vacía, como la memoria interna de algunas cámaras.
        val s = DiskSource.open(FakeReader(listOf(null, image(name))))
        val shots = s.list().toList().flatMap { it.shots }.associateBy { it.name }
        val sizes = mapOf("DSC00001.JPG" to 5000, "DSC00002.ARW" to 70001, "C0001.MP4" to 150000, "un nombre bastante más largo que ocho.JPG" to 4096)
        assertEquals(sizes, shots.mapValues { it.value.size.toInt() })
        assertEquals(Kind.VIDEO, shots.getValue("C0001.MP4").kind)
        for ((n, size) in sizes) {
            val m = MemorySink(); s.fetch(shots.getValue(n), m)
            assertArrayEquals(n, ByteArray(size) { (it * 31 + it / 251).toByte() }, m.bytes)
        }
        val v = shots.getValue("C0001.MP4")
        assertArrayEquals(ByteArray(9000) { ((it + 4090) * 31 + (it + 4090) / 251).toByte() }, s.peek(v, 4090, 9000))
        assertNull(s.peek(v, 149_999, 10))
        s
    }

    @Test fun exfat() { small("exfat.img.gz") }
    @Test fun fat32() { small("fat32.img.gz") }

    @Test fun sinTarjeta() {
        assertTrue(runCatching { DiskSource.open(FakeReader(listOf(null))) }.exceptionOrNull()!!.message == say.noCard)
    }

    /** Tarjeta completa creada con un controlador exFAT ajeno: CARDIMG=imagen TRUTH=lista de md5. */
    @Test fun tarjetaEntera() = runBlocking {
        val img = System.getenv("CARDIMG"); assumeTrue(img != null)
        val pipe = FakeReader(listOf(RandomAccessFile(img!!, "r")), packetSize = 1024)
        val t0 = System.nanoTime()
        val s = DiskSource.open(pipe)
        val shots = s.list().toList().flatMap { it.shots }
        println("listado de ${shots.size} en ${(System.nanoTime() - t0) / 1_000_000} ms, ${pipe.commands} órdenes, modelo ${s.model}")
        assertEquals("ZV-E10", s.model)
        val truth = File(System.getenv("TRUTH")!!).readLines().associate { l -> l.split(" ").let { it[3].substringAfterLast('/') to it } }
        assertEquals(truth.keys, shots.map { it.name }.toSet() - "C0099.MP4")
        for (shot in shots) {
            val row = truth[shot.name]
            val md = MessageDigest.getInstance("MD5"); var n = 0L; var bad = -1L
            s.fetch(shot, object : Sink {
                override fun write(buf: ByteArray, off: Int, len: Int) {
                    if (row != null) md.update(buf, off, len)
                    else { val at = n - n % (1 shl 20); if (bad < 0 && n == at && ByteBuffer.wrap(buf, off, 4).order(ByteOrder.LITTLE_ENDIAN).int != (n shr 20).toInt()) bad = n }
                    n += len
                }
            })
            assertEquals(shot.name, shot.size, n)
            if (row == null) { assertTrue("clip de más de 4 GB", n > 4L shl 30); assertEquals(-1L, bad) }
            else {
                assertEquals(shot.name, row[0], md.digest().joinToString("") { "%02x".format(it) })
                if (!shot.name.startsWith("C0001")) assertEquals("fecha de ${shot.name}", row[2].toLong(), shot.takenAt / 1000, )
            }
        }
        // Metadatos, miniatura y vista previa grande sin leer la foto entera.
        for (ext in listOf("JPG", "ARW")) {
            val shot = shots.first { it.name.endsWith(ext) }
            val before = pipe.commands
            val r = Exif.parse(s.peek(shot, 0, 128 * 1024)!!)!!
            assertNotNull(ext, r.meta.lens); assertNotNull(r.meta.iso)
            val p = s.peek(shot, r.preview!!.offset, r.preview!!.size)!!
            assertTrue(ext, p.isJpeg(0) && p[p.size - 1] == 0xD9.toByte())
            assertTrue(s.thumb(shot)!!.bytes.isJpeg(0)); assertTrue(pipe.commands - before < 40)
        }
        assertTrue("carátula del vídeo", s.thumb(shots.first { it.name.startsWith("C41") })!!.bytes.isJpeg(0))
    }
    private fun assertEquals(m: String, a: Long, b: Long) = assertTrue("$m: $a / $b", kotlin.math.abs(a - b) <= 2)
}

class MatchTest {
    @Test fun mismoArchivoPorDosCaminos() {
        val wifi = Shot(1, "DSC00012.JPG", 9_000_000, 0, 0, 1_800_000_000_000, Kind.JPEG)
        val k = Known(listOf(wifi.key to "a", wifi.copy(takenAt = wifi.takenAt + 86_400_000).key to "b"))
        assertEquals("la fecha de escritura va unos segundos por detrás", "a", k.find(wifi.copy(takenAt = wifi.takenAt + 7_000)))
        assertEquals("b", k.find(wifi.copy(takenAt = wifi.takenAt + 86_402_000)))
        assertNull("contador reiniciado otro día", k.find(wifi.copy(takenAt = wifi.takenAt + 3_900_000)))
        assertEquals("leída por Android, con la zona horaria aplicada", "a", k.find(wifi.copy(takenAt = wifi.takenAt + 2 * 3_600_000 - 1000)))
        assertNull("otro tamaño, otra foto", k.find(wifi.copy(size = 9_000_001)))
        assertEquals("las antiguas no dicen el tamaño", "a", k.find(wifi.copy(size = 0)))
    }
}
