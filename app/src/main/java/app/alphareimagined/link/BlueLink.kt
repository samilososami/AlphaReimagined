package app.alphareimagined.link

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import app.alphareimagined.core.Advert
import app.alphareimagined.core.Blue
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Una cámara encontrada al buscar. */
data class Nearby(val address: String, val name: String, val advert: Advert, val strength: Int)

/** Con cuánta prisa se busca: con la pantalla delante, con la app abierta o con el móvil en el bolsillo. */
enum class Haste(val mode: Int) { NOW(ScanSettings.SCAN_MODE_LOW_LATENCY), SOON(ScanSettings.SCAN_MODE_BALANCED), WHENEVER(ScanSettings.SCAN_MODE_LOW_POWER) }

/** La radio del móvil: buscar cámaras, emparejarlas y conectarse. */
interface Radio {
    val exists: Boolean
    val on: Boolean
    fun allowed(): Boolean
    /** Las cámaras que hay cerca, según van apareciendo. */
    fun search(): Flow<List<Nearby>>
    /** Los anuncios de una cámara concreta. Los emite mientras no tenga a nadie conectado. */
    fun spot(address: String, haste: Haste): Flow<Advert>
    suspend fun connect(address: String): Cord
    suspend fun pair(n: Nearby): Cord
    /** Borra el emparejamiento del móvil. false si Android no lo permite. */
    fun forget(address: String): Boolean
}

/** Una conexión abierta con la cámara. */
interface Cord : Closeable {
    val alive: StateFlow<Boolean>
    /** Lo que la cámara avisa por su cuenta. */
    val news: SharedFlow<Pair<Int, ByteArray>>
    /** La cámara ha cambiado lo que ofrece y hay que volver a preguntárselo, con [settle]. */
    val stale: StateFlow<Boolean>
    suspend fun settle()
    fun has(c: Int): Boolean
    suspend fun bond()
    suspend fun read(c: Int): ByteArray?
    /** 0 si ha ido bien; si no, el motivo de la cámara, o un número negativo si ni ha llegado. */
    suspend fun write(c: Int, b: ByteArray): Int
    /** Pide que avise de los cambios. */
    suspend fun follow(c: Int): Boolean
}

/** Pulsa y suelta. Pase lo que pase en medio, se suelta: un botón que se queda pulsado deja la cámara atascada. */
suspend fun Cord.hold(button: Pair<ByteArray, ByteArray>, during: suspend () -> Unit): Int {
    val s = write(Blue.BUTTON, button.first)
    if (s != 0) return s
    try { during() } finally { withContext(NonCancellable) { write(Blue.BUTTON, button.second) } }
    return 0
}

/**
 * El disparador del mando, en sus dos tiempos. A medias enfoca, y así se queda mientras [full] no conteste: con true aprieta
 * del todo y lo mantiene mientras dure [hold]; con false suelta sin hacer la foto. [focusing] es cuánto se espera a que la
 * cámara diga que ha enfocado; en manual no dice nada, y se dispara igual.
 */
suspend fun Cord.shutter(focusing: Long, focused: (Boolean) -> Unit = {}, full: suspend () -> Boolean = { true }, hold: suspend () -> Unit): Int = coroutineScope {
    fun heard(e: Blue.Event) = async(start = CoroutineStart.UNDISPATCHED) { news.first { (c, b) -> c == Blue.ECHO && Blue.event(b) == e to true }; true }
    val sharp = heard(Blue.Event.FOCUS)
    var second = 0
    val first = hold(Blue.HALF) {
        if (full()) {
            focused(withTimeoutOrNull(focusing) { sharp.await() } == true)
            val shot = heard(Blue.Event.SHUTTER)
            second = hold(Blue.FULL) { withTimeoutOrNull(1500) { shot.await() }; hold() }
            shot.cancel()
        }
    }
    sharp.cancel()
    if (first != 0) first else second
}

/**
 * Apaga la cámara. No todas escuchan la orden en el mismo sitio, así que se prueba en los dos que se conocen. Al apagarse
 * corta la conexión: es la señal de que ha funcionado.
 */
suspend fun Cord.sleep(): Boolean {
    for (c in listOf(Blue.SETUP, Blue.KEEP)) {
        if (!has(c)) continue
        val s = write(c, Blue.SLEEP)
        Trace.add("Bluetooth: turning off through %04X, status $s".format(c))
        if (s == -1 || !alive.value || (s == 0 && withTimeoutOrNull(6000) { alive.first { !it } } != null)) return true
    }
    return false
}

/**
 * Enciende el Wi-Fi de la cámara y se trae su red y su contraseña. Funciona con la cámara apagada si tiene puesto
 * «Con. durante ap. alim.».
 */
