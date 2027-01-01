package app.alphareimagined

import android.content.Intent
import android.net.Uri
import app.alphareimagined.data.Roll
import kotlin.concurrent.thread
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

lateinit var me: App

internal fun onMain(f: () -> Unit) = dispatch_async(dispatch_get_main_queue()) { f() }
/** La pantalla que hay encima de todas. */
internal fun front(): UIViewController? { var c = UIApplication.sharedApplication.windows.map { it as UIWindow }.let { l -> l.firstOrNull { it.isKeyWindow() } ?: l.firstOrNull() }?.rootViewController; while (c?.presentedViewController != null) c = c.presentedViewController; return c }
internal fun browse(u: String) { NSURL.URLWithString(u)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) } }

/** Lo que en Android es abrir otra app: compartir algo, o enseñarlo donde toca. */
internal fun launch(i: Intent) {
    if (i.action == Intent.ACTION_VIEW) { val u = i.data?.toString().orEmpty(); onMain { browse(if (u.startsWith("http")) u else "photos-redirect://") }; return }
    @Suppress("UNCHECKED_CAST")
    val files = when (val s = i.extras[Intent.EXTRA_STREAM]) { is Uri -> listOf(s); is List<*> -> s as List<Uri>; else -> emptyList() }
    thread {
        val items: List<Any> = files.mapNotNull { u -> runCatching { NSURL.fileURLWithPath(Roll.file(u).path) }.getOrNull() } + listOfNotNull(i.extras[Intent.EXTRA_TEXT])
        if (items.isNotEmpty()) onMain { front()?.let { c -> val s = UIActivityViewController(items, null); s.popoverPresentationController?.sourceView = c.view; c.presentViewController(s, true, null) } }
    }
}
