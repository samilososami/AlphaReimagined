package app.alphareimagined.link

import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * Baja un archivo a [to], y solo lo deja ahí si mide [size] y su huella es [sha]. Si se corta, sigue por donde iba. [step] va
 * diciendo cuánto lleva; [line], por dónde está bajando, para poder cortarla.
 */
suspend fun Exit.save(url: String, to: File, size: Long, sha: String, line: (HttpURLConnection?) -> Unit = {}, step: (Long) -> Unit) {
    val part = File(to.path + ".part"); to.parentFile?.mkdirs()
    if (to.parentFile!!.usableSpace < size - part.length() + (64L shl 20)) throw Told(say.phoneFull)
    var tries = 0
    while (part.length() < size) try {
        val had = part.length()
        val c = dial(URL(url)).apply { connectTimeout = 15_000; readTimeout = 20_000; setRequestProperty("User-Agent", "Alpha-Reimagined"); setRequestProperty("Accept-Encoding", "identity"); if (had > 0) setRequestProperty("Range", "bytes=$had-") }
        try {
            line(c)
            val on = c.responseCode == 206
            if (!on && c.responseCode != 200) { if (c.responseCode == 416) part.delete(); throw IOException("GitHub answered ${c.responseCode}") }
            FileOutputStream(part, on).use { out ->
                var n = if (on) had else 0L; var told = 0L; val b = ByteArray(1 shl 16)
                c.inputStream.use { i ->
                    while (true) {
                        val k = i.read(b); currentCoroutineContext().ensureActive(); if (k < 0) break
                        out.write(b, 0, k); n += k
                        if (n > size) throw Told(say.updateDamaged).also { part.delete() }
                        val t = System.nanoTime(); if (t - told > 90_000_000) { told = t; step(n) }
                    }
                }
            }
            if (part.length() < size) throw IOException("closed early")
        } finally { line(null); c.disconnect() }
    } catch (x: IOException) {
        currentCoroutineContext().ensureActive(); if (x is Told || ++tries >= 4) throw x
        Trace.add("Download cut at ${part.length()} of $size, ${x.message}"); delay(1500)
    }
    val d = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 18)
    part.inputStream().use { i -> while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
    if (part.length() != size || d.digest().joinToString("") { "%02x".format(it) } != sha) { part.delete(); throw Told(say.updateDamaged) }
    to.delete(); if (!part.renameTo(to)) throw IOException("not renamed")
}
