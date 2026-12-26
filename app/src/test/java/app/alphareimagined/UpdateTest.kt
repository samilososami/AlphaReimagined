package app.alphareimagined

import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.link.Exit
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Collections
import java.util.Random
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** Actualizar la app: qué se ofrece, qué se descarga y qué se le entrega a Android. GitHub es de mentira. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class UpdateTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val apk = ByteArray(3_000_000).also { Random(3).nextBytes(it) }
    private val asked = Collections.synchronizedList(ArrayList<String>())
    /** Bytes que manda antes de cortar, una vez por petición. */
    private val cuts = Collections.synchronizedList(ArrayList<Int>())
    @Volatile private var status = 200
    @Volatile private var slow = 0L
    @Volatile private var body = apk
    private lateinit var server: ServerSocket
    private val home get() = "http://127.0.0.1:${server.localPort}/"
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun entry(tag: String, file: String? = "a.apk", at: String = home, draft: Boolean = false, pre: Boolean = false, digest: String? = "sha256:" + sha(apk)) =
        """{"tag_name":"$tag","draft":$draft,"prerelease":$pre,"assets":[${if (file == null) "" else """{"name":"$file","state":"uploaded","size":${apk.size},"digest":${digest?.let { "\"$it\"" }},"browser_download_url":"$at$file"}"""}]}"""
    @Volatile private var feed = ""

    @Before fun servidor() {
        server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) { while (true) { val c = try { server.accept() } catch (_: Exception) { break }; thread(isDaemon = true) { c.use { runCatching { answer(it) } } } } }
    }
    private fun answer(c: Socket) {
        val head = c.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine() }.takeWhile { it.isNotEmpty() }.toList() }
        fun header(n: String) = head.firstOrNull { it.startsWith("$n:", true) }?.substringAfter(':')?.trim()
        val out = c.getOutputStream(); fun top(code: Int, size: Int) = out.write("HTTP/1.1 $code X\r\nContent-Length: $size\r\nConnection: close\r\n\r\n".toByteArray())
        if (head[0].contains("/releases")) { asked += "lista " + header("User-Agent"); val b = feed.toByteArray(); top(status, b.size); out.write(b); return }
        val from = header("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0; asked += "apk $from"
        val end = minOf(body.size, cuts.removeFirstOrNull()?.let { from + it } ?: body.size); top(if (from > 0) 206 else 200, body.size - from)
        var i = from; while (i < end) { val n = minOf(65536, end - i); out.write(body, i, n); out.flush(); i += n; if (slow > 0) Thread.sleep(slow) }
    }
    @After fun fin() { server.close(); speak(Tongue.ENGLISH) }

    private fun settle(ms: Long, until: () -> Boolean) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end && !until()) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5) } }
    private fun updater(now: String = "1.9") = Updater(Hub(app), home + "releases", home, now) { Exit({ it.openConnection() as HttpURLConnection }) }
    private fun Updater.wait(until: (Updating?) -> Boolean): Updating? { settle(15_000) { until(flow.value) }; return flow.value.also { assertTrue("se queda en $it", until(it)) } }
    private fun Updater.found(): Edition { next(); return (wait { it is Updating.Fresh } as Updating.Fresh).edition }
    private val saved get() = File(app.cacheDir, "update/alpha-1.10.apk")

    @Test fun cualVaDespues() {
        assertTrue(later("1.10", "1.9")); assertTrue(later("2.0", "1.10.3")); assertTrue(later("v1.9.1", "1.9")); assertTrue(later("1.4.1", "1.4"))
        assertFalse(later("1.9", "1.9")); assertFalse(later("1.9.0", "1.9")); assertFalse(later("1.8", "1.9")); assertFalse(later("1.9-beta", "1.9")); assertFalse(later("", "1.9"))
    }

    /** Lo que hay publicado de verdad: un borrador sin archivo delante, y la última con el suyo. */
    @Test fun queSeOfrece() {
        fun best(vararg e: String) = newest("[${e.joinToString(",")}]", home)?.name
        assertEquals("1.6", best(entry("v1.8", null, draft = true), entry("v1.6"), entry("v1.5.1")))
        assertEquals("1.10", best(entry("v1.9"), entry("v1.10"), entry("v1.2")))
        // Publicada sin el archivo, de prueba, o con el archivo en otra parte: como si no estuviera.
        assertEquals("1.9", best(entry("v2.0", null), entry("v2.1", pre = true), entry("v2.2", at = "https://example.com/"), entry("v2.3", "a.zip"), entry("ultima"), entry("v1.9")))
        assertNull(best()); assertNull(newest("[${entry("v3", digest = null)}]", home)!!.digest); assertEquals(sha(apk), newest("[${entry("v3")}]", home)!!.digest)
    }

    /** La respuesta de GitHub tal cual llega, guardada en un archivo (RELEASES=archivo). */
    @Test fun loPublicado() {
        val f = System.getenv("RELEASES"); org.junit.Assume.assumeTrue(f != null)
        val e = newest(File(f!!).readText(), Updater.HOME)!!; println("publicada $e"); assertTrue(e.size > 5_000_000); assertEquals(64, e.digest!!.length); assertFalse(later(e.name, BuildConfig.VERSION_NAME))
    }

    @Test fun yaEsLaUltima() {
        feed = "[${entry("v1.9")},${entry("v1.6")}]"; val u = updater(); assertNull(u.flow.value)
        u.near(true); u.next(); u.wait { it == Updating.Latest }; assertEquals(listOf("lista Alpha-Reimagined"), asked.toList())
        // Se puede volver a mirar, y al salir de Ajustes la fila se queda como al principio.
        feed = "[${entry("v1.10")}]"; assertEquals("1.10", u.found().name); u.near(false); assertTrue(u.flow.value is Updating.Fresh)
        feed = "[]"; val v = updater(); v.next(); v.wait { it == Updating.Latest }; v.near(false); assertNull(v.flow.value)
    }

    @Test fun seDescargaAunqueSeCorte() {
        feed = "[${entry("v1.10")}]"; val u = updater(); u.found(); cuts += listOf(700_000, 900_000)
        u.next(); u.wait { it is Updating.Ready }
        assertArrayEquals(apk, saved.readBytes()); val from = asked.filter { it.startsWith("apk") }.map { it.drop(4).toInt() }; assertEquals("$from", 3, from.size); assertEquals(0, from[0]); assertTrue("$from", from[1] in 1..700_000 && from[2] > from[1])
        // Al abrir la app ya actualizada, el archivo sobra.
        updater("1.10"); settle(3000) { !saved.exists() }; assertFalse(saved.exists())
    }

    @Test fun parar() {
        feed = "[${entry("v1.10")}]"; val u = updater(); u.found(); slow = 60
        u.next(); u.wait { it is Updating.Loading && it.done > 300_000 }; u.stop(); assertTrue(u.flow.value is Updating.Fresh); settle(400) { false }; assertTrue(u.flow.value is Updating.Fresh); assertFalse(saved.exists())
        slow = 0; u.next(); u.wait { it is Updating.Ready }; assertArrayEquals(apk, saved.readBytes()); assertTrue(asked.last(), asked.last() != "apk 0")
    }

    @Test fun loQueNoVale() {
        // Llega entera, pero no es la que dice GitHub: se tira.
        feed = "[${entry("v1.10")}]"; body = apk.copyOf().also { it[1_000_000] = (it[1_000_000] + 1).toByte() }; val u = updater(); u.near(true); val e = u.found()
        u.next(); assertEquals(Updating.Failed(say.updateDamaged, e), u.wait { it is Updating.Failed }); assertFalse(saved.exists()); assertEquals(0, File(app.cacheDir, "update").listFiles()!!.size)
        // Reintentar descarga de nuevo, sin volver a preguntar.
        body = apk; u.near(false); assertNull(u.flow.value); u.found(); u.next(); u.wait { it is Updating.Ready }
        status = 403; val v = updater(); v.next(); assertEquals(Updating.Failed(say.updateAway), v.wait { it is Updating.Failed }); status = 200; v.next(); v.wait { it is Updating.Fresh }
        val off = Updater(Hub(app), home + "releases", home, "1.9") { throw Told(say.updateOffline) }; off.next(); assertEquals(Updating.Failed(say.updateOffline), off.wait { it is Updating.Failed })
    }

    @Test fun seInstala() {
        feed = "[${entry("v1.10")}]"; val hub = Hub(app); val u = Updater(hub, home + "releases", home, "1.9") { Exit({ it.openConnection() as HttpURLConnection }) }
        val pi = app.packageManager.packageInstaller; u.near(true); val e = u.found(); u.next()
        u.wait { it is Updating.Installing }; settle(5000) { pi.mySessions.isNotEmpty() && Updater.mark(app).exists() }
        val s = pi.mySessions.single(); assertEquals(app.packageName, s.appPackageName); assertEquals("1.10", Updater.mark(app).readText())
        // Android pide permiso la primera vez: se abre su ventana.
        fun tell(status: Int, i: Intent? = null) = u.told(Intent(Updater.TOLD).putExtra(PackageInstaller.EXTRA_STATUS, status).apply { if (i != null) putExtra(Intent.EXTRA_INTENT, i) })
        tell(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirmar")); assertEquals("confirmar", Shadows.shadowOf(app).nextStartedActivity.action); assertTrue(u.flow.value is Updating.Installing)
        // Si se dice que no, sigue descargada y se puede repetir.
        tell(PackageInstaller.STATUS_FAILURE_ABORTED); assertEquals(Updating.Ready(e), u.flow.value); assertFalse(Updater.mark(app).exists()); assertTrue(saved.exists())
        u.next(); u.wait { it is Updating.Installing }; settle(5000) { Updater.mark(app).exists() }; assertEquals(1, pi.mySessions.size)
        tell(PackageInstaller.STATUS_FAILURE_BLOCKED); assertEquals(Updating.Failed(say.updateBlocked, e), u.flow.value); assertTrue(saved.exists())
    }

    /** La versión nueva avisa una vez, y solo si la puso la propia app. */
    @Test fun avisaAlVolver() {
        val nm = Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)); val i = Intent(Intent.ACTION_MY_PACKAGE_REPLACED)
        UpdateReceiver().onReceive(app, i); assertEquals(0, nm.size())
        Updater.mark(app).writeText("0.1"); UpdateReceiver().onReceive(app, i); assertEquals(0, nm.size())
        Updater.mark(app).writeText(BuildConfig.VERSION_NAME); UpdateReceiver().onReceive(app, i); assertEquals(1, nm.size()); assertFalse(Updater.mark(app).exists())
        assertEquals(say.updated(BuildConfig.VERSION_NAME), Shadows.shadowOf(nm.getNotification(Updater.NOTICE)).contentTitle.toString())
    }
}
