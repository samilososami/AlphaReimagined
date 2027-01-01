package app.alphareimagined.core

import java.io.File
import java.io.FileWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Lo que se dicen la cámara y el móvil. Se puede enviar desde Ajustes cuando algo no va. Nunca guarda claves.
 * Va también a un archivo, para que un fallo siga ahí aunque la app se cierre o se pruebe después otra cosa.
 */
object Trace {
    private const val MAX = 1500
    private val lines = ArrayDeque<String>()
    private var last = ""
    private var again = 1
    private var file: FileWriter? = null
    private val clock = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")

    /** Recupera lo de antes y sigue apuntando en [f]. */
    @Synchronized fun keep(f: File, title: String) {
        runCatching {
            val old = if (f.exists()) f.readLines().takeLast(MAX * 2 / 3) else emptyList()
            f.writeText(old.joinToString("") { it + "\n" })
            lines.addAll(0, old)
            file = FileWriter(f, true)
        }
        raw("")
        raw("== $title")
    }

    @Synchronized fun add(line: String) {
        // Las esperas repiten la misma pregunta muchas veces: basta con contarlas.
        if (line == last) { again++; lines[lines.lastIndex] = lines.last().substringBefore("  (x") + "  (x$again)"; return }
        if (again > 1) store("    repeated $again times")
        last = line; again = 1
        raw(LocalDateTime.now().format(clock) + "  " + line)
    }

    private fun raw(line: String) {
        if (lines.size >= MAX) lines.removeFirst()
        lines.addLast(line)
        store(line)
    }

    private fun store(line: String) { runCatching { file?.run { write(line + "\n"); flush() } } }

    fun text(): String = synchronized(this) { lines.joinToString("\n").trim() }
}

internal fun hex(v: Int) = "0x%04X".format(v)

/** Un fallo que ya se explica en el idioma del usuario. Los del sistema no se enseñan tal cual. */
open class Told(message: String, cause: Throwable? = null) : java.io.IOException(message, cause)

fun Throwable.explain(otherwise: String = say.couldNotConnect): String =
    generateSequence(this) { it.cause }.firstOrNull { it is Told }?.message ?: otherwise
