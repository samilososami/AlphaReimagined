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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Una cámara encontrada al buscar. */
data class Nearby(val address: String, val name: String, val advert: Advert, val strength: Int)

/** Bluetooth de bajo consumo con la cámara: buscarla, emparejarla y hablarle. */
@SuppressLint("MissingPermission")
class BlueLink(context: Context) {
    private val app = context.applicationContext
    private val adapter: BluetoothAdapter? = app.getSystemService(BluetoothManager::class.java)?.adapter

    val exists get() = adapter != null && app.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    val on get() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
    fun allowed() = permissions().all { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Las cámaras que hay cerca, según van apareciendo. */
    fun search(): Flow<List<Nearby>> = callbackFlow {
        val found = LinkedHashMap<String, Nearby>()
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val a = Advert.parse(r.scanRecord?.getManufacturerSpecificData(Advert.SONY)) ?: return
                if (r.device.address !in found) Trace.add("Bluetooth: ${r.scanRecord?.deviceName ?: "camera"}, $a, ${r.rssi} dBm")
                found[r.device.address] = Nearby(r.device.address, r.scanRecord?.deviceName ?: r.device.name ?: say.genericCamera, a, r.rssi)
                trySend(found.values.sortedByDescending { it.strength })
            }
            override fun onScanFailed(code: Int) { Trace.add("Bluetooth: search failed, code $code"); close(Told(say.blueSearchFailed)) }
        }
        val scanner = adapter?.bluetoothLeScanner ?: throw Told(say.blueOff)
        scanner.startScan(listOf(ScanFilter.Builder().setManufacturerData(Advert.SONY, byteArrayOf(3, 0)).build()), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        trySend(emptyList())
        awaitClose { runCatching { scanner.stopScan(cb) } }
    }

