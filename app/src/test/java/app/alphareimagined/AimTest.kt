package app.alphareimagined

import app.alphareimagined.core.Aim
import org.junit.Assert.*
import org.junit.Test

/** Cómo se busca el código: luz, zoom y cuándo se da por visto. */
class AimTest {
    @Test fun siNoVeNadaVaProbandoLuces() {
        val a = Aim(-4f, 2f); val tried = LinkedHashSet<Float>()
        for (t in 0L..4000L step 50) { a.look(t, null, false); tried += a.ev }
        assertEquals(listOf(-1f, -2f, -.3f, -3f), tried.toList()); assertEquals(Aim.State.SEARCH, a.state)
    }

    @Test fun alVerloSeQuedaConEsaLuzYSeAcerca() {
        val a = Aim(-4f, 2f); for (t in 0L..700L step 50) a.look(t, null, false)
        val ev = a.ev
        for (t in 750L..1400L step 50) a.look(t, .12f, false)
        assertEquals(Aim.State.SEEN, a.state); assertEquals(ev, a.ev); assertTrue("${a.zoom}", a.zoom > 3f)
        a.look(1450, .4f, true); assertEquals(Aim.State.READ, a.state)
        a.look(9000, null, false); assertEquals("leído es leído", Aim.State.READ, a.state)
    }

    @Test fun siEsGrandeYNoSeLeeEsLaLuz() {
        val a = Aim(-4f, 2f); a.look(0, .5f, false); val before = a.ev
        for (t in 0L..1500L step 50) a.look(t, .5f, false)
        assertTrue(a.ev < before); assertEquals(1f, a.zoom)
    }

    @Test fun unFotogramaPerdidoNoLoSuelta() {
        val a = Aim(-4f, 2f); a.look(0, .4f, false); a.look(100, null, false); a.look(200, null, false); assertEquals(Aim.State.SEEN, a.state)
        a.look(900, null, false); assertEquals(Aim.State.SEARCH, a.state)
    }

    @Test fun loQueTocaElUsuarioManda() {
        val a = Aim(-4f, 2f); a.hold(1.2f); for (t in 0L..6000L step 50) a.look(t, if (t > 3000) .5f else null, false)
        assertEquals(1.2f, a.ev); a.auto(6100); assertFalse(a.manual); assertEquals(-1f, a.ev)
    }

    @Test fun unMovilSinExposicionNoSeRompe() { val a = Aim(0f, 0f); for (t in 0L..5000L step 50) a.look(t, null, false); assertEquals(0f, a.ev) }
}
