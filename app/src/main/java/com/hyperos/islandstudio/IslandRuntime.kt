package com.hyperos.islandstudio

import android.content.Context
import android.os.CountDownTimer
import android.app.NotificationManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun ruleNotificationId(ruleId: String): Int = ruleId.hashCode() or 0x40000000

/** Track the latest source per rule: an older notification must not dismiss its replacement. */
internal object IslandLifecycle {
    private data class Source(val key: String, val hadProgress: Boolean, val wasOngoing: Boolean)
    // Слушатель, broadcast-приёмник и Compose пишут с разных потоков.
    private val sources = java.util.concurrent.ConcurrentHashMap<Int, Source>()
    private val hiddenOriginals = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun remember(id: Int, event: TriggerEventContext) {
        event.notificationKey?.let { sources[id] = Source(it, event.isIndeterminate || event.progress >= 0, event.isOngoing) }
    }

    fun endedByUpdate(id: Int, event: TriggerEventContext): Boolean {
        val old = sources[id] ?: return false
        return old.key == event.notificationKey &&
            (event.isCompletedAction() ||
                (old.hadProgress && !event.isIndeterminate && event.progress < 0 && !event.isOngoing) ||
                (old.wasOngoing && !event.isOngoing && !event.isIndeterminate && event.progress < 0))
    }

    fun hideOriginal(key: String) { hiddenOriginals.add(key) }

    internal fun removedIds(key: String): List<Int> {
        if (hiddenOriginals.remove(key)) return emptyList()
        return sources.filterValues { it.key == key }.keys.toList()
    }

    fun removed(context: Context, key: String) {
        val ids = removedIds(key)
        ids.forEach { id ->
            val rule = IslandRuleRepository.rules.value.firstOrNull { ruleNotificationId(it.id) == id }
            if (rule?.visual?.dismissOnCompletion != false) dismiss(context, id)
        }
    }

    fun dismiss(context: Context, id: Int) {
        sources.remove(id)
        IslandCountdownTimers.cancel(id)
        IslandPrivacy.forget(id)
        TriggerEngine.forgetCharging(id)
        HyperIslandPayloadBuilder.forgetNotification(id)
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id)
    }

    fun dismissAll(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter {
            it.notification.channelId == HyperIslandPayloadBuilder.ISLAND_CHANNEL_ID ||
                it.notification.channelId == IslandMediaController.CHANNEL_ID
        }.forEach { dismiss(context, it.id) }
        IslandCountdownTimers.cancelAll()
        TriggerEngine.resetPublicationState()
    }
}

/** Invalid user JSON / revoked permission must not stop other rules or the listener. */
internal fun postIslandSafely(
    context: Context, notificationId: Int, rule: IslandAutomationRule, ctx: TriggerEventContext,
    logSuccess: Boolean = true
): String? {
    if (!IslandPreferences.settings.value.enabled) return null
    return try {
        IslandPrivacy.publish(context, notificationId, rule, ctx).also {
            if (logSuccess) IslandFileLog.record(context, "island_published", ctx.sourceType, rule.id)
        }
    } catch (error: Exception) {
        IslandFileLog.record(context, "island_publish_error", ctx.sourceType, rule.id)
        val message = if (rule.visual.hideOnLockscreen) error.javaClass.simpleName
            else error.message ?: error.javaClass.simpleName
        IslandRuleRepository.appendLog(IslandEventLog(
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
            rule.name, ctx.sourceType.title, "${tr("Ошибка отправки")}: $message", "",
            status = IslandEventStatus.FAILED,
            details = IslandEventDetails(
                sourceType = ctx.sourceType,
                // Для защищённого правила message — только имя класса исключения,
                // поэтому причина безопасна, а содержимое уведомления не пишется.
                reason = "${tr("Ошибка отправки")}: $message"
            )
        ))
        null
    }
}

