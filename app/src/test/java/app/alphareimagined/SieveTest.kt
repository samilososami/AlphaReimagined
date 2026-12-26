package app.alphareimagined

import app.alphareimagined.core.*
import org.junit.Assert.*
import org.junit.Test

/** Qué se queda y qué sobra, sin tocar ningún archivo. */
class SieveTest {
    private val at = 1_798_000_000_000
    private fun held(name: String, size: Long = 9_000_000L + name.hashCode() % 1000, sec: Int = 0, sub: String = "", fav: Boolean = false, edited: Boolean = false) = Held("u/$sub/$name/$size", Shot(0, name, size, 0, 0, at + sec * 1000L, kindOf(0, name)), sub, starred = fav, edited = edited)
    /** Huella con un ángulo: cuanto más cerca, más se parecen. */
    private fun print(deg: Double) = Glance(Glance.of(FloatArray(768).also { it[0] = Math.cos(Math.toRadians(deg)).toFloat(); it[1] = Math.sin(Math.toRadians(deg)).toFloat() }))

    @Test fun conCualQuedarse() {
        fun keep(vararg h: Held) = twins(h.toList()).let { assertEquals(h.size - 1, it.spare.size); assertFalse(it.keep in it.spare); it.keep.shot.name + "@" + it.keep.sub }
        assertEquals("DSC00001.JPG@", keep(held("DSC00001 (1).JPG"), held("DSC00001.JPG")))
        assertEquals("DSC00001 (1).JPG@Menorca", keep(held("DSC00001.JPG"), held("DSC00001 (1).JPG", sub = "Menorca")))
        assertEquals("DSC00001 (2).JPG@", keep(held("DSC00001.JPG", sub = "Menorca"), held("DSC00001 (2).JPG", fav = true)))
    }

    @Test fun series() {
        val l = listOf(held("DSC00001.JPG", 100), held("DSC00001.ARW", 900), held("DSC00002.JPG", 101, 2), held("DSC00003.JPG", 102, 4, fav = true), held("DSC00003-edit.JPG", 103, 4, edited = true),
            held("DSC00009.JPG", 104, 8), held("DSC00020.JPG", 105, 4000), held("DSC00020 (1).JPG", 40, 4000), held("C0001.MP4", 1, 5), held("DSC00030.ARW", 910, 9000), held("DSC00031.ARW", 911, 9003))
        val p = l.associate { h -> h.uri to print(when (h.shot.name.take(8)) { "DSC00009" -> 60.0; "DSC00020" -> 90.0; "DSC00030", "DSC00031" -> 120.0; else -> h.shot.takenAt % 7 / 10.0 }) }
        val s = sieve(l, p)
        assertEquals(listOf(listOf("DSC00001.JPG+DSC00001.ARW", "DSC00002.JPG", "DSC00003.JPG"), listOf("DSC00020.JPG", "DSC00020 (1).JPG"), listOf("DSC00030.ARW", "DSC00031.ARW")), s.map { r -> r.map { c -> c.files.joinToString("+") { it.shot.name } } })
        // Con la nitidez medida: la mejor y la favorita. La versión pequeña de una foto nunca gana a la grande.
        val a = strip(s[0].zip(listOf(3f, 9f, 1f)) { c, f -> c.with(f) })!!; assertEquals(setOf(l[2].uri, l[3].uri), a.keep)
        val b = strip(s[1].zip(listOf(null, 50f)) { c, f -> c.with(f) })!!; assertEquals(setOf(l[6].uri), b.keep)
        // Sin poder medir ninguna no se decide nada; si falta alguna, gana entre las demás.
        assertNull(strip(s[2])); assertEquals(setOf(l[10].uri), strip(listOf(s[2][0], s[2][1].with(1f)))!!.keep)
        assertTrue(sieve(l, emptyMap()).isEmpty())
    }

    @Test fun rawConSuJpg() {
        fun shot(name: String, sec: Int) = Shot(name.hashCode() + sec, name, 1000, 0, 0, at + sec * 1000L, kindOf(0, name))
        val l = listOf(shot("DSC00001.ARW", 0), shot("DSC00001.JPG", 2), shot("DSC00002.ARW", 5), shot("DSC00003.JPG", 8), shot("DSC00004.ARW", 9), shot("DSC00004.HIF", 9), shot("C0001.MP4", 9),
            // Tras dar la vuelta al contador, el mismo nombre es otra foto.
            shot("DSC00005.ARW", 0), shot("DSC00005.JPG", 86_400), shot("DSC00006.ARW", 0), shot("DSC00006.JPG", 90_000), shot("DSC00006.JPG", 1), shot("DSC00006.ARW", 90_001))
        val p = rawWithJpeg(l)
        assertEquals(setOf(0, 9, 12).map { l[it] }.toSet(), p.keys); assertEquals(l[1], p[l[0]]); assertEquals(l[11], p[l[9]]); assertEquals(l[10], p[l[12]])
        assertTrue(p.keys.none { it.kind == Kind.JPEG })
    }
}
