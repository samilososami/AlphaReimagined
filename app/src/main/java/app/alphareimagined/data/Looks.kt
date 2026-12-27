package app.alphareimagined.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import app.alphareimagined.core.Cube
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Told
import app.alphareimagined.core.Tone
import app.alphareimagined.core.Trace
import app.alphareimagined.core.View
import app.alphareimagined.core.explain
import app.alphareimagined.core.say
import app.alphareimagined.link.Exit
import app.alphareimagined.link.Internet
import app.alphareimagined.link.save
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Quién ha hecho un LUT y con qué licencia lo comparte. */
class Maker(val name: String, val licence: String, val page: String)

/** Un LUT de la lista. [mini] es una versión diminuta, para enseñarlo sin tenerlo; [fits], las escenas para las que va bien. */
class Look(val id: String, val name: String, val pack: String, val mini: Cube, val fits: List<String> = emptyList(), val maker: Maker? = null)

class Pack(val id: String, val size: Long, val sha: String, val looks: List<Look>)

/** Un paquete en camino: lo que lleva, o por qué no ha llegado. */
class Fetching(val done: Long, val why: String? = null)

/**
 * La estantería de LUTs: los que vienen con la app, los paquetes que se descargan y los que trae cada uno. Los paquetes son .zip
 * corrientes con archivos .cube dentro, y así se quedan en el móvil.
 */
class Looks(private val app: Context, private val scope: CoroutineScope, private val exit: (suspend () -> Exit)? = null, private val home: String = HOME) {
    private val dir = File(app.filesDir, "luts")
    private val zips = File(dir, "packs")
    private val own = File(dir, "mine")

    val packs: List<Pack> by lazy { app.assets.open("luts/index.tsv").bufferedReader().use { read(it.readLines(), app.assets.open("luts/minis.bin").use { i -> i.readBytes() }) } }

    /** Los de siempre: salen de las cuentas de la app y no ocupan nada. */
    val base: List<Look> by lazy {
        listOf(Triple("natural", Tone.NATURAL, "day people"), Triple("soft", View(1.12f, .135f, .92f), "soft portrait overcast"), Triple("deep", View(1.5f, .115f, 1.16f), "vivid landscape city"))
            .map { (id, v, fits) -> Look("$BASE/$id", id, BASE, developed(17, v), fits.split(' ')) }
    }

