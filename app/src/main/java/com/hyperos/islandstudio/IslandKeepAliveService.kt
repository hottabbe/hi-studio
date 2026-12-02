package com.hyperos.islandstudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Держит процесс HI Studio в foreground.
 *
 * HyperOS 4 агрессивно замораживает фоновые процессы (`PolicyMaker: freeze_able`).
 * Из-за этого `NotificationListenerService` может получить `onNotificationPosted`
 * только через 10–20 секунд после исходного уведомления. Foreground-служба
 * не даёт системе заморозить процесс, поэтому перехват и публикация острова
 * происходят сразу.
 *
 * Уведомление службы намеренно минимальное: IMPORTANCE_MIN, без звука и вибрации.
 */
class IslandKeepAliveService : Service() {

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        if (!IslandPreferences.settings.value.enabled) stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "HI Studio (фоновая служба)",
                    NotificationManager.IMPORTANCE_MIN
                ).apply {
                    description = "Не даёт HyperOS замораживать перехват уведомлений"
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
            )
        }

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Перехват уведомлений активен")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "hyperos_island_keepalive"
        private const val NOTIFICATION_ID = 0x4A11

        fun start(context: Context) {
            if (!IslandPreferences.settings.value.enabled) return
            val intent = Intent(context, IslandKeepAliveService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
                // Android 12+ может запретить старт из фона; тогда служба
                // запустится при следующем открытии приложения.
            }
        }
    }
}
