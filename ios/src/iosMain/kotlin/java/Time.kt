package java.time

import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import platform.Foundation.*

// Fechas sobre el calendario de siempre. Los nombres de meses y días los pone iOS en cada idioma.

class DateTimeException(m: String? = null) : RuntimeException(m)

enum class DayOfWeek { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY; val value get() = ordinal + 1; fun plus(n: Long) = entries[(ordinal + n).mod(7)]
    fun getDisplayName(s: java.time.format.TextStyle, l: Locale) = write(if (s == java.time.format.TextStyle.FULL) "EEEE" else if (s == java.time.format.TextStyle.NARROW) "EEEEE" else "EEE", l, LocalDate.of(2024, 1, 1 + ordinal).atStartOfDay()) }
enum class Month { JANUARY, FEBRUARY, MARCH, APRIL, MAY, JUNE, JULY, AUGUST, SEPTEMBER, OCTOBER, NOVEMBER, DECEMBER; val value get() = ordinal + 1 }

open class ZoneId internal constructor(internal val z: NSTimeZone, val id: String) {
    internal fun shift(sec: Long) = z.secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(sec.toDouble())).toLong()
    override fun toString() = id
    val rules get() = ZoneRules(z)
    companion object { fun systemDefault() = ZoneId(NSTimeZone.localTimeZone, NSTimeZone.localTimeZone.name); fun of(n: String) = if (n == "UTC" || n == "Z") ZoneOffset.UTC else ZoneId(NSTimeZone.timeZoneWithName(n) ?: throw DateTimeException(n), n) }
}
class ZoneOffset private constructor(val totalSeconds: Int) : ZoneId(NSTimeZone.timeZoneForSecondsFromGMT(totalSeconds.toLong()), if (totalSeconds == 0) "Z" else (if (totalSeconds < 0) "-" else "+") + "%02d:%02d".format(kotlin.math.abs(totalSeconds) / 3600, kotlin.math.abs(totalSeconds) / 60 % 60)) {
    companion object { val UTC = ZoneOffset(0); fun ofTotalSeconds(s: Int) = ZoneOffset(s); fun of(s: String) = if (s == "Z") UTC else s.drop(1).replace(":", "").let { ZoneOffset((it.take(2).toInt() * 3600 + it.drop(2).ifEmpty { "0" }.toInt() * 60) * if (s[0] == '-') -1 else 1) } }
}
class ZoneRules internal constructor(private val z: NSTimeZone) {
    private fun on(i: Instant) = NSDate.dateWithTimeIntervalSince1970(i.epochSecond.toDouble())
    fun getOffset(i: Instant) = ZoneOffset.ofTotalSeconds(z.secondsFromGMTForDate(on(i)).toInt())
    fun getDaylightSavings(i: Instant) = Duration((z.daylightSavingTimeOffsetForDate(on(i)) * 1000).toLong())
    fun getStandardOffset(i: Instant) = ZoneOffset.ofTotalSeconds(z.secondsFromGMTForDate(on(i)).toInt() - z.daylightSavingTimeOffsetForDate(on(i)).toInt())
}
class Duration(private val ms: Long) { fun toMillis() = ms; fun toMinutes() = ms / 60_000; val seconds get() = ms / 1000 }
class Instant private constructor(private val ms: Long) : Comparable<Instant> {
    fun toEpochMilli() = ms; val epochSecond get() = ms.floorDiv(1000L)
    fun atZone(z: ZoneId) = ZonedDateTime(LocalDateTime.ofInstant(this, z), z)
    fun atOffset(z: ZoneOffset) = OffsetDateTime(LocalDateTime.ofInstant(this, z), z)
    fun plusMillis(n: Long) = Instant(ms + n); fun minusMillis(n: Long) = Instant(ms - n); fun plusSeconds(n: Long) = Instant(ms + n * 1000)
    override fun compareTo(other: Instant) = ms.compareTo(other.ms); override fun equals(other: Any?) = other is Instant && other.ms == ms; override fun hashCode() = ms.hashCode()
    companion object { fun ofEpochMilli(n: Long) = Instant(n); fun ofEpochSecond(n: Long) = Instant(n * 1000); fun now() = Instant(System.currentTimeMillis()) }
}

/** Días desde 1970 de una fecha, y al revés. */
private fun days(y: Int, m: Int, d: Int): Long { val a = if (m <= 2) y - 1 else y; val era = a.floorDiv(400); val yoe = a - era * 400; val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1; return era * 146097L + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468 }

