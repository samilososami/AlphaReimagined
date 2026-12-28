package app.alphareimagined

import app.alphareimagined.data.Squeeze
import android.app.Application
import android.hardware.usb.UsbDevice
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.storage.StorageVolume
import app.alphareimagined.core.Album
import app.alphareimagined.core.CameraSource
import app.alphareimagined.core.Shelves
import app.alphareimagined.core.shotOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.alphareimagined.core.DiskSource
import app.alphareimagined.core.DlnaSource
import app.alphareimagined.core.Exif
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Known
import app.alphareimagined.core.Lane
import app.alphareimagined.core.Link
import app.alphareimagined.core.Meta
import app.alphareimagined.core.MovedError
import app.alphareimagined.core.NoStoreError
import app.alphareimagined.core.PtpIpTransport
import app.alphareimagined.core.PtpSource
import app.alphareimagined.core.PtpUsbTransport
import app.alphareimagined.core.RefusedError
import app.alphareimagined.core.Remote
import app.alphareimagined.core.Rushes
import app.alphareimagined.core.RemoteRefused
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.recover
import app.alphareimagined.core.say
import app.alphareimagined.data.Attic
import app.alphareimagined.data.Images
import app.alphareimagined.data.Ledger
import app.alphareimagined.data.Looks
import app.alphareimagined.data.Prefs
import app.alphareimagined.data.SavedCamera
import app.alphareimagined.data.Saver
import app.alphareimagined.data.TreeStore
import app.alphareimagined.data.UsbAccess
import app.alphareimagined.link.CamCode
import app.alphareimagined.link.Mounts
import app.alphareimagined.link.UsbLink
import app.alphareimagined.link.WifiLink
import app.alphareimagined.ui.Stack
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class App : Application() {
    val hub by lazy { Hub(this) }

    override fun onCreate() {
        super.onCreate()
        Trace.keep(File(filesDir, "connection.log"), "Alpha Reimagined ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${LocalDate.now()}")
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> Trace.add("The app closed unexpectedly: ${e.stackTraceToString().take(3000)}"); next?.uncaughtException(t, e) }
    }
}

sealed interface Phase {
    data object Offline : Phase
    data class Connecting(val link: Link, val what: String, val note: String? = null) : Phase
    /** Conectados. Con [remote], manejando la cámara en lugar de leyendo su tarjeta. */
    data class Online(val link: Link, val model: String, val remote: Boolean = false) : Phase
    data class Lost(val link: Link, val model: String) : Phase
    data class Failed(val link: Link, val why: String) : Phase
    /** Android ha montado la tarjeta y falta que el usuario autorice su carpeta con [intent]. */
    data class Grant(val intent: Intent, val wrong: Boolean = false) : Phase
}

data class Count(val done: Int, val total: Int)

/** Para qué se conecta: la cámara enseña su tarjeta o se deja manejar, pero no las dos cosas a la vez. */
enum class Purpose { CARD, REMOTE }

