package live.squidcloud.app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder

/** Foreground keep-alive while uploads/backups are running (dataSync). */
class UploadKeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val active = intent?.getBooleanExtra(EXTRA_ACTIVE, true) ?: true
        if (!active) {
            runCatching { stopForeground(true) }
            stopSelf()
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Uploading to SquidCloud"
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0
        val detail = intent?.getStringExtra(EXTRA_DETAIL).orEmpty()
        val channelId = "squidcloud-uploads"
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm != null && nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(channelId, "Uploads", NotificationManager.IMPORTANCE_LOW)
                )
            }
            val notification = Notification.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle(title)
                .setContentText(detail)
                .setSubText(if (progress > 0) "$progress%" else null)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setProgress(100, progress.coerceIn(0, 100), false)
                .build()
            startForeground(9101, notification)
        } else {
            @Suppress("DEPRECATION")
            val notification = Notification.Builder(this)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle(title)
                .setContentText(detail)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setProgress(100, progress.coerceIn(0, 100), false)
                .build()
            startForeground(9101, notification)
        }
        return START_NOT_STICKY
    }

    companion object {
        const val ACTION_UPDATE = "live.squidcloud.app.UPLOAD_UPDATE"
        const val EXTRA_ACTIVE = "active"
        const val EXTRA_TITLE = "title"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_DETAIL = "detail"
    }
}
