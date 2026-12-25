package app.alphareimagined

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.alphareimagined.core.Link
import app.alphareimagined.ui.eta
import app.alphareimagined.ui.speedText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Mantiene viva la descarga con la app cerrada y enseña el progreso en la notificación. */
class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var cpu: PowerManager.WakeLock? = null
    private var radio: WifiManager.WifiLock? = null
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hub = (application as App).hub
        if (intent?.action == STOP) hub.transfers.stop()
        val now = hub.transfers.flow.value
        ServiceCompat.startForeground(this, ID, build(now), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (now == null || !now.active) { quit(); return START_NOT_STICKY }
        if (watching) return START_NOT_STICKY
        watching = true
        cpu = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alpha:copia").apply { acquire(3 * 60 * 60 * 1000L) }
        if (now.link == Link.WIFI) radio = hub.wifi.lock().apply { acquire() }
        scope.launch {
            val nm = getSystemService(NotificationManager::class.java)
            hub.transfers.flow.collect { t ->
                if (t == null || !t.active) {
                    quit()
                    if (t != null) nm.notify(ID_DONE, done(t))
                } else {
                    nm.notify(ID, build(t))
                    delay(500)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun quit() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        cpu?.takeIf { it.isHeld }?.release()
        radio?.takeIf { it.isHeld }?.release()
    }

    private fun base(channel: String, name: String, importance: Int): NotificationCompat.Builder {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(channel, name, importance))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, channel).setSmallIcon(R.drawable.ic_mark).setColor(0xFFF0531C.toInt()).setContentIntent(open)
    }

    private fun build(t: Transfer?): Notification = base("copia", "Descarga en curso", NotificationManager.IMPORTANCE_LOW).apply {
        setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_PROGRESS)
        setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (t == null) { setContentTitle("Preparando"); return@apply }
        setContentTitle("${t.index + 1} de ${t.items.size}")
        setContentText(when (t.state) {
            Transfer.State.RECONNECTING -> "Reconectando con la cámara"
            Transfer.State.STOPPING -> "Terminando el archivo en curso"
            else -> listOfNotNull(speedText(t.speed), t.secondsLeft?.let(::eta)).joinToString(", ")
        })
        setProgress(1000, (t.fraction * 1000).toInt(), false)
        val stop = PendingIntent.getService(this@TransferService, 1, Intent(this@TransferService, TransferService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        addAction(0, "Parar", stop)
    }.build()

    private fun done(t: Transfer): Notification = base("fin", "Descarga terminada", NotificationManager.IMPORTANCE_DEFAULT)
        .setAutoCancel(true)
        .setContentTitle(if (t.saved.size == 1) "1 archivo en tu galería" else "${t.saved.size} archivos en tu galería")
        .setContentText(t.error ?: if (t.failed.isNotEmpty()) "${t.failed.size} no se han podido copiar" else "Todo copiado")
        .build()

    companion object {
        private const val ID = 1
        private const val ID_DONE = 2
        private const val STOP = "app.alphareimagined.STOP"
    }
}
