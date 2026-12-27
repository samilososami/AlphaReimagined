package app.alphareimagined

import android.content.ContentUris
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.content.ContextCompat
import app.alphareimagined.core.Exif
import app.alphareimagined.core.Finds
import app.alphareimagined.core.Cell
import app.alphareimagined.core.Glance
import app.alphareimagined.core.Held
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Plan
import app.alphareimagined.core.Strip
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.Twins
import app.alphareimagined.core.explain
import app.alphareimagined.core.kindOf
import app.alphareimagined.core.strip
import app.alphareimagined.core.say
import app.alphareimagined.core.shotOf
import app.alphareimagined.core.sieve
import app.alphareimagined.core.twins
import app.alphareimagined.data.Eye
import app.alphareimagined.data.Images
import app.alphareimagined.data.Ledger
import app.alphareimagined.data.Saver
import app.alphareimagined.data.Squeeze
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

sealed interface Tidying {
    enum class Step { READ, MATCH, SEE, COMPARE }
    data class Looking(val step: Step, val done: Int, val total: Int) : Tidying
    /** [ratio] es lo que se queda de cada JPG al comprimirlo, medido con unos cuantos de los que hay. */
    class Found(val plan: Plan, val ratio: Float) : Tidying
    data class Working(val done: Int, val total: Int) : Tidying
    /** [left] son los que no se han podido quitar y siguen donde estaban. */
    data class Done(val dropped: Int, val aside: Int, val freed: Long, val left: Int, val error: String? = null) : Tidying
    data class Failed(val why: String) : Tidying
}

/** Lo que se ha decidido: qué copias sobran, qué fotos se apartan y cómo se guardan. */
class Chores(val twins: List<Twins>, val aside: List<Cell>, val small: Boolean, val raws: Boolean)

/**
 * Ordena las fotos del móvil: quita las repetidas y, de cada serie de casi iguales, deja la más nítida. Las demás van a un
 * .zip dentro de la app. Nada se quita de la galería hasta haberlo leído de vuelta desde el .zip.
 */
class Tidier(private val hub: Hub) {
    private val state = MutableStateFlow<Tidying?>(null)
    val flow: StateFlow<Tidying?> = state
    private var job: Job? = null
    private val cr get() = hub.app.contentResolver
    val working get() = state.value is Tidying.Working

    private class Row(val uri: String, val name: String, val size: Long, val path: String, val taken: Long, val stamp: Long, val starred: Boolean, val mine: Boolean, val video: Boolean)

