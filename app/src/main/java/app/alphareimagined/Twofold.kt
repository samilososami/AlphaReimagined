package app.alphareimagined

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.os.Process
import android.provider.OpenableColumns
import app.alphareimagined.core.Blend
import app.alphareimagined.core.Glance
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Mix
import app.alphareimagined.core.Negative
import app.alphareimagined.core.Place
import app.alphareimagined.core.SCENES
import app.alphareimagined.core.SUBJECTS
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Subject
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.kindOf
import app.alphareimagined.core.propose
import app.alphareimagined.core.say
import app.alphareimagined.core.shotOf
import app.alphareimagined.core.usual
import app.alphareimagined.data.Darkroom
import app.alphareimagined.data.Eye
import app.alphareimagined.data.Scissors
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Una de las dos fotos, en pequeño para trabajar con ella, y lo que se sabe de su luz y de su sujeto. */
class Sheet(val uri: Uri, val name: String, val small: Bitmap, val negative: Negative, val subject: Subject? = null) {
    val ratio get() = small.width / small.height.toFloat()
    /** Más pequeña todavía, para las muestras. */
    val tiny: Bitmap by lazy { small.within(TINY) }
    companion object { const val TINY = 232 }
}

internal fun Bitmap.within(side: Int): Bitmap { val k = side / maxOf(width, height).toFloat(); return if (k >= 1) this else Bitmap.createScaledBitmap(this, (width * k).roundToInt().coerceAtLeast(1), (height * k).roundToInt().coerceAtLeast(1), true) }

/** Lo que hay en la mesa: las dos fotos, el estilo y dónde está puesta la segunda. */
data class Table(val a: Sheet? = null, val b: Sheet? = null, val mix: Mix = Mix(Blend.CLASSIC), val place: Place = Place())

/** Una propuesta, con la mesa ya puesta y una muestra. */
class Idea(val table: Table, val image: Bitmap)
/** [done], si ya no se busca más. [step], por qué foto va cuando las está mirando. */
class Ideas(val list: List<Idea>, val done: Boolean, val step: Pair<Int, Int>? = null)

sealed interface Bath {
    data object Empty : Bath
    data object Opening : Bath
    data object Ready : Bath
    data class Saving(val part: Float) : Bath
    class Saved(val uri: Uri, val name: String, val size: Long, val image: Bitmap) : Bath
    data class Failed(val why: String) : Bath
}

/** La doble exposición: dos fotos del móvil en una. No hace falta ninguna cámara y nada sale del teléfono. */
class Twofold(private val hub: Hub) {
    private val _state = MutableStateFlow<Bath>(Bath.Empty)
    val state: StateFlow<Bath> = _state
    private val _table = MutableStateFlow(Table())
    val table: StateFlow<Table> = _table
    private val _ideas = MutableStateFlow<Ideas?>(null)
    val ideas: StateFlow<Ideas?> = _ideas
    private val _wrong = MutableStateFlow<String?>(null)
    /** Por qué no se ha guardado o no se ha abierto la segunda. */
    val wrong: StateFlow<String?> = _wrong
    val busy get() = _state.value is Bath.Saving

    private var job: Job? = null
    private var hunt: Job? = null
    private var turn = 0f
    private var scissors: Scissors? = null
    private var blunt = false
    @Synchronized private fun tool(): Scissors? { if (scissors == null && !blunt) { scissors = Scissors.open(hub.app); blunt = scissors == null }; return scissors }

    /** Una o dos fotos. Con dos, se empieza por lo que mejor les va. */
    fun open(l: List<Uri>) {
        if (l.isEmpty()) return
        close(); _state.value = Bath.Opening
        job = hub.scope.launch(Dispatchers.IO) {
            try {
                val s = coroutineScope { l.take(2).map { u -> async { sheet(u) } }.map { it.await() } }
                ensureActive(); lay(s[0], s.getOrNull(1)); _state.value = Bath.Ready
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                Trace.add("Photo not opened: ${e.javaClass.simpleName} ${e.message}"); ensureActive(); _state.value = Bath.Failed((e as? Exception)?.explain(say.photoUnreadable) ?: say.photoUnreadable)
            }
        }
    }

