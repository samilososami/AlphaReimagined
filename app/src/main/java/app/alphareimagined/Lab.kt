package app.alphareimagined

import android.content.Intent
import android.net.Uri
import android.os.Process
import androidx.core.content.ContextCompat
import app.alphareimagined.core.Cube
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Taste
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import app.alphareimagined.data.Eye
import app.alphareimagined.data.Look
import app.alphareimagined.data.Looks
import app.alphareimagined.film.Clip
import app.alphareimagined.film.Enlarger
import app.alphareimagined.film.Press
import app.alphareimagined.film.Projector
import app.alphareimagined.film.Recipe
import app.alphareimagined.film.brightness
import app.alphareimagined.film.spread
import app.alphareimagined.film.stretched
import app.alphareimagined.film.stamp
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** En qué está la mesa de color. */
sealed interface Bench {
    data object Empty : Bench
    data object Opening : Bench
    data class Failed(val why: String) : Bench
    /** Es un vídeo pesado: falta decidir si se edita sobre una copia ligera. */
    data class Weighing(val clip: Clip) : Bench
    data class Thinning(val clip: Clip, val fraction: Float) : Bench
    /** Listo para probar LUTs. [clip] es el original, y es lo que se exporta; [watch], lo que se ve mientras. */
    data class Ready(val clip: Clip, val watch: Clip) : Bench
    /** [left] son los segundos que faltan, cuando ya se puede decir. */
    data class Printing(val clip: Clip, val fraction: Float, val left: Long? = null) : Bench
    data class Printed(val clip: Clip, val watch: Clip, val uri: Uri, val name: String, val size: Long) : Bench
}

/** Un fotograma suelto del vídeo, sin revelar. [at], en microsegundos. */
class Frame(val at: Long, val width: Int, val height: Int, val pixels: IntArray)

/** Cómo se ve ahora: el LUT ([look] null es el revelado natural), con qué fuerza, de 0 a 100, y cuánta luz se suma. */
data class Grade(val look: Look? = null, val strength: Int = 100, val stops: Float = 0f)

/** Lo que propone la ia: qué ha visto y qué LUTs le van, del mejor al peor. Mientras lo piensa, [trying] es el que está probando. */
class Advice(val scene: List<String>, val looks: List<Look>, val stops: Float, val trying: Look? = null, val done: Boolean = true)

/** La mesa de color: un vídeo de la galería, un LUT encima y a exportar. No hace falta ninguna cámara. */
class Lab(private val hub: Hub) {
    private val _state = MutableStateFlow<Bench>(Bench.Empty)
    val state: StateFlow<Bench> = _state
    private val _gamma = MutableStateFlow(Gamma.PLAIN)
    /** La curva con la que se revela. La dice el vídeo, y se puede corregir. */
    val gamma: StateFlow<Gamma> = _gamma
    private val _grade = MutableStateFlow(Grade())
    val grade: StateFlow<Grade> = _grade
    private val _frames = MutableStateFlow<List<Frame>>(emptyList())
    val frames: StateFlow<List<Frame>> = _frames
    private val _advice = MutableStateFlow<Advice?>(null)
    val advice: StateFlow<Advice?> = _advice
    private val _cube = MutableStateFlow<Cube?>(null)
    /** El LUT puesto, entero; o en pequeño, si su paquete no está descargado. */
    val cube: StateFlow<Cube?> = _cube

    private var job: Job? = null
    private var thinking: Job? = null
    @Volatile private var press: Press? = null
    private val light = File(hub.app.cacheDir, "light")
    /** Lo que ocupa la copia ligera. */
    val lightSize get() = light.listFiles()?.sumOf { it.length() } ?: 0L
    private val taste by lazy { hub.app.assets.open("luts/taste.bin").use(::Taste) }
    val busy get() = _state.value.let { it is Bench.Printing || it is Bench.Thinning }

    init { hub.scope.launch(Dispatchers.IO) { if (_state.value is Bench.Empty) light.listFiles()?.forEach { it.delete() } } }