    private fun rows(base: String): List<Row> = buildList {
        for ((c, video) in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false, MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true)) runCatching {
            cr.query(c, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.IS_FAVORITE, MediaStore.MediaColumns.OWNER_PACKAGE_NAME), null, null, null)?.use {
                while (it.moveToNext()) {
                    val path = it.getString(3).orEmpty().trim('/')
                    if (!path.equals(base, true) && !path.startsWith("$base/", true)) continue
                    val name = it.getString(1) ?: continue
                    // El proveedor puede enseñar lo mismo por los dos lados.
                    if ((kindOf(0, name) == Kind.VIDEO) != video) continue
                    add(Row(ContentUris.withAppendedId(c, it.getLong(0)).toString(), name, it.getLong(2), path.drop(base.length).trim('/'), it.getLong(4), it.getLong(5), it.getInt(6) == 1, it.getString(7) == hub.app.packageName, video))
                }
            }
        }.onFailure { Trace.add("Gallery not readable: ${it.message}") }
    }

    fun start() {
        if (job?.isActive == true) return
        val base = Saver.mediaPath(hub.prefs.now.folder)
        if (base == null) { state.value = Tidying.Failed(say.tidyFolder); return }
        if (Build.VERSION.SDK_INT < 30) { state.value = Tidying.Failed(say.tidyOld); return }
        state.value = Tidying.Looking(Tidying.Step.READ, 0, 0)
        job = hub.scope.launch(Dispatchers.IO) {
            // Un solo ojo a la vez: el de la tarjeta sigue después donde lo dejó.
            hub.curator.stop()
            try {
                look(base)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Trace.add("Tidying: ${e.javaClass.simpleName} ${e.message}")
                state.value = Tidying.Failed(e.explain(say.unknownError))
            } finally {
                withContext(NonCancellable) { hub.source?.let(hub.curator::start) }
            }
        }
    }

    private fun open(uri: String): InputStream = hub.saver.read(uri)

    private suspend fun look(base: String) = coroutineScope {
        val rows = rows(base)
        val ours = hub.ledger.saved().associateBy { it.uri }
        val memo = hub.ledger.memos(Eye.VERSION)
        val now = rows.mapTo(HashSet()) { it.uri }
        memo.keys.filter { it !in now }.let { gone -> if (gone.isNotEmpty()) { hub.ledger.dropMemos(gone); gone.forEach(memo::remove) } }
        val fresh = HashMap<String, Ledger.Memo>()
        fun learn(uri: String, m: Ledger.Memo) { memo[uri] = m; fresh[uri] = m; if (fresh.size >= 60) { hub.ledger.putMemos(fresh, Eye.VERSION); fresh.clear() } }
        fun flush() { hub.ledger.putMemos(fresh, Eye.VERSION); fresh.clear() }

        val held = ArrayList<Held>()
        for ((i, r) in rows.withIndex()) {
            ensureActive()
            if (i % 12 == 0) state.value = Tidying.Looking(Tidying.Step.READ, i, rows.size)
            if (r.size <= 0) continue
            val known = ours[r.uri]?.let { shotOf(it.key) }
            var m = memo[r.uri]?.takeIf { it.size == r.size && it.stamp == r.stamp }
            if (m == null) {
                val e = if (r.video) null else runCatching { Exif.parse(open(r.uri).use { read(it, HEAD) }) }.getOrNull()
                m = Ledger.Memo(r.size, r.stamp, e?.taken ?: known?.takenAt ?: r.taken, r.video || Finds.isCamera(e?.make, e?.model), e?.edited == true)
                learn(r.uri, m)
            }
            held += Held(r.uri, Shot(0, r.name, r.size, 0, 0, m.taken, if (r.video) Kind.VIDEO else kindOf(0, r.name)), r.path, ours[r.uri]?.key ?: Shot(0, Finds.clean(r.name), r.size, 0, 0, m.taken, Kind.OTHER).key, r.starred, m.edited || !m.camera, r.mine)
        }

        val twins = same(held).map(::twins)
        val gone = twins.flatMapTo(HashSet()) { t -> t.spare.map { it.uri } }
        val left = held.filter { it.uri !in gone }

        // Se mira una por toma: el RAW hereda lo visto en su JPG, y lo visto en la tarjeta vale aquí.
        val seen = hub.curator.glances.value
        val prints = HashMap<String, Glance>()
        for (h in left) (seen[h.key] ?: memo[h.uri]?.print)?.let { prints[h.uri] = it }
        val blind = left.filter { !it.edited && it.shot.kind != Kind.VIDEO }.groupBy { it.shot.stem }.values.filter { l -> l.none { it.uri in prints } }.map { l -> l.minBy { it.shot.kind } }
        if (blind.isNotEmpty() && hub.curator.able) see(blind) { h, g -> prints[h.uri] = g; memo[h.uri]?.let { learn(h.uri, it.with(print = g)) } }

        val runs = sieve(left, prints)
        val blurry = runs.flatten().filter { !it.spare && memo[it.id]?.crisp == null }
        for ((i, f) in blurry.withIndex()) {
            ensureActive()
            state.value = Tidying.Looking(Tidying.Step.COMPARE, i, blurry.size)
            hub.images.crispOf(f.cover.shot.kind) { open(f.id) }?.let { c -> memo[f.id]?.let { learn(f.id, it.with(crisp = c)) } }
        }
        flush()
        val strips = runs.mapNotNull { run -> strip(run.map { it.with(memo[it.id]?.crisp) }) }.sortedByDescending { it.at }
        Trace.add("Tidying: ${held.size} files in $base, ${twins.sumOf { it.spare.size }} repeated, ${strips.size} series")
        state.value = Tidying.Found(Plan(twins.sortedByDescending { t -> t.spare.sumOf { it.shot.size } }, strips, held.size), ratio(strips))
    }

    /**
     * Los que son el mismo archivo. Medir lo mismo no dice nada (los RAW de una cámara miden casi todos igual), así que primero
     * se comparan tres trozos sueltos y solo lo que coincide en los tres se lee entero.
     */
    private suspend fun same(held: List<Held>): List<List<Held>> = coroutineScope {
        val maybe = held.groupBy { it.shot.size }.values.filter { it.size > 1 }
        val total = maybe.sumOf { it.size }; var n = 0
        val close = maybe.flatMap { l -> l.groupBy { h -> ensureActive(); if (n++ % 12 == 0) state.value = Tidying.Looking(Tidying.Step.MATCH, n, total); hub.saver.gist(h.uri, h.shot.size) ?: h.uri }.values }.filter { it.size > 1 }
        val bytes = close.sumOf { l -> l.sumOf { it.shot.size } }; var read = 0L
        fun step(k: Int) { ensureActive(); val was = read / STEP; read += k; if (read / STEP != was) state.value = Tidying.Looking(Tidying.Step.MATCH, (read / MB).toInt(), (bytes / MB).toInt().coerceAtLeast(1)) }
        close.flatMap { l -> l.groupBy { digest(it.uri, ::step) ?: it.uri }.values }.filter { it.size > 1 }
    }

    private suspend fun see(l: List<Held>, seen: (Held, Glance) -> Unit) = coroutineScope {
        // Abrir el modelo tarda, y mientras tanto ya se dice en qué se está.
        state.value = Tidying.Looking(Tidying.Step.SEE, 0, l.size)
        Executors.newSingleThreadExecutor { r -> Thread({ Process.setThreadPriority(5); r.run() }, "eye") }.asCoroutineDispatcher().use { lane ->
            withContext(lane) {
                Eye.open(hub.app)?.use { eye ->
                    for ((i, h) in l.withIndex()) {
                        ensureActive()
                        state.value = Tidying.Looking(Tidying.Step.SEE, i, l.size)
                        val b = runCatching { hub.images.thumbOf(h.shot, open(h.uri).use { read(it, Images.HEAD) }) { open(h.uri) } }.getOrNull() ?: continue
                        seen(h, Glance(eye.look(b)))
                    }
                }
            }
        }
    }

    /** Lo que ocupa un JPG comprimido respecto al suyo, probado con tres de los que se apartarían. */
    private fun ratio(strips: List<Strip>): Float {
        val l = strips.flatMap { r -> r.frames.filter { it.id !in r.keep }.map { it.cover } }.filter { it.shot.kind == Kind.JPEG }
        val some = listOf(l.size / 6, l.size / 2, l.size * 5 / 6).distinct().mapNotNull(l::getOrNull)
        val sizes = some.mapNotNull { h -> runCatching { shrink(h)?.let { f -> f.length().also { f.delete() } to h.shot.size } }.getOrNull() }
        return if (sizes.isEmpty()) .25f else sizes.sumOf { it.first } / sizes.sumOf { it.second }.toFloat()
    }

    private fun read(s: InputStream, max: Int): ByteArray { val b = ByteArray(max); var n = 0; while (n < max) { val k = s.read(b, n, max - n); if (k < 0) break; n += k }; return if (n == max) b else b.copyOf(n) }

    private fun digest(uri: String, step: (Int) -> Unit): String? = try {
        val d = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 18)
        open(uri).use { i -> while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n); step(n) } }
        d.digest().joinToString("") { "%02x".format(it) }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /** El JPG comprimido, a la misma resolución y con sus datos. null si no se ha podido o no compensa. */
    private fun shrink(h: Held): File? {
        val whole = File.createTempFile("entera", ".jpg", hub.app.cacheDir); val small = File.createTempFile("apartada", ".jpg", hub.app.cacheDir)
        val ok = try { open(h.uri).use { i -> whole.outputStream().use { i.copyTo(it, 1 shl 17) } }; small.outputStream().buffered().use { Squeeze.jpeg(whole, it, QUALITY) } } catch (e: Throwable) { small.delete(); throw e } finally { whole.delete() }
        return if (ok) small else { small.delete(); null }
    }

    /** Lo que Android tiene que dejar tocar: lo que no puso ahí la app. Como mucho, dos mil de cada vez. */
    fun permission(c: Chores, from: Int = 0): IntentSender? {
        if (Build.VERSION.SDK_INT < 30) return null
        val l = (c.twins.flatMap { it.spare } + c.aside.flatMap { it.files }).filter { !it.mine }
        return if (from >= l.size) null else MediaStore.createWriteRequest(cr, l.subList(from, minOf(l.size, from + Gatherer.BATCH)).map { Uri.parse(it.uri) }).intentSender
    }

    private fun drop(uri: String): Boolean = runCatching { cr.delete(Uri.parse(uri), null, null) > 0 }.getOrElse { Trace.add("Not removed from the phone: ${it.javaClass.simpleName} ${it.message}"); false }

    fun go(c: Chores) {
        if (working) return
        val total = c.twins.sumOf { it.spare.size } + c.aside.sumOf { it.files.size }
        state.value = Tidying.Working(0, total)
        ContextCompat.startForegroundService(hub.app, Intent(hub.app, TidyService::class.java))
        job = hub.scope.launch(Dispatchers.IO) {
            var done = 0; var dropped = 0; var aside = 0; var left = 0; var freed = 0L; var error: String? = null
            val before = hub.attic.apply { load() }.length
            fun step(n: Int) { done += n; state.value = Tidying.Working(done, total) }
            for (t in c.twins) {
                // Sin la que se queda delante no se toca ninguna.
                val safe = runCatching { hub.saver.sizes(listOf(t.keep.uri))[t.keep.uri] }.getOrNull() == t.keep.shot.size
                for (h in t.spare) if (safe && drop(h.uri)) { dropped++; freed += h.shot.size; hub.ledger.moved(h.key, t.keep.uri) } else left++
                step(t.spare.size)
            }
            var i = 0
            while (i < c.aside.size && error == null) {
                val part = ArrayList<Cell>(); var size = 0L
                while (i < c.aside.size && (part.isEmpty() || part.size < 24 && size + c.aside[i].size < 240L shl 20)) { part += c.aside[i]; size += c.aside[i].size; i++ }
                try {
                    // Si algo falla en la tanda, se repite de una en una para que no arrastre a las demás.
                    val r = try { store(part, c) } catch (e: IOException) { if (full(e) || part.size == 1) throw e; part.map { f -> try { store(listOf(f), c) } catch (e: IOException) { if (full(e)) throw e; Trace.add("${f.cover.shot.name}: not set aside, ${e.message}"); Stored(0, 0, f.files.size) } }.reduce(Stored::plus) }
                    aside += r.gone; freed += r.freed; left += r.left
                } catch (e: IOException) {
                    Trace.add("Tidying stopped: ${e.javaClass.simpleName} ${e.message}")
                    error = if (full(e)) say.phoneFull else e.explain(say.unknownError); left += part.sumOf { it.files.size }
                }
                step(part.sumOf { it.files.size })
            }
            runCatching { hub.attic.settle() }
            hub.recount()
            Trace.add("Tidying: $dropped repeated removed, $aside set aside, $left left, zip of ${hub.attic.length / 1_000_000} MB")
            state.value = Tidying.Done(dropped, aside, (freed - (hub.attic.length - before)).coerceAtLeast(0), left, error)
        }
    }

    private class Stored(val gone: Int, val freed: Long, val left: Int) { operator fun plus(o: Stored) = Stored(gone + o.gone, freed + o.freed, left + o.left) }

    private fun full(e: Throwable) = e is NoRoom || generateSequence(e) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }
    private class NoRoom : Told(say.phoneFull)

    /** Guarda una tanda en el .zip, la comprueba y solo entonces la quita de la galería. */
    private suspend fun store(part: List<Cell>, c: Chores): Stored = coroutineScope {
        // De un RAW con JPG se puede prescindir, si así se ha pedido; de uno suelto, nunca.
        fun Cell.kept() = if (c.raws || files.none { it.shot.kind == Kind.JPEG }) files else files.filter { it.shot.kind != Kind.RAW }
        val two = Semaphore(2)
        val small = if (!c.small) emptyMap() else part.flatMap { it.kept() }.filter { it.shot.kind == Kind.JPEG }.map { h -> async { two.withPermit { h.uri to runCatching { shrink(h) }.getOrNull() } } }.awaitAll().toMap()
        val inside = HashMap<String, String>()
        try {
            if (hub.attic.room < part.sumOf { f -> f.kept().sumOf { small[it.uri]?.length() ?: it.shot.size } } + SPARE) throw NoRoom()
            for (h in part.flatMap { it.kept() }) inside[h.uri] = (small[h.uri]?.inputStream() ?: open(h.uri)).use { hub.attic.add(h.shot, h.key, small[h.uri]?.length() ?: h.shot.size, it) }
            hub.attic.seal()
        } catch (e: Exception) {
            hub.attic.undo(); throw e as? IOException ?: IOException(e)
        } finally {
            small.values.forEach { it?.delete() }
        }
        var gone = 0; var freed = 0L; var left = 0
        val useless = ArrayList<String>()
        for (f in part) {
            // Lo que se lee del .zip tiene que ser lo que entró, y verse entero.
            val ok = f.kept().all { h -> inside.getValue(h.uri).let { n -> hub.attic.sound(n) && runCatching { hub.images.sound(h.shot.kind) { hub.attic.read(n) } }.getOrDefault(false) } }
            if (!ok) { Trace.add("${f.cover.shot.name}: not set aside, its copy did not match"); left += f.files.size; useless += f.kept().map { inside.getValue(it.uri) }; continue }
            for (h in f.files) if (drop(h.uri)) { gone++; freed += h.shot.size } else { left++; inside[h.uri]?.let(useless::add) }
        }
        // Lo que sigue en la galería no hace falta dos veces.
        hub.attic.remove(useless)
        Stored(gone, freed, left)
    }

    /** Devuelve fotos a la galería, a la carpeta que les toca, y las saca del .zip. */
    suspend fun restore(names: Collection<String>): Int = withContext(Dispatchers.IO) {
        val done = ArrayList<String>()
        for (a in hub.attic.items.value.filter { it.name in names }) try {
            val p = hub.saver.open(a.shot, hub.prefs.now, hub.shelves.value.of(a.shot))
            try { hub.attic.read(a.name).use { it.copyTo(p.out, 1 shl 17) }; p.commit() } catch (e: Exception) { p.abort(); throw e }
            hub.ledger.remember(a.shot, p.uri.toString())
            done += a.name
        } catch (e: IOException) { Trace.add("${a.file}: not restored, ${e.javaClass.simpleName} ${e.message}"); if (full(e)) break }
        hub.attic.remove(done)
        hub.recount()
        done.size
    }

    suspend fun forget(names: Collection<String>) = withContext(Dispatchers.IO) { hub.attic.remove(names); hub.recount() }

    /** Al salir de la pantalla. Lo que está en marcha sigue. */
    fun close() { if (!working) { job?.cancel(); state.value = null } }

    companion object {
        /** Con esta calidad una foto ocupa la quinta parte y a simple vista sigue siendo la misma. */
        const val QUALITY = 50
        private const val HEAD = 96 * 1024
        private const val MB = 1L shl 20
        private const val STEP = 8 * MB
        /** Sitio que se deja siempre libre en el móvil. */
        private const val SPARE = 200L shl 20
    }
}
