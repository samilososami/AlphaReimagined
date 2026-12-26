package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.alphareimagined.core.Catch
import app.alphareimagined.core.Exif
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Knob
import app.alphareimagined.core.Remote
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Sink
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import app.alphareimagined.data.turned
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Una foto recién hecha: lo que se enseña y, si se guarda copia, dónde ha quedado. */
class Taken(val shot: Shot, val picture: Bitmap?, val uri: String?)

/** El temporizador o el intervalómetro en marcha. [left] son los segundos que faltan; [times], 0 si no tiene fin. */
data class Pace(val left: Int, val done: Int, val times: Int)

/** Cada cuánto y cuántas veces se dispara. */
data class Rhythm(val wait: Int = 0, val every: Int = 0, val times: Int = 1) {
    val plain get() = wait == 0 && every == 0
}

/** La cámara manejada desde el móvil y las fotos que van saliendo de ahí. */
class Studio(private val hub: Hub) {
    private val _remote = MutableStateFlow<Remote?>(null)
    val remote: StateFlow<Remote?> = _remote
    private val _last = MutableStateFlow<Taken?>(null)
    val last: StateFlow<Taken?> = _last
    private val _pace = MutableStateFlow<Pace?>(null)
    val pace: StateFlow<Pace?> = _pace
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice
    private val _shooting = MutableStateFlow(false)
    val shooting: StateFlow<Boolean> = _shooting
    /** Fotos hechas en esta sesión. */
    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count

    fun noticeSeen() { _notice.value = null }

    internal suspend fun run(r: Remote) {
        _remote.value = r
        _last.value = null
        _count.value = 0
        try {
            r.run(::receive)
        } catch (e: IOException) {
            Trace.add("Remote session interrupted: ${e.javaClass.simpleName} ${e.message}")
        }
    }

    /** Deja de manejar la cámara. Quien llama se encarga de despedirse de ella. */
    internal fun end(): Remote? { stopPace(); return _remote.value.also { _remote.value = null } }

    internal fun unplugged() { _remote.value?.takeIf { it.link == app.alphareimagined.core.Link.USB }?.close() }

    // Disparo

    /** Una orden a la cámara sin que un tropiezo se lleve por delante la app. */
    fun ask(refused: String? = null, f: suspend (Remote) -> Boolean): Job = hub.scope.launch {
        val r = _remote.value ?: return@launch
        try { if (!f(r)) _notice.value = refused } catch (e: CancellationException) { throw e } catch (e: IOException) { if (r.alive.value) _notice.value = e.explain() }
    }

    fun shoot(full: suspend () -> Boolean = { true }, hold: suspend () -> Unit = {}): Job = ask(say.shotRefused) { r -> _shooting.value = true; try { r.shoot(full, hold) } finally { _shooting.value = false } }

    fun record(on: Boolean): Job = ask(say.recordRefused) { it.record(on) }

    private val knobs = HashMap<Knob, Job>()
    /** Al girar deprisa solo interesa el último valor: lo que estuviera a medias se deja. */
    fun turn(k: Knob, v: Long) { knobs[k]?.cancel(); knobs[k] = ask(say.knobRefused) { it.set(k, v) } }

    private var pacing: Job? = null
    fun start(b: Rhythm) {
        stopPace()
        pacing = hub.scope.launch {
            try {
                var n = 0
                var next = b.wait
                while (b.times == 0 || n < b.times) {
                    val due = System.nanoTime() + next * 1_000_000_000L
                    while (true) {
                        val left = ((due - System.nanoTime() + 999_999_999L) / 1_000_000_000L).toInt()
                        if (left <= 0) break
                        _pace.value = Pace(left, n, b.times); delay(100)
                    }
                    val start = System.nanoTime()
                    _pace.value = Pace(0, n, b.times)
                    shoot().join()
                    if (_remote.value == null) break
                    n++
                    // El intervalo cuenta de disparo a disparo, no desde que acaba el anterior.
                    next = (b.every - (System.nanoTime() - start) / 1_000_000_000L).toInt().coerceAtLeast(0)
                }
            } finally { _pace.value = null }
        }
    }
    fun stopPace() { pacing?.cancel(); pacing = null }

    // Recogida

    /** La cámara entrega la foto: a un archivo temporal, y de ahí a la galería si se quieren copias. */
    private fun receive(shot: Shot): Catch {
        val file = File.createTempFile("toma", null, hub.app.cacheDir)
        val out = file.outputStream().buffered(1 shl 16)
        return Catch(object : Sink { override fun write(buf: ByteArray, off: Int, len: Int) = out.write(buf, off, len) }) { whole ->
            runCatching { out.close() }
            if (whole) hub.scope.launch { keep(shot, file) } else file.delete()
        }
    }

    private suspend fun keep(raw: Shot, file: File) {
        val full = _remote.value?.panel?.value?.fullCopies != false
        val taken = withContext(Dispatchers.IO) {
            val head = file.inputStream().use { i -> ByteArray(minOf(128 * 1024L, file.length()).toInt()).also { var n = 0; while (n < it.size) { val k = i.read(it, n, it.size - n); if (k < 0) break; n += k } } }
            val exif = Exif.parse(head)
            val at = raw.takenAt.takeIf { it > 0 } ?: exif?.taken ?: System.currentTimeMillis()
            // La copia reducida lleva otro nombre: la buena sigue en la tarjeta y se puede traer después.
            val shot = raw.copy(name = if (full) raw.name else raw.name.substringBeforeLast('.') + "-2M." + raw.name.substringAfterLast('.'), size = file.length(), takenAt = at)
            val pic = runCatching { small(file, shot, exif) }.getOrNull()
            val uri = if (!hub.prefs.now.remoteCopy) null else try {
                val p = hub.saver.open(shot, hub.prefs.now, hub.shelves.value.of(shot))
                try { file.inputStream().use { it.copyTo(p.out, 1 shl 17) }; p.commit(); p.uri.toString() } catch (e: Exception) { p.abort(); throw e }
            } catch (e: Exception) {
                Trace.add("${shot.name}: received but not saved, ${e.message}"); _notice.value = say.cannotWrite(shot.name); null
            }
            file.delete()
            Taken(shot, pic, uri)
        }
        if (full && taken.uri != null) hub.markSaved(taken.shot, taken.uri)
        _count.update { it + 1 }
        _last.value = taken
    }

    private fun small(file: File, shot: Shot, exif: Exif.Result?): Bitmap? {
        val turn = exif?.meta?.orientation ?: 1
        if (shot.kind == Kind.RAW) {
            val p = exif?.preview ?: return null
            val b = java.io.RandomAccessFile(file, "r").use { f -> f.seek(p.offset); ByteArray(p.size).also(f::readFully) }
            return BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = 2 })?.turned(turn)
        }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = (maxOf(size.outWidth, size.outHeight) / 900).coerceAtLeast(1) })?.turned(turn)
    }
}