    fun open(uri: Uri) {
        close()
        _state.value = Bench.Opening
        job = hub.scope.launch(Dispatchers.IO) {
            try {
                light.listFiles()?.forEach { it.delete() }
                val c = Clip.open(hub.app, uri)
                val seen = look(c, List(FRAMES) { i -> c.duration * (2 * i + 1) / (2 * FRAMES) })
                if (seen.second.isEmpty()) throw Told(say.clipUnreadable)
                val clip = c.copy(signal = seen.first)
                _gamma.value = clip.told ?: guess(seen.second)
                Trace.add("Video color: ${if (clip.signal.full) "full" else "legal"} range, ${if (clip.signal.deep) 10 else 8} bits, developed as ${_gamma.value.title}${if (clip.told == null) " (guessed)" else ""}")
                _frames.value = seen.second
                _state.value = if (clip.heavy) Bench.Weighing(clip) else Bench.Ready(clip, clip)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                Trace.add("Video not opened: ${e.javaClass.simpleName} ${e.message}")
                ensureActive(); _state.value = Bench.Failed(e.explain(say.clipUnreadable))
            }
        }
    }

    /** Fotogramas en pequeño, a esas horas, y cómo venía el color. */
    private fun look(c: Clip, at: List<Long>): Pair<app.alphareimagined.film.Signal, List<Frame>> {
        val e = Enlarger(grain = false)
        try {
            val k = SIDE / maxOf(c.width, c.height).toFloat(); val w = (c.width * k).toInt().coerceAtLeast(2); val h = (c.height * k).toInt().coerceAtLeast(2)
            Projector(hub.app, c.uri, e, c.signal).use { p ->
                val out = ArrayList<Frame>()
                p.pick(at) { i, us -> if (i == 0) e.check(p.signal); if (out.none { it.at == us }) out += upright(Frame(us, w, h, e.grab(Recipe(null), p.signal, w, h)), c.turn) }
                // Sin ese camino manda la gráfica, y algunas tratan un vídeo de rango completo como si no lo fuera: se nota en las sombras y en las luces.
                var stretched = false
                if (!e.bare && p.signal.full && c.signal.origin == null) brightness(hub.app, c.uri)?.let { real ->
                    p.pick(listOf(0L)) { _, _ ->
                        val x = e.grab(Recipe(null), p.signal, w, h)
                        stretched = stretched(real, spread(FloatArray(x.size) { i -> (.2126f * (x[i] shr 16 and 255) + .7152f * (x[i] shr 8 and 255) + .0722f * (x[i] and 255)) / 255 }))
                    }
                }
                if (stretched) Trace.add("The graphics chip ignores the full range of this video: corrected")
                return p.signal.copy(stretched = stretched) to out.sortedBy { it.at }
            }
        } finally { e.close() }
    }

    private fun upright(f: Frame, turn: Int): Frame = when ((turn % 360 + 360) % 360) {
        90 -> Frame(f.at, f.height, f.width, IntArray(f.pixels.size) { i -> val x = i % f.height; val y = i / f.height; f.pixels[(f.height - 1 - x) * f.width + y] })
        180 -> Frame(f.at, f.width, f.height, f.pixels.reversedArray())
        270 -> Frame(f.at, f.height, f.width, IntArray(f.pixels.size) { i -> val x = i % f.height; val y = i / f.height; f.pixels[x * f.width + f.width - 1 - y] })
        else -> f
    }

    /** Sin datos de la cámara se mira la imagen: en log no hay ni negros ni blancos ni casi color. */
    private fun guess(l: List<Frame>): Gamma {
        var dark = 0; var sum = 0.0; var color = 0.0; var n = 0; var high = 0
        for (f in l) for (p in f.pixels) { val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255; val y = (r * 54 + g * 183 + b * 19) shr 8; if (y < 20) dark++; if (y > 235) high++; sum += y; color += maxOf(r, g, b) - minOf(r, g, b); n++ }
        if (n == 0) return Gamma.PLAIN
        return if (dark < n / 500 && high < n / 200 && sum / n in 60.0..165.0 && color / n < 26) Gamma.SLOG3_CINE else Gamma.PLAIN
    }

