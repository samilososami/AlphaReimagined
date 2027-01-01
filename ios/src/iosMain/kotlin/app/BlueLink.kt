package app.alphareimagined.link

import android.content.Context
import app.alphareimagined.core.Advert
import app.alphareimagined.core.Blue
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import java.io.IOException
import java.net.array
import java.net.data
import java.util.UUID
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.*
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSUUID
import platform.darwin.NSObject

/** La radio de iOS. Hay una para toda la app, y solo existe desde que se da permiso: crearla es lo que hace que iOS pregunte. */
internal val Central by lazy { Radios() }
internal class Radios : NSObject(), CBCentralManagerDelegateProtocol {
    val state = MutableStateFlow(CBManagerStateUnknown)
    val seen = MutableSharedFlow<Nearby>(0, 64, BufferOverflow.DROP_OLDEST)
    val wires = HashMap<String, Wire>()
    /** Hay que guardarlas: iOS suelta las que nadie retiene. */
    val known = HashMap<String, CBPeripheral>()
    private var m: CBCentralManager? = null
    private var searching = 0
    val manager: CBCentralManager get() = m ?: CBCentralManager(this, null).also { m = it }
    val allowed get() = CBManager.authorization == CBManagerAuthorizationAllowedAlways
    suspend fun ready(): Boolean { manager; return withTimeoutOrNull(4000) { state.first { it != CBManagerStateUnknown && it != CBManagerStateResetting } } == CBManagerStatePoweredOn }
    fun search(on: Boolean) { searching += if (on) 1 else -1; if (searching == 1 && on) manager.scanForPeripheralsWithServices(null, mapOf<Any?, Any>(CBCentralManagerScanOptionAllowDuplicatesKey to true)) else if (searching == 0) manager.stopScan() }
    fun find(id: String): CBPeripheral? = known[id] ?: (manager.retrievePeripheralsWithIdentifiers(listOf(NSUUID(uUIDString = id))).firstOrNull() as? CBPeripheral)?.also { known[id] = it }

    override fun centralManagerDidUpdateState(central: CBCentralManager) { state.value = central.state; if (central.state != CBManagerStatePoweredOn) wires.values.toList().forEach { it.lost(-1) } }
    override fun centralManager(central: CBCentralManager, didDiscoverPeripheral: CBPeripheral, advertisementData: Map<Any?, *>, RSSI: NSNumber) {
        val raw = (advertisementData[CBAdvertisementDataManufacturerDataKey] as? NSData)?.array() ?: return
        if (raw.size < 4 || (raw[0].toInt() and 255 or (raw[1].toInt() and 255 shl 8)) != Advert.SONY) return
        val a = Advert.parse(raw.copyOfRange(2, raw.size)) ?: return; val id = didDiscoverPeripheral.identifier.UUIDString; known[id] = didDiscoverPeripheral
        seen.tryEmit(Nearby(id, advertisementData[CBAdvertisementDataLocalNameKey] as? String ?: didDiscoverPeripheral.name ?: say.genericCamera, a, RSSI.intValue))
    }
    override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) { wires[didConnectPeripheral.identifier.UUIDString]?.linked() }
    @ObjCSignatureOverride
    override fun centralManager(central: CBCentralManager, didFailToConnectPeripheral: CBPeripheral, error: NSError?) { wires[didFailToConnectPeripheral.identifier.UUIDString]?.lost(error?.code?.toInt() ?: -1) }
    @ObjCSignatureOverride
    override fun centralManager(central: CBCentralManager, didDisconnectPeripheral: CBPeripheral, error: NSError?) { wires[didDisconnectPeripheral.identifier.UUIDString]?.lost(error?.code?.toInt() ?: 0) }
}

/** El Bluetooth de bajo consumo de iOS. */
class BlueLink(context: Context) : Radio {
    override val exists get() = !Central.allowed || Central.state.value != CBManagerStateUnsupported
    override val on get() = Central.allowed && (Central.manager.state == CBManagerStatePoweredOn)
    override fun allowed() = Central.allowed

    private fun adverts(): Flow<Nearby> = callbackFlow {
        if (!Central.ready()) throw Told(say.blueOff)
        Central.search(true); launch { Central.seen.collect { trySend(it) } }
        awaitClose { Central.search(false) }
    }

