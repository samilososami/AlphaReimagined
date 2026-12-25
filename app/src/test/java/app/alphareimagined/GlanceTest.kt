package app.alphareimagined

import app.alphareimagined.core.*
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Temas, series de fotos casi iguales, parecidas y nitidez, sin modelo de por medio. */
class GlanceTest {
    private fun shot(n: Int, sec: Long, kind: Kind = Kind.JPEG) = Shot(n, "DSC%05d.%s".format(n, if (kind == Kind.RAW) "ARW" else if (kind == Kind.VIDEO) "MP4" else "JPG"), 1000L + n + kind.ordinal, 6000, 4000, 1_780_000_000_000 + sec * 1000, kind)
    /** Huella girada [deg] grados respecto a la de [axis]: su parecido es el coseno. */
    private fun print(axis: Int, deg: Double = 0.0) = Glance.of(FloatArray(768).also { it[axis * 2] = cos(Math.toRadians(deg)).toFloat(); it[axis * 2 + 1] = sin(Math.toRadians(deg)).toFloat() })
    private fun map(vararg p: Pair<Shot, Glance>) = p.associate { it.first.key to it.second }

    @Test fun laHuellaSeGuardaYSeRecupera() {
        val g = Glance(Glance.of(FloatArray(768) { Random(it).nextFloat() - .5f }), Subject.FOOD, 1.5f)
        assertEquals(1f, g.like(Glance(Glance.of(g.bytes()))), .001f)
        assertEquals(1536, g.bytes().size)
        assertEquals(.5f, Glance(print(3)).like(Glance(print(3, 60.0))), .001f)
    }

    @Test fun casiIgualesSoloSiSonSeguidasYSeParecen() {
        val a = shot(1, 0); val b = shot(2, 4); val c = shot(3, 9)       // la misma escena, seguidas
        val far = shot(4, 12)                                            // otra escena justo después
        val late = shot(5, 700)                                          // se parece mucho a la anterior, 11 minutos después
        val tomorrow = shot(6, 90_000)                                   // igual, pero al día siguiente
        val g = map(a to Glance(print(0)), b to Glance(print(0, 12.0)), c to Glance(print(0, 20.0)), far to Glance(print(5)), late to Glance(print(5, 10.0)), tomorrow to Glance(print(5, 10.0)))
        val s = series(listOf(tomorrow, late, far, c, b, a), g)
        assertEquals(listOf(listOf(a, b, c), listOf(far, late)), s.map { r -> r.flatMap { it.shots } })
    }

    @Test fun unaSerieLargaNoSeVaDeLaPrimera() {
        val l = List(12) { shot(it, it * 2L) }
        val s = series(l, l.withIndex().associate { (i, x) -> x.key to Glance(print(0, i * 9.0)) })
        assertTrue("$s", s.size > 1); assertTrue(s.all { r -> r.last().glance.like(r.first().glance) >= .86f })
    }

    @Test fun elRawYSuJpgSonUnaSolaToma() {
        val raw = shot(1, 0, Kind.RAW); val jpg = shot(1, 0); val video = shot(2, 1, Kind.VIDEO)
        val same = Glance(print(0))
        assertTrue(series(listOf(raw, jpg, video), map(raw to same, jpg to same, video to same)).isEmpty())
        val next = shot(3, 2)
        assertEquals(listOf(2, 1), series(listOf(raw, jpg, next), map(raw to same, jpg to same, next to same)).single().map { it.shots.size })
    }

    @Test fun laMasNitidaSoloCuandoSeHanMedidoTodas() {
        val a = shot(1, 0); val b = shot(2, 1); val raw = shot(2, 1, Kind.RAW)
        val g = map(a to Glance(print(0), null, .4f), b to Glance(print(0)), raw to Glance(print(0)))
        assertTrue(folders(listOf(raw, b, a), emptyMap(), Group.ALIKE, glances = g).single().best.isEmpty())
        val done = g + map(b to Glance(print(0), null, .9f), raw to Glance(print(0), null, .9f))
        val f = folders(listOf(raw, b, a), emptyMap(), Group.ALIKE, glances = done).single()
        assertEquals(setOf(b.key, raw.key), f.best); assertEquals(3, f.shots.size)
    }