suspend fun Cord.wakeWifi(limitMs: Long = 20_000): CamCode {
    if (!has(Blue.WIFI) || !has(Blue.SSID)) throw Told(say.wakeUnable)
    follow(Blue.STATE)
    fun ready(b: ByteArray?) = b != null && Blue.wifi(b) == 2
    if (!ready(read(Blue.STATE))) {
        var s = write(Blue.WIFI, Blue.ON)
        // Aún no hay confianza entre los dos: se emparejan y se repite.
        if (s == 5 || s == 8 || s == 15) { bond(); s = write(Blue.WIFI, Blue.ON) }
        if (s != 0) throw Told(say.wakeRefused)
    }
    val code = withTimeoutOrNull(limitMs) {
        var code: CamCode? = null
        while (code == null) {
            delay(700)
            val state = read(Blue.STATE)?.let(Blue::wifi)
            if (state != null && state != 2) continue
            val ssid = read(Blue.SSID)?.let(Blue::text).orEmpty()
            val pass = read(Blue.PASSWORD)?.let(Blue::text).orEmpty()
            if (ssid.isNotEmpty() && pass.isNotEmpty()) code = CamCode(ssid, pass, ssid.substringAfter(':', "").ifEmpty { null })
        }
        code
    }
    Trace.add("Bluetooth: camera Wi-Fi ${if (code != null) "on, ${code.ssid}" else "did not start"}")
    return code ?: throw Told(say.wakeRefused)
}

/** El Bluetooth de bajo consumo de Android. */
@SuppressLint("MissingPermission")
class BlueLink(context: Context) : Radio {
    private val app = context.applicationContext
    private val adapter: BluetoothAdapter? = app.getSystemService(BluetoothManager::class.java)?.adapter

    override val exists get() = adapter != null && app.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    override val on get() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
    override fun allowed() = permissions().all { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun adverts(haste: Haste): Flow<Nearby> = callbackFlow {
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val a = Advert.parse(r.scanRecord?.getManufacturerSpecificData(Advert.SONY)) ?: return
                trySend(Nearby(r.device.address, r.scanRecord?.deviceName ?: r.device.name ?: say.genericCamera, a, r.rssi))
            }
            override fun onScanFailed(code: Int) { Trace.add("Bluetooth: search failed, code $code"); close(Told(say.blueSearchFailed)) }
        }
        val scanner = adapter?.bluetoothLeScanner ?: throw Told(say.blueOff)
        scanner.startScan(listOf(ScanFilter.Builder().setManufacturerData(Advert.SONY, byteArrayOf(3, 0)).build()), ScanSettings.Builder().setScanMode(haste.mode).build(), cb)
        awaitClose { runCatching { scanner.stopScan(cb) } }
    }

    override fun search(): Flow<List<Nearby>> = flow {
        val found = LinkedHashMap<String, Nearby>()
        emit(emptyList())
        adverts(Haste.NOW).collect { n ->
            if (n.address !in found) Trace.add("Bluetooth: ${n.name}, ${n.advert}, ${n.strength} dBm")
            found[n.address] = n
            emit(found.values.sortedByDescending { it.strength })
        }
    }

    override fun spot(address: String, haste: Haste): Flow<Advert> = channelFlow {
        // Una búsqueda muy larga, Android la va apagando sin avisar: se renueva cada pocos minutos.
        while (true) withTimeoutOrNull(8 * 60_000L) { adverts(haste).collect { if (it.address == address) send(it.advert) } }
    }

    override suspend fun connect(address: String): Wire {
        val a = adapter ?: throw Told(say.blueOff)
        if (!on) throw Told(say.blueOff)
        // Android falla a menudo al primer intento sin motivo: con otro suele bastar.
        for (n in 0..2) {
            val w = Wire(app, a.getRemoteDevice(address))
            try {
                withTimeoutOrNull(20_000) { w.open(); true } ?: throw Told(say.blueNotFound)
                return w
            } catch (e: Throwable) {
                w.close()
                if (e !is IOException || e is Told || n == 2) throw if (e is IOException && e !is Told) Told(say.blueNotFound, e) else e
                Trace.add("Bluetooth: attempt ${n + 1}, ${e.message}")
                delay(600)
            }
        }
        error("")
    }

    /** Android y la cámara intercambian claves, y la cámara pregunta en su pantalla. */
    override suspend fun pair(n: Nearby): Wire {
        val w = connect(n.address)
        try {
            w.bond()
            // Emparejada, la cámara ofrece otra lista de servicios: la de antes ya no vale.
            delay(600)
            w.renew()
            // Este mensaje la da de alta como teléfono, que es lo que pide la ubicación. Los mandos no lo mandan.
            if (n.advert.remote != true && w.has(Blue.SETUP)) w.write(Blue.SETUP, Blue.PAIR)
            return w
        } catch (e: Throwable) { w.close(); throw e }
    }

    override fun forget(address: String): Boolean {
        val d = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return true
        if (d.bondState == BluetoothDevice.BOND_NONE) return true
        // Android no tiene una forma pública de hacerlo en todas las versiones. Si esta falla, queda hacerlo en sus ajustes.
        return runCatching { BluetoothDevice::class.java.getMethod("removeBond").invoke(d) == true }.onFailure { Trace.add("Bluetooth: pairing not removed, ${it.cause ?: it}") }.getOrDefault(false)
    }

    companion object {
        fun permissions(): List<String> = if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}

