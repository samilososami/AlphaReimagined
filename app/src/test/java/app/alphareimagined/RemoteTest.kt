package app.alphareimagined

import app.alphareimagined.core.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Manejar la cámara: leer sus ajustes (con volcados de cámaras de verdad) y la sesión entera contra tools/fakecam.py. */
class RemoteTest {
    private fun file(n: String) = javaClass.getResourceAsStream("/sony/$n.bin")!!.readBytes()

    @Test fun ajustesDeUnaNueva() {
        val l = Prop.list(file("a6700")); val p = Panel(l)
        assertEquals(352, l.size)
        assertEquals("todos con su código", l.size, l.map { it.code }.toSet().size)
        for (k in listOf(Knob.APERTURE, Knob.SHUTTER, Knob.ISO, Knob.WB, Knob.MODE)) println("$k ${p[k]?.let { Value.text(k, it.now) + " " + Panel.choices(k, it).joinToString(" ") { v -> Value.text(k, v) } }}")
        assertNotNull(p.battery); assertFalse(p.recording)
    }

    @Test fun ajustesDeUnaAntigua() {
        val l = Prop.list(file("a6300")); val p = Panel(l)
        assertEquals(37, l.size)
        assertEquals("f/3.5", Value.text(Knob.APERTURE, p[Knob.APERTURE]!!.now))
        // Dice «de 0 a 65535»: se ofrecen los pasos de siempre, no sesenta mil valores.
        assertTrue(Panel.choices(Knob.APERTURE, p[Knob.APERTURE]!!).size in 20..40)
        assertTrue(350L in Panel.choices(Knob.APERTURE, p[Knob.APERTURE]!!))
    }

    @Test fun ajustesRotos() {
        val b = file("a6700")
        for (n in listOf(0, 7, 8, 13, 500, b.size - 3)) assertTrue(Prop.list(b.copyOf(n)).size <= 352)
        val r = java.util.Random(4); repeat(300) { val c = b.clone(); repeat(20) { c[r.nextInt(c.size)] = r.nextInt().toByte() }; Prop.list(c) }
    }

    @Test fun comoSeLeen() {
        fun t(k: Knob, v: Long) = Value.text(k, v)
        assertEquals("1/250", t(Knob.SHUTTER, 0x000100FA)); assertEquals("30\"", t(Knob.SHUTTER, 0x012C000A)); assertEquals("0.4\"", t(Knob.SHUTTER, 0x0004000A)); assertEquals("Bulb", t(Knob.SHUTTER, 0))
        assertEquals("f/2.8", t(Knob.APERTURE, 280)); assertEquals("f/11", t(Knob.APERTURE, 1100))
        assertEquals("Auto", t(Knob.ISO, 0xFFFFFF)); assertEquals("800", t(Knob.ISO, 800)); assertEquals("+0.7", t(Knob.EV, 700)); assertEquals("−1.3", t(Knob.EV, -1300)); assertEquals("0", t(Knob.EV, 0))
        assertEquals("3 × 0.3 EV", t(Knob.DRIVE, 0x48337)); assertEquals("5 × 2 EV", t(Knob.DRIVE, 0x48521)); assertEquals("Burst Lo", t(Knob.DRIVE, 0x18012)); assertEquals("M", t(Knob.MODE, 1)); assertEquals("Movie M", t(Knob.MODE, 0x00078053))
        assertFalse(Value.named(Knob.AREA, 0x999))
        // Todo lo que se ofrece de la cámara tiene nombre en los dos idiomas.
        for (w in listOf(English, Spanish)) for (k in Knob.entries) assertTrue(w.title(k).isNotBlank())
        for (k in Knob.LISTS + Knob.WB) for (v in 0L..0x8050L) assertEquals("$k $v", English.value(k, v) == null, Spanish.value(k, v) == null)
    }

    @Test fun fotograma() {
        val j = byteArrayOf(-1, -40, -1, -32, 1, 2, 3, 4, -1, -39)
        val b = ByteBuffer.allocate(64 + j.size + 5).order(ByteOrder.LITTLE_ENDIAN).putInt(64).putInt(j.size); b.position(64); b.put(j)
        assertArrayEquals(j, Remote.frame(b.array()))
        val odd = ByteArray(30) + j; assertArrayEquals(j, Remote.frame(odd)); assertNull(Remote.frame(ByteArray(40)))
    }

