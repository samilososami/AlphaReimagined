package app.alphareimagined

import android.app.Application
import android.hardware.usb.UsbDevice
import android.location.Geocoder
import app.alphareimagined.core.CameraSource
import app.alphareimagined.core.DiskSource
import app.alphareimagined.core.DlnaSource
import app.alphareimagined.core.Exif
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Known
import app.alphareimagined.core.Lane
import app.alphareimagined.core.Link
import app.alphareimagined.core.Meta
import app.alphareimagined.core.NoStoreError
import app.alphareimagined.core.PtpIpTransport
import app.alphareimagined.core.PtpSource
import app.alphareimagined.core.PtpUsbTransport
import app.alphareimagined.core.RefusedError
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Trace
import app.alphareimagined.data.Images
import app.alphareimagined.data.Ledger
import app.alphareimagined.data.Prefs
import app.alphareimagined.data.SavedCamera
import app.alphareimagined.data.Saver
import app.alphareimagined.link.CamCode
import app.alphareimagined.link.UsbLink
import app.alphareimagined.link.WifiLink
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class App : Application() {
    val hub by lazy { Hub(this) }
}

sealed interface Phase {
    data object Offline : Phase
    data class Connecting(val link: Link, val what: String) : Phase
    data class Online(val link: Link, val model: String) : Phase
    data class Lost(val link: Link, val model: String) : Phase
    data class Failed(val link: Link, val why: String) : Phase
}

data class Count(val done: Int, val total: Int)

