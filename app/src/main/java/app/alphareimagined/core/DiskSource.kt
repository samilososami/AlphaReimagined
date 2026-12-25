package app.alphareimagined.core

import app.alphareimagined.core.Lane.Priority
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/** La tarjeta de la cámara leída directamente, con ella en «Almac.masivo» o en «Automático». */
class DiskSource private constructor(private val pipe: UsbPipe, private val volumes: List<Volume>, name: String) : CameraSource {
    private class Item(val volume: Volume, val node: Node, val cover: Node?)

    private val lane = Lane("disk")
    private val state = MutableStateFlow(true)
    private val items = HashMap<Int, Item>()
    override val link = Link.USB
    override val alive: StateFlow<Boolean> = state
    override val canPeek = true
    override var model = name; private set

    private suspend fun <T> on(p: Priority, block: () -> T): T = lane.run(p) {
        try {
            block()
        } catch (e: SinkError) {
            throw e
        } catch (e: IOException) {
            Trace.add("Lectura fallida: ${e.message}")
            state.value = false
            throw e
        } catch (e: RuntimeException) {
            throw BadReply(e)
        }
    }

    private class Place(val volume: Volume, val dir: Node, val covers: Map<String, Node>)

    /** Dónde guarda Sony cada cosa: fotos en DCIM, vídeo XAVC en M4ROOT y AVCHD en BDMV. */
    private fun places(): List<Place> = volumes.flatMap { v ->
        val top = v.list(v.root)
        fun sub(from: List<Node>, name: String) = from.firstOrNull { it.dir && it.name.equals(name, true) }
        val photos = sub(top, "DCIM")?.let { v.list(it) }.orEmpty().filter { it.dir }.sortedByDescending { it.name }.map { Place(v, it, emptyMap()) }
        val mp4 = sub(top, "MP_ROOT")?.let { v.list(it) }.orEmpty().filter { it.dir }.map { Place(v, it, emptyMap()) }
        val private = sub(top, "PRIVATE")?.let { v.list(it) }.orEmpty()
        val m4 = sub(private, "M4ROOT")?.let { v.list(it) }.orEmpty()
        val covers = sub(m4, "THMBNL")?.let { v.list(it) }.orEmpty().associateBy { it.name.substringBeforeLast('.').dropLast(3).uppercase() }
        val xavc = sub(m4, "CLIP")?.let { listOf(Place(v, it, covers)) }.orEmpty()
        val avchd = v.takeIf { sub(private, "AVCHD") != null }?.find("PRIVATE", "AVCHD", "BDMV", "STREAM")?.let { listOf(Place(v, it, emptyMap())) }.orEmpty()
        xavc + photos + mp4 + avchd
    }

    override fun list(): Flow<Batch> = flow {
        val todo = on(Priority.BROWSE) { places() }
        Trace.add("Carpetas: " + todo.joinToString { it.dir.name })
        var total = 0
        var handle = 0
        for (p in todo) {
            val shots = on(Priority.BROWSE) {
                p.volume.list(p.dir).filter { !it.dir && it.size > 0 && !it.name.startsWith(".") }.mapNotNull { n ->
                    val kind = kindOf(0, n.name)
                    if (kind == Kind.OTHER) return@mapNotNull null
                    val h = ++handle
                    synchronized(items) { items[h] = Item(p.volume, n, p.covers[n.name.substringBeforeLast('.').uppercase()]) }
                    Shot(h, n.name, n.size, 0, 0, n.time, kind)
                }
            }
            total += shots.size
            if (model == GENERIC) shots.firstOrNull { it.kind != Kind.VIDEO }?.let { s ->
                val head = peek(s, 0, minOf(64 * 1024L, s.size).toInt())
                head?.let { Exif.parse(it)?.model }?.let { model = it; Trace.add("Modelo según las fotos: $it") }
            }
            emit(Batch(shots, total, total))
        }
        Trace.add("Listado: $total archivos")
    }

    private fun item(shot: Shot): Item = synchronized(items) { items[shot.handle] }?.takeIf { it.node.name == shot.name && it.node.size == shot.size } ?: throw MovedError()

    private fun bytes(v: Volume, n: Node, offset: Long, size: Int) = MemorySink().also { v.read(n, offset, size.toLong(), it) }.bytes

    override suspend fun thumb(shot: Shot): ByteArray? = on(Priority.BROWSE) {
        val i = item(shot)
        if (shot.kind == Kind.VIDEO) return@on i.cover?.let { bytes(i.volume, it, 0, it.size.toInt()) }
        val head = bytes(i.volume, i.node, 0, minOf(64 * 1024L, shot.size).toInt())
        val t = Exif.parse(head)?.thumb ?: return@on null
        if (t.offset + t.size <= head.size) head.copyOfRange(t.offset.toInt(), t.offset.toInt() + t.size) else bytes(i.volume, i.node, t.offset, t.size)
    }

    override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Priority): ByteArray? {
        if (offset + size > shot.size) return null
        return on(priority) { item(shot).let { bytes(it.volume, it.node, offset, size) } }
    }

    override suspend fun fetch(shot: Shot, sink: Sink, priority: Priority) {
        sink.begin(shot.size)
        var at = 0L
        // Por tramos: se puede parar en seco y las miniaturas se cuelan entre medias.
        while (at < shot.size) {
            currentCoroutineContext().ensureActive()
            val want = minOf(SLICE, shot.size - at)
            on(priority) {
                item(shot).let { i ->
                    i.volume.read(i.node, at, want, object : Sink {
                        override fun write(buf: ByteArray, off: Int, len: Int) = try { sink.write(buf, off, len) } catch (e: Exception) { throw SinkError(e) }
                    })
                }
            }
            at += want
        }
    }

    override suspend fun ping() {}

    override fun close() {
        state.value = false
        lane.close()
        pipe.close()
    }

    companion object {
        private const val SLICE = 4L * 1024 * 1024
        private const val GENERIC = "Cámara Sony"

        /** Bloqueante: monta lo que haya en la cámara y se queda con lo que tenga fotos. */
        fun open(pipe: UsbPipe): DiskSource {
            try {
                val disks = ScsiDisk.all(pipe)
                if (disks.isEmpty()) throw IOException("La cámara no tiene tarjeta, o no está lista todavía")
                val found = disks.mapNotNull { d -> Volume.mount(d).also { if (it == null) Trace.add("Unidad sin formato conocido") } }
                val cards = found.filter { v -> v.list(v.root).any { it.dir && it.name.uppercase() in setOf("DCIM", "PRIVATE", "MP_ROOT") } }
                if (cards.isEmpty()) throw IOException(if (found.isEmpty()) "No reconozco el formato de la tarjeta" else "La tarjeta no tiene fotos")
                return DiskSource(pipe, cards, GENERIC)
            } catch (e: Throwable) {
                Trace.add("No se ha podido leer la tarjeta: ${e.message}")
                pipe.close()
                throw if (e is RuntimeException) BadReply(e) else e
            }
        }
    }
}
