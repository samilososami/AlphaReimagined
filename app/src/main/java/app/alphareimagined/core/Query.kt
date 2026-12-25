package app.alphareimagined.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class Sort(val title: String) { DATE("Fecha"), NAME("Nombre"), SIZE("Tamaño"), LENS("Objetivo"), FOCAL("Focal"), ISO("ISO") }
enum class Group(val title: String) { NONE("Sin carpetas"), DAY("Por día"), MONTH("Por mes"), LENS("Por objetivo"), PLACE("Por lugar"), KIND("Por tipo") }
enum class IsoBand(val title: String, val range: IntRange) { LOW("Hasta 400", 1..400), MID("500 a 1600", 401..1600), HIGH("2000 a 6400", 1601..6400), EXTREME("Más de 6400", 6401..Int.MAX_VALUE) }
enum class Shape(val title: String) { WIDE("Horizontales"), TALL("Verticales") }

data class Query(
    val kinds: Set<Kind> = emptySet(),
    val onlyNew: Boolean = false,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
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
            (q.from == null || !s.day.isBefore(q.from)) && (q.to == null || !s.day.isAfter(q.to)) &&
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

fun folders(shots: List<Shot>, metas: Map<String, Meta>, group: Group): List<Folder> {
    fun by(f: (Shot) -> Pair<String, String>) = shots.groupBy(f).map { (k, v) -> Folder(k.first, k.second, v) }
    return when (group) {
        Group.NONE -> emptyList()
        Group.DAY -> by { it.day.toString() to dayTitle(it.day) }
        Group.MONTH -> by { YearMonth.from(it.day).let { m -> m.toString() to monthTitle(m) } }
        Group.LENS -> by { (metas[it.key]?.lens ?: "").let { l -> l to l.ifEmpty { "Objetivo sin leer" } } }.sortedByDescending { it.shots.size }.sortedBy { it.id.isEmpty() }
        Group.PLACE -> by { (metas[it.key]?.place ?: "").let { l -> l to l.ifEmpty { "Sin ubicación" } } }.sortedByDescending { it.shots.size }.sortedBy { it.id.isEmpty() }
        Group.KIND -> by { it.kind.name to kindTitle(it.kind) }.sortedBy { it.id }
    }
}

/** En parejas RAW+JPG se queda con lo que pida el usuario; el resto pasa tal cual. */
fun pairing(shots: List<Shot>, keep: Kind?): List<Shot> {
    if (keep == null) return shots
    val stems = shots.filter { it.kind == keep }.mapTo(HashSet()) { it.stem }
    return shots.filter { it.kind == keep || it.kind == Kind.VIDEO || it.stem !in stems }
}

fun kindTitle(k: Kind) = when (k) { Kind.JPEG -> "JPG"; Kind.RAW -> "RAW"; Kind.VIDEO -> "Vídeo"; Kind.OTHER -> "Otros" }

private val es: Locale = Locale.forLanguageTag("es-ES")
private val thisYear = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", es)
private val otherYear = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", es)
private val month = DateTimeFormatter.ofPattern("MMMM yyyy", es)
private val brief = DateTimeFormatter.ofPattern("d MMM yyyy", es)

fun dayTitle(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (ChronoUnit.DAYS.between(d, today)) {
    0L -> "Hoy"
    1L -> "Ayer"
    else -> d.format(if (d.year == today.year) thisYear else otherYear).replaceFirstChar { it.uppercase() }
}

fun monthTitle(m: YearMonth): String = m.format(month).replaceFirstChar { it.uppercase() }
fun shortDay(d: LocalDate): String = d.format(brief)
