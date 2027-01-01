package app.alphareimagined.link

import android.content.Context
import android.hardware.usb.UsbDevice
import android.net.Uri
import android.os.storage.StorageVolume
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.UsbPipe
import app.alphareimagined.core.say
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.NetworkExtension.NEHotspotConfiguration
import platform.NetworkExtension.NEHotspotConfigurationManager

/** El cable, que en iPhone va por otro camino y llegará después. */
class UsbLink(context: Context) {
    sealed interface State { data object Empty : State; data class Useless(val device: UsbDevice) : State; data class Stream(val device: UsbDevice, val granted: Boolean) : State; data class NeedsPermission(val device: UsbDevice, val denied: Boolean = false) : State; data class Ready(val device: UsbDevice) : State }
    val flow: StateFlow<State> = MutableStateFlow(State.Empty)
    fun scan(denied: Boolean = false) {}
    fun ask(device: UsbDevice) {}
    suspend fun settle() {}
    fun isDisk(device: UsbDevice) = false
    fun open(device: UsbDevice): UsbPipe = throw Told(say.noUsbShare)
}
class Mounts(context: Context) { fun now(): List<StorageVolume> = emptyList(); suspend fun await(own: Set<String?>, ms: Long): List<StorageVolume> = emptyList(); fun granted(v: StorageVolume): Uri? = null }

class Network
class Exit(val dial: (URL) -> HttpURLConnection, val close: () -> Unit = {})
/** Unido al Wi-Fi de la cámara, iOS sigue sacando por los datos lo que va a internet. */
class Internet(context: Context) { suspend fun open() = Exit({ it.openConnection() as HttpURLConnection }) }

/** Une el iPhone al Wi-Fi de la cámara. Si iOS no deja hacerlo desde la app, basta con unirse en Ajustes: se nota al volver. */
class WifiLink(context: Context) {
    val wifiOn get() = true
    data class Route(val network: Network, val host: String)

    suspend fun join(code: CamCode, onLost: () -> Unit): Route {
        current()?.let { Trace.add("Wi-Fi: already on a camera network, ${it.host}"); return it }
        Trace.add("Wi-Fi: requesting ${code.ssid}, password of ${code.password.length} characters")
        val c = if (code.password.isEmpty()) NEHotspotConfiguration(sSID = code.ssid) else NEHotspotConfiguration(sSID = code.ssid, passphrase = code.password, isWEP = false)
        c.joinOnce = false
        val wrong = suspendCancellableCoroutine<String?> { k -> NEHotspotConfigurationManager.sharedManager.applyConfiguration(c) { e -> if (k.isActive) k.resume(e?.localizedDescription) } }
        if (wrong != null) Trace.add("Wi-Fi: iOS answered «$wrong»")
        return withTimeoutOrNull(if (wrong == null) 30_000 else 4_000) { while (true) { current()?.let { return@withTimeoutOrNull it }; delay(500) }; @Suppress("UNREACHABLE_CODE") null } ?: throw Told(say.joinFailed(code.ssid))
    }

    /** La red de la cámara es siempre la misma, así que basta con mirar la dirección propia. */
    fun current(): Route? = (test ?: address())?.let { Route(Network(), it) }
    private fun address() = NetworkInterface.getNetworkInterfaces().firstNotNullOfOrNull { n -> n.inetAddresses.filterIsInstance<Inet4Address>().firstOrNull { it.hostAddress.startsWith("192.168.122.") }?.let { "192.168.122.1" } }
    fun watch(): Flow<Route?> = flow { while (true) { emit(current()); delay(1500) } }.distinctUntilChanged { a, b -> a?.host == b?.host }
    fun bind(n: Network?) {}
    fun release() {}

    companion object { /** Para las pruebas en el simulador, que no tiene Wi-Fi propio: dónde está la cámara simulada. */ var test: String? = null }
}