    @Test fun porTemas() {
        val l = List(5) { shot(it, it * 100L) }
        val g = map(l[0] to Glance(print(0), Subject.FOOD), l[1] to Glance(print(1), Subject.NIGHT), l[2] to Glance(print(1), Subject.NIGHT), l[3] to Glance(print(2)))
        assertEquals(listOf(Subject.NIGHT.name to 2, Subject.FOOD.name to 1, "-" to 1, "?" to 1), folders(l, emptyMap(), Group.SUBJECT, glances = g).map { it.id to it.shots.size })
        assertEquals(listOf(l[0]), select(l, emptyMap(), emptySet(), Query(subjects = setOf(Subject.FOOD)), g))
        assertTrue(Query(subjects = setOf(Subject.FOOD)).narrowed)
    }

    @Test fun parecidasDeMasAMenos() {
        val l = List(4) { shot(it, it * 100L) }
        val g = map(l[0] to Glance(print(0, 30.0)), l[1] to Glance(print(0)), l[2] to Glance(print(0, 8.0)), l[3] to Glance(print(4)))
        assertEquals(listOf(l[1], l[2], l[0]), select(l, emptyMap(), emptySet(), Query(like = l[1].key), g))
        assertEquals("con un filtro que la deja fuera, sigue valiendo de modelo", listOf(l[2], l[0]), select(l, emptyMap(), setOf(l[1].key), Query(like = l[1].key, onlyNew = true), g))
        assertTrue(select(l, emptyMap(), emptySet(), Query(like = "otra"), g).isEmpty())
    }

    @Test fun alDejarLasParecidasSeVuelveADondeSeEstaba() {
        val st = app.alphareimagined.ui.GalleryState(); val q = Query(group = Group.SUBJECT, onlyNew = true)
        st.query = q; st.folder = "FOOD"
        st.findLike("a"); st.findLike("b")
        assertEquals(Query(like = "b"), st.query); assertNull(st.folder)
        st.leaveLike()
        assertEquals(q, st.query); assertEquals("FOOD", st.folder)
    }

    @Test fun elFondoDesenfocadoNoRestaYElGranoNoSuma() {
        val w = 600; val h = 400; val r = Random(4)
        /** Figura con detalle en el centro sobre fondo liso, [soft] veces suavizada. */
        fun photo(soft: Int, grain: Int = 0): ByteArray {
            var a = IntArray(w * h) { i -> val x = i % w; val y = i / w; if (x in 200..400 && y in 100..300) (if ((x / 7 + y / 9) % 2 == 0) 60 else 190) else 128 }
            repeat(soft) { val b = a; a = IntArray(w * h) { i -> val x = i % w; val y = i / w; if (x == 0 || y == 0 || x == w - 1 || y == h - 1) b[i] else (b[i] * 4 + b[i - 1] + b[i + 1] + b[i - w] + b[i + w]) / 8 } }
            return ByteArray(w * h) { (a[it] + if (grain > 0) r.nextInt(-grain, grain + 1) else 0).coerceIn(0, 255).toByte() }
        }
        val sharp = crispness(photo(0), w, h); val soft = crispness(photo(3), w, h); val softer = crispness(photo(9), w, h)
        assertTrue("$sharp $soft $softer", sharp > soft * 1.1f && soft > softer * 1.1f)
        assertTrue("movida con grano", sharp > crispness(photo(6, 14), w, h))
        assertTrue("todas con grano", crispness(photo(0, 14), w, h) > crispness(photo(4, 14), w, h))
        assertFalse(crispness(ByteArray(w * h), w, h).isNaN())
    }
}
