package app.alphareimagined.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class Sort { DATE, NAME, SIZE, LENS, FOCAL, ISO }
enum class Group { NONE, ALBUM, DAY, MONTH, LENS, PLACE, KIND }
enum class IsoBand(val range: IntRange) { LOW(1..400), MID(401..1600), HIGH(1601..6400), EXTREME(6401..Int.MAX_VALUE) }
enum class Shape { WIDE, TALL }

data class Query(
    val kinds: Set<Kind> = emptySet(),
    val onlyNew: Boolean = false,
    val days: Set<LocalDate> = emptySet(),
    val lenses: Set<String> = emptySet(),
    val places: Set<String> = emptySet(),
    val iso: Set<IsoBand> = emptySet(),
    val shape: Shape? = null,
    val sort: Sort = Sort.DATE,
    val ascending: Boolean = false,
    val group: Group = Group.NONE,
) {
    val narrowed get() = copy(sort = Sort.DATE, ascending = false, group = Group.NONE) != Query()
}

data class Folder(val id: String, val title: String, val shots: List<Shot>)

fun tall(shot: Shot, meta: Meta?) = meta?.orientation in 5..8 || shot.height > shot.width

fun select(shots: List<Shot>, metas: Map<String, Meta>, saved: Set<String>, q: Query): List<Shot> {
    val out = shots.filter { s ->
        val m = metas[s.key]
        (q.kinds.isEmpty() || s.kind in q.kinds) &&
            (!q.onlyNew || s.key !in saved) &&
            (q.days.isEmpty() || s.day in q.days) &&
            (q.lenses.isEmpty() || m?.lens in q.lenses) &&
            (q.places.isEmpty() || m?.place in q.places) &&
            (q.iso.isEmpty() || m?.iso?.let { i -> q.iso.any { i in it.range } } == true) &&
            (q.shape == null || tall(s, m) == (q.shape == Shape.TALL))
    }
    // Lo que no tiene el dato va siempre al final, en los dos sentidos.
    fun <C : Comparable<C>> by(f: (Shot) -> C?): Comparator<Shot> {
        val value = Comparator<Shot> { a, b ->
            val x = f(a); val y = f(b)
            when {
                x == null && y == null -> 0
                x == null -> 1
                y == null -> -1
                else -> if (q.ascending) x.compareTo(y) else y.compareTo(x)
            }
        }
        return value.thenByDescending { it.takenAt }.thenByDescending { it.name }
    }
    return out.sortedWith(when (q.sort) {
        Sort.DATE -> if (q.ascending) compareBy<Shot> { it.takenAt }.thenBy { it.name } else compareByDescending<Shot> { it.takenAt }.thenByDescending { it.name }
        Sort.NAME -> by { it.name.lowercase() }
        Sort.SIZE -> by { it.size }
        Sort.LENS -> by { metas[it.key]?.lens }
        Sort.FOCAL -> by { metas[it.key]?.focal }
        Sort.ISO -> by { metas[it.key]?.iso }
    })
}

fun folders(shots: List<Shot>, metas: Map<String, Meta>, group: Group, shelves: Shelves = Shelves()): List<Folder> {
    fun by(f: (Shot) -> Pair<String, String>) = shots.groupBy(f).map { (k, v) -> Folder(k.first, k.second, v) }
    return when (group) {
        Group.NONE -> emptyList()
        Group.ALBUM -> by { shelves.of(it).let { a -> (a?.id?.toString() ?: "") to (a?.name ?: say.noAlbum) } }.sortedBy { it.title.lowercase() }.sortedBy { it.id.isEmpty() }
        Group.DAY -> by { it.day.toString() to dayTitle(it.day) }
        Group.MONTH -> by { YearMonth.from(it.day).let { m -> m.toString() to monthTitle(m) } }
        Group.LENS -> by { (metas[it.key]?.lens ?: "").let { l -> l to l.ifEmpty { say.lensUnknown } } }.sortedByDescending { it.shots.size }.sortedBy { it.id.isEmpty() }
        Group.PLACE -> by { (metas[it.key]?.place ?: "").let { l -> l to l.ifEmpty { say.placeUnknown } } }.sortedByDescending { it.shots.size }.sortedBy { it.id.isEmpty() }
        Group.KIND -> by { it.kind.name to say.title(it.kind) }.sortedBy { it.id }
    }
}

/** En parejas RAW+JPG se queda con lo que pida el usuario; el resto pasa tal cual. */
fun pairing(shots: List<Shot>, keep: Kind?): List<Shot> {
    if (keep == null) return shots
    val stems = shots.filter { it.kind == keep }.mapTo(HashSet()) { it.stem }
    return shots.filter { it.kind == keep || it.kind == Kind.VIDEO || it.stem !in stems }
}

private fun LocalDate.write(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, say.locale)).replaceFirstChar { it.uppercase() }

fun dayTitle(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (ChronoUnit.DAYS.between(d, today)) {
    0L -> say.today
    1L -> say.yesterday
    else -> d.write(if (d.year == today.year) say.dayThisYear else say.dayOtherYear)
}

fun monthTitle(m: YearMonth): String = m.atDay(1).write("MMMM yyyy")
/** «Dec», «Dic». */
fun monthName(m: YearMonth): String = m.atDay(1).write("LLL").take(3)
fun shortDay(d: LocalDate, year: Boolean = true): String = d.write(if (year) "d MMM yyyy" else "d MMM")

/** «24 Dec 2026», «24 to 26 Dec 2026» o «5 days». */
fun daysText(days: Set<LocalDate>): String {
    val a = days.min(); val b = days.max()
    return when {
        a == b -> shortDay(a)
        ChronoUnit.DAYS.between(a, b) + 1 != days.size.toLong() -> say.days(days.size)
        a.year == b.year && a.month == b.month -> say.range("${a.dayOfMonth}", shortDay(b))
        a.year == b.year -> say.range(shortDay(a, year = false), shortDay(b))
        else -> say.range(shortDay(a), shortDay(b))
    }
}
