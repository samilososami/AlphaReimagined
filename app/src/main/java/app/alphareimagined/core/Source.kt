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
    /** Tamaño de bloque con el que se leen los trozos sueltos. */
    val grain: Int get() = 0
    /**
     * Lo leído a trozos con bloques de [grain] ha llegado mal. true si queda otra manera de intentarlo; si no,
     * a partir de ahora los archivos se piden enteros y [canPeek] pasa a false.
     */
    fun doubt(grain: Int): Boolean = false
    /** Un archivo descargado a trozos ha llegado mal: a partir de ahora, enteros. */
    fun distrust() {}
    val alive: StateFlow<Boolean>
    /** Aviso para el usuario sobre lo que esta cámara no permite. */
    val limit: String? get() = null
    /** La cámara solo enseña lo marcado en ella, pero se le puede pedir la tarjeta entera. */
    val pickedOnly: Boolean get() = false
    suspend fun wholeCard(): Boolean = false
    /** Si esta conexión permite borrar de la tarjeta. */
    val canDelete: Boolean get() = false
    /** Borra de la tarjeta y va diciendo cuántas lleva. Devuelve las claves de las que ya no están. */
    suspend fun delete(shots: List<Shot>, step: (Int) -> Unit = {}): Set<String> = throw Told(say.cannotDelete)
    /** Despedida ordenada antes de cerrar. */
    suspend fun leave() {}
    fun list(): Flow<Batch>
    suspend fun thumb(shot: Shot, priority: Priority = Priority.BROWSE): Mini?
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
    @Volatile override var grain = if (link == Link.WIFI) 128 * 1024 else SLICE; private set
    @Volatile private var trusted = true
    override val alive: StateFlow<Boolean> = state
    override val model get() = client.model
    override val canPeek get() = trusted && client.canPeek

    @Synchronized override fun distrust() {
        if (trusted && client.canPeek) Trace.add("Partial reads are not reliable on this camera: whole files from now on")
        trusted = false
    }

    @Synchronized override fun doubt(grain: Int): Boolean {
        // Otra foto ha llegado antes a la misma conclusión: se reintenta con lo que se decidió entonces.
        if (grain != this.grain) return canPeek
        if (grain > FINEST) { this.grain = FINEST; Trace.add("Partial reads look wrong: trying blocks of $FINEST"); return true }
        distrust()
        return false
    }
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

    override suspend fun thumb(shot: Shot, priority: Priority): Mini? = on(priority) {
        val t = client.thumb(shot.handle) ?: return@on null
        // La miniatura propia de Sony ya viene girada; la estándar, no: el giro está al principio del archivo.
        if (t.upright || shot.kind == Kind.VIDEO || !canPeek) return@on Mini(t.bytes)
        val head = try { client.partial(shot.handle, 0, minOf(4096L, shot.size).toInt()) } catch (_: PtpError) { null }
        Mini(t.bytes, head?.let(Exif::parse)?.meta?.orientation ?: 1)
    }

    override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Priority): ByteArray? {
        val out = ByteArray(size)
        var at = 0
        // En bloques que nunca cruzan un múltiplo de [grain]: leer a caballo entre dos es donde fallan las cámaras.
        while (at < size) {
            if (!canPeek) return null
            val g = grain
            val want = minOf(size - at, g - ((offset + at) % g).toInt())
            val part = on(priority) { try { client.partial(shot.handle, offset + at, want) } catch (_: PtpError) { null } }
            if (part == null || part.isEmpty()) return null
            val n = minOf(part.size, want)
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
            // Como la app oficial: siempre bloques enteros, desde posiciones redondas.
            while (at < shot.size) {
                currentCoroutineContext().ensureActive()
                val due = minOf(SLICE.toLong(), shot.size - at).toInt()
                val part = on(priority) { client.partial(shot.handle, at, due, sink::coming) }
                if (part == null) { if (at == 0L) break else throw IOException("the camera sent no data") }
                if (part.size < due) throw SuspectError("block at $at: ${part.size} of $due bytes")
                try { sink.write(part, 0, due) } catch (e: Exception) { throw SinkError(e) }
                at += due
            }
            if (at > 0) return
        }
        on(priority) { client.fetch(shot.handle, sink) }
    }

    override val canDelete get() = client.canDelete

    override suspend fun delete(shots: List<Shot>, step: (Int) -> Unit): Set<String> {
        val gone = HashSet<String>()
        var refused = 0
        for ((i, s) in shots.withIndex()) {
            currentCoroutineContext().ensureActive()
            try {
                on(Priority.FETCH) {
                    // Los números cambian al reconectar: se borra lo que se ve, no lo que se recuerda.
                    val now = client.info(s.handle)
                    if (now !is PtpClient.File || now.shot.key != s.key) throw MovedError()
                    client.delete(s.handle)
                }
                gone += s.key
            } catch (e: CameraError) {
                Trace.add("${s.name}: not deleted, ${e.message}")
                // Si se niega con las primeras, se negará con todas.
                if (++refused >= 3 && gone.isEmpty()) throw Told(say.cannotDelete, e)
            }
            step(i + 1)
        }
        return gone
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
        private const val FINEST = 32 * 1024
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