    /** Conecta con una cámara. Con [patient], espera lo que haga falta a que aparezca, gastando muy poco. */
    suspend fun connect(address: String, patient: Boolean = false, limitMs: Long = 20_000): Wire {
        val a = adapter ?: throw Told(say.blueOff)
        if (!on) throw Told(say.blueOff)
        // Android falla a menudo al primer intento sin motivo: con otro suele bastar.
        for (n in 0..2) {
            val w = Wire(app, a.getRemoteDevice(address))
            try {
                if (patient) w.open(true) else withTimeoutOrNull(limitMs) { w.open(false) } ?: throw Told(say.blueNotFound)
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

    /** Empareja: Android y la cámara intercambian claves, y luego la cámara pregunta en su pantalla. */
    suspend fun pair(address: String): Wire {
        val w = connect(address)
        try {
            w.bond()
            if (w.has(Blue.SETUP)) runCatching { w.write(Blue.SETUP, Blue.PAIR) }.onFailure { Trace.add("Bluetooth: pairing message refused, ${it.message}") }
            return w
        } catch (e: Throwable) { w.close(); throw e }
    }

    fun bonded(address: String) = runCatching { adapter?.getRemoteDevice(address)?.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)

    companion object {
        fun permissions(): List<String> = if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}

/** Una conexión abierta. Las órdenes van de una en una: la pila de Bluetooth de Android no admite más. */
@SuppressLint("MissingPermission")
class Wire(private val app: Context, private val device: BluetoothDevice) : Closeable {
    private var gatt: BluetoothGatt? = null
    private val turn = Mutex()
    private var waiting: CompletableDeferred<Pair<Int, ByteArray?>>? = null
    private val linked = CompletableDeferred<Unit>()
    private val chars = HashMap<Int, BluetoothGattCharacteristic>()
    private val state = MutableStateFlow(true)
    val alive: StateFlow<Boolean> = state
    private val _news = MutableSharedFlow<Pair<Int, ByteArray>>(0, 32, BufferOverflow.DROP_OLDEST)
    /** Lo que la cámara avisa por su cuenta. */
    val news: SharedFlow<Pair<Int, ByteArray>> = _news
    val address: String get() = device.address
    val name: String get() = runCatching { device.name }.getOrNull() ?: say.genericCamera

    fun has(c: Int) = c in chars

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, now: Int) {
            if (now == BluetoothProfile.STATE_CONNECTED) { linked.complete(Unit); return }
            Trace.add("Bluetooth: disconnected, status $status")
            linked.completeExceptionally(IOException("status $status"))
            waiting?.complete(-1 to null)
            state.value = false
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { waiting?.complete(status to byteArrayOf()) }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { waiting?.complete(status to byteArrayOf()) }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { waiting?.complete(status to byteArrayOf()) }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { waiting?.complete(status to byteArrayOf()) }
        @Deprecated("Android 12 y anteriores")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { @Suppress("DEPRECATION") waiting?.complete(status to c.value) }
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) { waiting?.complete(status to value) }
        @Deprecated("Android 12 y anteriores")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { @Suppress("DEPRECATION") c.value?.let { _news.tryEmit(Blue.short(c.uuid) to it) } }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { _news.tryEmit(Blue.short(c.uuid) to value) }
    }

    internal suspend fun open(patient: Boolean) {
        gatt = device.connectGatt(app, patient, cb, BluetoothDevice.TRANSPORT_LE) ?: throw Told(say.blueOff)
        linked.await()
        // El paquete de ubicación mide 95 bytes y tiene que ir de una vez.
        order(5000) { it.requestMtu(158) }
        val r = order(10_000) { it.discoverServices() }
        if (r.first != 0) throw IOException("services, status ${r.first}")
        for (s in gatt?.services.orEmpty()) for (c in s.characteristics) chars[Blue.short(c.uuid)] = c
        Trace.add("Bluetooth: connected, ${chars.keys.filter { it > 0xCC00 }.sorted().joinToString(" ") { "%04X".format(it) }}")
        if (chars.isEmpty()) throw Told(say.blueNotFound)
    }

    private suspend fun order(limitMs: Long, go: (BluetoothGatt) -> Boolean): Pair<Int, ByteArray?> = turn.withLock {
        val g = gatt ?: throw IOException("closed")
        val w = CompletableDeferred<Pair<Int, ByteArray?>>(); waiting = w
        try {
            if (!go(g)) return@withLock -2 to null
            withTimeoutOrNull(limitMs) { w.await() } ?: (-3 to null)
        } finally { waiting = null }
    }

    suspend fun bond() {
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

    suspend fun read(c: Int): ByteArray? {
        val x = chars[c] ?: return null
        val (status, v) = order(6000) { it.readCharacteristic(x) }
        if (status != 0) { Trace.add("Bluetooth: reading %04X, status $status".format(c)); return null }
        return v
    }

    /** 0 si ha ido bien; si no, el motivo de la cámara. */
    suspend fun write(c: Int, b: ByteArray): Int {
        val x = chars[c] ?: return -4
        val (status, _) = order(8000) {
            if (Build.VERSION.SDK_INT >= 33) it.writeCharacteristic(x, b, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
            else @Suppress("DEPRECATION") { x.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; x.value = b; it.writeCharacteristic(x) }
        }
        if (status != 0) Trace.add("Bluetooth: writing %04X, status $status".format(c))
        return status
    }

    /** Pide que avise de los cambios. */
    suspend fun follow(c: Int): Boolean {
        val x = chars[c] ?: return false
        if (gatt?.setCharacteristicNotification(x, true) != true) return false
        val d = x.getDescriptor(CONFIG) ?: return false
        val (status, _) = order(6000) {
            if (Build.VERSION.SDK_INT >= 33) it.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
            else @Suppress("DEPRECATION") { d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; it.writeDescriptor(d) }
        }
        return status == 0
    }

    /** Pulsa y suelta. Pase lo que pase en medio, se suelta: un botón que se queda pulsado deja la cámara atascada. */
    suspend fun hold(button: Pair<ByteArray, ByteArray>, during: suspend () -> Unit): Boolean {
        try {
            if (write(Blue.BUTTON, button.first) != 0) return false
            during()
            return true
        } finally { withContext(NonCancellable) { write(Blue.BUTTON, button.second) } }
    }

    /**
     * Enciende el Wi-Fi de la cámara y se trae su red y su contraseña. Funciona con la cámara apagada si tiene puesto
     * «Con. durante ap. alim.».
     */
    suspend fun wakeWifi(limitMs: Long = 20_000): CamCode {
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

    override fun close() {
        state.value = false
        linked.cancel()
        waiting?.complete(-1 to null)
        gatt?.let { runCatching { it.disconnect() }; runCatching { it.close() } }
        gatt = null
    }

    private companion object { val CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb") }
}
