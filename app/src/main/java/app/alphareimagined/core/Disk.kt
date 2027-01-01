package app.alphareimagined.core

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import java.time.ZoneId

/** Un disco por bloques. Lo único que se escribe en él es lo que hace falta para borrar un archivo ([Store.erase]). */
interface Disk : Closeable {
    val sector: Int
    val sectors: Long
    fun read(lba: Long, count: Int, into: ByteArray, off: Int)
    fun write(lba: Long, count: Int, from: ByteArray, off: Int): Unit = throw Told(say.cardReadOnly)
    /** Que lo escrito llegue de verdad a la tarjeta, y no se quede en la memoria de la cámara. */
    fun flush() {}
}

/**
 * Una unidad de la cámara, por SCSI. Hablamos nosotros con ella para no depender de que el móvil
 * sepa montar tarjetas exFAT ni de permisos de carpeta.
 */
class ScsiDisk private constructor(private val bulk: Bulk, private val unit: Int) : Disk {
    override var sector = 512; private set
    override var sectors = 0L; private set

    private fun sense(): Int {
        val b = ByteArray(18)
        if (!bulk.run(unit, byteArrayOf(0x03, 0, 0, 0, 18, 0), b, 0, 18)) return 0
        return (b[2].toInt() and 0x0F shl 16) or (b[12].toInt() and 0xFF shl 8) or (b[13].toInt() and 0xFF)
    }

    /** Se presenta. Es lo primero que hace cualquier ordenador, y hay cámaras que lo esperan. */
    private fun identify(): Boolean {
        val b = ByteArray(36)
        if (!bulk.run(unit, byteArrayOf(0x12, 0, 0, 0, 36, 0), b, 0, 36)) { sense(); return true }
        val type = b[0].toInt() and 0x1F
        Trace.add("LUN $unit: ${String(b, 8, 24, Charsets.US_ASCII).filter { it in ' '..'~' }.trim().replace(Regex(" +"), " ")}, type $type")
        return type == 0
    }

    /** Espera a que haya tarjeta lista. false si la ranura está vacía. */
    private fun ready(): Boolean {
        repeat(40) {
            if (bulk.run(unit, ByteArray(6))) return true
            val s = sense()
            if (s shr 8 and 0xFF == 0x3A) { Trace.add("LUN $unit: no card"); return false }
            Thread.sleep(200)
        }
        Trace.add("LUN $unit: not ready")
        return false
    }

    private fun measure(): Boolean {
        val b = ByteArray(8)
        repeat(3) {
            if (bulk.run(unit, ByteArray(10).also { it[0] = 0x25 }, b, 0, 8)) {
                val r = ByteBuffer.wrap(b)
                sectors = (r.int.toLong() and 0xFFFFFFFFL) + 1
                sector = r.int
                Trace.add("LUN $unit: $sectors sectors of $sector")
                return sector in 512..4096 && sectors > 1
            }
            sense()
        }
        return false
    }

    override fun read(lba: Long, count: Int, into: ByteArray, off: Int) {
        var done = 0
        var tries = 0
        while (done < count) {
            val n = minOf(count - done, bulk.blocks)
            val cdb = ByteBuffer.allocate(10).put(0x28).put(0).putInt((lba + done).toInt()).put(0).putShort(n.toShort()).put(0).array()
            val ok = try {
                bulk.run(unit, cdb, into, off + done * sector, n * sector)
            } catch (e: BulkError) {
                // Muda del todo: cada intento cuesta diez segundos, con dos basta.
                if (e.gone || ++tries > TRIES || (e.late && tries > 1)) throw e
                bulk.recover(tries)
                bulk.shrink()
                runCatching { ready() }
                continue
            }
            if (ok) { done += n; tries = 0; bulk.smooth(n); continue }
            val s = sense()
            Trace.add("LUN $unit: reading ${lba + done}+$n refused, sense %06X".format(s))
            if (++tries > TRIES) throw Told(say.cardUnreadable)
            // 02 y 06: la tarjeta se está despertando o acaba de cambiar.
            if (s shr 16 == 2 || s shr 16 == 6) Thread.sleep(200L * tries) else bulk.shrink()
        }
    }

