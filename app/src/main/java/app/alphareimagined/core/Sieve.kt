package app.alphareimagined.core

/**
 * Un archivo de la carpeta de la app en el móvil. [key] es como se apuntó al descargarlo, si lo descargó ella; [sub], la
 * subcarpeta en la que está; [starred], si es favorita en la galería; [mine], si la puso ahí la app.
 */
class Held(val uri: String, val shot: Shot, val sub: String = "", val key: String = shot.key, val starred: Boolean = false, val edited: Boolean = false, val mine: Boolean = true)

/** El mismo archivo varias veces, byte a byte: con uno basta. */
class Twins(val keep: Held, val spare: List<Held>)

/** Una foto de una serie con todos sus archivos: el JPG y el RAW van juntos. [spare] es otra versión, más pequeña, de una que ya está. */
class Cell(val files: List<Held>, val spare: Boolean = false, val crisp: Float? = null) {
    val cover: Held = files.firstOrNull { it.shot.kind == Kind.JPEG } ?: files.first()
    val id get() = cover.uri
    val size = files.sumOf { it.shot.size }
    val starred get() = files.any { it.starred }
    fun with(crisp: Float?) = Cell(files, spare, crisp)
}

/** Fotos casi iguales, en el orden en que se hicieron. [keep] son las que conviene dejar. */
class Strip(val frames: List<Cell>, val keep: Set<String>) { val at get() = frames.first().cover.shot.takenAt }

class Plan(val twins: List<Twins>, val strips: List<Strip>, val seen: Int) {
    val empty get() = twins.isEmpty() && strips.isEmpty()
}

/** Con cuál quedarse de varios archivos idénticos: la favorita, la que está en un álbum y la que conserva su nombre. */
fun twins(same: List<Held>): Twins {
    val l = same.sortedWith(compareByDescending<Held> { it.starred }.thenByDescending { it.sub.isNotEmpty() }.thenBy { Finds.clean(it.shot.name) != it.shot.name }.thenBy { it.shot.name.length }.thenBy { it.uri.length }.thenBy { it.uri })
    return Twins(l.first(), l.drop(1))
}

/** Las series de casi iguales. Las editadas no entran: alguien las quiso así. [prints] va por uri. */
fun sieve(held: List<Held>, prints: Map<String, Glance>): List<List<Cell>> {
    val takes = held.withIndex().filter { (_, h) -> !h.edited && (h.shot.kind == Kind.JPEG || h.shot.kind == Kind.RAW) }
        .groupBy { (_, h) -> Finds.clean(h.shot.name).substringBeforeLast('.').lowercase() + "|" + h.shot.takenAt / 1000 }.values
        .mapNotNull { l ->
            val files = l.sortedBy { it.value.shot.kind }
            files.firstNotNullOfOrNull { prints[it.value.uri] }?.let { g -> Take(files.map { (i, h) -> h.shot.copy(handle = i) }, g) }
        }
    return runs(takes).map { run -> run.flatMap { frames(it.shots.map { s -> held[s.handle] }) } }.filter { it.size > 1 }
}

/** El JPG más grande de una toma, con su RAW; y cada JPG de más, por su lado. */
private fun frames(files: List<Held>): List<Cell> {
    val (jpg, raw) = files.partition { it.shot.kind == Kind.JPEG }
    val by = jpg.sortedByDescending { it.shot.size }
    return listOf(Cell(by.take(1) + raw)) + by.drop(1).map { Cell(listOf(it), spare = true) }
}

/** Se quedan la más nítida y las favoritas. null si no hay forma de saber cuál es la más nítida. */
fun strip(frames: List<Cell>): Strip? {
    val own = frames.filter { !it.spare }
    val best = if (own.size == 1) own.first() else own.filter { it.crisp != null }.maxByOrNull { it.crisp!! } ?: return null
    return Strip(frames, frames.filter { it === best || it.starred }.mapTo(HashSet()) { it.id })
}

/** Los RAW que tienen su JPG al lado, cada uno con el suyo: el mismo nombre y hechos a la vez. */
fun rawWithJpeg(shots: List<Shot>): Map<Shot, Shot> {
    fun Shot.base() = name.substringBeforeLast('.').lowercase()
    val jpg = shots.filter { it.kind == Kind.JPEG && it.name.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg") }.groupBy { it.base() }
    return buildMap {
        // La tarjeta apunta cuándo se escribió cada archivo, y el RAW y el JPG no se escriben en el mismo segundo.
        for (r in shots) if (r.kind == Kind.RAW) jpg[r.base()]?.minByOrNull { kotlin.math.abs(it.takenAt - r.takenAt) }?.takeIf { kotlin.math.abs(it.takenAt - r.takenAt) <= 120_000 }?.let { put(r, it) }
    }
}
