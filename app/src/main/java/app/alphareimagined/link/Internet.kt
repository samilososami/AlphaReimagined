package app.alphareimagined.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Por dónde salir a internet, y cómo soltarlo al acabar. */
class Exit(val dial: (URL) -> HttpURLConnection, val close: () -> Unit = {})

/** Busca una red con internet de verdad. Unido al Wi-Fi de la cámara no lo hay: entonces, los datos móviles. */
class Internet(context: Context) {
    private val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    suspend fun open(): Exit {
        @Suppress("DEPRECATION")
        val good = cm.allNetworks.mapNotNull { n -> cm.getNetworkCapabilities(n)?.let { n to it } }
            .filter { (_, c) -> c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) }
            .maxByOrNull { (_, c) -> if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) 1 else 0 }
        if (good != null) return Exit({ good.first.openConnection(it) as HttpURLConnection })
        // Con un Wi-Fi puesto, Android puede tener los datos apagados: hay que pedírselos.
        var held: ConnectivityManager.NetworkCallback? = null
        val n = withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine<Network?> { c ->
                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) { if (c.isActive) c.resume(network) }
                    override fun onUnavailable() { if (c.isActive) c.resume(null) }
                }
                held = cb
                cm.requestNetwork(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), cb)
            }
        }
        val free = { held?.let { runCatching { cm.unregisterNetworkCallback(it) } }; Unit }
        if (n == null) { free(); Trace.add("Update: no network with internet"); throw Told(say.updateOffline) }
        return Exit({ n.openConnection(it) as HttpURLConnection }, free)
    }
}
