package app.alphareimagined.core

import java.time.LocalDate

/** Un álbum con nombre. En el móvil es una carpeta dentro de la de la app. */
data class Album(val id: Long, val name: String)

/**
 * En qué álbum va cada foto. Un día entero puede tener álbum, y entonces entran también las fotos que se
 * hagan después; lo que se diga de una foto suelta manda sobre lo que se diga de su día.
 */
class Shelves(val albums: List<Album> = emptyList(), private val shots: Map<String, Long> = emptyMap(), val days: Map<LocalDate, Long> = emptyMap()) {
    private val byId = albums.associateBy { it.id }
    // La misma foto por cable y por Wi-Fi puede llevar unos segundos de diferencia.
    private val loose by lazy { Known(shots.entries.map { it.key to it.value }) }

    fun of(shot: Shot): Album? {
        val said = shots[shot.key] ?: if (shots.isEmpty()) null else loose.find(shot)
        return (said ?: days[shot.day])?.let(byId::get)
    }
    fun of(day: LocalDate): Album? = days[day]?.let(byId::get)
    fun daysOf(album: Long): List<LocalDate> = days.filterValues { it == album }.keys.sorted()

    companion object {
        /** Quitada a propósito de cualquier álbum, aunque su día tenga uno. */
        const val NONE = 0L
        private val BAD = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

        /** Nombre que sirva también de carpeta, o null si no queda nada. */
        fun clean(name: String): String? = name.replace(BAD, " ").replace(Regex("\\s+"), " ").trim().trim('.').trim().take(60).trim().ifEmpty { null }
    }
}

/** Cuánto hay ya en el móvil de un día, un mes o un año. */
data class Tally(val total: Int = 0, val saved: Int = 0, val missingBytes: Long = 0) {
    enum class State { NONE, SOME, ALL }

    val missing get() = total - saved
    val state get() = when { saved == 0 -> State.NONE; saved < total -> State.SOME; else -> State.ALL }
    operator fun plus(o: Tally) = Tally(total + o.total, saved + o.saved, missingBytes + o.missingBytes)
}

/** Recuento por días, del que salen el calendario y el mapa de actividad. */
fun tally(shots: List<Shot>, saved: Set<String>): Map<LocalDate, Tally> {
    val out = HashMap<LocalDate, Tally>()
    for (s in shots) {
        val one = if (s.key in saved) Tally(1, 1) else Tally(1, 0, s.size)
        out[s.day] = (out[s.day] ?: Tally()) + one
    }
    return out
}

fun Collection<Tally>.sum() = fold(Tally()) { a, b -> a + b }

/** La racha más larga de días seguidos con fotos. A igual largo, la más reciente. */
fun streakDays(days: Collection<LocalDate>): List<LocalDate> {
    var best = emptyList<LocalDate>(); var run = ArrayList<LocalDate>()
    for (d in days.sorted()) { if (run.lastOrNull()?.plusDays(1) != d) run = ArrayList(); run += d; if (run.size >= best.size) best = run }
    return best
}

/** De 1 a 5 según lo lejos que quede del día más activo. En raíz, para que un solo día enorme no apague a los demás. */
fun level(n: Int, most: Int): Int = if (n <= 0 || most <= 0) 0 else Math.ceil(5 * Math.sqrt(n / most.toDouble())).toInt().coerceIn(1, 5)

/** La foto que hay detrás de una clave guardada, con lo justo para saber de qué día es y a qué álbum va. */
fun shotOf(key: String): Shot? {
    val f = key.split('|')
    if (f.size != 3) return null
    return Shot(0, f[0], f[1].toLongOrNull() ?: 0, 0, 0, (f[2].toLongOrNull() ?: return null) * 1000, kindOf(0, f[0]))
}