/** Estado único de la app: la cámara conectada, lo que hay en su tarjeta y lo que ya tenemos. */
class Hub(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs = Prefs(app)
    val ledger = Ledger(app)
    val saver = Saver(app)
    val usb = UsbLink(app)
    val wifi = WifiLink(app)
    val images = Images(app, { source }, ::learn)
    val transfers = Transfers(this)

    private val _phase = MutableStateFlow<Phase>(Phase.Offline)
    val phase: StateFlow<Phase> = _phase
    private val _shots = MutableStateFlow<List<Shot>>(emptyList())
    val shots: StateFlow<List<Shot>> = _shots
    private val _reading = MutableStateFlow<Count?>(null)
    val reading: StateFlow<Count?> = _reading
    private val _trouble = MutableStateFlow<String?>(null)
    /** Por qué no se ha podido leer la tarjeta estando conectados. */
    val trouble: StateFlow<String?> = _trouble
    private val _indexing = MutableStateFlow<Count?>(null)
    val indexing: StateFlow<Count?> = _indexing
    private val _metas = MutableStateFlow<Map<String, Meta>>(emptyMap())
    val metas: StateFlow<Map<String, Meta>> = _metas
    private val _saved = MutableStateFlow<Map<String, String>>(emptyMap())
    /** key de la toma -> uri de nuestra copia. */
    val saved: StateFlow<Map<String, String>> = _saved
    private val _total = MutableStateFlow(0)
    val savedCount: StateFlow<Int> = _total

    @Volatile var source: CameraSource? = null; private set
    private var session: Job? = null
    private var connecting: Job? = null
    private var lastCode: CamCode? = null
    private val learned = ConcurrentHashMap<String, Meta>()

    init {
        scope.launch(Dispatchers.IO) {
            _metas.value = ledger.metas()
            _total.value = ledger.saved().size
        }
        // Al tirar del cable lo sabemos al momento, sin esperar a que falle una lectura.
        scope.launch { usb.flow.collect { if (it !is UsbLink.State.Ready) source?.takeIf { s -> s.link == Link.USB }?.close() } }
        scope.launch {
            // Vuelca lo aprendido en tandas para no recomponer la rejilla con cada foto.
            while (true) {
                delay(700)
                flushLearned()
            }
        }
    }

    private suspend fun flushLearned() {
        if (learned.isEmpty()) return
        val batch = HashMap(learned)
        batch.keys.forEach { learned.remove(it) }
        val fresh = batch.filter { (k, v) -> _metas.value[k]?.copy(place = null) != v }
        if (fresh.isEmpty()) return
        _metas.value = _metas.value + fresh
        withContext(Dispatchers.IO) { ledger.putMeta(fresh) }
    }

    private fun learn(shot: Shot, meta: Meta) { learned[shot.key] = meta }

    // Conexión

    fun connectUsb(device: UsbDevice) = connect(Link.USB) {
        wifi.release()
        _phase.value = Phase.Connecting(Link.USB, "Abriendo la tarjeta")
        openUsb(device)
    }

    /** Con [code] nos unimos a esa red; sin él usamos la de la cámara en la que ya estemos. */
    fun connectWifi(code: CamCode?) = connect(Link.WIFI) {
        lastCode = code
        openWifi(code)
    }

    private fun connect(link: Link, open: suspend () -> CameraSource) {
        connecting?.cancel()
        connecting = scope.launch {
            try {
                dropSession()
                begin(open())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (link == Link.WIFI) wifi.release()
                _phase.value = Phase.Failed(link, e.message ?: "No se ha podido conectar")
            }
        }
    }

    private suspend fun openUsb(device: UsbDevice): CameraSource = withContext(Dispatchers.IO) {
        var last: Exception? = null
        repeat(3) { n ->
            try {
                if (usb.isDisk(device)) return@withContext DiskSource.open(usb.open(device).also { if (n > 0) it.reset() })
                return@withContext PtpSource.open(Link.USB, PtpUsbTransport(usb.open(device).also { if (n > 0) it.reset() }))
            } catch (e: NoStoreError) {
                throw e
            } catch (e: IOException) {
                Trace.add("Intento ${n + 1} por cable: ${e.message}")
                last = e
                delay(900)
            }
        }
        throw last!!
    }

    private suspend fun openWifi(code: CamCode?): CameraSource {
        _phase.value = Phase.Connecting(Link.WIFI, if (code == null) "Buscando la cámara" else "Entrando en ${code.ssid}")
        val route = if (code != null) wifi.join(code) { source?.takeIf { it.link == Link.WIFI }?.close() }
        else wifi.current() ?: throw IOException("El móvil no está en el Wi-Fi de la cámara")
        wifi.bind(route.network)
        _phase.value = Phase.Connecting(Link.WIFI, "Abriendo la tarjeta")
        return openHost(route.host).also { s -> if (code != null) keep(code, s.model) }
    }

    /** Prueba el protocolo moderno y el antiguo: el Wi-Fi suele estar listo antes que el servicio. */
    internal suspend fun openHost(host: String): CameraSource = withContext(Dispatchers.IO) {
        val until = System.currentTimeMillis() + 30_000
        var refused: RefusedError? = null
        var modern = false
        while (System.currentTimeMillis() < until) {
            try {
                return@withContext PtpSource.open(Link.WIFI, PtpIpTransport(host, timeoutMs = 2500))
            } catch (e: NoStoreError) {
                throw e
            } catch (e: RefusedError) {
                refused = e
            } catch (e: IOException) {
                Trace.add("PTP/IP en $host: ${e.javaClass.simpleName} ${e.message}")
            }
            // El servicio de fotos arranca más tarde que el Wi-Fi: si la cámara dice que habla PTP, insistimos con él.
            modern = modern || DlnaSource.saysPtp(host)
            if (!modern) try {
                return@withContext DlnaSource.open(host)
            } catch (_: IOException) {
            }
            refused?.let { throw it }
            delay(800)
        }
        throw IOException("La cámara no contesta. Deja abierta en ella la pantalla del código QR.")
    }

    private fun keep(code: CamCode, model: String) = prefs.update { s ->
        s.copy(cameras = listOf(SavedCamera(code.ssid, code.password, model)) + s.cameras.filter { it.ssid != code.ssid })
    }

    /** Recupera la conexión a mitad de una descarga. */
    suspend fun reconnect(link: Link, limitMs: Long = 90_000): Boolean = withTimeoutOrNull(limitMs) {
        source?.close()
        while (true) {
            try {
                val s = if (link == Link.USB) {
                    usb.scan()
                    openUsb((usb.flow.first { it is UsbLink.State.Ready } as UsbLink.State.Ready).device)
                } else openWifi(lastCode)
                begin(s, keepShots = true)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(1500)
            }
        }
        true
    } ?: false

    fun retry() {
        when (val p = _phase.value) {
            is Phase.Lost -> if (p.link == Link.WIFI) connectWifi(lastCode) else usbReady()?.let(::connectUsb)
            is Phase.Failed -> if (p.link == Link.WIFI) connectWifi(lastCode) else usbReady()?.let(::connectUsb)
            else -> {}
        }
    }

    private fun usbReady() = (usb.flow.value as? UsbLink.State.Ready)?.device

    fun clearFailure() { if (_phase.value is Phase.Failed) _phase.value = Phase.Offline }

    fun cancelConnecting() {
        connecting?.cancel()
        wifi.release()
        _phase.value = Phase.Offline
    }

    fun disconnect() {
        connecting?.cancel()
        dropSession()
        wifi.release()
        _shots.value = emptyList()
        _phase.value = Phase.Offline
    }

    private fun dropSession() {
        session?.cancel()
        val s = source
        source = null
        if (s != null) scope.launch(Dispatchers.IO) { s.leave(); s.close() }
        _reading.value = null
        _indexing.value = null
    }

    // Sesión

    internal fun begin(s: CameraSource, keepShots: Boolean = false) {
        session?.cancel()
        source = s
        if (!keepShots) _shots.value = emptyList()
        _trouble.value = null
        _phase.value = Phase.Online(s.link, s.model)
        session = scope.launch {
            launch {
                s.alive.first { !it }
                if (source === s && _phase.value is Phase.Online) _phase.value = Phase.Lost(s.link, s.model)
                // Un tropiezo del Wi-Fi mientras miras fotos: si seguimos en su red, lo arreglamos sin molestar.
                if (source === s && s.link == Link.WIFI && !transfers.active.value && wifi.current() != null) scope.launch {
                    if (!reconnect(Link.WIFI, 20_000)) _phase.value = Phase.Lost(s.link, s.model)
                }
            }
            try {
                read(s, keepShots)
                if (s.model != (_phase.value as? Phase.Online)?.model) (_phase.value as? Phase.Online)?.let { _phase.value = it.copy(model = s.model) }
                index(s)
                while (true) { delay(15_000); s.ping() }
            } catch (e: IOException) {
                Trace.add("Sesión interrumpida: ${e.message}")
                _trouble.value = e.message
                _reading.value = null
                _indexing.value = null
            }
        }
    }

    private suspend fun read(s: CameraSource, quiet: Boolean) {
        val rows = withContext(Dispatchers.IO) {
            val all = ledger.saved()
            val alive = saver.existing(all.map { it.uri })
            val (ok, gone) = all.partition { it.uri in alive }
            ledger.forget(gone.map { it.key })
            _total.value = ok.size
            ok
        }
        val copies = Known(rows.map { it.key to it.uri })
        // Los datos leídos por cable sirven también por Wi-Fi, y al revés.
        val facts = Known(_metas.value.map { it.key to it.value })
        val learnt = HashMap<String, Meta>()
        val gallery = if (prefs.now.matchGallery) withContext(Dispatchers.IO) { saver.gallery() } else emptyMap()
        val list = LinkedHashMap<String, Shot>()
        val have = HashMap<String, String>()
        if (!quiet) _saved.value = emptyMap()
        // Se suma a lo que haya: una descarga en marcha puede estar guardando a la vez.
        fun publish() {
            if (learnt.isNotEmpty()) { _metas.value = _metas.value + learnt; learnt.clear() }
            _saved.value = _saved.value + have
            _shots.value = list.values.sortedByDescending { it.takenAt }
        }
        s.list().collect { b ->
            for (shot in b.shots) {
                list[shot.key] = shot
                if (shot.key !in _metas.value) facts.find(shot)?.let { learnt[shot.key] = it }
                val uri = copies.find(shot) ?: gallery["${shot.name.lowercase()}|${shot.size}"].takeIf { shot.size > 0 }
                if (uri != null) have[shot.key] = uri
            }
            if (!quiet) publish()
            _reading.value = Count(b.seen, b.total)
        }
        publish()
        _reading.value = null
    }

    /** Con cable leemos la cabecera de cada foto: objetivo, ISO, focal, GPS. */
    private suspend fun index(s: CameraSource) {
        if (s.canPeek) {
            val todo = _shots.value.filter { it.key !in _metas.value && it.kind != Kind.VIDEO }
            for ((i, shot) in todo.withIndex()) {
                if (!s.canPeek) break
                val head = s.peek(shot, 0, minOf(if (s.link == Link.USB) Images.HEAD.toLong() else 48L * 1024, shot.size).toInt(), Lane.Priority.IDLE) ?: continue
                learn(shot, withContext(Dispatchers.Default) { Exif.parse(head)?.meta } ?: Meta())
                if (i % 5 == 0) _indexing.value = Count(i, todo.size)
            }
            flushLearned()
        }
        _indexing.value = null
        locate()
    }

    /** Pone nombre a los sitios. Agrupa coordenadas cercanas para preguntar lo mínimo. */
    private suspend fun locate() = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext
        val pending = _metas.value.filter { it.value.lat != null && it.value.place == null }
        val groups = pending.entries.groupBy { (_, m) -> Math.round(m.lat!! * 25) to Math.round(m.lon!! * 25) }
        val geo = Geocoder(app, java.util.Locale.forLanguageTag("es-ES"))
        for (g in groups.values) {
            val m = g.first().value
            @Suppress("DEPRECATION")
            val a = runCatching { geo.getFromLocation(m.lat!!, m.lon!!, 1)?.firstOrNull() }.getOrNull() ?: continue
            val place = a.locality ?: a.subAdminArea ?: a.adminArea ?: a.countryName ?: continue
            val named = g.associate { (k, v) -> k to v.copy(place = place) }
            _metas.value = _metas.value + named
            ledger.putMeta(named)
        }
    }

    internal fun markSaved(shot: Shot, uri: String) {
        ledger.remember(shot, uri)
        _saved.value = _saved.value + (shot.key to uri)
        _total.value += 1
    }

    fun forgetSaved() {
        scope.launch(Dispatchers.IO) { ledger.forgetAll() }
        _saved.value = emptyMap()
        _total.value = 0
    }

    /** Con fotos marcadas en la cámara solo enseña esas; aquí le pedimos la tarjeta entera. */
    fun wholeCard() {
        val s = source ?: return
        scope.launch {
            _reading.value = Count(0, 0)
            val ok = try { withContext(Dispatchers.IO) { s.wholeCard() } } catch (_: IOException) { false }
            if (ok) begin(s) else { _reading.value = null; _notice.value = "La cámara no me deja ver el resto. En ella, sal y entra en Conex. smartphone, Conexión." }
        }
    }

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice
    fun noticeSeen() { _notice.value = null }

    fun rescan() { source?.let { begin(it, keepShots = true) } }
}
