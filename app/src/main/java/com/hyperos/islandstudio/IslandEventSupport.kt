package com.hyperos.islandstudio

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * groupValues[0] — весь матч. Для шаблонов {regex_1}/{regex_2} важны только
 * непустые захваченные группы: в альтернативах вида (\d+)|(\d+) заполняется
 * ровно одна из них, и пустая группа не должна сдвигать нумерацию.
 */
internal fun List<String>.regexValues(): List<String> =
    drop(1).filter { it.isNotBlank() }

internal fun TriggerEventContext.progressPercent(): Int? = when {
    isIndeterminate -> null
    progress >= 0 && progressMax > 0 -> (progress.toLong() * 100 / progressMax).coerceIn(0L, 100L).toInt()
    batteryLevel >= 0 -> batteryLevel.coerceIn(0, 100)
    else -> null
}

internal fun formatTimer(seconds: Int): String = if (seconds < 0) "" else
    String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)

internal fun validAccentColor(value: String): String =
    value.takeIf { Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(it) } ?: "#006EFF"

/** Цвет карточки: если пользователь задал некорректное значение, берём безопасный запасной. */
internal fun validColorOrDefault(value: String, fallback: String): String =
    value.takeIf { Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(it) } ?: fallback

internal fun IslandVisualConfig.compactValue(ctx: TriggerEventContext): String {
    if (ctx.timerRemainingSeconds >= 0) return formatTimer(ctx.timerRemainingSeconds)
    if (bigRightZoneType == BigIslandRightZoneType.TEXT_PAIR) {
        return TemplateVariableEngine.render(bigRightTitleTemplate, ctx)
            .ifBlank { TemplateVariableEngine.render(smallIslandTextTemplate, ctx) }
    }
    return TemplateVariableEngine.render(smallIslandTextTemplate, ctx)
        .ifBlank { TemplateVariableEngine.render(bigRightTitleTemplate, ctx) }
}

/** Parse first, then replace string values: quotes/newlines in events cannot break JSON. */
internal fun renderRawPayload(template: String, ctx: TriggerEventContext): String {
    val root = JSONObject(template)
    fun render(value: Any): Any = when (value) {
        is JSONObject -> value.apply {
            keys().asSequence().toList().forEach { key -> put(key, render(get(key))) }
        }
        is JSONArray -> value.apply {
            for (index in 0 until length()) put(index, render(get(index)))
        }
        is String -> TemplateVariableEngine.render(value, ctx)
        else -> value
    }
    val param = requireNotNull(root.optJSONObject("param_v2")) { "JSON должен содержать объект param_v2" }
    render(root)
    if (ctx.quietIslandUpdate) {
        param.put("islandFirstFloat", false)
        param.put("enableFloat", false)
        param.optJSONObject("param_island")?.put("islandOrder", false)
    }
    return root.toString()
}

internal fun timerEvent(durationSeconds: Int, secondsLeft: Int): TriggerEventContext {
    val duration = durationSeconds.coerceIn(5, 86400)
    val left = secondsLeft.coerceIn(0, duration)
    val formatted = formatTimer(left)
    return TriggerEventContext(
        sourceType = TriggerSourceType.CUSTOM_TIMER, appName = "Таймер",
        title = if (left == 0) "Таймер завершён" else "Таймер: $formatted",
        text = if (left == 0) "Время вышло" else "Осталось $formatted",
        progress = duration - left, progressMax = duration,
        timerRemainingSeconds = left, isOngoing = left > 0,
        // Совместимость со старыми шаблонами таймера; это не OTP.
        regexGroups = listOf(formatted, formatted)
    )
}

