package app.alphareimagined

import app.alphareimagined.core.*
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Contra tools/fakecam.py arrancado con --drop 3 y FAKECAM=carpeta. */
class FakeCamTest {
    @Test fun wifiDePuntaAPunta() = runBlocking {
        val dir = System.getenv("FAKECAM"); assumeTrue(dir != null)
        fun open() = PtpSource.open(Link.WIFI, PtpIpTransport("127.0.0.1"))
        var s = open()
        assertEquals("ZV-E10", s.model); assertFalse(s.canPeek)
        val batches = s.list().toList()
        val shots = batches.flatMap { it.shots }
        val files = File(dir!!).listFiles()!!.filter { !it.name.startsWith(".") }
        assertEquals(files.map { it.name }.toSet(), shots.map { it.name }.toSet())
        assertTrue("sale por tandas", batches.size > 3)
        assertTrue(s.thumb(shots.first { it.kind == Kind.JPEG })!!.isJpeg(0))
        assertTrue("sin la miniatura de Sony, la estándar", s.thumb(shots.first { it.kind == Kind.VIDEO })!!.isJpeg(0))
        var cuts = 0
        for (shot in shots.take(8)) {
            val got = MemorySink()
            try { s.fetch(shot, got) } catch (e: java.io.IOException) {
                cuts++
                assertFalse(s.alive.value)
                s = open(); val again = MemorySink(); s.fetch(shot, again); assertArrayEquals(File(dir, shot.name).readBytes(), again.bytes); continue
            }
            assertArrayEquals(shot.name, File(dir, shot.name).readBytes(), got.bytes)
        }
        assertEquals("un corte, recuperado", 1, cuts)
        Thread.sleep(1200); s.ping(); s.close()
    }
}
