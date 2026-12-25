package app.alphareimagined

import androidx.compose.runtime.MonotonicFrameClock
import app.alphareimagined.ui.Ring
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** El anillo de calidad: acompaña al dedo, conserva el impulso, frena sin rebotar y hace clic en cada raya. */
class RingTest {
    /** Fotogramas a 120 Hz, sin esperar de verdad. Tras cada uno, [seen]. */
    private class Clock(val seen: () -> Unit) : MonotonicFrameClock {
        var frames = 0
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames++ * 8_333_333L).also { seen() }
    }

    private fun glide(ring: Ring, to: Int, speed: Float): Pair<List<Float>, Int> = runBlocking {
        val path = mutableListOf<Float>()
        val clock = Clock { path += ring.pos }
        withContext(clock) { ring.glide(to, speed) }
        path to clock.frames
    }

    @Test fun suenaUnaVezPorRayaYMasFuerteEnLasMarcas() {
        val ring = Ring(0, 8); val heard = mutableListOf<Boolean>(); val near = mutableListOf<Int>()
        ring.passed = { heard += it }; ring.near = { near += it }
        repeat(200) { ring.drag(.01f) }
        assertEquals(8, heard.size)
        assertEquals(2, heard.count { it })
        assertEquals(listOf(1, 2), near)
    }

    @Test fun deUnTironSuenaUnaSolaVezYComoMarca() {
        val ring = Ring(0, 8); val heard = mutableListOf<Boolean>()
        ring.passed = { heard += it }
        ring.drag(1.6f)
        assertEquals(listOf(true), heard)
    }

    @Test fun conImpulsoLlegaMasLejosYFrenaSinRebotar() {
        val ring = Ring(0, 8)
        ring.drag(1.1f)
        assertEquals(1, ring.landing(0f))
        val to = ring.landing(16f)
        assertTrue("$to", to in 3..4)
        val (path, frames) = glide(ring, to, 16f)
        assertEquals(to.toFloat(), ring.pos, .001f)
        // Nunca se pasa más de un pelo, ni da un salto brusco entre dos fotogramas.
        assertTrue("${path.max()}", path.max() < to + .12f)
        assertTrue("${path.zipWithNext { a, b -> b - a }.max()}", path.zipWithNext { a, b -> b - a }.max() < .16f)
        assertTrue("$frames fotogramas", frames in 30..110)
    }

    @Test fun enElTopeCedeUnPocoYVuelve() {
        val ring = Ring(8, 8); val heard = mutableListOf<Boolean>()
        ring.passed = { heard += it }
        repeat(100) { ring.drag(.05f) }
        assertEquals(8.4f, ring.pos, .001f)
        assertEquals(8, ring.landing(20f))
        glide(ring, 8, 0f)
        assertEquals(8f, ring.pos, .001f)
        assertTrue(heard.isEmpty())
    }
}
