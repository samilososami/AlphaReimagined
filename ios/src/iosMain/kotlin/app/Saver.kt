package app.alphareimagined.data

import android.net.Uri
import android.os.ParcelFileDescriptor
import app.alphareimagined.core.Album
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Trace
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import platform.Foundation.NSDate
import platform.Foundation.NSMutableArray
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Photos.*

private fun pack(l: List<Any>) = NSMutableArray().apply { l.forEach { addObject(it) } }

/** Escribe en la fototeca. Las carpetas de Android aquí son álbumes. Un archivo a medias nunca llega a verse: entra cuando está entero. */
class Saver(context: android.content.Context) {
    private val desk = File(context.cacheDir, "desk").apply { deleteRecursively(); mkdirs() }

    inner class Pending internal constructor(private val shot: Shot, private val album: String) {
        internal val file = File(File(desk, (System.nanoTime()).toString(36)).apply { mkdirs() }, shot.name)
        val out: OutputStream = file.outputStream()
        private var id: String? = null
        /** Existe a partir de [commit]. */
        val uri: Uri get() = Roll.uri(id ?: error("aún no está guardada"))
        fun commit() { out.close(); id = keep(file, shot, album); file.parentFile?.deleteRecursively() }
        fun abort() { runCatching { out.close() }; file.parentFile?.deleteRecursively() }
    }

    inner class Film internal constructor(private val p: Pending) {
        init { p.out.close() }
        val file: ParcelFileDescriptor = ParcelFileDescriptor.open(p.file, 0)
        val name: String? get() = p.file.name
        val uri: Uri get() = p.uri
        fun commit() { file.close(); p.commit() }
        fun abort() { runCatching { file.close() }; p.abort() }
    }

    fun nameOf(u: Uri): String? = Roll.nameOf(u)
    fun film(shot: Shot, s: Settings): Film = Film(open(shot, s))

    private fun sub(day: LocalDate, s: Settings, album: Album?) = album?.name ?: if (s.dayFolders) day.format(DateTimeFormatter.ISO_LOCAL_DATE) else null
    fun open(shot: Shot, s: Settings, album: Album? = null): Pending {
        if (!Roll.open()) throw Roll.shut()
        return Pending(shot, sub(shot.day, s, album) ?: s.folder.substringAfterLast('/'))
    }

    private fun change(f: () -> Unit) {
        val done = CountDownLatch(1); var wrong: NSError? = null; var ok = false
        PHPhotoLibrary.sharedPhotoLibrary().performChanges({ f() }) { good, e -> ok = good; wrong = e; done.countDown() }
        done.await(); if (!ok) throw java.io.IOException(wrong?.let { "${it.domain} ${it.code} ${it.localizedDescription}" } ?: "not saved")
    }
    private fun find(name: String): PHAssetCollection? = Roll.album(name)
    private fun album(name: String): PHAssetCollection = synchronized(desk) { Stock.made(name); find(name) ?: run { change { PHAssetCollectionChangeRequest.creationRequestForAssetCollectionWithTitle(name) }; find(name) ?: throw java.io.IOException("no album") } }

    private fun keep(f: File, shot: Shot, album: String): String {
        // Con acceso limitado no hay álbumes: la foto se guarda igual, suelta.
        val a = if (Roll.whole) album(album) else null; var id: String? = null
        change {
            val r = PHAssetCreationRequest.creationRequestForAsset()
            r.addResourceWithType(if (shot.kind == Kind.VIDEO) PHAssetResourceTypeVideo else PHAssetResourceTypePhoto, NSURL.fileURLWithPath(f.path), PHAssetResourceCreationOptions().apply { originalFilename = shot.name; shouldMoveFile = true })
            if (shot.takenAt > 0) r.creationDate = NSDate.dateWithTimeIntervalSince1970(shot.takenAt / 1000.0)
            val p = r.placeholderForCreatedAsset; id = p?.localIdentifier
            if (p != null && a != null) PHAssetCollectionChangeRequest.changeRequestForAssetCollection(a)?.addAssets(pack(listOf(p)))
        }
        return id ?: throw java.io.IOException("not saved")
    }

    /** Pone cada copia en su álbum y la quita del anterior, si era nuestro. Las direcciones no cambian. */
    fun arrange(rows: List<Triple<String, String, Shot>>, s: Settings, former: Set<String>, album: (Shot) -> Album?): Map<String, String> {
        val to = rows.groupBy { album(it.third)?.name }.filterKeys { it != null }
        for ((name, l) in to) runCatching { val a = album(name!!); val new = Roll.assets(l.mapNotNull { Roll.id(it.second) }); change { PHAssetCollectionChangeRequest.changeRequestForAssetCollection(a)?.addAssets(pack(new)) } }.onFailure { Trace.add("Not moved to $name: ${it.message}") }
        for (name in former) if (name !in to) find(name)?.let { a -> runCatching { change { PHAssetCollectionChangeRequest.deleteAssetCollections(pack(listOf(a))) } } }
        return emptyMap()
    }

    fun read(uri: String): InputStream = Roll.file(Uri.parse(uri)).inputStream()
    fun file(uri: String): ParcelFileDescriptor = ParcelFileDescriptor.open(Roll.file(Uri.parse(uri)), ParcelFileDescriptor.MODE_READ_ONLY)

    /** Tres trozos del archivo: el principio, el centro y el final. */
    fun gist(uri: String, size: Long): String? = runCatching {
        java.io.RandomAccessFile(Roll.file(Uri.parse(uri)), "r").use { f ->
            val d = java.security.MessageDigest.getInstance("SHA-256"); val n = 32 * 1024; val b = ByteArray(n)
            for (at in listOf(0L, (size - n) / 2, size - n).map { it.coerceAtLeast(0) }.distinct()) { f.seek(at); var k = 0; while (k < n) { val r = f.read(b, k, n - k); if (r < 0) break; k += r }; d.update(b, 0, k) }
            d.digest().joinToString("") { "%02x".format(it) }
        }
    }.getOrNull()

    fun replace(old: String, new: Uri, name: String) { Trace.add("Incomplete copy of $name kept next to the good one") }

    fun existing(uris: Collection<String>): Set<String> {
        val ids = uris.mapNotNull { u -> Roll.id(u)?.let { it to u } }.toMap()
        return ids.keys.toList().chunked(400).flatMapTo(HashSet()) { l -> Roll.assets(l).mapNotNull { ids[it.localIdentifier] } }
    }
    fun sizes(uris: Collection<String>): Map<String, Long> { val ids = uris.mapNotNull { u -> Roll.id(u)?.let { it to u } }.toMap(); return buildMap { for (l in ids.keys.toList().chunked(400)) for (a in Roll.assets(l)) { val r = Roll.original(a) ?: continue; put(ids[a.localIdentifier] ?: continue, Roll.size(r)) } } }
    fun gallery(): Map<String, String> = buildMap {
        if (!Roll.open()) return@buildMap
        val r = PHAsset.fetchAssetsWithOptions(null)
        for (i in 0 until r.count.toInt()) { val a = r.objectAtIndex(i.toULong()) as PHAsset; val o = Roll.original(a) ?: continue; put("${o.originalFilename.lowercase()}|${Roll.size(o)}", Roll.uri(a.localIdentifier).toString()) }
    }

    companion object { /** Aquí todo va a la fototeca. */ fun mediaPath(folder: String): String? = folder }
}
