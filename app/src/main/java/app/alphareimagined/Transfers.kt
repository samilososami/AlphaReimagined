package app.alphareimagined

import app.alphareimagined.data.Squeeze
import app.alphareimagined.core.Kind
import app.alphareimagined.core.SuspectError
import app.alphareimagined.core.Trace
import app.alphareimagined.core.Inspector
import android.content.Intent
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.content.ContextCompat
import app.alphareimagined.core.Told
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import app.alphareimagined.core.Link
import app.alphareimagined.core.MovedError
import app.alphareimagined.core.Pump
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Sink
import app.alphareimagined.core.SinkError
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Transfer(
    val items: List<Shot>,
    val link: Link,
    val index: Int = 0,
    val saved: List<String> = emptyList(),
    val skipped: Int = 0,
    val failed: List<Pair<Shot, String>> = emptyList(),
    val bytes: Long = 0,
    val itemBytes: Long = 0,
    val itemTotal: Long = 0,
    val total: Long = 0,
    /** Bytes por segundo, suavizados. */
    val speed: Double = 0.0,
    val state: State = State.RUNNING,
    val error: String? = null,
    /** Calidad con la que se guardan los JPG de esta descarga. */
    val quality: Int = Squeeze.ORIGINAL,
) {
    enum class State { RUNNING, RECONNECTING, STOPPING, DONE, STOPPED }

    val active get() = state == State.RUNNING || state == State.RECONNECTING || state == State.STOPPING
    val current get() = items.getOrNull(index)
    val itemFraction get() = if (itemTotal > 0) (itemBytes.toFloat() / itemTotal).coerceIn(0f, 1f) else 0f
    val fraction: Float
        get() = when {
            state == State.DONE -> 1f
            total > 0 -> ((bytes + itemBytes).toFloat() / total).coerceIn(0f, 1f)
            items.isEmpty() -> 0f
            else -> (index + itemFraction) / items.size
        }
    val secondsLeft get() = if (speed > 1000 && total > 0) ((total - bytes - itemBytes) / speed).toLong().coerceAtLeast(0) else null
}

/** Cola de descargas. Vive fuera de las pantallas para seguir en segundo plano. */
class Transfers(private val hub: Hub) {
    private val state = MutableStateFlow<Transfer?>(null)
    val flow: StateFlow<Transfer?> = state
    /** Solo si hay descarga en marcha: quien no pinta el progreso no debe redibujarse con cada avance. */
    val active: StateFlow<Boolean> = state.map { it?.active == true }.stateIn(hub.scope, SharingStarted.Eagerly, false)
    private var job: Job? = null

    fun start(shots: List<Shot>) {
        if (state.value?.active == true || shots.isEmpty()) return
        val link = hub.source?.link ?: return
        state.value = Transfer(shots, link, total = if (shots.all { it.size > 0 }) shots.sumOf { it.size } else 0, quality = if (shots.any { it.kind == Kind.JPEG }) hub.prefs.now.quality else Squeeze.ORIGINAL)
        ContextCompat.startForegroundService(hub.app, Intent(hub.app, TransferService::class.java))
        job = hub.scope.launch { run(shots, link) }
    }

    /** Termina el archivo en curso y para. */
    fun stop() = state.update { it?.takeIf { t -> t.state == Transfer.State.RUNNING }?.copy(state = Transfer.State.STOPPING) ?: it }

    /** Corta en seco. Por Wi-Fi eso obliga a rehacer la conexión. */
    fun abort() {
        val t = state.value ?: return
        job?.cancel()
        state.value = t.copy(state = Transfer.State.STOPPED)
        val left = t.itemTotal - t.itemBytes
        if (hub.source?.canPeek != true && left > 20_000_000) hub.heal(t.link)
    }

    /** Se va la cámara porque lo ha pedido el usuario: se corta sin intentar volver. */
    fun drop() { if (state.value?.active == true) { job?.cancel(); state.value = null } }

    fun dismiss() { if (state.value?.active != true) state.value = null }

    private suspend fun run(shots: List<Shot>, link: Link) {
        val start = SystemClock.elapsedRealtime()
        carried = 0
        try { copyAll(shots, link) } finally {
            val s = (SystemClock.elapsedRealtime() - start) / 1000.0
            if (carried > 0 && s > 0) Trace.add("Copied ${state.value?.saved?.size ?: 0} files over ${link.name}, ${carried / 1_000_000} MB in ${s.toInt()} s, %.1f MB/s".format(carried / 1e6 / s))
        }
    }