    /** Se edita sobre una copia ligera o, si se prefiere, sobre el propio original. */
    fun weigh(copy: Boolean) {
        val c = (_state.value as? Bench.Weighing)?.clip ?: return
        if (!copy) { _state.value = Bench.Ready(c, c); return }
        _state.value = Bench.Thinning(c, 0f)
        serve()
        job = hub.scope.launch(Dispatchers.IO) {
            light.mkdirs(); light.listFiles()?.forEach { it.delete() }
            val f = File(light, "light.mp4")
            try {
                java.io.RandomAccessFile(f, "rw").use { r -> run(Press(hub.app, c, Recipe(null), Press.light(c)), r.fd) { x -> _state.value = Bench.Thinning(c, x) } }
                val watch = Clip.open(hub.app, Uri.fromFile(f)).let { w -> w.copy(told = c.told, turn = c.turn, signal = look(w.copy(turn = 0, signal = w.signal.copy(origin = c.signal)), listOf(0L)).first) }
                Trace.add("Light copy: ${f.length() / 1_000_000} MB of ${c.size / 1_000_000}")
                _state.value = Bench.Ready(c, watch)
            } catch (e: CancellationException) { throw e } catch (_: Press.Stopped) {
                f.delete(); _state.value = Bench.Ready(c, c)
            } catch (e: Exception) {
                // Si no sale, se sigue con el original: irá menos suelto, pero va.
                Trace.add("No light copy: ${e.javaClass.simpleName} ${e.message}"); f.delete(); ensureActive(); _state.value = Bench.Ready(c, c)
            }
        }
    }

    private fun run(p: Press, fd: java.io.FileDescriptor, step: (Float) -> Unit) {
        press = p
        var told = -1
        try { p.run(fd) { x -> val n = (x * 500).toInt(); if (n != told) { told = n; step(x) } } } finally { press = null }
    }

    /** Para lo que se esté escribiendo. */
    fun stop() { press?.stopped = true }

    fun close() {
        stop(); job?.cancel(); thinking?.cancel()
        _state.value = Bench.Empty; _frames.value = emptyList(); _advice.value = null; _grade.value = Grade(); _cube.value = null
        hub.scope.launch(Dispatchers.IO) { if (_state.value is Bench.Empty) light.listFiles()?.forEach { it.delete() } }
    }

    fun drop() { if (_state.value !is Bench.Thinning && (_state.value as? Bench.Ready)?.let { it.watch === it.clip } != false) light.listFiles()?.forEach { it.delete() } }

    // Revelar

    fun develop(g: Gamma) { _gamma.value = g }
    fun strength(v: Int) { _grade.value = _grade.value.copy(strength = v) }
    fun stops(v: Float) { _grade.value = _grade.value.copy(stops = v) }

    fun wear(l: Look?) {
        _grade.value = _grade.value.copy(look = l, strength = if (l?.id == _grade.value.look?.id) _grade.value.strength else 100)
        // Mientras se lee el bueno, el pequeño: al pasar de uno a otro no hay que esperar a nada.
        _cube.value = l?.takeIf { it.id != "${Looks.BASE}/natural" }?.mini
        hub.scope.launch(Dispatchers.IO) { fill() }
    }

    /** Pone el LUT entero en cuanto está. */
    suspend fun fill(): Boolean {
        val l = _grade.value.look ?: return true
        if (!hub.looks.ready(l)) return false
        val c = try { hub.looks.cube(l) } catch (e: Exception) { Trace.add("LUT ${l.id} not readable: ${e.message}"); return false }
        if (_grade.value.look?.id == l.id) _cube.value = c
        return true
    }

    // Sugerir

    /** Mira unos cuantos fotogramas, piensa qué LUTs les van y se queda con los que mejor quedan de verdad puestos. */
    fun suggest() {
        if (thinking?.isActive == true) return
        val s = _state.value as? Bench.Ready ?: return
        thinking = hub.scope.launch(Dispatchers.Default) {
            _advice.value = Advice(emptyList(), emptyList(), 0f, null, false)
            try {
                _advice.value = Executors.newSingleThreadExecutor { r -> Thread({ Process.setThreadPriority(3); r.run() }, "eye") }.asCoroutineDispatcher().use { lane -> withContext(lane) { think(s.clip) } }
                _advice.value?.looks?.firstOrNull()?.let { l -> val stops = _advice.value!!.stops; withContext(Dispatchers.Main) { _grade.value = _grade.value.copy(stops = stops); wear(l) } }
            } catch (e: CancellationException) { _advice.value = null; throw e } catch (e: Exception) { Trace.add("No suggestion: ${e.javaClass.simpleName} ${e.message}"); _advice.value = Advice(emptyList(), emptyList(), 0f) }
        }
    }