/** Same clock domain and milliseconds as DeskClock's timerWhen/timerSystemCurrent. */
internal fun TriggerEventContext.nativeTimerInfo(now: Long = System.currentTimeMillis()): JSONObject? {
    if (sourceType != TriggerSourceType.CUSTOM_TIMER || timerRemainingSeconds < 0 || timerUpdatedByStudio) return null
    return JSONObject().apply {
        put("timerType", if (timerPaused) -2 else -1)
        // DeskClock добавляет 900 мс, чтобы системные часы не отставали
        // на кадр от момента публикации уведомления.
        put("timerWhen", now + 900L + timerRemainingSeconds * 1000L)
        put("timerSystemCurrent", now)
        put("timerTotal", progressMax.coerceAtLeast(timerRemainingSeconds) * 1000L)
    }
}

/**
 * Сохраняет встроенный разбор кода для старых правил с одиночным Regex.
 */
internal fun extractGroupsWithOtpFallback(
    pattern: String,
    keywordFilter: String,
    input: String,
    groups: List<String> = TemplateVariableEngine.extractRegexGroups(pattern, input)
): List<String> {
    if (groups.regexValues().isNotEmpty()) return groups
    if (!TemplateVariableEngine.looksLikeOtpRule(pattern, keywordFilter)) return groups
    return TemplateVariableEngine.extractOtpCode(input).ifEmpty { groups }
}

internal fun sampleEventContext(trigger: TriggerConditionConfig, progressValue: Int): TriggerEventContext {
    val base = TriggerEventContext(trigger.sourceType)
    val otpPreview = trigger.sourceType == TriggerSourceType.NOTIFICATION &&
        (TemplateVariableEngine.looksLikeOtpRule("", trigger.keywordContains) ||
            trigger.effectiveRegexFilters.any {
                TemplateVariableEngine.looksLikeOtpRule(it.pattern, it.keywordContains)
            })
    val sample = when (trigger.sourceType) {
        TriggerSourceType.NOTIFICATION -> if (trigger.onlyWithProgress) base.copy(
            appName = "Доставка", title = "Заказ #849", text = "Курьер прибудет через 7 минут",
            progress = progressValue.coerceIn(0, 100), isOngoing = true
        ) else if (otpPreview) base.copy(
            packageName = "org.telegram.messenger", appName = "Telegram",
            title = "Ваш код входа: 482910", text = "Код входа в Telegram: 482910"
        ) else base.copy(
            appName = "Сообщения", title = "Новое сообщение", text = "Буду через 10 минут"
        )
        TriggerSourceType.BATTERY_CHARGING -> base.copy(
            appName = "Батарея", title = "Зарядка", text = "Заряд 84% • 34.5°C",
            batteryLevel = 84, batteryTempCelsius = 34.5f, isCharging = true
        )
        TriggerSourceType.BLUETOOTH_EVENT -> base.copy(
            appName = "Bluetooth", title = "Xiaomi Buds 5 Pro", text = "Подключено",
            bluetoothDeviceName = "Xiaomi Buds 5 Pro"
        )
        TriggerSourceType.NETWORK_CONNECTIVITY -> base.copy(
            appName = "Сеть", title = "Статус сети", text = "Wi-Fi подключен", networkType = "Wi-Fi подключен"
        )
        TriggerSourceType.AUDIO_RINGER_HEADSET -> base.copy(
            appName = "Звук", title = "Режим звука", text = "Вибрация", ringerMode = "Вибрация"
        )
        TriggerSourceType.CLIPBOARD_MATCH -> base.copy(
            appName = "Буфер обмена", title = "Буфер обмена", text = "Код: 482910", clipboardText = "Код: 482910"
        )
        TriggerSourceType.SCREEN_UNLOCK -> base.copy(
            appName = "Система", title = "Устройство разблокировано", text = "Добро пожаловать в HyperOS"
        )
        TriggerSourceType.CUSTOM_TIMER -> timerEvent(trigger.timerDurationSeconds,
            (trigger.timerDurationSeconds.coerceIn(5, 86400) * (100 - progressValue.coerceIn(0, 100))) / 100)
    }
    if (trigger.sourceType == TriggerSourceType.CUSTOM_TIMER) return sample
    val input = if (trigger.sourceType == TriggerSourceType.CLIPBOARD_MATCH) sample.clipboardText
        else "${sample.title}\n${sample.text}"
    return sample.copy(regexGroups = evaluateRegexPipeline(trigger, input).groups)
}

