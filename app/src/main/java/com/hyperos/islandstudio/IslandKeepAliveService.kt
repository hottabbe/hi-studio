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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Держит процесс HI Studio в foreground.
 *
 * HyperOS 4 агрессивно замораживает фоновые процессы (`PolicyMaker: freeze_able`).
 * Из-за этого `NotificationListenerService` может получить `onNotificationPosted`
 * только через 10–20 секунд после исходного уведомления. Foreground-служба
 * не даёт системе заморозить процесс, поэтому перехват и публикация острова
 * происходят сразу.
 *
 * Стандартное уведомление остаётся тихим и минимальным; Live Update
 * использует отдельный тихий канал, так как IMPORTANCE_MIN не продвигается.
 */
class IslandKeepAliveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private val metrics by lazy { StudioTileMetrics(this) }
    private val contentIntent by lazy {
        PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    private var published: NotificationState? = null

    private data class NotificationState(
        val config: StudioNotificationConfig,
        val values: Map<StudioTileMetric, String> = emptyMap(),
        val promoted: Boolean = false,
        val localeTag: String = activeAppLocale.toLanguageTag()
    )

    override fun onCreate() {
        super.onCreate()
        val settings = IslandPreferences.settings.value
        publish(NotificationState(settings.ongoingNotification))
        if (!settings.enabled) {
            stopSelf()
            return
        }
        scope.launch {
            IslandPreferences.settings
                .map { it.ongoingNotification to it.language }
                .distinctUntilChanged()
                .collectLatest { (config, _) ->
                    val requested = config.visibleRows.flatten().map { it.metric }.toSet()
                    do {
                        val values = if (requested.isEmpty()) emptyMap() else
                            withContext(Dispatchers.IO) { metrics.read(requested) }
                        publish(NotificationState(config, values, canPromote(config)))
                        if (requested.isEmpty() && !config.liveUpdate) break
                        delay(15_000)
                    } while (true)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun canPromote(config: StudioNotificationConfig): Boolean {
        if (!config.liveUpdate || !LiveUpdates.isPromotionAvailable(this)) return false
        ensureChannel(promoted = true)
        return (manager.getNotificationChannel(LIVE_CHANNEL_ID)?.importance ?: NotificationManager.IMPORTANCE_NONE) >=
            NotificationManager.IMPORTANCE_LOW
    }

    private fun ensureChannel(promoted: Boolean) {
        val channelId = if (promoted) LIVE_CHANNEL_ID else CHANNEL_ID
        if (manager.getNotificationChannel(channelId) != null) return
        val channel = if (promoted) NotificationChannel(channelId, "HI Studio · Live Update", NotificationManager.IMPORTANCE_LOW)
        else NotificationChannel(channelId, "HI Studio (фоновая служба)", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Не даёт HyperOS замораживать перехват уведомлений"
        }
        channel.setShowBadge(false)
        channel.enableVibration(false)
        channel.setSound(null, null)
        manager.createNotificationChannel(channel)
    }

    private fun publish(state: NotificationState) {
        if (state == published) return
        ensureChannel(state.promoted)
        val channelId = if (state.promoted) LIVE_CHANNEL_ID else CHANNEL_ID
        val rows = state.config.visibleRows
        val tiles = rows.flatten()
        val status = if (activeAppLocale.language == "en") "Notification listener is active" else "Перехват уведомлений активен"
        val summary = rows.mapNotNull { row ->
            row.takeIf { it.isNotEmpty() }?.joinToString("  ·  ") { tile ->
                "${tile.metric.title(this)}: ${state.values[tile.metric] ?: "—"}"
            }
        }
        val builder = Notification.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(summary.firstOrNull() ?: status)
            .setCategory(Notification.CATEGORY_STATUS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)

        if (state.promoted && Build.VERSION.SDK_INT >= 36 &&
            Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
            builder.setRequestPromotedOngoing(true)
            builder.setShortCriticalText(tiles.firstOrNull()?.let { state.values[it.metric] }
                ?.takeUnless { it.isBlank() || it == "—" }?.take(7) ?: "HI")
            if (summary.isNotEmpty()) builder.setStyle(Notification.BigTextStyle().bigText(summary.joinToString("\n")))
        } else if (tiles.isNotEmpty()) {
            builder.setCustomContentView(studioNotificationViews(this, rows, state.values, expanded = false))
            builder.setCustomBigContentView(studioNotificationViews(this, rows, state.values, expanded = true))
        }
        if (state.promoted || tiles.isEmpty()) builder.setContentIntent(contentIntent)

        val notification = builder.build()
        if (published?.promoted == state.promoted) {
            manager.notify(NOTIFICATION_ID, notification)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        published = state
    }

    companion object {
        private const val CHANNEL_ID = "hyperos_island_keepalive"
        private const val LIVE_CHANNEL_ID = "hyperos_island_keepalive_live"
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
