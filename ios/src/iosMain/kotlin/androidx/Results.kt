package androidx.activity.result.contract

import android.Manifest
import android.content.Intent
import android.net.Uri
import app.alphareimagined.me
import app.alphareimagined.data.Roll
import app.alphareimagined.front
import app.alphareimagined.onMain
import java.io.File
import kotlin.concurrent.thread
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.requestAccessForMediaType
import platform.Foundation.NSItemProvider
import platform.Foundation.NSURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

abstract class ActivityResultContract<I, O> { internal abstract fun go(i: I, done: (O) -> Unit) }
class ActivityResult(val resultCode: Int, val data: Intent?)

/** Pregunta lo que haga falta y contesta en el hilo principal. */
internal fun ask(p: String, done: (Boolean) -> Unit) = when (p) {
    Manifest.permission.CAMERA -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { ok -> onMain { done(ok) } }
    Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO -> { thread { val ok = Roll.open(); onMain { done(ok) } }; Unit }
    Manifest.permission.BLUETOOTH -> { thread { val c = app.alphareimagined.link.Central; onMain { c.manager }; for (i in 0 until 600) { Thread.sleep(100); if (platform.CoreBluetooth.CBManager.authorization != platform.CoreBluetooth.CBManagerAuthorizationNotDetermined) break }; onMain { done(c.allowed) } }; Unit }
    Manifest.permission.ACCESS_FINE_LOCATION -> android.location.Spot.ask(done)
    else -> onMain { done(true) }
}

/** iOS no retiene a quien escucha: se queda aquí mientras el selector está abierto. */
private val ears = HashSet<NSObject>()

private class Ear(private val done: (List<Uri>) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null); ears -= this
        val l = didFinishPicking.map { (it as PHPickerResult).itemProvider }; if (l.isEmpty()) { done(emptyList()); return }
        val out = arrayOfNulls<Uri>(l.size); var left = l.size
        for ((i, p) in l.withIndex()) copy(p) { u -> onMain { out[i] = u; if (--left == 0) done(out.filterNotNull()) } }
    }
    /** El archivo solo existe mientras dura la llamada: se copia al momento. */
    private fun copy(p: NSItemProvider, got: (Uri?) -> Unit) {
        val type = p.registeredTypeIdentifiers.map { it as String }.let { t -> t.firstOrNull { "raw" in it } ?: t.firstOrNull() } ?: return got(null)
        p.loadFileRepresentationForTypeIdentifier(type) { u, _ ->
            got(u?.path?.let { from -> runCatching { val d = File(File(me.cacheDir, "picked"), System.nanoTime().toString(36)); d.mkdirs(); val f = File(from); val to = File(d, (p.suggestedName?.replace('/', '-') ?: "Alpha") + "." + f.name.substringAfterLast('.', "jpg")); if (!f.renameTo(to)) f.inputStream().use { a -> to.outputStream().use { b -> a.copyTo(b) } }; Uri.fromFile(to) }.getOrNull() })
        }
    }
}
private class DocEar(private val done: (List<Uri>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) { ears -= this; done(didPickDocumentsAtURLs.mapNotNull { (it as NSURL).path?.let { p -> Uri.fromFile(File(p)) } }) }
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { ears -= this; done(emptyList()) }
}
private fun photos(r: androidx.activity.result.PickVisualMediaRequest, max: Int, done: (List<Uri>) -> Unit) {
    // En las pruebas no hay quien toque el selector de Apple: se le dice de antemano qué se elige.
    (platform.Foundation.NSProcessInfo.processInfo.environment["ALPHA_PICK"] as? String)?.let { l -> val clip = r.mediaType === ActivityResultContracts.PickVisualMedia.VideoOnly; onMain { done(l.split(',').filter { it.endsWith(".mp4") == clip }.take(max).map { Uri.fromFile(File(it)) }) }; return }
    val c = PHPickerConfiguration(); c.selectionLimit = max.toLong(); c.filter = if (r.mediaType === ActivityResultContracts.PickVisualMedia.VideoOnly) PHPickerFilter.videosFilter else PHPickerFilter.imagesFilter
    val e = Ear(done); ears += e; val p = PHPickerViewController(c); p.delegate = e; front()?.presentViewController(p, true, null)
}

object ActivityResultContracts {
    class RequestPermission : ActivityResultContract<String, Boolean>() { override fun go(i: String, done: (Boolean) -> Unit) = ask(i, done) }
    class RequestMultiplePermissions : ActivityResultContract<Array<String>, Map<String, Boolean>>() { override fun go(i: Array<String>, done: (Map<String, Boolean>) -> Unit) { val o = HashMap<String, Boolean>(); fun next(n: Int) { if (n == i.size) done(o) else ask(i[n]) { o[i[n]] = it; next(n + 1) } }; next(0) } }
    /** Una app no puede encender nada en iOS: solo llevar a los ajustes. */
    class StartActivityForResult : ActivityResultContract<Intent, ActivityResult>() { override fun go(i: Intent, done: (ActivityResult) -> Unit) { app.alphareimagined.browse(platform.UIKit.UIApplicationOpenSettingsURLString); done(ActivityResult(0, null)) } }
    class StartIntentSenderForResult : ActivityResultContract<androidx.activity.result.IntentSenderRequest, ActivityResult>() { override fun go(i: androidx.activity.result.IntentSenderRequest, done: (ActivityResult) -> Unit) = done(ActivityResult(0, null)) }
    /** El archivo se escribe aparte y, al cerrarlo, iOS pregunta dónde va. */
    class CreateDocument(type: String) : ActivityResultContract<String, Uri?>() { override fun go(i: String, done: (Uri?) -> Unit) = done(Uri.fromFile(File(File(me.cacheDir, "export").apply { mkdirs() }, i))) }
    class OpenDocumentTree : ActivityResultContract<Uri?, Uri?>() { override fun go(i: Uri?, done: (Uri?) -> Unit) = done(null) }
    class OpenMultipleDocuments : ActivityResultContract<Array<String>, List<Uri>>() { override fun go(i: Array<String>, done: (List<Uri>) -> Unit) { val e = DocEar(done); ears += e; val p = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true); p.allowsMultipleSelection = true; p.delegate = e; front()?.presentViewController(p, true, null) } }
    class PickVisualMedia : ActivityResultContract<androidx.activity.result.PickVisualMediaRequest, Uri?>() {
        sealed interface VisualMediaType
        object ImageOnly : VisualMediaType
        object VideoOnly : VisualMediaType
        override fun go(i: androidx.activity.result.PickVisualMediaRequest, done: (Uri?) -> Unit) = photos(i, 1) { done(it.firstOrNull()) }
        companion object
    }
    class PickMultipleVisualMedia(private val max: Int) : ActivityResultContract<androidx.activity.result.PickVisualMediaRequest, List<Uri>>() { override fun go(i: androidx.activity.result.PickVisualMediaRequest, done: (List<Uri>) -> Unit) = photos(i, max, done) }
}
