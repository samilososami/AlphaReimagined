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
import kotlinx.coroutines.withTimeoutOrNull

/** Miniatura tal y como viene de la cámara. [turn] es el giro EXIF que aún le falta. */
class Mini(val bytes: ByteArray, val turn: Int = 1)

data class Batch(val shots: List<Shot>, val seen: Int, val total: Int)

/** Una cámara conectada, da igual por dónde y con qué protocolo. */
interface CameraSource : Closeable {
    val link: Link
    val model: String
    /** true si puede leer trozos sueltos de un archivo: da metadatos y vistas nítidas al momento. */
    val canPeek: Boolean
    val alive: StateFlow<Boolean>
    /** Aviso para el usuario sobre lo que esta cámara no permite. */
    val limit: String? get() = null
    /** La cámara solo enseña lo marcado en ella, pero se le puede pedir la tarjeta entera. */
    val pickedOnly: Boolean get() = false
    suspend fun wholeCard(): Boolean = false
    /** Despedida ordenada antes de cerrar. */
    suspend fun leave() {}
    fun list(): Flow<Batch>
    suspend fun thumb(shot: Shot): Mini?
    /** Exactamente [size] bytes, o null si no se puede. */
    suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Priority = Priority.BROWSE): ByteArray?
    /** Descarga completa. [sink] recibe los bytes según llegan. */
    suspend fun fetch(shot: Shot, sink: Sink, priority: Priority = Priority.FETCH)
    suspend fun ping()
}

