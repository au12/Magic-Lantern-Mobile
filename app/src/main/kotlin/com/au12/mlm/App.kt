package com.au12.mlm

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class App : Application() {
    val record by lazy { Record(this) }
    val bench by lazy { Bench(this, record) }

    override fun onCreate() {
        super.onCreate()
        record.start()
    }
}

/** Keeps the app at work while a card is being written or copied, also when the screen is off. */
class WorkService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        try { startForeground(1, note(this, i?.getStringExtra("title") ?: "Working on the card", null), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) }
        catch (_: SecurityException) { stopSelf() } catch (_: IllegalStateException) { stopSelf() }
        if (i?.action == "stop") { awake?.let { if (it.isHeld) it.release() }; awake = null; stopSelf() }
        else if (awake == null) awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mlm:card").apply { setReferenceCounted(false); acquire(3 * 3600_000L) }
        return START_NOT_STICKY
    }
    /** The phone may switch its screen off, but not doze in the middle of a card. */
    private var awake: PowerManager.WakeLock? = null
    override fun onDestroy() { awake?.let { if (it.isHeld) it.release() }; super.onDestroy() }

    companion object {
        private var title = ""
        private var last = 0L

        private fun note(c: Context, title: String, p: Float?, text: String = "Leave the card in"): Notification {
            val m = c.getSystemService(NotificationManager::class.java)
            m.createNotificationChannel(NotificationChannel("work", "Work on a card", NotificationManager.IMPORTANCE_LOW))
            return NotificationCompat.Builder(c, "work").setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentText(text).setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                .setProgress(100, ((p ?: 0f) * 100).toInt(), p == null).build()
        }

        fun start(c: Context, title: String) {
            this.title = title
            try { c.startService(Intent(c, WorkService::class.java).putExtra("title", title)) } catch (_: IllegalStateException) {} catch (_: SecurityException) {}
        }
        fun progress(c: Context, p: Float?, text: String) {
            val now = System.currentTimeMillis(); if (now - last < 1000) return; last = now
            try { c.getSystemService(NotificationManager::class.java).notify(1, note(c, title, p, text)) } catch (_: SecurityException) {}
        }
        fun stop(c: Context) { try { c.startService(Intent(c, WorkService::class.java).setAction("stop")) } catch (_: IllegalStateException) {} }
    }
}