    override fun search(): Flow<List<Nearby>> = flow {
        val found = LinkedHashMap<String, Nearby>(); emit(emptyList())
        adverts().collect { n -> if (n.address !in found) Trace.add("Bluetooth: ${n.name}, ${n.advert}, ${n.strength} dBm"); found[n.address] = n; emit(found.values.sortedByDescending { it.strength }) }
    }
    override fun spot(address: String, haste: Haste): Flow<Advert> = adverts().filter { it.address == address }.map { it.advert }

    override suspend fun connect(address: String): Cord = open(address)
    private suspend fun open(address: String): Wire {
        if (!Central.ready()) throw Told(say.blueOff)
        val p = Central.find(address) ?: throw Told(say.blueNotFound)
        for (n in 0..1) {
            val w = Wire(p)
            try { withTimeoutOrNull(20_000) { w.open(); true } ?: throw Told(say.blueNotFound); return w } catch (e: Throwable) { w.close(); if (e !is IOException || e is Told || n == 1) throw if (e is IOException && e !is Told) Told(say.blueNotFound, e) else e; delay(600) }
        }
        error("")
    }
    /** En iOS nadie pide emparejar: lo hace el sistema solo en cuanto se usa algo protegido, y la cámara pregunta en su pantalla. */
    override suspend fun pair(n: Nearby): Cord {
        val w = open(n.address)
        try {
            val s = if (n.advert.remote != true && w.has(Blue.SETUP)) w.write(Blue.SETUP, Blue.PAIR, 45_000) else if (w.has(Blue.BUTTON)) w.write(Blue.BUTTON, Blue.PROBE, 45_000) else 0
            if (s == 5 || s == 8 || s == 15 || s < 0) throw Told(say.pairFailed)
            delay(600); w.learn(); return w
        } catch (e: Throwable) { w.close(); throw e }
    }
    /** Solo se puede quitar desde los ajustes del iPhone. */
    override fun forget(address: String) = false

    companion object { fun permissions(): List<String> = listOf(android.Manifest.permission.BLUETOOTH) }
}

/** Una conexión de iOS. Las órdenes van de una en una, como en Android. */
class Wire internal constructor(private val p: CBPeripheral) : Cord {
    private enum class Kind { LEARN, READ, WRITE, MARK }
    private class Order(val kind: Kind, val char: Int) { val done = CompletableDeferred<Pair<Int, ByteArray?>>() }
    private val turn = Mutex(); private val learning = Mutex(); private val id = p.identifier.UUIDString
    private var waiting: Order? = null; private val up = CompletableDeferred<Unit>(); private var chars: Map<Int, CBCharacteristic> = emptyMap(); private val followed = LinkedHashSet<Int>(); private var left = 0
    private val _alive = MutableStateFlow(true); override val alive: StateFlow<Boolean> = _alive
    private val _stale = MutableStateFlow(false); override val stale: StateFlow<Boolean> = _stale
    private val _news = MutableSharedFlow<Pair<Int, ByteArray>>(0, 32, BufferOverflow.DROP_OLDEST); override val news: SharedFlow<Pair<Int, ByteArray>> = _news
    override fun has(c: Int) = c in chars
    private fun short(u: CBUUID) = u.UUIDString.let { if (it.length == 4) it.toInt(16) else Blue.short(UUID.fromString(it)) }
    private fun answer(k: Kind, c: Int, e: NSError?, v: ByteArray? = byteArrayOf()) { waiting?.takeIf { it.kind == k && it.char == c }?.done?.complete((e?.code?.toInt()?.let { if (it == 0) -6 else it } ?: 0) to v) }

    internal fun linked() { up.complete(Unit) }
    internal fun lost(s: Int) { if (!_alive.value) return; Trace.add("Bluetooth: disconnected, status $s"); up.completeExceptionally(IOException("status $s")); _alive.value = false; waiting?.done?.complete(-1 to null) }
    internal suspend fun open() { Central.wires[id] = this; p.delegate = ear; Central.manager.connectPeripheral(p, null); up.await(); learn(); if (chars.isEmpty()) throw Told(say.blueNotFound) }