class PtpSource private constructor(
    private val client: PtpClient,
    private val lane: Lane,
    override val link: Link,
    private var shelf: Shelf,
) : CameraSource {
    private val state = MutableStateFlow(true)
    @Volatile private var short = false
    override val alive: StateFlow<Boolean> = state
    override val model get() = client.model
    override val canPeek get() = client.canPeek
    override val pickedOnly get() = shelf == Shelf.PICKED

    private suspend fun <T> on(p: Priority, block: () -> T): T = lane.run(p) {
        try {
            block()
        } catch (e: CameraError) {
            throw e
        } catch (e: SinkError) {
            throw e
        } catch (e: IOException) {
            Trace.add("Connection lost: ${e.javaClass.simpleName} ${e.message}")
            state.value = false
            throw e
        } catch (e: RuntimeException) {
            // Datos que no encajan con el estándar: falla esa petición, no la conexión.
            throw BadReply(e)
        }
    }

    override fun list(): Flow<Batch> = flow {
        val queue = ArrayDeque(on(Priority.BROWSE) { client.roots() })
        val seen = HashSet(queue)
        var total = queue.size
        var done = 0
        var bad = 0
        emit(Batch(emptyList(), 0, total))
        while (queue.isNotEmpty()) {
            val chunk = List(minOf(CHUNK, queue.size)) { queue.removeFirst() }
            val shots = ArrayList<Shot>()
            val folders = ArrayList<PtpClient.Ref>()
            on(Priority.BROWSE) {
                for (ref in chunk) try {
                    when (val e = client.info(ref.handle)) {
                        is PtpClient.File -> if (e.shot.kind != Kind.OTHER) shots += e.shot
                        PtpClient.Folder -> folders += ref
                    }
                } catch (_: PtpError) {
                    bad++
                } catch (e: RuntimeException) {
                    if (bad++ == 0) Trace.add("Unreadable entry: $e")
                }
            }
            // Si la cámara solo lista un nivel, bajamos nosotros; la carpeta más reciente, primero.
            for (f in folders.asReversed()) {
                val kids = on(Priority.BROWSE) { client.children(f) }.filter { seen.add(it) }
                queue.addAll(0, kids); total += kids.size
            }
            done += chunk.size
            emit(Batch(shots, done, total))
        }
        Trace.add("Listed $done objects, $bad unreadable")
    }

    override suspend fun wholeCard(): Boolean = on(Priority.OPEN) { client.wholeCard() }.also { if (it) shelf = Shelf.CARD }

    override suspend fun thumb(shot: Shot): Mini? = on(Priority.BROWSE) {
        val t = client.thumb(shot.handle) ?: return@on null
        // La miniatura propia de Sony ya viene girada; la estándar, no: el giro está al principio del archivo.
        if (t.upright || shot.kind == Kind.VIDEO || !canPeek) return@on Mini(t.bytes)
        val head = MemorySink()
        val ok = try { client.partial(shot.handle, 0, minOf(4096L, shot.size).toInt(), head) } catch (_: PtpError) { false }
        Mini(t.bytes, if (ok) Exif.parse(head.bytes)?.meta?.orientation ?: 1 else 1)
    }

    override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Priority): ByteArray? {
        val out = ByteArray(size)
        var at = 0
        // Por Wi-Fi la cámara entrega lo que le cabe, no lo que se le pide: hay que insistir hasta tenerlo todo.
        while (at < size) {
            if (!canPeek) return null
            val m = MemorySink()
            val part = on(priority) { try { if (client.partial(shot.handle, offset + at, size - at, m)) m.bytes else null } catch (_: PtpError) { null } }
            if (part == null || part.isEmpty()) return null
            if (part.size < size - at && !short) { short = true; Trace.add("Partial reads come in pieces: asked ${size - at}, got ${part.size}") }
            val n = minOf(part.size, size - at)
            part.copyInto(out, at, 0, n); at += n
        }
        return out
    }

    override suspend fun fetch(shot: Shot, sink: Sink, priority: Priority) {
        // Tras reconectar, el mismo handle podría apuntar a otra foto.
        on(priority) {
            val now = client.info(shot.handle)
            if (now !is PtpClient.File || now.shot.key != shot.key) throw MovedError()
        }
        // A trozos se puede parar en seco; por cable solo compensa en los archivos grandes.
        if (canPeek && shot.size > (if (link == Link.WIFI) SLICE.toLong() else SLICED) && shot.size != UINT_MAX) {
            sink.begin(shot.size)
            var at = 0L
            while (at < shot.size) {
                currentCoroutineContext().ensureActive()
                val want = minOf(SLICE.toLong(), shot.size - at).toInt()
                var got = 0
                val ok = on(priority) {
                    client.partial(shot.handle, at, want, object : Sink {
                        override fun write(buf: ByteArray, off: Int, len: Int) { sink.write(buf, off, len); got += len }
                    })
                }
                if (!ok && at == 0L) break
                if (got <= 0) throw IOException("the camera sent no data")
                at += got
            }
            if (at > 0) return
        }
        on(priority) { client.fetch(shot.handle, sink) }
    }

    override suspend fun ping() = on(Priority.IDLE) { client.ping() }

    override suspend fun leave() { withTimeoutOrNull(2500) { runCatching { on(Priority.OPEN) { client.leave() } } } }

    override fun close() {
        state.value = false
        lane.close()
        client.close()
    }

    companion object {
        private const val CHUNK = 12
        private const val SLICE = 3 * 1024 * 1024
        private const val SLICED = 48L * 1024 * 1024
        private const val UINT_MAX = 0xFFFFFFFFL

        /**
         * Bloqueante: abre sesión, averigua qué cámara es y consigue que enseñe la tarjeta.
         * Con [contents] se pide la sesión de transferencia de Sony; sin él, una PTP corriente.
         */
        fun open(link: Link, transport: PtpTransport, contents: Boolean = link == Link.WIFI): PtpSource {
            val client = PtpClient(transport)
            try {
                client.open(contents)
                val shelf = client.reveal() ?: throw NoStoreError(if (link == Link.WIFI) say.noStoreWifi else say.noStoreUsb)
                return PtpSource(client, Lane("ptp"), link, shelf)
            } catch (e: Throwable) {
                Trace.add("Session not usable: ${e.message ?: e}")
                // Se despide para que la cámara quede libre y se pueda volver a entrar enseguida.
                if (e is NoStoreError) runCatching { client.leave() }
                transport.close()
                throw if (e is RuntimeException) BadReply(e) else e
            }
        }
    }
}

class BadReply(cause: Throwable) : CameraError(say.badReply, cause)

class MovedError : CameraError(say.cardChanged)
