package java.time.format

import java.time.LocalDateTime
import java.util.Locale

enum class TextStyle { FULL, SHORT, NARROW }
class DateTimeFormatter private constructor(internal val p: String, private val l: Locale?) {
    fun format(t: LocalDateTime): String = java.time.write(p, l, t)
    fun format(t: java.time.LocalDate): String = format(t.atStartOfDay())
    fun format(t: java.time.ZonedDateTime): String = format(t.toLocalDateTime())
    fun withLocale(l: Locale) = DateTimeFormatter(p, l)
    companion object { fun ofPattern(p: String, l: Locale? = null) = DateTimeFormatter(p, l); val ISO_LOCAL_DATE = DateTimeFormatter("yyyy-MM-dd", null) }
}
class DateTimeParseException(m: String) : RuntimeException(m)
