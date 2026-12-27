package app.alphareimagined

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.alphareimagined.core.*
import app.alphareimagined.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tarjeta leída de una carpeta del ordenador (CARD=ruta). */
class FolderSource(private val dir: File, override val link: Link = Link.USB) : CameraSource {
    override val model = "ZV-E10"
    override val canPeek = link == Link.USB
    override val alive = MutableStateFlow(true)
    val all = dir.listFiles()!!.filter { !it.name.startsWith(".") }.sortedByDescending { it.lastModified() }.mapIndexed { i, f ->
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(cover(f).path, it) }
        Shot(i, f.name, f.length(), o.outWidth, o.outHeight, f.lastModified(), kindOf(0, f.name))
    }
    private fun cover(f: File) = if (f.extension == "JPG") f else File(dir, ".${f.name}.jpg")
    /** Se queda a medio leer, para ver la barra. */
    var stuck = false
    /** Tarda en dar cada miniatura, para ver el reconocimiento a medias. */
    var slow = 0L
    override fun list() = flow { if (stuck) { emit(Batch(all.take(20), 20, 48)); kotlinx.coroutines.awaitCancellation() } else emit(Batch(all, all.size, all.size)) }
    override suspend fun thumb(shot: Shot, priority: Lane.Priority): Mini {
        if (priority == Lane.Priority.IDLE) kotlinx.coroutines.delay(slow)
        val o = BitmapFactory.Options().apply { inSampleSize = 8 }
        return Mini(ByteArrayOutputStream().also { BitmapFactory.decodeFile(cover(File(dir, shot.name)).path, o).compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray())
    }
    override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Lane.Priority) =
        RandomAccessFile(File(dir, shot.name), "r").use { r -> r.seek(offset); ByteArray(size).also { r.readFully(it) } }
    override suspend fun fetch(shot: Shot, sink: Sink, priority: Lane.Priority) { File(dir, shot.name).readBytes().let { sink.begin(it.size.toLong()); sink.write(it, 0, it.size) } }
    /** Como por cable: se puede borrar de la tarjeta. */
    var erasable = false
    override val canDelete get() = erasable
    override suspend fun ping() {}
    override fun close() {}
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi", application = App::class)
class GalleryShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS")
    private val card = System.getenv("CARD")

    private fun shoot(name: String, dark: Boolean = false, link: Link = Link.USB, stuck: Boolean = false, card: String? = this.card, smart: Boolean = false, slow: Long = 0, erasable: Boolean = false, until: (Hub) -> Boolean = { true }, before: (Hub, List<Shot>) -> Unit = { _, _ -> }, ui: @Composable (Hub) -> Unit) {
        assumeTrue(out != null && card != null)
        if (smart) org.robolectric.shadows.ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        val hub = Hub(RuntimeEnvironment.getApplication())
        val src = FolderSource(File(card!!), link)
        src.stuck = stuck; src.slow = slow; src.erasable = erasable
        hub.begin(src)
        fun spin(n: Int) = repeat(n) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); rule.mainClock.advanceTimeBy(40) }
        rule.mainClock.autoAdvance = false
        spin(25)
        src.all.filterIndexed { i, _ -> i % 9 == 3 }.forEach { hub.markSaved(it, "content://x/${it.handle}") }
        if (smart) { var n = 0; while (n++ < 900 && !until(hub)) spin(1) }
        before(hub, src.all)
        rule.setContent { AlphaTheme(dark) { ui(hub) } }
        spin(70)
        rule.onRoot().captureRoboImage(File(out!!, "$name.png").path)
    }

    @Before fun ingles() = speak(Tongue.ENGLISH)

    private fun GalleryState.with(q: Query) = apply { query = q }
    @Composable private fun G(hub: Hub, st: GalleryState) = GalleryScreen(hub, st, {}, {}, {}, {}, {}) {}

    @Test fun rejilla() = GalleryState().let { st -> shoot("g_grid") { G(it, st) } }
    @Test fun eligiendo() = GalleryState().let { st -> shoot("g_pick", true, before = { _, l -> st.picked = l.slice(2..8).map { it.key }.toSet() }) { G(it, st) } }
    /** Copias de verdad en el móvil, del tamaño que toca, para que se cuenten como ya copiadas. */
    private fun copied(hub: Hub, l: List<Shot>) {
        GalleryProvider.dir = kotlin.io.path.createTempDirectory("galeria").toFile(); GalleryProvider.rows.clear()
        org.robolectric.Robolectric.setupContentProvider(GalleryProvider::class.java, android.provider.MediaStore.AUTHORITY)
        l.forEachIndexed { i, s -> val id = i + 100L; GalleryProvider.rows[id] = android.content.ContentValues().apply { put("_display_name", s.name); put("relative_path", "DCIM/Alpha Reimagined/"); put("is_pending", 0) }; java.io.RandomAccessFile(GalleryProvider.file(id), "rw").use { it.setLength(s.size) }
            hub.markSaved(s, android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id).toString()) }
    }
    @Test fun liberar() { speak(Tongue.SPANISH); GalleryState().let { st -> shoot("g_free_es", true, erasable = true, before = ::copied) { G(it, st) } } }
    @Test fun liberarPorWifi() { speak(Tongue.SPANISH); GalleryState().let { st -> shoot("g_free_wifi_es", link = Link.WIFI, before = ::copied) { G(it, st) } } }
    @Test fun liberarAlgoPorWifi() { speak(Tongue.SPANISH); GalleryState().let { st -> shoot("g_free_wifi_some_es", true, Link.WIFI, before = { h, l -> copied(h, l.take(30)) }) { G(it, st) } } }
    @Test fun liberarAlgo() { speak(Tongue.SPANISH); GalleryState().let { st -> shoot("g_free_some_es", erasable = true, before = { h, l -> copied(h, l.take(30)) }) { G(it, st) } } }
    @Test fun liberarElegidas() { speak(Tongue.SPANISH); GalleryState().let { st -> shoot("g_free_pick_es", erasable = true, before = { h, l -> copied(h, l.take(10)); st.picked = l.slice(2..18).map { it.key }.toSet() }) { G(it, st) } } }
    @Test fun carpetas() = GalleryState().with(Query(group = Group.DAY)).let { st -> shoot("g_days") { G(it, st) } }
    @Test fun objetivos() = GalleryState().with(Query(group = Group.LENS)).let { st -> shoot("g_lens", true) { G(it, st) } }
    @Test fun visor() = GalleryState().let { st -> shoot("g_view", true, before = { _, l -> st.visible = l.filter { it.kind == Kind.JPEG } }) { ViewerScreen(it, st, 5, {}, {}, {}, {}) {} } }
    /** La misma tarjeta con un vídeo en log de verdad y otro que no lo es (CLIPS=carpeta): la curva la lee la app. */
    private fun rushes(name: String, before: (Hub, List<Shot>) -> Unit = { _, _ -> }, ui: @Composable (Hub) -> Unit) {
        val clips = System.getenv("CLIPS"); assumeTrue(clips != null && card != null); speak(Tongue.SPANISH)
        val dir = kotlin.io.path.createTempDirectory("rushes").toFile(); val cover = File(card!!).listFiles()!!.filter { it.extension == "JPG" }.sorted()
        for (f in File(card).listFiles()!!) java.nio.file.Files.createSymbolicLink(File(dir, f.name).toPath(), f.toPath())
        for ((i, n) in listOf("slog3_1080.mp4", "a7s_corto.mp4").withIndex()) { File(clips!!, "mini/$n").copyTo(File(dir, "C010$i.MP4")).setLastModified(cover[0].lastModified() + 60_000 * (i + 1)); cover[i * 3].copyTo(File(dir, ".C010$i.MP4.jpg")) }
        shoot(name, true, card = dir.path, smart = true, until = { h -> h.metas.value.count { it.value.gamma?.log == true } == 1 }, before = before, ui = ui)
    }
    @Test fun filtroLog() = rushes("g_log_es") { h -> androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(tones.surface)) { FilterSheet(Query(log = true), h.shots.value, h.metas.value, null, true, emptyMap()) {} } }
    @Test fun soloLog() = GalleryState().with(Query(log = true)).let { st -> rushes("g_only_log_es") { G(it, st) } }
    @Test fun visorLog() = GalleryState().let { st -> rushes("g_view_log_es", { h, l -> val v = l.filter { it.name.startsWith("C010") }; v.forEach { h.markSaved(it, "content://x/${it.handle}") }; st.visible = v }) { ViewerScreen(it, st, 1, {}, {}, {}, {}) {} } }
    @Test fun leyendo() = GalleryState().let { st -> shoot("g_read", true, Link.WIFI, stuck = true) { G(it, st) } }

    // Con una sesión reconocida de verdad (CARDIA=carpeta).
    private val session = System.getenv("CARDIA")
    private fun seen(h: Hub) = h.shots.value.isNotEmpty() && h.shots.value.all { it.key in h.curator.glances.value } && h.curator.looking.value == null && h.curator.comparing.value == null && h.curator.glances.value.any { it.value.crisp != null }
    private fun smart(name: String, st: GalleryState, dark: Boolean = false, slow: Long = 0, until: (Hub) -> Boolean = ::seen, before: (Hub, List<Shot>) -> Unit = { _, _ -> }, ui: @Composable (Hub) -> Unit = { G(it, st) }) {
        assumeTrue(session != null); shoot(name, dark, card = session, smart = true, slow = slow, until = until, before = before, ui = ui)
    }
    @Test fun porTema() = smart("ia_tema", GalleryState().with(Query(group = Group.SUBJECT)), true)
    @Test fun porTemaClaro() = smart("ia_tema_es", GalleryState().with(Query(group = Group.SUBJECT)), before = { _, _ -> speak(Tongue.SPANISH) })
    @Test fun casiIguales() = smart("ia_series_es", GalleryState().with(Query(group = Group.ALIKE)), true, before = { _, _ -> speak(Tongue.SPANISH) })
    @Test fun unaSerie() = GalleryState().with(Query(group = Group.ALIKE)).let { st -> smart("ia_serie", st, before = { h, _ -> st.folder = folders(h.shots.value, emptyMap(), Group.ALIKE, glances = h.curator.glances.value).maxByOrNull { it.shots.size }!!.id }) }
    @Test fun parecidas() = GalleryState().let { st -> smart("ia_like", st, true, before = { h, _ -> val g = h.curator.glances.value; st.query = Query(like = h.shots.value.first { g[it.key]?.subject == Subject.LANDSCAPE }.key) }) }
    @Test fun visorConParecidas() = GalleryState().let { st -> smart("ia_visor", st, true, before = { _, l -> st.visible = l.filter { it.kind == Kind.JPEG } }) { ViewerScreen(it, st, 5, {}, {}, {}, {}) {} } }
    @Test fun aMedias() = smart("ia_medias", GalleryState().with(Query(group = Group.SUBJECT)), true, slow = 260, until = { (it.curator.looking.value?.done ?: 0) > 18 })
    @Test fun filtroPorTema() { smart("ia_filtro_es", GalleryState(), true, before = { _, _ -> speak(Tongue.SPANISH) }) { h -> androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(tones.surface)) { FilterSheet(Query(subjects = setOf(Subject.CITY)), h.shots.value, h.metas.value, null, true, h.curator.glances.value) {} } } }

    /** En cada ráfaga solo hay una nítida: cuál, lo dice CARDIA_verdad.txt. */
    @Test fun eligeLaNitidaDeCadaRafaga() {
        assumeTrue(session != null)
        org.robolectric.shadows.ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        val hub = Hub(RuntimeEnvironment.getApplication()); hub.begin(FolderSource(File(session!!)))
        val truth = File(session + "_verdad.txt").readLines().map { it.split(' ') }.associate { it.drop(1).toSet() to it[0] }
        fun now() = folders(hub.shots.value, emptyMap(), Group.ALIKE, glances = hub.curator.glances.value)
        val until = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < until && (hub.shots.value.isEmpty() || hub.curator.looking.value != null || now().isEmpty() || now().any { it.best.isEmpty() })) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }
        val got = now().associate { f -> f.shots.mapTo(HashSet<String>()) { it.name.substringBefore('.') } to f.best.mapTo(HashSet()) { it.substringBefore('.').uppercase() }.singleOrNull() }
        println("Series: ${got.entries.joinToString { (k, v) -> "${k.size} fotos, ${if (truth[k] == v) "bien" else "MAL $k $v ${truth[k]}"}" }}")
        org.junit.Assert.assertEquals(truth, got)
        hub.disconnect()
    }
}
