package app.alphareimagined

import app.alphareimagined.core.CameraSource
import app.alphareimagined.core.Exif
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Lane
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cómo está en el móvil una foto de la tarjeta. */
enum class Copy { NONE, SMALLER, WHOLE }

/** Un borrado, desde que se comprueban las copias hasta que se libera el sitio. */
data class Sweep(val total: Int, val checked: Int = 0, val done: Int = 0, val gone: Int = 0, val freed: Long = 0, val kept: Int = 0, val state: State = State.CHECKING, val error: String? = null, val alone: Int = 0) {
    enum class State { CHECKING, DELETING, DONE }
    val fraction get() = if (total == 0) 0f else if (state == State.CHECKING) 0f else done / total.toFloat()
}

/** Libera sitio en la tarjeta. Antes de borrar algo que se da por copiado, comprueba que la copia existe y está entera. */
class Sweeper(private val hub: Hub) {
    private val state = MutableStateFlow<Sweep?>(null)
    val flow: StateFlow<Sweep?> = state
    private var job: Job? = null

    /** Qué hay en el móvil de cada una, mirando el archivo y no solo lo apuntado. */
    suspend fun copies(shots: List<Shot>): Map<String, Copy> = withContext(Dispatchers.IO) {
        val saved = hub.saved.value
        val sizes = hub.saver.sizes(shots.mapNotNull { saved[it.key] }.distinct())
        shots.associate { s ->
            val n = saved[s.key]?.let { sizes[it] }
            s.key to when { n == null || n <= 0 -> Copy.NONE; s.size <= 0 || n == s.size -> Copy.WHOLE; else -> Copy.SMALLER }
        }
    }

    /** [partner] es el JPG de cada RAW que se borra por tenerlo: entonces se comprueba que está en la tarjeta. */
    fun start(shots: List<Shot>, onlyCopied: Boolean, partner: Map<Shot, Shot> = emptyMap()) {
        val source = hub.source ?: return
        if (job?.isActive == true || hub.transfers.active.value || shots.isEmpty()) return
        state.value = Sweep(shots.size)
        job = hub.scope.launch {
            hub.curator.stop()
            try {
                val paired = if (partner.isEmpty()) shots else paired(source, shots, partner)
                val go = if (onlyCopied) proven(paired) else paired
                val kept = paired.size - go.size
                state.update { it?.copy(total = go.size, kept = kept, alone = shots.size - paired.size, state = Sweep.State.DELETING) }
                if (go.isNotEmpty()) {
                    val gone = withContext(Dispatchers.IO) { source.delete(go) { n -> state.update { it?.copy(done = n) } } }
                    hub.erased(gone)
                    state.update { it?.copy(gone = gone.size, freed = go.filter { s -> s.key in gone }.sumOf { s -> s.size }, state = Sweep.State.DONE, error = if (gone.size < go.size) say.someNotDeleted(go.size - gone.size) else null) }
                } else state.update { it?.copy(state = Sweep.State.DONE, error = if (paired.isEmpty()) null else say.nothingDeleted) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Trace.add("Deleting stopped: ${e.message}")
                state.update { it?.copy(state = Sweep.State.DONE, error = e.explain(say.cannotDelete)) }
                // Se ha quedado a medias: la lista se vuelve a leer para enseñar lo que hay de verdad.
                if (e !is Told || hub.source?.alive?.value == true) hub.rescan()
            } finally {
                hub.source?.let(hub.curator::start)
            }
        }
    }

    /** De las que constan como copiadas, las que lo están: existe el archivo y se abre de principio a fin. */
    private suspend fun proven(shots: List<Shot>): List<Shot> = withContext(Dispatchers.IO) {
        val saved = hub.saved.value
        val now = copies(shots)
        val sure = hub.ledger.audited()
        shots.filterIndexed { i, s ->
            state.update { it?.copy(checked = i + 1) }
            val uri = saved[s.key]
            if (uri == null || now[s.key] == Copy.NONE) return@filterIndexed false
            // Las que descargó la app ya se revisaron al guardarlas. De un vídeo, basta con que mida lo mismo.
            if (s.kind == Kind.VIDEO) return@filterIndexed now[s.key] == Copy.WHOLE
            if (uri in sure) return@filterIndexed true
            val ok = runCatching { hub.images.sound(s.kind) { hub.saver.read(uri) } }.getOrDefault(false)
            if (ok) hub.ledger.audit(s.key, uri, true) else Trace.add("${s.name}: kept on the card, its copy is not complete")
            ok
        }
    }

    /** De los RAW, los que de verdad tienen su JPG en la tarjeta: se abren los dos, dicen haberse hecho en el mismo instante y el JPG llega hasta el final. */
    private suspend fun paired(source: CameraSource, raws: List<Shot>, partner: Map<Shot, Shot>): List<Shot> = withContext(Dispatchers.IO) {
        raws.filterIndexed { i, r ->
            state.update { it?.copy(checked = i + 1) }
            val j = partner[r] ?: return@filterIndexed false
            // Sin poder leer trozos queda lo que dice la lista: mismo nombre y mismo momento.
            if (!source.canPeek) return@filterIndexed j.size > 0 && abs(j.takenAt - r.takenAt) <= 2000
            suspend fun taken(s: Shot) = source.peek(s, 0, minOf(HEAD, s.size).toInt(), Lane.Priority.FETCH)?.let { Exif.parse(it)?.taken }
            val at = taken(j)
            val ok = at != null && at == taken(r) && ends(source, j)
            if (!ok) Trace.add("${r.name}: kept on the card, its JPG could not be confirmed")
            ok
        }
    }

    /** Un JPG acaba con su marca. Detrás puede haber relleno, pero no más. */
    private suspend fun ends(source: CameraSource, j: Shot): Boolean {
        var to = j.size
        repeat(6) {
            val n = minOf(HEAD, to).toInt(); if (n < 4) return false
            val b = source.peek(j, to - n, n, Lane.Priority.FETCH) ?: return false
            for (i in b.size - 2 downTo 0) if (b[i] == 0xFF.toByte() && b[i + 1] == 0xD9.toByte()) return true
            if (b.any { it != b[0] }) return false
            to -= n - 1
        }
        return false
    }

    private companion object { const val HEAD = 64L * 1024 }

    fun seen() { if (state.value?.state == Sweep.State.DONE) state.value = null }
}