    /** Por cable la orden lleva su propio paquete de datos, con el mismo código y número. */
    @Test fun datosPorCable() {
        val sent = ArrayList<ByteArray>()
        val pipe = object : UsbPipe {
            override val packetSize = 512
            override fun write(data: ByteArray, len: Int) = len.also { sent += data.copyOf(len) }
            override fun read(into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int { val r = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(12).putShort(3).putShort(0x2001).putInt(9).array(); r.copyInto(into, off); return 12 }
            override fun close() {}
        }
        assertEquals(OK, PtpUsbTransport(pipe).transact(Op.SONY_SET, 9, intArrayOf(0xD21E), NullSink, byteArrayOf(1, 2, 3, 4)).code)
        assertEquals(2, sent.size)
        val d = ByteBuffer.wrap(sent[1]).order(ByteOrder.LITTLE_ENDIAN); assertEquals(16, d.int); assertEquals(2, d.short.toInt()); assertEquals(0x9205, d.short.toInt() and 0xFFFF); assertEquals(9, d.int); assertEquals(0x04030201, d.int)
    }

    @Test fun sesionEntera(): Unit = runBlocking(Dispatchers.Default) {
        assumeTrue(System.getenv("FAKECAM") != null)
        val r = Remote.open(Link.WIFI, PtpIpTransport("127.0.0.1", 15748))
        val got = ArrayList<Pair<Shot, ByteArray>>()
        r.look(true)
        val run = launch { r.run { s -> val m = MemorySink(); Catch(m) { if (it) synchronized(got) { got += s to m.bytes } } } }
        assertEquals("ZV-E10", r.model); assertEquals(68, r.panel.value.battery)
        // Imagen
        assertTrue(withTimeout(5000) { r.live.first() }.isJpeg(0))
        var n = 0; val t = System.nanoTime(); val c = launch { r.live.collect { n++ } }; delay(2000); c.cancel(); println("en directo: ${n * 1e9 / (System.nanoTime() - t)} por segundo")
        assertTrue("fluida: $n", n > 10)
        // Sin que cambie nada en la cámara no se avisa de nada: cada aviso rehace la pantalla entera.
        delay(600); var news = 0; val calm = launch { r.panel.collect { news++ } }; delay(2500); calm.cancel(); assertEquals("solo el que ya había", 1, news)
        // Ajustes
        assertTrue(r.set(Knob.ISO, 1600)); assertEquals(1600, r.panel.value[Knob.ISO]!!.now); assertTrue(r.set(Knob.APERTURE, 400)); assertTrue(r.set(Knob.SHUTTER, 0x103E8)); assertTrue(r.set(Knob.EV, -1000)); assertEquals(-1000, r.panel.value[Knob.EV]!!.now)
        assertFalse("la cámara no lo admite", r.set(Knob.KELVIN, 3200))
        // Tres fotos, y llegan las tres enteras
        repeat(3) { assertTrue(r.shoot()) }
        withTimeout(15_000) { while (synchronized(got) { got.size } < 3) delay(50) }
        assertEquals(listOf("DSC05001.JPG", "DSC05002.JPG", "DSC05003.JPG"), got.map { it.first.name }); for ((s, b) in got) assertEquals(s.size, b.size.toLong())
        // Medio disparo: enfoca, manda sus recuadros y no hace la foto. Del todo, sí.
        val g = app.alphareimagined.ui.Grip(); val held = launch { assertTrue(r.shoot(g::full, g::held)) }
        withTimeout(5000) { r.marks.first { l -> l.any { it.focus == Focus.LOCKED } } }; assertEquals(3, r.marks.value.size); withTimeout(2000) { r.panel.first { it.focus == Focus.LOCKED } }
        delay(500); g.lift(); held.join(); withTimeout(3000) { r.panel.first { it.focus == Focus.NONE } }; assertEquals(3, synchronized(got) { got.size })
        val k = app.alphareimagined.ui.Grip(); val shot = launch { assertTrue(r.shoot(k::full, k::held)) }; delay(600); k.fire(); k.lift(); shot.join()
        withTimeout(8000) { while (synchronized(got) { got.size } < 4) delay(50) }
        // Enfocar donde se toca
        assertTrue(r.aim(.25f, .5f)); assertTrue(r.panel.value[Knob.AREA]!!.now.toInt() in 0x101..0x104)
        // Vídeo
        assertFalse("en foto no graba", r.record(true)); assertTrue(r.set(Knob.MODE, 0x8053)); assertTrue(r.record(true)); assertTrue(r.recording); assertTrue(r.record(false)); assertFalse(r.recording)
        // Zoom
        val z = r.panel.value.zoomScale ?: 1f; r.zoom(true) { delay(1200) }; assertTrue((r.panel.value.zoomScale ?: 1f) > z)
        run.cancelAndJoin(); r.leave(); r.close()
    }

    /** Todo botón que se pulsa se suelta, aunque se corte a mitad. */
    @Test fun nadaSeQuedaPulsado(): Unit = runBlocking(Dispatchers.Default) {
        assumeTrue(System.getenv("FAKECAM") != null)
        val r = Remote.open(Link.WIFI, PtpIpTransport("127.0.0.1", 15749))
        val run = launch { r.run { Catch(NullSink) {} } }
        delay(3100)
        val j = launch { r.shoot { awaitCancellation() } }; delay(900); j.cancelAndJoin()
        val z = launch { r.zoom(true) { awaitCancellation() } }; delay(400); z.cancelAndJoin()
        delay(1500); assertEquals(Focus.NONE, r.panel.value.focus)
        val before = r.panel.value.zoomScale; delay(1500); assertEquals(before, r.panel.value.zoomScale)
        run.cancelAndJoin(); r.leave(); r.close()
    }
}