/** App-process timer. Uses elapsedRealtime internally; not a persistent alarm. */
internal object IslandCountdownTimers {
    private data class Session(
        val context: Context, val duration: Int, val rule: IslandAutomationRule,
        var remainingMillis: Long, var deadline: Long = 0L,
        var paused: Boolean = false, var timer: CountDownTimer? = null
    )
    private val timers = java.util.concurrent.ConcurrentHashMap<Int, Session>()

    fun cancel(notificationId: Int) {
        timers.remove(notificationId)?.timer?.cancel()
    }

    fun cancelAll() { timers.keys.toList().forEach(::cancel) }

    fun start(
        context: Context, durationSeconds: Int, rule: IslandAutomationRule,
        id: Int = ruleNotificationId(rule.id)
    ) {
        if (!IslandPreferences.settings.value.enabled) return
        val duration = durationSeconds.coerceIn(5, 86400)
        cancel(id)
        val runningRule = rule.copy(visual = rule.visual.copy(
            notificationTimeoutMinutes = maxOf(rule.visual.notificationTimeoutMinutes, (duration + 59) / 60 + 1),
            islandTimeoutSeconds = maxOf(rule.visual.islandTimeoutSeconds, duration),
            updatable = true, enableFloat = false
        ))
        val session = Session(context.applicationContext, duration, runningRule, duration * 1000L)
        timers[id] = session
        schedule(id, session)
    }

    fun toggle(context: Context, id: Int) {
        val session = timers[id] ?: run {
            // Process was restarted: don't leave a non-functional timer notification.
            IslandLifecycle.dismiss(context, id)
            return
        }
        if (session.paused) {
            session.paused = false
            schedule(id, session)
        } else {
            session.remainingMillis = (session.deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0)
            session.timer?.cancel()
            session.paused = true
            publish(id, session)
        }
    }

    private fun publish(id: Int, session: Session, update: Boolean = false): Boolean {
        val seconds = ((session.remainingMillis + 999) / 1000).toInt()
        val event = timerEvent(session.duration, seconds).copy(timerPaused = session.paused,
            timerUpdatedByStudio = true,
            suppressIslandAlert = update,
            title = if (session.paused) "Таймер на паузе" else "Таймер: ${formatTimer(seconds)}",
            text = if (session.paused) "Продолжите, когда будете готовы" else "Идёт обратный отсчёт")
        return postIslandSafely(session.context, id, session.rule, event, logSuccess = !update) != null
    }

    private fun schedule(id: Int, session: Session) {
        session.deadline = android.os.SystemClock.elapsedRealtime() + session.remainingMillis
        if (!publish(id, session)) { cancel(id); return }
        val timer = object : CountDownTimer(session.remainingMillis, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                if (timers[id] !== session || session.paused) return
                val remaining = (session.deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0)
                val secondChanged = (remaining + 999) / 1000 != (session.remainingMillis + 999) / 1000
                session.remainingMillis = remaining
                if (secondChanged && remaining > 0 &&
                    session.context.getSystemService(android.os.PowerManager::class.java).isInteractive &&
                    (!session.rule.visual.hideOnLockscreen || !IslandPrivacy.isLocked(session.context))
                ) {
                    if (!publish(id, session, update = true)) IslandLifecycle.dismiss(session.context, id)
                }
            }

            override fun onFinish() {
                if (!timers.remove(id, session)) return
                if (session.rule.visual.dismissOnCompletion) {
                    IslandLifecycle.dismiss(session.context, id)
                    return
                }
                val finished = session.rule.copy(visual = session.rule.visual.copy(
                    updatable = false, reopenAfterCancel = false, notificationTimeoutMinutes = 5,
                    customActionButtonLabel = "Закрыть"
                ))
                postIslandSafely(session.context, id, finished, timerEvent(session.duration, 0)
                    .copy(timerUpdatedByStudio = true))
            }
        }
        session.timer = timer
        timer.start()
    }
}