    override fun write(lba: Long, count: Int, from: ByteArray, off: Int) {
        // De sector en sector o casi: son cuatro, y así cada orden o entra entera o no entra.
        var done = 0
        var tries = 0
        while (done < count) {
            val n = minOf(count - done, 8)
            val cdb = ByteBuffer.allocate(10).put(0x2A).put(0).putInt((lba + done).toInt()).put(0).putShort(n.toShort()).put(0).array()
            // Escribir dos veces lo mismo en el mismo sitio no cambia nada: se puede repetir sin miedo.
            val ok = try { bulk.run(unit, cdb, from, off + done * sector, n * sector, send = true) } catch (e: BulkError) {
                if (e.gone || ++tries > 2) throw e
                bulk.recover(tries); runCatching { ready() }; continue
            }
            if (ok) { done += n; tries = 0; continue }
            val s = sense()
            Trace.add("LUN $unit: writing ${lba + done}+$n refused, sense %06X".format(s))
            // 07: protegida, por la pestaña de la tarjeta o por la propia cámara.
            if (s shr 16 == 7) throw Told(say.cardLocked)
            if (++tries > 3) throw Told(say.cardUnwritable)
            Thread.sleep(150L * tries)
        }
    }

    override fun flush() { runCatching { if (!bulk.run(unit, ByteArray(10).also { it[0] = 0x35 })) sense() } }

    override fun close() {}

    companion object {
        private const val TRIES = 5

        /** Abre una unidad. null si no hay tarjeta o no es un disco. */
        fun open(bulk: Bulk, unit: Int): ScsiDisk? {
            var tries = 0
            while (true) try {
                val d = ScsiDisk(bulk, unit)
                return d.takeIf { it.identify() && it.ready() && it.measure() }
            } catch (e: BulkError) {
                if (e.gone || ++tries > 3 || (e.late && tries > 1)) throw e
                bulk.recover(tries)
            }
        }
    }
}

/** Un archivo o carpeta de la tarjeta, se lea como se lea. */
open class Node(val name: String, val dir: Boolean, val size: Long, val time: Long)

/** De dónde salen los archivos: la tarjeta leída por nosotros o la que ha montado Android. */
interface Store {
    val root: Node
    fun list(dir: Node): List<Node>
    fun read(n: Node, offset: Long, length: Long, sink: Sink)
    /** Borra [nodes], que están en la carpeta [dir]. Devuelve los que ya no están. */
    fun erase(dir: Node, nodes: List<Node>): List<Node> = throw Told(say.cardReadOnly)
    /** Si se puede borrar aquí sin pedir nada más. */
    val erasable: Boolean get() = false
}

/** [at] y [rows]: en qué byte de su carpeta empieza su ficha y cuántas entradas de 32 bytes ocupa. */
class Chain internal constructor(name: String, dir: Boolean, size: Long, time: Long, internal val first: Long, internal val solid: Boolean, internal val at: Int = -1, internal val rows: Int = 0) : Node(name, dir, size, time)

/** Sistema de archivos de una tarjeta. */
abstract class Volume(protected val disk: Disk, protected val start: Long) : Store {
    abstract val kind: String
    protected abstract val clusterBytes: Int
    protected abstract fun clusterLba(cluster: Long): Long
    protected abstract fun next(cluster: Long): Long
    protected abstract fun parse(data: ByteArray): List<Node>

    class Run(val first: Long, var count: Long)

    /** De los últimos archivos consultados. El que más lleva sin usarse se va primero. */
    private val runs = LinkedHashMap<Long, List<Run>>()

    /** Tramos seguidos de un archivo. En los marcados como continuos no hace falta mirar la tabla. */
    private fun runs(node: Node): List<Run> {
        val n = node as Chain
        return (runs.remove(n.first) ?: follow(n)).also { runs[n.first] = it; if (runs.size > 24) runs.remove(runs.keys.first()) }
    }

