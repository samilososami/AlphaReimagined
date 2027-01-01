package android.location

import app.alphareimagined.onMain
import kotlinx.cinterop.useContents
import platform.CoreLocation.*
import platform.Foundation.NSError
import platform.darwin.NSObject

class Location(val latitude: Double, val longitude: Double, val accuracy: Float, val elapsedRealtimeNanos: Long = System.nanoTime())
fun interface LocationListener { fun onLocationChanged(l: Location) }
/** El GPS del iPhone, mientras alguien escuche. */
internal val Spot by lazy { Gps() }
internal class Gps : NSObject(), CLLocationManagerDelegateProtocol {
    private val m by lazy { CLLocationManager().also { it.delegate = this; it.desiredAccuracy = kCLLocationAccuracyBest } }
    private val ears = LinkedHashSet<LocationListener>(); private var asked: ((Boolean) -> Unit)? = null
    val allowed get() = m.authorizationStatus.let { it == kCLAuthorizationStatusAuthorizedAlways || it == kCLAuthorizationStatusAuthorizedWhenInUse }
    fun ask(done: (Boolean) -> Unit) = onMain { if (m.authorizationStatus != kCLAuthorizationStatusNotDetermined) done(allowed) else { asked = done; m.requestWhenInUseAuthorization() } }
    fun add(l: LocationListener) = onMain { ears += l; m.startUpdatingLocation() }
    fun drop(l: LocationListener) = onMain { ears -= l; if (ears.isEmpty()) m.stopUpdatingLocation() }
    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) { if (m.authorizationStatus != kCLAuthorizationStatusNotDetermined) { asked?.invoke(allowed); asked = null } }
    override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) { val l = didUpdateLocations.lastOrNull() as? CLLocation ?: return; val x = l.coordinate.useContents { Location(latitude, longitude, l.horizontalAccuracy.toFloat()) }; ears.toList().forEach { it.onLocationChanged(x) } }
    override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {}
}
class LocationManager {
    val allProviders = listOf(FUSED_PROVIDER)
    fun getLastKnownLocation(p: String): Location? = null
    fun requestLocationUpdates(p: String, ms: Long, m: Float, l: LocationListener, o: android.os.Looper?) { Spot.add(l) }
    fun removeUpdates(l: LocationListener) { Spot.drop(l) }
    companion object { const val FUSED_PROVIDER = "fused"; const val GPS_PROVIDER = "gps"; const val NETWORK_PROVIDER = "network" }
}
