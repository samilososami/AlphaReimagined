package app.alphareimagined.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.math.roundToInt

/** Lo que una Sony cuenta de sí misma por Bluetooth antes de conectarse. */
data class Advert(
    val pairing: Boolean, val location: Boolean, val awake: Boolean, val wakes: Boolean,
    /** Si tiene activado el mando a distancia en su menú. null si no lo dice. */
    val remote: Boolean? = null,
) {
    companion object {
        const val SONY = 0x012D

        /** [b] son los datos del fabricante sin su número: tipo, versión, modelo y etiquetas. null si no es una cámara. */
        fun parse(b: ByteArray?): Advert? {
            if (b == null || b.size < 6 || b[0].toInt() != 3 || b[1].toInt() != 0) return null
            val tags = HashMap<Int, Int>()
            var i = 6
            while (i + 1 < b.size) {
                val v = b[i + 1].toInt() and 0xFF; val w = if (i + 2 < b.size) b[i + 2].toInt() and 0xFF else 0
                // Etiqueta, valor y un cero; hay cuerpos que lo ponen al revés.
                tags[b[i].toInt() and 0xFF] = if (v == 0) w else v
                i += 3
            }
            val power = tags[0x21]; val link = tags[0x22] ?: 0
            return Advert(link and 0x40 != 0, link and 0x20 != 0, power == null || power and 0x40 != 0, power != null && power and 0x80 != 0, if (link and 0x08 == 0) null else link and 0x04 != 0)
        }
    }
}

/** Las órdenes que entienden las Sony por Bluetooth. Las características se reconocen por sus cuatro cifras. */
object Blue {
    const val LOCATION = 0xDD00; const val REMOTE = 0xFF00; const val CONTROL = 0xCC00; const val PAIRING = 0xEE00
    const val STATUS = 0xDD01; const val PLACE = 0xDD11; const val FEATURES = 0xDD21; const val LOCK = 0xDD30; const val ENABLE = 0xDD31
    const val BUTTON = 0xFF01; const val ECHO = 0xFF02
    const val KEEP = 0xCC02; const val SSID = 0xCC06; const val PASSWORD = 0xCC07; const val WIFI = 0xCC08; const val STATE = 0xCC09; const val BATTERY = 0xCC10
    const val SETUP = 0xEE01

    val ON = byteArrayOf(1); val OFF = byteArrayOf(0)
    val PAIR = bytes(0x06, 0x08, 0x01, 0, 0, 0, 0)
    /** El primer byte cuenta los que van detrás: con tres, como circula en la documentación, falta uno y la cámara la rechaza. */
    val SLEEP = bytes(0x03, 0x08, 0x13, 0x00)
    /** Soltar un disparador que nadie ha apretado: no hace nada, y solo da error si la cámara no admite el mando. */
    val PROBE = bytes(0x01, 0x06)
    /** Mientras se repita, la cámara no se apaga sola. */
    val STAY = bytes(0x03, 0x08, 0x10, 0x00)

    val HALF = bytes(0x01, 0x07) to bytes(0x01, 0x06)
    val FULL = bytes(0x01, 0x09) to bytes(0x01, 0x08)
    val MOVIE = bytes(0x01, 0x0F) to bytes(0x01, 0x0E)
    val TELE = bytes(0x02, 0x45, 0x40) to bytes(0x02, 0x44, 0x00)
    val WIDE = bytes(0x02, 0x47, 0x40) to bytes(0x02, 0x46, 0x00)

    /** Lo que cuenta la cámara mientras se usa el mando: qué ha pasado y si empieza o termina. */
    enum class Event(val code: Int) { FOCUS(0x3F), SHUTTER(0xA0), MOVIE(0xD5), REFUSED(0xC3) }
    fun event(b: ByteArray): Pair<Event, Boolean>? = if (b.size < 3 || b[0].toInt() != 2) null else Event.entries.firstOrNull { it.code == b[1].toInt() and 0xFF }?.let { it to (b[2].toInt() and 0x20 != 0) }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** Las cuatro cifras de una característica: 0000DD11-… es DD11. */
    fun short(u: UUID) = (u.mostSignificantBits ushr 32).toInt() and 0xFFFF

    /** Nombre o contraseña de la red: tres bytes de cabecera y el texto. */
    fun text(b: ByteArray): String = if (b.size <= 3) "" else String(b, 3, b.size - 3, Charsets.UTF_8).trimEnd('\u0000')

    /** Estado del Wi-Fi de la cámara: 0 apagado, 1 arrancando, 2 encendido, 3 apagándose. null si no lo dice. */
    fun wifi(b: ByteArray): Int? = status(b)[1]

    /** La lista de estados: etiqueta de dos bytes, longitud y valor. Delante puede llevar una cabecera de tres bytes. */
    internal fun status(b: ByteArray): Map<Int, Int> {
        for (start in listOf(3, 1, 0)) for (wide in listOf(1, 2)) {
            val out = HashMap<Int, Int>()
            var i = start
            while (i + 2 + wide <= b.size) {
                val tag = (b[i].toInt() and 0xFF shl 8) or (b[i + 1].toInt() and 0xFF)
                val n = if (wide == 1) b[i + 2].toInt() and 0xFF else (b[i + 2].toInt() and 0xFF shl 8) or (b[i + 3].toInt() and 0xFF)
                val from = i + 2 + wide
                if (tag !in 1..0x20 || n !in 1..4 || from + n > b.size) break
                out[tag] = (0 until n).fold(0) { a, k -> (a shl 8) or (b[from + k].toInt() and 0xFF) }
                i = from + n
            }
            if (i == b.size && out.isNotEmpty()) return out
        }
        return emptyMap()
    }

    /** Batería en tanto por ciento. */
    fun battery(b: ByteArray): Int? {
        if (b.size < 11) return null
        // Cabecera de cuatro bytes y, en cada batería, tres de datos y el porcentaje en cuatro.
        for (at in listOf(7, 10)) if (at + 4 <= b.size) ByteBuffer.wrap(b, at, 4).int.let { if (it in 1..100) return it }
        return null
    }

    /** Si la cámara quiere que se le mande también la zona horaria. */
    fun wantsZone(b: ByteArray?) = b == null || b.size < 5 || b[4].toInt() and 2 != 0

    /**
     * Dónde se está y qué hora es, como lo espera la cámara: coordenadas en diezmillonésimas de grado, hora universal y,
     * si la pide, la diferencia con la local.
     */
    fun place(lat: Double, lon: Double, at: Instant, zone: ZoneId, withZone: Boolean): ByteArray {
        val size = if (withZone) 95 else 91
        val b = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
        b.putShort((size - 2).toShort()).put(0x08).put(0x02).put(0xFC.toByte()).put(if (withZone) 3 else 0)
        b.put(byteArrayOf(0, 0, 0x10, 0x10, 0x10))
        b.putInt((lat * 1e7).let { Math.round(it).toInt() }).putInt(Math.round(lon * 1e7).toInt())
        val t = at.atOffset(ZoneOffset.UTC)
        b.putShort(t.year.toShort()).put(t.monthValue.toByte()).put(t.dayOfMonth.toByte()).put(t.hour.toByte()).put(t.minute.toByte()).put(t.second.toByte())
        if (withZone) {
            val rules = zone.rules
            b.position(91)
            val summer = rules.getDaylightSavings(at).toMinutes().toInt()
            b.putShort((rules.getStandardOffset(at).totalSeconds / 60.0).roundToInt().toShort()).putShort(summer.toShort())
        }
        return b.array()
    }
}
