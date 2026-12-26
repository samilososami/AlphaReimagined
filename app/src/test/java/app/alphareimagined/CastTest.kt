package app.alphareimagined

import app.alphareimagined.core.*
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

/** Webcam por cable (descriptores y paquetes), emisión por la red y los mensajes de Bluetooth. */
class CastTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** Como una webcam UVC 1.0 en USB 3: control, vídeo en reposo y dos anchos de banda. */
    private val descriptors = b(18, 1, 0, 3, 0xEF, 2, 1, 9, 0x4C, 5, 1, 2, 0, 1, 1, 2, 3, 1) + b(9, 2, 0, 1, 4, 1, 0, 0xC0, 50) +
        b(9, 4, 0, 0, 1, 14, 1, 0, 0) + b(13, 0x24, 1, 0, 1, 50, 0, 0, 0, 0, 0, 1, 1) + b(9, 4, 1, 0, 0, 14, 2, 0, 0) + b(14, 0x24, 1, 1, 90, 0, 0x81, 0, 2, 0, 0, 0, 1, 0) +
        b(11, 0x24, 6, 1, 1, 1, 1, 0, 0, 0, 0) + b(34, 0x24, 7, 1, 0, 0, 5, 0xD0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x20, 0x1C, 0, 0x15, 0x16, 5, 0, 2, 0x15, 0x16, 5, 0, 0x80, 0x1A, 6, 0) +
        b(9, 4, 1, 1, 1, 14, 2, 0, 0) + b(7, 5, 0x81, 5, 0, 4, 1) + b(6, 0x30, 0, 0, 0, 4) + b(9, 4, 1, 2, 1, 14, 2, 0, 0) + b(7, 5, 0x81, 5, 0, 4, 1) + b(6, 0x30, 3, 0, 0, 0x10)

    @Test fun webcam() {
        val u = Uvc.parse(descriptors)!!
        assertEquals(1, u.face); assertEquals(1280 to 720, u.best!!.width to u.best!!.height); assertEquals(listOf(333333, 400000), u.best!!.intervals); assertEquals(30, Math.round(u.best!!.fps).toInt())
        assertEquals(listOf(1024, 4096), u.pipes.map { it.bytes })
        assertEquals("el justo", 1, u.pipe(1000)!!.alternate); assertEquals(2, u.pipe(3000)!!.alternate); assertEquals("si no cabe, el mayor", 2, u.pipe(9000)!!.alternate)
        assertEquals(26, u.ask(u.best!!, 333333).size)
        assertNull("sin vídeo", Uvc.parse(descriptors.copyOf(27))); for (n in descriptors.indices) Uvc.parse(descriptors.copyOf(n))
    }

    private fun jpeg(n: Int, tables: Boolean = false) = b(0xFF, 0xD8, 0xFF, 0xE0, 0, 4, 1, 2) + (if (tables) b(0xFF, 0xC4, 0, 3, 9) else b()) + b(0xFF, 0xDA, 0, 2) + ByteArray(n) { (it % 251).toByte() } + b(0xFF, 0xD9)

    @Test fun paquetes() {
        val out = ArrayList<ByteArray>()
        val reel = Reel(1000) { out += it }
        val frames = listOf(jpeg(5000, true), jpeg(9000, true), jpeg(400, true), jpeg(7000, true))
        fun send(f: ByteArray, id: Int, lose: Int = -1, end: Boolean = true) = f.toList().chunked(1012).let { l -> l.forEachIndexed { i, c ->
            val head = b(12, 0x80 or id or (if (end && i == l.lastIndex) 2 else 0)) + ByteArray(10)
            if (i != lose) (head + c.toByteArray()).let { reel.packet(it, 0, it.size) }
        } }
        send(frames[0], 0); reel.packet(b(12, 0x81) + ByteArray(10), 0, 12)
        send(frames[1], 1, end = false); send(frames[2], 0); send(frames[3], 1)
        assertEquals(4, out.size); frames.forEachIndexed { i, f -> assertArrayEquals("fotograma $i", f, out[i]) }
        // Si se pierde el principio o el final, ese fotograma no sale, y el siguiente sí.
        send(frames[0], 0, lose = 0); send(frames[1], 1); assertEquals(5, out.size); assertArrayEquals(frames[1], out[4]); assertTrue(reel.dropped > 0)
        val r = java.util.Random(1); repeat(2000) { val p = ByteArray(r.nextInt(900)).also(r::nextBytes); reel.packet(p, 0, p.size) }
    }

    @Test fun tablasQueFaltan() {
        val bare = jpeg(500); val full = Reel.dress(bare, bare.size)
        assertEquals(bare.size + 420, full.size); assertEquals(0xC4, full[3].toInt() and 0xFF)
        val has = jpeg(500, true); assertArrayEquals(has, Reel.dress(has, has.size))
    }

    @Test fun emision() {
        Broadcast("Prueba").use { c ->
            val base = c.address("127.0.0.1")
            fun code(u: String) = (URL(u).openConnection() as HttpURLConnection).responseCode
            assertEquals("sin la clave no se ve", 404, code("http://127.0.0.1:${c.port}/")); assertEquals(404, code("http://127.0.0.1:${c.port}/video"))
            assertEquals(200, code(base)); assertEquals(404, code("$base/shot.jpg"))
            val f = jpeg(20_000); c.offer(f); assertArrayEquals(f, URL("$base/shot.jpg").readBytes())
            val i = URL("$base/video").openStream()
            val feeder = kotlin.concurrent.thread { repeat(30) { c.offer(f); Thread.sleep(20) } }
            val o = ByteArrayOutputStream(); val buf = ByteArray(8192); while (o.size() < 3 * f.size) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n) }
            assertEquals(1, c.watching); assertTrue(String(o.toByteArray(), Charsets.ISO_8859_1).split("--alpha").size > 3); i.close(); feeder.join()
        }
    }

    @Test fun anuncioPorBluetooth() {
        val pair = Advert.parse(b(3, 0, 0x64, 0, 0x45, 0x31, 0x22, 0xEF, 0, 0x21, 0xC0, 0))!!
        assertTrue(pair.pairing); assertTrue(pair.location); assertTrue(pair.awake); assertTrue(pair.wakes)
        val off = Advert.parse(b(3, 0, 0x64, 0, 0x45, 0x31, 0x22, 0xAF, 0, 0x21, 0x80, 0))!!; assertFalse(off.pairing); assertFalse(off.awake)
        assertNull(Advert.parse(b(2, 0, 1, 2, 3, 4, 5))); assertNull(Advert.parse(null)); assertNotNull(Advert.parse(b(3, 0, 0x64, 0, 0x45, 0x31)))
    }

    /** Barcelona, el 25 de diciembre de 2026 a las 13:05:09, hora de invierno. */
    @Test fun ubicacion() {
        val at = Instant.parse("2026-12-25T12:05:09Z")
        val p = Blue.place(41.3874, 2.1686, at, ZoneId.of("Europe/Madrid"), true)
        assertEquals(95, p.size)
        val d = ByteBuffer.wrap(p).order(ByteOrder.BIG_ENDIAN)
        assertEquals(93, d.short.toInt()); assertArrayEquals(b(8, 2, 0xFC, 3, 0, 0, 0x10, 0x10, 0x10), p.copyOfRange(2, 11))
        d.position(11); assertEquals(413874000, d.int); assertEquals(21686000, d.int); assertEquals(2026, d.short.toInt()); assertArrayEquals(b(12, 25, 12, 5, 9), p.copyOfRange(21, 26))
        assertTrue(p.copyOfRange(26, 91).all { it.toInt() == 0 }); d.position(91); assertEquals(60, d.short.toInt()); assertEquals(0, d.short.toInt())
        val summer = Blue.place(-33.45, -70.66, Instant.parse("2026-07-01T00:00:00Z"), ZoneId.of("Europe/Madrid"), true); assertEquals(60, ByteBuffer.wrap(summer, 93, 2).short.toInt()); assertEquals(-334500000, ByteBuffer.wrap(summer, 11, 4).int)
        assertEquals(91, Blue.place(0.0, 0.0, at, ZoneId.of("UTC"), false).size)
    }

    @Test fun respuestas() {
        assertEquals("DIRECT-abE0:ZV-E10", Blue.text(b(0, 0, 0) + "DIRECT-abE0:ZV-E10".toByteArray())); assertEquals("", Blue.text(b(0, 0)))
        for (head in listOf(b(), b(9, 0, 1))) { assertEquals(2, Blue.wifi(head + b(0, 1, 1, 2, 0, 2, 1, 1))); assertEquals(0, Blue.wifi(head + b(0, 1, 1, 0))) }
        assertNull(Blue.wifi(b(1, 2, 3, 4, 5)))
        assertEquals(68, Blue.battery(b(13, 0, 0, 1, 3, 1, 5, 0, 0, 0, 68, 1, 1))); assertNull(Blue.battery(b(1, 2)))
        assertEquals(Blue.PLACE, Blue.short(UUID.fromString("0000dd11-0000-1000-8000-00805f9b34fb"))); assertEquals(Blue.SETUP, Blue.short(UUID.fromString("0000ee01-0000-1000-8000-00805f9b34fb")))
    }
}
