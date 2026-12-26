package app.alphareimagined

import app.alphareimagined.core.Kind
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Zip
import app.alphareimagined.data.Attic
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.Random
import org.junit.Assert.*
import org.junit.Test

/** El .zip de las apartadas: que lo abra cualquiera, que se le pueda ir añadiendo y que un apagón no lo rompa. */
class ZipTest {
    private val r = Random(5)
    private fun data(n: Int, dull: Boolean = false) = ByteArray(n).also { if (dull) for (i in it.indices) it[i] = (i / 97 % 7).toByte() else r.nextBytes(it) }
    private fun file() = File.createTempFile("desvan", ".zip").apply { delete(); deleteOnExit() }
    private fun Zip.put(name: String, b: ByteArray, deflate: Boolean = false) = add(name, 1_798_000_000_000, deflate, ByteArrayInputStream(b))
    private fun run(vararg c: String): Pair<Int, String> { val p = ProcessBuilder(*c).redirectErrorStream(true).start(); val t = p.inputStream.bufferedReader().readText(); return p.waitFor() to t }

    /** Lo abre Python, que es estricto, y sale lo mismo que entró. */
    private fun check(f: File, all: Map<String, ByteArray>) {
        val (code, text) = run("python3", "-I", "-c", "import zipfile,zlib,sys\nz=zipfile.ZipFile(sys.argv[1]); assert z.testzip() is None\nfor i in z.infolist(): print(i.filename,i.file_size,zlib.crc32(z.read(i)),sep='|')", f.path)
        assertEquals(text, 0, code)
        val seen = text.trim().lines().filter { it.isNotEmpty() }.associate { it.split('|').let { p -> p[0] to (p[1].toLong() to p[2].toLong()) } }
        assertEquals(all.mapValues { (_, b) -> b.size.toLong() to java.util.zip.CRC32().apply { update(b) }.value }, seen)
        Zip.open(f).use { z -> for ((n, b) in all) { assertTrue(z.sound(z[n]!!)); assertArrayEquals(b, z.open(z[n]!!).use { it.readBytes() }) } }
    }

    @Test fun seVaAnadiendo() {
        val f = file(); val all = LinkedHashMap<String, ByteArray>()
        for (day in 1..4) Zip.open(f).use { z ->
            assertEquals(all.keys.toList(), z.entries.map { it.name })
            for (k in 0..5) { val n = "2026-12-2$day/DSC0$day$k.JPG"; val b = data(20_000 + r.nextInt(90_000), k == 3); all[n] = b; z.put(n, b, k % 2 == 1) }
            all["2026-12-2$day/ñandú.ARW"] = ByteArray(0).also { z.put("2026-12-2$day/ñandú.ARW", it) }
            z.seal()
        }
        check(f, all)
        assertTrue(Zip.open(f).use { z -> z.entries.any { it.deflated && it.packed < it.size / 5 } })
        // También con las herramientas de siempre.
        val (code, text) = run("unzip", "-tq", f.path); assertEquals(text, 0, code)
    }

    /** Con más de 4 GB o de 65.535 archivos hacen falta los campos largos. Aquí se fuerzan con archivos pequeños. */
    @Test fun gigante() {
        val f = file(); val all = LinkedHashMap<String, ByteArray>()
        repeat(3) { t -> Zip.open(f, large = 5000).use { z -> for (k in 0..3) { val b = data(1500 + k * 3000); all["$t/$k"] = b; z.put("$t/$k", b, k == 2) }; z.seal() } }
        check(f, all)
        val g = file(); Zip.open(g).use { z -> for (i in 0 until 66_000) z.put("$i", ByteArray(0)); z.seal() }
        Zip.open(g).use { assertEquals(66_000, it.entries.size) }; val (code, text) = run("python3", "-I", "-c", "import zipfile,sys;print(len(zipfile.ZipFile(sys.argv[1]).namelist()))", g.path); assertEquals(0, code); assertEquals("66000", text.trim())
    }