internal fun recommendedVisual(source: TriggerSourceType): IslandVisualConfig = when (source) {
    TriggerSourceType.CUSTOM_TIMER -> IslandVisualConfig(
        businessScene = IslandBusinessScene.TIMER, smallIslandTextTemplate = "{timer}",
        bigLeftFrontTitleTemplate = "Таймер", bigLeftContentTemplate = "",
        bigRightZoneType = BigIslandRightZoneType.ANIMATED_TIMER, bigRightTitleTemplate = "{timer}",
        actionMode = CustomActionType.DISMISS_ISLAND, customActionButtonLabel = "Остановить",
        animatedHourglass = true, animateIslandText = true,
        islandTimeoutSeconds = 300, enableFloat = false
    )
    TriggerSourceType.BATTERY_CHARGING -> IslandVisualConfig(
        businessScene = IslandBusinessScene.CHARGING, smallIslandTextTemplate = "{battery_pct}",
        bigLeftFrontTitleTemplate = "{charging_status}", bigRightTitleTemplate = "{battery_pct}",
        bigRightZoneType = BigIslandRightZoneType.CIRCULAR_PROGRESS,
        expandedTitleTemplate = "{charging_status} • {battery_pct}"
    )
    TriggerSourceType.BLUETOOTH_EVENT -> IslandVisualConfig(
        smallIslandTextTemplate = "BT", bigLeftFrontTitleTemplate = "{text}",
        bigLeftTitleTemplate = "{bt_device}", bigRightZoneType = BigIslandRightZoneType.ICON_ONLY,
        bigRightTitleTemplate = "", updatable = false, notificationTimeoutMinutes = 1
    )
    TriggerSourceType.NETWORK_CONNECTIVITY -> IslandVisualConfig(
        smallIslandTextTemplate = "{net_type}", bigLeftFrontTitleTemplate = "Сеть", bigRightTitleTemplate = "{net_type}", updatable = false
    )
    TriggerSourceType.AUDIO_RINGER_HEADSET -> IslandVisualConfig(
        smallIslandTextTemplate = "{text}", bigLeftFrontTitleTemplate = "Звук", bigRightTitleTemplate = "{text}", updatable = false
    )
    TriggerSourceType.CLIPBOARD_MATCH -> IslandVisualConfig(
        smallIslandTextTemplate = "{regex_1}", bigLeftFrontTitleTemplate = "Буфер",
        expandedContentTemplate = "{clipboard}", actionMode = CustomActionType.COPY_REGEX_GROUP_1,
        customActionButtonLabel = "Скопировать {regex_1}", updatable = false
    )
    TriggerSourceType.SCREEN_UNLOCK -> IslandVisualConfig(
        smallIslandTextTemplate = "{time}", bigLeftFrontTitleTemplate = "Разблокировано",
        bigRightTitleTemplate = "{time}", updatable = false, notificationTimeoutMinutes = 1
    )
    TriggerSourceType.NOTIFICATION -> IslandVisualConfig()
}