    /** iOS solo suelta la oreja cuando se suelta la conexión: por eso se guarda. */
    private val ear = object : NSObject(), CBPeripheralDelegateProtocol {
        override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) { val l = p.services.orEmpty(); left = l.size; if (l.isEmpty()) answer(Kind.LEARN, 0, didDiscoverServices) else for (s in l) p.discoverCharacteristics(null, s as CBService) }
        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didDiscoverCharacteristicsForService: CBService, error: NSError?) { if (--left <= 0) answer(Kind.LEARN, 0, error) }
        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didUpdateValueForCharacteristic: CBCharacteristic, error: NSError?) {
            val c = short(didUpdateValueForCharacteristic.UUID); val v = didUpdateValueForCharacteristic.value?.array()
            if (waiting?.let { it.kind == Kind.READ && it.char == c } == true) answer(Kind.READ, c, error, v) else if (v != null) _news.tryEmit(c to v)
        }
        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didWriteValueForCharacteristic: CBCharacteristic, error: NSError?) = answer(Kind.WRITE, short(didWriteValueForCharacteristic.UUID), error)
        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didUpdateNotificationStateForCharacteristic: CBCharacteristic, error: NSError?) = answer(Kind.MARK, short(didUpdateNotificationStateForCharacteristic.UUID), error)
        override fun peripheral(peripheral: CBPeripheral, didModifyServices: List<*>) { Trace.add("Bluetooth: the camera changed its services"); _stale.value = true; waiting?.takeIf { it.kind != Kind.LEARN }?.done?.complete(-5 to null) }
    }

    private suspend fun order(k: Kind, c: Int, ms: Long, go: () -> Unit): Pair<Int, ByteArray?> = turn.withLock {
        if (!_alive.value) return@withLock -1 to null
        val o = Order(k, c); waiting = o; try { go(); withTimeoutOrNull(ms) { o.done.await() } ?: (-3 to null) } finally { waiting = null }
    }
    internal suspend fun learn() {
        for (n in 0..2) {
            _stale.value = false; val r = order(Kind.LEARN, 0, 10_000) { p.discoverServices(null) }; if (!_alive.value) throw IOException("closed")
            val seen = HashMap<Int, CBCharacteristic>(); for (s in p.services.orEmpty()) for (c in (s as CBService).characteristics.orEmpty()) seen[short((c as CBCharacteristic).UUID)] = c; chars = seen
            if (r.first == 0 && !_stale.value && seen.isNotEmpty()) break; if (n == 2 && r.first != 0) throw IOException("services, status ${r.first}"); delay(400)
        }
        Trace.add("Bluetooth: connected, ${chars.keys.filter { it > 0xCC00 }.sorted().joinToString(" ") { "%04X".format(it) }}"); for (c in followed.toList()) mark(c)
    }
    override suspend fun settle() = learning.withLock { if (_stale.value) learn() }
    /** Aquí no hace falta pedirlo: lo dispara la primera orden protegida. */
    override suspend fun bond() {}
    override suspend fun read(c: Int): ByteArray? { for (n in 0..1) { settle(); val x = chars[c] ?: return null; val (s, v) = order(Kind.READ, c, 6000) { p.readValueForCharacteristic(x) }; if (s == 0) return v; Trace.add("Bluetooth: reading %04X, status $s".format(c)); if (s != -5) return null }; return null }
    override suspend fun write(c: Int, b: ByteArray): Int = write(c, b, 8000)
    internal suspend fun write(c: Int, b: ByteArray, ms: Long): Int { var s = -4; for (n in 0..1) { settle(); val x = chars[c] ?: return -4; s = order(Kind.WRITE, c, ms) { p.writeValue(b.data(), x, CBCharacteristicWriteWithResponse) }.first; if (s != 0) Trace.add("Bluetooth: writing %04X, status $s".format(c)); if (s != -5) break }; return s }
    override suspend fun follow(c: Int): Boolean { settle(); followed += c; return mark(c) }
    private suspend fun mark(c: Int): Boolean { val x = chars[c] ?: return false; val s = order(Kind.MARK, c, 6000) { p.setNotifyValue(true, x) }.first; if (s != 0) Trace.add("Bluetooth: following %04X, status $s".format(c)); return s == 0 }
    override fun close() { _alive.value = false; up.cancel(); waiting?.done?.complete(-1 to null); if (Central.wires[id] === this) Central.wires.remove(id); Central.manager.cancelPeripheralConnection(p) }
}