    /** Se corta en cualquier punto: siempre queda lo que había antes, entero. */
    @Test fun apagones() {
        val f = file(); val before = mapOf("a" to data(5000), "b" to data(7000, true))
        Zip.open(f).use { z -> for ((n, b) in before) z.put(n, b, n == "b"); z.seal() }
        val good = f.readBytes()
        Zip.open(f).use { z -> z.put("c", data(9000)); z.put("d", data(3000, true), true); z.seal() }
        val whole = f.readBytes()
        for (cut in (good.size..whole.size step 37).toList() + (whole.size - 60..whole.size)) {
            f.writeBytes(whole.copyOf(cut))
            Zip.open(f).use { z -> assertEquals("cortado en $cut", if (cut == whole.size) 4 else 2, z.entries.size); for ((n, b) in before) assertArrayEquals(b, z.open(z[n]!!).readBytes()) }
            // Y se puede seguir usando.
            if (cut % 5 == 0) { Zip.open(f).use { z -> z.put("e$cut", ByteArray(9)); z.seal() }; Zip.open(f).use { assertNotNull(it["e$cut"]); assertNotNull(it["a"]) } }
        }
        // Añadir sin sellar es como no añadir.
        f.writeBytes(good); Zip.open(f).use { it.put("x", data(4000)) }; Zip.open(f).use { assertEquals(setOf("a", "b"), it.entries.map { e -> e.name }.toSet()) }
        Zip.open(f).use { z -> z.put("x", data(4000)); z.undo(); assertNull(z["x"]); assertEquals(good.size.toLong(), z.length); z.put("y", data(10)); z.seal() }; Zip.open(f).use { assertNotNull(it["y"]) }
        try { File(f.path + "2").apply { writeBytes(data(3000)); deleteOnExit() }.let { Zip.open(it) }; fail() } catch (_: IOException) {}
    }

    @Test fun quitarYRecuperarSitio() {
        val f = file(); val all = (1..8).associate { "f$it" to data(50_000) }
        var z = Zip.open(f); for ((n, b) in all) z.put(n, b); z.seal()
        z.remove(listOf("f2", "f5", "f7")); assertEquals(5, z.entries.size); assertTrue(z.waste > 140_000)
        val long = z.length; z = z.tidy(); assertTrue(z.length < long - 140_000); assertTrue("${z.waste}", z.waste < 1000); z.close()
        check(f, all - setOf("f2", "f5", "f7")); assertFalse(File(f.path + ".nuevo").exists())
    }

    /** Si la app se cerró a medias, la foto no entra dos veces; pero una copia peor no ocupa el sitio de la buena. */
    @Test fun desvan() {
        val dir = kotlin.io.path.createTempDirectory("desvan").toFile(); val a = Attic(dir)
        val s = Shot(0, "DSC00001.JPG", 9000, 0, 0, 1_798_000_000_000, Kind.JPEG); val whole = data(9000); val small = data(2000)
        fun put(b: ByteArray, key: String = s.key) = a.add(s, key, b.size.toLong(), ByteArrayInputStream(b)).also { a.seal() }
        val one = put(small); assertEquals(one, put(small)); assertEquals(1, a.items.value.size); assertTrue(a.items.value[0].reduced)
        val two = put(whole); assertNotEquals(one, two); assertTrue(two.endsWith("DSC00001 (2).JPG")); assertEquals(two, put(small)); assertArrayEquals(whole, a.read(two).readBytes())
        a.add(s, "dsc00001.jpg|9000|5", 9000, ByteArrayInputStream(whole)); a.undo(); assertEquals(2, a.items.value.size)
        val b = Attic(dir).apply { load() }; assertEquals(a.items.value.map { it.name to it.shot }, b.items.value.map { it.name to it.shot }); assertEquals(s.key, b.items.value[0].shot.key)
        val (code, text) = run("unzip", "-lv", b.file.path); assertEquals(text, 0, code); assertFalse(text, "|" in text)
        b.remove(listOf(one)); assertEquals(listOf(two), b.items.value.map { it.name }); check(b.file, mapOf(two to whole)); b.remove(listOf(two)); assertFalse(b.file.exists()); assertEquals(0L, b.length)
    }

    @Test fun algoEstropeadoSeNota() {
        val f = file(); Zip.open(f).use { z -> z.put("a", data(5000)); z.seal() }
        RandomAccessFile(f, "rw").use { it.seek(900); it.write(77); it.write(78) }
        Zip.open(f).use { assertFalse(it.sound(it["a"]!!)) }
    }
}