    /** Cambia una de las dos, o pone la que faltaba. */
    fun put(first: Boolean, u: Uri) {
        job?.cancel()
        job = hub.scope.launch(Dispatchers.IO) {
            try {
                val s = sheet(u); ensureActive(); val t = _table.value
                if (first && t.b == null) lay(s, null) else if (first) lay(s, t.b) else lay(t.a ?: s, s)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { Trace.add("Photo not opened: ${e.javaClass.simpleName} ${e.message}"); _wrong.value = say.photoUnreadable }
        }
    }

    private suspend fun lay(a: Sheet, b: Sheet?) {
        hunt?.cancel(); turn = 0f
        if (b == null) { _ideas.value = null; _table.value = Table(a, null, Mix(if (a.negative.cut) Blend.ECHO else Blend.MIRROR)); return }
        val l = ideas(a, b, 4)
        _table.value = l.first().table; _ideas.value = Ideas(l, true)
    }

    private suspend fun ideas(a: Sheet, b: Sheet, n: Int): List<Idea> = propose(a.negative, b.negative, a.ratio, b.ratio, a.subject, b.subject).take(n).map { p ->
        val t = if (p.swap) Table(b, a, p.mix, p.place) else Table(a, b, p.mix, p.place); Idea(t, sample(t))
    }

    /** La mesa revelada en pequeño. */
    suspend fun sample(t: Table): Bitmap = Darkroom.develop(t.a!!.tiny, t.b?.tiny, t.a.negative, t.mix, t.place)
    /** Y al tamaño de la pantalla. [rough], a la mitad: mientras se mueve algo importa más que vaya suelta. */
    suspend fun preview(t: Table, rough: Boolean): Bitmap = (if (rough) half(t.a!!) else t.a!!.small).let { Darkroom.develop(it, t.b?.small, t.a.negative, t.mix, t.place) }
    private var halved: Pair<Sheet, Bitmap>? = null
    private fun half(s: Sheet): Bitmap = halved?.takeIf { it.first === s }?.second ?: s.small.within(maxOf(s.small.width, s.small.height) / 2).also { halved = s to it }

    // Lo que se toca

    fun wear(b: Blend) = _table.update { t ->
        if (t.mix.blend == b) t else {
            turn = 0f
            // La silueta se llena; en los demás, la segunda cubre la foto entera.
            val at = if (b == Blend.SILHOUETTE && t.a != null && t.b != null) t.a.negative.fill(t.b.ratio) else if (t.mix.blend == Blend.SILHOUETTE) Place(flip = t.place.flip) else t.place
            t.copy(mix = Mix(b), place = at)
        }
    }
    fun wear(i: Idea) { turn = 0f; _table.value = i.table }
    fun weight(v: Float) = _table.update { it.copy(mix = it.mix.copy(weight = v)) }
    fun kind() = _table.update { it.copy(mix = it.mix.copy(kind = (it.mix.kind + 1) % it.mix.blend.kinds)) }
    fun flip() = _table.update { it.copy(place = it.place.copy(flip = !it.place.flip)) }
    fun swap() { turn = 0f; _table.update { t -> if (t.a == null || t.b == null) t else t.copy(a = t.b, b = t.a, place = if (t.mix.blend == Blend.SILHOUETTE) t.b.negative.fill(t.a.ratio) else Place()) } }
    /** Mueve la segunda con los dedos. Cerca de lo recto, se queda recta. */
    fun move(dx: Float, dy: Float, zoom: Float, spin: Float) {
        turn += spin
        _table.update { t -> val p = t.place; val near = (turn / 90).roundToInt() * 90f; t.copy(place = p.copy(x = (p.x + dx).coerceIn(-.5f, 1.5f), y = (p.y + dy).coerceIn(-.5f, 1.5f), zoom = (p.zoom * zoom).coerceIn(.15f, 6f), turn = if (abs(turn - near) < 4) near else turn)) }
    }
    fun wrongSeen() { _wrong.value = null }

    // Buscar pareja

    /** Con una sola foto: busca entre las del móvil las que mejor le van y enseña el resultado de cada una. */
    fun seek() {
        val a = _table.value.a ?: return
        if (hunt?.isActive == true) return
        _ideas.value = Ideas(emptyList(), false)
        hunt = hub.scope.launch(Dispatchers.IO) {
            val found = ArrayList<Idea>()
            try {
                val near = partners(a) { i, n -> _ideas.value = Ideas(found.toList(), false, i to n) }
                for ((u, s) in near) {
                    ensureActive()
                    val b = runCatching { sheet(Uri.parse(u), s) }.getOrElse { if (it is CancellationException) throw it; null } ?: continue
                    // De cada pareja, lo mejor; y que no salgan todas del mismo estilo.
                    val l = ideas(a, b, 3); found += l.firstOrNull { i -> found.count { it.table.mix.blend == i.table.mix.blend } < 2 } ?: l.first()
                    _ideas.value = Ideas(found.toList(), false)
                }
                Trace.add("Double exposure: ${found.size} pairings, ${found.joinToString { it.table.mix.blend.name.lowercase() }}")
                _ideas.value = Ideas(found.toList(), true)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { Trace.add("No pairings: ${e.javaClass.simpleName} ${e.message}"); _ideas.value = Ideas(found.toList(), true) }
        }
    }

    /** De qué va cada foto ya se sabe de reconocerlas y de ordenarlas. Si se conocen pocas, se miran las últimas. */
    private suspend fun partners(a: Sheet, step: (Int, Int) -> Unit): List<Pair<String, Subject?>> {
        val known = HashMap<String, Glance>(); val names = HashMap<String, String>()
        val saved = hub.ledger.saved().filter { r -> !r.uri.startsWith(ASIDE) && shotOf(r.key)?.kind == Kind.JPEG }
        for (r in saved) hub.curator.glances.value[r.key]?.let { known[r.uri] = it }
        for ((u, m) in hub.ledger.memos(Eye.VERSION)) if (u !in known && !m.edited) m.print?.let { known[u] = hub.curator.named(it) }
        if (known.size < ENOUGH && hub.curator.able) {
            val blind = saved.filter { it.uri !in known }.sortedByDescending { shotOf(it.key)?.takenAt ?: 0 }.take(LOOK)
            if (blind.isNotEmpty()) { step(0, blind.size); hub.curator.stop(); try { look(blind.map { it.uri to it.key }, step) { u, g -> known[u] = g } } finally { hub.source?.let(hub.curator::start) } }
        }
        val alive = hub.saver.existing(known.keys); val pool = known.filter { it.key in alive && it.key != a.uri.toString() }
        val own = pool.values.toList()
        // Primero lo contrario de lo que ya hay: a un sujeto, un sitio; a un sitio, un sujeto.
        val order = if (a.negative.cut) SCENES + SUBJECTS else SUBJECTS + SCENES
        val by = pool.entries.groupBy { it.value.subject }
        val out = ArrayList<Pair<String, Subject?>>()
        for (round in 0..1) for (s in order) {
            // La más propia de su tema es la que más se parece a las otras del mismo tema.
            val l = by[s].orEmpty().filter { e -> out.none { it.first == e.key } }; if (l.isEmpty()) continue
            val best = l.maxBy { e -> l.sumOf { it.value.like(e.value).toDouble() } }
            if (out.none { pool.getValue(it.first).like(best.value) > .9f }) out += best.key to s
            if (out.size >= MOST) return out
        }
        if (out.isEmpty()) Trace.add("No photos to pair with: ${own.size} known, ${saved.size} on the phone")
        return out
    }

    private suspend fun look(l: List<Pair<String, String>>, step: (Int, Int) -> Unit, seen: (String, Glance) -> Unit) =
        Executors.newSingleThreadExecutor { r -> Thread({ Process.setThreadPriority(3); r.run() }, "eye") }.asCoroutineDispatcher().use { lane ->
            withContext(lane) {
                Eye.open(hub.app)?.use { eye ->
                    val fresh = HashMap<String, Glance>()
                    for ((i, p) in l.withIndex()) {
                        currentCoroutineContext().ensureActive(); step(i, l.size)
                        val b = runCatching { hub.images.pictureOf(Kind.JPEG, 420) { hub.saver.read(p.first) } }.getOrNull() ?: continue
                        val g = Glance(eye.look(b)); fresh[p.second] = g; seen(p.first, hub.curator.named(g))
                    }
                    hub.ledger.putGlances(fresh, Eye.VERSION)
                }
            }
        }

    // Abrir y guardar

    private suspend fun sheet(u: Uri, s: Subject? = null): Sheet = withContext(Dispatchers.IO) {
        val b = decode(u, SIDE, false) ?: throw Told(say.photoUnreadable)
        val g = b.within(MAP); val x = IntArray(g.width * g.height); g.getPixels(x, 0, g.width, 0, 0, g.width, g.height)
        val cut = runCatching { tool()?.cut(g, g.width, g.height) }.onFailure { Trace.add("Subject not cut out: ${it.message}") }.getOrNull()
        Sheet(u, nameOf(u), b, Negative(x, g.width, g.height, cut), s)
    }

    private fun nameOf(u: Uri): String {
        val cr = hub.app.contentResolver
        val n = runCatching { cr.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: u.lastPathSegment ?: "Alpha"
        // El selector de Android le cambia el nombre por un número: se pregunta por el suyo.
        if (Regex("\\d+\\.\\w+").matches(n)) runCatching {
            cr.query(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, n.substringBefore('.').toLong()), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.let { real -> return real } }
        }
        return n
    }

    /** Derecha, en sRGB y con el lado largo de [side] como mucho. De un RAW, su vista previa. */
    private fun decode(u: Uri, side: Int, mutable: Boolean): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(hub.app.contentResolver, u)) { d, info, _ ->
            val k = side / maxOf(info.size.width, info.size.height).toFloat()
            if (k < 1) d.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(1), (info.size.height * k).roundToInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = mutable; d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, mutable) }
    } catch (e: IOException) {
        hub.images.pictureOf(kindOf(0, nameOf(u)), side) { hub.saver.read(u.toString()) }?.let { b -> b.within(side).let { if (it.isMutable || !mutable) it else it.copy(Bitmap.Config.ARGB_8888, true) } }
    }

    /** Revela la foto entera, con toda la resolución de la primera, y la guarda. */
    fun save() {
        val t = _table.value; val a = t.a ?: return
        if (_state.value !is Bath.Ready) return
        _state.value = Bath.Saving(0f)
        job = hub.scope.launch(Dispatchers.IO) {
            val tmp = File.createTempFile("doble", ".jpg", hub.app.cacheDir)
            try {
                val start = System.nanoTime()
                val big = decode(a.uri, room(), true) ?: throw Told(say.photoUnreadable); val w = big.width; val h = big.height
                // De la segunda, solo la resolución que se va a ver.
                val b = if (t.mix.blend.solo || t.b == null) null else decode(t.b.uri, (maxOf(w.toFloat(), h * t.b.ratio).let { maxOf(it, it / t.b.ratio) } * t.place.zoom).roundToInt().coerceIn(256, room()), false)
                val done = Darkroom.develop(big, b, a.negative, t.mix, t.place, if (t.mix.blend == Blend.MIRROR) Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) else big) { x -> _state.value = Bath.Saving(x * .8f) }
                tmp.outputStream().buffered().use { if (!done.compress(Bitmap.CompressFormat.JPEG, 96, it)) throw IOException("not encoded") }
                runCatching { sign(a.uri, tmp) }.onFailure { Trace.add("Camera data not kept: ${it.message}") }
                val name = a.name.substringBeforeLast('.').take(60) + " " + say.blend(t.mix.blend); val image = done.within(SIDE)
                val uri = write(name, tmp, w, h); val size = tmp.length()
                Trace.add("Double exposure: ${t.mix.blend.name.lowercase()} ${w}x$h, ${size / 1_000_000} MB in ${(System.nanoTime() - start) / 1_000_000} ms")
                _state.value = Bath.Saved(uri, hub.saver.nameOf(uri) ?: "$name.jpg", size, image)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                Trace.add("Double exposure not saved: ${e.javaClass.simpleName} ${e.message}")
                _wrong.value = if (e is OutOfMemoryError) say.photoTooBig else (e as? Exception)?.explain(say.photoNotSaved) ?: say.photoNotSaved; _state.value = Bath.Ready
            } finally { tmp.delete() }
        }
    }

    /** El lado más largo con el que puede este móvil: hacen falta dos copias enteras en memoria. */
    private fun room(): Int {
        val m = ActivityManager.MemoryInfo().also { hub.app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return when { m.availMem > 1800L shl 20 -> 9600; m.availMem > 900L shl 20 -> 6000; else -> 4000 }
    }

    private fun write(name: String, f: File, w: Int, h: Int): Uri {
        var last: Exception? = null
        for (n in 1..5) {
            val p = hub.saver.open(Shot(0, name + (if (n > 1) " $n" else "") + ".jpg", f.length(), w, h, System.currentTimeMillis(), Kind.JPEG), hub.prefs.now.copy(folder = hub.prefs.now.prints, dayFolders = false))
            // La galería a veces aún apunta una foto con ese nombre que ya no está: con otro, entra.
            try { f.inputStream().use { it.copyTo(p.out, 1 shl 17) }; p.commit(); return p.uri } catch (e: android.database.sqlite.SQLiteConstraintException) { p.abort(); last = e } catch (e: Exception) { p.abort(); throw e }
        }
        throw last!!
    }

    /** Lleva la cámara, el objetivo y los ajustes de la primera, y la fecha de hoy. */
    private fun sign(from: Uri, to: File) {
        val was = hub.saver.read(from.toString()).use { ExifInterface(it) }; val now = ExifInterface(to.path)
        for (k in KEEP) was.getAttribute(k)?.let { now.setAttribute(k, it) }
        val date = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
        for (k in listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED)) now.setAttribute(k, date)
        now.setAttribute(ExifInterface.TAG_SOFTWARE, "Alpha Reimagined"); now.setAttribute(ExifInterface.TAG_ORIENTATION, "1"); now.saveAttributes()
    }

    /** Después de guardar se puede seguir donde se estaba. */
    fun again() { if (_state.value is Bath.Saved) _state.value = Bath.Ready }

    fun close() {
        job?.cancel(); hunt?.cancel(); turn = 0f; halved = null
        _state.value = Bath.Empty; _table.value = Table(); _ideas.value = null; _wrong.value = null
    }

    private companion object {
        /** El lado largo con el que se trabaja en pantalla. */
        const val SIDE = 1080
        /** Y el de los mapas de luz y del recorte. */
        const val MAP = 640
        /** Cuántas fotos reconocidas bastan para elegir, cuántas se miran si no, y cuántas parejas se proponen. */
        const val ENOUGH = 24
        const val LOOK = 40
        const val MOST = 6
        val KEEP = listOf(ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, "LensModel", "LensMake", ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME, "PhotographicSensitivity", ExifInterface.TAG_FOCAL_LENGTH, "FocalLengthIn35mmFilm")
    }
}
