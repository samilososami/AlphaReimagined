package app.alphareimagined

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.alphareimagined.core.Advert
import app.alphareimagined.core.Blue
import app.alphareimagined.core.Link
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import app.alphareimagined.data.SavedBlue
import app.alphareimagined.link.BlueLink
import app.alphareimagined.link.CamCode
import app.alphareimagined.link.Cord
import app.alphareimagined.link.Haste
import app.alphareimagined.link.Nearby
import app.alphareimagined.link.Radio
import app.alphareimagined.link.hold
import app.alphareimagined.link.shutter
import app.alphareimagined.link.sleep
import app.alphareimagined.link.wakeWifi
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Si el móvil puede hacer de mando. [OFF]: está desactivado en el menú de la cámara. [REFUSED]: está activado, y aun así no lo admite. */
enum class Commander { CHECKING, READY, OFF, REFUSED }

/** Cómo va el Bluetooth con la cámara. */
data class Tie(
    val on: Boolean = false, val battery: Int? = null, val rolling: Boolean = false,
    /** Lo que ofrece: mando, ubicación y Wi-Fi. */
    val commander: Commander = Commander.CHECKING, val location: Boolean = false, val wifi: Boolean = false,
    /** Cuándo se mandó la última ubicación y con qué precisión en metros. */
    val sent: Long = 0, val within: Int = 0, val refusal: String? = null,
    /** Se la oye, pero está apagada. */
    val asleep: Boolean = false,
    /** Con el mando: si ha enfocado y cuántas fotos ha hecho. */
    val focused: Boolean = false, val taken: Int = 0,
    /** Lo que contestó al rechazar el mando. */
    val code: Int = 0,
)

/** La cámara emparejada por Bluetooth: ubicación en las fotos, mando a distancia, apagarla y despertarle el Wi-Fi. */
class Bond(private val hub: Hub, val link: Radio = BlueLink(hub.app)) {
    private val _tie = MutableStateFlow(Tie())
    val tie: StateFlow<Tie> = _tie
    private val _trouble = MutableStateFlow<String?>(null)
    val trouble: StateFlow<String?> = _trouble
    /** Hay alguien con la pantalla de Bluetooth delante. */
    private val watched = MutableStateFlow(false)
    /** La app está abierta. */
    private val near = MutableStateFlow(false)
    private val wire = MutableStateFlow<Cord?>(null)
    /** Cuántas órdenes hay a medias: mientras haya alguna, la conexión no se cierra. */
    private val busy = MutableStateFlow(0)
    private val door = Mutex()
    /** Recién apagada no se la busca: con «Conex. dur. APAG.», conectarse la volvería a encender. */
    @Volatile private var quietUntil = 0L

    /** Quien pide ahora la conexión, si hay alguien. */
    private var wanted: Want? = null

    private data class Want(val camera: SavedBlue, val haste: Haste, val geotag: Boolean)

    init {
        // Fuera del constructor: hace falta que el resto de la app exista ya.
        hub.scope.launch(Dispatchers.Main) {
            // Por Wi-Fi las dos radios se estorban: la conexión de fondo se suelta, salvo que se esté usando.
            val wifi = hub.phase.map { p -> (p as? Phase.Online)?.link == Link.WIFI || (p as? Phase.Connecting)?.link == Link.WIFI }.distinctUntilChanged()
            combine(hub.prefs.flow.map { it.blue to it.geotag }.distinctUntilChanged(), watched, near, wifi) { (b, geo), w, n, air ->
                if (b == null) null else if (w) Want(b, Haste.NOW, geo) else if (n && !air) Want(b, Haste.SOON, geo) else if (geo) Want(b, Haste.WHENEVER, true) else null
            }.distinctUntilChanged().collectLatest { w -> wanted = w; if (w != null) keep(w) else { busy.first { it == 0 }; drop(); _tie.value = Tie() } }
        }
    }

    fun watch(on: Boolean) { watched.value = on }
    fun near(on: Boolean) { near.value = on }
    fun troubleSeen() { _trouble.value = null }

    private fun drop() { wire.value?.close(); wire.value = null }
    private fun now0() = SystemClock.elapsedRealtime()

