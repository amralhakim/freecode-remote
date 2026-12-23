package dev.freecode.remote

import android.app.*
import android.content.Intent

class StreamService : Service() {
    override fun onBind(intent: Intent) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = "terminal"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(
                    channel,
                    "Session streaming",
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        val back =
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startForeground(
            8,
            Notification.Builder(this, channel)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("Freecode Remote")
                .setContentText("Terminal streaming active")
                .setContentIntent(
                    PendingIntent.getActivity(this, 0, back, PendingIntent.FLAG_IMMUTABLE)
                )
                .setOngoing(true)
                .build(),
        )
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
    }
}
