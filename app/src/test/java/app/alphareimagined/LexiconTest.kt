package app.alphareimagined

import app.alphareimagined.core.*
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

/** Buscar por palabras, con las huellas de 283 fotos de COCO hechas a partir de miniaturas como las de la cámara, y lo aprendido al corregir. */
class LexiconTest {
    private val lex = Lexicon(File("src/main/assets/vision/words.bin").inputStream())
    private val tags = HashMap<String, Set<String>>()
    private val prints: Map<String, Glance> = DataInputStream(GZIPInputStream(javaClass.getResourceAsStream("/prints.bin.gz")!!)).use { d ->
        fun le(n: Int) = ByteBuffer.wrap(ByteArray(n).also(d::readFully)).order(ByteOrder.LITTLE_ENDIAN)
        val h = le(8); val n = h.int; val dim = h.int
        (0 until n).associate { i -> val t = String(ByteArray(le(2).short.toInt()).also(d::readFully)); tags["f$i"] = t.split(',').filter { it.isNotEmpty() }.toSet(); "f$i" to Glance(ShortArray(dim).also { le(dim * 2).asShortBuffer().get(it) }) }
    }
    @After fun ingles() = speak(Tongue.ENGLISH)

    @Test fun encuentra() {
        var top = 0; var asked = 0; var right = 0; var out = 0; var had = 0; var got = 0
        for (w in listOf("dog", "cat", "pizza", "train", "airplane", "toilet", "zebra", "giraffe", "elephant", "bus", "boat", "horse", "laptop", "clock", "bench", "bird", "umbrella", "cake", "bear")) {
            val r = lex.search(w, prints).entries.sortedByDescending { it.value }.map { w in tags.getValue(it.key) }
            top += r.take(5).count { it }; asked += minOf(5, r.size); right += r.count { it }; out += r.size; val all = tags.values.count { w in it }; had += all; got += r.count { it }
            println("$w: salen ${r.size}, bien ${r.count { it }}, había $all")
        }
        println("primeras cinco: $top de $asked; en total bien $right de $out; encontradas $got de $had")
        assertTrue(top >= asked * .85); assertTrue(right >= out * .65); assertTrue(got >= had * .6)
    }

    @Test fun enLosDosIdiomasYEscritoComoSea() {
        for ((a, b) in listOf("dog" to "perro", "dogs" to "Perros", "zebra" to "cebras", "train" to "TREN", "airplane" to "avión", "airplane" to "avion", "night" to "noche", "full moon" to "luna llena", "black and white" to "blanco y negro", "cars" to "coches", "forests" to "bosques"))
            assertEquals("$a = $b", lex.read(a).map { it.forms }, lex.read(b).map { it.forms })
        assertEquals(2, lex.read("un perro en la playa").size); assertEquals(2, lex.read("dog on the beach").size)
        assertTrue(lex.read("xyzzy").isEmpty()); assertTrue(lex.search("xyzzy", prints).isEmpty()); assertTrue(lex.read("").isEmpty()); assertTrue(lex.search("dog", emptyMap()).isEmpty())
        speak(Tongue.SPANISH); assertEquals("perro", lex.suggest("perr").first().title); assertEquals("playa", lex.suggest("play").first().title)
        // Cada palabra se encuentra a sí misma en los dos idiomas.
        for (w in lex.words) for (f in w.forms) assertTrue("$f", lex.read(f).isNotEmpty())
    }

    @Test fun dosCosasALaVez() {
        for ((a, b) in listOf("person" to "horse", "person" to "umbrella", "dog" to "person")) {
            val r = lex.search("$a $b", prints).entries.sortedByDescending { it.value }.map { tags.getValue(it.key) }; val had = tags.values.count { a in it && b in it }
            println("$a + $b: salen ${r.size}, bien ${r.count { a in it && b in it }}, había $had")
            assertTrue(r.isNotEmpty()); assertTrue(r.take(5).count { b in it || a in it } >= minOf(5, r.size) - 1)
        }
    }

    @Test fun loQueMasHay() { val c = lex.common(prints); println(c.joinToString { "${it.first.title} ${it.second}" }); assertTrue(c.size >= 8); assertTrue(c.zipWithNext().all { (a, b) -> a.second >= b.second }) }

    @Test fun aprende() {
        val l = prints.values.toList(); val a = l[0]
        val near = l.drop(1).maxBy { it.like(a) }; val far = l.minBy { it.like(a) }
        assertEquals(Subject.FOOD, taught(a, listOf(Glance(a.print, Subject.FOOD)))); assertNull(taught(far, listOf(Glance(a.print, Subject.FOOD)))); assertNull(taught(a, emptyList()))
        if (near.like(a) >= .78f) assertEquals(Subject.FOOD, taught(near, listOf(Glance(a.print, Subject.FOOD))))
        // Manda la corrección que más se parece.
        assertEquals(Subject.CITY, taught(a, listOf(Glance(near.print, Subject.FOOD), Glance(a.print, Subject.CITY))))
    }

    @Test fun ordenadaPorLoQueEncaja() {
        val shots = prints.keys.mapIndexed { i, _ -> Shot(i, "f$i", 1, 0, 0, i * 1000L, Kind.JPEG) }; val g = shots.associate { it.key to prints.getValue(it.name) }
        val hits = lex.search("dog", g); val r = select(shots, emptyMap(), emptySet(), Query(text = "dog"), g, hits)
        assertEquals(hits.size, r.size); assertTrue(r.zipWithNext().all { (a, b) -> hits.getValue(a.key) >= hits.getValue(b.key) })
        assertTrue(select(shots, emptyMap(), emptySet(), Query(), g).size == shots.size)
    }
}

class FindsTest {
    @Test fun distinguirLasDeLaCamara() {
        assertTrue(Finds.isCamera("SONY", "ZV-E10")); assertTrue(Finds.isCamera("SONY ", "ILCE-7M4")); assertFalse("un móvil Sony", Finds.isCamera("Sony", "XQ-DQ54")); assertFalse(Finds.isCamera("samsung", "SM-S918U1")); assertFalse(Finds.isCamera(null, null)); assertFalse(Finds.isCamera("SONY", "FXperia"))
        assertEquals("DSC01234.JPG", Finds.clean("DSC01234 (1).JPG")); assertEquals("DSC01234.JPG", Finds.clean("DSC01234(12).JPG")); assertEquals("DSC01234.ARW", Finds.clean("DSC01234.ARW")); assertEquals("foto", Finds.clean("foto"))
        assertTrue(Finds.worthLooking("DSC01234.JPG", "Pictures/viaje", false)); assertTrue(Finds.worthLooking("playa.jpg", "Download", false)); assertTrue(Finds.worthLooking("x.ARW", "WhatsApp", false))
        for (n in listOf("20261224_153012.jpg", "IMG-20261224-WA0001.jpg", "Screenshot_20261224.jpg", "PXL_2026.jpg", "logo.png")) assertFalse(n, Finds.worthLooking(n, "DCIM/Camera", false))
        assertTrue(Finds.isClip(byteArrayOf(0, 0, 0, 28) + "ftypXAVC".toByteArray() + ByteArray(30), "C0001.MP4")); assertFalse(Finds.isClip(byteArrayOf(0, 0, 0, 28) + "ftypisom".toByteArray() + ByteArray(30), "C0001.MP4"))
    }
}
