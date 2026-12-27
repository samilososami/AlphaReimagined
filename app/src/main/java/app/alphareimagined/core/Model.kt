package app.alphareimagined.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

enum class Kind { JPEG, RAW, VIDEO, OTHER }
enum class Link { USB, WIFI }

/** Un archivo de la tarjeta, tal y como lo describe la cámara. */
data class Shot(
    val handle: Int,
    val name: String,
    val size: Long,
    val width: Int,
    val height: Int,
    val takenAt: Long,
    val kind: Kind,
    /** La cámara solo entrega un JPG convertido, no el RAW original (alphas antiguas por Wi-Fi). */
    val reduced: Boolean = false,
) {
    /** Identidad estable entre sesiones: la cámara puede reasignar los handles al reconectar. */
    val key: String = "${name.lowercase()}|$size|${takenAt / 1000}"
    /** Igual que [key] sin el tamaño, que algunas cámaras no dicen por Wi-Fi. */
    val loose: String get() = "${name.lowercase()}|${takenAt / 1000}"
    val stem: String get() = name.substringBeforeLast('.').lowercase() + "|" + takenAt / 1000
    val day: LocalDate = Instant.ofEpochMilli(takenAt).atZone(ZoneId.systemDefault()).toLocalDate()
}

/** Lo que sabemos de una toma leyendo sus metadatos EXIF. */
data class Meta(
    val lens: String? = null,
    val iso: Int? = null,
    val aperture: Double? = null,
    val exposure: Double? = null,
    val focal: Double? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val orientation: Int = 1,
    val place: String? = null,
    /** Con qué curva se grabó, si es un vídeo y lo dice. */
    val gamma: Gamma? = null,
) {
    val exposureText: String?
        get() = exposure?.takeIf { it > 0 }?.let { if (it >= 0.4) "${trim(it)}\"" else "1/${Math.round(1 / it)}" }

    companion object {
        fun trim(v: Double): String =
            if (v % 1.0 == 0.0) v.toInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
    }
}

/** Fecha PTP: "20261224T153012", con décimas o zona opcionales. Es hora local de la cámara. */
fun parsePtpDate(s: String): Long? = runCatching {
    if (s.length < 15 || s[8] != 'T') return null
    fun n(a: Int, b: Int) = s.substring(a, b).toInt()
    LocalDateTime.of(n(0, 4), n(4, 6), n(6, 8), n(9, 11), n(11, 13), n(13, 15))
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}.getOrNull()

fun kindOf(format: Int, name: String): Kind = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "hif", "heif" -> Kind.JPEG
    "arw", "sr2", "srf" -> Kind.RAW
    "mp4", "mov", "mts", "m2ts" -> Kind.VIDEO
    "" -> when (format) {
        0x3801 -> Kind.JPEG
        0xB101 -> Kind.RAW
        0x300D, 0x300B, 0xB982 -> Kind.VIDEO
        else -> Kind.OTHER
    }
    else -> Kind.OTHER
}