/** Exact old preset literals only; preserve user-written templates. Idempotent on reload. */
internal fun migrateLegacySystemVisual(source: String, visual: IslandVisualConfig): IslandVisualConfig {
    // Раньше карточка красилась одним цветом, и в тёмной теме текст становился нечитаемым.
    // Возвращаем системный фон и корректные цвета для светлой и тёмной темы.
    val base = if (visual.titleColorHex == "#FFFFFF" || visual.titleColorHex.isEmpty()) {
        visual.copy(
            titleColorHex = "#17181C",
            titleColorDarkHex = "#F2F2F5",
            contentColorHex = "#5B5B60",
            contentColorDarkHex = "#A8A8AD",
            backgroundColorHex = ""
        )
    } else visual
    // У системных событий нет приложения-источника. Старые пресеты оставляли
    // SOURCE_APP_ICON, из-за чего в острове появлялся логотип Studio.
    val normalized = if (source != TriggerSourceType.NOTIFICATION.name) {
        fun IslandIconSource.systemSafe(): IslandIconSource =
            if (this == IslandIconSource.NONE || this == IslandIconSource.HOURGLASS) this
            else IslandIconSource.NONE
        base.copy(
            smallIslandIconSource = base.smallIslandIconSource.systemSafe(),
            bigLeftIconSource = base.bigLeftIconSource.systemSafe(),
            bigRightIconSource = base.bigRightIconSource.systemSafe()
        )
    } else base
    return when (source) {
        TriggerSourceType.BLUETOOTH_EVENT.name -> normalized.copy(
            bigLeftFrontTitleTemplate = if (base.bigLeftFrontTitleTemplate == "Подключено") "{text}" else base.bigLeftFrontTitleTemplate,
            bigLeftContentTemplate = if (base.bigLeftContentTemplate == "Bluetooth активен") "{text}" else base.bigLeftContentTemplate,
            expandedContentTemplate = if (base.expandedContentTemplate == "Устройство готово к работе ({time})") "{text} • {time}" else base.expandedContentTemplate
        )
        TriggerSourceType.BATTERY_CHARGING.name -> normalized.copy(
            // Нативный акцент зарядки HyperOS — зелёный #00FF75, не жёлтый.
            highlightColorHex = if (normalized.highlightColorHex.equals("#FFEA00", true))
                "#00FF75" else normalized.highlightColorHex,
            expandedTitleTemplate = if (normalized.expandedTitleTemplate == "Питание подключено • {battery_pct}")
                "{charging_status} • {battery_pct}" else normalized.expandedTitleTemplate
        )
        else -> normalized
    }
}

/**
 * Единое представление острова для события.
 * И предпросмотр в приложении, и реальный payload считаются по нему,
 * поэтому картинка в конструкторе совпадает с тем, что рисует HyperOS.
 */
internal data class IslandPresentation(
    val compactLabel: String,
    val compactValue: String,
    val rightValue: String,
    val rightZone: BigIslandRightZoneType,
    val extractedCode: String?
)

internal data class FocusIslandText(
    val leftTitle: String,
    val leftContent: String,
    val rightLabel: String,
    val rightContent: String,
    val cardTitle: String,
    val cardContent: String
)

internal fun IslandVisualConfig.usesLeftFrontTitle() =
    bigRightZoneType != BigIslandRightZoneType.ICON_ONLY

internal fun IslandVisualConfig.focusText(ctx: TriggerEventContext, show: IslandPresentation): FocusIslandText {
    fun render(template: String) = TemplateVariableEngine.render(template, ctx)
    val cardTitle = render(expandedTitleTemplate).ifBlank { ctx.title.ifBlank { ctx.appName } }
    val explicitLabel = render(smallIslandLabelTemplate)
    val leftTitle = if (usesLeftFrontTitle()) {
        render(bigLeftFrontTitleTemplate).ifBlank { render(bigLeftTitleTemplate) }
    } else render(bigLeftTitleTemplate)
    return FocusIslandText(
        leftTitle = leftTitle.ifBlank { cardTitle },
        leftContent = render(bigLeftContentTemplate).takeUnless { show.duplicatesLeftProgress(it, ctx) }.orEmpty(),
        rightLabel = if (show.extractedCode != null && explicitLabel == ctx.appName) {
            ""
        } else explicitLabel,
        rightContent = if (!usesLeftFrontTitle() && show.extractedCode != null && bigRightContentTemplate.trim() == "{time}") {
            ""
        } else render(bigRightContentTemplate),
        cardTitle = cardTitle,
        cardContent = render(expandedContentTemplate).ifBlank { ctx.text }
            .takeUnless { content ->
                show.extractedCode?.let { code -> content == code && code in cardTitle } == true
            }.orEmpty()
    )
}