    fun forgetAdvice() { thinking?.cancel(); _advice.value = null }

    private suspend fun think(c: Clip): Advice {
        val eye = Eye.open(hub.app) ?: throw IOException("the model cannot run here")
        val g = _gamma.value
        return try { Colorist(eye, taste).think(_frames.value, g, c.signal.scale(g), hub.looks.packs.flatMap { it.looks } + hub.looks.base.drop(1), hub.looks.mine.value) { _advice.value = it } } finally { eye.close() }
    }

    // Exportar

    /** Falta el paquete del LUT elegido: hay que bajarlo antes. */
    val lacking: Look? get() = _grade.value.look?.takeIf { !hub.looks.ready(it) }

    fun print() {
        val s = _state.value as? Bench.Ready ?: return
        val c = s.clip; val g = _grade.value
        _state.value = Bench.Printing(c, 0f)
        serve()
        job = hub.scope.launch(Dispatchers.IO) {
            var film: app.alphareimagined.data.Saver.Film? = null
            try {
                if (!fill()) throw Told(say.lutAway)
                val cut = Press.whole(c)
                val name = c.name.substringBeforeLast('.').take(60) + (g.look?.let { " " + say.lookName(it.id, it.name) } ?: "") + ".mp4"
                val need = cut.rate / 8L * (c.duration / 1_000_000 + 1)
                if (hub.app.filesDir.usableSpace < need + (200L shl 20)) throw Told(say.phoneFull)
                film = hub.saver.film(Shot(0, name, 0, 0, 0, c.taken, Kind.VIDEO), hub.prefs.now.copy(folder = hub.prefs.now.films, dayFolders = false))
                val start = System.nanoTime(); val p = Press(hub.app, c, Recipe(_gamma.value, g.stops, _cube.value, g.strength / 100f), cut)
                run(p, film.file.fileDescriptor) { x -> val spent = (System.nanoTime() - start) / 1e9; _state.value = Bench.Printing(c, x, if (spent > 4 && x > .02f) (spent / x * (1 - x)).toLong() else null) }
                if (c.taken > 0) runCatching { stamp(film.file.fileDescriptor, c.taken) }.onFailure { Trace.add("Date not kept: ${it.message}") }
                val size = film.file.statSize; film.commit()
                Trace.add("Exported ${cut.width}x${cut.height} ${cut.mime}, ${size / 1_000_000} MB, ${p.frames} frames in ${(System.nanoTime() - start) / 1_000_000_000} s")
                _state.value = Bench.Printed(c, s.watch, film.uri, film.name ?: name, size)
            } catch (e: Exception) {
                film?.abort()
                if (e is CancellationException) throw e
                if (e !is Press.Stopped) { Trace.add("Not exported: ${e.javaClass.simpleName} ${e.message} ${e.cause?.message.orEmpty()}"); _wrong.value = e.explain(say.exportFailed2) }
                ensureActive(); _state.value = s
            }
        }
    }

    private val _wrong = MutableStateFlow<String?>(null)
    /** Por qué no se ha exportado. */
    val wrong: StateFlow<String?> = _wrong
    fun wrongSeen() { _wrong.value = null }

    /** Vuelve a la mesa después de exportar. */
    fun again() { (_state.value as? Bench.Printed)?.let { _state.value = Bench.Ready(it.clip, it.watch) } }

    /** Que Android no cierre la app a medias aunque no se esté mirando. */
    private fun serve() = runCatching { ContextCompat.startForegroundService(hub.app, Intent(hub.app, LabService::class.java)) }.onFailure { Trace.add("No background service: ${it.message}") }

    companion object {
        const val FRAMES = 9
        private const val SIDE = 256
    }
}
