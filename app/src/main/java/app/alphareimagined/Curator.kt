package app.alphareimagined

import android.os.PowerManager
import android.os.Process
import app.alphareimagined.core.CameraSource
import app.alphareimagined.core.Glance
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Known
import app.alphareimagined.core.Lane
import app.alphareimagined.core.Lexicon
import app.alphareimagined.core.Subject
import app.alphareimagined.core.taught
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Themes
import app.alphareimagined.core.Trace
import app.alphareimagined.core.series
import app.alphareimagined.data.Eye
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Mira las fotos de la tarjeta sin que salgan del móvil: de qué va cada una, cuáles son casi iguales y cuál es la más
 * nítida. Le bastan las miniaturas, que la cámara da en un momento, y trabaja solo cuando nadie más necesita la conexión.
 */
class Curator(private val hub: Hub) {
    private val _glances = MutableStateFlow<Map<String, Glance>>(emptyMap())
    val glances: StateFlow<Map<String, Glance>> = _glances
    private val _looking = MutableStateFlow<Count?>(null)
    /** Fotos miradas de las que hay en la tarjeta, mientras dura. */
    val looking: StateFlow<Count?> = _looking
    private val _comparing = MutableStateFlow<Count?>(null)
    /** Series en las que se está buscando la más nítida. */
    val comparing: StateFlow<Count?> = _comparing

    val able by lazy { Eye.able(hub.app) }
    private val themes by lazy { hub.app.assets.open("vision/subjects.bin").use(::Themes) }
    /** Las palabras que se pueden buscar. */
    val lexicon by lazy { hub.app.assets.open("vision/words.bin").use(::Lexicon) }
    private val _lessons = MutableStateFlow<Map<String, Glance>>(emptyMap())
    /** Lo que se ha corregido a mano. */
    val lessons: StateFlow<Map<String, Glance>> = _lessons
    private val power = hub.app.getSystemService(PowerManager::class.java)
    private var job: Job? = null

    /** Lo que ya se sabía de otras veces. */
    private val known = hub.scope.launch(Dispatchers.IO) {
        if (able) _lessons.value = hub.ledger.lessons(Eye.VERSION)
        if (able) { val old = hub.ledger.glances(Eye.VERSION).mapValues { (_, g) -> named(g) }; _glances.update { old + it } }
    }

    internal fun named(g: Glance) = Glance(g.print, taught(g, _lessons.value.values) ?: themes.of(g.print), g.crisp)

    /** Esta foto es de otro tema: se apunta, y las que se le parecen cambian con ella. */
    fun teach(key: String, s: Subject) {
        val g = _glances.value[key] ?: return
        val l = Glance(g.print, s)
        _lessons.update { it + (key to l) }
        rename()
        hub.scope.launch(Dispatchers.IO) { hub.ledger.teach(key, l, Eye.VERSION) }
    }

    fun forgetLessons() { _lessons.value = emptyMap(); rename(); hub.scope.launch(Dispatchers.IO) { hub.ledger.forgetLessons() } }

    private fun rename() = hub.scope.launch(Dispatchers.Default) { _glances.update { all -> all.mapValues { (_, g) -> named(g).let { n -> if (n.subject == g.subject) g else n } } } }

    fun start(s: CameraSource) {
        stop()
        if (!able || !hub.prefs.now.recognize) return
        job = hub.scope.launch(Dispatchers.Default) {
            try {
                known.join()
                look(hub.shots.value)
                if (s.canPeek) compare(hub.shots.value)
            } catch (e: IOException) {
                Trace.add("Photo recognition paused: ${e.message}")
            } finally {
                _looking.value = null; _comparing.value = null
            }
        }
    }

    fun stop() { job?.cancel(); job = null }

    fun forget() {
        stop()
        _glances.value = emptyMap()
        hub.scope.launch(Dispatchers.IO) { hub.ledger.forgetGlances() }
    }

    /** Primero las descargas; y ni con el ahorro de batería puesto ni con el móvil caliente. */
    private suspend fun calm() {
        hub.transfers.active.first { !it }
        while (power.isPowerSaveMode || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) delay(4000)
    }

    private suspend fun keep(fresh: Map<String, Glance>) {
        if (fresh.isEmpty()) return
        _glances.update { it + fresh }
        withContext(Dispatchers.IO) { hub.ledger.putGlances(fresh, Eye.VERSION) }
    }

    private suspend fun look(shots: List<Shot>) {
        // Lo visto por cable vale por Wi-Fi, y lo visto en el JPG vale para su RAW.
        val facts = Known(_glances.value.map { it.key to it.value })
        val takes = shots.groupBy { it.stem }.values
        val passed = HashMap<String, Glance>()
        val todo = ArrayList<List<Shot>>()
        for (l in takes) {
            val g = l.firstNotNullOfOrNull { _glances.value[it.key] ?: facts.find(it) }
            if (g == null) todo += l else for (s in l) if (s.key !in _glances.value) passed[s.key] = g
        }
        keep(passed)
        if (todo.isEmpty()) return
        _looking.value = Count(takes.size - todo.size, takes.size)
        // Un hilo propio algo menos urgente que la pantalla; los del modelo heredan su prioridad.
        Executors.newSingleThreadExecutor { r -> Thread({ Process.setThreadPriority(5); r.run() }, "eye") }.asCoroutineDispatcher().use { lane ->
            val eye = withContext(lane) { Eye.open(hub.app) } ?: return
            var spent = 0L; var seen = 0; var last = System.nanoTime()
            val batch = HashMap<String, Glance>()
            try {
                for ((i, l) in todo.withIndex()) {
                    calm()
                    val b = hub.images.thumb(l.firstOrNull { it.kind == Kind.JPEG } ?: l.first(), Lane.Priority.IDLE)
                    if (b != null) {
                        val t = System.nanoTime()
                        val g = withContext(lane) { eye.look(b) }.let { named(Glance(it)) }
                        spent += System.nanoTime() - t; seen++
                        for (s in l) batch[s.key] = g
                    }
                    // En tandas, para no rehacer la galería con cada foto.
                    if (System.nanoTime() - last > 800_000_000 || i == todo.lastIndex) {
                        keep(HashMap(batch)); batch.clear(); last = System.nanoTime()
                        _looking.value = Count(takes.size - todo.size + i + 1, takes.size)
                    }
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + lane) { eye.close() }
                if (seen > 0) Trace.add("Recognized $seen of ${todo.size} photos, ${spent / seen / 1_000_000} ms each")
            }
        }
    }

    /** En cada serie de fotos casi iguales, mide la nitidez en la vista previa grande de cada una. */
    private suspend fun compare(shots: List<Shot>) {
        val runs = series(shots, _glances.value).filter { r -> r.any { it.glance.crisp == null } }
        for ((i, run) in runs.withIndex()) {
            _comparing.value = Count(i, runs.size)
            val fresh = HashMap<String, Glance>()
            for (t in run) if (t.glance.crisp == null) {
                calm()
                val c = hub.images.crisp(t.shots.first()) ?: continue
                for (s in t.shots) fresh[s.key] = t.glance.with(c)
            }
            keep(fresh)
        }
        if (runs.isNotEmpty()) Trace.add("Compared sharpness in ${runs.size} series")
    }
}
