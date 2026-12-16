package com.mo.videodl

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** خدمة بسيطة بتخلي التحميل شغال والتطبيق في الخلفية، وبتعرض إشعار بالتقدم. */
class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels(this)
        startForeground(
            NOTIF_ID,
            buildProgress(this, "جاري التحميل...", -1),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        return START_NOT_STICKY
    }

    companion object {
        private const val CH_PROGRESS = "progress"
        private const val CH_DONE = "done"
        private const val NOTIF_ID = 1
        private const val DONE_ID = 2

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
            } catch (e: Exception) {
                // ignore
            }
        }

        fun stop(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, DownloadService::class.java))
            } catch (e: Exception) {
                // ignore
            }
        }

        fun update(ctx: Context, text: String, pct: Int) {
            try {
                manager(ctx).notify(NOTIF_ID, buildProgress(ctx, text, pct))
            } catch (e: Exception) {
                // ignore
            }
        }

        fun done(ctx: Context, text: String) {
            try {
                ensureChannels(ctx)
                val n = NotificationCompat.Builder(ctx, CH_DONE)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("محمل الفيديوهات")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(openApp(ctx))
                    .build()
                manager(ctx).notify(DONE_ID, n)
            } catch (e: Exception) {
                // ignore
            }
        }

        private fun manager(ctx: Context): NotificationManager =
            ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        private fun ensureChannels(ctx: Context) {
            val m = manager(ctx)
            m.createNotificationChannel(
                NotificationChannel(CH_PROGRESS, "التحميلات الجارية", NotificationManager.IMPORTANCE_LOW)
            )
            m.createNotificationChannel(
                NotificationChannel(CH_DONE, "التحميلات المكتملة", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }

        private fun openApp(ctx: Context): PendingIntent {
            val i = Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(
                ctx, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        private fun buildProgress(ctx: Context, text: String, pct: Int): Notification {
            val b = NotificationCompat.Builder(ctx, CH_PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("محمل الفيديوهات")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openApp(ctx))
            if (pct in 0..100) b.setProgress(100, pct, false) else b.setProgress(0, 0, true)
            return b.build()
        }
    }
}
