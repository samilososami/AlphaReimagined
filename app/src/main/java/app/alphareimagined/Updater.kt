package app.alphareimagined

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.IntentCompat
import app.alphareimagined.core.Edition
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.explain
import app.alphareimagined.core.later
import app.alphareimagined.core.newest
import app.alphareimagined.core.say
import app.alphareimagined.data.Prefs
import app.alphareimagined.link.Exit
import app.alphareimagined.link.Internet
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface Updating {
    data object Checking : Updating
    data object Latest : Updating
    data class Fresh(val edition: Edition) : Updating
    data class Loading(val edition: Edition, val done: Long) : Updating { val fraction get() = if (edition.size > 0) (done / edition.size.toFloat()).coerceIn(0f, 1f) else 0f }
    /** Descargada y comprobada, a la espera de instalarse. */
    data class Ready(val edition: Edition) : Updating
    data class Installing(val edition: Edition) : Updating
    /** [edition] es lo que se estaba bajando, si se llegó a saber. */
    data class Failed(val why: String, val edition: Edition? = null) : Updating
}

/**
 * Actualiza la app con lo publicado en GitHub. Solo pregunta cuando se le pide. Android no admite el archivo si no está
 * firmado con la misma clave que la app instalada; aquí se comprueba además que ha llegado entero.
 */
class Updater(private val hub: Hub, private val feed: String = FEED, private val home: String = HOME, private val now: String = BuildConfig.VERSION_NAME, private val exit: (suspend () -> Exit)? = null) {
    private val app = hub.app
    private val state = MutableStateFlow<Updating?>(null)
    val flow: StateFlow<Updating?> = state
    private val dir = File(app.cacheDir, "update")
    private var job: Job? = null
    @Volatile private var line: HttpURLConnection? = null
    /** Si se está mirando. Instalar cierra la app: sin nadie delante, espera. */
    private var near = false
    private val busy get() = hub.transfers.active.value || hub.tidier.working || hub.lab.busy || hub.twofold.busy

    // Los de versiones que ya están puestas no hacen falta.
    init { thread(isDaemon = true) { dir.listFiles()?.forEach { if (!later(it.name.removePrefix("alpha-").removeSuffix(".apk"), now)) it.delete() } } }

    fun near(on: Boolean) {
        near = on
        if (!on && (state.value is Updating.Latest || state.value is Updating.Failed)) state.value = null
    }

    /** Lo que toca hacer ahora, que es siempre una sola cosa. */
    fun next() {
        when (val s = state.value) {
            null, Updating.Latest -> check()
            is Updating.Failed -> s.edition?.let(::load) ?: check()
            is Updating.Fresh -> load(s.edition)
            is Updating.Ready -> if (!busy) install(s.edition)
            // Se cerró la ventana de Android sin contestar: se le vuelve a preguntar.
            is Updating.Installing -> install(s.edition)
            Updating.Checking, is Updating.Loading -> {}
        }
    }

    fun stop() {
        val s = state.value as? Updating.Loading ?: return
        job?.cancel(); state.value = Updating.Fresh(s.edition)
        // Cortar la línea despierta a quien esté esperando datos.
        line?.let { hub.scope.launch(Dispatchers.IO) { runCatching { it.disconnect() } } }
    }

