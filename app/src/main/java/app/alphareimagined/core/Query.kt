package app.alphareimagined.core

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class Sort { DATE, NAME, SIZE, LENS, FOCAL, ISO }
enum class Group { NONE, ALBUM, SUBJECT, ALIKE, DAY, MONTH, LENS, PLACE, KIND }
enum class IsoBand(val range: IntRange) { LOW(1..400), MID(401..1600), HIGH(1601..6400), EXTREME(6401..Int.MAX_VALUE) }
enum class Shape { WIDE, TALL }

data class Query(
    val kinds: Set<Kind> = emptySet(),
    val onlyNew: Boolean = false,
    /** Solo los vídeos grabados en log: los que hay que revelar con un LUT. */
    val log: Boolean = false,
    val days: Set<LocalDate> = emptySet(),
    val lenses: Set<String> = emptySet(),
    val places: Set<String> = emptySet(),
    val iso: Set<IsoBand> = emptySet(),
    val shape: Shape? = null,
    val subjects: Set<Subject> = emptySet(),
    /** La toma a la que se tienen que parecer. */
    val like: String? = null,
    /** Lo que se busca, con palabras. */
    val text: String? = null,
    val sort: Sort = Sort.DATE,
    val ascending: Boolean = false,
    val group: Group = Group.NONE,
) {
    val narrowed get() = copy(sort = Sort.DATE, ascending = false, group = Group.NONE) != Query()
}

/** [best] es la más nítida de una serie de fotos casi iguales. */
data class Folder(val id: String, val title: String, val shots: List<Shot>, val best: Set<String> = emptySet())

fun tall(shot: Shot, meta: Meta?) = meta?.orientation in 5..8 || shot.height > shot.width

/** [hits] son las fotos que encajan con lo que se busca y cuánto encajan. */
fun select(shots: List<Shot>, metas: Map<String, Meta>, saved: Set<String>, q: Query, glances: Map<String, Glance> = emptyMap(), hits: Map<String, Float>? = null): List<Shot> {
    val out = shots.filter { s ->
        val m = metas[s.key]
        (q.kinds.isEmpty() || s.kind in q.kinds) &&
            (!q.onlyNew || s.key !in saved) &&
            (!q.log || m?.gamma?.log == true) &&
            (q.days.isEmpty() || s.day in q.days) &&
            (q.lenses.isEmpty() || m?.lens in q.lenses) &&
            (q.places.isEmpty() || m?.place in q.places) &&
            (hits == null || s.key in hits) &&
            (q.subjects.isEmpty() || glances[s.key]?.subject in q.subjects) &&
            (q.iso.isEmpty() || m?.iso?.let { i -> q.iso.any { i in it.range } } == true) &&
            (q.shape == null || tall(s, m) == (q.shape == Shape.TALL))
    }
    if (q.like != null) return alike(q.like, out, glances)
    if (hits != null && q.sort == Sort.DATE && !q.ascending) return out.sortedWith(compareByDescending<Shot> { hits[it.key] }.thenByDescending { it.takenAt }.thenByDescending { it.name })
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

fun folders(shots: List<Shot>, metas: Map<String, Meta>, group: Group, shelves: Shelves = Shelves(), glances: Map<String, Glance> = emptyMap()): List<Folder> {
    fun by(f: (Shot) -> Pair<String, String>) = shots.groupBy(f).map { (k, v) -> Folder(k.first, k.second, v) }
    return when (group) {
        Group.NONE -> emptyList()
        Group.ALBUM -> by { shelves.of(it).let { a -> (a?.id?.toString() ?: "") to (a?.name ?: say.noAlbum) } }.sortedBy { it.title.lowercase() }.sortedBy { it.id.isEmpty() }
        // Siempre en el mismo orden, para que no bailen mientras se reconocen; al final, lo dudoso y lo que falta por mirar.
        Group.SUBJECT -> by { s -> glances[s.key].let { g -> if (g == null) LATER to say.notSeen else g.subject?.let { it.name to say.title(it) } ?: (UNCLEAR to say.noSubject) } }
            .sortedBy { f -> when (f.id) { LATER -> 99; UNCLEAR -> 98; else -> Subject.valueOf(f.id).ordinal } }
        Group.ALIKE -> series(shots, glances).asReversed().map { run ->
            val first = run.first().shots.first()
            Folder("s" + first.stem, momentTitle(first.takenAt), run.flatMap { it.shots }, finest(run)?.shots?.mapTo(HashSet()) { it.key }.orEmpty())
        }
        Group.DAY -> by { it.day.toString() to dayTitle(it.day) }
        Group.MONTH -> by { YearMonth.from(it.day).let { m -> m.toString() to monthTitle(m) } }
        Group.LENS -> by { (metas[it.key]?.lens ?: "").let { l -> l to l.ifEmpty { say.lensUnknown } } }.sortedByDescending { it.shots.size }.sortedBy { it.id.isEmpty() }
        Group.PLACE -> by { (metas[it.key]?.place ?: "").let { l -> l to l.ifEmpty { say.placeUnknown } } }.sortedByDescending { it.shots.size }.sortedBy { it.id.isEmpty() }
        Group.KIND -> by { it.kind.name to say.title(it.kind) }.sortedBy { it.id }
    }
}

private const val LATER = "?"
private const val UNCLEAR = "-"

/** «Yesterday, 18:32» o «22 Dec, 18:32». */
fun momentTitle(at: Long): String {
    val t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()); val d = t.toLocalDate(); val now = LocalDate.now()
    val day = if (ChronoUnit.DAYS.between(d, now) in 0..1) dayTitle(d, now) else shortDay(d, year = d.year != now.year)
    return day + ", " + "%02d:%02d".format(t.hour, t.minute)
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
