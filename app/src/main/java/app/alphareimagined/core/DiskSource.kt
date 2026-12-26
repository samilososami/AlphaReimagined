package app.alphareimagined.core

import app.alphareimagined.core.Lane.Priority
import java.io.Closeable
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/** La tarjeta de la cámara vista como un disco, con ella en «Almac.masivo» o en «Automático». */
class DiskSource private constructor(private val cable: Closeable, private val stores: List<Store>, name: String) : CameraSource {
    private class Item(val store: Store, val node: Node, val cover: Node?, val place: Place)

    private val lane = Lane("disk")
    private val state = MutableStateFlow(true)
    private val items = HashMap<Int, Item>()
    override val link = Link.USB
    override val alive: StateFlow<Boolean> = state
    override val canPeek = true
    private var found = name
    override val model get() = found.ifEmpty { say.genericCamera }

    private suspend fun <T> on(p: Priority, block: () -> T): T = lane.run(p) {
        try {
            block()
        } catch (e: SinkError) {
            throw e
        } catch (e: IOException) {
            Trace.add("Card read failed: ${e.message}")
            state.value = false
            throw e
        } catch (e: RuntimeException) {
            throw BadReply(e)
        }
    }

    private class Place(val store: Store, val dir: Node, val covers: Map<String, Node>, val shelf: Node? = null)

    /** Dónde guarda Sony cada cosa: fotos en DCIM, vídeo XAVC en M4ROOT y AVCHD en BDMV. */
    private fun places(): List<Place> = stores.flatMap { v ->
        val top = v.list(v.root)
        fun sub(from: List<Node>, name: String) = from.firstOrNull { it.dir && it.name.equals(name, true) }
        fun List<Node>.at(name: String) = sub(this, name)?.let { v.list(it) }.orEmpty()
        val dcim = sub(top, "DCIM")?.let { v.list(it) } ?: top.takeIf { v.root.name.equals("DCIM", true) }.orEmpty()
        val photos = dcim.filter { it.dir }.sortedByDescending { it.name }.map { Place(v, it, emptyMap()) }
        val mp4 = top.at("MP_ROOT").filter { it.dir }.map { Place(v, it, emptyMap()) }
        val private = top.at("PRIVATE")
        val m4 = private.at("M4ROOT")
        val shelf = sub(m4, "THMBNL")
        val covers = m4.at("THMBNL").associateBy { it.name.substringBeforeLast('.').dropLast(3).uppercase() }
        val xavc = sub(m4, "CLIP")?.let { listOf(Place(v, it, covers, shelf)) }.orEmpty()
        val avchd = sub(private.at("AVCHD").at("BDMV"), "STREAM")?.let { listOf(Place(v, it, emptyMap())) }.orEmpty()
        xavc + photos + mp4 + avchd
    }

    override fun list(): Flow<Batch> = flow {
        val todo = on(Priority.BROWSE) { places() }
        Trace.add("Folders: " + todo.joinToString { it.dir.name })
        var total = 0
        var handle = 0
        for (p in todo) {
            val shots = on(Priority.BROWSE) {
                p.store.list(p.dir).filter { !it.dir && it.size > 0 && !it.name.startsWith(".") }.mapNotNull { n ->
                    val kind = kindOf(0, n.name)
                    if (kind == Kind.OTHER) return@mapNotNull null
                    val h = ++handle
                    synchronized(items) { items[h] = Item(p.store, n, p.covers[n.name.substringBeforeLast('.').uppercase()], p) }
                    Shot(h, n.name, n.size, 0, 0, n.time, kind)
                }
            }
            total += shots.size
            if (found.isEmpty()) shots.firstOrNull { it.kind != Kind.VIDEO }?.let { s ->
                val head = peek(s, 0, minOf(64 * 1024L, s.size).toInt())
                head?.let { Exif.parse(it)?.model }?.let { found = it; Trace.add("Model found in the photos: $it") }
            }
            emit(Batch(shots, total, total))
        }
        Trace.add("Listed $total files")
    }

    private fun item(shot: Shot): Item = synchronized(items) { items[shot.handle] }?.takeIf { it.node.name == shot.name && it.node.size == shot.size } ?: throw MovedError()

    private fun bytes(v: Store, n: Node, offset: Long, size: Int) = MemorySink().also { v.read(n, offset, size.toLong(), it) }.bytes

    override suspend fun thumb(shot: Shot, priority: Priority): Mini? = on(priority) {
        val i = item(shot)
        if (shot.kind == Kind.VIDEO) return@on i.cover?.let { Mini(bytes(i.store, it, 0, it.size.toInt())) }
        val head = bytes(i.store, i.node, 0, minOf(64 * 1024L, shot.size).toInt())
        val e = Exif.parse(head) ?: return@on null
        val t = e.thumb ?: return@on null
        Mini(if (t.offset + t.size <= head.size) head.copyOfRange(t.offset.toInt(), t.offset.toInt() + t.size) else bytes(i.store, i.node, t.offset, t.size), e.meta.orientation)
    }

