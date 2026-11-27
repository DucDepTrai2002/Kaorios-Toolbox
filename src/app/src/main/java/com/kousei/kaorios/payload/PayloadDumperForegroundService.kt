package com.kousei.kaorios.payload

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kousei.kaorios.R
import java.util.concurrent.atomic.AtomicInteger

/**
 * Kênh + foreground riêng cho Payload Dumper: tiến trình parse/dump hiển thị trên thanh thông báo.
 */
class PayloadDumperForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        val n = buildBaseNotification(
            this,
            getString(R.string.payload_dumper),
            getString(R.string.payload_notification_idle)
        )
        startForeground(NOTIFICATION_ID, n)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }

    private fun buildBaseNotification(context: Context, title: String, text: String): android.app.Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_payload)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(context.getString(R.string.payload_notification_channel_name))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setProgress(0, 0, true)
        if (Build.VERSION.SDK_INT >= 34) {
            builder.setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        }
        addCancelActionTo(builder, context)
        return builder.build()
    }

    companion object {
        /** Đổi id kênh để nâng mức ưu tiên (LOW → DEFAULT) trên máy đã cài bản cũ. */
        const val CHANNEL_ID = "kaorios_payload_dumper_jobs"
        const val NOTIFICATION_ID = 71043
        private const val PI_REQUEST_CANCEL = 71044

        private val activeJobs = AtomicInteger(0)

        private fun cancelPendingIntent(context: Context): PendingIntent {
            val app = context.applicationContext
            val intent = Intent(app, PayloadDumperCancelReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PendingIntent.FLAG_IMMUTABLE
                } else {
                    0
                }
            return PendingIntent.getBroadcast(app, PI_REQUEST_CANCEL, intent, flags)
        }

        private fun addCancelActionTo(
            builder: NotificationCompat.Builder,
            context: Context
        ): NotificationCompat.Builder {
            return builder.addAction(
                0,
                context.getString(R.string.payload_notification_cancel_action),
                cancelPendingIntent(context)
            )
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing != null) return
            val ch = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.payload_notification_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            )
            ch.description = context.getString(R.string.payload_notification_channel_desc)
            ch.setShowBadge(true)
            nm.createNotificationChannel(ch)
        }

        fun acquire(context: Context) {
            val c = context.applicationContext
            ensureChannel(c)
            if (activeJobs.incrementAndGet() == 1) {
                ContextCompat.startForegroundService(
                    c,
                    Intent(c, PayloadDumperForegroundService::class.java)
                )
            }
        }

        fun release(context: Context) {
            val c = context.applicationContext
            val left = activeJobs.decrementAndGet()
            if (left <= 0) {
                activeJobs.set(0)
                c.stopService(Intent(c, PayloadDumperForegroundService::class.java))
            }
        }

        fun updateProgressNotification(
            context: Context,
            indeterminate: Boolean,
            title: String,
            text: String,
            progress: Int? = null,
            max: Int? = null
        ) {
            val c = context.applicationContext
            ensureChannel(c)
            val builder = NotificationCompat.Builder(c, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_payload)
                .setContentTitle(title)
                .setContentText(text)
                .setSubText(c.getString(R.string.payload_notification_channel_name))
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

            if (Build.VERSION.SDK_INT >= 34) {
                builder.setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            }

            when {
                indeterminate -> {
                    builder.setProgress(0, 0, true)
                    builder.setOngoing(true)
                }
                progress != null && max != null && max > 0 -> {
                    builder.setProgress(max, progress.coerceIn(0, max), false)
                    builder.setOngoing(progress < max)
                }
                else -> {
                    builder.setProgress(0, 0, false)
                    builder.setOngoing(false)
                }
            }
            addCancelActionTo(builder, c)
            NotificationManagerCompat.from(c).notify(NOTIFICATION_ID, builder.build())
        }
    }
}
