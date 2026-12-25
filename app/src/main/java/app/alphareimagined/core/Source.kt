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
    fun list(): Flow<Batch>
    suspend fun thumb(shot: Shot): ByteArray?
    suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Priority = Priority.BROWSE): ByteArray?
    /** Descarga completa. [sink] recibe los bytes según llegan. */
    suspend fun fetch(shot: Shot, sink: Sink, priority: Priority = Priority.FETCH)
    suspend fun ping()
}

class PtpSource private constructor(
    private val client: PtpClient,
    private val lane: Lane,
    override val link: Link,
) : CameraSource {
    private val state = MutableStateFlow(true)
    override val alive: StateFlow<Boolean> = state
    override val model get() = client.model
    // Por Wi-Fi las Sony anuncian la lectura parcial pero responden InvalidObjectHandle.
    @Volatile override var canPeek = link == Link.USB && Op.PARTIAL in client.operations; private set

    private suspend fun <T> on(p: Priority, block: () -> T): T = lane.run(p) {
        try {
            block()
        } catch (e: PtpError) {
            throw e
        } catch (e: SinkError) {
            throw e
        } catch (e: IOException) {
            state.value = false
            throw e
        } catch (e: RuntimeException) {
            // Datos que no encajan con el estándar: falla esa petición, no la conexión.
            throw BadReply(e)
        }
    }

    override fun list(): Flow<Batch> = flow {
        val queue = ArrayDeque(on(Priority.BROWSE) { client.handles() })
        val seen = HashSet(queue)
        var total = queue.size
        var done = 0
        emit(Batch(emptyList(), 0, total))
        while (queue.isNotEmpty()) {
            val chunk = List(minOf(CHUNK, queue.size)) { queue.removeFirst() }
            val entries = on(Priority.BROWSE) {
                chunk.mapNotNull { h -> try { client.info(h) } catch (_: PtpError) { null } catch (_: RuntimeException) { null } }
            }
            // Algunos cuerpos listan solo la raíz: bajamos nosotros por las carpetas.
            for (f in entries.filterIsInstance<PtpClient.Folder>()) {
                val kids = on(Priority.BROWSE) { try { client.children(f.handle) } catch (_: PtpError) { emptyList() } }
                    .filter { seen.add(it) }
                queue.addAll(kids.asReversed()); total += kids.size
            }
            done += chunk.size
            emit(Batch(entries.filterIsInstance<PtpClient.File>().map { it.shot }.filter { it.kind != Kind.OTHER }, done, total))
        }
    }

    override suspend fun thumb(shot: Shot) = on(Priority.BROWSE) { client.thumb(shot.handle) }

    override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Priority): ByteArray? {
        if (!canPeek || offset > UINT_MAX) return null
        return on(priority) {
            try {
                MemorySink().also { client.partial(shot.handle, offset, size, it) }.bytes.takeIf { it.isNotEmpty() }
            } catch (e: PtpError) {
                if (offset == 0L) canPeek = false
                null
            }
        }
    }

    override suspend fun fetch(shot: Shot, sink: Sink, priority: Priority) {
        // Tras reconectar, el mismo handle podría apuntar a otra foto.
        on(priority) {
            val now = client.info(shot.handle)
            if (now !is PtpClient.File || now.shot.key != shot.key) throw MovedError()
        }
        if (canPeek && shot.size in SLICED..UINT_MAX) {
            sink.begin(shot.size)
            var at = 0L
            while (at < shot.size) {
                currentCoroutineContext().ensureActive()
                val want = minOf(SLICE.toLong(), shot.size - at).toInt()
                var got = 0
                on(priority) {
                    client.partial(shot.handle, at, want, object : Sink {
                        override fun write(buf: ByteArray, off: Int, len: Int) { sink.write(buf, off, len); got += len }
                    })
                }
                if (got <= 0) throw IOException("La cámara ha dejado de enviar datos")
                at += got
            }
        } else on(priority) { client.fetch(shot.handle, sink) }
    }

    override suspend fun ping() = on(Priority.IDLE) { client.ping() }

    override fun close() {
        state.value = false
        lane.close()
        client.close()
    }

    companion object {
        private const val CHUNK = 12
        private const val SLICE = 4 * 1024 * 1024
        private const val SLICED = 48L * 1024 * 1024
        private const val UINT_MAX = 0xFFFFFFFFL

        /** Bloqueante: abre sesión y averigua qué cámara es. */
        fun open(link: Link, transport: PtpTransport): PtpSource {
            val client = PtpClient(transport)
            try {
                client.open()
            } catch (e: Throwable) {
                transport.close()
                throw if (e is RuntimeException) BadReply(e) else e
            }
            return PtpSource(client, Lane("ptp"), link)
        }
    }
}

class BadReply(cause: Throwable) : IOException("La cámara ha respondido algo que no entiendo", cause)

class MovedError : IOException("La tarjeta ha cambiado. Vuelve a conectar la cámara.")
