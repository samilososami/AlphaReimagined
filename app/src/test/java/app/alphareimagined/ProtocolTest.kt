package app.alphareimagined

import app.alphareimagined.core.*
import app.alphareimagined.link.CamCode
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

private fun le(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
private fun str(s: String) = le(1 + (s.length + 1) * 2).put((s.length + 1).toByte()).put((s + "\u0000").toByteArray(Charsets.UTF_16LE)).array()
private fun ints(vararg v: Int) = le(4 + v.size * 4).putInt(v.size).apply { v.forEach { putInt(it) } }.array()
private fun shorts(vararg v: Int) = le(4 + v.size * 2).putInt(v.size).apply { v.forEach { putShort(it.toShort()) } }.array()

/** Cámara al otro lado del cable: entrega paquetes de 512 con sus paquetes cortos y vacíos. */
private class FakeUsb(val files: Map<Int, ByteArray>, val hugeHeader: Boolean = false, val splitHeader: Boolean = false, val partial: Boolean = true) : UsbPipe {
    override val packetSize = 512
    private val transfers = ArrayDeque<ByteArray>()
    override fun write(data: ByteArray, len: Int): Int {
        val b = ByteBuffer.wrap(data, 0, len).order(ByteOrder.LITTLE_ENDIAN)
        b.int; b.short; val op = b.short.toInt() and 0xFFFF; val tid = b.int
        val p = IntArray(b.remaining() / 4) { b.int }
        var code = OK
        val payload: ByteArray? = when (op) {
            Op.DEVICE_INFO -> le(8).array() + str("ext") + le(2).array() + shorts(0x1001, 0x1007, 0x1008, 0x1009, 0x100A, *(if (partial) intArrayOf(0x101B) else intArrayOf()), 0x9803) +
                shorts() + shorts() + shorts() + shorts() + str("Sony") + str("ILCE-6400") + str("1") + str("9")
            Op.STORAGE_IDS -> ints(0x10001, 0x20000)
            Op.OBJECT_HANDLES -> if (p[2] == 0) ints(1, *files.keys.toIntArray()) else ints()
            Op.OBJECT_INFO -> if (p[0] == 1) info(0x3001, "DCIM", 0) else info(0x3801, "DSC0%04d.JPG".format(p[0]), files.getValue(p[0]).size)
            Op.GET_OBJECT -> files[p[0]]
            Op.PARTIAL -> files.getValue(p[0]).copyOfRange(p[1], minOf(p[1] + p[2], files.getValue(p[0]).size))
            Op.OPEN_SESSION, Op.CLOSE_SESSION -> null
            else -> { code = 0x2005; null }
        }
        if (payload != null) {
            val head = le(12).putInt(if (hugeHeader && op == Op.GET_OBJECT) -1 else 12 + payload.size).putShort(2).putShort(op.toShort()).putInt(tid).array()
            if (splitHeader) { transfers += head; transfers += payload; if (payload.size % 512 == 0) transfers += ByteArray(0) }
            else { val all = head + payload; transfers += all; if (all.size % 512 == 0) transfers += ByteArray(0) }
        }
        transfers += le(12).putInt(12).putShort(3).putShort(code.toShort()).putInt(tid).array()
        return len
    }
    private fun info(f: Int, name: String, size: Int) = le(52).putInt(0x10001).putShort(f.toShort()).putShort(0).putInt(size).putShort(0x3801).putInt(0).putInt(160).putInt(120)
        .putInt(6000).putInt(4000).putInt(24).putInt(0).putShort(0).putInt(0).putInt(0).array() + str(name) + str("20261224T1012%02d".format(size % 60)) + str("") + str("")
    override fun read(into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int {
        val t = transfers.removeFirst()
        if (t.size <= len) { t.copyInto(into, off); return t.size }
        t.copyInto(into, off, 0, len); transfers.addFirst(t.copyOfRange(len, t.size)); return len
    }
    override fun close() {}
}

class ProtocolTest {
    private fun bytes(n: Int) = ByteArray(n) { (it * 31 + it / 251).toByte() }

    private fun roundTrip(pipe: UsbPipe, files: Map<Int, ByteArray>) = runBlocking {
        val s = PtpSource.open(Link.USB, PtpUsbTransport(pipe))
        assertEquals("ILCE-6400", s.model)
        val shots = s.list().toList().flatMap { it.shots }
        assertEquals(files.keys.sortedDescending(), shots.map { it.handle })
        for (shot in shots) {
            val got = MemorySink(); s.fetch(shot, got)
            assertArrayEquals(files.getValue(shot.handle), got.bytes)
        }
        s
    }

    // Los tamaños rodean los múltiplos de paquete y de búfer, donde se rompen estos protocolos.
    private val tricky = listOf(1, 499, 500, 501, 512, 1012, 524276, 524288, 524300, 1_572_852, 3_000_001).withIndex().associate { (i, n) -> i + 2 to bytes(n) }

    @Test fun usbNormal() { roundTrip(FakeUsb(tricky), tricky) }
    @Test fun usbCabeceraSuelta() { roundTrip(FakeUsb(tricky, splitHeader = true), tricky) }
    @Test fun usbTamanoDesconocido() { roundTrip(FakeUsb(tricky, hugeHeader = true), tricky) }
    @Test fun usbTamanoDesconocidoYCabeceraSuelta() { roundTrip(FakeUsb(tricky, hugeHeader = true, splitHeader = true), tricky) }

    @Test fun lecturaParcial() = runBlocking {
        val s = roundTrip(FakeUsb(tricky), tricky)
        val shot = s.list().toList().flatMap { it.shots }.first()
        assertArrayEquals(tricky.getValue(shot.handle).copyOfRange(100, 1100), s.peek(shot, 100, 1000))
        assertFalse(roundTrip(FakeUsb(tricky, partial = false), tricky).canPeek)
    }

    @Test fun unDestinoRotoNoDesincroniza() = runBlocking {
        val s = PtpSource.open(Link.USB, PtpUsbTransport(FakeUsb(tricky)))
        val shot = s.list().toList().flatMap { it.shots }.first()
        val broken = object : Sink { override fun write(buf: ByteArray, off: Int, len: Int) = throw java.io.IOException("ENOSPC") }
        assertTrue(runCatching { s.fetch(shot, broken) }.exceptionOrNull() is SinkError)
        assertTrue(s.alive.value)
        val ok = MemorySink(); s.fetch(shot, ok)
        assertArrayEquals(tricky.getValue(shot.handle), ok.bytes)
    }

    @Test fun codigos() {
        assertEquals(CamCode("DIRECT-AB12:ZV-E10", "clave1234", "ZV-E10"), CamCode.fromQr("W01:S:AB12;P:clave1234;C:ZV-E10;M:020000000000;"))
        assertEquals("DIRECT-ab12:DSC-RX100M7", CamCode.fromQr("W01:S:DIRECT-ab12:DSC-RX100M7;P:x;C:DSC-RX100M7;")!!.ssid)
        assertEquals(CamCode("DIRECT-a;b:ILCE-6400", "p:1", "ILCE-6400"), CamCode.fromQr("WIFI:T:WPA;S:DIRECT-a\\;b:ILCE-6400;P:p\\:1;;"))
        assertNull(CamCode.fromQr("https://sony.es"))
        fun tlv(t: Int, v: ByteArray) = byteArrayOf((t shr 8).toByte(), t.toByte(), 0, v.size.toByte()) + v
        val tag = tlv(1, byteArrayOf(0x10)) + tlv(0x1000, "DIRECT-91E0:ILCE-6300".toByteArray()) + tlv(0x1001, "clave123".toByteArray())
        assertEquals(CamCode("DIRECT-91E0:ILCE-6300", "clave123", "ILCE-6300"), CamCode.fromNfc(tag))
        assertNull(CamCode.fromNfc(byteArrayOf(1, 2)))
    }

    /** TIFF mínimo con EXIF, GPS y vista previa, como los ARW. */
    private fun tiff(preview: Pair<Int, Int>?): ByteArray {
        val b = le(600); b.put("II".toByteArray()).putShort(42).putInt(8)
        fun e(tag: Int, type: Int, n: Int, v: Int) { b.putShort(tag.toShort()).putShort(type.toShort()).putInt(n).putInt(v) }
        b.putShort(5); e(0x0112, 3, 1, 6); e(0x8769, 4, 1, 100); e(0x8825, 4, 1, 200)
        e(0x0201, 4, 1, preview?.first ?: 0); e(0x0202, 4, 1, preview?.second ?: 0); b.putInt(0)
        b.position(100); b.putShort(5); e(0x829A, 5, 1, 300); e(0x829D, 5, 1, 308); e(0x8827, 3, 1, 800); e(0x920A, 5, 1, 316); e(0xA434, 2, 11, 324); b.putInt(0)
        b.position(200); b.putShort(4); e(1, 2, 2, 'N'.code); e(2, 5, 3, 340); e(3, 2, 2, 'W'.code); e(4, 5, 3, 364); b.putInt(0)
        b.position(300); for (v in listOf(1, 250, 18, 10, 11, 1)) b.putInt(v); b.put("E 11mm F1.8".toByteArray())
        b.position(340); for (v in listOf(39, 1, 30, 1, 0, 1, 0, 1, 24, 1, 0, 1)) b.putInt(v)
        return b.array()
    }

    @Test fun exif() {
        val r = Exif.parse(tiff(1000 to 5000))!!
        assertEquals("E 11mm F1.8", r.meta.lens); assertEquals(800, r.meta.iso); assertEquals(1.8, r.meta.aperture!!, 1e-9)
        assertEquals("1/250", r.meta.exposureText); assertEquals(39.5, r.meta.lat!!, 1e-9); assertEquals(-0.4, r.meta.lon!!, 1e-9)
        assertEquals(6, r.meta.orientation); assertEquals(Exif.Preview(1000, 5000), r.preview)

        // JPG con EXIF y un índice MPF que apunta a la vista previa grande.
        val mpf = le(60).put("II".toByteArray()).putShort(42).putInt(8).putShort(1).putShort(0xB002.toShort()).putShort(7).putInt(32).putInt(26).putInt(0)
            .putInt(0x030000).putInt(9_000_000).putInt(0).putInt(0).putInt(0x010002).putInt(400_000).putInt(8_999_000).putInt(0).array()
        fun seg(m: Int, body: ByteArray) = byteArrayOf(-1, m.toByte(), ((body.size + 2) shr 8).toByte(), (body.size + 2).toByte()) + body
        val exif = seg(0xE1, "Exif\u0000\u0000".toByteArray() + tiff(null))
        val j = Exif.parse(byteArrayOf(-1, -40) + exif + seg(0xE2, "MPF\u0000".toByteArray() + mpf) + byteArrayOf(-1, -38, 0, 0, 0))!!
        assertEquals("E 11mm F1.8", j.meta.lens)
        assertEquals(Exif.Preview(2L + exif.size + 8 + 8_999_000, 400_000), j.preview)
        for (cut in 0..700 step 7) Exif.parse(exif.copyOf(cut)) // a medias no debe reventar
    }

    @Test fun filtrosYCarpetas() {
        val z = ZoneId.systemDefault()
        fun shot(h: Int, n: String, d: Int, k: Kind) = Shot(h, n, 100L * h, 6000, 4000, LocalDateTime.of(2026, 12, d, 10, 0, h).atZone(z).toInstant().toEpochMilli(), k)
        val raw = shot(1, "DSC1.ARW", 1, Kind.RAW); val jpg = raw.copy(handle = 2, name = "DSC1.JPG", size = 50, kind = Kind.JPEG)
        val b = shot(3, "DSC2.JPG", 5, Kind.JPEG); val v = shot(4, "C0001.MP4", 9, Kind.VIDEO)
        val all = listOf(raw, jpg, b, v)
        val metas = mapOf(b.key to Meta(lens = "E 11mm F1.8", iso = 800), jpg.key to Meta(lens = "E PZ 16-50mm", iso = 100))
        assertEquals(listOf(v, b, jpg, raw), select(all, metas, emptySet(), Query()))
        assertEquals(listOf(b), select(all, metas, emptySet(), Query(iso = setOf(IsoBand.MID))))
        assertEquals(listOf(v), select(all, metas, setOf(raw.key, jpg.key, b.key), Query(onlyNew = true)))
        assertEquals(listOf(b), select(all, metas, emptySet(), Query(from = b.day, to = b.day)))
        assertEquals("sin dato, al final", listOf(jpg, b), select(all, metas, emptySet(), Query(sort = Sort.ISO, ascending = true)).take(2))
        assertEquals(listOf("Objetivo sin leer"), folders(all, metas, Group.LENS).takeLast(1).map { it.title })
        assertEquals(3, folders(all, metas, Group.DAY).size)
        assertEquals(listOf(jpg, b, v), pairing(all, Kind.JPEG)); assertEquals(listOf(raw, b, v), pairing(all, Kind.RAW))
    }
}
