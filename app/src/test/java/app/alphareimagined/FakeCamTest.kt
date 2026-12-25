package app.alphareimagined

import app.alphareimagined.core.*
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import androidx.test.core.app.ApplicationProvider
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Contra tools/fakecam.py. FAKECAM=carpeta, con una cámara por modo: card en el puerto 15740, picked en el 15741, pcremote en el 15742 y plain en el 15743. */
class FakeCamTest {
    private val dir = System.getenv("FAKECAM")
    private var port = 15740
    private fun open(contents: Boolean = true) = PtpSource.open(Link.WIFI, PtpIpTransport("127.0.0.1", port), contents)
    private suspend fun shots(s: CameraSource) = s.list().toList().flatMap { it.shots }

    @Test fun tarjetaEntera() = runBlocking {
        assumeTrue(dir != null)
        val t0 = System.nanoTime()
        var s = open()
        assertEquals("ZV-E10", s.model); assertFalse(s.pickedOnly)
        val shots = shots(s)
        println("abierta y listada en ${(System.nanoTime() - t0) / 1_000_000} ms")
        val files = File(dir!!).listFiles()!!.filter { !it.name.startsWith(".") }
        assertEquals(files.map { it.name }.toSet(), shots.map { it.name }.toSet())
        assertEquals("el día más reciente, primero", shots.maxOf { it.day }, shots.first().day)
        val peek = s.canPeek
        val jpg = shots.first { it.kind == Kind.JPEG }
        assertTrue(s.thumb(jpg)!!.bytes.isJpeg(0)); assertTrue(s.thumb(shots.first { it.kind == Kind.VIDEO })!!.bytes.isJpeg(0))
        if (peek) assertNotNull("objetivo por Wi-Fi", Exif.parse(s.peek(jpg, 0, 48 * 1024)!!)!!.meta.lens)
        else assertNull(s.peek(jpg, 0, 48 * 1024))
        var cuts = 0
        for (shot in shots.take(10)) {
            val want = File(dir, shot.name).readBytes()
            val got = MemorySink()
            try { s.fetch(shot, got) } catch (e: java.io.IOException) {
                cuts++; assertFalse(s.alive.value); s = open()
                val again = MemorySink(); s.fetch(shot, again); assertArrayEquals(want, again.bytes); continue
            }
            assertArrayEquals(shot.name, want, got.bytes)
        }
        println("cortes recuperados: $cuts, por trozos: $peek")
        Thread.sleep(1200); s.ping(); s.leave(); s.close()
        // La cámara queda libre para volver a entrar.
        open().let { assertEquals(shots.size, shots(it).size); it.close() }
    }

    @Test fun soloLoMarcadoYLuegoTodo() = runBlocking {
        assumeTrue(dir != null); port = 15741
        val s = open()
        assertTrue(s.pickedOnly); assertEquals(3, shots(s).size)
        val shot = shots(s).first(); val got = MemorySink(); s.fetch(shot, got); assertArrayEquals(File(dir!!, shot.name).readBytes(), got.bytes)
        assertTrue(s.wholeCard()); assertFalse(s.pickedOnly); assertTrue(shots(s).size > 40)
        s.close()
    }

    /** Una sesión de Sony que no enseña nada, y detrás una corriente que sí. */
    @Test fun sesionCorriente() = runBlocking {
        assumeTrue(dir != null); port = 15743
        assertTrue(runCatching { open() }.exceptionOrNull() is NoStoreError)
        val s = open(contents = false)
        val list = shots(s); assertEquals(File(dir!!).listFiles()!!.count { !it.name.startsWith(".") }, list.size)
        val got = MemorySink(); s.fetch(list.first(), got); assertArrayEquals(File(dir, list.first().name).readBytes(), got.bytes)
        s.leave(); s.close()
    }

    @Test fun pcRemotoSeExplica() {
        assumeTrue(dir != null); port = 15742
        val e = runCatching { open() }.exceptionOrNull()
        assertTrue("$e", e is NoStoreError && e.message == say.noStoreWifi)
        println(Trace.text())
    }
}

/** El camino completo de la app por Wi-Fi, con sus intentos, contra cada comportamiento de la cámara. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class HubWifiTest {
    private val dir = System.getenv("FAKECAM")
    private fun open(port: Int) = runBlocking { Hub(ApplicationProvider.getApplicationContext()).openHost("127.0.0.1", port) }
    private fun count(s: CameraSource) = runBlocking { s.list().toList().sumOf { it.shots.size } }.also { runBlocking { s.leave() }; s.close() }
    private val total get() = File(dir!!).listFiles()!!.count { !it.name.startsWith(".") }

    @Test fun conLaSesionDeSony() { assumeTrue(dir != null); assertEquals(total, count(open(15740))) }
    @Test fun conLaCorrienteCuandoLaDeSonyNoEnsenaNada() { assumeTrue(dir != null); assertEquals(total, count(open(15743))) }
    @Test fun enPcRemotoLoExplica() {
        assumeTrue(dir != null)
        val t0 = System.nanoTime(); val e = runCatching { open(15742) }.exceptionOrNull()
        assertTrue("$e", e is NoStoreError && e.explain() == say.noStoreWifi); assertTrue("no se eterniza", System.nanoTime() - t0 < 25e9)
    }

    /** Por Wi-Fi la cámara entrega menos de lo que se le pide: la vista previa tiene que llegar entera igual. */
    @Test fun lasLecturasACachosSeCompletan() = runBlocking {
        assumeTrue(dir != null)
        val s = open(15744); val shots = s.list().toList().flatMap { it.shots }.filter { it.kind != Kind.VIDEO && it.size > 400_000 }.take(3)
        assertTrue(shots.isNotEmpty())
        for (shot in shots) {
            val want = File(dir!!, shot.name).readBytes()
            assertArrayEquals(shot.name, want.copyOfRange(100_000, 400_000), s.peek(shot, 100_000, 300_000))
        }
        s.leave(); s.close()
    }

    private fun settle(ms: Long, until: () -> Boolean = { false }) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end && !until()) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) } }

    @Test fun desconectarDejaTodoLimpioYNoVuelveSola() {
        assumeTrue(dir != null)
        val hub = Hub(ApplicationProvider.getApplicationContext())
        hub.begin(runBlocking { hub.openHost("127.0.0.1", 15744) })
        settle(15_000) { hub.shots.value.size == total && hub.reading.value == null }
        assertEquals(total, hub.shots.value.size); assertTrue(hub.phase.value is Phase.Online)
        // Aunque estuviera recuperando la conexión por su cuenta.
        hub.heal(Link.WIFI)
        hub.disconnect(); settle(3500)
        assertEquals(Phase.Offline, hub.phase.value); assertNull(hub.source); assertTrue(hub.shots.value.isEmpty()); assertNull(hub.transfers.flow.value)
    }
}