    private suspend fun copyAll(shots: List<Shot>, link: Link) {
        var remap: Map<String, Shot>? = null
        for ((i, original) in shots.withIndex()) {
            if (state.value?.state == Transfer.State.STOPPING) return finish(Transfer.State.STOPPED)
            state.update { it?.copy(index = i, itemBytes = 0, itemTotal = original.size) }
            if (hub.prefs.now.skipDuplicates && hub.saved.value[original.key]?.startsWith(ASIDE) == false) {
                state.update { it?.copy(skipped = it.skipped + 1, bytes = it.bytes + original.size) }
                continue
            }
            var shot = remap?.get(original.key) ?: original
            var tries = 0
            while (true) {
                try {
                    val uri = copy(shot, original)
                    state.update { it?.copy(saved = it.saved + uri, bytes = it.bytes + original.size, itemBytes = 0) }
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SuspectError) {
                    Trace.add("${original.name}: ${e.why}. Requesting it again")
                    hub.source?.distrust()
                    if (++tries >= 4) { fail(original, e.message); break }
                } catch (e: SinkError) {
                    val full = generateSequence<Throwable>(e) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }
                    if (full) return finish(Transfer.State.STOPPED, say.phoneFull)
                    fail(original, e.explain(say.unknownError)); break
                } catch (e: MovedError) {
                    // Los handles han cambiado al reconectar: releemos la tarjeta una vez.
                    if (remap != null) { fail(original, e.message); break }
                    remap = relist()
                    shot = remap[original.key] ?: run { fail(original, say.notOnCard); null } ?: break
                } catch (e: Exception) {
                    if (hub.source?.alive?.value != true) {
                        state.update { it?.copy(state = Transfer.State.RECONNECTING, speed = 0.0, itemBytes = 0) }
                        if (!hub.reconnect(link)) return finish(Transfer.State.STOPPED, say.lostCamera)
                        state.update { it?.copy(state = Transfer.State.RUNNING) }
                    }
                    if (++tries >= 3) { fail(original, e.explain(say.unknownError)); break }
                }
            }
        }
        finish(Transfer.State.DONE)
    }

    private fun fail(shot: Shot, why: String?) =
        state.update { it?.copy(failed = it.failed + (shot to (why ?: say.unknownError)), bytes = it.bytes + shot.size, itemBytes = 0) }

    private fun finish(s: Transfer.State, error: String? = null) {
        state.update { it?.copy(state = s, error = error, speed = 0.0, itemBytes = 0) }
        if (s == Transfer.State.DONE && hub.prefs.now.releaseWifi && state.value?.link == Link.WIFI) hub.disconnect()
    }

    private suspend fun relist(): Map<String, Shot> {
        val out = HashMap<String, Shot>()
        hub.source?.list()?.collect { b -> b.shots.forEach { out[it.key] = it } }
        return out
    }

    /** Lo que ha venido de la cámara en esta descarga, para saber a qué velocidad ha ido. */
    @Volatile private var carried = 0L

    /** Suma de lo último que llegó de cada archivo sospechoso. */
    private val odd = HashMap<String, Long>()

    /** Copia [shot] y la apunta en el registro como [original]. */
    private suspend fun copy(shot: Shot, original: Shot): String = withContext(Dispatchers.IO) {
        val pending = try {
            hub.saver.open(shot, hub.prefs.now, hub.shelves.value.of(shot))
        } catch (e: Exception) {
            throw SinkError(e)
        }
        var whole: File? = null
        try {
            val look = Inspector(shot.kind)
            val quality = state.value?.quality ?: Squeeze.ORIGINAL
            val first = if (quality != Squeeze.ORIGINAL && shot.kind == Kind.JPEG && !shot.reduced) File.createTempFile("foto", ".jpg", hub.app.cacheDir) else null
            whole = first
            val into = first?.outputStream()?.buffered(1 shl 16) ?: pending.out
            // Escribir y repasar van por su lado: la cámara no espera a la memoria del móvil.
            val pump = Pump(object : Sink { override fun write(buf: ByteArray, off: Int, len: Int) { into.write(buf, off, len); look.feed(buf, off, len) } })
            val meter = Meter(shot, pump::write)
            val cached: File? = hub.images.hasFull(shot)
            try {
                if (cached != null) cached.inputStream().use { i ->
                    val b = ByteArray(256 * 1024)
                    while (true) { val n = i.read(b); if (n < 0) break; meter.write(b, 0, n) }
                } else (hub.source ?: throw Told(say.lostCamera)).fetch(shot, meter).also { carried += meter.got }
                try { pump.finish() } catch (e: Exception) { throw SinkError(e) }
            } finally { pump.close() }
            if (shot.size > 0 && meter.got != shot.size) throw Told(say.incomplete(shot.name))
            look.verdict()?.let { why ->
                // Si al pedirla otra vez llega idéntica, es que la foto es así en la tarjeta.
                if (odd.put(shot.key, look.checksum) != look.checksum) { cached?.delete(); throw SuspectError(why) }
            }
            if (first != null) {
                into.close()
                if (!Squeeze.jpeg(first, pending.out, quality)) first.inputStream().use { it.copyTo(pending.out, 1 shl 17) }
            }
            try { pending.commit() } catch (e: Exception) { throw SinkError(e) }
        } catch (e: Throwable) {
            pending.abort()
            throw e
        } finally {
            whole?.delete()
        }
        // Ya está en la galería: aunque se corte justo ahora hay que apuntarla, o se volvería a descargar.
        val was = hub.broken[original.key]
        if (was != null) hub.saver.replace(was, pending.uri, original.name)
        withContext(NonCancellable + Dispatchers.Main) { pending.uri.toString().also { hub.markSaved(original, it) } }
    }

    private inner class Meter(private val shot: Shot, private val to: (ByteArray, Int, Int) -> Unit) : Sink {
        var got = 0L
        private var expected = shot.size
        private var last = SystemClock.elapsedRealtime()
        private var lastBytes = 0L
        override fun begin(total: Long) { if (total > 0) expected = total }
        override fun coming(n: Int) = show(got + n)
        override fun write(buf: ByteArray, off: Int, len: Int) {
            to(buf, off, len)
            got += len
            show(got)
        }
        private fun show(got: Long) {
            val now = SystemClock.elapsedRealtime()
            if (now - last < 90 && got != expected) return
            val inst = (got - lastBytes) * 1000.0 / (now - last).coerceAtLeast(1)
            last = now; lastBytes = got
            state.update { it?.copy(itemBytes = got, itemTotal = expected, speed = if (it.speed == 0.0) inst else it.speed * .88 + inst * .12) }
        }
    }
}
