package app.alphareimagined

import app.alphareimagined.core.*
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Borrar de la tarjeta, comprobado por los verificadores de Linux: CARDS=carpeta con exfat.img y fat32.img, hechas por
 * tools/cards.sh con el controlador del sistema. Cada prueba trabaja sobre una copia.
 */
class EraseTest {
    private val dir = System.getenv("CARDS")?.let(::File)
    private fun copy(kind: String): File { assumeTrue(dir != null); return File.createTempFile("tarjeta", ".img").apply { deleteOnExit(); ProcessBuilder("cp", "--sparse=always", "$dir/$kind.img", path).start().waitFor() } }
    private fun fsck(kind: String, f: File): Pair<Int, String> = ProcessBuilder(if (kind == "exfat") listOf("fsck.exfat", "-n", f.path) else listOf("fsck.vfat", "-n", f.path)).redirectErrorStream(true).start().let { p -> val o = p.inputStream.bufferedReader().readText(); p.waitFor() to o }
    private fun healthy(kind: String, f: File) { val (code, text) = fsck(kind, f); assertEquals(text, 0, code) }
    private fun shots(s: DiskSource) = runBlocking { s.list().toList().flatMap { it.shots } }
    private fun md5(s: DiskSource, x: Shot) = runBlocking { val m = MessageDigest.getInstance("MD5"); s.fetch(x, object : Sink { override fun write(buf: ByteArray, off: Int, len: Int) = m.update(buf, off, len) }); m.digest().joinToString("") { "%02x".format(it) } }

    private fun erase(kind: String) {
        val f = copy(kind); healthy(kind, f)
        val pipe = FakeReader(listOf(RandomAccessFile(f, "rw")), writable = true)
        val s = DiskSource.open(pipe)
        assertTrue(s.canDelete)
        val all = shots(s); val sums = all.associate { it.name to md5(s, it) }
        assertEquals("sin borrar no se escribe nada", 0, pipe.writes)
        // Una de cada tres, más todos los vídeos menos uno: carpetas y tamaños salteados.
        val clips = all.filter { it.kind == Kind.VIDEO }
        val out = all.filterIndexed { i, x -> i % 3 == 0 && x.kind != Kind.VIDEO } + clips.drop(1)
        val steps = ArrayList<Int>()
        val gone = runBlocking { s.delete(out) { steps += it } }
        assertEquals(out.map { it.key }.toSet(), gone); assertEquals(out.size, steps.last())
        println("$kind: ${out.size} de ${all.size} con ${pipe.writes} escrituras")
        healthy(kind, f)
        // Lo demás sigue entero, visto desde cero.
        val again = DiskSource.open(FakeReader(listOf(RandomAccessFile(f, "r"))))
        val left = shots(again)
        assertEquals((all - out.toSet()).map { it.name }.toSet(), left.map { it.name }.toSet())
        for (x in left) assertEquals(x.name, sums[x.name], md5(again, x))
        // Y con lo borrado, la tarjeta recupera su sitio: un vídeo grande que antes no cabía, ahora cabe.
        assertTrue(fsck(kind, f).second, out.isNotEmpty())
        // Borrar lo que ya no está no hace nada.
        val w = pipe.writes; assertTrue(runBlocking { s.delete(out) }.isEmpty()); assertEquals(w, pipe.writes)
        // Y hasta dejarla vacía.
        assertEquals(left.size, runBlocking { s.delete(shots(s)) }.size); healthy(kind, f); assertTrue(shots(DiskSource.open(FakeReader(listOf(RandomAccessFile(f, "r"))))).isEmpty())
    }
    @Test fun exfat() = erase("exfat")
    @Test fun fat32() = erase("fat32")

