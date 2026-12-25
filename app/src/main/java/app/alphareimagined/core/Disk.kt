package app.alphareimagined.core

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import java.time.ZoneId

/** Un disco por bloques. Solo se lee: aquí no existe ninguna función de escritura. */
interface Disk : Closeable {
    val sector: Int
    val sectors: Long
    fun read(lba: Long, count: Int, into: ByteArray, off: Int)
}

/**
 * Almacenamiento masivo USB (Bulk-Only Transport + SCSI). Hablamos nosotros con la cámara para no
 * depender de que el móvil sepa montar tarjetas exFAT ni de permisos de carpeta.
 */
class ScsiDisk private constructor(private val pipe: UsbPipe, private val lun: Int) : Disk {
    override var sector = 512; private set
    override var sectors = 0L; private set
    private var tag = 1

    /** Devuelve true si la orden ha ido bien. */
    private fun command(cdb: ByteArray, into: ByteArray?, off: Int, len: Int): Boolean {
        val t = tag++
        val cbw = ByteBuffer.allocate(31).order(ByteOrder.LITTLE_ENDIAN).putInt(0x43425355).putInt(t).putInt(len)
            .put(if (len > 0) 0x80.toByte() else 0).put(lun.toByte()).put(cdb.size.toByte()).put(cdb)
        if (pipe.write(cbw.array(), 31) != 31) {
            pipe.reset()
            if (pipe.write(cbw.array(), 31) != 31) throw IOException("La cámara no acepta órdenes por el cable")
        }
        var got = 0
        while (got < len) {
            val n = pipe.read(into!!, off + got, len - got, TIMEOUT)
            if (n < 0) { pipe.clearHalt(); break }
            got += n
            if (n == 0 || n % pipe.packetSize != 0) break
        }
        var n = pipe.read(csw, 0, 13, TIMEOUT)
        if (n < 0) { pipe.clearHalt(); n = pipe.read(csw, 0, 13, TIMEOUT) }
        if (n == 0) n = pipe.read(csw, 0, 13, TIMEOUT)
        if (n != 13) throw IOException("La cámara ha dejado de responder por el cable")
        val s = ByteBuffer.wrap(csw).order(ByteOrder.LITTLE_ENDIAN)
        if (s.int != 0x53425355 || s.int != t) { pipe.reset(); throw IOException("Respuesta USB fuera de orden") }
        s.int
        return s.get().toInt() == 0 && got == len
    }

    private val csw = ByteArray(512)

    private fun sense(): Int {
        val b = ByteArray(18)
        command(byteArrayOf(0x03, 0, 0, 0, 18, 0), b, 0, 18)
        return (b[2].toInt() and 0x0F shl 16) or (b[12].toInt() and 0xFF shl 8) or (b[13].toInt() and 0xFF)
    }

    /** Espera a que haya tarjeta lista. false si la ranura está vacía. */
    private fun ready(): Boolean {
        repeat(25) {
            if (command(ByteArray(6), null, 0, 0)) return true
            val s = sense()
            if (s shr 8 and 0xFF == 0x3A) { Trace.add("LUN $lun: sin tarjeta"); return false }
            Thread.sleep(200)
        }
        return false
    }

    private fun measure() {
        val b = ByteArray(8)
        for (n in 0..2) if (command(ByteArray(10).also { it[0] = 0x25 }, b, 0, 8)) {
            val r = ByteBuffer.wrap(b)
            sectors = (r.int.toLong() and 0xFFFFFFFFL) + 1
            sector = r.int
            return
        } else sense()
        throw IOException("La tarjeta no dice cuánto ocupa")
    }

    override fun read(lba: Long, count: Int, into: ByteArray, off: Int) {
        var done = 0
        while (done < count) {
            val n = minOf(count - done, MAX_BLOCKS)
            val cdb = ByteBuffer.allocate(10).put(0x28).put(0).putInt((lba + done).toInt()).put(0).putShort(n.toShort()).put(0).array()
            var tries = 0
            while (!command(cdb, into, off + done * sector, n * sector)) {
                val s = sense()
                if (++tries == 3) throw IOException("No se puede leer la tarjeta (%06X)".format(s))
            }
            done += n
        }
    }

    override fun close() = pipe.close()

    companion object {
        private const val TIMEOUT = 15_000
        private const val MAX_BLOCKS = 256

        /** Todas las unidades con tarjeta. La cámara puede enseñar además su memoria interna. */
        fun all(pipe: UsbPipe): List<ScsiDisk> {
            val b = ByteArray(1)
            val last = if (pipe.control(0xA1, 0xFE, 0, b, 1) == 1) (b[0].toInt() and 0x0F) else 0
            Trace.add("USB almacenamiento masivo, ${last + 1} unidades")
            return (0..last).mapNotNull { lun ->
                val d = ScsiDisk(pipe, lun)
                if (!d.ready()) null else { d.measure(); Trace.add("LUN $lun: ${d.sectors} sectores de ${d.sector}"); d }
            }
        }
    }
}

