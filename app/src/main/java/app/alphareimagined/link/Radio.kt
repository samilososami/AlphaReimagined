package app.alphareimagined.link

import app.alphareimagined.core.Advert
import app.alphareimagined.core.Blue
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import java.io.Closeable
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Una cámara encontrada al buscar. */
data class Nearby(val address: String, val name: String, val advert: Advert, val strength: Int)

/** Con cuánta prisa se busca: con la pantalla delante, con la app abierta o con el móvil en el bolsillo. */
enum class Haste { NOW, SOON, WHENEVER }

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