    private fun developed(side: Int, v: View) = Cube.of(side, Gamma.SLOG3_CINE) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b; Tone.develop(Gamma.SLOG3_CINE, o); v.apply(o) }

    private val _here = MutableStateFlow<Set<String>>(emptySet())
    /** Los paquetes descargados. */
    val here: StateFlow<Set<String>> = _here
    private val _coming = MutableStateFlow<Map<String, Fetching>>(emptyMap())
    val coming: StateFlow<Map<String, Fetching>> = _coming
    private val _mine = MutableStateFlow<List<Look>>(emptyList())
    /** Los importados. */
    val mine: StateFlow<List<Look>> = _mine

    fun load() {
        // Los de una versión anterior de la app no valen: se vuelven a bajar si se quieren.
        for (p in packs) zip(p).let { if (it.exists() && it.length() != p.size) it.delete() }
        _here.value = packs.filter { zip(it).length() == it.size }.mapTo(LinkedHashSet()) { it.id }
        zips.listFiles()?.forEach { f -> if (packs.none { f.name.startsWith(it.id + ".zip") }) f.delete() }
        _mine.value = own.listFiles().orEmpty().filter { it.extension == "lut" }.sortedBy { it.nameWithoutExtension.lowercase() }.mapNotNull { f -> runCatching { mine(f, unpack(f)) }.onFailure { Trace.add("LUT ${f.name} not readable: ${it.message}") }.getOrNull() }
    }

    private fun zip(p: Pack) = File(zips, p.id + ".zip")
    fun pack(id: String) = packs.firstOrNull { it.id == id }
    /** Si se puede usar ya. */
    fun ready(l: Look) = l.pack == BASE || l.pack == MINE || l.pack in _here.value

    /** El LUT entero. null si su paquete no está. */
    fun cube(l: Look): Cube? = when (l.pack) {
        BASE -> if (l.id == "$BASE/natural") null else developed(33, if (l.id.endsWith("soft")) View(1.12f, .135f, .92f) else View(1.5f, .115f, 1.16f))
        MINE -> unpack(File(own, l.id.substringAfter('/')))
        else -> ZipFile(zip(pack(l.pack)!!)).use { z -> z.getInputStream(z.getEntry(l.id.substringAfter('/') + ".cube") ?: throw IOException("${l.id} is not in its pack")).use { Cube.read(it, l.name, l.mini.takes) } }
    }

    // Descargar y borrar

    private val jobs = ConcurrentHashMap<String, Job>()
    private val lines = HashMap<String, HttpURLConnection?>()

    fun get(l: Collection<Pack>) {
        val want = l.filter { p -> p.id !in _here.value && _coming.value[p.id].let { it == null || it.why != null } }
        if (want.isEmpty()) return
        _coming.update { m -> m + want.associate { it.id to Fetching(0) } }
        scope.launch(Dispatchers.IO) {
            var way: Exit? = null
            try {
                for (p in want) {
                    if (_coming.value[p.id] == null) continue
                    val one = scope.launch(Dispatchers.IO) {
                        try {
                            val e = way ?: (exit?.invoke() ?: Internet(app).open()).also { way = it }
                            e.save("$home${p.id}.zip", zip(p), p.size, p.sha, { synchronized(lines) { lines[p.id] = it } }) { n -> _coming.update { m -> if (p.id in m) m + (p.id to Fetching(n)) else m } }
                            _here.update { it + p.id }; _coming.update { it - p.id }
                            Trace.add("LUTs: ${p.id} downloaded, ${p.size} bytes")
                        } catch (e: CancellationException) { throw e } catch (e: Exception) {
                            Trace.add("LUTs: ${p.id} not downloaded, ${e.javaClass.simpleName} ${e.message}")
                            if (isActive) _coming.update { it + (p.id to Fetching(0, e.explain(say.updateAway))) }
                        }
                    }
                    jobs[p.id] = one; one.join()
                }
            } finally { way?.close?.invoke() }
        }
    }

    fun stop(id: String) {
        _coming.update { it - id }
        // Solo se para este: los que esperan detrás siguen.
        val line = synchronized(lines) { lines[id] }
        if (line != null) { jobs[id]?.cancel(); scope.launch(Dispatchers.IO) { runCatching { line.disconnect() } } }
    }

    fun drop(ids: Collection<String>) {
        for (id in ids) { stop(id); pack(id)?.let { zip(it).delete(); File(zip(it).path + ".part").delete() } }
        _here.update { it - ids.toSet() }
    }

    fun size(pack: String): Long = if (pack == MINE) own.listFiles()?.sumOf { it.length() } ?: 0 else pack(pack)?.let { zip(it).length() + File(zip(it).path + ".part").length() } ?: 0
    val size get() = packs.sumOf { size(it.id) } + size(MINE)

    // Los de cada uno

    private fun mine(f: File, c: Cube) = Look("$MINE/${f.name}", f.nameWithoutExtension, MINE, if (c.side <= 17) c else { val v = c; Cube.of(17, c.takes) { r, g, b, o -> v.at(r, g, b, o) } })

    /** Guarda en la app los LUTs elegidos. Devuelve cuántos ha podido leer. */
    suspend fun add(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        own.mkdirs()
        val fresh = uris.mapNotNull { u ->
            try {
                val name = app.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: u.lastPathSegment ?: "LUT"
                val c = app.contentResolver.openInputStream(u)!!.use { i -> parse(name, i.readBytes()) }
                val clean = name.substringBeforeLast('.').replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), " ").replace(Regex("\\s+"), " ").trim().take(60).ifEmpty { "LUT" }
                File(own, "$clean.lut").also { pack(it, c) }
            } catch (e: Exception) { Trace.add("LUT not imported: ${e.javaClass.simpleName} ${e.message}"); null } catch (_: OutOfMemoryError) { null }
        }
        load(); fresh.size
    }

    private fun parse(name: String, b: ByteArray): Cube {
        if (b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()) {
            // Sin gestión de color ni escalado: cada punto es un número.
            val p = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inScaled = false; inPremultiplied = false }) ?: throw Told(say.lutUnreadable)
            if (p.width != p.height || p.width > 1728) throw Told(say.lutUnreadable)
            val x = IntArray(p.width * p.height); p.getPixels(x, 0, p.width, 0, 0, p.width, p.height); p.recycle()
            return Cube.hald(x, Gamma.PLAIN).let { it.fed(Cube.diet(name, it)) }
        }
        return Cube.read(b.inputStream(), name)
    }

    /** Cambia la señal para la que está hecho, cuando la app no ha acertado. */
    fun feed(l: Look, g: Gamma) { val f = File(own, l.id.substringAfter('/')); runCatching { pack(f, unpack(f).fed(g)) }; load() }

    fun remove(l: Look) { File(own, l.id.substringAfter('/')).delete(); _mine.update { m -> m.filter { it.id != l.id } } }
    fun removeMine() { own.listFiles()?.forEach { it.delete() }; _mine.value = emptyList() }

    companion object {
        const val BASE = "base"
        const val MINE = "mine"
        private const val HOME = "https://raw.githubusercontent.com/samilososami/AlphaReimagined/main/luts/v1/"
        private const val MINI = 17

        internal fun read(lines: List<String>, minis: ByteArray): List<Pack> {
            val rows = lines.filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
            val makers = rows.filter { it.size == 4 }.associate { it[0] to Maker(it[1], it[2], it[3]) }
            val each = MINI * MINI * MINI * 3
            val looks = rows.filter { it.size == 6 }.mapIndexed { i, r -> Look("${r[0]}/${r[1]}", r[2], r[0], Cube.small(minis, i * each, MINI, if (r[3] == "film") Gamma.SLOG3_CINE else Gamma.PLAIN), r[5].split(' '), makers[r[4]]) }.groupBy { it.pack }
            return rows.filter { it.size == 3 }.map { Pack(it[0], it[1].toLong(), it[2], looks[it[0]].orEmpty()) }
        }

        internal fun pack(f: File, c: Cube) {
            val head = "LUT ${c.takes.name} ${c.side}\n".toByteArray(); val b = ByteBuffer.allocate(head.size + c.data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            b.put(head); b.asShortBuffer().put(c.data)
            val t = File(f.path + ".tmp"); t.writeBytes(b.array()); f.delete(); if (!t.renameTo(f)) throw IOException("not renamed")
        }
        internal fun unpack(f: File): Cube {
            val b = f.readBytes(); val end = b.indexOf('\n'.code.toByte()); val h = String(b, 0, end.coerceIn(0, 40)).split(' ')
            if (h.size != 3 || h[0] != "LUT") throw IOException("not a LUT")
            val n = h[2].toInt(); return Cube(n, ShortArray(n * n * n * 3).also { ByteBuffer.wrap(b, end + 1, b.size - end - 1).slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }, Gamma.valueOf(h[1]))
        }
    }
}
