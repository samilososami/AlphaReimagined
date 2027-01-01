package android.net

/** Una dirección: la de una foto de la fototeca (photos://…), un archivo o una web. */
class Uri private constructor(private val s: String) {
    val scheme get() = s.substringBefore(':', "").ifEmpty { null }
    val authority get() = s.substringAfter("://", "").substringBefore('/').ifEmpty { null }
    val path get() = s.substringAfter("://", s).let { if (scheme == "file") it else "/" + it.substringAfter('/', "") }.let(::undo)
    val lastPathSegment get() = s.trimEnd('/').substringAfterLast('/').let(::undo).ifEmpty { null }
    override fun toString() = s
    override fun equals(other: Any?) = other is Uri && other.s == s
    override fun hashCode() = s.hashCode()
    private fun undo(x: String): String { if ('%' !in x) return x; val b = x.encodeToByteArray(); val o = java.io.ByteArrayOutputStream(); var i = 0; while (i < b.size) { if (b[i] == '%'.code.toByte() && i + 2 < b.size) { val v = (b[i + 1].toInt().toChar().toString() + b[i + 2].toInt().toChar()).toIntOrNull(16); if (v != null) { o.write(v); i += 3; continue } }; o.write(b[i].toInt()); i++ }; return o.toString() }
    companion object { val EMPTY = Uri(""); fun parse(s: String) = Uri(s); fun fromFile(f: java.io.File) = Uri("file://" + encode(f.path, "/")); fun encode(s: String, keep: String = "") = buildString { for (c in s.encodeToByteArray()) { val k = c.toInt() and 255; if (k.toChar().let { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "-_.~$keep" }) append(k.toChar()) else append('%').append(k.toString(16).uppercase().padStart(2, '0')) } } }
}