class LocalDate private constructor(val year: Int, val monthValue: Int, val dayOfMonth: Int) : Comparable<LocalDate> {
    fun toEpochDay() = days(year, monthValue, dayOfMonth)
    val month get() = Month.entries[monthValue - 1]
    val dayOfWeek get() = DayOfWeek.entries[(toEpochDay() + 3).mod(7)]
    val dayOfYear get() = (toEpochDay() - days(year, 1, 1)).toInt() + 1
    fun lengthOfMonth() = YearMonth.of(year, monthValue).lengthOfMonth()
    fun plusDays(n: Long) = ofEpochDay(toEpochDay() + n); fun minusDays(n: Long) = plusDays(-n)
    fun plusWeeks(n: Long) = plusDays(7 * n); fun minusWeeks(n: Long) = plusDays(-7 * n)
    fun plusMonths(n: Long) = YearMonth.from(this).plusMonths(n).let { of(it.year, it.monthValue, minOf(dayOfMonth, it.lengthOfMonth())) }; fun minusMonths(n: Long) = plusMonths(-n)
    fun plusYears(n: Long) = plusMonths(12 * n); fun minusYears(n: Long) = plusMonths(-12 * n)
    fun withDayOfMonth(d: Int) = of(year, monthValue, d)
    fun atStartOfDay() = LocalDateTime.of(year, monthValue, dayOfMonth, 0, 0)
    fun atStartOfDay(z: ZoneId) = atStartOfDay().atZone(z)
    fun atTime(h: Int, m: Int, s: Int = 0) = LocalDateTime.of(year, monthValue, dayOfMonth, h, m, s)
    fun isBefore(o: LocalDate) = this < o; fun isAfter(o: LocalDate) = this > o; fun isEqual(o: LocalDate) = this == o
    fun format(f: DateTimeFormatter) = f.format(atStartOfDay())
    override fun compareTo(other: LocalDate) = toEpochDay().compareTo(other.toEpochDay())
    override fun equals(other: Any?) = other is LocalDate && other.toEpochDay() == toEpochDay()
    override fun hashCode() = toEpochDay().hashCode()
    override fun toString() = "%04d-%02d-%02d".format(year, monthValue, dayOfMonth)
    companion object {
        fun of(y: Int, m: Int, d: Int): LocalDate { if (m !in 1..12 || d < 1 || d > YearMonth.of(y, m).lengthOfMonth()) throw DateTimeException("$y-$m-$d"); return LocalDate(y, m, d) }
        fun ofEpochDay(n: Long): LocalDate { val z = n + 719468; val era = z.floorDiv(146097L); val doe = z - era * 146097; val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365; val doy = doe - (365 * yoe + yoe / 4 - yoe / 100); val mp = (5 * doy + 2) / 153; val m = (if (mp < 10) mp + 3 else mp - 9).toInt(); return LocalDate((yoe + era * 400).toInt() + (if (m <= 2) 1 else 0), m, (doy - (153 * mp + 2) / 5 + 1).toInt()) }
        fun now() = LocalDateTime.now().toLocalDate()
        fun parse(s: String): LocalDate = s.split('-').let { if (it.size != 3) throw DateTimeException(s); of(it[0].toInt(), it[1].toInt(), it[2].toInt()) }
    }
}
class LocalTime(val hour: Int, val minute: Int, val second: Int = 0) { fun format(f: DateTimeFormatter) = f.format(LocalDateTime.of(2000, 1, 1, hour, minute, second)) }
class LocalDateTime private constructor(private val d: LocalDate, val hour: Int, val minute: Int, val second: Int, val nano: Int) : Comparable<LocalDateTime> {
    val year get() = d.year; val monthValue get() = d.monthValue; val dayOfMonth get() = d.dayOfMonth; val dayOfWeek get() = d.dayOfWeek
    fun toLocalDate() = d; fun toLocalTime() = LocalTime(hour, minute, second)
    internal val sec get() = d.toEpochDay() * 86400 + hour * 3600 + minute * 60 + second
    fun toInstant(z: ZoneOffset) = Instant.ofEpochMilli((sec - z.totalSeconds) * 1000 + nano / 1_000_000)
    fun toEpochSecond(z: ZoneOffset) = sec - z.totalSeconds
    fun atZone(z: ZoneId) = ZonedDateTime(this, z)
    fun plusDays(n: Long) = at(sec + n * 86400, nano); fun plusHours(n: Long) = at(sec + n * 3600, nano); fun plusMinutes(n: Long) = at(sec + n * 60, nano); fun plusSeconds(n: Long) = at(sec + n, nano); fun minusDays(n: Long) = plusDays(-n); fun minusMinutes(n: Long) = plusMinutes(-n)
    fun withNano(n: Int) = at(sec, n); fun withSecond(s: Int) = at(sec - second + s, nano)
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun compareTo(other: LocalDateTime) = compareValuesBy(this, other, { it.sec }, { it.nano })
    override fun equals(other: Any?) = other is LocalDateTime && compareTo(other) == 0
    override fun hashCode() = sec.hashCode() * 31 + nano
    override fun toString() = "${d}T%02d:%02d".format(hour, minute) + (if (second + nano > 0) ":%02d".format(second) else "")
    companion object {
        internal fun at(s: Long, n: Int): LocalDateTime { val t = s.mod(86400L).toInt(); return LocalDateTime(LocalDate.ofEpochDay(s.floorDiv(86400L)), t / 3600, t / 60 % 60, t % 60, n) }
        fun of(y: Int, m: Int, d: Int, h: Int, mi: Int, s: Int = 0, n: Int = 0): LocalDateTime { if (h !in 0..23 || mi !in 0..59 || s !in 0..59) throw DateTimeException("$h:$mi:$s"); return LocalDateTime(LocalDate.of(y, m, d), h, mi, s, n) }
        fun ofInstant(i: Instant, z: ZoneId) = at(i.epochSecond + z.shift(i.epochSecond), (i.toEpochMilli().mod(1000L) * 1_000_000).toInt())
        fun ofEpochSecond(s: Long, n: Int, z: ZoneOffset) = at(s + z.totalSeconds, n)
        fun now() = ofInstant(Instant.now(), ZoneId.systemDefault())
        /** «2026-12-24T10:12:30», o con el patrón de números que se diga. */
        fun parse(s: String, f: DateTimeFormatter? = null): LocalDateTime {
            if (f == null) { val m = Regex("(\\d{4})-(\\d\\d)-(\\d\\d)T(\\d\\d):(\\d\\d)(?::(\\d\\d))?.*").matchEntire(s) ?: throw DateTimeException(s); val v = m.groupValues; return of(v[1].toInt(), v[2].toInt(), v[3].toInt(), v[4].toInt(), v[5].toInt(), v[6].ifEmpty { "0" }.toInt()) }
            val p = f.p.replace("'", ""); if (p.length != s.length) throw DateTimeException(s)
            fun n(c: Char, d: Int): Int { val i = p.indexOf(c); return if (i < 0) d else s.substring(i, p.lastIndexOf(c) + 1).toIntOrNull() ?: throw DateTimeException(s) }
            for (i in p.indices) if (p[i] !in "yMdHmsS" && p[i] != s[i]) throw DateTimeException(s)
            return of(n('y', 2000), n('M', 1), n('d', 1), n('H', 0), n('m', 0), n('s', 0))
        }
    }
}
class ZonedDateTime(private val t: LocalDateTime, val zone: ZoneId) {
    fun toInstant(): Instant {
        // Al cambiar la hora hay una que se repite y otra que no existe: en las dos manda la de antes del cambio, como en Java.
        val before = zone.shift(t.sec - 86400); val after = zone.shift(t.sec + 86400)
        val s = if (zone.shift(t.sec - before) != before && zone.shift(t.sec - after) == after) t.sec - after else t.sec - before
        return Instant.ofEpochMilli(s * 1000 + t.nano / 1_000_000)
    }
    fun toLocalDate() = t.toLocalDate(); fun toLocalDateTime() = t; fun toLocalTime() = t.toLocalTime(); fun format(f: DateTimeFormatter) = f.format(t)
    val offset get() = ZoneOffset.ofTotalSeconds(zone.shift(toInstant().epochSecond).toInt())
    val year get() = t.year; val monthValue get() = t.monthValue; val dayOfMonth get() = t.dayOfMonth; val hour get() = t.hour; val minute get() = t.minute; val second get() = t.second
}
class OffsetDateTime(private val t: LocalDateTime, val offset: ZoneOffset) {
    fun toInstant() = t.toInstant(offset); fun toLocalDateTime() = t
    val year get() = t.year; val monthValue get() = t.monthValue; val dayOfMonth get() = t.dayOfMonth; val hour get() = t.hour; val minute get() = t.minute; val second get() = t.second
    companion object { fun parse(s: String): OffsetDateTime { val m = Regex("(.*T[^Z+-]*)(Z|[+-]\\d\\d:?\\d\\d)").matchEntire(s) ?: throw DateTimeException(s); return OffsetDateTime(LocalDateTime.parse(m.groupValues[1]), ZoneOffset.of(m.groupValues[2])) } }
}
class YearMonth private constructor(val year: Int, val monthValue: Int) : Comparable<YearMonth> {
    fun lengthOfMonth() = when (monthValue) { 2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }
    fun atDay(d: Int) = LocalDate.of(year, monthValue, d); fun atEndOfMonth() = atDay(lengthOfMonth())
    fun plusMonths(n: Long): YearMonth { val k = year * 12L + monthValue - 1 + n; return YearMonth(k.floorDiv(12L).toInt(), k.mod(12L).toInt() + 1) }; fun minusMonths(n: Long) = plusMonths(-n)
    fun format(f: DateTimeFormatter) = f.format(atDay(1).atStartOfDay())
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.monthValue })
    override fun equals(other: Any?) = other is YearMonth && compareTo(other) == 0; override fun hashCode() = year * 12 + monthValue
    override fun toString() = "%04d-%02d".format(year, monthValue)
    companion object { fun of(y: Int, m: Int) = YearMonth(y, m); fun from(d: LocalDate) = YearMonth(d.year, d.monthValue); fun now() = from(LocalDate.now()); fun parse(s: String) = s.split('-').let { YearMonth(it[0].toInt(), it[1].toInt()) } }
}

/** Una fecha escrita con ese patrón, en ese idioma. */
internal fun write(p: String, l: Locale?, t: LocalDateTime): String {
    val f = NSDateFormatter(); f.locale = NSLocale(localeIdentifier = l?.tag ?: "en_US_POSIX"); f.timeZone = NSTimeZone.timeZoneForSecondsFromGMT(0); f.calendar = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian); f.dateFormat = p
    return f.stringFromDate(NSDate.dateWithTimeIntervalSince1970(t.sec + t.nano / 1e9))
}