    override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Priority): ByteArray? {
        if (offset + size > shot.size) return null
        return on(priority) { item(shot).let { bytes(it.store, it.node, offset, size) } }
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
                    i.store.read(i.node, at, want, object : Sink {
                        override fun write(buf: ByteArray, off: Int, len: Int) = try { sink.write(buf, off, len) } catch (e: Exception) { throw SinkError(e) }
                    })
                }
            }
            at += want
        }
    }

    override val canDelete get() = stores.all { it.erasable }

    override suspend fun delete(shots: List<Shot>, step: (Int) -> Unit): Set<String> {
        val gone = HashSet<String>()
        var done = 0
        val mine = shots.mapNotNull { s -> synchronized(items) { items[s.handle] }?.takeIf { it.node.name == s.name && it.node.size == s.size }?.let { s to it } }
        for ((place, list) in mine.groupBy { it.second.place }) for (part in list.chunked(PART)) {
            currentCoroutineContext().ensureActive()
            // La tanda entera de una vez: a medias no se deja, aunque se cancele.
            on(Priority.FETCH) {
                val erased = place.store.erase(place.dir, part.map { it.second.node }).toHashSet()
                for ((s, i) in part) if (i.node in erased) gone += s.key
                // Los vídeos llevan al lado su ficha y, en otra carpeta, su carátula. Sin el vídeo no pintan nada.
                val clips = part.filter { (s, i) -> s.kind == Kind.VIDEO && i.node in erased }
                if (clips.isNotEmpty()) runCatching {
                    val stems = clips.mapTo(HashSet()) { it.first.name.substringBeforeLast('.').uppercase() }
                    val notes = place.store.list(place.dir).filter { n -> !n.dir && n.name.endsWith(".XML", true) && n.name.uppercase().removeSuffix(".XML").dropLast(3) in stems }
                    if (notes.isNotEmpty()) place.store.erase(place.dir, notes)
                    val covers = clips.mapNotNull { it.second.cover }
                    if (place.shelf != null && covers.isNotEmpty()) place.store.erase(place.shelf, covers)
                }.onFailure { if (it is BulkError && it.gone) throw it; Trace.add("Leftovers of the clips not removed: ${it.message}") }
            }
            done += part.size
            step(done)
        }
        synchronized(items) { items.entries.removeAll { (_, i) -> mine.any { (s, m) -> m === i && s.key in gone } } }
        Trace.add("Deleted ${gone.size} of ${shots.size} files from the card")
        return gone
    }

    override suspend fun ping() {}

    override fun close() {
        state.value = false
        lane.close()
        runCatching { cable.close() }
    }

    companion object {
        private const val SLICE = 4L * 1024 * 1024
        /** Archivos que se borran de una vez: bastantes para ir rápido, pocos para poder parar. */
        private const val PART = 40
        /** Por debajo es la memoria interna de la cámara, donde solo hay programas de Sony. */
        private const val SMALL = 1L shl 30
        private val PLACES = setOf("DCIM", "PRIVATE", "MP_ROOT")

        fun hasPhotos(s: Store) = s.root.name.equals("DCIM", true) || s.list(s.root).any { it.dir && it.name.uppercase() in PLACES }

        /** Una tarjeta que ya sabe leer otro, como la que ha montado Android. */
        fun of(store: Store, cable: Closeable) = DiskSource(cable, listOf(store), "")

        /** Bloqueante: monta lo que haya en la cámara y se queda con lo que tenga fotos. */
        fun open(pipe: UsbPipe, known: Reach = Reach(), learn: (Reach) -> Unit = {}): DiskSource {
            try {
                val bulk = Bulk(pipe, known, learn)
                val units = bulk.units()
                Trace.add("USB mass storage, $units units, packets of ${pipe.packetSize}")
                val cards = ArrayList<Store>()
                var why: IOException? = null
                var disks = 0
                // De una en una: si una falla, no se lleva por delante a la que tiene las fotos.
                for (unit in 0 until units) try {
                    val disk = ScsiDisk.open(bulk, unit) ?: continue
                    disks++
                    if (cards.isNotEmpty() && disk.sectors * disk.sector < SMALL) { Trace.add("LUN $unit: skipped, internal memory"); continue }
                    val volume = Volume.mount(disk)
                    when {
                        volume == null -> { Trace.add("LUN $unit: unknown format"); why = why ?: Told(say.cardUnknownFormat) }
                        hasPhotos(volume) -> { Trace.add("LUN $unit: ${volume.kind}, has photos"); cards += volume }
                        else -> { Trace.add("LUN $unit: ${volume.kind}, no photos"); why = why ?: Told(say.cardEmpty) }
                    }
                } catch (e: IOException) {
                    Trace.add("LUN $unit: ${e.message}")
                    if (e is BulkError && e.gone) throw e
                    why = e
                    bulk.recover(1)
                }
                if (cards.isEmpty()) throw why ?: Told(if (disks == 0) say.noCard else say.cardEmpty)
                return DiskSource(pipe, cards, "")
            } catch (e: Throwable) {
                Trace.add("The card could not be read directly: ${e.message ?: e}")
                pipe.close()
                throw if (e is RuntimeException) BadReply(e) else e
            }
        }
    }
}
