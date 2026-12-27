package app.alphareimagined

import android.content.ContentUris
import android.content.ContentValues
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import app.alphareimagined.core.Exif
import app.alphareimagined.core.Finds
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Meta
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Trace
import app.alphareimagined.core.kindOf
import app.alphareimagined.core.say
import app.alphareimagined.data.Saver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Una foto de la cámara que anda suelta por el móvil. */
class Stray(val uri: Uri, val shot: Shot, val folder: String, val meta: Meta?)

/** Lo encontrado: lo que hay que mover, por carpetas, y lo que se queda como está. [edited] son las versiones que ha guardado un editor, con su nombre y cuántas. */
class Haul(val strays: List<Stray>, val home: Int, val twins: Int, val edited: List<Pair<String, Int>> = emptyList()) { val folders = strays.groupingBy { it.folder }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value } }

sealed interface Gathering {
    data class Looking(val done: Int, val total: Int) : Gathering
    class Found(val haul: Haul) : Gathering
    data class Moving(val done: Int, val total: Int) : Gathering
    data class Done(val moved: Int, val failed: Int) : Gathering
    data class Failed(val why: String) : Gathering
}

/** Busca por todo el móvil las fotos hechas con la cámara y las lleva a la carpeta de la app, como si las hubiera descargado ella. */
class Gatherer(private val hub: Hub) {
    private val state = MutableStateFlow<Gathering?>(null)
    val flow: StateFlow<Gathering?> = state
    private var job: Job? = null
    private val cr get() = hub.app.contentResolver

    private class Row(val uri: Uri, val name: String, val size: Long, val path: String, val taken: Long, val video: Boolean)

    private fun rows(): List<Row> = buildList {
        for ((c, video) in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false, MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true)) runCatching {
            cr.query(c, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use {
                while (it.moveToNext()) add(Row(ContentUris.withAppendedId(c, it.getLong(0)), it.getString(1) ?: continue, it.getLong(2), it.getString(3).orEmpty().trim('/'), it.getLong(4), video))
            }
        }.onFailure { Trace.add("Gallery not readable: ${it.message}") }
    }

    fun look() {
        job?.cancel()
        val base = Saver.mediaPath(hub.prefs.now.folder)
        if (base == null) { state.value = Gathering.Failed(say.gatherFolder); return }
        if (Build.VERSION.SDK_INT < 30) { state.value = Gathering.Failed(say.gatherOld); return }
        state.value = Gathering.Looking(0, 0)
        job = hub.scope.launch(Dispatchers.IO) {
            val all = rows()
            val (home, away) = all.partition { it.path.equals(base, true) || it.path.startsWith("$base/", true) }
            // Lo que ya hay en casa, para no traer lo mismo dos veces.
            val have = home.mapTo(HashSet()) { Finds.clean(it.name).lowercase() + "|" + it.size }
            val maybe = away.filter { Finds.worthLooking(it.name, it.path, it.video) }
            val out = ArrayList<Stray>()
            var twins = 0
            val edited = HashMap<String, Int>()
            for ((i, r) in maybe.withIndex()) {
                ensureActive()
                if (i % 12 == 0) state.value = Gathering.Looking(i, maybe.size)
                val head = runCatching { cr.openInputStream(r.uri)?.use { s -> read(s, if (r.video) 4096 else 96 * 1024) } }.getOrNull() ?: continue
                val name = Finds.clean(r.name)
                val e = if (r.video) null else Exif.parse(head)
                if (if (r.video) !Finds.isClip(head, name) else !Finds.isCamera(e?.make, e?.model)) continue
                // Una foto revelada en otra app es otra foto, aunque diga que la hizo la cámara: es de quien la editó y ahí se queda.
                e?.editor?.let { edited.merge(Finds.editor(it), 1, Int::plus) }?.let { continue }
                if (!have.add(name.lowercase() + "|" + r.size)) { twins++; continue }
                out += Stray(r.uri, Shot(0, name, r.size, 0, 0, e?.taken ?: r.taken, if (r.video) Kind.VIDEO else kindOf(0, name)), r.path, e?.meta)
            }
            Trace.add("Gathering: ${out.size} camera files outside $base, ${home.size} inside, $twins repeated, ${edited.values.sum()} edited, ${maybe.size} of ${all.size} opened")
            state.value = Gathering.Found(Haul(out, home.size, twins, edited.entries.sortedByDescending { it.value }.map { it.key to it.value }))
        }
    }

    private fun read(s: java.io.InputStream, max: Int): ByteArray { val b = ByteArray(max); var n = 0; while (n < max) { val k = s.read(b, n, max - n); if (k < 0) break; n += k }; return b.copyOf(n) }

    /** Android pregunta antes de dejar mover fotos que no hizo la app. Como mucho, dos mil de cada vez. */
    fun permission(from: Int = 0): IntentSender? {
        val l = (state.value as? Gathering.Found)?.haul?.strays ?: return null
        if (Build.VERSION.SDK_INT < 30 || from >= l.size) return null
        return MediaStore.createWriteRequest(cr, l.subList(from, minOf(l.size, from + BATCH)).map { it.uri }).intentSender
    }

    fun move() {
        val haul = (state.value as? Gathering.Found)?.haul ?: return
        val s = hub.prefs.now
        val base = Saver.mediaPath(s.folder) ?: return
        state.value = Gathering.Moving(0, haul.strays.size)
        job = hub.scope.launch(Dispatchers.IO) {
            val moved = ArrayList<Triple<Shot, String, Meta?>>()
            for ((i, k) in haul.strays.withIndex()) {
                val sub = hub.saver.sub(k.shot.day, s, hub.shelves.value.of(k.shot))
                val ok = runCatching { cr.update(k.uri, ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, if (sub == null) "$base/" else "$base/$sub/"); if (k.shot.name != name(k.uri)) put(MediaStore.MediaColumns.DISPLAY_NAME, k.shot.name) }, null, null) > 0 }
                    .getOrElse { Trace.add("${k.shot.name}: not moved, ${it.javaClass.simpleName} ${it.message}"); false }
                if (ok) moved += Triple(k.shot, k.uri.toString(), k.meta)
                if (i % 8 == 0) state.value = Gathering.Moving(i, haul.strays.size)
            }
            hub.adopt(moved)
            Trace.add("Gathering: ${moved.size} moved, ${haul.strays.size - moved.size} not")
            state.value = Gathering.Done(moved.size, haul.strays.size - moved.size)
        }
    }

    private fun name(u: Uri) = cr.query(u, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }

    fun close() { if (state.value !is Gathering.Moving) { job?.cancel(); state.value = null } }

    companion object { const val BATCH = 2000 }
}