    private fun follow(n: Chain): List<Run> {
        if (n.first < 2) return emptyList()
        if (n.solid) return listOf(Run(n.first, (n.size + clusterBytes - 1) / clusterBytes))
        val out = ArrayList<Run>()
        var c = n.first
        var guard = 0L
        while (c >= 2 && guard++ < 1 shl 26) {
            val last = out.lastOrNull()
            if (last != null && last.first + last.count == c) last.count++ else out += Run(c, 1)
            c = next(c)
        }
        return out
    }

    private fun raw(dir: Node): ByteArray {
        val total = if (dir.size > 0) dir.size else runs(dir).sumOf { it.count } * clusterBytes
        if (total > 64L shl 20) throw Told(say.cardDamaged)
        return MemorySink().also { read(dir, 0, total, it) }.bytes
    }

    override fun list(dir: Node): List<Node> = parse(raw(dir))

    // Borrar

    override val erasable = true

    /** Da por libres [clusters]. */
    protected abstract fun release(clusters: List<Run>)

    /** Cómo queda la primera letra de una entrada borrada. */
    protected abstract fun gone(row: Byte): Byte

    /**
     * Borra como lo haría un ordenador: primero se quita la ficha de la carpeta y después se da por libre su sitio. Si se
     * corta entre medias, como mucho queda espacio sin recuperar; nunca una ficha que apunte a donde ya hay otra cosa.
     * Antes de tocar nada se vuelve a leer la carpeta y se comprueba que cada archivo sigue siendo el mismo.
     */
    override fun erase(dir: Node, nodes: List<Node>): List<Node> {
        forget()
        val before = raw(dir)
        val fresh = parse(before).filterIsInstance<Chain>().associateBy { it.name.lowercase() }
        val found = nodes.mapNotNull { n -> fresh[n.name.lowercase()]?.takeIf { it.size == n.size && it.first == (n as Chain).first && !it.dir && it.at >= 0 }?.let { n to it } }
        if (found.isEmpty()) return emptyList()
        // Los tramos hay que saberlos antes de soltarlos.
        val room = found.flatMap { (_, c) -> runs(c) }
        val after = before.copyOf()
        val sectors = java.util.TreeSet<Int>()
        for ((_, c) in found) for (k in 0 until c.rows) { val i = c.at + k * 32; after[i] = gone(after[i]); sectors += i / disk.sector }
        for (s in sectors) put(place(dir, s.toLong() * disk.sector), after, s * disk.sector)
        disk.flush()
        release(room)
        disk.flush()
        forget()
        val left = list(dir).mapTo(HashSet()) { it.name.lowercase() }
        return found.map { it.first }.filter { it.name.lowercase() !in left }
    }

    /** Escribe un sector y lo vuelve a leer: si no ha quedado como debía, se para ahí. */
    protected fun put(lba: Long, from: ByteArray, off: Int) {
        val n = disk.sector
        disk.write(lba, 1, from, off)
        val back = ByteArray(n)
        disk.read(lba, 1, back, 0)
        for (i in 0 until n) if (back[i] != from[off + i]) { Trace.add("Sector $lba was not written correctly"); throw Told(say.cardUnwritable) }
    }

    /** En qué sector está un byte de un archivo o carpeta. */
    protected fun place(n: Node, offset: Long): Long {
        var skip = offset
        for (r in runs(n)) { val bytes = r.count * clusterBytes; if (skip < bytes) return clusterLba(r.first) + skip / disk.sector; skip -= bytes }
        throw Told(say.cardDamaged)
    }

    /** Lo recordado de la tarjeta deja de valer al escribir en ella. */
    private fun forget() { windowAt = -1; synchronized(runs) { runs.clear() } }