    private fun work(edition: Edition?, block: suspend CoroutineScope.(Exit) -> Unit) {
        val old = job
        job = hub.scope.launch(Dispatchers.IO) {
            // De uno en uno: dos a la vez escribirían en el mismo archivo.
            old?.cancelAndJoin()
            try {
                val e = exit?.invoke() ?: Internet(app).open()
                try { block(e) } finally { e.close() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Trace.add("Update: ${e.javaClass.simpleName} ${e.message}")
                if (isActive) state.value = Updating.Failed(e.explain(say.updateAway), edition)
            }
        }
    }

    private fun check() {
        state.value = Updating.Checking
        work(null) { e ->
            val c = e.dial(URL(feed)).apply { setRequestProperty("Accept", "application/vnd.github+json") }.plain()
            val text = try {
                if (c.responseCode != 200) throw IOException("GitHub answered ${c.responseCode}")
                c.inputStream.bufferedReader().use { it.readText() }
            } finally { c.disconnect() }
            val best = newest(text, home)
            Trace.add("Update: installed $now, published ${best?.name}")
            state.value = if (best != null && later(best.name, now)) Updating.Fresh(best) else Updating.Latest
        }
    }

    /** Lo justo para que GitHub conteste, sin contar qué móvil es. */
    private fun HttpURLConnection.plain() = apply { connectTimeout = 15_000; readTimeout = 20_000; setRequestProperty("User-Agent", "Alpha-Reimagined") }

    private fun file(e: Edition) = File(dir, "alpha-${e.name}.apk")

    private fun load(edition: Edition) {
        state.value = Updating.Loading(edition, 0)
        work(edition) { e ->
            val f = file(edition); val part = File(dir, "alpha-${edition.name}.part"); dir.mkdirs()
            if (!f.exists()) {
                if (dir.usableSpace < edition.size * 2 + (64L shl 20)) throw Told(say.phoneFull)
                var tries = 0
                while (part.length() < edition.size || edition.size <= 0) try {
                    fetch(e, edition, part); if (edition.size <= 0) break
                } catch (x: IOException) {
                    // Sigue por donde iba.
                    currentCoroutineContext().ensureActive(); if (x is Told || ++tries >= 4) throw x
                    Trace.add("Update: cut at ${part.length()} of ${edition.size}, ${x.message}"); delay(1500)
                }
                if (!whole(part, edition)) { part.delete(); throw Told(say.updateDamaged) }
                if (!part.renameTo(f)) throw IOException("not renamed")
            }
            ensureActive()
            Trace.add("Update: ${edition.name} downloaded, ${f.length()} bytes")
            state.value = Updating.Ready(edition)
            if (near && !busy) install(edition)
        }
    }

    private suspend fun fetch(e: Exit, edition: Edition, part: File) {
        val had = part.length()
        val c = e.dial(URL(edition.url)).plain().apply { if (had > 0) setRequestProperty("Range", "bytes=$had-") }
        try {
            line = c
            val on = c.responseCode == 206
            if (!on && c.responseCode != 200) { if (c.responseCode == 416) part.delete(); throw IOException("GitHub answered ${c.responseCode}") }
            FileOutputStream(part, on).use { out ->
                var n = if (on) had else 0L; var told = 0L; val b = ByteArray(1 shl 16)
                c.inputStream.use { i ->
                    while (true) {
                        val k = i.read(b); currentCoroutineContext().ensureActive(); if (k < 0) break
                        out.write(b, 0, k); n += k
                        if (edition.size in 1 until n) throw Told(say.updateDamaged).also { part.delete() }
                        val t = System.nanoTime(); if (t - told > 120_000_000) { told = t; (state.value as? Updating.Loading)?.let { s -> state.compareAndSet(s, Updating.Loading(edition, n)) } }
                    }
                }
            }
            if (edition.size > 0 && part.length() < edition.size) throw IOException("closed early")
        } finally { line = null; c.disconnect() }
    }

    private fun whole(f: File, e: Edition): Boolean {
        if (e.size > 0 && f.length() != e.size) return false
        val d = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 18)
        f.inputStream().use { i -> while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return e.digest == null || d.digest().joinToString("") { "%02x".format(it) } == e.digest
    }

    private fun install(edition: Edition) {
        state.value = Updating.Installing(edition)
        job = hub.scope.launch(Dispatchers.IO) {
            try {
                val pi = app.packageManager.packageInstaller
                for (s in pi.mySessions) runCatching { pi.abandonSession(s.sessionId) }
                val f = file(edition)
                val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName); setSize(f.length())
                    // Con el permiso ya dado, Android deja que una app se actualice a sí misma sin preguntar.
                    if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                })
                mark(app).writeText(edition.name)
                pi.openSession(id).use { s ->
                    s.openWrite("alpha", 0, f.length()).use { out -> f.inputStream().use { it.copyTo(out, 1 shl 18) }; s.fsync(out) }
                    s.commit(PendingIntent.getBroadcast(app, id, Intent(app, UpdateReceiver::class.java).setAction(TOLD), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Trace.add("Update: not installed, ${e.javaClass.simpleName} ${e.message}")
                state.value = Updating.Failed(e.explain(say.updateFailed), edition)
            }
        }
    }

    /** Lo que contesta Android. Si sale bien no hay respuesta que valga: la app ya se ha cerrado. */
    fun told(i: Intent) {
        val edition = (state.value as? Updating.Installing)?.edition
        val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val ask = IntentCompat.getParcelableExtra(i, Intent.EXTRA_INTENT, Intent::class.java) ?: return
            runCatching { app.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Trace.add("Update: ${it.message}") }
            return
        }
        Trace.add("Update: Android answered $status, ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        if (status == PackageInstaller.STATUS_SUCCESS || edition == null) return
        mark(app).delete()
        state.value = when (status) {
            // Se ha dicho que no: el archivo sigue ahí por si se cambia de idea.
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updating.Ready(edition)
            PackageInstaller.STATUS_FAILURE_BLOCKED -> Updating.Failed(say.updateBlocked, edition)
            PackageInstaller.STATUS_FAILURE_STORAGE -> Updating.Failed(say.phoneFull, edition)
            else -> { file(edition).delete(); Updating.Failed(say.updateFailed, edition) }
        }
    }

    companion object {
        const val FEED = "https://api.github.com/repos/samilososami/AlphaReimagined/releases?per_page=10"
        const val HOME = "https://github.com/samilososami/"
        const val TOLD = "app.alphareimagined.UPDATE"
        const val NOTICE = 9
        /** Queda escrito qué versión se estaba instalando, para que la nueva sepa que viene de aquí. */
        fun mark(c: Context) = File(c.filesDir, "updating")
        /** true, una sola vez, si esta es la versión que se estaba instalando. */
        fun arrived(c: Context): Boolean = mark(c).let { it.exists() && it.readText() == BuildConfig.VERSION_NAME && it.delete() }
    }
}

/** Recoge la respuesta de Android y, ya con la versión nueva puesta, avisa: la app se ha cerrado sola y hay que volver a abrirla. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Updater.TOLD) { (context.applicationContext as? App)?.hub?.updater?.told(intent); return }
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!Updater.arrived(context)) return
        // Trae consigo el idioma elegido.
        Prefs(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("version", say.updates, NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        runCatching { nm.notify(Updater.NOTICE, NotificationCompat.Builder(context, "version").setSmallIcon(R.drawable.ic_mark).setColor(0xFFF0531C.toInt()).setContentIntent(open).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).setContentTitle(say.updated(BuildConfig.VERSION_NAME)).setContentText(say.updatedNote).build()) }
    }
}
