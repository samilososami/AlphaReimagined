package app.alphareimagined.data

import app.alphareimagined.core.Kind
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Trace
import app.alphareimagined.core.Zip
import app.alphareimagined.core.shotOf
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Una foto apartada. [shot] es la original; [size], lo que ocupa ahora. */
class Aside(val name: String, val shot: Shot, val size: Long) {
    val file get() = name.substringAfterLast('/')
    val reduced get() = shot.size > 0 && size != shot.size
}

/**
 * Las fotos apartadas: un único .zip dentro de la app al que se van añadiendo. Cada una lleva anotada su identidad, así que
 * el archivo se basta solo: no hay nada que apuntar en otro sitio ni que se pueda descuadrar.
 */
class Attic(private val dir: File) {
    val file = File(dir, "aside.zip")
    private var zip: Zip? = null
    private val state = MutableStateFlow<List<Aside>>(emptyList())
    val items: StateFlow<List<Aside>> = state
    val length: Long get() = file.length()
    val room: Long get() = dir.apply { mkdirs() }.usableSpace

    /** Lee lo que hay. Se puede llamar las veces que haga falta. */
    @Synchronized fun load() { if (zip == null && file.exists()) try { open() } catch (e: IOException) { Trace.add("Set aside photos not readable: ${e.message}") } }

    private fun open(): Zip = zip ?: Zip.open(file).also { zip = it; tell() }

    private fun tell() { state.value = zip?.entries.orEmpty().mapNotNull { e -> shotOf(e.note)?.let { Aside(e.name, it.copy(name = e.name.substringAfterLast('/')), e.size) } } }

    private fun entry(name: String) = open()[name] ?: throw IOException("no está: $name")

    /** Añade una foto. No cuenta como guardada hasta [seal]. Devuelve cómo ha quedado dentro. */
    @Synchronized fun add(shot: Shot, key: String, size: Long, input: InputStream): String {
        val z = open()
        // Si la app se cerró entre guardar y borrar, ya está dentro. Una versión peor que esta no vale.
        z.entries.filter { it.note == key && it.size >= size }.maxByOrNull { it.size }?.let { if (z.sound(it)) return it.name }
        var name = "${shot.day}/${shot.name}"; var n = 2
        while (z[name] != null) name = "${shot.day}/${shot.name.substringBeforeLast('.')} (${n++}).${shot.name.substringAfterLast('.')}"
        // A un JPG no le queda nada que quitar; a un RAW de Sony, un poco.
        z.add(name, shot.takenAt, shot.kind == Kind.RAW, input, key)
        return name
    }

    @Synchronized fun seal() { zip?.seal(); tell() }
    @Synchronized fun undo() { zip?.undo(); tell() }

    /** Comprueba, leyéndola del disco, que está igual que cuando entró. */
    fun sound(name: String) = runCatching { open().sound(entry(name)) }.getOrDefault(false)
    fun read(name: String): InputStream = open().open(entry(name))

    @Synchronized fun remove(names: Collection<String>) { if (names.isNotEmpty()) { open().remove(names); settle() } }

    /** Recupera el sitio de lo que ya no está. Rehacer uno pequeño es un momento; uno grande, solo cuando lo que sobra pesa de verdad. Y si caben los dos. */
    @Synchronized fun settle() {
        val z = zip ?: return
        if (z.entries.isEmpty()) { z.close(); zip = null; file.delete() }
        else if (z.waste > (if (z.used < 200L shl 20) 64L shl 10 else maxOf(32L shl 20, z.used / 3)) && room > z.used + (64L shl 20)) try { zip = z.tidy() } catch (e: IOException) { Trace.add("Set aside photos not compacted: ${e.message}"); runCatching { z.close() }; zip = null; open() }
        tell()
    }

    fun export(out: OutputStream) = file.inputStream().use { it.copyTo(out, 1 shl 17) }
}
