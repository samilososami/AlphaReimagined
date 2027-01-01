package android.content

import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.authorizationStatusForMediaType
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask

private fun dir(k: ULong) = File(NSSearchPathForDirectoriesInDomains(k, NSUserDomainMask, true).first() as String).also { it.mkdirs() }

open class Context {
    val applicationContext: Context get() = this
    val filesDir: File by lazy { dir(NSApplicationSupportDirectory) }
    val cacheDir: File by lazy { dir(NSCachesDirectory) }
    val packageName: String get() = NSBundle.mainBundle.bundleIdentifier ?: "app.alphareimagined"
    val assets = android.content.res.AssetManager()
    val contentResolver = ContentResolver()
    fun getSharedPreferences(n: String, mode: Int) = SharedPreferences()
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getSystemService(k: kotlin.reflect.KClass<T>): T = when (k) { android.os.PowerManager::class -> android.os.PowerManager(); android.app.ActivityManager::class -> android.app.ActivityManager(); android.location.LocationManager::class -> android.location.LocationManager(); else -> error("${k.simpleName} no existe en iPhone") } as T
    fun checkSelfPermission(p: String) = if (when (p) {
        android.Manifest.permission.CAMERA -> AVCaptureDevice.authorizationStatusForMediaType(platform.AVFoundation.AVMediaTypeVideo) == platform.AVFoundation.AVAuthorizationStatusAuthorized
        android.Manifest.permission.ACCESS_FINE_LOCATION -> android.location.Spot.allowed
        else -> true
    }) 0 else -1
    fun stopService(i: Intent) = false
    fun startActivity(i: Intent) = app.alphareimagined.launch(i)
    companion object { const val MODE_PRIVATE = 0 }
}

class Intent(val action: String? = null, val data: Uri? = null) {
    constructor(c: Context, k: kotlin.reflect.KClass<*>) : this()
    var type: String? = null; private set
    val extras = HashMap<String, Any>()
    fun setType(t: String): Intent { type = t; return this }
    fun setDataAndType(u: Uri, t: String?): Intent { val i = Intent(action, u); i.type = t; i.extras.putAll(extras); return i }
    fun putExtra(k: String, v: Any): Intent { extras[k] = v; return this }
    fun putParcelableArrayListExtra(k: String, v: ArrayList<Uri>): Intent { extras[k] = v; return this }
    fun addFlags(n: Int) = this
    companion object {
        const val ACTION_VIEW = "view"; const val ACTION_SEND = "send"; const val ACTION_SEND_MULTIPLE = "send2"; const val EXTRA_STREAM = "stream"; const val EXTRA_TEXT = "text"; const val EXTRA_SUBJECT = "subject"
        const val FLAG_GRANT_READ_URI_PERMISSION = 1; const val FLAG_GRANT_WRITE_URI_PERMISSION = 2
        fun createChooser(i: Intent, t: CharSequence?) = i
    }
}

class AssetFileDescriptor(val length: Long, private val path: String = "") : java.io.Closeable { val startOffset = 0L; class Reading(val channel: java.nio.channels.FileChannel); fun createInputStream() = Reading(java.nio.channels.FileChannel(path)); override fun close() {} }

/** Abre lo que haya detrás de una dirección, sea de la fototeca o un archivo. */
class ContentResolver {
    fun openInputStream(u: Uri): InputStream? = FileInputStream(app.alphareimagined.data.Roll.file(u))
    fun openFileDescriptor(u: Uri, mode: String): ParcelFileDescriptor? = ParcelFileDescriptor.open(app.alphareimagined.data.Roll.file(u), ParcelFileDescriptor.MODE_READ_ONLY)
    fun openAssetFileDescriptor(u: Uri, mode: String): AssetFileDescriptor? = AssetFileDescriptor(app.alphareimagined.data.Roll.file(u).length())
    fun openOutputStream(u: Uri, mode: String): java.io.OutputStream? { val f = java.io.FileOutputStream(File(u.path)); return object : java.io.OutputStream() { override fun write(b: Int) = f.write(b); override fun write(b: ByteArray, o: Int, n: Int) = f.write(b, o, n); override fun close() { f.close(); app.alphareimagined.launch(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u)) } } }
    /** Solo se pregunta una cosa: cómo se llama. */
    fun query(u: Uri, c: Array<String>?, w: String?, a: Array<String>?, o: String?): Cursor? = app.alphareimagined.data.Roll.nameOf(u)?.let { Cursor(listOf(arrayOf(it))) }
    fun loadThumbnail(u: Uri, s: android.util.Size, x: Any?) = app.alphareimagined.data.Roll.thumbnail(u, s.width, s.height)
    fun takePersistableUriPermission(u: Uri, n: Int) {}
    fun releasePersistableUriPermission(u: Uri, n: Int) {}
}

class ContentValues { internal val m = LinkedHashMap<String, Any?>(); fun put(k: String, v: String?) { m[k] = v }; fun put(k: String, v: Int?) { m[k] = v?.toLong() }; fun put(k: String, v: Long?) { m[k] = v }; fun put(k: String, v: Float?) { m[k] = v?.toDouble() }; fun put(k: String, v: Double?) { m[k] = v }; fun put(k: String, v: ByteArray?) { m[k] = v }; fun putNull(k: String) { m[k] = null }; fun put(k: String, v: Boolean?) { m[k] = v?.let { if (it) 1L else 0L } } }

class SharedPreferences {
    private val d = NSUserDefaults.standardUserDefaults
    fun getString(k: String, def: String?): String? = d.stringForKey(k) ?: def
    fun getBoolean(k: String, def: Boolean) = if (d.objectForKey(k) == null) def else d.boolForKey(k)
    fun getInt(k: String, def: Int) = if (d.objectForKey(k) == null) def else d.integerForKey(k).toInt()
    fun getLong(k: String, def: Long) = if (d.objectForKey(k) == null) def else d.integerForKey(k)
    fun contains(k: String) = d.objectForKey(k) != null
    inner class Editor {
        fun putString(k: String, v: String?) = also { if (v == null) d.removeObjectForKey(k) else d.setObject(v, k) }
        fun putBoolean(k: String, v: Boolean) = also { d.setBool(v, k) }
        fun putInt(k: String, v: Int) = also { d.setInteger(v.toLong(), k) }
        fun putLong(k: String, v: Long) = also { d.setInteger(v, k) }
        fun remove(k: String) = also { d.removeObjectForKey(k) }
        fun apply() {}
    }
}
