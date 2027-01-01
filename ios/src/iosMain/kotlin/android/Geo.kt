package android.location

import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import platform.CoreLocation.CLGeocoder
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLPlacemark
import platform.Foundation.NSLocale

class Address(val locality: String?, val subAdminArea: String?, val adminArea: String?, val countryName: String?)
/** Pone nombre a unas coordenadas. Apple pide no preguntar muy seguido. */
class Geocoder(c: android.content.Context, private val l: Locale) {
    fun getFromLocation(lat: Double, lon: Double, n: Int): List<Address>? {
        val done = CountDownLatch(1); var out: List<Address>? = null
        CLGeocoder().reverseGeocodeLocation(CLLocation(lat, lon), NSLocale(localeIdentifier = l.toString())) { p, _ -> out = p?.map { it as CLPlacemark }?.map { Address(it.locality, it.subAdministrativeArea, it.administrativeArea, it.country) }; done.countDown() }
        done.await(8, TimeUnit.SECONDS); Thread.sleep(300); return out
    }
    fun getFromLocation(lat: Float, lon: Float, n: Int) = getFromLocation(lat.toDouble(), lon.toDouble(), n)
    companion object { fun isPresent() = true }
}
