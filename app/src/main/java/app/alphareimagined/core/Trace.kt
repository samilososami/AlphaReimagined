package app.alphareimagined.core

import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Lo que se dicen la cámara y el móvil. Se puede enviar desde Ajustes cuando algo no va. Nunca guarda claves. */
object Trace {
    private const val MAX = 1500
    private val lines = ArrayDeque<String>()
    private var last = ""
    private var again = 1
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    @Synchronized fun add(line: String) {
        // Las esperas repiten la misma pregunta muchas veces: basta con contarlas.
        if (line == last) { again++; lines[lines.lastIndex] = lines.last().substringBefore("  (x") + "  (x$again)"; return }
        last = line; again = 1
        if (lines.size >= MAX) lines.removeFirst()
        lines.addLast(LocalTime.now().format(clock) + "  " + line)
    }

    @Synchronized fun text(): String = lines.joinToString("\n")
    val empty: Boolean @Synchronized get() = lines.isEmpty()
}

internal fun hex(v: Int) = "0x%04X".format(v)