internal fun IslandPresentation.duplicatesLeftProgress(content: String, ctx: TriggerEventContext): Boolean =
    rightZone == BigIslandRightZoneType.CIRCULAR_PROGRESS && ctx.progressPercent()?.let {
        content.trim() == "$it%"
    } == true

internal fun TriggerEventContext.isCompletedAction(): Boolean = when (sourceType) {
    TriggerSourceType.NOTIFICATION -> !isIndeterminate && progress >= 0 && progressMax > 0 && progress >= progressMax
    TriggerSourceType.CUSTOM_TIMER -> timerRemainingSeconds == 0
    TriggerSourceType.BATTERY_CHARGING -> !isCharging || batteryLevel >= 100
    else -> false
}

internal fun IslandVisualConfig.usesCodeActionPair(ctx: TriggerEventContext): Boolean =
    actionMode in listOf(CustomActionType.COPY_REGEX_GROUP_1, CustomActionType.OPEN_SOURCE_APP) &&
        compactCode(ctx) != null

internal fun IslandVisualConfig.presentation(ctx: TriggerEventContext): IslandPresentation {
    val code = compactCode(ctx)?.takeIf { it.length in 4..8 && it.all(Char::isDigit) }
    val compact = compactValue(ctx)
    val frontTitle = TemplateVariableEngine.render(bigLeftFrontTitleTemplate, ctx)
    val leftTitle = TemplateVariableEngine.render(bigLeftTitleTemplate, ctx)
    val description = frontTitle.ifBlank { leftTitle }
    val label = TemplateVariableEngine.render(smallIslandLabelTemplate, ctx)
        .ifBlank { ctx.appName.ifBlank { description } }
        .take(16).trim()
    val rightTitle = TemplateVariableEngine.render(bigRightTitleTemplate, ctx)
    // Older OTP rules configured an icon but supplied the code in the compact slot.
    val legacyCode = code?.takeIf {
        bigRightZoneType == BigIslandRightZoneType.ICON_ONLY &&
            smallIslandTextTemplate.trim() == "{regex_1}"
    }
    val fixedDigits = rightTitle.isNotEmpty() &&
        rightTitle.count(Char::isDigit) in 1..3 &&
        rightTitle.count { it == '.' } <= 1 &&
        rightTitle.all { it.isDigit() || it == '.' }
    val zone = when {
        legacyCode != null -> BigIslandRightZoneType.TEXT_PAIR
        bigRightZoneType == BigIslandRightZoneType.FIXED_DIGITS && !fixedDigits -> BigIslandRightZoneType.TEXT_PAIR
        bigRightZoneType == BigIslandRightZoneType.CIRCULAR_PROGRESS &&
            !showProgressInIsland -> BigIslandRightZoneType.ICON_ONLY
        bigRightZoneType == BigIslandRightZoneType.CIRCULAR_PROGRESS &&
            !ctx.isIndeterminate && ctx.progressPercent() == null -> BigIslandRightZoneType.ICON_ONLY
        else -> bigRightZoneType
    }
    val value = when {
        legacyCode != null -> legacyCode
        ctx.timerRemainingSeconds >= 0 -> formatTimer(ctx.timerRemainingSeconds)
        zone == BigIslandRightZoneType.CIRCULAR_PROGRESS ->
            if (ctx.isIndeterminate) "…" else compact.ifBlank { "${ctx.progressPercent()}%" }
        else -> rightTitle.ifBlank { compact }.ifBlank { ctx.text.ifBlank { ctx.title } }
    }
    return IslandPresentation(label, compact, value, zone, code)
}