    /** La conexión abierta o, si no la hay, una nueva. Nunca dos a la vez con la misma cámara. */
    private suspend fun enter(address: String): Cord = door.withLock { wire.value?.takeIf { it.alive.value } ?: link.connect(address).also { drop(); wire.value = it } }

    /**
     * Mantiene la conexión mientras haga falta. Antes de conectar espera a que la cámara se anuncie encendida: así, al
     * apagarla se pierde, al encenderla vuelve sola, y no se la despierta sin querer.
     */
    private suspend fun keep(want: Want) {
        // La cámara decide si admite el mando en el momento de conectar. Si lo rechaza, se corta y se entra otra vez.
        var misses = 0
        while (true) {
            if (!link.allowed() || !link.on) { drop(); _tie.value = Tie(); delay(2000); continue }
            var again = false
            try {
                delay(quietUntil - now0())
                val ad = if (wire.value?.alive?.value == true) null else await(want)
                val w = enter(want.camera.address)
                live(w) { s ->
                    if (s == 0) misses = 0 else misses++
                    // Compartiendo la ubicación no se corta para insistir: la cámara no admite las dos cosas a la vez.
                    val sure = misses >= 2 || want.geotag
                    val state = when { s == 0 -> Commander.READY; !sure || want.haste != Haste.NOW -> Commander.CHECKING; s == NONE || ad?.remote == false -> Commander.OFF; else -> Commander.REFUSED }
                    Trace.add("Bluetooth: remote ${state.name.lowercase()}, answer $s")
                    _tie.update { it.copy(commander = state, code = s) }
                    // Con la pantalla delante se sigue mirando, por si se está activando en el menú de la cámara.
                    if (s != 0 && want.haste == Haste.NOW && !want.geotag) {
                        if (sure) { delay(LOOK_AGAIN); busy.first { it == 0 } }
                        again = true
                        w.close()
                    }
                }
            } catch (e: IOException) {
                Trace.add("Bluetooth: ${e.message}")
            } catch (e: SecurityException) {
                // Han quitado el permiso con la app abierta.
                Trace.add("Bluetooth: permission withdrawn")
            }
            drop()
            if (again) { delay(500); continue }
            misses = 0
            _tie.update { Tie(refusal = it.refusal, asleep = it.asleep) }
            delay(if (want.haste == Haste.NOW) 1500 else 4000)
        }
    }

    /**
     * Espera a que la cámara se anuncie encendida, o a que alguien abra la conexión por otro motivo. null si no se la oye:
     * puede estar enlazada sin anunciarse, y entonces se intenta a ciegas.
     */
    private suspend fun await(want: Want): Advert? {
        fun heard(good: (Advert) -> Boolean) = merge(link.spot(want.camera.address, want.haste).onEach { a -> if (!a.awake && !_tie.value.asleep) _tie.value = Tie(asleep = true) }.filter { good(it) }, wire.filter { it?.alive?.value == true }.map { null })
        val any = if (want.haste == Haste.WHENEVER) heard { true }.first() else withTimeoutOrNull(UNHEARD) { heard { true }.first() }
        val ad = if (any == null || any.awake) any else heard { it.awake }.first()
        if (ad != null) Trace.add("Bluetooth: camera on, remote ${when (ad.remote) { true -> "allowed"; false -> "off in its menu"; null -> "not stated" }}")
        return ad
    }

    /** Mientras dure la conexión. [tried] recibe lo que contesta la cámara al probar el mando. */
    private suspend fun live(w: Cord, tried: suspend (Int) -> Unit) = coroutineScope {
        fun offered(t: Tie) = t.copy(on = true, asleep = false, location = w.has(Blue.PLACE), wifi = w.has(Blue.WIFI))
        // Reconectando por el mando no se empieza de cero: en pantalla no ha cambiado nada.
        _tie.update { offered(if (it.on) it else Tie(refusal = it.refusal)) }
        val jobs = listOf(
            launch {
                w.news.collect { (c, b) ->
                    when (c) {
                        Blue.BATTERY -> Blue.battery(b)?.let { p -> _tie.update { it.copy(battery = p) } }
                        Blue.ECHO -> Blue.event(b)?.let { (e, on) ->
                            _tie.update { when (e) { Blue.Event.FOCUS -> it.copy(focused = on); Blue.Event.SHUTTER -> it.copy(taken = it.taken + if (on) 1 else 0); Blue.Event.MOVIE -> { tells = true; it.copy(rolling = on) }; Blue.Event.REFUSED -> it } }
                        }
                    }
                }
            },
            launch { w.stale.collect { if (it) { w.settle(); _tie.update(::offered) } } },
            launch {
                w.read(Blue.BATTERY)?.let(Blue::battery)?.let { p -> _tie.update { it.copy(battery = p) } }
                w.follow(Blue.BATTERY)
                launch { tried(if (!w.has(Blue.BUTTON)) NONE else { w.follow(Blue.ECHO); w.write(Blue.BUTTON, Blue.PROBE) }) }
                hub.prefs.flow.map { it.geotag }.distinctUntilChanged().collectLatest { on -> if (on) guide(w) else _tie.update { it.copy(sent = 0, refusal = null) } }
            },
        )
        w.alive.first { !it }
        jobs.forEach { it.cancel() }
    }

