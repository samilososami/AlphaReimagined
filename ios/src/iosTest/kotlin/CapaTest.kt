import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import app.alphareimagined.core.Zip
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.*
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlin.test.*

/** La capa que imita a Java y a Android tiene que contestar lo mismo que ellos. Lo esperado sale de ejecutar Java de verdad. */
class CapaTest {
    private val v = doubleArrayOf(0.0, 0.5, 1.005, 2.5, 0.125, 0.375, 1.45, 99.95, 1234.5678, -0.04, -2.345, 1e-5, 123456789.55)
    @Test fun numeros() {
        assertEquals("0|1|1|3|0|0|1|100|1235|-0|-2|0|123456790|0.0|0.5|1.0|2.5|0.1|0.4|1.5|100.0|1234.6|-0.0|-2.3|0.0|123456789.6|0.00|0.50|1.01|2.50|0.13|0.38|1.45|99.95|1234.57|-0.04|-2.35|0.00|123456789.55|+0.0|+0.5|+1.0|+2.5|+0.1|+0.4|+1.5|+100.0|+1234.6|-0.0|-2.3|+0.0|+123456789.6|  0.00|  0.50|  1.01|  2.50|  0.13|  0.38|  1.45| 99.95|1234.57| -0.04| -2.35|  0.00|123456789.55|0.0|0.5|1.0|2.5|0.1|0.4|1.5|100.0|1,234.6|-0.0|-2.3|0.0|123,456,789.6|", buildString { for (f in listOf("%.0f", "%.1f", "%.2f", "%+.1f", "%6.2f", "%,.1f")) for (x in v) append(String.format(Locale.US, f, x)).append('|') })
        assertEquals("0,0|0,5|1,0|2,5|0,1|0,4|1,5|100,0|1234,6|-0,0|-2,3|0,0|123456789,6|", buildString { for (x in v) append(String.format(Locale("es"), "%.1f", x)).append('|') })
        assertEquals("07|   42|42   |-0042|1,234,567|ff|FE|ffffffff|9210|a|b   |   c|%", "%02d|%5d|%-5d|%05d|%,d|%x|%02X|%08x|%04X|%s|%-4s|%4s|%%".format(7, 42, 42, -42, 1234567, 255, (-2).toByte(), -1, 0x9210, "a", "b", "c"))
    }
    @Test fun fechas() {
        var d = LocalDate.of(1999, 12, 31)
        assertEquals("2001-01-31 3 11353 31|2002-03-04 1 11750 63|2003-04-05 6 12147 95|2004-05-06 4 12544 127|2005-06-07 2 12941 158|2006-07-09 7 13338 190|2007-08-10 5 13735 222|2008-09-10 3 14132 254|2009-10-12 1 14529 285|2010-11-13 6 14926 317|2011-12-15 4 15323 349|2013-01-15 2 15720 15|2014-02-16 7 16117 47|2015-03-20 5 16514 79|", buildString { for (i in 0 until 14) { d = d.plusDays(397); append(d).append(' ').append(d.dayOfWeek.value).append(' ').append(d.toEpochDay()).append(' ').append(d.dayOfYear).append('|') } })
        assertEquals("2024-02-29 2023-02-28 2025-02-28 9 -364", "${LocalDate.of(2024, 1, 31).plusMonths(1)} ${LocalDate.of(2023, 3, 31).minusMonths(1)} ${LocalDate.of(2024, 2, 29).plusYears(1)} ${ChronoUnit.WEEKS.between(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 3, 5))} ${ChronoUnit.DAYS.between(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 1, 1))}")
        val m = ZoneId.of("Europe/Madrid")
        assertEquals("2026-03-29T01:59:59 1774745999000|2026-03-29T03:00 1774746000000|2026-10-25T02:59:59 1792889999000|2026-10-25T02:00 1792886400000|1970-01-01T01:00 0|", buildString { for (t in longArrayOf(1774745999000, 1774746000000, 1792889999000, 1792890000000, 0)) { val l = LocalDateTime.ofInstant(Instant.ofEpochMilli(t), m); append(l).append(' ').append(l.atZone(m).toInstant().toEpochMilli()).append('|') } })
        val x = LocalDateTime.of(2026, 3, 9, 8, 5, 7, 123_000_000)
        assertEquals("08:05|08:05|20260309_080507|20260309_080507|03-09 08:05:07.123|03-09 08:05:07.123|9 March|9 marzo|Monday 9 March|lunes 9 marzo|Mar|mar|March 2026|marzo 2026|Mon|lun|", buildString { for (p in listOf("HH:mm", "yyyyMMdd_HHmmss", "MM-dd HH:mm:ss.SSS", "d MMMM", "EEEE d MMMM", "MMM", "LLLL yyyy", "EEE")) for (l in listOf(Locale.ENGLISH, Locale("es"))) append(DateTimeFormatter.ofPattern(p, l).format(x)).append('|') })
        assertEquals(LocalDateTime.of(2026, 12, 24, 10, 12, 30), LocalDateTime.parse("20261224T101230", DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")))
    }
    @Test fun bytes() {
        val b = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putInt(0x01020304).putShort(-2).put(9)
        assertEquals(listOf<Byte>(4, 3, 2, 1, -2, -1, 9), b.array().take(7)); b.flip(); assertEquals(7, b.remaining()); assertEquals(0x01020304, b.int); assertEquals(-2, b.short.toInt())
        assertEquals(0x04030201, ByteBuffer.wrap(b.array()).getInt(0)); val f = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder()); f.asFloatBuffer().put(1.5f).put(-2f); assertEquals(-2f, f.getFloat(4))
    }
    private fun dir() = File(platform.Foundation.NSTemporaryDirectory() + "capa" + System.nanoTime()).apply { mkdirs() }
    @Test fun archivos() {
        val d = dir(); val f = File(d, "a.txt"); f.writeText("hola\nñ"); assertEquals(7, f.length()); assertEquals(listOf("hola", "ñ"), f.readLines()); f.setLastModified(1_700_000_000_000); assertEquals(1_700_000_000_000, f.lastModified())
        RandomAccessFile(f, "rw").use { r -> r.seek(2); r.write(byteArrayOf(65)); r.setLength(4) }; assertEquals("hoAa", f.readText()); assertTrue(f.renameTo(File(d, "b.txt"))); assertEquals(listOf("b.txt"), d.list()!!.toList()); assertTrue(d.deleteRecursively()); assertFalse(d.exists()); assertTrue(File(platform.Foundation.NSTemporaryDirectory()).usableSpace > 0)
    }
    @Test fun zip() {
        val d = dir(); val f = File(d, "x.zip"); val big = ByteArray(700_000) { (it * it / 977).toByte() }; val rnd = kotlin.random.Random(3).nextBytes(90_000)
        val z = Zip.open(f); z.add("2026-01-02/uno.ARW", 1_767_312_000_000, true, ByteArrayInputStream(big), "nota"); z.add("dos.JPG", 1_767_312_000_000, false, ByteArrayInputStream(rnd)); z.seal(); z.close()
        val y = Zip.open(f); assertEquals(2, y.entries.size); for (e in y.entries) assertTrue(y.sound(e), e.name); assertContentEquals(big, y.open(y["2026-01-02/uno.ARW"]!!).use { it.readBytes() }); assertContentEquals(rnd, y.open(y["dos.JPG"]!!).use { it.readBytes() })
        y.remove(listOf("dos.JPG")); val t = y.tidy(); assertEquals(listOf("2026-01-02/uno.ARW"), t.entries.map { it.name }); assertTrue(t.sound(t.entries.first())); t.close(); java.util.zip.ZipFile(f).use { q -> assertContentEquals(big, q.getInputStream(q.entries().first()).readBytes()) }; d.deleteRecursively()
    }
    @Test fun huellas() {
        fun hex(k: String) = java.security.MessageDigest.getInstance(k).digest("abc".toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals("900150983cd24fb0d6963f7d28e17f72", hex("MD5")); assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", hex("SHA-1")); assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex("SHA-256"))
        assertEquals(0x352441C2L, java.util.zip.CRC32().apply { update("abc".toByteArray()) }.value)
    }
    @Test fun hilos() {
        val k = Any(); var n = 0; List(8) { thread { repeat(20_000) { synchronized(k) { synchronized(k) { n++ } } } } }.forEach { it.join() }; assertEquals(160_000, n)
        val l = ReentrantLock(); val c = l.newCondition(); var go = false; var seen = false; val w = thread { l.withLock { while (!go) c.await(1, TimeUnit.SECONDS); seen = true } }; Thread.sleep(30); l.withLock { go = true; c.signalAll() }; w.join(); assertTrue(seen)
        val q = PriorityBlockingQueue<Int>(); listOf(5, 1, 4).forEach(q::put); assertEquals(listOf(1, 4, 5), List(3) { q.take() }); var cut = false; val t = thread { try { q.take() } catch (_: InterruptedException) { cut = true } }; Thread.sleep(30); t.interrupt(); t.join(); assertTrue(cut)
        val s = Semaphore(0); assertFalse(s.tryAcquire(20, TimeUnit.MILLISECONDS)); s.release(); assertTrue(s.tryAcquire(20, TimeUnit.MILLISECONDS)); val a = ArrayBlockingQueue<Int>(2); val p = thread { for (i in 0 until 500) a.put(i) }; assertEquals((0 until 500).toList(), List(500) { a.take() }); p.join()
    }
    @Test fun red() {
        val s = java.net.ServerSocket(0); thread { s.accept().use { c -> val b = ByteArray(5); java.io.DataInputStream(c.getInputStream()).readFully(b); c.getOutputStream().write(b.reversedArray()) } }
        java.net.Socket("127.0.0.1", s.localPort).use { c -> c.soTimeout = 2000; c.getOutputStream().write("hola!".toByteArray()); assertEquals("!aloh", c.getInputStream().readBytes().decodeToString()) }; s.close()
        val mute = java.net.ServerSocket(0); java.net.Socket("127.0.0.1", mute.localPort).use { c -> c.soTimeout = 80; assertFailsWith<java.net.SocketTimeoutException> { c.getInputStream().read() } }; mute.close()
        assertFailsWith<java.io.IOException> { java.net.Socket().connect(java.net.InetSocketAddress("127.0.0.1", 9), 500) }
    }
    @Test fun xmlyjson() {
        val e = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse("<?xml version=\"1.0\"?><s:a xmlns:s=\"x\"><b k='1&amp;2'>t&lt;<![CDATA[<u>]]></b><b/></s:a>".byteInputStream()).documentElement
        val l = e.getElementsByTagNameNS("*", "b"); assertEquals(2, l.length); val b = l.item(0) as org.w3c.dom.Element; assertEquals("1&2", b.getAttribute("k")); assertEquals("t<<u>", b.textContent)
        val j = org.json.JSONObject("{\"a\":[1,2.5,null,[3]],\"b\":\"\\u00f1\\n\"}"); assertEquals(2.5, j.getJSONArray("a").getDouble(1)); assertNull(j.getJSONArray("a").optJSONArray(2)); assertEquals("ñ\n", j.getString("b"))
    }
    private fun near(c: Int, r: Int, g: Int, bl: Int) = assertTrue(kotlin.math.abs((c shr 16 and 255) - r) < 12 && kotlin.math.abs((c shr 8 and 255) - g) < 12 && kotlin.math.abs((c and 255) - bl) < 12, "%08X".format(c))
    @Test fun imagenes() {
        val a = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888); val px = IntArray(64 * 48) { i -> if (i % 64 < 32) 0xFFFF0000.toInt() else 0xFF0000FF.toInt() }; a.setPixels(px, 0, 64, 0, 0, 64, 48)
        assertEquals(0xFFFF0000.toInt(), a.getPixel(3, 3)); a.setPixel(0, 0, 0x80FFFFFF.toInt()); assertEquals(0x80FFFFFF.toInt(), a.getPixel(0, 0)); a.setPixel(0, 0, px[0])
        val o = ByteArrayOutputStream(); assertTrue(a.compress(Bitmap.CompressFormat.JPEG, 95, o)); val b = BitmapFactory.decodeByteArray(o.toByteArray(), 0, o.size())!!; assertEquals(64 to 48, b.width to b.height)
        near(b.getPixel(5, 20), 255, 0, 0); near(b.getPixel(60, 20), 0, 0, 255)
        val h = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(o.toByteArray(), 0, o.size(), h); assertEquals(64 to 48, h.outWidth to h.outHeight)
        assertEquals(32, BitmapFactory.decodeByteArray(o.toByteArray(), 0, o.size(), BitmapFactory.Options().apply { inSampleSize = 2 })!!.width)
        val t = Bitmap.createBitmap(a, 0, 0, 64, 48, Matrix().apply { postRotate(90f) }, true); assertEquals(48 to 64, t.width to t.height); near(t.getPixel(20, 5), 255, 0, 0); near(t.getPixel(20, 60), 0, 0, 255)
        val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f), 0, floatArrayOf(1f, 2f, 20f, 4f, 18f, 25f, 3f, 19f), 0, 4) }; val p = floatArrayOf(0f, 0f, 10f, 10f); m.mapPoints(p); for ((x, y) in p.zip(floatArrayOf(1f, 2f, 18f, 25f).toList())) assertEquals(y, x, .01f)
        // Un JPG cortado tiene que notarse: la última fila queda vacía.
        val cut = o.toByteArray().copyOf(o.size() - 40); BitmapFactory.decodeByteArray(cut, 0, cut.size)?.let { assertEquals(0, it.getPixel(10, 47)) }
    }
    @Test fun base() {
        val d = object : android.database.sqlite.SQLiteOpenHelper(android.content.Context(), "prueba${System.nanoTime()}.db", null, 2) { override fun onCreate(db: android.database.sqlite.SQLiteDatabase) { db.execSQL("CREATE TABLE t(k TEXT PRIMARY KEY, n INTEGER, b BLOB)") }; override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, from: Int, to: Int) {} }
        val w = d.writableDatabase; for (i in 0..2) w.insertWithOnConflict("t", null, android.content.ContentValues().apply { put("k", "a${i % 2}"); put("n", i); put("b", byteArrayOf(i.toByte())) }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        w.rawQuery("SELECT k, n, b FROM t WHERE n>? ORDER BY k", arrayOf("0")).use { c -> assertEquals(2, c.count); c.moveToNext(); assertEquals("a0", c.getString(0)); assertEquals(2, c.getInt(1)); assertContentEquals(byteArrayOf(2), c.getBlob(2)) }; assertEquals(1, w.delete("t", "k=?", arrayOf("a1")))
    }
}