/** Delante del nombre de una foto apartada, donde iría la dirección de su copia en la galería. */
const val ASIDE = "aside:"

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
    val curator = Curator(this)
    val studio = Studio(this)
    val webcam = Webcam(this)
    val bond = Bond(this)
    val sweeper = Sweeper(this)
    val gatherer = Gatherer(this)
    /** Las fotos apartadas, en su .zip. */
    val attic = Attic(File(app.filesDir, "aside"))
    val tidier = Tidier(this)
    val updater = Updater(this)
    val looks = Looks(app, scope)
    val lab = Lab(this)
    val twofold = Twofold(this)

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

    private val _shelves = MutableStateFlow(Shelves())
    /** Los álbumes y lo que va en cada uno. */
    val shelves: StateFlow<Shelves> = _shelves

    private val _purpose = MutableStateFlow(Purpose.CARD)
    val purpose: StateFlow<Purpose> = _purpose

    @Volatile var source: CameraSource? = null; private set
    private var session: Job? = null
    private var connecting: Job? = null
    /** El intento de recuperar la conexión por nuestra cuenta, para poder pararlo. */
    private var healing: Job? = null
    private var lastCode: CamCode? = null
    private val learned = ConcurrentHashMap<String, Meta>()

    init {
        scope.launch(Dispatchers.IO) {
            _shelves.value = ledger.shelves()
            _metas.value = ledger.metas()
            _total.value = ledger.saved().size
            attic.load()
            looks.load()
            delay(3000)
            audit()
        }
        // Al tirar del cable lo sabemos al momento, sin esperar a que falle una lectura.
        scope.launch {
            usb.flow.collect {
                if (it !is UsbLink.State.Ready) {
                    source?.takeIf { s -> s.link == Link.USB }?.close()
                    studio.unplugged()
                    if (_phase.value is Phase.Grant) _phase.value = Phase.Offline
                }
            }
        }
        // Al desenchufar, Android tarda un poco en retirar la tarjeta de la cámara: hasta entonces no cuenta.
        scope.launch { usb.flow.collectLatest { if (it is UsbLink.State.Empty) { delay(4000); own = mounts.now().mapTo(HashSet()) { v -> v.uuid } } } }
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
        _phase.value = Phase.Connecting(Link.USB, say.cardOpening)
        openUsb(device)
    }

    /** Con [code] nos unimos a esa red; sin él usamos la de la cámara en la que ya estemos. */
    fun connectWifi(code: CamCode?) = connect(Link.WIFI) {
        lastCode = code
        openWifi(code)
    }

    /** Le enciende el Wi-Fi por Bluetooth y se conecta, sin tocar la cámara. */
    fun wake(p: Purpose) {
        _purpose.value = p
        connect(Link.WIFI) {
            _phase.value = Phase.Connecting(Link.WIFI, say.waking)
            val code = bond.wake()
            lastCode = code
            openWifi(code)
        }
    }

    /** Cambia de una cosa a la otra. Si ya hay cámara por Wi-Fi, se vuelve a entrar sin soltar la red. */
    fun want(p: Purpose) {
        // Con una descarga en marcha no se le quita la cámara.
        if (_purpose.value == p || transfers.active.value) return
        _purpose.value = p
        val on = _phase.value as? Phase.Online
        if (on != null && on.remote != (p == Purpose.REMOTE)) when (on.link) {
            Link.WIFI -> connectWifi(lastCode)
            // Por cable manda el modo en el que esté la cámara: compartiendo la tarjeta no se la puede manejar.
            Link.USB -> usbReady()?.takeIf { !usb.isDisk(it) }?.let(::connectUsb)
        }
    }

    /** Lo que hay al otro lado una vez dentro. */
    private sealed interface Line {
        class Card(val source: CameraSource) : Line
        class Steer(val remote: Remote) : Line
    }

    private fun begin(line: Line) = when (line) { is Line.Card -> begin(line.source); is Line.Steer -> steer(line.remote) }

    private fun connect(link: Link, open: suspend () -> Line) {
        connecting?.cancel()
        healing?.cancel()
        connecting = scope.launch {
            try {
                dropSession()
                begin(open())
            } catch (e: CancellationException) {
                throw e
            } catch (e: NeedsGrant) {
                Trace.add("Waiting for access to the card's folder")
                _phase.value = Phase.Grant(e.volume.createOpenDocumentTreeIntent())
            } catch (e: WrongFolder) {
                _phase.value = Phase.Grant(e.intent, wrong = true)
            } catch (e: Exception) {
                Trace.add("Not connected: ${e.javaClass.simpleName} ${e.message}")
                if (link == Link.WIFI) wifi.release()
                _phase.value = Phase.Failed(link, e.explain())
            }
        }
    }

    private val mounts = Mounts(app)

    /** Hace falta que el usuario autorice la carpeta de la tarjeta. */
    private class NeedsGrant(val volume: StorageVolume) : Told(say.grantTitle)

    private fun wire(device: UsbDevice, attempt: Int) = PtpUsbTransport(usb.open(device).also { p -> if (attempt > 0) p.recover() })

    private suspend fun openUsb(device: UsbDevice): Line {
        usb.settle()
        if (usb.isDisk(device)) { _purpose.value = Purpose.CARD; return Line.Card(openDisk(device)) }
        if (_purpose.value == Purpose.REMOTE) try {
            return Line.Steer(insist { Remote.open(Link.USB, wire(device, it)) })
        } catch (_: RemoteRefused) { _purpose.value = Purpose.CARD }
        return try {
            Line.Card(insist { PtpSource.open(Link.USB, wire(device, it)) })
        } catch (e: NoStoreError) {
            // Sin tarjeta a la vista: seguramente está en «PC remoto», y para eso también servimos.
            try { insist { Remote.open(Link.USB, wire(device, it)) } } catch (_: IOException) { throw e }.let { _purpose.value = Purpose.REMOTE; Line.Steer(it) }
        }
    }

    private suspend fun openDisk(device: UsbDevice): CameraSource {
        val s = prefs.now
        val first = if (s.usb == UsbAccess.SYSTEM || (s.usb == UsbAccess.AUTO && s.viaAndroid)) ::openMounted else ::openDirect
        if (s.usb != UsbAccess.AUTO) return first(device)
        val second = if (s.viaAndroid) ::openDirect else ::openMounted
        return try {
            first(device)
        } catch (e: NeedsGrant) {
            throw e
        } catch (e: IOException) {
            if (usb.flow.value !is UsbLink.State.Ready) throw e
            try { second(device) } catch (e2: IOException) { throw if (e2 !is NeedsGrant && !s.viaAndroid) Told(say.notMounted, e) else e2 }
        }
    }

    private suspend fun <T> insist(open: suspend (Int) -> T): T = withContext(Dispatchers.IO) {
        for (n in 0..1) try {
            return@withContext open(n)
        } catch (e: NoStoreError) {
            throw e
        } catch (e: IOException) {
            Trace.add("Cable, attempt ${n + 1}: ${e.message}")
            if (n == 1) throw e
            delay(900)
        }
        error("")
    }

    /** La app habla con la tarjeta sin intermediarios. */
    private suspend fun openDirect(device: UsbDevice): CameraSource {
        val source = insist { DiskSource.open(usb.open(device), prefs.now.reach) { r -> prefs.update { it.copy(reach = r) } } }
        if (prefs.now.viaAndroid) prefs.update { it.copy(viaAndroid = false) }
        return source
    }

    /** Lo que ya tenía montado el móvil antes de enchufar la cámara: su propia microSD, por ejemplo. */
    private var own: Set<String?> = emptySet()

    /** Android monta la tarjeta y nosotros la leemos a través de la carpeta autorizada. */
    private suspend fun openMounted(device: UsbDevice): CameraSource {
        _phase.value = Phase.Connecting(Link.USB, say.mounting, say.mountingNote)
        Trace.add("Reading the card through Android")
        val volumes = mounts.await(own, 25_000)
        if (volumes.isEmpty()) throw Told(say.notMounted)
        for (v in volumes) mounts.granted(v)?.let { uri -> openTree(uri)?.let { return it } }
        throw NeedsGrant(volumes.first())
    }

    /** null si en esa carpeta no hay fotos. */
    private suspend fun openTree(uri: Uri): CameraSource? = withContext(Dispatchers.IO) {
        val store = TreeStore(app.contentResolver, uri)
        try {
            if (!DiskSource.hasPhotos(store)) { Trace.add("No photos in the authorized folder"); return@withContext null }
            Trace.add("Card open through Android")
            if (!prefs.now.viaAndroid) prefs.update { it.copy(viaAndroid = true) }
            DiskSource.of(store, store)
        } catch (e: IOException) {
            store.close(); null
        }
    }

    /** El usuario ha elegido carpeta en el selector de Android. */
    fun useFolder(uri: Uri?) {
        val ask = _phase.value as? Phase.Grant ?: return
        if (uri == null) return
        // Con permiso de escritura si Android lo da: hace falta para poder borrar.
        runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .recoverCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        connect(Link.USB) {
            _phase.value = Phase.Connecting(Link.USB, say.cardOpening)
            openTree(uri)?.let { Line.Card(it) } ?: run {
                runCatching { app.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                throw WrongFolder(ask.intent)
            }
        }
    }

    private class WrongFolder(val intent: Intent) : Told(say.grantWrong)

    private suspend fun openWifi(code: CamCode?): Line {
        _phase.value = Phase.Connecting(Link.WIFI, if (code == null) say.searching else say.joining(code.ssid))
        val route = if (code != null) wifi.join(code) { source?.takeIf { it.link == Link.WIFI }?.close(); studio.remote.value?.takeIf { it.link == Link.WIFI }?.close() }
        else wifi.current() ?: throw Told(say.notOnCameraWifi)
        wifi.bind(route.network)
        if (_purpose.value == Purpose.REMOTE) {
            _phase.value = Phase.Connecting(Link.WIFI, say.remoteOpening)
            return Line.Steer(steerHost(route.host).also { if (code != null) keep(code, it.model) })
        }
        _phase.value = Phase.Connecting(Link.WIFI, say.cardOpening)
        return Line.Card(openHost(route.host).also { s -> if (code != null) keep(code, s.model) })
    }

    /** Entra en modo remoto. Recién soltada la tarjeta, la cámara tarda unos segundos en admitir otra conexión. */
    internal suspend fun steerHost(host: String, port: Int = PtpIpTransport.PORT): Remote = withContext(Dispatchers.IO) {
        val until = System.currentTimeMillis() + 30_000
        var last: IOException? = null
        var refused = 0
        while (System.currentTimeMillis() < until) {
            try {
                return@withContext Remote.open(Link.WIFI, PtpIpTransport(host, port, timeoutMs = 2500))
            } catch (e: RefusedError) {
                throw e
            } catch (e: IOException) {
                Trace.add("Remote control at $host: ${e.javaClass.simpleName} ${e.message}")
                last = e
                if (e is RemoteRefused && ++refused >= 3) throw e
            }
            delay(900)
        }
        throw last as? Told ?: Told(say.noAnswer)
    }

    /**
     * Prueba los tres caminos que se conocen: la sesión de transferencia de Sony, una sesión PTP corriente
     * y el DLNA de las antiguas. El Wi-Fi suele estar listo antes que el servicio, así que insiste.
     */
    internal suspend fun openHost(host: String, port: Int = PtpIpTransport.PORT): CameraSource = withContext(Dispatchers.IO) {
        val until = System.currentTimeMillis() + 40_000
        var refused: RefusedError? = null
        var closed: NoStoreError? = null
        var modern = false
        while (System.currentTimeMillis() < until) {
            for (contents in if (closed == null) listOf(true, false) else listOf(false)) try {
                return@withContext PtpSource.open(Link.WIFI, PtpIpTransport(host, port, timeoutMs = 2500), contents)
            } catch (e: NoStoreError) {
                // Ha hablado con nosotros sin enseñar la tarjeta: queda probar la otra forma de entrar.
                if (closed == null) closed = e
                if (!contents) throw closed
                delay(700)
            } catch (e: RefusedError) {
                refused = e; break
            } catch (e: IOException) {
                Trace.add("PTP/IP at $host: ${e.javaClass.simpleName} ${e.message}")
                break
            }
            // El servicio de fotos arranca más tarde que el Wi-Fi: si la cámara dice que habla PTP, insistimos con él.
            modern = modern || DlnaSource.saysPtp(host)
            if (!modern) try {
                return@withContext DlnaSource.open(host)
            } catch (e: IOException) {
                Trace.add("DLNA at $host: ${e.javaClass.simpleName} ${e.message}")
            }
            refused?.let { throw it }
            delay(800)
        }
        throw closed ?: Told(say.noAnswer)
    }

    private fun keep(code: CamCode, model: String) = prefs.update { s ->
        s.copy(cameras = listOf(SavedCamera(code.ssid, code.password, model)) + s.cameras.filter { it.ssid != code.ssid })
    }

    /** Recupera la conexión a mitad de una descarga. */
    suspend fun reconnect(link: Link, limitMs: Long = 90_000): Boolean = withTimeoutOrNull(limitMs) {
        source?.close()
        studio.remote.value?.close()
        while (true) {
            try {
                val s = if (link == Link.USB) {
                    usb.scan()
                    openUsb((usb.flow.first { it is UsbLink.State.Ready } as UsbLink.State.Ready).device)
                } else openWifi(lastCode)
                if (s is Line.Card) begin(s.source, keepShots = true) else begin(s)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(1500)
            }
        }
        true
    } ?: false

    fun heal(link: Link, limitMs: Long = 90_000, failed: () -> Unit = {}) {
        healing?.cancel()
        healing = scope.launch { if (!reconnect(link, limitMs)) failed() }
    }

    fun retry() {
        when (val p = _phase.value) {
            is Phase.Lost -> if (p.link == Link.WIFI) connectWifi(lastCode) else usbReady()?.let(::connectUsb)
            is Phase.Failed -> if (p.link == Link.WIFI) connectWifi(lastCode) else usbReady()?.let(::connectUsb)
            else -> {}
        }
    }

    private fun usbReady() = (usb.flow.value as? UsbLink.State.Ready)?.device

    fun clearFailure() { if (_phase.value is Phase.Failed || _phase.value is Phase.Grant) _phase.value = Phase.Offline }

    fun cancelConnecting() {
        connecting?.cancel()
        wifi.release()
        _phase.value = Phase.Offline
    }

    fun disconnect() {
        _purpose.value = Purpose.CARD
        connecting?.cancel()
        healing?.cancel()
        transfers.drop()
        Trace.add("Disconnected by the user")
        // La red se suelta después de despedirse, o la cámara se queda esperando.
        val bye = dropSession()
        scope.launch { bye?.join(); if (source == null && connecting?.isActive != true) wifi.release() }
        _shots.value = emptyList()
        _phase.value = Phase.Offline
    }

    private fun dropSession(): Job? {
        session?.cancel()
        curator.stop()
        val s = source
        source = null
        _reading.value = null
        _indexing.value = null
        val r = studio.end()
        return if (s == null && r == null) null else scope.launch(Dispatchers.IO) { s?.let { it.leave(); it.close() }; r?.let { it.leave(); it.close() } }
    }

    /** Empieza a manejar la cámara. */
    internal fun steer(r: Remote) {
        session?.cancel()
        _shots.value = emptyList()
        _phase.value = Phase.Online(r.link, r.model, remote = true)
        session = scope.launch {
            launch {
                r.alive.first { !it }
                if (studio.remote.value !== r) return@launch
                _phase.value = Phase.Lost(r.link, r.model)
                if (r.link == Link.WIFI && wifi.current() != null) heal(Link.WIFI, 20_000) { _phase.value = Phase.Lost(r.link, r.model) }
            }
            studio.run(r)
        }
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
                if (source === s && s.link == Link.WIFI && !transfers.active.value && wifi.current() != null) heal(Link.WIFI, 20_000) { _phase.value = Phase.Lost(s.link, s.model) }
            }
            try {
                read(s, keepShots)
                if (s.model != (_phase.value as? Phase.Online)?.model) (_phase.value as? Phase.Online)?.let { _phase.value = it.copy(model = s.model) }
                curator.start(s)
                index(s)
                while (true) { delay(15_000); s.ping() }
            } catch (e: IOException) {
                Trace.add("Session interrupted: ${e.javaClass.simpleName} ${e.message}")
                _trouble.value = e.explain(say.lostCamera)
                _reading.value = null
                _indexing.value = null
            }
        }
    }

    /** Las copias que siguen en el móvil. Las apartadas también cuentan: están en su .zip y no hace falta volver a traerlas. */
    private suspend fun copies(): (Shot) -> String? = withContext(Dispatchers.IO) {
        val all = ledger.saved()
        val alive = saver.existing(all.map { it.uri })
        val (ok, gone) = all.partition { it.uri in alive }
        ledger.forget(gone.map { it.key })
        _total.value = ok.size
        attic.load()
        val copies = Known(ok.map { it.key to it.uri }); val aside = Known(attic.items.value.map { it.shot.key to ASIDE + it.name })
        ({ copies.find(it) ?: aside.find(it) })
    }

    /** Han cambiado las copias del móvil: se vuelve a mirar cuáles hay de lo que enseña la cámara. */
    internal suspend fun recount() {
        val find = copies()
        val old = _saved.value; val still = withContext(Dispatchers.IO) { saver.existing(old.values.filter { !it.startsWith(ASIDE) }) }
        val now = HashMap<String, String>()
        for (s in _shots.value) (find(s) ?: old[s.key]?.takeIf { it in still })?.let { now[s.key] = it }
        _saved.value = now
    }

    private suspend fun read(s: CameraSource, quiet: Boolean) {
        val copies = copies()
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
                val uri = copies(shot) ?: gallery["${shot.name.lowercase()}|${shot.size}"].takeIf { shot.size > 0 }
                if (uri != null) have[shot.key] = uri
            }
            if (!quiet) publish()
            _reading.value = Count(b.seen, b.total)
        }
        publish()
        _reading.value = null
    }

    /** Con cable leemos la cabecera de cada foto: objetivo, ISO, focal, GPS. Y la de cada vídeo: con qué curva se grabó. */
    private suspend fun index(s: CameraSource) {
        if (s.canPeek) {
            val todo = _shots.value.filter { it.key !in _metas.value }
            for ((i, shot) in todo.withIndex()) {
                if (!s.canPeek) break
                // Con una descarga en marcha, la cámara es toda para ella.
                transfers.active.first { !it }
                if (shot.kind == Kind.VIDEO) {
                    // De un vídeo solo interesa la curva, y son unos pocos KB.
                    val g = try { Rushes.gamma(shot.size) { at, n -> s.peek(shot, at, n, Lane.Priority.IDLE) } } catch (_: MovedError) { null }
                    learn(shot, Meta(gamma = g))
                    if (i % 5 == 0) _indexing.value = Count(i, todo.size)
                    continue
                }
                val head = try { s.peek(shot, 0, minOf(if (s.link == Link.USB) Images.HEAD.toLong() else 48L * 1024, shot.size).toInt(), Lane.Priority.IDLE) } catch (_: MovedError) { null } ?: continue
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
        val geo = Geocoder(app, say.locale)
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

    /** Copias que se guardaron incompletas: cuentan como no descargadas hasta que llegue una buena. */
    @Volatile var broken: Map<String, String> = emptyMap(); private set

    /** Repasa una vez cada foto guardada. Hasta la 1.3, una descarga por Wi-Fi podía quedarse a medias sin avisar. */
    private suspend fun audit() = withContext(Dispatchers.IO) {
        broken = ledger.broken()
        val done = ledger.audited()
        val rows = ledger.saved().filter { it.uri !in done && shotOf(it.key)?.let { s -> s.kind != Kind.VIDEO } == true }
        if (rows.isEmpty()) return@withContext
        val alive = saver.existing(rows.map { it.uri })
        var bad = 0
        for (r in rows) {
            // Lo primero son las descargas.
            transfers.active.first { !it }
            if (r.uri !in alive) continue
            val sound = try { images.sound(shotOf(r.key)!!.kind) { saver.read(r.uri) } } catch (_: Exception) { continue }
            ledger.audit(r.key, r.uri, sound)
            if (!sound) {
                bad++
                Trace.add("${r.key.substringBefore('|')}: the saved copy is incomplete")
                ledger.forget(listOf(r.key))
                withContext(Dispatchers.Main) { broken = broken + (r.key to r.uri); _saved.value = _saved.value - r.key; _total.value = (_total.value - 1).coerceAtLeast(0) }
            }
        }
        Trace.add("Checked ${rows.size} saved photos, $bad incomplete")
        if (bad > 0) _notice.value = say.brokenCopies(bad)
    }

    /** La última foto JPG guardada, para enseñar con ella la compresión. */
    suspend fun sample(): Squeeze.Sample? = withContext(Dispatchers.IO) {
        ledger.saved().asReversed().asSequence().filter { shotOf(it.key)?.kind == Kind.JPEG }.take(5).firstNotNullOfOrNull { Squeeze.sample(app, it.uri) }
    }

    /** La última foto guardada, en pequeño: con ella se enseña qué hace cada LUT. */
    suspend fun lastPhoto(side: Int): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        ledger.saved().asReversed().asSequence().filter { shotOf(it.key)?.kind == Kind.JPEG }.take(5).firstNotNullOfOrNull { r -> runCatching { images.pictureOf(Kind.JPEG, side) { saver.read(r.uri) } }.getOrNull() }?.let { b -> if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b }?.let { b -> val k = side.toFloat() / maxOf(b.width, b.height); if (k >= 1f) b else android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) }
    }

    /** Los vídeos en log que se han bajado de la cámara y siguen en el móvil, los últimos primero. */
    suspend fun logs(): List<String> = withContext(Dispatchers.IO) {
        val m = _metas.value; val l = ledger.saved().filter { m[it.key]?.gamma?.log == true }; if (l.isEmpty()) return@withContext emptyList()
        val alive = saver.existing(l.map { it.uri }); l.filter { it.uri in alive }.sortedByDescending { shotOf(it.key)?.takenAt ?: 0 }.map { it.uri }.take(16)
    }

    internal fun markSaved(shot: Shot, uri: String) {
        ledger.remember(shot, uri)
        ledger.audit(shot.key, uri, true)
        if (shot.key in broken) { ledger.mended(shot.key); broken = broken - shot.key }
        _saved.value = _saved.value + (shot.key to uri)
        _total.value += 1
    }

    /** Ya no están en la tarjeta. Las copias del móvil, si las hay, siguen apuntadas. */
    internal fun erased(keys: Set<String>) { _shots.value = _shots.value.filter { it.key !in keys } }

    /** Fotos que ya estaban en el móvil y ahora están en nuestra carpeta: cuentan como descargadas. */
    internal suspend fun adopt(found: List<Triple<Shot, String, Meta?>>) = withContext(Dispatchers.IO) {
        for ((shot, uri, _) in found) ledger.remember(shot, uri)
        val facts = found.mapNotNull { (s, _, m) -> m?.let { s.key to it } }.toMap().filterKeys { it !in _metas.value }
        ledger.putMeta(facts)
        val known = Known(found.map { it.first.key to it.second })
        withContext(Dispatchers.Main) {
            _metas.value = _metas.value + facts
            _total.value = ledger.saved().size
            _saved.value = _saved.value + _shots.value.filter { it.key !in _saved.value }.mapNotNull { s -> known.find(s)?.let { s.key to it } }
        }
    }

    // Álbumes

    private val tidy = Mutex()

    /** Cambia los álbumes con [change] y, después, lleva las copias del móvil a su carpeta. */
    private fun shelve(former: Set<String> = emptySet(), change: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            tidy.withLock {
                change()
                _shelves.value = ledger.shelves()
                val now = _shelves.value
                val rows = ledger.saved().mapNotNull { r -> shotOf(r.key)?.let { Triple(r.key, r.uri, it) } }
                val moved = saver.arrange(rows, prefs.now, former, now::of)
                if (moved.isNotEmpty()) {
                    moved.forEach { (k, u) -> ledger.moved(k, u) }
                    _saved.value = _saved.value.mapValues { (k, u) -> moved[k] ?: u }
                }
            }
        }
    }

    /** Con el nombre de otro que ya existe, se usa ese. */
    private fun albumCalled(name: String): Long = _shelves.value.albums.firstOrNull { it.name.equals(name, true) }?.id ?: ledger.newAlbum(name)

    /** Fotos sueltas y días enteros a un álbum, existente ([album]) o nuevo ([name]). Sin ninguno de los dos, fuera de cualquier álbum. */
    fun addToAlbum(album: Long?, name: String?, keys: Set<String>, days: Set<LocalDate>) = shelve {
        val clean = name?.let(Shelves::clean)
        val id = album ?: clean?.let(::albumCalled) ?: Shelves.NONE
        ledger.shelve(id, keys, days, if (days.isEmpty()) emptyList() else _shots.value.filter { it.day in days }.map { it.key })
    }

    fun renameAlbum(a: Album, name: String) {
        val clean = Shelves.clean(name) ?: return
        if (clean == a.name || _shelves.value.albums.any { it.id != a.id && it.name.equals(clean, true) }) return
        shelve(setOf(a.name)) { ledger.renameAlbum(a.id, clean) }
    }

    /** Deshace el álbum. Las fotos vuelven a la carpeta principal. */
    fun dropAlbum(a: Album) = shelve(setOf(a.name)) { ledger.dropAlbum(a.id) }

    /** Lo que hay en el móvil, por álbumes. Lo más reciente, delante. */
    suspend fun stacks(): List<Stack> = withContext(Dispatchers.IO) {
        val now = _shelves.value
        val rows = ledger.saved()
        val alive = saver.existing(rows.map { it.uri })
        val by = rows.filter { it.uri in alive }.mapNotNull { r -> shotOf(r.key)?.let { it to r.uri } }.sortedByDescending { it.first.takenAt }.groupBy({ now.of(it.first)?.id }, { it.second })
        listOfNotNull(by[null]?.let { Stack(null, it) }) + now.albums.map { Stack(it, by[it.id].orEmpty()) }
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
            if (ok) begin(s) else { _reading.value = null; _notice.value = say.cameraKeepsRest }
        }
    }

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice
    fun noticeSeen() { _notice.value = null }

    /** Enciende o apaga el reconocimiento de fotos; al encenderlo se pone con lo que haya en la tarjeta. */
    fun recognize(on: Boolean) { prefs.update { it.copy(recognize = on) }; val s = source; if (on && s != null && _reading.value == null) curator.start(s) else curator.stop() }

    fun rescan() { source?.let { begin(it, keepShots = true) } }
}