    // Ubicación

    fun canLocate() = hub.app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun places(): Flow<Location> = callbackFlow {
        val lm = hub.app.getSystemService(LocationManager::class.java)
        val all = lm.allProviders
        // La combinada elige sola entre satélites, Wi-Fi y antenas. Sin ella, satélites y red a la vez.
        val use = if (Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in all) listOf(LocationManager.FUSED_PROVIDER) else listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { it in all }
        val l = LocationListener { trySend(it) }
        for (p in use) { lm.getLastKnownLocation(p)?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 120e9 }?.let { trySend(it) }; lm.requestLocationUpdates(p, 5000, 0f, l, Looper.getMainLooper()) }
        awaitClose { lm.removeUpdates(l) }
    }

    /** Le va diciendo a la cámara dónde está. Ella lo guarda en cada foto que hace. */
    private suspend fun guide(w: Cord) {
        if (!w.has(Blue.PLACE) || !canLocate()) return
        w.follow(Blue.STATUS)
        val zone = Blue.wantsZone(w.read(Blue.FEATURES))
        val locked = w.write(Blue.LOCK, Blue.ON)
        if (locked > 0) { _tie.update { it.copy(refusal = if (locked == 157) say.locationOff else if (locked == 159) say.locationTaken else say.locationRefused) }; return }
        w.write(Blue.ENABLE, Blue.ON)
        _tie.update { it.copy(refusal = null) }
        var here: Location? = null
        var n = 0
        try {
            coroutineScope {
                val listen = launch { places().collect { l -> val h = here; if (h == null || l.accuracy <= h.accuracy * 1.5f || l.elapsedRealtimeNanos - h.elapsedRealtimeNanos > 15e9) here = l } }
                try {
                    // La cámara da por perdida la ubicación si deja de llegar: se repite aunque no se haya cambiado de sitio.
                    while (w.alive.value) {
                        val l = here
                        if (l == null) { delay(500); continue }
                        val s = w.write(Blue.PLACE, Blue.place(l.latitude, l.longitude, Instant.now(), ZoneId.systemDefault(), zone))
                        if (s == 0) { if (n++ == 0) Trace.add("Bluetooth: location sent, within ${l.accuracy.toInt()} m"); _tie.update { it.copy(sent = SystemClock.elapsedRealtime(), within = l.accuracy.toInt(), refusal = null) } }
                        else if (s > 0) { _tie.update { it.copy(refusal = say.locationRefused) }; delay(10_000) }
                        delay(5000)
                    }
                } finally { listen.cancel() }
            }
        } finally {
            // Sin esto la cámara no dejaría que otra app le mandase la suya.
            withContext(NonCancellable) { if (w.alive.value) { w.write(Blue.ENABLE, Blue.OFF); w.write(Blue.LOCK, Blue.OFF) } }
        }
    }

    fun geotag(on: Boolean) {
        hub.prefs.update { it.copy(geotag = on) }
        serve()
    }

    /** Con la ubicación en marcha hace falta un servicio a la vista, o Android la corta al salir de la app. */
    fun serve() {
        if (hub.prefs.now.geotag && hub.prefs.now.blue != null && link.allowed() && canLocate())
            runCatching { ContextCompat.startForegroundService(hub.app, Intent(hub.app, BondService::class.java)) }.onFailure { Trace.add("Location service not started: ${it.message}") }
        else hub.app.stopService(Intent(hub.app, BondService::class.java))
    }

    // Emparejar

    fun search(): Flow<List<Nearby>> = link.search()

    suspend fun pair(n: Nearby): Boolean = try {
        val w = link.pair(n)
        door.withLock { drop(); wire.value = w }
        hub.prefs.update { it.copy(blue = SavedBlue(n.address, n.name)) }
        true
    } catch (e: IOException) { _trouble.value = e.explain(); false } catch (_: SecurityException) { _trouble.value = say.blueAllowNote; false }

    /** Deja de usarla y borra el emparejamiento del móvil. */
    fun forget() {
        val address = hub.prefs.now.blue?.address
        hub.prefs.update { it.copy(blue = null, geotag = false) }; serve(); drop(); _tie.value = Tie()
        if (address != null && !runCatching { link.forget(address) }.getOrDefault(false)) _trouble.value = say.unpairByHand
    }

    // Órdenes

    private suspend fun now(): Cord = wire.value?.takeIf { it.alive.value } ?: enter(hub.prefs.now.blue?.address ?: throw Told(say.blueNotFound))

    private suspend fun <T> using(f: suspend () -> T): T { busy.update { it + 1 }; try { return f() } finally { busy.update { it - 1 }; if (busy.value == 0 && wanted == null) drop() } }

    private var pressing: Job? = null
    /** Al disparar en manual la cámara no dice que ha enfocado: visto una vez, ya no se la espera. */
    private var mute = false
    /** Si la cámara avisa de cuándo graba. Si no, se supone que ha hecho caso. */
    private var tells = false

    /** El disparador en sus dos tiempos: enfoca hasta que [full] conteste y, si es que sí, hace la foto y sigue mientras dure [hold]. */
    fun shoot(full: suspend () -> Boolean = { true }, hold: suspend () -> Unit) = act { w ->
        val before = _tie.value.taken
        w.shutter(if (mute) 150 else 900, { sharp -> mute = !sharp }, full, hold).also { if (it == 0 && _tie.value.taken == before) mute = false }
    }
    fun roll() = act { w -> val was = _tie.value.rolling; w.hold(Blue.MOVIE) { delay(80) }.also { s -> if (s == 0 && !tells) { delay(1200); if (!tells) _tie.update { it.copy(rolling = !was) } } } }
    fun zoom(closer: Boolean, hold: suspend () -> Unit) = act { w -> w.hold(if (closer) Blue.TELE else Blue.WIDE, hold) }

    private fun act(f: suspend (Cord) -> Int) {
        val before = pressing
        pressing = hub.scope.launch {
            before?.join()
            using {
                try {
                    val w = now(); val s = f(w)
                    if (s != 0) {
                        Trace.add("Bluetooth: button refused, status $s")
                        _trouble.value = say.blueButtonRefused(s)
                        // Lo admitía al conectar y ya no: se vuelve a entrar para saber por qué.
                        _tie.update { it.copy(commander = Commander.CHECKING) }; w.close()
                    }
                } catch (e: IOException) { _trouble.value = e.explain() } catch (_: SecurityException) { _trouble.value = say.blueAllowNote }
            }
        }
    }

    fun sleep() {
        hub.scope.launch {
            using {
                try {
                    // Se quita de en medio antes de mandar la orden: al cortarse la conexión, ya no se la busca.
                    val w = now(); quietUntil = now0() + REST
                    if (w.sleep()) _tie.value = Tie(asleep = true) else { quietUntil = 0; _trouble.value = say.sleepRefused }
                } catch (e: IOException) { quietUntil = 0; _trouble.value = e.explain() } catch (_: SecurityException) { _trouble.value = say.blueAllowNote }
            }
        }
    }

    internal suspend fun wake(): CamCode = using {
        val w = try { now() } catch (e: SecurityException) { throw Told(say.blueAllowNote, e) }
        w.wakeWifi()
    }

    private companion object {
        /** Lo que se busca a la cámara antes de intentar conectar a ciegas. */
        const val UNHEARD = 15_000L
        /** Cada cuánto se vuelve a mirar si ya admite el mando. */
        const val LOOK_AGAIN = 8_000L
        /** Lo que tarda en apagarse del todo. */
        const val REST = 12_000L
        /** No ofrece el mando siquiera. */
        const val NONE = -4
    }
}
