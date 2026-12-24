package app.coconut

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager

/** Keeps the process alive while a terminal is open or something is downloading, and only then. */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Running", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val text = when {
            terminals == 1 -> "1 terminal open"
            terminals > 1 -> "$terminals terminals open"
            else -> "Downloading"
        }
        startForeground(1, Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle("Coconut")
            .setContentText(text).setContentIntent(open).setOngoing(true).build())
        // Downloads always need the processor; terminals only if the user asked.
        val hold = jobs > 0 || (application as CoconutApp).stayAwake
        if (hold && !lock.isHeld) lock.acquire() else if (!hold && lock.isHeld) lock.release()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (lock.isHeld) lock.release()
        super.onDestroy()
    }

    private val lock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "coconut:work").apply { setReferenceCounted(false) }
    }

    companion object {
        private const val CHANNEL = "running"
        private var terminals = 0
        private var jobs = 0

        fun update(context: Context, terminals: Int = this.terminals, jobs: Int = 0) {
            this.terminals = terminals
            this.jobs += jobs
            val intent = Intent(context, KeepAliveService::class.java)
            if (this.terminals + this.jobs > 0) context.startForegroundService(intent) else context.stopService(intent)
        }
    }
}
