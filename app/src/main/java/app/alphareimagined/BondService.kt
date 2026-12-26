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
import app.alphareimagined.core.say
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Mantiene viva la ubicación compartida con la cámara mientras el móvil va en el bolsillo. */
class BondService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hub = (application as App).hub
        val types = if (Build.VERSION.SDK_INT < 29) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        try { ServiceCompat.startForeground(this, ID, build(hub, hub.bond.tie.value), types) } catch (e: Exception) { app.alphareimagined.core.Trace.add("Location service: ${e.message}"); stopSelf(); return START_NOT_STICKY }
        if (intent?.action == STOP) { hub.bond.geotag(false); stopSelf(); return START_NOT_STICKY }
        if (watching) return START_NOT_STICKY
        watching = true
        scope.launch { hub.bond.tie.map { it.on to (it.sent > 0) }.distinctUntilChanged().collect { getSystemService(NotificationManager::class.java).notify(ID, build(hub, hub.bond.tie.value)) } }
        return START_NOT_STICKY
    }

    override fun onDestroy() { scope.cancel() }

    private fun build(hub: Hub, t: Tie): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("ubicacion", say.geotag, NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, BondService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "ubicacion").setSmallIcon(R.drawable.ic_mark).setColor(0xFFF0531C.toInt()).setContentIntent(open).setOngoing(true).setSilent(true)
            .setContentTitle(if (t.sent > 0) say.geotagOn(hub.prefs.now.blue?.name ?: say.genericCamera) else say.geotagWaiting)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).addAction(0, say.stop, stop).build()
    }

    private companion object { const val ID = 3; const val STOP = "app.alphareimagined.STOP_LOCATION" }
}
