package com.hyperos.islandstudio

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import org.json.JSONObject

enum class FocusCardHeader(val label: String) {
    STANDARD("Обычный"), CHAT("Сообщение"), HIGHLIGHT("Акцент")
}

enum class FocusCardAccessory(val label: String) {
    STANDARD("Обычный"), STAGES("Этапы"), COMPARISON("Два значения"), CALLOUT("Акцентный блок")
}

enum class FocusAnimation(val label: String, val resource: String? = null) {
    DEFAULT("Авто"), ALARM("Будильник", "alarmBig"), STOPWATCH("Секундомер", "stopwatch"),
    VOICE("Голос", "voiceWaveBig"), SCAN("Сканирование", "quick_scan_code"),
    FACE("Лицо", "face_recognition"), SILENT("Без звука", "silent_mode_on"),
    SOUND("Со звуком", "silent_mode_off"), THINKING("Ожидание", "thinking")
}

enum class FocusButtonStyle(val label: String) {
    ICON("Иконки"), TEXT("Текст"), ACCENT("Цветные кнопки")
}

enum class LiveCardStyle(val label: String) {
    AUTO("Авто"), SUMMARY("Короткий текст"), LINES("Строки")
}

data class IslandNativeOptions(
    val header: FocusCardHeader = FocusCardHeader.STANDARD,
    val accessory: FocusCardAccessory = FocusCardAccessory.STANDARD,
    val stageCount: Int = 4,
    val primaryTemplate: String = "",
    val secondaryTemplate: String = "",
    val badgeTemplate: String = "",
    val artworkBackground: Boolean = false,
    val animation: FocusAnimation = FocusAnimation.DEFAULT,
    val buttonStyle: FocusButtonStyle = FocusButtonStyle.ICON,
    val collapseOnAction: Boolean = false,
    val quietWhileExpanded: Boolean = false,
    val liveSourceIcon: Boolean = false,
    val liveCardStyle: LiveCardStyle = LiveCardStyle.AUTO,
) {
    internal fun toJson() = JSONObject()
        .put("header", header.name).put("accessory", accessory.name).put("stageCount", stageCount)
        .put("primaryTemplate", primaryTemplate).put("secondaryTemplate", secondaryTemplate)
        .put("badgeTemplate", badgeTemplate).put("artworkBackground", artworkBackground)
        .put("animation", animation.name).put("buttonStyle", buttonStyle.name)
        .put("collapseOnAction", collapseOnAction).put("quietWhileExpanded", quietWhileExpanded)
        .put("liveSourceIcon", liveSourceIcon).put("liveCardStyle", liveCardStyle.name)

    internal companion object {
        private inline fun <reified E : Enum<E>> JSONObject.option(key: String, fallback: E): E =
            enumValues<E>().firstOrNull { it.name == optString(key) } ?: fallback

        fun fromJson(json: JSONObject?) = json?.run {
            IslandNativeOptions(
                header = option("header", FocusCardHeader.STANDARD),
                accessory = option("accessory", FocusCardAccessory.STANDARD),
                stageCount = optInt("stageCount", 4).coerceIn(2, 8),
                primaryTemplate = optString("primaryTemplate"),
                secondaryTemplate = optString("secondaryTemplate"),
                badgeTemplate = optString("badgeTemplate"),
                artworkBackground = optBoolean("artworkBackground"),
                animation = option("animation", FocusAnimation.DEFAULT),
                buttonStyle = option("buttonStyle", FocusButtonStyle.ICON),
                collapseOnAction = optBoolean("collapseOnAction"),
                quietWhileExpanded = optBoolean("quietWhileExpanded"),
                liveSourceIcon = optBoolean("liveSourceIcon"),
                liveCardStyle = option("liveCardStyle", LiveCardStyle.AUTO)
            )
        } ?: IslandNativeOptions()
    }
}

