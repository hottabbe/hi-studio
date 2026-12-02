package com.hyperos.islandstudio

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat

internal const val LOCKSCREEN_MASK = "******"
internal const val EXTRA_PROTECTED_ISLAND = "com.hyperos.islandstudio.PROTECTED_ISLAND"

internal fun Notification.Builder.setIslandVisibility(context: Context, channelId: String, protected: Boolean): Notification.Builder {
    if (!protected) return setVisibility(Notification.VISIBILITY_PUBLIC)
    return setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(Notification.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_island_notification)
        .setContentTitle("Уведомление")
        .setContentText(LOCKSCREEN_MASK)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .build())
}

internal fun IslandAutomationRule.maskedForLockscreen(): IslandAutomationRule = copy(
    visual = visual.copy(
        bigLeftFrontTitleTemplate = "Уведомление",
        bigLeftTitleTemplate = "Уведомление",
        bigLeftContentTemplate = "",
        bigRightZoneType = BigIslandRightZoneType.TEXT_PAIR,
        bigRightTitleTemplate = LOCKSCREEN_MASK,
        bigRightContentTemplate = "",
        smallIslandTextTemplate = LOCKSCREEN_MASK,
        smallIslandLabelTemplate = "",
        smallIslandIconSource = IslandIconSource.SOURCE_APP_ICON,
        bigLeftIconSource = IslandIconSource.SOURCE_APP_ICON,
        bigRightIconSource = IslandIconSource.NONE,
        expandedTitleTemplate = "Уведомление",
        expandedContentTemplate = LOCKSCREEN_MASK,
        hintBadgeTitleTemplate = "",
        tickerTextTemplate = LOCKSCREEN_MASK,
        aodTitleTemplate = LOCKSCREEN_MASK,
        showProgressInIsland = false,
        animatedHourglass = false,
        useMediaSessionIsland = false,
        businessScene = IslandBusinessScene.CUSTOM,
        liveUpdateMode = LiveUpdateMode.OFF,
        useRawJsonOverride = false,
        actionMode = CustomActionType.NONE,
        nativeOptions = IslandNativeOptions()
    )
)

/** Replaces the Focus payload too: SystemUI can read vendor extras independently of publicVersion. */
internal object IslandPrivacy {
    private data class Publication(
        val rule: IslandAutomationRule,
        val event: TriggerEventContext,
        val publishedAt: Long,
        val expiresAt: Long?,
        val masked: Boolean
    )

    // Accessed on the app main thread, including lock broadcasts and notification callbacks.
    private val protected = mutableMapOf<Int, Publication>()
    private var screenOff = false

    fun register(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // A restarted process cannot restore the source data for old protected islands.
        manager.activeNotifications.filter { it.notification.extras.getBoolean(EXTRA_PROTECTED_ISLAND) }
            .forEach { manager.cancel(it.id) }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                screenOff = intent.action == Intent.ACTION_SCREEN_OFF
                refresh(context)
            }
        }, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun isLocked(context: Context): Boolean = screenOff ||
        !context.getSystemService(PowerManager::class.java).isInteractive ||
        context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun forget(id: Int) { protected.remove(id) }

    fun publish(context: Context, id: Int, rule: IslandAutomationRule, event: TriggerEventContext): String {
        val now = SystemClock.elapsedRealtime()
        val masked = rule.visual.hideOnLockscreen && isLocked(context)
        val json = send(context, id, rule, event, masked)
        if (rule.visual.hideOnLockscreen) {
            val expiresAt = if (event.sourceType == TriggerSourceType.BATTERY_CHARGING || rule.visual.isMediaIsland) null
                else now + rule.visual.notificationTimeoutMinutes.coerceIn(1, 720) * 60_000L
            protected[id] = Publication(rule, event, now, expiresAt, masked)
        } else forget(id)
        return json
    }

    private fun send(context: Context, id: Int, rule: IslandAutomationRule, event: TriggerEventContext,
                     masked: Boolean, timeoutMillis: Long? = null): String {
        val shownRule = if (masked) rule.maskedForLockscreen() else rule
        val shownEvent = if (masked) TriggerEventContext(sourceType = event.sourceType,
            suppressIslandAlert = event.suppressIslandAlert) else event
        return HyperIslandPayloadBuilder.postIslandNotification(context, id, shownRule, shownEvent, timeoutMillis)
    }

    private fun refresh(context: Context) {
        if (protected.isEmpty()) return
        val locked = isLocked(context)
        val activeIds = context.getSystemService(NotificationManager::class.java).activeNotifications.map { it.id }.toSet()
        val now = SystemClock.elapsedRealtime()
        protected.toMap().forEach { (id, publication) ->
            val remaining = publication.expiresAt?.minus(now)
            if (id !in activeIds || (remaining != null && remaining <= 0)) {
                forget(id)
                return@forEach
            }
            if (locked == publication.masked) return@forEach
            val event = publication.event
            val seconds = if (!event.timerPaused && event.timerRemainingSeconds > 0) {
                (event.timerRemainingSeconds - (now - publication.publishedAt) / 1000).toInt().coerceAtLeast(0)
            } else event.timerRemainingSeconds
            runCatching {
                send(context, id, publication.rule, event.copy(
                    timerRemainingSeconds = seconds, suppressIslandAlert = true
                ), locked, remaining)
            }.onSuccess {
                protected[id] = publication.copy(masked = locked)
                IslandFileLog.record(context, if (locked) "island_masked" else "island_unmasked",
                    event.sourceType, publication.rule.id)
            }.onFailure {
                IslandLifecycle.dismiss(context, id)
                IslandFileLog.record(context, "privacy_refresh_error", event.sourceType, publication.rule.id)
            }
        }
    }
}
