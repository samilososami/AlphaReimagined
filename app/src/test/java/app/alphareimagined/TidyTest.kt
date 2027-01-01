package app.alphareimagined

import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.Attic
import app.alphareimagined.data.Eye
import app.alphareimagined.data.Ledger
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ordenar el móvil de principio a fin, con una sesión de verdad, el modelo de verdad y una galería de mentira. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class TidyTest {
    private val session = System.getenv("TIDY")?.let(::File)
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun galeria() {
        GalleryProvider.dir = kotlin.io.path.createTempDirectory("galeria").toFile(); GalleryProvider.rows.clear(); GalleryProvider.stuck.clear()
        Robolectric.setupContentProvider(GalleryProvider::class.java, MediaStore.AUTHORITY)
        org.robolectric.shadows.ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
    }

    private fun settle(ms: Long, until: () -> Boolean) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end && !until()) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) } }
    private fun put(name: String, bytes: ByteArray, sub: String = "", fav: Boolean = false): Long {
        val id = GalleryProvider.rows.size + 100L
        GalleryProvider.rows[id] = ContentValues().apply { put("_display_name", name); put("relative_path", "DCIM/Alpha Reimagined/$sub"); put("datetaken", 5L); put("date_modified", 7L); put("is_pending", 0); put("is_favorite", if (fav) 1 else 0) }
        GalleryProvider.file(id).writeBytes(bytes); return id
    }
    private fun uri(id: Long, video: Boolean = false) = ContentUris.withAppendedId(if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id).toString()
    private fun names() = GalleryProvider.rows.values.map { it.getAsString("_display_name") }.sorted()
    private fun look(hub: Hub): Tidying { hub.tidier.start(); settle(100_000) { hub.tidier.flow.value !is Tidying.Looking }; return hub.tidier.flow.value!! }
    private fun chores(p: Plan, small: Boolean = true, raws: Boolean = true) = Chores(p.twins, p.strips.flatMap { s -> s.frames.filter { it.id !in s.keep } }, small, raws)

    private fun measure(x: ByteArray): Pair<Int, Int> { val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeByteArray(x, 0, x.size, o); return o.outWidth to o.outHeight }

    /** Firma la foto como si la hubiera guardado un editor. */
    private fun edited(b: ByteArray) = b.copyOf().also { x -> val i = String(x, 0, 4000, Charsets.ISO_8859_1).indexOf("ZV-E10 v"); assertTrue(i > 0); "Lightrm8".forEachIndexed { k, c -> x[i + k] = c.code.toByte() } }

    @Test fun deCaboARabo() {
        assumeTrue(session != null)
        val files = session!!.listFiles()!!.filter { it.isFile && !it.isHidden }.sortedBy { it.name }.take(34)
        val hub = Hub(app)
        for (f in files) { val b = f.readBytes(); val id = put(f.name, b); hub.ledger.remember(Shot(0, f.name, b.size.toLong(), 0, 0, Exif.parse(b.copyOf(minOf(b.size, 128 * 1024)))!!.taken!!, kindOf(0, f.name)), uri(id)) }
        val first = files.first { it.extension == "JPG" }.readBytes()
        put("DSC04923 (1).JPG", first); put("DSC04923.JPG", first, "Menorca/")
        val lone = put("Cuadro.JPG", edited(files[5].readBytes()))
        val clip = ByteArray(90_000) { (it * 7).toByte() }; put("C0001.MP4", clip); put("C0001 (1).MP4", clip); put("C0002.MP4", clip.copyOf().also { it[88_000] = 0 })
        val all = names()

        val found = look(hub) as Tidying.Found; val plan = found.plan
        assertEquals(all.size, plan.seen)
        assertEquals(listOf("C0001 (1).MP4", "DSC04923 (1).JPG", "DSC04923.JPG"), plan.twins.flatMap { it.spare }.map { it.shot.name }.sorted())
        assertEquals("Menorca", plan.twins.first { it.keep.shot.kind == Kind.JPEG }.keep.sub)
        println("series " + plan.strips.map { s -> s.frames.joinToString { c -> c.cover.shot.name.drop(3).take(5) + (if (c.id in s.keep) "*" else "") } } + " ratio ${found.ratio}")
        assertTrue(plan.strips.isNotEmpty()); assertTrue(plan.strips.all { it.keep.size == 1 && it.frames.size > 1 })
        assertTrue(plan.strips.none { s -> s.frames.any { c -> c.files.any { it.uri == uri(lone) } } })
        assertTrue("${found.ratio}", found.ratio in .1f.. .9f)

        // Una se resiste a salir de la galería: ni se pierde ni se duplica.
        val go = chores(plan); val stuck = go.aside.last().files.first(); GalleryProvider.stuck += ContentUris.parseId(Uri.parse(stuck.uri))
        val away = go.aside.flatMap { it.files } - stuck
        assertNull(hub.tidier.permission(go, 9999))
        hub.tidier.go(go); settle(100_000) { hub.tidier.flow.value is Tidying.Done }
        val done = hub.tidier.flow.value as Tidying.Done
        assertNull(done.error); assertEquals(3, done.dropped); assertEquals(away.size, done.aside); assertEquals(1, done.left); assertTrue(done.freed > 0)
        assertEquals((all - setOf("C0001 (1).MP4", "DSC04923 (1).JPG") - away.map { it.shot.name }.toSet()).toSet(), names().toSet())
        assertEquals(away.map { it.shot.name }.sorted(), hub.attic.items.value.map { it.file }.sorted())
        // Un .zip de los de siempre, con las fotos enteras, sus datos de disparo y la misma resolución.
        val p = ProcessBuilder("unzip", "-tq", hub.attic.file.path).redirectErrorStream(true).start(); val text = p.inputStream.bufferedReader().readText(); assertEquals(text, 0, p.waitFor())
        for (a in hub.attic.items.value) {
            val b = hub.attic.read(a.name).use { it.readBytes() }; val was = files.first { it.name == a.file }.readBytes()
            if (a.shot.kind == Kind.RAW) assertArrayEquals(a.file, was, b) else { assertTrue(a.file, a.reduced && b.size < was.size); val o = Exif.parse(was)!!; val n = Exif.parse(b)!!; assertEquals(o.meta, n.meta); assertEquals(o.taken, n.taken)
                assertEquals(measure(was), measure(b)) }
            assertEquals(was.size.toLong(), a.shot.size)
        }
        assertEquals(emptyList<String>(), app.cacheDir.listFiles()!!.filter { it.isFile && (it.name.startsWith("entera") || it.name.startsWith("apartada")) }.map { "${it.name} ${it.length()}" })

        // La segunda vez no hay nada nuevo que hacer: solo la que se resistió.
        GalleryProvider.stuck.clear(); hub.tidier.close()
        val again = look(hub) as Tidying.Found; assertTrue(again.plan.twins.isEmpty()); assertEquals(listOf(stuck.shot.name), chores(again.plan).aside.flatMap { it.files }.map { it.shot.name })
        // Se añade al mismo .zip, ahora sin comprimir, y lo de antes sigue ahí.
        hub.tidier.go(chores(again.plan, small = false)); settle(60_000) { hub.tidier.flow.value is Tidying.Done }
        assertEquals(away.size + 1, hub.attic.items.value.size); val whole = hub.attic.items.value.first { it.file == stuck.shot.name }; assertFalse(whole.reduced)
        assertArrayEquals(files.first { it.name == stuck.shot.name }.readBytes(), hub.attic.read(whole.name).readBytes())
        hub.tidier.close(); assertTrue((look(hub) as Tidying.Found).plan.empty); hub.tidier.close()

        // Al volver a conectar la cámara, las apartadas no salen como nuevas, pero tampoco valen como copia para borrar la tarjeta.
        val src = FolderSource(session, Link.USB); hub.begin(src); settle(20_000) { hub.shots.value.size >= files.size && hub.reading.value == null }
        val card = hub.shots.value.first { it.name == whole.file }; assertEquals(ASIDE + whole.name, hub.saved.value[card.key]); assertEquals(Copy.NONE, runBlocking { hub.sweeper.copies(listOf(card)) }[card.key])
        // Recuperar: vuelve a la galería y sale del .zip.
        assertEquals(1, runBlocking { hub.tidier.restore(listOf(whole.name)) }); settle(300) { false }
        assertTrue(whole.file in names()); assertEquals(away.size, hub.attic.items.value.size); assertTrue("${hub.attic.length}", hub.attic.length < hub.attic.items.value.sumOf { it.size } + 100_000); assertFalse(hub.saved.value.getValue(card.key).startsWith(ASIDE)); assertEquals(Copy.WHOLE, runBlocking { hub.sweeper.copies(listOf(card)) }[card.key])
        // Otro arranque de la app lee lo mismo.
        val copy = Attic(hub.attic.file.parentFile!!).apply { load() }; assertEquals(hub.attic.items.value.map { it.name }, copy.items.value.map { it.name })
        runBlocking { hub.tidier.forget(hub.attic.items.value.map { it.name }) }; assertFalse(hub.attic.file.exists()); assertTrue(hub.attic.items.value.isEmpty())
        hub.disconnect(); settle(300) { false }
    }

    /** Sin los RAW: se eliminan los que tienen su JPG a salvo; uno suelto se guarda siempre. */
    @Test fun sinSusRaw() {
        assumeTrue(session != null)
        val l = session!!.listFiles()!!.filter { it.isFile && !it.isHidden }.associateBy { it.name }
        val pair = l.keys.filter { it.endsWith("ARW") }.map { it.removeSuffix(".ARW") }.first { l["$it.JPG"] != null }
        val hub = Hub(app); val jpg = l.getValue("$pair.JPG").readBytes(); val raw = l.getValue("$pair.ARW").readBytes()
        put("$pair.JPG", jpg); put("$pair.ARW", raw); put("DSC09999.ARW", raw)
        fun held(id: Long, name: String) = Held(uri(id), Shot(0, name, GalleryProvider.file(id).length(), 0, 0, 1_798_000_000_000, kindOf(0, name)))
        val c = Chores(emptyList(), listOf(Cell(listOf(held(100, "$pair.JPG"), held(101, "$pair.ARW"))), Cell(listOf(held(102, "DSC09999.ARW")))), small = false, raws = false)
        hub.tidier.go(c); settle(60_000) { hub.tidier.flow.value is Tidying.Done }
        assertEquals(3, (hub.tidier.flow.value as Tidying.Done).aside); assertTrue(names().isEmpty())
        assertEquals(setOf("$pair.JPG", "DSC09999.ARW"), hub.attic.items.value.map { it.file }.toSet())
    }

    /** Una foto que no se deja leer no arrastra a las demás ni desaparece. */
    @Test fun unaIlegible() {
        assumeTrue(session != null)
        val l = session!!.listFiles()!!.filter { it.extension == "JPG" }.sortedBy { it.name }.take(4); val hub = Hub(app)
        val ids = l.map { put(it.name, it.readBytes()) }
        GalleryProvider.file(ids[1]).let { it.writeBytes(it.readBytes().copyOf((it.length() / 2).toInt())) }; GalleryProvider.file(ids[2]).delete()
        val cells = l.mapIndexed { i, f -> Cell(listOf(Held(uri(ids[i]), Shot(0, f.name, f.length(), 0, 0, 1_798_000_000_000 + i * 1000, Kind.JPEG)))) }
        hub.tidier.go(Chores(emptyList(), cells, small = true, raws = true)); settle(60_000) { hub.tidier.flow.value is Tidying.Done }
        val d = hub.tidier.flow.value as Tidying.Done; assertEquals("$d", 2, d.aside); assertEquals(2, d.left)
        assertEquals(listOf(l[1].name, l[2].name), names()); assertEquals(setOf(l[0].name, l[3].name), hub.attic.items.value.map { it.file }.toSet())
    }

    /**
     * Los RAW de una cámara miden todos lo mismo. Antes se leía cada uno entero para ver si había repetidos, sin decirlo: con
     * cientos parecía colgado al 99 %. Ahora se dice en qué se está y no se leen enteros los que ya se ve que son distintos.
     */
    @Test fun todosMidenIgual() {
        val hub = Hub(app); val size = 3 shl 20
        fun raw(seed: Int) = ByteArray(size).also { java.util.Random(seed.toLong()).nextBytes(it) }
        for (i in 1..40) put("DSC%05d.ARW".format(i), raw(i))
        put("DSC00007 (1).ARW", raw(7))
        // Igual en el principio, el centro y el final, pero otro archivo.
        put("DSC00008 (1).ARW", raw(8).also { it[size / 3] = (it[size / 3] + 1).toByte() })
        val steps = ArrayList<Tidying.Looking>(); val job = hub.scope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { hub.tidier.flow.collect { (it as? Tidying.Looking)?.let(steps::add) } }
        val found = look(hub) as Tidying.Found; job.cancel()
        assertEquals(listOf("DSC00007 (1).ARW"), found.plan.twins.flatMap { it.spare }.map { it.shot.name })
        val match = steps.filter { it.step == Tidying.Step.MATCH }; assertTrue("$steps", match.isNotEmpty())
        // Enteros, solo los dos pares que coinciden por fuera: 12 MB de los 126 que hay.
        assertEquals("$match", 12, match.last().total); assertTrue(match.last().done >= 8)
    }

    /** Lo que ya se miró no se vuelve a mirar, y de lo que ya se decidió no se vuelve a preguntar. */
    @Test fun seAcuerda() {
        assumeTrue(session != null)
        val files = session!!.listFiles()!!.filter { it.isFile && !it.isHidden }.sortedBy { it.name }.take(34); val hub = Hub(app)
        for (f in files) { val b = f.readBytes(); val id = put(f.name, b); hub.ledger.remember(Shot(0, f.name, b.size.toLong(), 0, 0, Exif.parse(b.copyOf(minOf(b.size, 128 * 1024)))!!.taken!!, kindOf(0, f.name)), uri(id)) }
        // El repaso de copias que hace la app a los tres segundos también abre archivos: con todas ya repasadas, no se cuela en la cuenta.
        for (r in hub.ledger.saved()) hub.ledger.audit(r.key, r.uri, true)
        val one = files.first { it.extension == "JPG" }; put("${one.nameWithoutExtension} (1).JPG", one.readBytes())
        val a = look(hub) as Tidying.Found; assertEquals(files.size + 1, a.fresh); assertTrue(a.past.isEmpty()); hub.tidier.close()

        // La segunda vez no se abre ni un archivo, ni aunque la app haya arrancado de nuevo.
        val again = Hub(app); settle(300) { false }; GalleryProvider.opened = 0
        val b = look(again) as Tidying.Found
        assertEquals(0, GalleryProvider.opened); assertEquals(0, b.fresh); assertEquals(a.ratio, b.ratio, 0f)
        assertEquals(a.plan.strips.map { s -> s.frames.map { it.id } }, b.plan.strips.map { s -> s.frames.map { it.id } }); assertEquals(a.plan.twins.map { it.keep.uri }, b.plan.twins.map { it.keep.uri })

        // De la primera serie se dejan todas; de las demás, la mejor.
        val whole = b.plan.strips.first(); val rest = b.plan.strips.drop(1)
        val kept = listOf(whole.frames.map { it.id }.toSet()) + rest.map { it.keep }
        again.tidier.go(Chores(b.plan.twins, rest.flatMap { s -> s.frames.filter { it.id !in s.keep } }, true, true, kept)); settle(100_000) { again.tidier.flow.value is Tidying.Done }
        val done = again.tidier.flow.value as Tidying.Done; assertNull(done.error); again.tidier.close()
        val c = look(again) as Tidying.Found; assertTrue("${c.plan.strips.map { s -> s.frames.map { it.cover.shot.name } }}", c.plan.empty)
        assertEquals(1, c.past.size); assertEquals(done.freed, c.past[0].freed); assertEquals(done.aside, c.past[0].aside); assertEquals(1, c.past[0].dropped); again.tidier.close()

        // Con una más en esa serie, sí se vuelve a preguntar por ella.
        val last = whole.frames.last().cover.shot.name; val more = File(session, last).readBytes().let { x -> x + ByteArray(7) }; val id = put("Z$last", more)
        again.ledger.remember(Shot(0, "Z$last", more.size.toLong(), 0, 0, whole.frames.last().cover.shot.takenAt + 1000, Kind.JPEG), uri(id))
        val d = look(again) as Tidying.Found; assertEquals(1, d.fresh); assertEquals(1, d.plan.strips.size); assertTrue(d.plan.strips[0].frames.any { it.id == uri(id) })
    }

    /** Quien viene de la 2.0 trae la base de datos de antes: conserva lo mirado y gana sitio para lo nuevo. */
    @Test fun vieneDeLaDos() {
        val old = app.getDatabasePath("ledger.db").also { it.parentFile!!.mkdirs(); it.delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(old, null).use { d ->
            d.execSQL("CREATE TABLE phone(uri TEXT PRIMARY KEY, size INTEGER, stamp INTEGER, taken INTEGER, camera INTEGER, edited INTEGER, eye INTEGER, print BLOB, crisp REAL)")
            d.execSQL("CREATE TABLE saved(key TEXT PRIMARY KEY, loose TEXT, uri TEXT, at INTEGER)"); d.execSQL("INSERT INTO phone VALUES('content://a', 10, 20, 30, 1, 0, 1, NULL, 4.5)"); d.version = 7
        }
        val l = Ledger(app); val m = l.memos(1).getValue("content://a"); assertEquals(4.5f, m.crisp!!, 0f); assertNull(m.gist)
        l.putMemos(mapOf("content://a" to m.with(gist = "g", digest = "d")), 1); l.settle(listOf(listOf("x", "y")), 5); l.note("ratio", "1"); l.note("ratio", "2"); l.tidied(Ledger.Tidied(9, 1, 2, 3, 4))
        val n = Ledger(app); assertEquals("d", n.memos(1).getValue("content://a").digest); assertEquals(n.settled()["x"], n.settled()["y"]); assertEquals("2", n.note("ratio")); assertEquals(3, n.tidied().single().aside)
    }

    /** Salir a medias no tira lo que ya se había mirado. */
    @Test fun seSigueDondeSeDejo() {
        assumeTrue(session != null)
        val files = session!!.listFiles()!!.filter { it.extension == "JPG" }.sortedBy { it.name }.take(20); val hub = Hub(app); for (f in files) put(f.name, f.readBytes())
        hub.tidier.start(); settle(60_000) { (hub.tidier.flow.value as? Tidying.Looking)?.let { it.step == Tidying.Step.SEE && it.done >= 5 } == true }; hub.tidier.close(); settle(1500) { false }
        val m = hub.ledger.memos(Eye.VERSION); assertEquals(20, m.size); val n = m.values.count { it.print != null }; assertTrue("$n", n in 5..19)
        val steps = ArrayList<Tidying.Looking>(); val job = hub.scope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { hub.tidier.flow.collect { (it as? Tidying.Looking)?.let(steps::add) } }
        assertEquals(0, (look(hub) as Tidying.Found).fresh); job.cancel(); assertEquals(20 - n, steps.last { it.step == Tidying.Step.SEE }.total)
    }
}