    /** Se tira del cable en cada una de las escrituras posibles: nunca se estropea lo que no se estaba borrando. */
    private fun unplug(kind: String) {
        val f0 = copy(kind)
        val whole = DiskSource.open(FakeReader(listOf(RandomAccessFile(f0, "r")))); val names = shots(whole); val sums = names.associate { it.name to md5(whole, it) }
        val out = names.filterIndexed { i, _ -> i % 4 == 1 }
        var cut = 1
        while (true) {
            val f = copy(kind)
            val pipe = FakeReader(listOf(RandomAccessFile(f, "rw")), writable = true, unplugAt = cut)
            val s = DiskSource.open(pipe); val mine = shots(s).filter { x -> out.any { it.name == x.name } }
            val ok = runCatching { runBlocking { s.delete(mine) } }.isSuccess
            val again = DiskSource.open(FakeReader(listOf(RandomAccessFile(f, "r")))); val left = shots(again)
            for (x in names - out.toSet()) { val y = left.first { it.name == x.name }; if (cut % 3 == 1 && x.size < 400_000) assertEquals("${x.name} tras cortar en $cut", sums[x.name], md5(again, y)) }
            for (x in left) assertEquals(names.first { it.name == x.name }.size, x.size)
            if (ok) break
            // Al principio, todas; después, una de cada varias.
            cut += 1 + cut / 7
        }
        println("$kind: cortes hasta la escritura $cut, ninguno toca lo demás"); assertTrue(cut > 3)
    }
    @Test fun cableFueraExfat() = unplug("exfat")
    @Test fun cableFueraFat32() = unplug("fat32")

    @Test fun protegida() {
        val f = copy("exfat"); val before = f.readBytes()
        val s = DiskSource.open(FakeReader(listOf(RandomAccessFile(f, "rw")), writable = true, locked = true))
        assertEquals(say.cardLocked, runCatching { runBlocking { s.delete(shots(s).take(2)) } }.exceptionOrNull()!!.message)
        assertArrayEquals(before, f.readBytes())
    }

    /** Si la cámara aguanta órdenes largas se usan, y si no, se vuelve a lo de siempre sin perder un byte. */
    @Test fun ordenesLargas() {
        val f = copy("exfat")
        val calm = DiskSource.open(FakeReader(listOf(RandomAccessFile(f, "r")))); val sums = shots(calm).associate { it.name to md5(calm, it) }
        for ((limit, reach) in listOf(65535 to 2048, 300 to 256, 128 to 128)) {
            val pipe = FakeReader(listOf(RandomAccessFile(f, "r")), limit = limit, gulp = 1 shl 20)
            val notes = ArrayList<Reach>()
            val s = DiskSource.open(pipe, learn = { notes += it })
            repeat(3) { for (x in shots(s)) assertEquals("$limit ${x.name}", sums[x.name], md5(s, x)) }
            assertEquals("aguanta $limit", reach, pipe.biggest)
            // La próxima vez se empieza por lo que aguanta, sin volver a tropezar.
            assertEquals(Reach(reach, limit < 2048), notes.last())
            val next = FakeReader(listOf(RandomAccessFile(f, "r")), limit = limit, gulp = 1 shl 20); val late = ArrayList<Reach>()
            val t = DiskSource.open(next, notes.last()) { late += it }; for (x in shots(t)) assertEquals(sums[x.name], md5(t, x))
            assertEquals(reach, next.biggest); assertTrue("$late", late.isEmpty() && next.stuck == 0); assertTrue("a la primera, un tropiezo como mucho", pipe.stuck <= 1)
            println("aguanta $limit: ${pipe.commands} órdenes")
        }
    }

    /** Leer y escribir a la vez: llega todo, en orden, y un disco lleno se nota. */
    @Test fun bomba() {
        val src = ByteArray(9_300_000).also { java.util.Random(3).nextBytes(it) }
        val out = java.io.ByteArrayOutputStream()
        Pump(object : Sink { override fun write(buf: ByteArray, off: Int, len: Int) { Thread.sleep(1); out.write(buf, off, len) } }).use { p -> var i = 0; while (i < src.size) { val n = minOf(70_001, src.size - i); p.write(src, i, n); i += n }; p.finish() }
        assertArrayEquals(src, out.toByteArray())
        val full = Pump(object : Sink { override fun write(buf: ByteArray, off: Int, len: Int) = throw java.io.IOException("lleno") })
        assertEquals("lleno", runCatching { repeat(40) { full.write(src, 0, 1_000_000) }; full.finish() }.exceptionOrNull()!!.message); full.close()
        Pump(NullSink).use { it.finish() }
    }
}