class Node(val name: String, val dir: Boolean, val size: Long, val time: Long, val first: Long, val solid: Boolean)

/** Sistema de archivos de una tarjeta. */
abstract class Volume(protected val disk: Disk, protected val start: Long) {
    protected abstract val clusterBytes: Int
    protected abstract fun clusterLba(cluster: Long): Long
    protected abstract fun next(cluster: Long): Long
    abstract val root: Node
    protected abstract fun parse(data: ByteArray): List<Node>

    protected class Run(val first: Long, var count: Long)

    private val runs = object : LinkedHashMap<Long, List<Run>>(16, .75f, true) {
        override fun removeEldestEntry(e: Map.Entry<Long, List<Run>>) = size > 24
    }

    /** Tramos seguidos de un archivo. En los marcados como continuos no hace falta mirar la tabla. */
    private fun runs(n: Node): List<Run> = runs.getOrPut(n.first) {
        if (n.first < 2) return@getOrPut emptyList()
        if (n.solid) return@getOrPut listOf(Run(n.first, (n.size + clusterBytes - 1) / clusterBytes))
        val out = ArrayList<Run>()
        var c = n.first
        var guard = 0L
        while (c >= 2 && guard++ < 1 shl 26) {
            val last = out.lastOrNull()
            if (last != null && last.first + last.count == c) last.count++ else out += Run(c, 1)
            c = next(c)
        }
        out
    }

    fun list(dir: Node): List<Node> {
        val total = if (dir.size > 0) dir.size else runs(dir).sumOf { it.count } * clusterBytes
        if (total > 64L shl 20) throw IOException("Carpeta demasiado grande")
        val m = MemorySink()
        read(dir, 0, total, m)
        return parse(m.bytes)
    }

    fun read(n: Node, offset: Long, length: Long, sink: Sink) {
        val sec = disk.sector
        var skip = offset
        var left = length
        val buf = ByteArray(256 * 1024)
        for (r in runs(n)) {
            val bytes = r.count * clusterBytes
            if (skip >= bytes) { skip -= bytes; continue }
            var at = skip
            skip = 0
            while (at < bytes && left > 0) {
                val lba = clusterLba(r.first) + at / sec
                val lead = (at % sec).toInt()
                val want = minOf(left, bytes - at, (buf.size - lead).toLong()).toInt()
                disk.read(lba, (lead + want + sec - 1) / sec, buf, 0)
                sink.write(buf, lead, want)
                at += want; left -= want
            }
            if (left <= 0) return
        }
        if (left > 0) throw IOException("El archivo está incompleto en la tarjeta")
    }

    fun find(vararg path: String): Node? {
        var d = root
        for (p in path) d = list(d).firstOrNull { it.dir && it.name.equals(p, true) } ?: return null
        return d
    }

    private var windowAt = -1L
    private val window = ByteArray(64 * 1024)
    protected fun table(byteOffset: Long, base: Long): Int {
        val w = byteOffset / window.size
        if (w != windowAt) { windowAt = -1; disk.read(base + w * (window.size / disk.sector), window.size / disk.sector, window, 0); windowAt = w }
        return ByteBuffer.wrap(window).order(ByteOrder.LITTLE_ENDIAN).getInt((byteOffset % window.size).toInt())
    }

    companion object {
        /** Busca el sistema de archivos, con tabla de particiones o sin ella. */
        fun mount(disk: Disk): Volume? {
            val b = ByteArray(disk.sector)
            disk.read(0, 1, b, 0)
            at(disk, 0, b)?.let { return it }
            val r = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            if (b[510] != 0x55.toByte() || b[511] != 0xAA.toByte()) return null
            val p = ByteArray(disk.sector)
            for (i in 0..3) {
                val lba = r.getInt(446 + i * 16 + 8).toLong() and 0xFFFFFFFFL
                if (lba == 0L || lba >= disk.sectors) continue
                disk.read(lba, 1, p, 0)
                at(disk, lba, p)?.let { return it }
            }
            return null
        }

        private fun at(disk: Disk, lba: Long, boot: ByteArray): Volume? = when {
            String(boot, 3, 8, Charsets.US_ASCII) == "EXFAT   " -> ExFat(disk, lba, boot)
            String(boot, 82, 5, Charsets.US_ASCII) == "FAT32" -> Fat32(disk, lba, boot)
            else -> null
        }

        internal fun dosTime(date: Int, time: Int, extraMs: Int = 0): Long = runCatching {
            LocalDateTime.of(1980 + (date shr 9), date shr 5 and 15, date and 31, time shr 11, time shr 5 and 63, (time and 31) * 2)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + extraMs
        }.getOrDefault(0L)
    }
}

/** Tarjetas SDXC, de 64 GB en adelante. */
private class ExFat(disk: Disk, start: Long, boot: ByteArray) : Volume(disk, start) {
    private val b = ByteBuffer.wrap(boot).order(ByteOrder.LITTLE_ENDIAN)
    // El sector lógico del sistema puede ser mayor que el del disco.
    private val scale = (1 shl boot[108].toInt()) / disk.sector
    private val fat = start + (b.getInt(80).toLong() and 0xFFFFFFFFL) * scale
    private val heap = start + (b.getInt(88).toLong() and 0xFFFFFFFFL) * scale
    private val perCluster = (1L shl boot[109].toInt()) * scale
    override val clusterBytes = (perCluster * disk.sector).toInt()
    override val root = Node("", true, 0, 0, b.getInt(96).toLong() and 0xFFFFFFFFL, false)

