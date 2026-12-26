package app.alphareimagined

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.usb.UsbManager
import app.alphareimagined.core.Broadcast
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import app.alphareimagined.data.Recorder
import app.alphareimagined.data.Saver
import app.alphareimagined.link.UsbLink
import app.alphareimagined.link.UvcLink
import app.alphareimagined.ui.Projector
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** De dónde sale la imagen: la cámara como webcam por cable, o su vista en directo del modo remoto. */
class Feed(val name: String, val frames: Flow<ByteArray>, val cable: Boolean, val width: Int = 0, val height: Int = 0, val fps: Int = 0)

/** Emitiendo: las direcciones que se pueden abrir y cuántos están mirando. */
data class OnAir(val addresses: List<String>, val viewers: Int)

/** La cámara como webcam: verla a pantalla completa, grabarla en el móvil y emitirla a otros equipos de la red. */
class Webcam(private val hub: Hub) {
    private val cable = MutableStateFlow<UvcLink?>(null)
    private val _trouble = MutableStateFlow<String?>(null)
    val trouble: StateFlow<String?> = _trouble
    private val _opening = MutableStateFlow(false)
    val opening: StateFlow<Boolean> = _opening

    val feed: StateFlow<Feed?> = combine(cable, hub.studio.remote) { u, r ->
        when { u != null -> Feed(u.name, u.live, true, u.width, u.height, u.fps.toInt()); r != null -> Feed(r.model, r.live, false); else -> null }
    }.stateIn(hub.scope, SharingStarted.Eagerly, null)

    private var job: Job? = null

    /** La cámara está en «Transmisión USB» y hay permiso: a por la imagen. */
    fun start(s: UsbLink.State.Stream) {
        if (cable.value != null || job?.isActive == true) return
        _trouble.value = null
        job = hub.scope.launch {
            _opening.value = true
            try {
                val u = withContext(Dispatchers.IO) { UvcLink.open(hub.app.getSystemService(UsbManager::class.java), s.device) }
                cable.value = u
                _opening.value = false
                u.alive.first { !it }
                if (hub.usb.flow.value is UsbLink.State.Stream) _trouble.value = say.webcamStopped
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _trouble.value = e.explain()
            } finally {
                _opening.value = false
                val u = cable.value; cable.value = null
                stopRecording(); stopCast()
                if (u != null) hub.scope.launch(Dispatchers.IO) { u.close() }
            }
        }
    }

    /** Se sale de la pantalla: se deja la cámara tranquila. Lo que se esté grabando se guarda. */
    fun stop() { stopRecording(); stopCast(); job?.cancel(); job = null }

    // Grabar

    private val _film = MutableStateFlow<Long?>(null)
    /** Cuándo empezó la grabación en curso, en milisegundos desde el arranque. */
    val film: StateFlow<Long?> = _film
    private val _saved = MutableStateFlow<String?>(null)
    /** La última grabación guardada. */
    val saved: StateFlow<String?> = _saved
    private var filming: Job? = null
    @Volatile private var enough = false

    fun canHear() = hub.app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun record(sound: Boolean, mirror: () -> Boolean) {
        val f = feed.value ?: return
        if (filming?.isActive == true) return
        enough = false
        filming = hub.scope.launch(Dispatchers.Default) {
            var film: Saver.Film? = null
            var rec: Recorder? = null
            try {
                val p = Projector()
                val first: Bitmap = f.frames.map { p.show(it) }.first { it != null }!!
                val name = "ALPHA_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".mp4"
                film = hub.saver.film(Shot(0, name, 0, 0, 0, System.currentTimeMillis(), Kind.VIDEO), hub.prefs.now)
                rec = Recorder(hub.app, film.file, first.width and 1.inv(), first.height and 1.inv(), if (f.fps > 0) f.fps else 30, sound && canHear())
                _film.value = android.os.SystemClock.elapsedRealtime()
                val r = rec
                f.frames.conflate().first { j -> if (!enough) p.show(j)?.let { r.frame(it, mirror()) }; enough }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Trace.add("Recording failed: ${e.javaClass.simpleName} ${e.message}"); _trouble.value = say.recordingFailed
            } finally {
                _film.value = null
                val done = try { rec?.stop(); rec != null } catch (e: Exception) { Trace.add("Recording not saved: ${e.message}"); false }
                if (done) { film?.commit(); _saved.value = film?.uri?.toString() } else film?.abort()
            }
        }
    }

    fun stopRecording() {
        enough = true
        // Sin más fotogramas nadie miraría la señal de parar.
        val j = filming ?: return
        hub.scope.launch { kotlinx.coroutines.delay(400); if (j.isActive) j.cancel() }
    }

    fun savedSeen() { _saved.value = null }

    // Emitir

    private var cast: Job? = null
    private val _air = MutableStateFlow<OnAir?>(null)
    val air: StateFlow<OnAir?> = _air

    fun cast() {
        val f = feed.value ?: return
        if (cast?.isActive == true) return
        cast = hub.scope.launch {
            val b = withContext(Dispatchers.IO) { runCatching { Broadcast("Alpha Reimagined") }.getOrNull() } ?: run { _trouble.value = say.castFailed; return@launch }
            try {
                launch(Dispatchers.Default) { f.frames.conflate().collect(b::offer) }
                while (true) { _air.value = OnAir(withContext(Dispatchers.IO) { Broadcast.hosts() }.map(b::address), b.watching); kotlinx.coroutines.delay(1000) }
            } finally { _air.value = null; b.close() }
        }
    }
    fun stopCast() { cast?.cancel(); cast = null }

    fun troubleSeen() { _trouble.value = null }
}