    override fun read(n: Node, offset: Long, length: Long, sink: Sink) {
        val sec = disk.sector
        var skip = offset
        var left = length
        if (buf.size < minOf(length, 1L shl 20)) buf = ByteArray(1 shl 20)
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
        if (left > 0) throw Told(say.fileDamaged)
    }

    /** Donde se lee antes de repartirlo. La tarjeta atiende de una en una, así que basta con uno. */
    private var buf = ByteArray(256 * 1024)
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
    override val kind = "exFAT"
    private val b = ByteBuffer.wrap(boot).order(ByteOrder.LITTLE_ENDIAN)
    // El sector lógico del sistema puede ser mayor que el del disco.
    private val scale = (1 shl boot[108].toInt()) / disk.sector
    private val fat = start + (b.getInt(80).toLong() and 0xFFFFFFFFL) * scale
    private val heap = start + (b.getInt(88).toLong() and 0xFFFFFFFFL) * scale
    private val perCluster = (1L shl boot[109].toInt()) * scale
    override val clusterBytes = (perCluster * disk.sector).toInt()
    override val root: Node = Chain("", true, 0, 0, b.getInt(96).toLong() and 0xFFFFFFFFL, false)

    override fun clusterLba(cluster: Long) = heap + (cluster - 2) * perCluster
    override fun next(cluster: Long): Long = (table(cluster * 4, fat).toLong() and 0xFFFFFFFFL).let { if (it in 2 until 0xFFFFFFF7L) it else 0 }

    /** Mapa de sitio libre y ocupado, un bit por trozo. Está apuntado en la carpeta raíz. */
    private val map: Chain by lazy {
        val b = MemorySink().also { read(root, 0, clusterBytes.toLong(), it) }.bytes
        val d = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until b.size - 31 step 32) if (b[i] == 0x81.toByte() && b[i + 1].toInt() and 1 == 0) return@lazy Chain("", false, d.getLong(i + 24), 0, d.getInt(i + 20).toLong() and 0xFFFFFFFFL, false)
        throw Told(say.cardDamaged)
    }

    override fun gone(row: Byte): Byte = (row.toInt() and 0x7F).toByte()

    override fun release(clusters: List<Run>) {
        val sec = disk.sector
        val dirty = java.util.TreeMap<Long, ArrayList<Int>>()
        for (r in clusters) for (c in r.first until r.first + r.count) { val bit = c - 2; dirty.getOrPut(bit / 8 / sec) { ArrayList() } += (bit % (8L * sec)).toInt() }
        val b = ByteArray(sec)
        for ((s, bits) in dirty) {
            val lba = place(map, s * sec)
            disk.read(lba, 1, b, 0)
            for (bit in bits) b[bit / 8] = (b[bit / 8].toInt() and (1 shl bit % 8).inv()).toByte()
            put(lba, b, 0)
        }
    }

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
            out += Chain(name.toString(), attr and 0x10 != 0, size, time, first, solid, i, more + 1)
            i += 32 * (more + 1)
        }
        return out
    }
}

/** Tarjetas SDHC, de 4 a 32 GB. */
private class Fat32(disk: Disk, start: Long, boot: ByteArray) : Volume(disk, start) {
    override val kind = "FAT32"
    private val b = ByteBuffer.wrap(boot).order(ByteOrder.LITTLE_ENDIAN)
    private val scale = (b.getShort(11).toInt() and 0xFFFF) / disk.sector
    private val perCluster = (boot[13].toInt() and 0xFF).toLong() * scale
    private val fat = start + (b.getShort(14).toLong() and 0xFFFF) * scale
    private val heap = fat + (boot[16].toInt() and 0xFF) * (b.getInt(36).toLong() and 0xFFFFFFFFL) * scale
    override val clusterBytes = (perCluster * disk.sector).toInt()
    override val root: Node = Chain("", true, 0, 0, b.getInt(44).toLong() and 0xFFFFFFFFL, false)

    override fun clusterLba(cluster: Long) = heap + (cluster - 2) * perCluster
    override fun next(cluster: Long): Long = (table(cluster * 4, fat).toLong() and 0x0FFFFFFFL).let { if (it in 2 until 0x0FFFFFF7L) it else 0 }

