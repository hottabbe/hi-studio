package com.hyperos.islandstudio

import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android Live Updates (Android 16 QPR2+). На HyperOS SystemUI сам
 * превращает promoted-уведомление в чип и остров, если включена поддержка.
 *
 * Плагин `miui.systemui.plugin` 18.x делает это в
 * `PromotedNotificationParamUtils.isNotificationPromotedOngoing()` и
 * `updatePromotedNotificationBundle()`: он читает `android.shortCriticalText`,
 * заголовок/текст и smallIcon, после чего генерирует `miui.focus.param.custom`
 * и `miui.focus.pics` без участия приложения.
 *
 * Поэтому на OS4 достаточно объявить `POST_PROMOTED_NOTIFICATIONS` и вызвать
 * `setRequestPromotedOngoing(true)` + `setShortCriticalText(...)`.
 */
internal object LiveUpdates {

    @Volatile private var legacyIslandSupport: Boolean? = null

    fun isSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 37) return true
        if (Build.VERSION.SDK_INT < 36 || Build.VERSION.SDK_INT_FULL < Build.VERSION_CODES_FULL.BAKLAVA_1) return false
        return legacyIslandSupport ?: runCatching {
            context.packageManager.getApplicationInfo("com.android.systemui", PackageManager.GET_META_DATA)
                .metaData?.getBoolean("miui.island_support_liveupdate", false) == true
        }.getOrDefault(false).also { legacyIslandSupport = it }
    }

    /** Максимальная длина текста чипа: система показывает его целиком до 7 символов. */
    private const val MAX_SHORT_TEXT = 7

    @Volatile private var promotionCheckedAt = 0L
    @Volatile private var promotionAvailable = false

    fun isPromotionAvailable(context: Context, force: Boolean = false): Boolean {
        if (Build.VERSION.SDK_INT < 36 || !isSupported(context)) return false
        val now = android.os.SystemClock.elapsedRealtime()
        val maxAge = if (promotionAvailable) 60_000L else 5_000L
        if (!force && promotionCheckedAt != 0L && now - promotionCheckedAt < maxAge) return promotionAvailable
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val available = nm.canPostPromotedNotifications()
            promotionAvailable = available
            promotionCheckedAt = now
            available
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Нужно ли просить систему продвинуть уведомление.
     *
     * Медиа-остров публикуется через MediaStyle и не может быть Live Update,
     * поэтому для него всегда остаётся нативный медиа-путь.
     */
    fun shouldPromote(
        context: Context,
        visual: IslandVisualConfig
    ): Boolean {
        if (!isSupported(context)) return false
        if (visual.isMediaIsland) return false
        val wantsPromotion = visual.liveUpdateMode == LiveUpdateMode.ALWAYS
        if (!wantsPromotion) return false
        return isPromotionAvailable(context)
    }

    /**
     * Короткий текст для чипа. Пользовательский шаблон имеет приоритет;
     * иначе берётся то же значение, что и в малой капсуле острова.
     */
    fun shortText(
        visual: IslandVisualConfig,
        ctx: TriggerEventContext,
        presentation: IslandPresentation
    ): String {
        val rendered = if (visual.liveUpdateShortTextTemplate.isNotBlank()) {
            TemplateVariableEngine.render(visual.liveUpdateShortTextTemplate, ctx)
        } else {
            presentation.compactValue
        }
        return rendered
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .trim()
            .take(MAX_SHORT_TEXT)
            .ifBlank { ctx.title.replace(Regex("[\\r\\n\\t]+"), " ").trim().take(MAX_SHORT_TEXT) }
            .ifBlank { ctx.appName.take(MAX_SHORT_TEXT) }
    }

    /**
     * Применяет параметры Live Update к уже собранному Builder.
     * Вызывать до `build()`.
     */
    fun applyPromoted(
        builder: Notification.Builder,
        ctx: TriggerEventContext,
        shortText: String,
        cardStyle: LiveCardStyle = LiveCardStyle.AUTO,
        expandedContent: String = ctx.text
    ) {
        if (Build.VERSION.SDK_INT < 36 || Build.VERSION.SDK_INT_FULL < Build.VERSION_CODES_FULL.BAKLAVA_1) return
        try {
            builder.setRequestPromotedOngoing(true)
            // Live Update обязан быть ongoing. Пользователь всё равно может временно
            // убрать его из статус-бара; deleteIntent остаётся рабочим.
            builder.setOngoing(true)
            builder.setAutoCancel(false)
            builder.setOnlyAlertOnce(true)
            if (shortText.isNotBlank()) builder.setShortCriticalText(shortText)

            if (ctx.sourceType != TriggerSourceType.CUSTOM_TIMER) {
                val percent = ctx.progressPercent()
                if (ctx.isIndeterminate || percent != null) {
                    val progress = Notification.ProgressStyle()
                    if (ctx.isIndeterminate) progress.setProgressIndeterminate(true)
                    else progress.setProgress(percent ?: 0)
                    builder.setStyle(progress)
                } else when (cardStyle) {
                    LiveCardStyle.AUTO -> Unit
                    LiveCardStyle.SUMMARY -> builder.setStyle(Notification.BigTextStyle().bigText(expandedContent.lineSequence().firstOrNull().orEmpty()))
                    LiveCardStyle.LINES -> builder.setStyle(Notification.InboxStyle().apply {
                        expandedContent.lineSequence().filter(String::isNotBlank).take(5).forEach { addLine(it) }
                    })
                }
            } else if (ctx.timerRemainingSeconds >= 0) {
                if (ctx.timerPaused) {
                    // На паузе чип не должен продолжать обратный отсчёт.
                    builder.setUsesChronometer(false)
                    builder.setShowWhen(false)
                } else {
                    // Чип показывает живой обратный отсчёт, как системный таймер.
                    builder.setWhen(System.currentTimeMillis() + ctx.timerRemainingSeconds * 1000L)
                    builder.setUsesChronometer(true)
                    builder.setChronometerCountDown(true)
                    builder.setShowWhen(false)
                }
            }
        } catch (_: Throwable) {
            // Вендорская сборка может не знать Live Updates — остаётся обычный param_v2.
        }
    }
}
