package app.alphareimagined.data

import android.content.Context
import android.content.IntentSender
import app.alphareimagined.core.Trace
import java.util.concurrent.CountDownLatch
import platform.Foundation.NSMutableArray
import platform.Foundation.NSUserDefaults
import platform.Foundation.timeIntervalSince1970
import platform.Photos.*

/** Lo que hay en los álbumes que ha creado la app. iOS pregunta una vez por cada borrado, así que se borra todo junto. */
object Stock {
    const val ONCE = true
    val able get() = true
    private const val KEY = "ours"
    internal val albums: Set<String> get() = NSUserDefaults.standardUserDefaults.stringArrayForKey(KEY)?.mapTo(HashSet()) { it as String } ?: emptySet()
    internal fun made(name: String) { val l = albums; if (name !in l) NSUserDefaults.standardUserDefaults.setObject((l + name).toList(), KEY) }

    class Row(val uri: String, val name: String, val size: Long, val path: String, val taken: Long, val stamp: Long, val starred: Boolean, val mine: Boolean, val video: Boolean)
    fun rows(app: Context, base: String): List<Row> {
        if (!Roll.open() || !Roll.whole) throw Roll.shut()
        val out = LinkedHashMap<String, Row>(); val main = base.substringAfterLast('/')
        for (name in albums + main) { val c = Roll.album(name) ?: continue; val r = PHAsset.fetchAssetsInAssetCollection(c, null)
            for (i in 0 until r.count.toInt()) { val a = r.objectAtIndex(i.toULong()) as PHAsset; val o = Roll.original(a) ?: continue; out.getOrPut(a.localIdentifier) {
                Row(Roll.uri(a.localIdentifier).toString(), o.originalFilename, Roll.size(o), if (name == main) "" else name, ((a.creationDate?.timeIntervalSince1970 ?: .0) * 1000).toLong(), (a.modificationDate?.timeIntervalSince1970 ?: .0).toLong(), a.favorite, true, a.mediaType == PHAssetMediaTypeVideo) } } }
        return out.values.toList()
    }
    fun permission(app: Context, l: List<String>, from: Int): IntentSender? = null

    fun drop(app: Context, uris: List<String>): Set<String> {
        val l = Roll.assets(uris.mapNotNull(Roll::id)); if (l.isEmpty()) return emptySet(); val done = CountDownLatch(1)
        PHPhotoLibrary.sharedPhotoLibrary().performChanges({ PHAssetChangeRequest.deleteAssets(NSMutableArray().apply { l.forEach { addObject(it) } }) }) { ok, e -> if (!ok) Trace.add("Not removed from the iPhone: ${e?.localizedDescription}"); done.countDown() }
        done.await(); val left = Roll.assets(uris.mapNotNull(Roll::id)).mapTo(HashSet()) { it.localIdentifier }; return uris.filterTo(HashSet()) { Roll.id(it) !in left }
    }
}