    private val tables = boot[16].toInt() and 0xFF
    private val tableSectors = (b.getInt(36).toLong() and 0xFFFFFFFFL) * scale
    /** Con las copias de la tabla desligadas, solo vale una. */
    private val only = b.getShort(40).toInt().let { if (it and 0x80 != 0) it and 0xF else -1 }
    private val summary = start + (b.getShort(48).toLong() and 0xFFFF) * scale

    override fun gone(row: Byte): Byte = 0xE5.toByte()

    override fun release(clusters: List<Run>) {
        val sec = disk.sector
        val dirty = java.util.TreeMap<Long, ArrayList<Int>>()
        var n = 0L
        for (r in clusters) for (c in r.first until r.first + r.count) { dirty.getOrPut(c * 4 / sec) { ArrayList() } += (c * 4 % sec).toInt(); n++ }
        val b = ByteArray(sec)
        for (t in 0 until tables) if (only < 0 || only == t) for ((s, at) in dirty) {
            val lba = fat + t * tableSectors + s
            disk.read(lba, 1, b, 0)
            // Los cuatro bits de arriba son del sistema y no se tocan.
            for (i in at) { b[i] = 0; b[i + 1] = 0; b[i + 2] = 0; b[i + 3] = (b[i + 3].toInt() and 0xF0).toByte() }
            put(lba, b, 0)
        }
        // El resumen de sitio libre, para que la cámara no tenga que volver a contarlo.
        disk.read(summary, 1, b, 0)
        val d = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val free = d.getInt(488).toLong() and 0xFFFFFFFFL
        if (d.getInt(0) == 0x41615252 && d.getInt(484) == 0x61417272 && free != 0xFFFFFFFFL) { d.putInt(488, (free + n).toInt()); put(summary, b, 0) }
    }

    override fun parse(data: ByteArray): List<Node> {
        val d = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val out = ArrayList<Node>()
        val long = java.util.TreeMap<Int, String>()
        var from = -1
        for (i in 0 until data.size - 31 step 32) {
            val c = data[i].toInt() and 0xFF
            if (c == 0) break
            if (c == 0xE5) { long.clear(); from = -1; continue }
            val attr = data[i + 11].toInt() and 0xFF
            if (attr == 0x0F) {
                // La primera de un nombre largo lleva una marca.
                if (c and 0x40 != 0) from = i
                val part = StringBuilder()
                for (o in LFN) { val ch = d.getShort(i + o).toInt() and 0xFFFF; if (ch == 0 || ch == 0xFFFF) break; part.append(ch.toChar()) }
                long[c and 0x1F] = part.toString()
                continue
            }
            if (attr and 0x08 != 0 || c == '.'.code) { long.clear(); from = -1; continue }
            val top = if (long.isNotEmpty() && from >= 0) from else i
            from = -1
            val flags = data[i + 12].toInt()
            fun text(at: Int, n: Int, low: Boolean) = String(data, i + at, n, Charsets.US_ASCII).trimEnd().let { if (low) it.lowercase() else it }
            val stem = text(0, 8, flags and 8 != 0); val ext = text(8, 3, flags and 16 != 0)
            val name = if (long.isNotEmpty()) long.values.joinToString("") else if (ext.isEmpty()) stem else "$stem.$ext"
            long.clear()
            val dir = attr and 0x10 != 0
            val first = (d.getShort(i + 20).toLong() and 0xFFFF shl 16) or (d.getShort(i + 26).toLong() and 0xFFFF)
            out += Chain(name, dir, if (dir) 0 else d.getInt(i + 28).toLong() and 0xFFFFFFFFL,
                dosTime(d.getShort(i + 24).toInt() and 0xFFFF, d.getShort(i + 22).toInt() and 0xFFFF), first, false, top, (i - top) / 32 + 1)
        }
        return out
    }

    private companion object { val LFN = intArrayOf(1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30) }
}