    override fun clusterLba(cluster: Long) = heap + (cluster - 2) * perCluster
    override fun next(cluster: Long): Long = (table(cluster * 4, fat).toLong() and 0xFFFFFFFFL).let { if (it in 2 until 0xFFFFFFF7L) it else 0 }

    override fun parse(data: ByteArray): List<Node> {
        val d = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val out = ArrayList<Node>()
        var i = 0
        while (i + 32 <= data.size) {
            val type = data[i].toInt() and 0xFF
            if (type == 0) break
            val more = data[i + 1].toInt() and 0xFF
            if (type != 0x85 || i + 32 * (more + 1) > data.size) { i += 32; continue }
            val attr = d.getShort(i + 4).toInt()
            val t = d.getInt(i + 12)
            val time = dosTime(t ushr 16, t and 0xFFFF, (data[i + 21].toInt() and 0xFF) * 10)
            var first = 0L; var size = 0L; var solid = false; var len = 0
            val name = StringBuilder()
            for (k in 1..more) {
                val e = i + 32 * k
                when (data[e].toInt() and 0xFF) {
                    0xC0 -> {
                        solid = data[e + 1].toInt() and 2 != 0
                        len = data[e + 3].toInt() and 0xFF
                        first = d.getInt(e + 20).toLong() and 0xFFFFFFFFL
                        size = d.getLong(e + 24)
                    }
                    0xC1 -> for (c in 0 until 15) if (name.length < len) name.append(d.getShort(e + 2 + c * 2).toInt().toChar())
                }
            }
            out += Node(name.toString(), attr and 0x10 != 0, size, time, first, solid)
            i += 32 * (more + 1)
        }
        return out
    }
}

/** Tarjetas SDHC, de 4 a 32 GB. */
private class Fat32(disk: Disk, start: Long, boot: ByteArray) : Volume(disk, start) {
    private val b = ByteBuffer.wrap(boot).order(ByteOrder.LITTLE_ENDIAN)
    private val scale = (b.getShort(11).toInt() and 0xFFFF) / disk.sector
    private val perCluster = (boot[13].toInt() and 0xFF).toLong() * scale
    private val fat = start + (b.getShort(14).toLong() and 0xFFFF) * scale
    private val heap = fat + (boot[16].toInt() and 0xFF) * (b.getInt(36).toLong() and 0xFFFFFFFFL) * scale
    override val clusterBytes = (perCluster * disk.sector).toInt()
    override val root = Node("", true, 0, 0, b.getInt(44).toLong() and 0xFFFFFFFFL, false)

    override fun clusterLba(cluster: Long) = heap + (cluster - 2) * perCluster
    override fun next(cluster: Long): Long = (table(cluster * 4, fat).toLong() and 0x0FFFFFFFL).let { if (it in 2 until 0x0FFFFFF7L) it else 0 }

    override fun parse(data: ByteArray): List<Node> {
        val d = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val out = ArrayList<Node>()
        val long = java.util.TreeMap<Int, String>()
        for (i in 0 until data.size - 31 step 32) {
            val c = data[i].toInt() and 0xFF
            if (c == 0) break
            if (c == 0xE5) { long.clear(); continue }
            val attr = data[i + 11].toInt() and 0xFF
            if (attr == 0x0F) {
                val part = StringBuilder()
                for (o in LFN) { val ch = d.getShort(i + o).toInt() and 0xFFFF; if (ch == 0 || ch == 0xFFFF) break; part.append(ch.toChar()) }
                long[c and 0x1F] = part.toString()
                continue
            }
            if (attr and 0x08 != 0 || c == '.'.code) { long.clear(); continue }
            val flags = data[i + 12].toInt()
            fun text(at: Int, n: Int, low: Boolean) = String(data, i + at, n, Charsets.US_ASCII).trimEnd().let { if (low) it.lowercase() else it }
            val stem = text(0, 8, flags and 8 != 0); val ext = text(8, 3, flags and 16 != 0)
            val name = if (long.isNotEmpty()) long.values.joinToString("") else if (ext.isEmpty()) stem else "$stem.$ext"
            long.clear()
            val dir = attr and 0x10 != 0
            val first = (d.getShort(i + 20).toLong() and 0xFFFF shl 16) or (d.getShort(i + 26).toLong() and 0xFFFF)
            out += Node(name, dir, if (dir) 0 else d.getInt(i + 28).toLong() and 0xFFFFFFFFL,
                dosTime(d.getShort(i + 24).toInt() and 0xFFFF, d.getShort(i + 22).toInt() and 0xFFFF), first, false)
        }
        return out
    }

    private companion object { val LFN = intArrayOf(1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30) }
}
