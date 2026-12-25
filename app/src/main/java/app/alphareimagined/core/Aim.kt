package app.alphareimagined.core

/**
 * Decide cómo mirar mientras se busca un código: con qué exposición y con cuánto zoom. Una pantalla encendida
 * sale quemada con la exposición normal, y quemada no se lee por cerca que esté; así que se prueba más oscuro.
 * No sabe nada de Android: recibe lo que se ha visto en cada fotograma y dice qué hacer.
 */
class Aim(private val darkest: Float, private val brightest: Float) {
    enum class State { SEARCH, SEEN, READ }

    var state = State.SEARCH; private set
    /** Compensación en pasos de luz. */
    var ev = START.coerceIn(darkest, brightest); private set
    var zoom = 1f; private set
    /** La ha tocado el usuario: se respeta hasta que vuelva a automático. */
    var manual = false; private set

    private val ladder = listOf(START, -2f, -.3f, -3f).map { it.coerceIn(darkest, brightest) }.distinct()
    private var rung = 0
    private var since = -1L
    private var seenAt = -1L
    private var seenFrom = -1L

    fun hold(value: Float) { manual = true; ev = value.coerceIn(darkest, brightest) }
    fun auto(now: Long) { manual = false; rung = 0; ev = ladder[0]; since = now }

    /** [side] es lo que ocupa el código respecto al ancho de la imagen, o null si no hay ninguno. */
    fun look(now: Long, side: Float?, read: Boolean) {
        if (state == State.READ) return
        if (since < 0) since = now
        if (read) { state = State.READ; return }
        if (side == null) {
            // Un fotograma perdido no cuenta: el pulso tiembla.
            if (seenAt >= 0 && now - seenAt < LOST) return
            if (state == State.SEEN) { state = State.SEARCH; since = now; seenFrom = -1 }
            if (now - since > LOST * 2) zoom = 1f
            if (!manual && ladder.size > 1 && now - since > RUNG) { rung = (rung + 1) % ladder.size; ev = ladder[rung]; since = now }
            return
        }
        seenAt = now
        if (state == State.SEARCH) { state = State.SEEN; seenFrom = now; since = now }
        // Se ve pero no se lee. Si es pequeño, se acerca la cámara sola; si ya es grande, sobra o falta luz.
        if (now - seenFrom > PATIENCE && side < NEAR) zoom = maxOf(zoom, (zoom * TARGET / side).coerceIn(1f, MAX_ZOOM))
        else if (!manual && side >= NEAR && now - since > RUNG) { ev = if (ev - .7f >= darkest) ev - .7f else ladder[0]; since = now }
    }

    private companion object {
        const val START = -1f
        const val RUNG = 650L
        const val LOST = 350L
        const val PATIENCE = 450L
        const val NEAR = .3f
        const val TARGET = .46f
        const val MAX_ZOOM = 4f
    }
}
