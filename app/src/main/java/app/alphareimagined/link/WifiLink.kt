package app.alphareimagined.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import java.io.IOException
import java.net.Inet4Address
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Une el móvil al Wi-Fi de la cámara sin perder los datos móviles del resto del teléfono. */
class WifiLink(context: Context) {
    private val app = context.applicationContext
    private val cm = app.getSystemService(ConnectivityManager::class.java)
    private val wm = app.getSystemService(WifiManager::class.java)
    private var held: ConnectivityManager.NetworkCallback? = null

    val wifiOn get() = wm.isWifiEnabled

    data class Route(val network: Network, val host: String)

    /** Pide a Android que se una a la red de la cámara (el sistema muestra su diálogo la primera vez). */
    suspend fun join(code: CamCode, onLost: () -> Unit): Route {
        current()?.let { return it }
        release()
        val spec = WifiNetworkSpecifier.Builder().setSsid(code.ssid).apply {
            if (code.password.isNotEmpty()) setWpa2Passphrase(code.password)
        }.build()
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build()
        return withTimeoutOrNull(60_000) {
            suspendCancellableCoroutine { c ->
                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                        val host = gateway(lp) ?: return
                        if (c.isActive) c.resume(Route(network, host))
                    }
                    override fun onUnavailable() { if (c.isActive) c.resume(null) }
                    override fun onLost(network: Network) = onLost()
                }
                held = cb
                cm.requestNetwork(request, cb)
                c.invokeOnCancellation { release() }
            }
        } ?: run {
            release()
            throw IOException("No se ha podido entrar en ${code.ssid}")
        }
    }

    /** Si ya estamos en la red de una cámara, cuál es. No necesita permiso de ubicación. */
    @Suppress("DEPRECATION")
    fun current(): Route? = cm.allNetworks.firstNotNullOfOrNull { n ->
        val wifi = cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        cm.getLinkProperties(n)?.takeIf { wifi && isCamera(it) }?.let { Route(n, gateway(it)!!) }
    }

    /** Avisa cuando el usuario se conecta a mano desde los ajustes del sistema. */
    fun watch(): Flow<Route?> = callbackFlow {
        trySend(current())
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) { if (isCamera(lp)) trySend(Route(network, gateway(lp)!!)) }
            override fun onLost(network: Network) { trySend(current()) }
        }
        cm.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), cb)
        awaitClose { cm.unregisterNetworkCallback(cb) }
    }

    /** Algunas capas de Android vetan enlazar socket a socket, así que enlazamos el proceso. */
    fun bind(network: Network?) { cm.bindProcessToNetwork(network) }

    fun release() {
        bind(null)
        held?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        held = null
    }

    @Suppress("DEPRECATION")
    fun lock(): WifiManager.WifiLock =
        wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "alpha:wifi").apply { setReferenceCounted(false) }

    private fun gateway(lp: LinkProperties): String? {
        val routed = lp.routes.firstNotNullOfOrNull { r -> (r.gateway as? Inet4Address)?.hostAddress?.takeIf { it != "0.0.0.0" } }
        // Hay cámaras que no anuncian puerta de enlace: siempre son la .1 de su red.
        return routed ?: lp.linkAddresses.firstNotNullOfOrNull { (it.address as? Inet4Address)?.hostAddress }
            ?.substringBeforeLast('.')?.plus(".1")
    }

    private fun isCamera(lp: LinkProperties) =
        lp.linkAddresses.any { (it.address as? Inet4Address)?.hostAddress?.startsWith("192.168.122.") == true } || gateway(lp) == "192.168.122.1"
}
