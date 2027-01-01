package app.alphareimagined.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.alphareimagined.me
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSNumber
import platform.Foundation.NSPredicate
import platform.Foundation.NSURL
import platform.Foundation.valueForKey
import platform.Photos.*

/** La fototeca del iPhone. Cada foto se nombra con photos://asset/ y su identificador. */
internal object Roll {
    private const val HEAD = "photos://asset/"
    private val dir by lazy { File(me.cacheDir, "roll").apply { mkdirs() } }

    fun uri(id: String): Uri = Uri.parse(HEAD + Uri.encode(id))
    fun id(u: String): String? = if (u.startsWith(HEAD)) Uri.parse(u).lastPathSegment else null

    /** Si se puede mirar en ella. La primera vez, iOS pregunta. */
    fun open(ask: Boolean = true): Boolean {
        val s = PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite)
        if (s == PHAuthorizationStatusAuthorized || s == PHAuthorizationStatusLimited) return true
        if (s != PHAuthorizationStatusNotDetermined || !ask) return false
        val done = CountDownLatch(1); var ok = false
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelReadWrite) { ok = it == PHAuthorizationStatusAuthorized || it == PHAuthorizationStatusLimited; done.countDown() }
        done.await(); return ok
    }
    /** Con acceso limitado, iOS deja guardar fotos pero no crear ni leer álbumes. */
    val whole get() = PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite) == PHAuthorizationStatusAuthorized
    fun shut() = app.alphareimagined.core.Told(if (app.alphareimagined.core.say === app.alphareimagined.core.Spanish) "La app necesita acceso completo a Fotos. Se puede permitir en Ajustes, Privacidad y seguridad, Fotos." else "The app needs full access to Photos. It can be allowed in Settings, Privacy & Security, Photos.")

    fun assets(ids: List<String>): List<PHAsset> = if (ids.isEmpty() || !open(false)) emptyList() else PHAsset.fetchAssetsWithLocalIdentifiers(ids, null).let { r -> List(r.count.toInt()) { r.objectAtIndex(it.toULong()) as PHAsset } }
    fun album(name: String): PHAssetCollection? = PHAssetCollection.fetchAssetCollectionsWithType(PHAssetCollectionTypeAlbum, PHAssetCollectionSubtypeAny, PHFetchOptions().apply { predicate = NSPredicate.predicateWithFormat("title = '${name.replace("\\", "\\\\").replace("'", "\\'")}'") }).firstObject as? PHAssetCollection
    fun asset(u: Uri): PHAsset? = id(u.toString())?.let { assets(listOf(it)).firstOrNull() }
    /** El archivo original, no sus retoques. */
    fun original(a: PHAsset): PHAssetResource? = PHAssetResource.assetResourcesForAsset(a).map { it as PHAssetResource }.let { l -> l.firstOrNull { it.type == PHAssetResourceTypePhoto || it.type == PHAssetResourceTypeVideo } ?: l.firstOrNull() }
    fun size(r: PHAssetResource): Long = runCatching { (r.valueForKey("fileSize") as? NSNumber)?.longLongValue }.getOrNull() ?: 0L

    fun nameOf(u: Uri): String? = if (id(u.toString()) != null) asset(u)?.let(::original)?.originalFilename else u.lastPathSegment

    /** El archivo que hay detrás. Lo de la fototeca se saca una vez y se guarda un tiempo. */
    fun file(u: Uri): File {
        if (u.scheme == "file") return File(u.path)
        val a = asset(u) ?: throw FileNotFoundException(u.toString()); val r = original(a) ?: throw FileNotFoundException(u.toString())
        val f = File(dir, MessageDigest.getInstance("SHA-256").digest(a.localIdentifier.encodeToByteArray()).take(12).joinToString("") { "%02x".format(it) } + "." + r.originalFilename.substringAfterLast('.', "jpg").lowercase())
        synchronized(dir) {
            if (f.exists()) { f.setLastModified(System.currentTimeMillis()); return f }
            trim(); val tmp = File(f.path + ".tmp").also { it.delete() }; val done = CountDownLatch(1); var why: String? = null
            PHAssetResourceManager.defaultManager().writeDataForAssetResource(r, NSURL.fileURLWithPath(tmp.path), PHAssetResourceRequestOptions().apply { networkAccessAllowed = true }) { e -> why = e?.localizedDescription; done.countDown() }
            done.await(); if (why != null) { tmp.delete(); throw IOException(why) }; tmp.renameTo(f); return f
        }
    }
    private fun trim() { var used = 0L; for (f in dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }) { used += f.length(); if (used > 500L shl 20) f.delete() } }

    fun thumbnail(u: Uri, w: Int, h: Int): Bitmap {
        val a = asset(u) ?: return BitmapFactory.decodeFile(file(u).path, BitmapFactory.Options().apply { inSampleSize = 4 }) ?: throw IOException("no thumbnail")
        var out: Bitmap? = null
        PHImageManager.defaultManager().requestImageForAsset(a, CGSizeMake(w.toDouble(), h.toDouble()), PHImageContentModeAspectFill, PHImageRequestOptions().apply { synchronous = true; networkAccessAllowed = true; resizeMode = PHImageRequestOptionsResizeModeFast }) { im, _ -> out = im?.CGImage?.let(BitmapFactory::paint) }
        return out ?: throw IOException("no thumbnail")
    }
}
