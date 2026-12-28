package app.alphareimagined

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Mantiene viva la app mientras exporta un vídeo, aunque no se esté mirando. */
class LabService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val lab = (application as App).hub.lab
        // Sin ServiceCompat: recorta los tipos que no conoce, y con «ninguno» Android 15 cierra la app en el acto.
        val n = build(lab.state.value)
        val kinds = if (Build.VERSION.SDK_INT >= 35) listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (kinds.none { k -> runCatching { startForeground(ID, n, k) }.onFailure { Trace.add("Background service: ${it.javaClass.simpleName} ${it.message}") }.isSuccess }) { stopSelf(); return START_NOT_STICKY }
        if (!watching) {
            watching = true
            scope.launch {
                val nm = getSystemService(NotificationManager::class.java)
                lab.state.collect { s -> if (s is Bench.Printing || s is Bench.Thinning) { nm.notify(ID, build(s)); delay(700) } else { ServiceCompat.stopForeground(this@LabService, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() } }
            }
        }
        return START_NOT_STICKY
    }

    /** Android pone un límite de horas al día a este trabajo: si se llega, se deja como estaba. */
    override fun onTimeout(startId: Int, fgsType: Int) { (application as App).hub.lab.stop(); stopSelf() }

    override fun onDestroy() = scope.cancel()

    private fun build(s: Bench): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("revelado", say.luts, NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val at = when (s) { is Bench.Printing -> s.fraction; is Bench.Thinning -> s.fraction; else -> 0f }
        return NotificationCompat.Builder(this, "revelado").setSmallIcon(R.drawable.ic_mark).setColor(0xFFF0531C.toInt()).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentTitle(if (s is Bench.Thinning) say.thinning else say.exportingVideo).setProgress(100, (at * 100).toInt(), false).build()
    }

    private companion object { const val ID = 8 }
}