internal const val FOCUS_PROFILE = "miui.focus.pic_profile"
internal const val FOCUS_ARTWORK = "miui.focus.pic_card_artwork"
internal val focusPublicProvider: Uri by lazy { Uri.parse("content://miui.statusbar.notification.public") }

internal fun JSONObject.applyNativeCard(
    options: IslandNativeOptions,
    event: TriggerEventContext,
    accent: String,
    leftIconKey: String,
    rightIconKey: String,
    firstAction: String?,
) {
    val base = getJSONObject("baseInfo")
    val badge = TemplateVariableEngine.render(options.badgeTemplate, event).trim().take(24)
    if (badge.isNotEmpty()) base.put("specialTitle", badge).put("colorSpecialBg", accent)

    options.animation.resource?.let { resource ->
        val animated = optJSONObject("animTextInfo") ?: JSONObject(base.toString())
        animated.put("animIconInfo", JSONObject().put("type", 2).put("src", resource)
            .put("autoplay", !event.timerPaused))
        put("animTextInfo", animated)
    }
    if (!has("animTextInfo")) {
        when (options.header) {
            FocusCardHeader.STANDARD -> Unit
            FocusCardHeader.CHAT -> {
                val chat = JSONObject(base.toString()).put("picProfile", FOCUS_PROFILE)
                if (event.packageName.isNotBlank()) chat.put("appIconPkg", event.packageName)
                put("chatInfo", chat)
                remove("baseInfo")
            }
            FocusCardHeader.HIGHLIGHT -> {
                put("highlightInfo", JSONObject(base.toString()).put("type", 1)
                    .put("picFunction", leftIconKey).put("subContent", base.optString("content"))
                    .put("colorSubContent", accent).put("colorSubContentDark", accent))
                remove("baseInfo")
            }
        }
    } else if (badge.isNotEmpty()) {
        getJSONObject("animTextInfo").put("specialTitle", badge).put("colorSpecialBg", accent)
    }

    if (options.artworkBackground && (event.artworkIcon != null || event.largeIcon != null)) {
        val background = optJSONObject("bgInfo") ?: JSONObject()
        put("bgInfo", background.put("type", 1).put("picBg", FOCUS_ARTWORK))
    }
    val primary = TemplateVariableEngine.render(options.primaryTemplate, event).trim()
    val secondary = TemplateVariableEngine.render(options.secondaryTemplate, event).trim()
    when (options.accessory) {
        FocusCardAccessory.STANDARD -> Unit
        FocusCardAccessory.STAGES -> event.progressPercent()?.let { percent ->
            put("multiProgressInfo", JSONObject().put("progress", percent)
                .put("points", options.stageCount.coerceIn(2, 8)).put("color", accent))
        }
        FocusCardAccessory.COMPARISON -> if (primary.isNotEmpty() && secondary.isNotEmpty()) {
            put("competitionIconTextInfo", JSONObject().put("compIcon", leftIconKey).put("field", primary)
                .put("content", base.optString("title")).put("subContent", base.optString("content").ifBlank { " " })
                .put("subCompIcon", rightIconKey).put("subField", secondary))
        }
        FocusCardAccessory.CALLOUT -> if (primary.isNotEmpty()) {
            put("highlightInfoV3", JSONObject().put("highLightText", primary)
                .put("highLightbgColor", accent).put("highLightbgColorDark", accent)
                .put("primaryText", secondary.ifBlank { base.optString("title") }).apply {
                    if (firstAction != null) put("actionInfo", JSONObject().put("action", firstAction))
                })
        }
    }
}

internal object IslandExpandedState {
    private var checkedAt = -1000L
    private var expanded = false

    @Synchronized
    fun isExpanded(context: Context): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - checkedAt >= 1000) {
            checkedAt = now
            expanded = runCatching {
                context.contentResolver.call(focusPublicProvider, "getIslandExpanded", null,
                    Bundle().apply { putString("package", context.packageName) })
                    ?.getBoolean("islandExpanded") == true
            }.getOrDefault(false)
        }
        return expanded
    }
}