/** Una conexión de Android. Las órdenes van de una en una: su pila de Bluetooth no admite más. */
@SuppressLint("MissingPermission")
class Wire(private val app: Context, private val device: BluetoothDevice) : Cord {
    private enum class Kind { MTU, LEARN, READ, WRITE, MARK }
    private class Order(val kind: Kind, val char: Int) { val done = CompletableDeferred<Pair<Int, ByteArray?>>() }

    private var gatt: BluetoothGatt? = null
    private val turn = Mutex()
    private val learning = Mutex()
    @Volatile private var waiting: Order? = null
    private val linked = CompletableDeferred<Unit>()
    @Volatile private var chars: Map<Int, BluetoothGattCharacteristic> = emptyMap()
    private val followed = LinkedHashSet<Int>()
    private val _alive = MutableStateFlow(true)
    override val alive: StateFlow<Boolean> = _alive
    private val _stale = MutableStateFlow(false)
    override val stale: StateFlow<Boolean> = _stale
    private val _news = MutableSharedFlow<Pair<Int, ByteArray>>(0, 32, BufferOverflow.DROP_OLDEST)
    override val news: SharedFlow<Pair<Int, ByteArray>> = _news

    override fun has(c: Int) = c in chars

    /** Solo cuenta la respuesta a lo que se ha pedido: una que llega tarde no puede pasar por la de la orden siguiente. */
    private fun answer(kind: Kind, char: Int, status: Int, v: ByteArray? = byteArrayOf()) { waiting?.takeIf { it.kind == kind && it.char == char }?.done?.complete(status to v) }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, now: Int) {
            if (now == BluetoothProfile.STATE_CONNECTED) { linked.complete(Unit); return }
            Trace.add("Bluetooth: disconnected, status $status")
            linked.completeExceptionally(IOException("status $status"))
            _alive.value = false
            waiting?.done?.complete(-1 to null)
        }
        /** La cámara ha rehecho su lista de servicios: lo que se sabía de ella ya no apunta a donde debe. */
        override fun onServiceChanged(g: BluetoothGatt) { Trace.add("Bluetooth: the camera changed its services"); _stale.value = true; waiting?.takeIf { it.kind != Kind.LEARN }?.done?.complete(-5 to null) }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = answer(Kind.MTU, 0, status)
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = answer(Kind.LEARN, 0, status)
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = answer(Kind.WRITE, Blue.short(c.uuid), status)
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = answer(Kind.MARK, Blue.short(d.characteristic.uuid), status)
        @Deprecated("Android 12 y anteriores")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = @Suppress("DEPRECATION") answer(Kind.READ, Blue.short(c.uuid), status, c.value)
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) = answer(Kind.READ, Blue.short(c.uuid), status, value)
        @Deprecated("Android 12 y anteriores")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { @Suppress("DEPRECATION") c.value?.let { _news.tryEmit(Blue.short(c.uuid) to it) } }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { _news.tryEmit(Blue.short(c.uuid) to value) }
    }

    internal suspend fun open() {
        gatt = device.connectGatt(app, false, cb, BluetoothDevice.TRANSPORT_LE) ?: throw Told(say.blueOff)
        linked.await()
        // Con una cámara ya emparejada, Android empieza por cifrar la conexión: hasta entonces no lo ofrece todo.
        if (device.bondState == BluetoothDevice.BOND_BONDED) delay(400)
        // El paquete de ubicación mide 95 bytes y tiene que ir de una vez.
        order(Kind.MTU, 0, 5000) { it.requestMtu(158) }
        renew()
        if (chars.isEmpty()) throw Told(say.blueNotFound)
    }

    /**
     * Pregunta de cero qué ofrece la cámara. Android guarda la lista de las emparejadas y no se entera de que cambia al
     * activar el mando en el menú: con la vieja, las órdenes van a parar a otro sitio y la cámara las rechaza.
     */
    internal suspend fun renew() = learning.withLock {
        runCatching { BluetoothGatt::class.java.getMethod("refresh").invoke(gatt) }.onFailure { Trace.add("Bluetooth: old services kept, ${it.cause ?: it}") }
        delay(300)
        learn()
    }

    override suspend fun settle() = learning.withLock { if (_stale.value) learn() }

    private suspend fun learn() {
        for (n in 0..2) {
            _stale.value = false
            val r = order(Kind.LEARN, 0, 10_000) { it.discoverServices() }
            if (!_alive.value) throw IOException("closed")
            val seen = HashMap<Int, BluetoothGattCharacteristic>()
            for (s in gatt?.services.orEmpty()) for (c in s.characteristics) seen[Blue.short(c.uuid)] = c
            chars = seen
            // Si vuelve a cambiar mientras se pregunta, o aún no contesta, se repite.
            if (r.first == 0 && !_stale.value && seen.isNotEmpty()) break
            if (n == 2 && r.first != 0) throw IOException("services, status ${r.first}")
            delay(400)
        }
        Trace.add("Bluetooth: connected, ${chars.keys.filter { it > 0xCC00 }.sorted().joinToString(" ") { "%04X".format(it) }}")
        for (c in followed.toList()) mark(c)
    }

    private suspend fun order(kind: Kind, char: Int, limitMs: Long, go: (BluetoothGatt) -> Boolean): Pair<Int, ByteArray?> = turn.withLock {
        val g = gatt ?: return@withLock -1 to null
        if (!_alive.value) return@withLock -1 to null
        val o = Order(kind, char); waiting = o
        try {
            // Android rechaza una orden si aún está cerrando la anterior: se insiste un momento.
            var sent = go(g)
            for (n in 0 until 6) { if (sent) break; delay(60); sent = go(g) }
            if (!sent) return@withLock -2 to null
            withTimeoutOrNull(limitMs) { o.done.await() } ?: (-3 to null)
        } finally { waiting = null }
    }

    override suspend fun bond() {
        if (device.bondState == BluetoothDevice.BOND_BONDED) return
        val done = CompletableDeferred<Boolean>()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                @Suppress("DEPRECATION") val d: BluetoothDevice? = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                if (d?.address != device.address) return
                when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0)) { BluetoothDevice.BOND_BONDED -> done.complete(true); BluetoothDevice.BOND_NONE -> done.complete(false) }
            }
        }
        ContextCompat.registerReceiver(app, r, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        try {
            if (device.bondState == BluetoothDevice.BOND_NONE && !device.createBond()) throw Told(say.pairFailed)
            if (withTimeoutOrNull(40_000) { done.await() } != true && device.bondState != BluetoothDevice.BOND_BONDED) throw Told(say.pairFailed)
            Trace.add("Bluetooth: paired")
        } finally { app.unregisterReceiver(r) }
    }

    override suspend fun read(c: Int): ByteArray? {
        for (n in 0..1) {
            settle()
            val x = chars[c] ?: return null
            val (status, v) = order(Kind.READ, c, 6000) { it.readCharacteristic(x) }
            if (status == 0) return v
            Trace.add("Bluetooth: reading %04X, status $status".format(c))
            if (status != -5) return null
        }
        return null
    }

    override suspend fun write(c: Int, b: ByteArray): Int {
        var status = -4
        for (n in 0..1) {
            settle()
            val x = chars[c] ?: return -4
            status = order(Kind.WRITE, c, 8000) {
                if (Build.VERSION.SDK_INT >= 33) it.writeCharacteristic(x, b, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
                else @Suppress("DEPRECATION") { x.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; x.value = b; it.writeCharacteristic(x) }
            }.first
            if (status != 0) Trace.add("Bluetooth: writing %04X, status $status".format(c))
            if (status != -5) break
        }
        return status
    }

    override suspend fun follow(c: Int): Boolean { settle(); followed += c; return mark(c) }

    private suspend fun mark(c: Int): Boolean {
        val x = chars[c] ?: return false
        if (gatt?.setCharacteristicNotification(x, true) != true) return false
        val d = x.getDescriptor(CONFIG) ?: return false
        val (status, _) = order(Kind.MARK, c, 6000) {
            if (Build.VERSION.SDK_INT >= 33) it.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
            else @Suppress("DEPRECATION") { d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; it.writeDescriptor(d) }
        }
        if (status != 0) Trace.add("Bluetooth: following %04X, status $status".format(c))
        return status == 0
    }

    override fun close() {
        _alive.value = false
        linked.cancel()
        waiting?.done?.complete(-1 to null)
        gatt?.let { runCatching { it.disconnect() }; runCatching { it.close() } }
        gatt = null
    }

    private companion object { val CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb") }
}
