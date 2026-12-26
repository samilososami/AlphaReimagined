package app.alphareimagined

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.alphareimagined.core.say
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Mantiene viva la app mientras ordena, aunque no se esté mirando. */
class TidyService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val flow = (application as App).hub.tidier.flow
        ServiceCompat.startForeground(this, ID, build(flow.value as? Tidying.Working), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (!watching) {
            watching = true
            scope.launch {
                val nm = getSystemService(NotificationManager::class.java)
                flow.collect { s -> if (s is Tidying.Working) { nm.notify(ID, build(s)); delay(700) } else { ServiceCompat.stopForeground(this@TidyService, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() } }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() = scope.cancel()

    private fun build(s: Tidying.Working?): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("orden", say.tidying, NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "orden").setSmallIcon(R.drawable.ic_mark).setColor(0xFFF0531C.toInt()).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).setContentTitle(say.tidying)
            .apply { if (s != null) { setContentText(say.of(s.done, s.total)); setProgress(s.total, s.done, false) } }.build()
    }

    private companion object { const val ID = 7 }
}
