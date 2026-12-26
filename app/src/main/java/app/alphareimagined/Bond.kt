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
import app.alphareimagined.core.Blue
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import app.alphareimagined.data.SavedBlue
import app.alphareimagined.link.BlueLink
import app.alphareimagined.link.CamCode
import app.alphareimagined.link.Nearby
import app.alphareimagined.link.Wire
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Cómo va el Bluetooth con la cámara. */
data class Tie(
    val on: Boolean = false, val battery: Int? = null, val rolling: Boolean = false,
    /** Lo que ofrece: mando, ubicación y Wi-Fi. */
    val remote: Boolean = false, val location: Boolean = false, val wifi: Boolean = false,
    /** Cuándo se mandó la última ubicación y con qué precisión en metros. */
    val sent: Long = 0, val within: Int = 0, val refusal: String? = null,
)

/** La cámara emparejada por Bluetooth: ubicación en las fotos, mando a distancia, apagarla y despertarle el Wi-Fi. */
class Bond(private val hub: Hub) {
    val link = BlueLink(hub.app)
    private val _tie = MutableStateFlow(Tie())
    val tie: StateFlow<Tie> = _tie
    private val _trouble = MutableStateFlow<String?>(null)
    val trouble: StateFlow<String?> = _trouble
    /** Hay alguien con la pantalla de Bluetooth delante. */
    private val watched = MutableStateFlow(false)
    private val wire = MutableStateFlow<Wire?>(null)

    init {
        hub.scope.launch {
            combine(hub.prefs.flow.map { it.blue to it.geotag }.distinctUntilChanged(), watched) { (b, geo), w -> b.takeIf { geo || w } to w }.distinctUntilChanged().collectLatest { (b, w) -> if (b != null) keep(b, w) }
        }
    }

    fun watch(on: Boolean) { watched.value = on }
    fun troubleSeen() { _trouble.value = null }

    /** Mantiene la conexión mientras haga falta. Al apagar la cámara se pierde, y al encenderla vuelve sola. */
    private suspend fun keep(b: SavedBlue, eager: Boolean) {
        while (true) {
            if (!link.allowed() || !link.on) { delay(2000); continue }
            try {
                // Ya abierta por otro motivo, se aprovecha.
                val w = wire.value?.takeIf { it.alive.value } ?: link.connect(b.address, patient = !eager)
                wire.value = w
                live(w)
            } catch (e: CancellationException) {
                // Solo cambia quién mira: la conexión la recoge el siguiente, y si no hay nadie se cierra.
                withContext(NonCancellable) { if (!hub.prefs.now.geotag && !watched.value) { wire.value?.close(); wire.value = null; _tie.value = Tie() } }
                throw e
            } catch (e: IOException) {
                Trace.add("Bluetooth: ${e.message}")
            } catch (e: SecurityException) {
                // Han quitado el permiso con la app abierta.
                Trace.add("Bluetooth: permission withdrawn")
            }
            wire.value?.close(); wire.value = null
            _tie.update { Tie(refusal = it.refusal) }
            delay(if (eager) 1500 else 4000)
        }
    }

    private suspend fun live(w: Wire) = coroutineScope {
        _tie.value = Tie(true, remote = w.has(Blue.BUTTON), location = w.has(Blue.PLACE), wifi = w.has(Blue.WIFI))
        val jobs = listOf(
            launch {
                w.news.collect { (c, b) ->
                    when (c) {
                        Blue.BATTERY -> Blue.battery(b)?.let { p -> _tie.update { it.copy(battery = p) } }
                        // 02 D5 20: grabando; 02 D5 00: parada.
                        Blue.ECHO -> if (b.size >= 3 && b[1] == 0xD5.toByte()) _tie.update { it.copy(rolling = b[2].toInt() and 0x20 != 0) }
                    }
                }
            },
            launch {
                w.read(Blue.BATTERY)?.let(Blue::battery)?.let { p -> _tie.update { it.copy(battery = p) } }
                w.follow(Blue.BATTERY); w.follow(Blue.ECHO)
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
    private suspend fun guide(w: Wire) {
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
        val w = link.pair(n.address)
        wire.value?.close(); wire.value = w
        hub.prefs.update { it.copy(blue = SavedBlue(n.address, n.name)) }
        true
    } catch (e: IOException) { _trouble.value = e.explain(); false } catch (_: SecurityException) { _trouble.value = say.blueAllowNote; false }

    fun forget() { hub.prefs.update { it.copy(blue = null, geotag = false) }; serve(); wire.value?.close(); wire.value = null; _tie.value = Tie() }

    // Órdenes

    private suspend fun now(): Wire = wire.value?.takeIf { it.alive.value } ?: link.connect(hub.prefs.now.blue?.address ?: throw Told(say.blueNotFound))

    private var pressing: Job? = null
    /** Pulsa el disparador entero, en el orden que espera la cámara, y lo mantiene mientras dure [hold]. */
    fun shoot(hold: suspend () -> Unit) { act { w -> w.hold(Blue.HALF) { delay(250); w.hold(Blue.FULL) { delay(80); hold() } } } }
    fun roll() = act { w -> w.hold(Blue.MOVIE) { delay(80) }.also { ok -> if (ok) _tie.update { it.copy(rolling = !it.rolling) } } }
    fun zoom(closer: Boolean, hold: suspend () -> Unit) = act { w -> w.hold(if (closer) Blue.TELE else Blue.WIDE, hold) }

    private fun act(f: suspend (Wire) -> Boolean) {
        val before = pressing
        pressing = hub.scope.launch {
            before?.join()
            try { if (!f(now())) _trouble.value = say.blueButtonRefused } catch (e: IOException) { _trouble.value = e.explain() } catch (_: SecurityException) { _trouble.value = say.blueAllowNote }
        }
    }

    fun sleep() { hub.scope.launch { try { if (now().write(Blue.SETUP, Blue.SLEEP) != 0) _trouble.value = say.sleepRefused } catch (e: IOException) { _trouble.value = e.explain() } catch (_: SecurityException) { _trouble.value = say.blueAllowNote } } }

    internal suspend fun wake(): CamCode {
        val mine = wire.value?.alive?.value != true
        val w = try { now() } catch (e: SecurityException) { throw Told(say.blueAllowNote, e) }
        return try { w.wakeWifi() } finally { if (mine && wire.value !== w) withTimeoutOrNull(500) { w.close() } }
    }
}
