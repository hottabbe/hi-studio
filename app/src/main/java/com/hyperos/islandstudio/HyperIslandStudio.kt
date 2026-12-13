package com.hyperos.islandstudio

import com.hyperos.islandstudio.Text

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// ============================================================================
// 1. МОДЕЛИ ДАННЫХ: ТРИГГЕРЫ, КОНСТРУКТОР ОСТРОВА И ШАБЛОНЫ ВЫВОДА
// ============================================================================

/**
 * Все доступные в HyperOS 3/4 (без Root) источники триггеров.
 */
enum class TriggerSourceType(val title: String, val description: String) {
    NOTIFICATION(
        "Уведомление приложения",
        "Перехват StatusBarNotification: фильтр по пакету, каналу, тексту, Regex, прогрессу и постоянным уведомлениям"
    ),
    BATTERY_CHARGING(
        "Батарея и зарядка",
        "Подключение/отключение ЗУ, изменение уровня заряда (%) и температура батареи"
    ),
    BLUETOOTH_EVENT(
        "Bluetooth-устройства",
        "Подключение и отключение устройств с их именем; требуется разрешение Bluetooth"
    ),
    NETWORK_CONNECTIVITY(
        "Сеть, Wi-Fi и VPN",
        "Смена типа подключения (Wi-Fi, мобильная сеть, активный VPN, потеря соединения)"
    ),
    AUDIO_RINGER_HEADSET(
        "Режим звука и гарнитура",
        "Переключение Без звука / Вибрация / Звук и подключение проводных/USB-C наушников"
    ),
    CLIPBOARD_MATCH(
        "Буфер обмена (Regex/Коды)",
        "Совпадение текста буфера с Regex. Android ограничивает чтение буфера в фоне; используйте при открытом приложении"
    ),
    SCREEN_UNLOCK(
        "Разблокировка экрана",
        "Сводка или приветственный остров при разблокировке устройства (ACTION_USER_PRESENT)"
    ),
    CUSTOM_TIMER(
        "Встроенный таймер / Помодоро",
        "Обратный отсчёт в процессе приложения. При его остановке системой таймер прерывается"
    )
}

/**
 * Сценарии (business) системного острова Xiaomi HyperOS 3/4.
 */
enum class IslandBusinessScene(val code: String, val label: String) {
    TAXI("taxi", "Такси / Поездка"),
    TAKEOUT("takeout", "Доставка еды / Курьер"),
    EXPRESS("express", "Посылка / Заказ"),
    CHARGING("charging", "Зарядка / Батарея"),
    MUSIC("music", "Медиа / Плеер"),
    TIMER("timer", "Таймер / Секундомер"),
    NAVIGATION("navigation", "Навигация / Маршрут"),
    FLIGHT("flight", "Перелет / Посадка"),
    CUSTOM("custom_service", "Универсальный сервис")
}

/**
 * Режим правой зоны Большого острова (Big Island Zone B).
 */
enum class BigIslandRightZoneType(val label: String) {
    ICON_ONLY("Иконка"),
    TEXT_PAIR("Значение и подпись"),
    CIRCULAR_PROGRESS("Прогресс"),
    ANIMATED_TIMER("Таймер"),
    FIXED_DIGITS("Число до 3 цифр")
}

/**
 * HyperOS 4 умеет продвигать обычные уведомления в Android Live Updates.
 *
 * ALWAYS — всегда просить систему продвинуть уведомление (API 36.1+ с
 *          метаданными Xiaomi; на старых сборках остаётся Focus-остров).
 * OFF    — не использовать Live Updates, только классический param_v2.
 */
enum class LiveUpdateMode(val label: String) {
    ALWAYS("Live Updates"),
    OFF("Focus-остров")
}

enum class IslandAodMode(val label: String) {
    SOURCE_ICON("Со значком острова"),
    APP_ICON("Со значком приложения"),
    OFF("Не показывать текст")
}

/** Новое в плагине 18.3: свечение обычного острова (miui.island.glow.src). */
enum class IslandGlowMode(val label: String, val value: String?) {
    OFF("Без свечения", null),
    PULSE("Пульсация", "island_glow_view"),
    HIGHLIGHT("Подсветка", "island_glow_view_highlight")
}

private fun pluginVersion(context: Context): Long =
    runCatching { context.packageManager.getPackageInfo("miui.systemui.plugin", 0).longVersionCode }
        .getOrDefault(0L)

private fun supportsIslandGlow(context: Context): Boolean = pluginVersion(context) >= 183025700L

/** islandProperty = 0 (только остров, без уведомления) появился в плагине 18.2. */
private fun supportsIslandPropertyZero(context: Context): Boolean = pluginVersion(context) >= 182018800L

/**
 * Режим источника иконок для острова (miui.focus.pics).
 */
enum class IslandIconSource(val label: String) {
    SOURCE_APP_ICON("Иконка приложения"),
    SENDER_AVATAR("Аватар отправителя"),
    HOURGLASS("Песочные часы"),
    NONE("Без иконки"),
    // Старые значения: сохранены для миграции правил.
    NOTIFICATION_SMALL("Малая иконка уведомления"),
    NOTIFICATION_LARGE("Картинка или аватар")
}

internal val IslandVisualConfig.isMediaIsland: Boolean
    get() = useMediaSessionIsland || businessScene == IslandBusinessScene.MUSIC

/**
 * Действие при нажатии на кнопку в развернутом острове (miui.focus.actions).
 */
enum class CustomActionType(val label: String) {
    FORWARD_ORIGINAL("Кнопки исходного уведомления"),
    COPY_REGEX_GROUP_1("Скопировать код или номер"),
    OPEN_SOURCE_APP("Открыть приложение-источник"),
    DISMISS_ISLAND("Закрыть остров"),
    MUTE_RINGER("Включить вибрацию"),
    NONE("Без кнопок")
}

/**
 * Одно регулярное выражение в составе правила. Свои ключевые слова и стоп-слова
 * позволяют держать несколько независимых сценариев в одном правиле.
 */
data class IslandRegexFilter(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val pattern: String = "",
    val keywordContains: String = "",
    val spoilerBlockedWords: String = ""
)

/**
 * Выбранные каналы уведомлений конкретного приложения. allChannels=true
 * означает «любой канал, включая будущие»; пустой список при false —
 * приложение выбрано, но ни один канал не разрешён.
 */
data class PackageChannelSelection(
    val packageName: String,
    val channelIds: List<String> = emptyList(),
    val allChannels: Boolean = true
)

/**
 * Настройки фильтрации и условий срабатывания триггера.
 */
data class TriggerConditionConfig(
    val sourceType: TriggerSourceType = TriggerSourceType.NOTIFICATION,
    // Фильтры для NOTIFICATION:
    val packageFilter: String = "",            // Пакеты через запятую или пусто = любые
    val excludedPackages: String = "com.android.systemui",
    val matchNoPackages: Boolean = false,      // Явно снят выбор со всех приложений
    val channelIdFilter: String = "",          // Ручной фильтр по NotificationChannel ID
    val packageChannelSelections: List<PackageChannelSelection> = emptyList(),
    val keywordContains: String = "",          // Ключевые слова (через запятую)
    val spoilerBlockedWords: String = "",      // Стоп-слова (анти-спойлер: не выводить в остров)
    val applyGeneralKeywords: Boolean = true,  // Применять общий список слов
    val applyGeneralStopWords: Boolean = true, // Применять общий список стоп-слов
    val regexFilters: List<IslandRegexFilter> = emptyList(),
    val regexPattern: String = "",             // Старый одиночный Regex; мигрирует в regexFilters
    val requireRegexMatch: Boolean = false,    // Срабатывать только если Regex совпал
    val onlyWithProgress: Boolean = false,     // Только уведомления с прогресс-баром
    val onlyOngoing: Boolean = false,          // Только постоянные (ongoing) уведомления
    val cancelOriginalNotification: Boolean = false, // Скрывать исходное уведомление при показе острова
    // Фильтры для BATTERY_CHARGING:
    val batteryMinLevel: Int = 0,
    val batteryMaxLevel: Int = 100,
    val triggerOnChargingStart: Boolean = true,
    val triggerOnChargingStop: Boolean = true,
    // Фильтры для BLUETOOTH_EVENT:
    val bluetoothDeviceNameFilter: String = "",
    // Фильтры для CUSTOM_TIMER:
    val timerDurationSeconds: Int = 300
) {
    /** Все выражения с обратной совместимостью со старым одиночным полем. */
    val effectiveRegexFilters: List<IslandRegexFilter>
        get() = regexFilters.ifEmpty {
            if (regexPattern.isBlank()) emptyList()
            else listOf(IslandRegexFilter(id = LEGACY_REGEX_FILTER_ID, pattern = regexPattern))
        }

    val primaryRegexPattern: String
        get() = effectiveRegexFilters.firstOrNull()?.pattern.orEmpty()
}

/**
 * Полная конфигурация визуального отображения и поведения системного Hyper Island (param_v2).
 */
data class IslandVisualConfig(
    val businessScene: IslandBusinessScene = IslandBusinessScene.CUSTOM,
    val islandProperty: Int = 1,               // 1 = Информация, 2 = Интерактивное управление
    val islandFirstFloat: Boolean = true,      // Авторазворот при первом появлении
    val enableFloat: Boolean = false,          // Авторазворот при каждом обновлении
    val updatable: Boolean = true,             // Обновляемое уведомление (persistent)
    val reopenAfterCancel: Boolean = true,     // reopen = "reopen" vs "close"
    val dismissIslandSummary: Boolean = false, // dismissIsland: скрывать капсулу
    val updateIslandOrder: Boolean = true,     // islandOrder: поднимать приоритет при обновлении
    val islandTimeoutSeconds: Int = 30,        // Время показа капсулы (сек)
    // 0 — только остров без уведомления (проверено на плагине 18.2+), 1 — обычный,
    // 2 — поверх остальных. Системный звонок использует 0, зарядка — 1.
    val islandPriority: Int = 1,
    val notificationTimeoutMinutes: Int = 60,  // Время жизни уведомления (мин)
    val hideOnLockscreen: Boolean = false,
    val highlightColorHex: String = "#006EFF", // Акцент острова (капсула и прогресс)
    val cardAccentColorHex: String = "",        // Пусто = как на острове; можно задать отдельно

    // Цвета развёрнутой карточки. HyperOS выбирает тёмный вариант, когда устройство
    // в тёмной теме (ModuleViewHolder: isDark -> titleColorDark), поэтому задаём обе пары.
    // Если тёмный вариант не задан, текст остаётся с системным цветом и может стать нечитаемым.
    val titleColorHex: String = "#17181C",      // Заголовок карточки в светлой теме
    val titleColorDarkHex: String = "#F2F2F5",  // Заголовок карточки в тёмной теме
    val contentColorHex: String = "#5B5B60",    // Текст карточки в светлой теме
    val contentColorDarkHex: String = "#A8A8AD",// Текст карточки в тёмной теме
    val backgroundColorHex: String = "",        // Пусто = фон рисует HyperOS под тему устройства
    val showInNotificationShade: Boolean = true,
    val dismissOnCompletion: Boolean = true,
    val dismissOnSwipe: Boolean = true,

    // Малый остров (Small Island - свернутая капсула):
    val smallIslandIconSource: IslandIconSource = IslandIconSource.SOURCE_APP_ICON,
    val smallIslandTextTemplate: String = "{progress_pct}",
    // Подпись слева в малой капсуле (frontTitle), значение выводится справа (title).
    val smallIslandLabelTemplate: String = "{app_name}",

    // Большой остров (Big Island - двойная капсула вокруг камеры):
    // Зона А (слева):
    val bigLeftIconSource: IslandIconSource = IslandIconSource.NOTIFICATION_LARGE,
    val bigLeftFrontTitleTemplate: String = "{app_name}",
    val bigLeftTitleTemplate: String = "{title}",
    val bigLeftContentTemplate: String = "{text}",
    val bigLeftUseHighlight: Boolean = true,

    // Зона Б (справа):
    val bigRightZoneType: BigIslandRightZoneType = BigIslandRightZoneType.TEXT_PAIR,
    val bigRightIconSource: IslandIconSource = IslandIconSource.NOTIFICATION_SMALL,
    val bigRightTitleTemplate: String = "{regex_1}",
    val bigRightContentTemplate: String = "",
    val showProgressInIsland: Boolean = true,
    val defaultProgressValue: Int = 75,
    // TextInfo.turnAnim: анимация смены текста в острове (поле модели HyperOS).
    val animateIslandText: Boolean = false,
    val animatedHourglass: Boolean = false,
    val accentValueText: Boolean = true,
    // Нативный медиа-остров: MediaSession + MediaStyle. Только этот путь даёт
    // свайп-раскрытие острова, как у системного плеера.
    val useMediaSessionIsland: Boolean = false,

    // Развернутая карточка Focus Notification (baseInfo + hintInfo):
    val baseInfoType: Int = 2,                 // 1 = Стандартный, 2 = Двухстрочный с акцентом
    val expandedTitleTemplate: String = "{title}",
    val expandedContentTemplate: String = "{text}",
    val hintBadgeTitleTemplate: String = "",

    // AOD (Always-On Display) и строка состояния (Ticker):
    val aodMode: IslandAodMode = IslandAodMode.SOURCE_ICON,
    val aodTitleTemplate: String = "{title}: {text}",
    val tickerTextTemplate: String = "{title} — {text}",

    // Кнопки действий и кастомные RemoteViews:
    val actionMode: CustomActionType = CustomActionType.FORWARD_ORIGINAL,
    val customActionButtonLabel: String = "Скопировать",
    val useRawJsonOverride: Boolean = false,
    val rawParamV2JsonTemplate: String = "",

    // HyperOS 4: Android Live Updates (promoted ongoing notification).
    // Система сама превращает такую нотификацию в чип в статус-баре и остров,
    // даже когда старый Focus-канал отключён производителем.
    val liveUpdateMode: LiveUpdateMode = LiveUpdateMode.OFF,
    val liveUpdateShortTextTemplate: String = "",
    // HyperOS 4.1 / плагин 18.3: недокументированное свечение острова.
    val islandGlowMode: IslandGlowMode = IslandGlowMode.OFF,
    val nativeOptions: IslandNativeOptions = IslandNativeOptions()
)

/**
 * Правило, связывающее Триггер и Конфигурацию Острова.
 */
data class IslandAutomationRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Новое правило острова",
    val enabled: Boolean = true,
    val trigger: TriggerConditionConfig = TriggerConditionConfig(),
    val visual: IslandVisualConfig = IslandVisualConfig(),
    val matchPriority: Int = 0,
    val stopAfterMatch: Boolean = false,
    val quietIntervalSeconds: Int = 0
)

/**
 * Контекст данных события, передаваемый в шаблонизатор для подстановки переменных.
 */
data class TriggerEventContext(
    val sourceType: TriggerSourceType,
    val packageName: String = "com.hyperos.islandstudio",
    val appName: String = "HI Studio",
    val channelId: String = "default",
    val title: String = "",
    val text: String = "",
    val subText: String = "",
    val bigText: String = "",
    val progress: Int = -1,
    val progressMax: Int = 100,
    val isIndeterminate: Boolean = false,
    val isOngoing: Boolean = false,
    val timerRemainingSeconds: Int = -1,
    val timerUpdatedByStudio: Boolean = false,
    val timerPaused: Boolean = false,
    val eventTimeMillis: Long = System.currentTimeMillis(),
    val regexGroups: List<String> = emptyList(),
    val batteryLevel: Int = -1,
    val batteryTempCelsius: Float = 0f,
    val isCharging: Boolean = false,
    val isChargingUpdate: Boolean = false,
    val suppressIslandAlert: Boolean = false,
    val bluetoothDeviceName: String = "",
    val networkType: String = "",
    val ringerMode: String = "",
    val clipboardText: String = "",
    val smallIcon: Icon? = null,
    val largeIcon: Icon? = null,
    val appIcon: Icon? = null,
    val originalActions: List<Notification.Action> = emptyList(),
    val contentIntent: PendingIntent? = null,
    val senderIcon: Icon? = null,
    val artworkIcon: Icon? = null,
    val mediaSessionToken: android.media.session.MediaSession.Token? = null,
    val notificationKey: String? = null
)

internal val TriggerEventContext.quietIslandUpdate: Boolean
    get() = isChargingUpdate || suppressIslandAlert

/**
 * Результат обработки события. MATCHED — остров показан, SKIPPED — событие
 * отфильтровано или уступило приоритету, FAILED — публикация не удалась.
 */
enum class IslandEventStatus { MATCHED, SKIPPED, FAILED }

/**
 * Безопасные детали события для карточки в истории. Для защищённых правил
 * содержимое уведомления не попадает даже в память: остаётся только флаг.
 */
data class IslandEventDetails(
    val sourceType: TriggerSourceType? = null,
    val appName: String = "",
    val packageName: String = "",
    val channelId: String = "",
    val title: String = "",
    val text: String = "",
    val reason: String = "",
    val contentProtected: Boolean = false
) {
    val hasContent: Boolean
        get() = !contentProtected && (title.isNotBlank() || text.isNotBlank() ||
            appName.isNotBlank() || packageName.isNotBlank() || channelId.isNotBlank())
}

/**
 * Запись лога для экрана истории событий. Поля status и details добавлены с
 * безопасными значениями по умолчанию: старые вызовы и тестовый обработчик
 * продолжают создавать успешные записи.
 */
data class IslandEventLog(
    val timestamp: String,
    val ruleName: String,
    val triggerType: String,
    val summary: String,
    val generatedJson: String,
    val status: IslandEventStatus = IslandEventStatus.MATCHED,
    val details: IslandEventDetails = IslandEventDetails()
)

// ============================================================================
// 2. ДИАГНОСТИКА СОВМЕСТИМОСТИ XIAOMI HYPEROS 3/4 (БЕЗ ROOT)
// ============================================================================

data class HyperOsDiagnosticReport(
    val deviceModel: String,
    val androidVersion: String,
    val isIslandFeatureSupported: Boolean,
    val focusProtocolVersion: Int,
    val canShowFocusPermission: Boolean,
    val isNotificationListenerEnabled: Boolean,
    val canPostNotifications: Boolean,
    val osVersionName: String = "",
    val isHyperOs4: Boolean = false,
    val canPostPromotedNotifications: Boolean = false,
    val liveUpdatesSupported: Boolean = false,
    val bluetoothGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false
) {
    val protocolLabel: String
        get() = when {
            isHyperOs4 -> "HyperOS 4 (Android 17) — Live Updates + Super Island"
            focusProtocolVersion == 4 -> "HyperOS 4 (Протокол v4 — Live Updates + Super Island)"
            focusProtocolVersion == 3 -> "HyperOS 3 (Протокол v3 — Полная поддержка Super Island)"
            focusProtocolVersion == 2 -> "HyperOS 2 (Протокол v2 — Поддержка Focus Notification)"
            focusProtocolVersion == 1 -> "HyperOS 1 (Протокол v1 — Базовые шаблоны)"
            else -> "Протокол не обнаружен ($focusProtocolVersion)"
        }

    /** На OS4 остров может работать либо через Focus, либо через Live Updates. */
    val islandRouteLabel: String
        get() = when {
            canShowFocusPermission -> "Focus / param_v2"
            isHyperOs4 && canPostPromotedNotifications -> "Live Updates (Android 17)"
            canPostPromotedNotifications -> "Live Updates"
            else -> "Доступ к острову не подтверждён"
        }
}

object HyperOsDiagnostics {

    /** Читает строковое системное свойство без root. */
    @SuppressLint("PrivateApi")
    fun systemPropertyString(key: String): String {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getDeclaredMethod("get", String::class.java)
            (method.invoke(null, key) as? String).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    /** Маркетинговое имя прошивки: HyperOS 3.x / HyperOS 4.x. */
    fun osVersionName(): String {
        val candidates = listOf(
            "ro.mi.os.version.name",
            "ro.mi.os.version.incremental",
            "ro.build.version.incremental"
        )
        return candidates.asSequence()
            .map { systemPropertyString(it) }
            .firstOrNull { it.isNotBlank() }
            ?: "Android ${Build.VERSION.RELEASE}"
    }

    /**
     * HyperOS 4 основан на Android 17 (API 37). Дополнительно проверяем
     * маркетинговое свойство, чтобы не зависеть только от SDK_INT.
     */
    fun isHyperOs4(): Boolean {
        if (Build.VERSION.SDK_INT >= 37) return true
        val version = systemPropertyString("ro.mi.os.version.name")
        return version.startsWith("4.") || version.startsWith("V4")
    }

    /**
     * Проверяет системное свойство persist.sys.feature.island через рефлексию (официальный метод Xiaomi).
     */
    @SuppressLint("PrivateApi")
    fun isSupportIslandFeature(): Boolean {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getDeclaredMethod("getBoolean", String::class.java, Boolean::class.javaPrimitiveType)
            val result = method.invoke(null, "persist.sys.feature.island", false)
            (result as? Boolean) ?: false
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Возвращает версию протокола фокус-уведомлений:
     * 1 = OS1, 2 = OS2, 3 = OS3, 4 = OS4 (Hyper Island / 小米超级岛).
     */
    fun getFocusProtocolVersion(context: Context): Int {
        return try {
            Settings.System.getInt(context.contentResolver, "notification_focus_protocol", 0)
        } catch (e: Exception) {
            0
        }
    }

    /** Проверяет разрешение через публичный провайдер фокус-уведомлений HyperOS. */
    fun hasFocusPermission(context: Context, force: Boolean = false): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        // Отрицательный результат не кэшируем: при старте процесса провайдер
        // может быть ещё не готов, и ложный «запрет» на 30 секунд включал бы
        // Live Updates вместо богатого острова.
        if (!force && lastFocusPermissionValue &&
            now - lastFocusPermissionCheckMs < FOCUS_PERMISSION_CACHE_MS
        ) return true
        val extras = Bundle().apply { putString("package", context.packageName) }
        val granted = runCatching {
            context.contentResolver.call(focusPublicProvider, "canShowFocus", null, extras)
                ?.getBoolean("canShowFocus") == true
        }.getOrDefault(false)
        lastFocusPermissionCheckMs = now
        lastFocusPermissionValue = granted
        return granted
    }

    private const val FOCUS_PERMISSION_CACHE_MS = 30_000L
    @Volatile private var lastFocusPermissionCheckMs = Long.MIN_VALUE
    @Volatile private var lastFocusPermissionValue = false

    /** Live Updates разрешены пользователем и поддерживаются системой. */
    fun canPostPromotedNotifications(context: Context): Boolean {
        return LiveUpdates.isPromotionAvailable(context, force = true)
    }

    /**
     * Проверяет, выдан ли доступ к чтению уведомлений (NotificationListenerService).
     */
    fun isNotificationListenerGranted(context: Context): Boolean {
        val listener = ComponentName(context, HyperIslandNotificationService::class.java)
        return context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(listener)
    }

    /**
     * Собирает полный отчет о состоянии среды HyperOS 3/4.
     */
    fun runDiagnostics(context: Context): HyperOsDiagnosticReport {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val protocol = getFocusProtocolVersion(context)
        val hyperOs4 = isHyperOs4()
        return HyperOsDiagnosticReport(
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            // На OS4 property может отсутствовать, но остров и Live Updates работают.
            isIslandFeatureSupported = isSupportIslandFeature() || hyperOs4,
            focusProtocolVersion = protocol,
            canShowFocusPermission = hasFocusPermission(context, force = true),
            isNotificationListenerEnabled = isNotificationListenerGranted(context),
            canPostNotifications = nm.areNotificationsEnabled(),
            osVersionName = osVersionName(),
            isHyperOs4 = hyperOs4,
            canPostPromotedNotifications = canPostPromotedNotifications(context),
            liveUpdatesSupported = LiveUpdates.isSupported(context),
            bluetoothGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED,
            batteryUnrestricted = context.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName)
        )
    }

    fun openFocusNotificationSettings(context: Context) {
        openIslandPermissionSettings(context, Intent("miui.settings.FOCUS_NOTIFICATION_SETTINGS"),
            "Прошивка не предоставляет отдельный экран настроек Xiaomi HyperIsland.")
    }

    fun openPromotedNotificationSettings(context: Context) {
        openIslandPermissionSettings(context, Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            "Прошивка не предоставляет экран разрешения Live Updates.")
    }

    private fun openIslandPermissionSettings(context: Context, intent: Intent, unavailable: String) {
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, tr(unavailable), Toast.LENGTH_LONG).show() }
    }

    /**
     * Открывает настройки автозапуска Xiaomi Security Center, чтобы система не выгружала сервис.
     */
    fun openXiaomiAutostartSettings(context: Context) {
        // HyperOS 3 и 4 используют разные Activity в Security Center.
        val components = listOf(
            "com.miui.permcenter.autostart.AutoStartManagementActivity",
            "com.miui.permcenter.permissions.PermissionsEditorActivity",
            "com.miui.permcenter.MainActivity",
            "com.miui.permcenter.MainAcitvity"
        )
        for (activity in components) {
            try {
                context.startActivity(Intent().apply {
                    component = ComponentName("com.miui.securitycenter", activity)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                return
            } catch (_: Exception) {
                // Пробуем следующий экран.
            }
        }
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
            // Ничего не остаётся.
        }
    }
}

// ============================================================================
// 3. ШАБЛОНИЗАТОР И ИЗВЛЕЧЕНИЕ ДАННЫХ (TEMPLATE VARIABLE ENGINE)
// ============================================================================

object TemplateVariableEngine {

    /**
     * Извлекает группы регулярного выражения из объединенного текста заголовка и тела уведомления.
     */
    private const val WORD_CHARS = "A-Za-z0-9_\\u0400-\\u04FF"
    private val WORD_BOUNDARY = "(?:(?<![" + WORD_CHARS + "])(?=[" + WORD_CHARS + "])|(?<=[" + WORD_CHARS + "])(?![" + WORD_CHARS + "]))"

    /**
     * Android ICU не принимает Pattern.UNICODE_CHARACTER_CLASS на части сборок
     * HyperOS. Компилируем с этим флагом, затем без него, а \b заменяем на
     * Unicode-границу вручную, чтобы кириллица оставалась словом.
     */
    private fun compileUserRegex(pattern: String): java.util.regex.Pattern {
        val flags = java.util.regex.Pattern.CASE_INSENSITIVE or
            java.util.regex.Pattern.UNICODE_CASE or
            java.util.regex.Pattern.MULTILINE
        try {
            return java.util.regex.Pattern.compile(
                pattern,
                flags or java.util.regex.Pattern.UNICODE_CHARACTER_CLASS
            )
        } catch (_: Exception) {
            // Android ICU может не знать UNICODE_CHARACTER_CLASS. Ниже —
            // совместимый путь: \b заменяем на явную Unicode-границу.
        }
        val unicodeBoundaries = pattern.replace("\\b", WORD_BOUNDARY)
        try {
            return java.util.regex.Pattern.compile(unicodeBoundaries, flags)
        } catch (_: Exception) {
            // Некоторые выражения нельзя переписать (например, \b внутри
            // класса символов) — пробуем исходный вариант без флага.
            return java.util.regex.Pattern.compile(pattern, flags)
        }
    }

    fun extractRegexGroups(patternStr: String, input: String): List<String> {
        if (patternStr.isBlank()) {
            runCatching { android.util.Log.d("IslandRegex", "blank pattern") }
            return emptyList()
        }
        return try {
            val compiled = compileUserRegex(patternStr)
            // Уведомление хранит заголовок и текст раздельно. Пользовательский
            // regex вида «код ... (\d+)» не должен ломаться из-за переноса строки
            // между заголовком и текстом. Пробуем исходный текст, вариант через
            // пробел и каждую строку отдельно — первый совпавший вариант выигрывает.
            val candidates = buildList {
                add(input)
                if ('\n' in input) {
                    add(input.replace('\n', ' '))
                    addAll(input.split('\n'))
                }
            }.distinct()
            var matchedInput: String? = null
            var matcher: java.util.regex.Matcher? = null
            for (candidate in candidates) {
                val m = compiled.matcher(candidate)
                if (m.find()) { matchedInput = candidate; matcher = m; break }
            }
            val found = matcher ?: run {
                runCatching { android.util.Log.d("IslandRegex", "no match; pattern=$patternStr") }
                return emptyList()
            }
            val values = (0..found.groupCount()).map { found.group(it).orEmpty() }
            // Частая ошибка — обернуть весь regex в ещё одну скобку:
            //   ( (?i)(?:ветка1|ветка2) )
            // Тогда values[1] — весь матч, а код лежит в values[2].
            // Убираем такую внешнюю обёртку, чтобы {regex_1} снова был кодом.
            if (values.size > 2 && values[1].isNotBlank() && values[1] == values[0]) {
                listOf(values[0]) + values.drop(2)
            } else {
                values
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Непустые группы без group 0. */
    fun regexValues(groups: List<String>): List<String> = groups.drop(1).filter { it.isNotBlank() }

    /** Похоже ли правило на извлечение одноразового кода. */
    fun looksLikeOtpRule(regexPattern: String, keywordFilter: String): Boolean {
        val haystack = "$regexPattern $keywordFilter".lowercase()
        return listOf("код", "code", "otp", "пароль", "password", "pin", "пин").any { haystack.contains(it) }
    }

    /**
     * Встроенный OTP-парсер — страховка для старых правил и различий regex-движков.
     * Ищет 4–8 цифр рядом со словом «код/code/otp/password/pin», не затрагивая
     * произвольные числовые правила.
     */
    fun extractOtpCode(input: String): List<String> {
        val keyword = "(?:код|code|пароль|password|otp|pin|пин)"
        val patterns = listOf(
            "(?iu)$keyword[^\\d]{0,60}?(\\d{4,8})",
            "(?iu)(\\d{4,8})[^\\d]{0,60}?$keyword"
        )
        for (pattern in patterns) {
            val match = runCatching {
                java.util.regex.Pattern.compile(pattern).matcher(input)
            }.getOrNull() ?: continue
            if (match.find()) {
                val code = match.group(1).orEmpty()
                if (code.isNotBlank()) return listOf(match.group(0).orEmpty(), code)
            }
        }
        return emptyList()
    }

    /** Возвращает текст ошибки компиляции regex или null, если выражение корректно. */
    fun regexError(patternStr: String): String? {
        if (patternStr.isBlank()) return null
        return try {
            compileUserRegex(patternStr)
            null
        } catch (error: Exception) {
            error.message ?: error.javaClass.simpleName
        }
    }

    /**
     * Подставляет динамические переменные в пользовательский шаблон.
     */
    fun render(template: String, ctx: TriggerEventContext): String {
        if (template.isEmpty()) return ""
        val values = mapOf(
            "title" to ctx.title, "text" to ctx.text, "subtext" to ctx.subText,
            "bigtext" to ctx.bigText.ifEmpty { ctx.text }, "app_name" to ctx.appName,
            "pkg" to ctx.packageName, "channel" to ctx.channelId,
            "progress" to if (ctx.progress >= 0 && !ctx.isIndeterminate) ctx.progress.toString() else "",
            "progress_max" to ctx.progressMax.toString(),
            "progress_pct" to if (ctx.isIndeterminate) "…" else ctx.progressPercent()?.let { "$it%" }.orEmpty(),
            "battery_pct" to if (ctx.batteryLevel >= 0) "${ctx.batteryLevel.coerceIn(0, 100)}%" else "",
            "battery_temp" to if (ctx.batteryLevel >= 0) "${ctx.batteryTempCelsius}°C" else "",
            "charging_status" to if (ctx.isCharging) "Заряжается" else "От батареи",
            "bt_device" to ctx.bluetoothDeviceName, "net_type" to ctx.networkType,
            "ringer_mode" to ctx.ringerMode, "clipboard" to ctx.clipboardText,
            "timer" to formatTimer(ctx.timerRemainingSeconds),
            "time" to SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ctx.eventTimeMillis))
        )
        // Один проход: текст события с {time}/{regex_1} не становится новым шаблоном.
        return Regex("\\{([a-z_0-9]+)\\}").replace(template) { match ->
            val key = match.groupValues[1]
            if (key.startsWith("regex_")) {
                // {regex_1} — первое непустое захваченное значение, {regex_2} — второе.
                // В альтернативах вида (\d+)|(\d+) заполняется только одна группа,
                // поэтому пустые группы не должны сдвигать нумерацию значений.
                val index = key.removePrefix("regex_").toIntOrNull()
                if (index != null && index > 0) {
                    ctx.regexGroups.regexValues().getOrNull(index - 1).orEmpty()
                } else ""
            } else values[key] ?: match.value
        }.trim()
    }
}

// ============================================================================
// 4. КОНСТРУКТОР ПАКЕТА HYPER ISLAND (HYPER ISLAND PAYLOAD BUILDER)
// ============================================================================

// Выбор кода не должен зависеть от действия кнопки: старые правила могли открывать
// приложение, но всё равно выводить {regex_1} в капсуле.
internal fun IslandVisualConfig.compactCode(ctx: TriggerEventContext): String? {
    if (ctx.sourceType == TriggerSourceType.CUSTOM_TIMER) return null
    val code = ctx.regexGroups.regexValues().firstOrNull() ?: return null
    val displaysCode = smallIslandTextTemplate.contains("{regex_1}") ||
        bigLeftTitleTemplate.contains("{regex_1}") || bigRightTitleTemplate.contains("{regex_1}")
    return code.takeIf { actionMode == CustomActionType.COPY_REGEX_GROUP_1 || displaysCode }
}

object HyperIslandPayloadBuilder {

    const val ISLAND_CHANNEL_ID = "hyperos_island_studio_channel"
    const val ACTION_CUSTOM_ISLAND_CLICK = "com.hyperos.islandstudio.ACTION_CUSTOM_ISLAND_CLICK"
    const val EXTRA_ACTION_TYPE = "extra_action_type"
    const val EXTRA_CLIPBOARD_TEXT = "extra_clipboard_text"
    const val EXTRA_TARGET_PACKAGE = "extra_target_package"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

    private const val KEY_PIC_LEFT = "miui.focus.pic_left"
    private const val KEY_PIC_RIGHT = "miui.focus.pic_right"
    private const val KEY_PIC_SMALL = "miui.focus.pic_small"
    private const val KEY_PIC_TICKER = "miui.focus.pic_ticker"
    private const val KEY_PIC_AOD = "miui.focus.pic_aod"

    private val sequenceCounter = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())

    /** Строго возрастающий sequence: SystemUI отбрасывает устаревшие обновления. */
    private fun nextIslandSequence(): Long {
        while (true) {
            val current = sequenceCounter.get()
            val next = maxOf(current + 1, System.currentTimeMillis())
            if (sequenceCounter.compareAndSet(current, next)) return next
        }
    }

    /** Какие уведомления уже публиковались этим процессом (без binder-вызова activeNotifications). */
    private val postedNotificationIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    fun forgetNotification(notificationId: Int) {
        postedNotificationIds.remove(notificationId)
    }

    @Volatile private var islandChannelReady = false

    fun ensureNotificationChannel(context: Context) {
        if (islandChannelReady) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = nm.getNotificationChannel(ISLAND_CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                ISLAND_CHANNEL_ID,
                tr("HI Studio (системный остров)"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = tr("Канал вывода кастомных уведомлений в системный Hyper Island")
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
        islandChannelReady = true
    }

    /**
     * Генерирует JSON-строку `miui.focus.param` со структурой `param_v2` и `param_island`
     * по схемам открытых реализаций HyperOS 3 и 4; поддержка зависит от SystemUI.
     */
    fun buildParamV2Json(
        visual: IslandVisualConfig,
        ctx: TriggerEventContext,
        actionKeys: List<String>,
        actionTitles: Map<String, String> = emptyMap()
    ): String {
        if (visual.useRawJsonOverride && visual.rawParamV2JsonTemplate.isNotBlank()) {
            return renderRawPayload(visual.rawParamV2JsonTemplate, ctx)
        }

        val show = visual.presentation(ctx)
        val nativeTimerInfo = ctx.nativeTimerInfo()
        val text = visual.focusText(ctx, show).let { base ->
            if (nativeTimerInfo == null) return@let base
            // Нативные часы HyperOS сами показывают остаток. Убираем статичное
            // значение {timer} из подписей, иначе рядом с отсчётом остаётся
            // «Таймер: 05:00» на всё время работы.
            val formatted = formatTimer(ctx.timerRemainingSeconds)
            fun strip(value: String): String = value.replace(formatted, "")
                .trim().trim(':', '·', '-', '—', '•').trim()
            base.copy(
                leftTitle = strip(base.leftTitle),
                leftContent = strip(base.leftContent),
                rightContent = strip(base.rightContent),
                cardTitle = strip(base.cardTitle).ifBlank { tr("Таймер") },
                cardContent = strip(base.cardContent)
            )
        }
        val compactValue = show.compactValue
        val rightValue = show.rightValue
        val accent = validAccentColor(visual.highlightColorHex)
        val cardAccent = validAccentColor(
            visual.cardAccentColorHex.takeIf { it.isNotBlank() } ?: visual.highlightColorHex
        )
        val expandedTitle = text.cardTitle
        val expandedContent = text.cardContent
        val hintTitle = TemplateVariableEngine.render(visual.hintBadgeTitleTemplate, ctx)
        val aodTitle = TemplateVariableEngine.render(visual.aodTitleTemplate, ctx)
        val tickerText = TemplateVariableEngine.render(visual.tickerTextTemplate, ctx)

        val progressPercent = ctx.progressPercent() ?: 0
        val hasProgress = ctx.progressPercent() != null

        // 1. Большой остров (bigIslandArea)
        val bigIslandArea = JSONObject().apply {
            // Зона А (левая часть большого острова)
            put("imageTextInfoLeft", JSONObject().apply {
                put("type", 1)
                val leftHourglass = visual.animatedHourglass || visual.bigLeftIconSource == IslandIconSource.HOURGLASS
                if (visual.bigLeftIconSource != IslandIconSource.NONE) {
                    put("picInfo", JSONObject().apply {
                        put("type", if (leftHourglass) 2 else 1)
                        put("pic", if (leftHourglass) "hourglass" else KEY_PIC_LEFT)
                        if (leftHourglass) put("autoplay", !ctx.timerPaused)
                    })
                }
                put("textInfo", JSONObject().apply {
                    // OS4 TemplateFactoryV3.checkAreaA скрывает остров, если левая зона
                    // пустая. Поэтому заголовок всегда имеет непустой fallback.
                    put("title", text.leftTitle)
                    if (text.leftContent.isNotBlank()) put("content", text.leftContent)
                    put("showHighlightColor", visual.bigLeftUseHighlight)
                    if (visual.animateIslandText) put("turnAnim", true)
                })
            })

            // Зона Б (правая часть большого острова).
            // В HyperOS правая зона — это РОВНО ОДИН модуль: IslandTemplateFactory.chooseModule
            // сначала смотрит imageTextInfoRight.type, а progressTextInfo / sameWidthDigitInfo
            // рассматриваются только когда imageTextInfoRight отсутствует. Если прислать
            // оба компонента сразу, кольцо прогресса или таймер не отрисуются вовсе.
            val effectiveRightZone = show.rightZone
            val rightText = rightValue.ifBlank { ctx.text.ifBlank { ctx.title } }
            when (effectiveRightZone) {
                BigIslandRightZoneType.ICON_ONLY -> {
                    // Иконка справа — только когда пользователь явно выбрал модуль
                    // «Иконка». Fallback из прогресса/текста не должен дублировать
                    // левую иконку.
                    val explicitIconZone = visual.bigRightZoneType == BigIslandRightZoneType.ICON_ONLY
                    val rightHourglass = visual.animatedHourglass || visual.bigRightIconSource == IslandIconSource.HOURGLASS
                    if (explicitIconZone && visual.bigRightIconSource != IslandIconSource.NONE) {
                        put("picInfo", JSONObject().apply {
                            put("type", if (rightHourglass) 2 else 1)
                            put("pic", if (rightHourglass) "hourglass" else KEY_PIC_RIGHT)
                        })
                    }
                }
                BigIslandRightZoneType.TEXT_PAIR -> {
                    // Как у системных приложений: иконка живёт только в левой зоне.
                    // picInfo справа дублировал её и ломал нативную раскладку.
                    put("imageTextInfoRight", JSONObject().apply {
                        put("type", 2)
                        put("textInfo", JSONObject().apply {
                            if (text.rightLabel.isNotBlank()) put("frontTitle", text.rightLabel)
                            put("title", rightText)
                            if (text.rightContent.isNotBlank()) put("content", text.rightContent)
                            put("showHighlightColor", visual.accentValueText)
                            if (visual.animateIslandText) put("turnAnim", true)
                        })
                    })
                }
                BigIslandRightZoneType.CIRCULAR_PROGRESS -> {
                    if (ctx.sourceType == TriggerSourceType.BATTERY_CHARGING && hasProgress) {
                        // Нативный остров зарядки HyperOS: модуль imageTextInfoRight.type=4
                        // с системным именем charcher_mode. SystemUI подставляет
                        // анимированный аккумулятор вместо обычной иконки.
                        put("imageTextInfoRight", JSONObject().apply {
                            put("type", 4)
                            put("picInfo", JSONObject().apply {
                                put("type", 2)
                                put("pic", "charger_mode")
                            })
                            put("textInfo", JSONObject().apply {
                                put("title", rightValue)
                                put("showHighlightColor", visual.accentValueText)
                            })
                        })
                    } else if (hasProgress && visual.showProgressInIsland) {
                        put("progressTextInfo", JSONObject().apply {
                            put("progressInfo", JSONObject().apply {
                                put("progress", progressPercent)
                                put("colorReach", accent)
                                // Поля модели ProgressInfo из плагина 17/18.2/18.3.
                                put("colorUnReach", "#33FFFFFF")
                                put("isCCW", false)
                            })
                            put("textInfo", JSONObject().apply {
                                put("title", rightValue)
                                put("showHighlightColor", visual.accentValueText)
                                if (visual.animateIslandText) put("turnAnim", true)
                            })
                        })
                    } else if (ctx.isIndeterminate && visual.showProgressInIsland) {
                        put("textInfo", JSONObject().apply {
                            put("title", "…")
                            put("content", "Загрузка")
                        })
                    } else if (rightText.isNotBlank()) {
                        // Без прогресса не дублируем левую иконку справа — показываем
                        // значение системной текстовой зоной.
                        put("textInfo", JSONObject().apply {
                            put("title", rightText)
                            put("showHighlightColor", visual.accentValueText)
                            if (visual.animateIslandText) put("turnAnim", true)
                        })
                    }
                }
                BigIslandRightZoneType.FIXED_DIGITS -> {
                    put("fixedWidthDigitInfo", JSONObject().apply {
                        put("digit", rightText)
                        if (text.rightContent.isNotBlank()) put("content", text.rightContent)
                        put("showHighlightColor", visual.accentValueText)
                        if (visual.animateIslandText) put("turnAnim", true)
                    })
                }
                BigIslandRightZoneType.ANIMATED_TIMER -> {
                    put("sameWidthDigitInfo", JSONObject().apply {
                        val timer = ctx.nativeTimerInfo()
                        if (timer != null) put("timerInfo", timer)
                        else put("digit", rightText.ifBlank { "00:00" })
                        if (text.rightContent.isNotBlank()) put("content", text.rightContent)
                        put("showHighlightColor", visual.accentValueText)
                        if (visual.animateIslandText) put("turnAnim", true)
                    })
                }
            }
        }

        // 2. Малый остров (smallIslandArea).
        // В модели HyperOS (devicenotification.bean.SmallIslandArea) у малой зоны
        // есть только picInfo и combinePicInfo. Текст находится в двух зонах
        // большого острова, в том числе когда он показан только в статус-баре.
        val smallIslandArea = JSONObject().apply {
            val smallHourglass = visual.animatedHourglass || visual.smallIslandIconSource == IslandIconSource.HOURGLASS
            if (visual.smallIslandIconSource != IslandIconSource.NONE) {
                // Нативная свёрнутая капсула зарядки/прогресса — иконка с кольцом
                // вокруг неё (combinePicInfo). Без этого HyperOS рисует просто
                // картинку и теряет визуальный прогресс.
                if (hasProgress && ctx.sourceType != TriggerSourceType.CUSTOM_TIMER) {
                    put("combinePicInfo", JSONObject().apply {
                        put("picInfo", JSONObject().apply {
                            put("type", if (smallHourglass) 2 else 1)
                            put("pic", if (smallHourglass) "hourglass" else KEY_PIC_SMALL)
                        })
                        put("progressInfo", JSONObject().apply {
                            put("progress", progressPercent)
                            put("colorReach", accent)
                            put("colorUnReach", "#33FFFFFF")
                            put("isCCW", false)
                        })
                    })
                } else {
                    put("picInfo", JSONObject().apply {
                        put("type", if (smallHourglass) 2 else 1)
                        put("pic", if (smallHourglass) "hourglass" else KEY_PIC_SMALL)
                        if (smallHourglass) put("autoplay", !ctx.timerPaused)
                    })
                }
            }
        }

        // 3. Контейнер param_island
        val paramIsland = JSONObject().apply {
            // 0 — только остров без уведомления в шторке (плагин 18.2+).
            put("islandProperty", visual.islandProperty.coerceIn(0, 2))
            put("islandOrder", !ctx.quietIslandUpdate && visual.updateIslandOrder)
            put("islandTimeout", visual.islandTimeoutSeconds.coerceIn(1, 43200))
            put("dismissIsland", visual.dismissIslandSummary)
            put("highlightColor", accent)
            put("business", visual.businessScene.code)
            put("appContentDescription", expandedTitle)
            // Приоритет острова: выше — поверх остальных.
            put("islandPriority", visual.islandPriority.coerceIn(0, 2))
            // Время, на которое остров остаётся раскрытым, в секундах:
            // плагин вызывает delayCollapsed(..., TimeUnit.SECONDS), DeskClock шлёт 60.
            // При обновлении процента зарядки не раскрываем остров заново —
            // иначе каждый процент выглядит как новое появление.
            put("expandedTime", if (ctx.quietIslandUpdate && !ctx.timerUpdatedByStudio) 1
                else visual.islandTimeoutSeconds.coerceIn(1, 43200))
            put("bigIslandArea", bigIslandArea)
            put("smallIslandArea", smallIslandArea)
            put("shareData", JSONObject().apply {
                put("title", expandedTitle)
                put("content", expandedContent)
                if (expandedContent.isNotBlank()) put("shareContent", "$expandedTitle: $expandedContent")
                put("pic", KEY_PIC_LEFT)
            })
        }

        // 4. Корневой объект param_v2
        val paramV2 = JSONObject().apply {
            put("protocol", 1)
            // DeskClock кладёт параметры нативного отсчёта и в корень param_v2:
            // по ним SystemUI запускает TimerTextEffectView и анимацию часов.
            nativeTimerInfo?.let { timer ->
                put("timerType", timer.getInt("timerType"))
                put("timerWhen", timer.getLong("timerWhen"))
                put("timerSystemCurrent", timer.getLong("timerSystemCurrent"))
                put("timerTotal", timer.getLong("timerTotal"))
            }
            // scene = "template_v2" переводит разбор на ветку v3 (baseInfo/bgInfo),
            // как это делает системный фонарик MIUI. Ветка v1 (плоские title/content)
            // использует другой набор ключей.
            put("scene", "template_v2")
            put("business", visual.businessScene.code)
            put("islandFirstFloat", !ctx.quietIslandUpdate && visual.islandFirstFloat)
            put("enableFloat", !ctx.quietIslandUpdate && visual.enableFloat)
            put("isShowNotification", visual.showInNotificationShade)
            // DynamicIslandUtils.shouldCancelNotification: updatable=true only hides
            // the capsule on a dismiss gesture and keeps the notification alive.
            // Зарядка обязана быть updatable: иначе SystemUI на каждый процент
            // пересоздаёт остров вместо обновления текущего уведомления.
            put("updatable", ctx.sourceType == TriggerSourceType.BATTERY_CHARGING ||
                (visual.updatable && !visual.dismissOnSwipe))
            put("timeout", visual.notificationTimeoutMinutes.coerceIn(1, 720))
            put("reopen", if (visual.reopenAfterCancel) "reopen" else "close")
            put("filterWhenNoPermission", false)
            // SystemUI отбрасывает уведомления с не большим sequence, чем уже видел,
            // поэтому значение должно строго расти при каждом обновлении.
            put("sequence", nextIslandSequence())

            // Статус-бар (Ticker) и Always-On Display (AOD)
            put("ticker", if (compactValue.isNotBlank()) "${show.compactLabel}: $compactValue" else tickerText.ifEmpty { expandedTitle })
            put("tickerPic", KEY_PIC_TICKER)
            put("tickerPicDark", KEY_PIC_TICKER)
            if (visual.aodMode != IslandAodMode.OFF) {
                put("aodTitle", aodTitle.ifBlank { expandedTitle })
                // Без aodPic HyperOS подставляет значок приложения, как у Duolingo.
                if (visual.aodMode == IslandAodMode.SOURCE_ICON) put("aodPic", KEY_PIC_AOD)
            }

            // Встраиваем данные острова
            put("param_island", paramIsland)

            // Развёрнутая карточка. HyperOS выбирает цвет из *Dark-варианта, когда
            // устройство в тёмной теме, поэтому задаём обе пары цветов.
            val titleLight = validColorOrDefault(visual.titleColorHex, "#17181C")
            val titleDark = validColorOrDefault(visual.titleColorDarkHex, "#F2F2F5")
            val contentLight = validColorOrDefault(visual.contentColorHex, "#5B5B60")
            val contentDark = validColorOrDefault(visual.contentColorDarkHex, "#A8A8AD")
            put("baseInfo", JSONObject().apply {
                put("type", visual.baseInfoType.coerceIn(1, 2))
                put("title", expandedTitle)
                put("content", expandedContent)
                put("colorTitle", titleLight)
                put("colorTitleDark", titleDark)
                put("colorContent", contentLight)
                put("colorContentDark", contentDark)
                if (hintTitle.isNotBlank()) {
                    put("subContent", hintTitle)
                    put("colorSubContent", contentLight)
                    put("colorSubContentDark", contentDark)
                }
            })

            val nativeTimer = nativeTimerInfo
            if (nativeTimer != null) {
                // DeskClock: системный TimerTextEffectView и крупные песочные часы.
                put("animTextInfo", JSONObject().apply {
                    put("timerInfo", nativeTimer)
                    put("content", expandedTitle)
                    put("colorTitle", if (visual.accentValueText) cardAccent else titleLight)
                    put("colorTitleDark", if (visual.accentValueText) cardAccent else titleDark)
                    put("colorContent", contentLight)
                    put("colorContentDark", contentDark)
                    if (visual.animatedHourglass) put("animIconInfo", JSONObject().apply {
                        put("type", 2); put("src", "hourglass_big"); put("autoplay", !ctx.timerPaused)
                    })
                })
            } else if (visual.animatedHourglass && visual.nativeOptions.header == FocusCardHeader.STANDARD) {
                // iconTextInfo.type=2 animation is hardwired to FlashLightView.
                // animTextInfo actually resolves hourglass_big through LottieResUtils.
                put("animTextInfo", JSONObject().apply {
                    put("title", expandedTitle); put("content", expandedContent)
                    put("colorTitle", titleLight); put("colorTitleDark", titleDark)
                    put("colorContent", contentLight); put("colorContentDark", contentDark)
                    put("animIconInfo", JSONObject().apply {
                        put("type", 2); put("src", "hourglass_big"); put("autoplay", !ctx.timerPaused)
                    })
                })
            }

            // Фон карточки рисует сама система под тему устройства, пока пользователь
            // не задал свой цвет явно.
            if (visual.backgroundColorHex.isNotBlank()) {
                put("bgInfo", JSONObject().apply {
                    put("type", 1)
                    put("colorBg", validColorOrDefault(visual.backgroundColorHex, "#F4F4F6"))
                })
            }

            // DeskClock has the timer ring on the pause button, not a separate bottom row.
            if (visual.showProgressInIsland && hasProgress && ctx.sourceType != TriggerSourceType.CUSTOM_TIMER) {
                put("progressInfo", JSONObject().apply {
                    put("progress", progressPercent)
                    put("colorProgress", cardAccent)
                    put("colorProgressEnd", cardAccent)
                })
            }

            // hintInfo заменяет actions, поэтому допустим только когда кнопок нет.
            val useHintAction = hintTitle.isNotEmpty() && actionKeys.isEmpty()
            if (useHintAction) {
                put("hintInfo", JSONObject().apply {
                    put("type", 1)
                    put("title", hintTitle)
                    put("content", ctx.appName)
                    if (actionKeys.isNotEmpty()) {
                        put("actionInfo", JSONObject().apply {
                            put("action", actionKeys.first())
                        })
                    }
                })
            }

            // Привязка кнопок действий (actions)
            if (actionKeys.isNotEmpty() && !useHintAction) {
                val actionsArray = JSONArray()
                actionKeys.take(2).forEach { key ->
                    actionsArray.put(JSONObject().apply {
                        put("action", key)
                        val style = visual.nativeOptions.buttonStyle
                        put("type", if (style == FocusButtonStyle.TEXT) 2 else 0)
                        if (style == FocusButtonStyle.TEXT) {
                            actionTitles[key]?.let { put("actionTitle", android.text.TextUtils.htmlEncode(it)) }
                        }
                        val rgb = cardAccent.removePrefix("#").takeLast(6)
                        put("actionBgColor", (if (style == FocusButtonStyle.ACCENT) "#4D" else "#1A") + rgb)
                        put("actionBgColorDark", (if (style == FocusButtonStyle.ACCENT) "#66" else "#33") + rgb)
                        if (visual.nativeOptions.collapseOnAction) put("clickWithCollapse", true)
                        if (ctx.sourceType == TriggerSourceType.CUSTOM_TIMER && ctx.timerRemainingSeconds > 0 &&
                            key == actionKeys.first()) {
                            put("type", 1)
                            put("progressInfo", JSONObject().apply {
                                put("progress", (100 - progressPercent).coerceIn(0, 100))
                                put("colorProgress", cardAccent); put("colorProgressDark", cardAccent)
                                put("colorProgressEnd", "#1A000000"); put("colorProgressEndDark", "#29FFFFFF")
                                put("isAutoProgress", nativeTimer != null && !ctx.timerPaused); put("isCCW", true)
                            })
                        }
                    })
                }
                put("actions", actionsArray)
            }
            applyNativeCard(visual.nativeOptions, ctx, cardAccent, KEY_PIC_LEFT, KEY_PIC_RIGHT, actionKeys.firstOrNull())
        }

        return JSONObject().apply {
            put("param_v2", paramV2)
        }.toString()
    }

    /**
     * Собирает и отправляет системное уведомление с расширением Hyper Island (`miui.focus.param`).
     */
    fun postIslandNotification(
        context: Context,
        notificationId: Int,
        rule: IslandAutomationRule,
        event: TriggerEventContext,
        timeoutMillis: Long? = null
    ): String {
        if (rule.visual.isMediaIsland) {
            return IslandMediaController.publish(context, notificationId, rule, event)
        }
        ensureNotificationChannel(context)
        val visual = rule.visual.resolveColors(context, event)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val isUpdate = postedNotificationIds.contains(notificationId)
        val ctx = if (isUpdate && !event.quietIslandUpdate && visual.nativeOptions.quietWhileExpanded &&
            IslandExpandedState.isExpanded(context)) event.copy(suppressIslandAlert = true) else event
        val shouldFloat = !ctx.quietIslandUpdate && (visual.enableFloat || (!isUpdate && visual.islandFirstFloat))
        val sourceIntent = ctx.contentIntent ?: context.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
            PendingIntent.getActivity(context, notificationId, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val contentIntent = sourceIntent ?: PendingIntent.getActivity(context, notificationId,
            Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val expandedTitle = TemplateVariableEngine.render(visual.expandedTitleTemplate, ctx)
            .ifEmpty { ctx.title.ifEmpty { rule.name } }
        val expandedContent = TemplateVariableEngine.render(visual.expandedContentTemplate, ctx)
            .ifEmpty { ctx.text }
        val show = visual.presentation(ctx)
        val promotedLiveUpdate = LiveUpdates.shouldPromote(context, visual)
        val liveUpdateShortText = if (promotedLiveUpdate) LiveUpdates.shortText(visual, ctx, show) else ""

        // 1. Формируем иконки для Bundle `miui.focus.pics`
        val fallbackIcon = Icon.createWithResource(context, R.drawable.ic_island_notification)
        val leftIcon = resolveIcon(visual.bigLeftIconSource, ctx, fallbackIcon)
        val rightIcon = resolveIcon(visual.bigRightIconSource, ctx, fallbackIcon)
        val smallIslandIcon = resolveIcon(visual.smallIslandIconSource, ctx, fallbackIcon)

        val picsBundle = Bundle().apply {
            leftIcon?.let { putParcelable(KEY_PIC_LEFT, it) }
            rightIcon?.let { putParcelable(KEY_PIC_RIGHT, it) }
            smallIslandIcon?.let { putParcelable(KEY_PIC_SMALL, it) }
            if (visual.nativeOptions.header == FocusCardHeader.CHAT) {
                putParcelable(FOCUS_PROFILE, ctx.senderIcon ?: ctx.appIcon ?: fallbackIcon)
            }
            if (visual.nativeOptions.artworkBackground) {
                (ctx.artworkIcon ?: ctx.largeIcon)?.let { image ->
                    runCatching { image.loadDrawable(context)?.let { drawableToIcon(it, 256) } }
                        .getOrNull()?.let { putParcelable(FOCUS_ARTWORK, it) }
                }
            }
            if (visual.nativeOptions.header == FocusCardHeader.HIGHLIGHT ||
                visual.nativeOptions.accessory == FocusCardAccessory.COMPARISON) {
                if (leftIcon == null) putParcelable(KEY_PIC_LEFT, fallbackIcon)
                if (rightIcon == null) putParcelable(KEY_PIC_RIGHT, fallbackIcon)
            }
            putParcelable(KEY_PIC_TICKER, smallIslandIcon ?: fallbackIcon)
            if (visual.aodMode == IslandAodMode.SOURCE_ICON) {
                putParcelable(KEY_PIC_AOD, smallIslandIcon ?: fallbackIcon)
            }
        }

        // 2. Формируем кнопки действий для Bundle `miui.focus.actions`.
        // Прошивка читает ровно два ключа: miui.focus.action_1 и miui.focus.action_2
        // (Const.Param.ACTION_VId_1/2, FocusTemplate.normalViewsBuild). Другие имена
        // она не найдёт, и кнопка просто не появится в развёрнутой карточке.
        val actionsBundle = Bundle()
        val actionKeys = mutableListOf<String>()
        val actionTitles = mutableMapOf<String, String>()

        fun putAction(index: Int, action: Notification.Action) {
            val key = "miui.focus.action_$index"
            actionsBundle.putParcelable(key, action)
            actionKeys.add(key)
            actionTitles[key] = action.title?.toString().orEmpty()
        }

        fun timerAction(type: String, label: String, icon: Int, iconName: String): Notification.Action {
            val intent = Intent(context, HyperIslandActionReceiver::class.java).apply {
                action = ACTION_CUSTOM_ISLAND_CLICK
                data = Uri.parse("hyperisland://timer/$notificationId/$type")
                putExtra(EXTRA_ACTION_TYPE, type)
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            return Notification.Action.Builder(Icon.createWithResource(context, icon), label,
                PendingIntent.getBroadcast(context, notificationId, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build().apply {
                extras.putString("icon_name", iconName)
            }
        }

        val codeActionPair = visual.usesCodeActionPair(ctx)
        val effectiveAction = if (codeActionPair) CustomActionType.COPY_REGEX_GROUP_1 else visual.actionMode
        if (codeActionPair && sourceIntent != null) {
            putAction(1, Notification.Action.Builder(
                Icon.createWithResource(context, R.drawable.ic_action_open), "Открыть приложение", sourceIntent
            ).build())
        }
        if (ctx.sourceType == TriggerSourceType.CUSTOM_TIMER && ctx.timerRemainingSeconds > 0) {
            putAction(1, timerAction("TOGGLE_TIMER", if (ctx.timerPaused) "Продолжить" else "Пауза",
                if (ctx.timerPaused) R.drawable.ic_action_play else R.drawable.ic_action_pause,
                if (ctx.timerPaused) "action_restart_timer" else "action_pause_timer"))
            putAction(2, timerAction(CustomActionType.DISMISS_ISLAND.name, "Завершить",
                R.drawable.ic_action_stop, "action_close"))
        } else when (effectiveAction) {
            CustomActionType.NONE -> Unit
            CustomActionType.FORWARD_ORIGINAL -> {
                ctx.originalActions.filter { it.actionIntent != null }.take(2).forEachIndexed { idx, origAction ->
                    putAction(idx + 1, origAction)
                }
            }
            CustomActionType.OPEN_SOURCE_APP -> {
                // Activity PendingIntent напрямую: Android 12+ блокирует notification trampolines.
                sourceIntent?.let {
                    val label = TemplateVariableEngine.render(visual.customActionButtonLabel, ctx)
                        .takeUnless { it.isBlank() || it == "Скопировать" } ?: "Открыть"
                    putAction(1, Notification.Action.Builder(smallIslandIcon, label, it).build())
                }
            }
            else -> {
                val copyValue = if (codeActionPair) {
                    visual.compactCode(ctx).orEmpty()
                } else {
                    ctx.regexGroups.regexValues().firstOrNull().orEmpty()
                }
                if (effectiveAction != CustomActionType.COPY_REGEX_GROUP_1 || copyValue.isNotBlank()) {
                    val actionIntent = Intent(context, HyperIslandActionReceiver::class.java).apply {
                        action = ACTION_CUSTOM_ISLAND_CLICK
                        data = Uri.parse("hyperisland://action/$notificationId/${effectiveAction.name}")
                        addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        putExtra(EXTRA_ACTION_TYPE, effectiveAction.name)
                        putExtra(EXTRA_CLIPBOARD_TEXT, copyValue)
                        putExtra(EXTRA_TARGET_PACKAGE, ctx.packageName)
                        putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                        putExtra(EXTRA_PROTECTED_ISLAND, visual.hideOnLockscreen)
                    }
                    val pendingIntent = PendingIntent.getBroadcast(
                        context,
                        notificationId,
                        actionIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val customAction = Notification.Action.Builder(
                        if (codeActionPair) Icon.createWithResource(context, R.drawable.ic_action_copy) else smallIslandIcon,
                        if (codeActionPair) "Скопировать код" else
                            TemplateVariableEngine.render(visual.customActionButtonLabel, ctx).ifBlank { visual.actionMode.label },
                        pendingIntent
                    ).setAuthenticationRequired(visual.hideOnLockscreen).build().apply {
                        when (effectiveAction) {
                            CustomActionType.COPY_REGEX_GROUP_1 -> extras.putString("icon_name", "action_copy")
                            CustomActionType.DISMISS_ISLAND -> extras.putString("icon_name", "action_close")
                            else -> Unit
                        }
                    }
                    putAction(if (actionKeys.isEmpty()) 1 else 2, customAction)
                }
            }
        }

        // 3. Строим JSON `miui.focus.param`
        val paramV2Json = buildParamV2Json(visual, ctx, actionKeys, actionTitles)

        // 4. Собираем базовое Notification
        val builder = Notification.Builder(context, ISLAND_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle(expandedTitle)
            .setContentText(expandedContent)
            .setSubText(ctx.appName.takeIf { ctx.sourceType == TriggerSourceType.NOTIFICATION })
            .setColor(runCatching { AndroidColor.parseColor(validAccentColor(visual.highlightColorHex)) }.getOrDefault(AndroidColor.BLUE))
            .setStyle(Notification.BigTextStyle().bigText(
                TemplateVariableEngine.render(visual.expandedContentTemplate, ctx)
                    .ifEmpty { ctx.bigText.ifEmpty { expandedContent } }
            ))
            .setIslandVisibility(context, ISLAND_CHANNEL_ID, visual.hideOnLockscreen)
            .setCategory(if (visual.businessScene == IslandBusinessScene.NAVIGATION) Notification.CATEGORY_NAVIGATION else Notification.CATEGORY_STATUS)
            .setOnlyAlertOnce(ctx.sourceType == TriggerSourceType.BATTERY_CHARGING || ctx.quietIslandUpdate || !visual.enableFloat)
            .setShowWhen(false)
            .apply {
                // Зарядка живёт, пока телефон подключён: таймаут уведомления
                // иначе убрал бы остров через час.
                if (ctx.sourceType != TriggerSourceType.BATTERY_CHARGING) {
                    setTimeoutAfter(timeoutMillis ?: visual.notificationTimeoutMinutes.coerceIn(1, 720) * 60_000L)
                }
            }
            .setContentIntent(contentIntent)
            .setColorized(false)
            // Обычные уведомления должны убираться свайпом; постоянным остаётся только таймер.
            .setOngoing(ctx.sourceType == TriggerSourceType.CUSTOM_TIMER && !visual.dismissOnSwipe)
            .setAutoCancel(ctx.sourceType != TriggerSourceType.CUSTOM_TIMER)

        val deleteIntent = Intent(context, HyperIslandActionReceiver::class.java).apply {
            action = ACTION_CUSTOM_ISLAND_CLICK
            data = Uri.parse("hyperisland://deleted/$notificationId")
            putExtra(EXTRA_ACTION_TYPE, CustomActionType.DISMISS_ISLAND.name)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        builder.setDeleteIntent(PendingIntent.getBroadcast(context, notificationId, deleteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))

        if (visual.showProgressInIsland) {
            if (ctx.isIndeterminate) builder.setProgress(0, 0, true)
            else ctx.progressPercent()?.let { builder.setProgress(100, it, false) }
        }
        if (promotedLiveUpdate) {
            if (visual.nativeOptions.liveSourceIcon) ctx.smallIcon?.let { builder.setSmallIcon(it) }
            LiveUpdates.applyPromoted(builder, ctx, liveUpdateShortText, visual.nativeOptions.liveCardStyle, expandedContent)
        }
        actionKeys.forEach { key ->
            @Suppress("DEPRECATION")
            val action = actionsBundle.getParcelable<Notification.Action>(key)
            action?.let { builder.addAction(it) }
        }
        ctx.largeIcon?.let { icon -> builder.setLargeIcon(icon) }

        if (ctx.contentIntent != null) {
            builder.setContentIntent(ctx.contentIntent)
        }

        val extrasBundle = Bundle().apply {
            putBoolean("miui.island.updateNoFloat", !shouldFloat)
            putBoolean("miui.island.firstFloat", !isUpdate && !ctx.quietIslandUpdate && visual.islandFirstFloat)
            putBoolean("miui.enableFloat", shouldFloat)
            // HyperOS 4.1 / plugin 18.3: пульсация или подсветка обычного острова.
            visual.islandGlowMode.value?.let { putString("miui.island.glow.src", it) }
            // SystemUI (FocusUtils.isFocusNotification) считает уведомление фокусным
            // либо по этому флагу, либо по наличию RemoteViews в miui.focus.rv.
            putBoolean("miui.focus.isFocus", true)
            putBoolean(EXTRA_PROTECTED_ISLAND, visual.hideOnLockscreen)
            putBundle("miui.focus.pics", picsBundle)
            ctx.nativeTimerInfo()?.let { timer ->
                putInt("timerType", timer.getInt("timerType"))
                putLong("timerWhen", timer.getLong("timerWhen"))
                putLong("timerSystemCurrent", timer.getLong("timerSystemCurrent"))
                putLong("timerTotal", timer.getLong("timerTotal"))
            }
            if (actionKeys.isNotEmpty()) {
                putBundle("miui.focus.actions", actionsBundle)
            }
        }

        builder.addExtras(extrasBundle)
        val notification = builder.build()
        notification.extras.putString("miui.focus.param", paramV2Json)

        nm.notify(notificationId, notification)
        postedNotificationIds.add(notificationId)
        return paramV2Json
    }

    internal fun resolveIcon(source: IslandIconSource, ctx: TriggerEventContext, fallback: Icon): Icon? =
        when (source) {
            // Аватар есть только у мессенджеров; иначе показываем иконку приложения,
            // чтобы зона не оставалась пустой.
            IslandIconSource.SENDER_AVATAR -> ctx.senderIcon ?: ctx.largeIcon ?: ctx.appIcon ?: fallback
            IslandIconSource.SOURCE_APP_ICON -> ctx.appIcon ?: ctx.smallIcon ?: fallback
            IslandIconSource.NOTIFICATION_SMALL -> ctx.smallIcon ?: ctx.appIcon ?: fallback
            IslandIconSource.NOTIFICATION_LARGE -> ctx.largeIcon ?: ctx.appIcon ?: ctx.smallIcon ?: fallback
            IslandIconSource.HOURGLASS, IslandIconSource.NONE -> null
        }
}

// ============================================================================
// 5. ХРАНИЛИЩЕ ПРАВИЛ И СОСТОЯНИЯ (REPOSITORY & PRESETS)
// ============================================================================

internal const val ISLAND_PREFS_NAME = "hyper_island_studio_rules"

object IslandRuleRepository {
    private const val KEY_RULES_JSON = "rules_json_v1"
    private const val KEY_RULES_FORMAT = "rules_format"

    private val _rules = MutableStateFlow<List<IslandAutomationRule>>(emptyList())
    val rules: StateFlow<List<IslandAutomationRule>> = _rules.asStateFlow()

    private val _logs = MutableStateFlow<List<IslandEventLog>>(emptyList())
    val logs: StateFlow<List<IslandEventLog>> = _logs.asStateFlow()

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(ISLAND_PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RULES_JSON, null)
        val firstRun = raw.isNullOrBlank()
        val bundled by lazy { IslandBundledDefaults.load(context) }

        _rules.value = resolveInitialRules(
            raw = raw,
            legacy = prefs.getInt(KEY_RULES_FORMAT, 0) < 1
        ) { bundled?.rules.orEmpty() }

        if (!firstRun) return
        val defaults = bundled ?: return // Missing asset: retry on next launch.
        val applySettings = !IslandPreferences.hasStored(context)
        // One editor keeps rules and first-run settings consistent for both the
        // startup process and notification-listener call sites.
        val editor = prefs.edit()
            .putString(KEY_RULES_JSON, serializeRules(_rules.value).toString())
            .putInt(KEY_RULES_FORMAT, 1)
        if (applySettings) IslandPreferences.write(editor, defaults.settings)
        editor.apply()
        if (applySettings) IslandPreferences.refresh(context)
    }

    /**
     * Missing rules get the bundled config; an existing JSON array is user data
     * and is preserved even when it is an explicit empty list (`[]`).
     */
    internal fun resolveInitialRules(
        raw: String?,
        legacy: Boolean,
        bundled: () -> List<IslandAutomationRule>
    ): List<IslandAutomationRule> {
        if (raw.isNullOrBlank()) return bundled()
        return runCatching { deserializeRules(JSONArray(raw), legacy) }.getOrElse { bundled() }
    }

    fun addOrUpdateRule(context: Context, rule: IslandAutomationRule) {
        val current = _rules.value.toMutableList()
        val idx = current.indexOfFirst { it.id == rule.id }
        val privacyChanged = idx >= 0 && current[idx].visual.hideOnLockscreen != rule.visual.hideOnLockscreen
        if (idx >= 0) {
            current[idx] = rule
        } else {
            current.add(0, rule)
        }
        _rules.value = current
        if (privacyChanged) {
            IslandLifecycle.dismiss(context, ruleNotificationId(rule.id))
            IslandLifecycle.dismiss(context, TEST_ISLAND_NOTIFICATION_ID)
            IslandLifecycle.dismiss(context, TEST_TIMER_NOTIFICATION_ID)
        }
        // Редактор вызывает это на каждый символ: не сериализуем все правила
        // и не пишем SharedPreferences 10 раз в секунду.
        scheduleSave(context, rule.id)
    }

    // lazy: unit-тесты не инициализируют Android Looper.
    private val persistHandler by lazy {
        android.os.Handler(android.os.Looper.getMainLooper())
    }
    private var pendingPersist: Runnable? = null

    private fun scheduleSave(context: Context, ruleId: String) {
        pendingPersist?.let(persistHandler::removeCallbacks)
        pendingPersist = Runnable {
            pendingPersist = null
            saveToPrefs(context.applicationContext, _rules.value)
            IslandFileLog.record(context, "rule_saved", ruleId = ruleId)
        }
            .also { persistHandler.postDelayed(it, 300L) }
    }

    private fun flushPending(context: Context) {
        pendingPersist?.let {
            persistHandler.removeCallbacks(it)
            it.run()
        }
    }

    fun deleteRule(context: Context, ruleId: String) {
        flushPending(context)
        IslandLifecycle.dismiss(context, ruleNotificationId(ruleId))
        val updated = _rules.value.filterNot { it.id == ruleId }
        _rules.value = updated
        saveToPrefs(context, updated)
        IslandFileLog.record(context, "rule_deleted", ruleId = ruleId)
    }

    fun toggleRule(context: Context, ruleId: String, enabled: Boolean) {
        flushPending(context)
        if (!enabled) {
            IslandLifecycle.dismiss(context, ruleNotificationId(ruleId))
        }
        val updated = _rules.value.map { if (it.id == ruleId) it.copy(enabled = enabled) else it }
        _rules.value = updated
        saveToPrefs(context, updated)
        IslandFileLog.record(context, if (enabled) "rule_enabled" else "rule_disabled", ruleId = ruleId)
    }

    fun appendLog(log: IslandEventLog) {
        // A burst of unmatched notifications must not evict the previous history.
        _logs.update { history ->
            var skipped = 0
            var reports = 0
            (listOf(log) + history).filter {
                if (it.status == IslandEventStatus.SKIPPED) skipped++ < 50 else reports++ < 50
            }
        }
    }

    /** Очищает только историю в памяти. Файловый журнал остаётся отдельным. */
    fun clearLogs() {
        _logs.value = emptyList()
    }

    /** Ready-made templates for the "Новое правило" sheet. */
    fun createRuleTemplates(): List<IslandAutomationRule> {
        return listOf(
            // Пресет 1: Перехват OTP-кодов и кодов подтверждения из любых мессенджеров/SMS
            IslandAutomationRule(
                name = "Перехват кодов подтверждения (OTP / 2FA)",
                enabled = true,
                trigger = TriggerConditionConfig(
                    sourceType = TriggerSourceType.NOTIFICATION,
                    regexPattern = "\\b(\\d{4,8})\\b",
                    requireRegexMatch = true,
                    keywordContains = "код,code,пароль,подтверж,otp"
                ),
                visual = IslandVisualConfig(
                    businessScene = IslandBusinessScene.EXPRESS,
                    islandProperty = 2,
                    islandFirstFloat = true,
                    enableFloat = true,
                    highlightColorHex = "#00E676",
                    smallIslandTextTemplate = "{regex_1}",
                    bigLeftFrontTitleTemplate = "Код из {app_name}",
                    bigLeftTitleTemplate = "{regex_1}",
                    bigLeftContentTemplate = "Нажмите для копирования",
                    bigRightZoneType = BigIslandRightZoneType.TEXT_PAIR,
                    bigRightTitleTemplate = "{regex_1}",
                    bigRightContentTemplate = "",
                    expandedTitleTemplate = "Код подтверждения: {regex_1}",
                    expandedContentTemplate = "{text}",
                    actionMode = CustomActionType.COPY_REGEX_GROUP_1,
                    customActionButtonLabel = "Скопировать {regex_1}"
                )
            ),
            // Пресет 2: Загрузки и прогресс-бары из любых приложений
            IslandAutomationRule(
                name = "Прогресс загрузок и доставки",
                enabled = true,
                trigger = TriggerConditionConfig(
                    sourceType = TriggerSourceType.NOTIFICATION,
                    onlyWithProgress = true
                ),
                visual = IslandVisualConfig(
                    businessScene = IslandBusinessScene.TAKEOUT,
                    islandFirstFloat = false,
                    enableFloat = false,
                    updatable = true,
                    highlightColorHex = "#00B0FF",
                    smallIslandTextTemplate = "{progress_pct}",
                    bigLeftFrontTitleTemplate = "{app_name}",
                    bigLeftTitleTemplate = "{title}",
                    bigLeftContentTemplate = "",
                    bigRightZoneType = BigIslandRightZoneType.CIRCULAR_PROGRESS,
                    showProgressInIsland = true,
                    expandedTitleTemplate = "{title} ({progress_pct})",
                    expandedContentTemplate = "{text}",
                    actionMode = CustomActionType.FORWARD_ORIGINAL
                )
            ),
            // Пресет 3: Системный триггер зарядки и температуры батареи
            IslandAutomationRule(
                name = "Индикатор зарядки и температуры АКБ",
                enabled = true,
                trigger = TriggerConditionConfig(
                    sourceType = TriggerSourceType.BATTERY_CHARGING,
                    triggerOnChargingStart = true,
                    triggerOnChargingStop = false
                ),
                visual = IslandVisualConfig(
                    businessScene = IslandBusinessScene.CHARGING,
                    islandFirstFloat = true,
                    // Стабильное обновление процента в том же уведомлении:
                    // updatable + отключённое свайп-удаление не дают SystemUI
                    // пересоздавать остров на каждом шаге заряда.
                    updatable = true,
                    dismissOnSwipe = false,
                    islandTimeoutSeconds = 15,
                    highlightColorHex = "#00FF75",
                    smallIslandTextTemplate = "{battery_pct}",
                    bigLeftFrontTitleTemplate = "{charging_status}",
                    bigLeftTitleTemplate = "{battery_pct}",
                    bigLeftContentTemplate = "Температура: {battery_temp}",
                    bigRightZoneType = BigIslandRightZoneType.CIRCULAR_PROGRESS,
                    showProgressInIsland = true,
                    expandedTitleTemplate = "{charging_status} • {battery_pct}",
                    expandedContentTemplate = "Температура батареи: {battery_temp}"
                )
            ),
            // Пресет 4: Подключение Bluetooth-наушников / часов
            IslandAutomationRule(
                name = "Подключение Bluetooth-аудио",
                enabled = true,
                trigger = TriggerConditionConfig(
                    sourceType = TriggerSourceType.BLUETOOTH_EVENT
                ),
                visual = IslandVisualConfig(
                    businessScene = IslandBusinessScene.CUSTOM,
                    islandFirstFloat = true,
                    islandTimeoutSeconds = 10,
                    highlightColorHex = "#7C4DFF",
                    smallIslandTextTemplate = "BT",
                    bigLeftFrontTitleTemplate = "{text}",
                    bigLeftTitleTemplate = "{bt_device}",
                    bigLeftContentTemplate = "{text}",
                    bigRightZoneType = BigIslandRightZoneType.ICON_ONLY,
                    expandedTitleTemplate = "Bluetooth: {bt_device}",
                    expandedContentTemplate = "{text} • {time}",
                    updatable = false
                )
            ),
            // Пресет 5: Обратный отсчёт в острове
            IslandAutomationRule(
                name = "Таймер обратного отсчёта",
                enabled = true,
                trigger = TriggerConditionConfig(
                    sourceType = TriggerSourceType.CUSTOM_TIMER,
                    timerDurationSeconds = 300
                ),
                visual = IslandVisualConfig(
                    businessScene = IslandBusinessScene.TIMER,
                    animatedHourglass = true, animateIslandText = true,
                    islandFirstFloat = true,
                    enableFloat = false,
                    updatable = true,
                    islandTimeoutSeconds = 300,
                    notificationTimeoutMinutes = 10,
                    highlightColorHex = "#FF9500",
                    smallIslandTextTemplate = "{timer}",
                    smallIslandLabelTemplate = "Таймер",
                    bigLeftFrontTitleTemplate = "Таймер",
                    bigLeftTitleTemplate = "{timer}",
                    bigLeftContentTemplate = "Осталось {timer}",
                    bigRightZoneType = BigIslandRightZoneType.ANIMATED_TIMER,
                    bigRightTitleTemplate = "{timer}",
                    expandedTitleTemplate = "Таймер: {timer}",
                    expandedContentTemplate = "Осталось {timer}",
                    hintBadgeTitleTemplate = "",
                    actionMode = CustomActionType.DISMISS_ISLAND,
                    customActionButtonLabel = "Остановить"
                )
            ),
            // Пресет 6: Нативный медиа-остров — единственный, который раскрывается свайпом вниз
            IslandAutomationRule(
                name = "Медиа-остров (свайп вниз)",
                enabled = true,
                trigger = TriggerConditionConfig(sourceType = TriggerSourceType.NOTIFICATION),
                visual = IslandVisualConfig(
                    businessScene = IslandBusinessScene.MUSIC,
                    useMediaSessionIsland = true,
                    islandFirstFloat = true,
                    enableFloat = false,
                    updatable = false,
                    islandTimeoutSeconds = 30,
                    notificationTimeoutMinutes = 10,
                    highlightColorHex = "#7C4DFF",
                    smallIslandTextTemplate = "{title}",
                    smallIslandLabelTemplate = "{app_name}",
                    bigLeftFrontTitleTemplate = "{app_name}",
                    bigLeftTitleTemplate = "{title}",
                    bigLeftContentTemplate = "{text}",
                    bigRightZoneType = BigIslandRightZoneType.TEXT_PAIR,
                    bigRightTitleTemplate = "{text}",
                    expandedTitleTemplate = "{title}",
                    expandedContentTemplate = "{text}",
                    hintBadgeTitleTemplate = "",
                    actionMode = CustomActionType.FORWARD_ORIGINAL
                )
            )
        )
    }

    private fun saveToPrefs(context: Context, list: List<IslandAutomationRule>) {
        context.getSharedPreferences(ISLAND_PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_RULES_JSON, serializeRules(list).toString()).putInt(KEY_RULES_FORMAT, 1).apply()
    }

    internal data class Backup(val rules: List<IslandAutomationRule>, val settings: IslandSettings)

    internal fun exportSettings(): String = encodeBackup(Backup(_rules.value, IslandPreferences.settings.value))

    internal fun encodeBackup(backup: Backup): String =
        JSONObject().put("format", "HyperIslandStudio").put("version", 1)
            .put("settings", JSONObject().put("enabled", backup.settings.enabled)
                .put("fileLogging", backup.settings.fileLogging)
                .put("language", backup.settings.language.persisted)
                .put("ongoingNotification", backup.settings.ongoingNotification.toJson()))
            .put("rules", serializeRules(backup.rules)).toString(2)

    internal fun parseBackup(raw: String): Backup {
        val json = JSONObject(raw)
        require(json.getString("format") == "HyperIslandStudio" && json.getInt("version") == 1)
        val settings = json.getJSONObject("settings")
        val rules = deserializeRules(json.getJSONArray("rules"), legacy = false)
        require(rules.all { it.id.isNotBlank() } && rules.map { it.id }.toSet().size == rules.size)
        val language = AppLanguage.entries.firstOrNull {
            it.persisted == settings.optString("language", AppLanguage.SYSTEM.persisted)
        } ?: AppLanguage.SYSTEM
        return Backup(rules, IslandSettings(
            settings.getBoolean("enabled"), settings.getBoolean("fileLogging"), language,
            StudioNotificationConfig.fromJson(settings.optJSONObject("ongoingNotification"))
        ))
    }

    internal fun restoreBackup(context: Context, backup: Backup) {
        pendingPersist?.let(persistHandler::removeCallbacks)
        pendingPersist = null
        val editor = context.getSharedPreferences(ISLAND_PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_RULES_JSON, serializeRules(backup.rules).toString()).putInt(KEY_RULES_FORMAT, 1)
        IslandPreferences.write(editor, backup.settings).apply()
        IslandLifecycle.dismissAll(context)
        _rules.value = backup.rules
        IslandPreferences.change(context, backup.settings, persist = false)
        refreshActiveLocale(context)
        IslandFileLog.record(context, "settings_imported")
    }

    private fun serializeRules(list: List<IslandAutomationRule>): JSONArray {
        val arr = JSONArray()
        list.forEach { rule ->
            arr.put(JSONObject().apply {
                put("id", rule.id)
                put("name", rule.name)
                put("enabled", rule.enabled)
                put("matchPriority", rule.matchPriority)
                put("stopAfterMatch", rule.stopAfterMatch)
                put("quietIntervalSeconds", rule.quietIntervalSeconds)
                // Сериализация TriggerConditionConfig
                put("trigger", JSONObject().apply {
                    put("sourceType", rule.trigger.sourceType.name)
                    put("packageFilter", rule.trigger.packageFilter)
                    put("excludedPackages", rule.trigger.excludedPackages)
                    put("matchNoPackages", rule.trigger.matchNoPackages)
                    put("channelIdFilter", rule.trigger.channelIdFilter)
                    put("packageChannelSelections", JSONArray().apply {
                        rule.trigger.packageChannelSelections.forEach { selection ->
                            put(JSONObject().apply {
                                put("packageName", selection.packageName)
                                put("channelIds", JSONArray(selection.channelIds))
                                put("allChannels", selection.allChannels)
                            })
                        }
                    })
                    put("keywordContains", rule.trigger.keywordContains)
                    put("spoilerBlockedWords", rule.trigger.spoilerBlockedWords)
                    put("applyGeneralKeywords", rule.trigger.applyGeneralKeywords)
                    put("applyGeneralStopWords", rule.trigger.applyGeneralStopWords)
                    put("regexFilters", JSONArray().apply {
                        rule.trigger.effectiveRegexFilters.forEach { filter ->
                            put(JSONObject().apply {
                                put("id", filter.id)
                                put("name", filter.name)
                                put("pattern", filter.pattern)
                                put("keywordContains", filter.keywordContains)
                                put("spoilerBlockedWords", filter.spoilerBlockedWords)
                            })
                        }
                    })
                    // Старое поле остаётся для совместимости с предыдущими версиями.
                    put("regexPattern", rule.trigger.effectiveRegexFilters.firstOrNull()?.pattern
                        ?: rule.trigger.regexPattern)
                    put("requireRegexMatch", rule.trigger.requireRegexMatch)
                    put("onlyWithProgress", rule.trigger.onlyWithProgress)
                    put("onlyOngoing", rule.trigger.onlyOngoing)
                    put("cancelOriginalNotification", rule.trigger.cancelOriginalNotification)
                    put("batteryMinLevel", rule.trigger.batteryMinLevel)
                    put("batteryMaxLevel", rule.trigger.batteryMaxLevel)
                    put("triggerOnChargingStart", rule.trigger.triggerOnChargingStart)
                    put("triggerOnChargingStop", rule.trigger.triggerOnChargingStop)
                    put("bluetoothDeviceNameFilter", rule.trigger.bluetoothDeviceNameFilter)
                    put("timerDurationSeconds", rule.trigger.timerDurationSeconds)
                })
                // Сериализация IslandVisualConfig
                put("visual", JSONObject().apply {
                    put("businessScene", rule.visual.businessScene.name)
                    put("islandProperty", rule.visual.islandProperty)
                    put("islandFirstFloat", rule.visual.islandFirstFloat)
                    put("enableFloat", rule.visual.enableFloat)
                    put("updatable", rule.visual.updatable)
                    put("reopenAfterCancel", rule.visual.reopenAfterCancel)
                    put("dismissIslandSummary", rule.visual.dismissIslandSummary)
                    put("updateIslandOrder", rule.visual.updateIslandOrder)
                    put("islandTimeoutSeconds", rule.visual.islandTimeoutSeconds)
                    put("islandPriority", rule.visual.islandPriority)
                    put("notificationTimeoutMinutes", rule.visual.notificationTimeoutMinutes)
                    put("hideOnLockscreen", rule.visual.hideOnLockscreen)
                    put("highlightColorHex", rule.visual.highlightColorHex)
                    put("cardAccentColorHex", rule.visual.cardAccentColorHex)
                    put("titleColorHex", rule.visual.titleColorHex)
                    put("titleColorDarkHex", rule.visual.titleColorDarkHex)
                    put("contentColorHex", rule.visual.contentColorHex)
                    put("contentColorDarkHex", rule.visual.contentColorDarkHex)
                    put("backgroundColorHex", rule.visual.backgroundColorHex)
                    put("showInNotificationShade", rule.visual.showInNotificationShade)
                    put("dismissOnCompletion", rule.visual.dismissOnCompletion)
                    put("dismissOnSwipe", rule.visual.dismissOnSwipe)
                    put("smallIslandIconSource", rule.visual.smallIslandIconSource.name)
                    put("smallIslandTextTemplate", rule.visual.smallIslandTextTemplate)
                    put("smallIslandLabelTemplate", rule.visual.smallIslandLabelTemplate)
                    put("bigLeftIconSource", rule.visual.bigLeftIconSource.name)
                    put("bigLeftFrontTitleTemplate", rule.visual.bigLeftFrontTitleTemplate)
                    put("bigLeftTitleTemplate", rule.visual.bigLeftTitleTemplate)
                    put("bigLeftContentTemplate", rule.visual.bigLeftContentTemplate)
                    put("bigLeftUseHighlight", rule.visual.bigLeftUseHighlight)
                    put("bigRightZoneType", rule.visual.bigRightZoneType.name)
                    put("bigRightIconSource", rule.visual.bigRightIconSource.name)
                    put("bigRightTitleTemplate", rule.visual.bigRightTitleTemplate)
                    put("bigRightContentTemplate", rule.visual.bigRightContentTemplate)
                    put("showProgressInIsland", rule.visual.showProgressInIsland)
                    put("defaultProgressValue", rule.visual.defaultProgressValue)
                    put("animateIslandText", rule.visual.animateIslandText)
                    put("animatedHourglass", rule.visual.animatedHourglass)
                    put("accentValueText", rule.visual.accentValueText)
                    put("useMediaSessionIsland", rule.visual.useMediaSessionIsland)
                    put("baseInfoType", rule.visual.baseInfoType)
                    put("expandedTitleTemplate", rule.visual.expandedTitleTemplate)
                    put("expandedContentTemplate", rule.visual.expandedContentTemplate)
                    put("hintBadgeTitleTemplate", rule.visual.hintBadgeTitleTemplate)
                    put("aodTitleTemplate", rule.visual.aodTitleTemplate)
                    put("aodMode", rule.visual.aodMode.name)
                    put("tickerTextTemplate", rule.visual.tickerTextTemplate)
                    put("actionMode", rule.visual.actionMode.name)
                    put("customActionButtonLabel", rule.visual.customActionButtonLabel)
                    put("useRawJsonOverride", rule.visual.useRawJsonOverride)
                    put("rawParamV2JsonTemplate", rule.visual.rawParamV2JsonTemplate)
                    put("liveUpdateMode", rule.visual.liveUpdateMode.name)
                    put("liveUpdateShortTextTemplate", rule.visual.liveUpdateShortTextTemplate)
                    put("islandGlowMode", rule.visual.islandGlowMode.name)
                    put("nativeOptions", rule.visual.nativeOptions.toJson())
                })
            })
        }
        return arr
    }

    private fun deserializeRules(arr: JSONArray, legacy: Boolean): List<IslandAutomationRule> = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val t = obj.getJSONObject("trigger")
                val v = obj.getJSONObject("visual")
                add(
                    IslandAutomationRule(
                        id = if (legacy) obj.optString("id", UUID.randomUUID().toString()) else obj.getString("id"),
                        name = obj.optString("name", "Правило"),
                        enabled = obj.optBoolean("enabled", true),
                        matchPriority = obj.optInt("matchPriority", 0).coerceIn(0, 10),
                        stopAfterMatch = obj.optBoolean("stopAfterMatch", false),
                        quietIntervalSeconds = obj.optInt("quietIntervalSeconds", 0).coerceIn(0, 300),
                        trigger = TriggerConditionConfig(
                            sourceType = runCatching { TriggerSourceType.valueOf(t.optString("sourceType")) }
                                .getOrDefault(TriggerSourceType.NOTIFICATION),
                            packageFilter = t.optString("packageFilter"),
                            excludedPackages = t.optString("excludedPackages", "com.android.systemui"),
                            matchNoPackages = t.optBoolean("matchNoPackages"),
                            channelIdFilter = t.optString("channelIdFilter"),
                            packageChannelSelections = t.optJSONArray("packageChannelSelections")?.let { arr ->
                                buildList {
                                    for (index in 0 until arr.length()) {
                                        val item = arr.optJSONObject(index) ?: continue
                                        val packageName = item.optString("packageName")
                                        if (packageName.isBlank()) continue
                                        val ids = item.optJSONArray("channelIds")?.let { channelArray ->
                                            buildList {
                                                for (channelIndex in 0 until channelArray.length()) {
                                                    channelArray.optString(channelIndex)
                                                        .takeIf(String::isNotBlank)?.let(::add)
                                                }
                                            }
                                        }.orEmpty()
                                        add(PackageChannelSelection(
                                            packageName = packageName,
                                            channelIds = ids.distinct(),
                                            allChannels = item.optBoolean("allChannels", ids.isEmpty())
                                        ))
                                    }
                                }
                            }.orEmpty(),
                            keywordContains = t.optString("keywordContains"),
                            spoilerBlockedWords = t.optString("spoilerBlockedWords"),
                            applyGeneralKeywords = t.optBoolean("applyGeneralKeywords", true),
                            applyGeneralStopWords = t.optBoolean("applyGeneralStopWords", true),
                            regexFilters = t.optJSONArray("regexFilters")?.let { arr ->
                                buildList<IslandRegexFilter> {
                                    for (index in 0 until arr.length()) {
                                        val item = arr.optJSONObject(index) ?: continue
                                        val id = item.optString("id")
                                        add(IslandRegexFilter(
                                            id = if (id.isBlank() || any { it.id == id }) UUID.randomUUID().toString() else id,
                                            name = item.optString("name"),
                                            pattern = item.optString("pattern"),
                                            keywordContains = item.optString("keywordContains"),
                                            spoilerBlockedWords = item.optString("spoilerBlockedWords")
                                        ))
                                    }
                                }
                            }.orEmpty(),
                            regexPattern = if (t.optJSONArray("regexFilters")?.length() == 0) ""
                                else t.optString("regexPattern"),
                            requireRegexMatch = t.optBoolean("requireRegexMatch"),
                            onlyWithProgress = t.optBoolean("onlyWithProgress"),
                            onlyOngoing = t.optBoolean("onlyOngoing"),
                            cancelOriginalNotification = t.optBoolean("cancelOriginalNotification"),
                            batteryMinLevel = t.optInt("batteryMinLevel", 0),
                            batteryMaxLevel = t.optInt("batteryMaxLevel", 100),
                            triggerOnChargingStart = t.optBoolean("triggerOnChargingStart", true),
                            triggerOnChargingStop = t.optBoolean("triggerOnChargingStop", true),
                            bluetoothDeviceNameFilter = t.optString("bluetoothDeviceNameFilter"),
                            timerDurationSeconds = t.optInt("timerDurationSeconds", 300)
                        ),
                        visual = IslandVisualConfig(
                            businessScene = runCatching { IslandBusinessScene.valueOf(v.optString("businessScene")) }
                                .getOrDefault(IslandBusinessScene.CUSTOM),
                            islandProperty = v.optInt("islandProperty", 1),
                            islandFirstFloat = v.optBoolean("islandFirstFloat", true),
                            enableFloat = v.optBoolean("enableFloat", false),
                            updatable = v.optBoolean("updatable", true),
                            reopenAfterCancel = v.optBoolean("reopenAfterCancel", true),
                            dismissIslandSummary = v.optBoolean("dismissIslandSummary", false),
                            updateIslandOrder = v.optBoolean("updateIslandOrder", true),
                            islandTimeoutSeconds = v.optInt("islandTimeoutSeconds", 30),
                            islandPriority = v.optInt("islandPriority", 1),
                            notificationTimeoutMinutes = v.optInt("notificationTimeoutMinutes", 60),
                            hideOnLockscreen = v.optBoolean("hideOnLockscreen", false),
                            highlightColorHex = v.optString("highlightColorHex", "#006EFF"),
                            cardAccentColorHex = v.optString("cardAccentColorHex", ""),
                            titleColorHex = v.optString("titleColorHex", "#17181C"),
                            titleColorDarkHex = v.optString("titleColorDarkHex", "#F2F2F5"),
                            contentColorHex = v.optString("contentColorHex", "#5B5B60"),
                            contentColorDarkHex = v.optString("contentColorDarkHex", "#A8A8AD"),
                            backgroundColorHex = v.optString("backgroundColorHex", ""),
                            showInNotificationShade = v.optBoolean("showInNotificationShade", true),
                            dismissOnCompletion = v.optBoolean("dismissOnCompletion", true),
                            dismissOnSwipe = v.optBoolean("dismissOnSwipe", true),
                            smallIslandIconSource = runCatching { IslandIconSource.valueOf(v.optString("smallIslandIconSource")) }
                                .getOrDefault(IslandIconSource.SOURCE_APP_ICON),
                            smallIslandTextTemplate = v.optString("smallIslandTextTemplate", "{progress_pct}"),
                            smallIslandLabelTemplate = v.optString("smallIslandLabelTemplate", "{app_name}"),
                            bigLeftIconSource = runCatching { IslandIconSource.valueOf(v.optString("bigLeftIconSource")) }
                                .getOrDefault(IslandIconSource.NOTIFICATION_LARGE),
                            bigLeftFrontTitleTemplate = v.optString("bigLeftFrontTitleTemplate", "{app_name}"),
                            bigLeftTitleTemplate = v.optString("bigLeftTitleTemplate", "{title}"),
                            bigLeftContentTemplate = v.optString("bigLeftContentTemplate", "{text}"),
                            bigLeftUseHighlight = v.optBoolean("bigLeftUseHighlight", true),
                            bigRightZoneType = runCatching { BigIslandRightZoneType.valueOf(v.optString("bigRightZoneType")) }
                                .getOrDefault(BigIslandRightZoneType.CIRCULAR_PROGRESS),
                            bigRightIconSource = runCatching { IslandIconSource.valueOf(v.optString("bigRightIconSource")) }
                                .getOrDefault(IslandIconSource.NOTIFICATION_SMALL),
                            bigRightTitleTemplate = v.optString("bigRightTitleTemplate", "{regex_1}"),
                            bigRightContentTemplate = v.optString("bigRightContentTemplate", "{progress_pct}"),
                            showProgressInIsland = v.optBoolean("showProgressInIsland", true),
                            defaultProgressValue = v.optInt("defaultProgressValue", 75),
                            animateIslandText = v.optBoolean("animateIslandText", false),
                            animatedHourglass = v.optBoolean("animatedHourglass", false),
                            accentValueText = v.optBoolean("accentValueText", true),
                            useMediaSessionIsland = v.optBoolean("useMediaSessionIsland", false),
                            baseInfoType = v.optInt("baseInfoType", 2),
                            expandedTitleTemplate = v.optString("expandedTitleTemplate", "{title}"),
                            expandedContentTemplate = v.optString("expandedContentTemplate", "{text}"),
                            hintBadgeTitleTemplate = v.optString("hintBadgeTitleTemplate", ""),
                            aodTitleTemplate = v.optString("aodTitleTemplate", "{title}: {text}"),
                            aodMode = IslandAodMode.entries.firstOrNull { it.name == v.optString("aodMode") }
                                ?: IslandAodMode.SOURCE_ICON,
                            tickerTextTemplate = v.optString("tickerTextTemplate", "{title} — {text}"),
                            actionMode = runCatching { CustomActionType.valueOf(v.optString("actionMode")) }
                                .getOrDefault(CustomActionType.FORWARD_ORIGINAL),
                            customActionButtonLabel = v.optString("customActionButtonLabel", "Скопировать"),
                            useRawJsonOverride = v.optBoolean("useRawJsonOverride", false),
                            rawParamV2JsonTemplate = v.optString("rawParamV2JsonTemplate", ""),
                            // Старый режим AUTO соответствовал богатому param_v2.
                            liveUpdateMode = runCatching { LiveUpdateMode.valueOf(v.optString("liveUpdateMode")) }
                                .getOrDefault(LiveUpdateMode.OFF),
                            liveUpdateShortTextTemplate = v.optString("liveUpdateShortTextTemplate", ""),
                            islandGlowMode = runCatching { IslandGlowMode.valueOf(v.optString("islandGlowMode")) }
                                .getOrDefault(IslandGlowMode.OFF),
                            nativeOptions = IslandNativeOptions.fromJson(v.optJSONObject("nativeOptions"))
                        ).let { if (legacy) migrateLegacySystemVisual(t.optString("sourceType"), it) else it }
                    )
                )
            }
    }
}


// ============================================================================
// 6. ДВИЖОК ОЦЕНКИ И ЗАПУСКА ТРИГГЕРОВ (TRIGGER ENGINE)
// ============================================================================

object TriggerEngine {
    private val publishedChargingIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
    private val lastPublication = mutableMapOf<Int, Long>()
    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    fun forgetCharging(notificationId: Int) {
        publishedChargingIds.remove(notificationId)
        lastPublication.remove(notificationId)
    }

    fun resetPublicationState() {
        publishedChargingIds.clear()
        lastPublication.clear()
    }

    /**
     * Проверяет все активные правила для поступившего события и запускает Hyper Island при совпадении.
     */
    fun processEvent(
        context: Context,
        event: TriggerEventContext,
        onCancelOriginal: ((String) -> Unit)? = null
    ) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            mainHandler.post { processEvent(context.applicationContext, event, onCancelOriginal) }
            return
        }
        if (!IslandPreferences.settings.value.enabled) return
        IslandFileLog.record(context, "trigger_received", event.sourceType)
        val activeRules = IslandRuleRepository.rules.value.filter {
            it.enabled && it.trigger.sourceType == event.sourceType
        }.sortedByDescending { it.matchPriority }
        val chargingEvent = event.sourceType == TriggerSourceType.BATTERY_CHARGING
        if (chargingEvent && !event.isChargingUpdate) publishedChargingIds.clear()

        var recordedAny = false
        var recordedSkip = false
        fun recordSkipped(ruleName: String, reason: String, contentProtected: Boolean = false) {
            if (recordedSkip) return
            recordedSkip = true
            recordedAny = true
            IslandRuleRepository.appendLog(
                IslandEventLog(
                    timestamp = islandLogTimestamp(),
                    ruleName = ruleName,
                    triggerType = event.sourceType.title,
                    summary = reason,
                    generatedJson = "",
                    status = IslandEventStatus.SKIPPED,
                    details = event.toSkippedIslandLogDetails(reason, contentProtected)
                )
            )
        }

        var stop = false
        for (rule in activeRules) {
            val notifId = ruleNotificationId(rule.id)
            if (rule.visual.dismissOnCompletion &&
                (IslandLifecycle.endedByUpdate(notifId, event) ||
                    (event.sourceType == TriggerSourceType.BATTERY_CHARGING && event.isCompletedAction()))) {
                IslandLifecycle.dismiss(context, notifId)
                recordedAny = true
                continue
            }
            if (stop) {
                IslandFileLog.record(context, "rule_skipped_by_priority", event.sourceType, rule.id)
                // Событие уже показано правилом выше: не засоряем историю
                // отдельной записью «пропущено» для каждого оставшегося правила.
                continue
            }
            val matchResult = evaluateRule(rule.trigger, event)
            if (matchResult != null) {
                if (rule.visual.isMediaIsland && matchResult.mediaSessionToken == null) {
                    IslandFileLog.record(context, "rule_missing_media_session", event.sourceType, rule.id)
                    recordSkipped(rule.name, tr("Нет активной медиасессии"), rule.visual.hideOnLockscreen)
                    continue
                }
                // Если остров убрали свайпом, deleteIntent снимает id из набора —
                // отдельный binder-вызов activeNotifications не нужен.
                val chargingUpdate = event.isChargingUpdate && notifId in publishedChargingIds
                if (rule.visual.dismissOnCompletion && matchResult.isCompletedAction()) {
                    IslandLifecycle.dismiss(context, notifId)
                    recordedAny = true
                    continue
                }
                val now = android.os.SystemClock.elapsedRealtime()
                val quiet = lastPublication[notifId]?.let { now - it < rule.quietIntervalSeconds * 1000L } == true
                val jsonPayload = postIslandSafely(
                    context = context,
                    notificationId = notifId,
                    rule = rule,
                    ctx = matchResult.copy(isChargingUpdate = chargingUpdate, suppressIslandAlert = quiet)
                )
                if (jsonPayload == null) {
                    // postIslandSafely уже добавил запись об ошибке.
                    recordedAny = true
                    continue
                }
                if (rule.quietIntervalSeconds > 0) lastPublication[notifId] = now
                if (quiet) IslandFileLog.record(context, "island_updated_quietly", event.sourceType, rule.id)
                if (chargingEvent && event.isCharging) publishedChargingIds.add(notifId)
                IslandLifecycle.remember(notifId, matchResult)
                stop = rule.stopAfterMatch

                recordedAny = true
                IslandRuleRepository.appendLog(
                    IslandEventLog(
                        timestamp = islandLogTimestamp(),
                        ruleName = rule.name,
                        triggerType = event.sourceType.title,
                        summary = if (rule.visual.hideOnLockscreen) tr("Защищённое уведомление") else
                            "${matchResult.title} | ${matchResult.text}".trim(),
                        generatedJson = if (rule.visual.hideOnLockscreen) "" else jsonPayload,
                        status = IslandEventStatus.MATCHED,
                        details = matchResult.toIslandLogDetails(rule.visual.hideOnLockscreen)
                    )
                )

                if (rule.trigger.cancelOriginalNotification && event.notificationKey != null) {
                    IslandLifecycle.hideOriginal(event.notificationKey)
                    onCancelOriginal?.invoke(event.notificationKey)
                }
            } else IslandFileLog.record(context, "rule_not_matched", event.sourceType, rule.id)
        }
        if (!recordedAny) {
            recordSkipped(
                tr("Без правила"),
                if (activeRules.isEmpty()) tr("Для этого события нет активных правил")
                else tr("Ни одно правило не совпало")
            )
        }
    }

    internal fun evaluateRule(
        cond: TriggerConditionConfig,
        ctx: TriggerEventContext
    ): TriggerEventContext? {
        if (cond.sourceType != ctx.sourceType) return null
        when (cond.sourceType) {
            TriggerSourceType.NOTIFICATION -> {
                if (cond.matchNoPackages) return null
                // 1. Исключенные пакеты
                if (cond.excludedPackages.isNotBlank()) {
                    val excluded = cond.excludedPackages.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    if (excluded.any { ctx.packageName.equals(it, ignoreCase = true) }) return null
                }
                // 2. Разрешенные пакеты
                if (cond.packageFilter.isNotBlank()) {
                    val allowed = cond.packageFilter.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    if (allowed.none { ctx.packageName.equals(it, ignoreCase = true) }) return null
                }
                // 3. Каналы, выбранные в карточке приложения
                val channelSelection = cond.packageChannelSelections.firstOrNull {
                    it.packageName.equals(ctx.packageName, ignoreCase = true)
                }
                if (channelSelection != null && !channelSelection.allChannels &&
                    ctx.channelId !in channelSelection.channelIds) return null
                // 3a. Старый ручной фильтр по каналу
                if (cond.channelIdFilter.isNotBlank()) {
                    if (!ctx.channelId.contains(cond.channelIdFilter.trim(), ignoreCase = true)) return null
                }
                // 4. Только с прогресс-баром
                if (cond.onlyWithProgress && !ctx.isIndeterminate && (ctx.progress < 0 || ctx.progressMax <= 0)) return null
                // 5. Только постоянные (ongoing)
                if (cond.onlyOngoing && !ctx.isOngoing) return null
                val combinedText = "${ctx.title}\n${ctx.text}\n${ctx.subText}\n${ctx.bigText}"
                val pipeline = evaluateRegexPipeline(cond, combinedText)
                if (pipeline.generalRejection != null || (cond.requireRegexMatch && !pipeline.matched)) return null

                return ctx.copy(regexGroups = pipeline.groups)
            }

            TriggerSourceType.BATTERY_CHARGING -> {
                if (ctx.batteryLevel !in cond.batteryMinLevel..cond.batteryMaxLevel) return null
                if (ctx.isCharging && !cond.triggerOnChargingStart) return null
                if (!ctx.isCharging && !cond.triggerOnChargingStop) return null
                return ctx
            }

            TriggerSourceType.BLUETOOTH_EVENT -> {
                if (cond.bluetoothDeviceNameFilter.isNotBlank()) {
                    if (!ctx.bluetoothDeviceName.contains(cond.bluetoothDeviceNameFilter.trim(), ignoreCase = true)) {
                        return null
                    }
                }
                return ctx
            }

            TriggerSourceType.CLIPBOARD_MATCH -> {
                val pipeline = evaluateRegexPipeline(cond, ctx.clipboardText)
                if (cond.requireRegexMatch && cond.effectiveRegexFilters.isNotEmpty() && !pipeline.matched) return null
                return ctx.copy(regexGroups = pipeline.groups)
            }

            else -> return ctx
        }
    }
}

// ============================================================================
// 7. СЕРВИС ПЕРЕХВАТА УВЕДОМЛЕНИЙ И СИСТЕМНЫХ ТРИГГЕРОВ (SERVICES & RECEIVERS)
// ============================================================================

class HyperIslandNotificationService : NotificationListenerService() {

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName &&
            sbn.notification.channelId in setOf(HyperIslandPayloadBuilder.ISLAND_CHANNEL_ID, IslandMediaController.CHANNEL_ID)) {
            // SystemUI's privileged cancelNotificationWithTag may not deliver deleteIntent.
            // Don't cancel a new publication which has already replaced the removed one.
            val stillActive = (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .activeNotifications.any { it.id == sbn.id && it.tag == sbn.tag }
            if (!stillActive) IslandLifecycle.dismiss(applicationContext, sbn.id)
        } else if (sbn.packageName != packageName) {
            IslandLifecycle.removed(applicationContext, sbn.key)
        }
    }

    private var systemReceiversRegistered = false
    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null
    private var clipboardListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var lastBatteryState: Pair<Boolean, Int>? = null

    private val systemTriggerReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    if (level < 0 || scale <= 0) return
                    val pct = ((level.toLong() * 100) / scale).toInt().coerceIn(0, 100)
                    val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
                    val isCharging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    val state = isCharging to pct
                    val previous = lastBatteryState
                    lastBatteryState = state
                    // Sticky-бродкаст приходит сразу после запуска службы: это не событие
                    // подключения зарядки, а текущее состояние. Иначе после перезагрузки
                    // или обновления приложения остров зарядки всплывал сам по себе.
                    if (previous == null) return
                    if (state == previous || (!isCharging && previous.first != true)) return

                    TriggerEngine.processEvent(
                        context = context,
                        event = TriggerEventContext(
                            sourceType = TriggerSourceType.BATTERY_CHARGING,
                            appName = tr("Батарея"),
                            title = if (isCharging) tr("Зарядка") else tr("Зарядка отключена"),
                            text = "${tr("Заряд")} $pct% • ${tempTenths / 10f}°C",
                            batteryLevel = pct,
                            batteryTempCelsius = tempTenths / 10f,
                            isCharging = isCharging,
                            isChargingUpdate = isCharging && previous?.first == true,
                            progress = pct,
                            progressMax = 100
                        )
                    )
                }

                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val devName = runCatching { device?.name }.getOrNull() ?: tr("Bluetooth-устройство")
                    val connected = intent.action == BluetoothDevice.ACTION_ACL_CONNECTED

                    TriggerEngine.processEvent(
                        context = context,
                        event = TriggerEventContext(
                            sourceType = TriggerSourceType.BLUETOOTH_EVENT,
                            appName = "Bluetooth",
                            title = devName,
                            text = if (connected) tr("Подключено") else tr("Отключено"),
                            bluetoothDeviceName = devName
                        )
                    )
                }

                AudioManager.RINGER_MODE_CHANGED_ACTION,
                Intent.ACTION_HEADSET_PLUG -> {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val modeLabel = when (am.ringerMode) {
                        AudioManager.RINGER_MODE_SILENT -> tr("Без звука")
                        AudioManager.RINGER_MODE_VIBRATE -> tr("Вибрация")
                        else -> tr("Обычный режим")
                    }
                    val isHeadset = intent.action == Intent.ACTION_HEADSET_PLUG
                    val eventText = if (isHeadset) {
                        if (intent.getIntExtra("state", 0) == 1) tr("Гарнитура подключена") else tr("Гарнитура отключена")
                    } else modeLabel
                    TriggerEngine.processEvent(
                        context = context,
                        event = TriggerEventContext(
                            sourceType = TriggerSourceType.AUDIO_RINGER_HEADSET,
                            appName = tr("Звук"),
                            title = if (isHeadset) tr("Гарнитура") else tr("Режим звука"),
                            text = eventText,
                            ringerMode = modeLabel
                        )
                    )
                }

                Intent.ACTION_USER_PRESENT -> {
                    TriggerEngine.processEvent(
                        context = context,
                        event = TriggerEventContext(
                            sourceType = TriggerSourceType.SCREEN_UNLOCK,
                            title = tr("Устройство разблокировано"),
                            text = "${tr("Добро пожаловать в")} ${HyperOsDiagnostics.osVersionName()}"
                        )
                    )
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        IslandNotificationChannelStore.attach(this)
        registerSystemTriggers()
    }

    override fun onDestroy() {
        IslandNotificationChannelStore.detach(this)
        unregisterSystemTriggers()
        super.onDestroy()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val ranking = currentRanking
        activeNotifications.orEmpty().forEach { IslandNotificationChannelStore.remember(it, ranking) }
        IslandFileLog.record(this, "listener_connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        IslandFileLog.record(this, "listener_disconnected")
        // Автоматическое переподключение слушателя при сбое в HyperOS
        requestRebind(ComponentName(this, HyperIslandNotificationService::class.java))
    }

    private val appMetaCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Icon?>>()

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn == null) return
        IslandNotificationChannelStore.remember(sbn, rankingMap)
        if (!IslandPreferences.settings.value.enabled) return
        val callbackElapsed = android.os.SystemClock.elapsedRealtime()
        val postAgeMs = (System.currentTimeMillis() - sbn.postTime).coerceAtLeast(0)
        // Защита от зацикливания на любых собственных уведомлениях,
        // включая foreground-службу и остров.
        if (sbn.packageName == packageName) return

        val extras = sbn.notification.extras
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n").orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""

        val hasProgress = extras.containsKey(Notification.EXTRA_PROGRESS_MAX) &&
                extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0
        val progress = if (hasProgress) extras.getInt(Notification.EXTRA_PROGRESS, 0) else -1
        val progressMax = if (hasProgress) extras.getInt(Notification.EXTRA_PROGRESS_MAX, 100) else 100
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)

        // PackageManager и растягивание иконки — дорогие операции. Кэшируем на процесс:
        // иначе на большой пачке уведомлений остров отстаёт от исходного события.
        val (appName, appIcon) = appMetaCache[sbn.packageName] ?: run {
            val pm = applicationContext.packageManager
            val name = try {
                val appInfo = pm.getApplicationInfo(sbn.packageName, 0)
                pm.getApplicationLabel(appInfo).toString()
            } catch (e: Exception) {
                sbn.packageName
            }
            val icon = try {
                drawableToIcon(pm.getApplicationIcon(sbn.packageName))
            } catch (e: Exception) {
                null
            }
            (name to icon).also { appMetaCache[sbn.packageName] = it }
        }

        // Аватар именно отправителя. `android.messagingUser` — это владелец
        // телефона, поэтому его нельзя брать: в Telegram он показывал «мою»
        // аватарку вместо собеседника. Сначала смотрим последнее сообщение
        // MessagingStyle, затем список участников с конца.
        @Suppress("DEPRECATION")
        val selfPerson = extras.getParcelable("android.messagingUser") as? android.app.Person
        fun android.app.Person.looksLikeSelf(): Boolean {
            val selfKey = selfPerson?.key
            val selfName = selfPerson?.name
            return (selfKey != null && key == selfKey) ||
                (selfName != null && name == selfName)
        }
        val senderIcon = runCatching {
            @Suppress("DEPRECATION")
            val rawMessages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            val senders = Notification.MessagingStyle.Message
                .getMessagesFromBundleArray(rawMessages)
                ?.mapNotNull { it.senderPerson }
                ?.filter { it.icon != null }
                .orEmpty()
            senders.lastOrNull { !it.looksLikeSelf() }?.icon
        }.getOrNull() ?: runCatching {
            @Suppress("DEPRECATION")
            val people = extras.getParcelableArrayList<android.app.Person>(Notification.EXTRA_PEOPLE_LIST)
                ?.filter { it.icon != null }
                .orEmpty()
            people.lastOrNull { !it.looksLikeSelf() }?.icon
        }.getOrNull() ?: sbn.notification.getLargeIcon()
            ?.takeIf { sbn.notification.category == Notification.CATEGORY_MESSAGE }

        val eventCtx = TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            packageName = sbn.packageName,
            appName = appName,
            channelId = sbn.notification.channelId ?: "",
            title = title,
            text = text,
            subText = subText,
            bigText = bigText,
            progress = progress,
            progressMax = progressMax,
            isIndeterminate = indeterminate,
            isOngoing = sbn.isOngoing,
            eventTimeMillis = sbn.postTime,
            smallIcon = sbn.notification.smallIcon,
            largeIcon = sbn.notification.getLargeIcon(),
            appIcon = appIcon,
            senderIcon = senderIcon,
            artworkIcon = androidx.core.os.BundleCompat.getParcelable(extras, Notification.EXTRA_PICTURE_ICON, Icon::class.java)
                ?: androidx.core.os.BundleCompat.getParcelable(extras, Notification.EXTRA_PICTURE, Bitmap::class.java)
                    ?.let(Icon::createWithBitmap),
            originalActions = sbn.notification.actions?.toList() ?: emptyList(),
            contentIntent = sbn.notification.contentIntent,
            mediaSessionToken = androidx.core.os.BundleCompat.getParcelable(
                extras, Notification.EXTRA_MEDIA_SESSION, android.media.session.MediaSession.Token::class.java),
            notificationKey = sbn.key
        )

        TriggerEngine.processEvent(
            context = applicationContext,
            event = eventCtx,
            onCancelOriginal = { key -> cancelNotification(key) }
        )
        android.util.Log.d(
            "IslandTiming",
            "pkg=${sbn.packageName} postAge=${postAgeMs}ms handle=${android.os.SystemClock.elapsedRealtime() - callbackElapsed}ms"
        )
    }

    private fun registerSystemTriggers() {
        if (systemReceiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemTriggerReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(systemTriggerReceiver, filter)
        }

        // Мониторинг сети (Wi-Fi / Cellular / VPN)
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val netCallback = object : ConnectivityManager.NetworkCallback() {
            private var currentNetwork: Network? = null
            private var lastLabel: String? = null
            private fun publish(label: String) {
                if (lastLabel == label) return
                lastLabel = label
                TriggerEngine.processEvent(applicationContext, TriggerEventContext(
                    sourceType = TriggerSourceType.NETWORK_CONNECTIVITY, appName = tr("Сеть"),
                    title = tr("Статус сети"), text = label, networkType = label
                ))
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                currentNetwork = network
                val netLabel = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> tr("VPN активен")
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> tr("Wi-Fi подключен")
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> tr("Мобильная сеть")
                    else -> tr("Сеть активна")
                }
                publish(netLabel)
            }
            override fun onLost(network: Network) {
                if (currentNetwork == network) {
                    currentNetwork = null
                    publish(tr("Нет подключения"))
                }
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(netCallback)
            connectivityCallback = netCallback
        }

        // Мониторинг буфера обмена
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            val clipText = runCatching {
                clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(applicationContext)?.toString()
            }.getOrNull().orEmpty()
            if (clipText.isNotBlank()) {
                TriggerEngine.processEvent(
                    context = applicationContext,
                    event = TriggerEventContext(
                        sourceType = TriggerSourceType.CLIPBOARD_MATCH,
                        appName = tr("Буфер обмена"),
                        title = tr("Буфер обмена"),
                        text = clipText.take(80),
                        clipboardText = clipText
                    )
                )
            }
        }
        clipboardListener = listener
        clipboard.addPrimaryClipChangedListener(listener)

        systemReceiversRegistered = true
    }

    private fun unregisterSystemTriggers() {
        if (!systemReceiversRegistered) return
        runCatching { unregisterReceiver(systemTriggerReceiver) }
        connectivityCallback?.let { cb ->
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        clipboardListener?.let {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).removePrimaryClipChangedListener(it)
        }
        clipboardListener = null
        connectivityCallback = null
        systemReceiversRegistered = false
    }

}

private fun drawableToIcon(drawable: Drawable, size: Int = 96): Icon {
    // Нормализуем размер, чтобы не переполнять Binder.
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val oldBounds = android.graphics.Rect(drawable.bounds)
    val width = drawable.intrinsicWidth.coerceAtLeast(1)
    val height = drawable.intrinsicHeight.coerceAtLeast(1)
    val scale = minOf(size.toFloat() / width, size.toFloat() / height)
    val drawWidth = (width * scale).toInt().coerceAtLeast(1)
    val drawHeight = (height * scale).toInt().coerceAtLeast(1)
    val left = (size - drawWidth) / 2
    val top = (size - drawHeight) / 2
    drawable.setBounds(left, top, left + drawWidth, top + drawHeight)
    try {
        drawable.draw(Canvas(bitmap))
    } finally {
        drawable.bounds = oldBounds
    }
    return Icon.createWithBitmap(bitmap)
}

/**
 * BroadcastReceiver для обработки нажатий на кастомные кнопки внутри развернутого Hyper Island.
 */
class HyperIslandActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != HyperIslandPayloadBuilder.ACTION_CUSTOM_ISLAND_CLICK) return
        val actionTypeStr = intent.getStringExtra(HyperIslandPayloadBuilder.EXTRA_ACTION_TYPE) ?: return
        val notifId = intent.getIntExtra(HyperIslandPayloadBuilder.EXTRA_NOTIFICATION_ID, 0)
        if (intent.getBooleanExtra(EXTRA_PROTECTED_ISLAND, false) && IslandPrivacy.isLocked(context)) return
        if (!IslandPreferences.settings.value.enabled && actionTypeStr != CustomActionType.DISMISS_ISLAND.name) return
        IslandFileLog.record(context, "island_action_$actionTypeStr")
        if (actionTypeStr == "TOGGLE_TIMER") {
            IslandCountdownTimers.toggle(context.applicationContext, notifId)
            return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        when (runCatching { CustomActionType.valueOf(actionTypeStr) }.getOrNull()) {
            CustomActionType.COPY_REGEX_GROUP_1 -> {
                val clipValue = intent.getStringExtra(HyperIslandPayloadBuilder.EXTRA_CLIPBOARD_TEXT) ?: ""
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("HyperIsland", clipValue))
                Toast.makeText(context, tr("Скопировано: ") + clipValue, Toast.LENGTH_SHORT).show()
                if (notifId != 0) nm.cancel(notifId)
            }
            CustomActionType.OPEN_SOURCE_APP -> {
                val pkg = intent.getStringExtra(HyperIslandPayloadBuilder.EXTRA_TARGET_PACKAGE) ?: ""
                val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                }
            }
            CustomActionType.DISMISS_ISLAND -> {
                if (notifId != 0) IslandLifecycle.dismiss(context, notifId)
            }
            CustomActionType.MUTE_RINGER -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val changed = runCatching {
                    am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    am.ringerMode == AudioManager.RINGER_MODE_VIBRATE
                }.getOrDefault(false)
                Toast.makeText(context, tr(if (changed) "Включен режим вибрации" else
                    "Система запретила изменение режима звука"), Toast.LENGTH_LONG).show()
            }
            else -> {}
        }
    }
}

// ============================================================================
// 8. ПОЛЬЗОВАТЕЛЬСКИЙ ИНТЕРФЕЙС (JETPACK COMPOSE MATERIAL 3)
// ============================================================================

/** Остров не показывается поверх собственного приложения: после «Тест» сворачиваем его. */
private fun minimizeForIslandTest(context: Context) {
    Toast.makeText(context, tr("Сворачиваю приложение — остров появится на экране"), Toast.LENGTH_SHORT).show()
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        var current: Context? = context
        while (current is android.content.ContextWrapper) {
            if (current is android.app.Activity) {
                current.moveTaskToBack(true)
                return@postDelayed
            }
            current = current.baseContext
        }
    }, 350L)
}

private const val TEST_ISLAND_NOTIFICATION_ID = 99999
private const val TEST_TIMER_NOTIFICATION_ID = 99998

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(LocalizedContext(newBase))

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(this, tr("Без разрешения POST_NOTIFICATIONS остров не будет показан"), Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        IslandKeepAliveService.start(applicationContext)
        requestNotificationPermissionIfNeeded()
        setContent {
            HyperOsTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    HyperIslandStudioScreen()
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val alreadyGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!alreadyGranted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HyperIslandStudioScreen() {
    val context = LocalContext.current
    val rules by IslandRuleRepository.rules.collectAsState()
    val logs by IslandRuleRepository.logs.collectAsState()
    val settings by IslandPreferences.settings.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var editingRuleId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingRule = rules.firstOrNull { it.id == editingRuleId }
    val currentTab = if (selectedTab == 1 && editingRule == null) 0 else selectedTab
    fun openRule(rule: IslandAutomationRule) {
        editingRuleId = rule.id
        selectedTab = 1
    }
    fun saveAndOpen(rule: IslandAutomationRule) {
        IslandRuleRepository.addOrUpdateRule(context, rule)
        openRule(rule)
    }
    var diagReport by remember { mutableStateOf<HyperOsDiagnosticReport?>(null) }
    var diagnosticRefresh by remember { mutableIntStateOf(0) }
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    LaunchedEffect(currentTab, lifecycle, diagnosticRefresh) {
        if (currentTab != 3 || lifecycle == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Some HyperOS switches commit after Settings hands focus back to the app.
            while (true) {
                diagReport = withContext(Dispatchers.IO) { HyperOsDiagnostics.runDiagnostics(context) }
                delay(1_500)
            }
        }
    }
    BackHandler(currentTab == 1) {
        selectedTab = 0
        editingRuleId = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    if (currentTab == 1) {
                        IconButton(onClick = { selectedTab = 0; editingRuleId = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "К правилам")
                        }
                    }
                },
                title = {
                    Text(when (currentTab) {
                        1 -> editingRule?.name?.ifBlank { "Настройка правила" } ?: "Настройка правила"
                        2 -> "Логи"
                        3 -> "Система"
                        4 -> tr("Плитки")
                        else -> "Правила"
                    },
                        modifier = if (currentTab == 1) Modifier.ruleTextMarquee() else Modifier,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    if (currentTab != 4) IconButton(
                        enabled = settings.enabled,
                        onClick = { testIsland(context, editingRule ?: rules.firstOrNull() ?: IslandAutomationRule()) },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = tr("Тест острова"))
                    }
                }
            )
        },
        bottomBar = {
            if (currentTab != 1) HyperOsBottomBar {
                HyperOsDestination("Правила", Icons.Default.Tune, currentTab == 0) { selectedTab = 0 }
                HyperOsDestination(tr("Плитки"), Icons.Default.Dashboard, currentTab == 4) { selectedTab = 4 }
                HyperOsDestination("Логи", Icons.Default.Article, currentTab == 2) { selectedTab = 2 }
                HyperOsDestination("Система", Icons.Default.Settings, currentTab == 3) { selectedTab = 3 }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding).imePadding().fillMaxSize()) {
            when (currentTab) {
                0 -> RulesAndTriggersTab(
                    rules = rules,
                    onSelectForEdit = ::openRule,
                    onCreateNew = { template ->
                        saveAndOpen(template ?: IslandAutomationRule(name = tr("Правило #") + (rules.size + 1)))
                    },
                    onDuplicate = { rule ->
                        saveAndOpen(rule.copy(id = UUID.randomUUID().toString(), name = "${rule.name} (${tr("Копия")})"))
                    },
                    onTest = { testIsland(context, it) },
                    testEnabled = settings.enabled,
                    onToggle = { id, enabled -> IslandRuleRepository.toggleRule(context, id, enabled) },
                    onDelete = { id -> IslandRuleRepository.deleteRule(context, id) },
                    onStartCustomTimer = { seconds, rule ->
                        if (settings.enabled) startIslandCountdownTimer(context, seconds, rule)
                        else Toast.makeText(context, tr("HI Studio выключен"), Toast.LENGTH_SHORT).show()
                    }
                )

                1 -> if (editingRule != null) {
                    IslandVisualConstructorTab(
                        rule = editingRule,
                        onRuleChanged = { updated ->
                            IslandRuleRepository.addOrUpdateRule(context, updated)
                        }
                    )
                }

                2 -> IslandLogsScreen(logs, ::openRule)

                4 -> StudioNotificationScreen(settings.ongoingNotification, settings.enabled) { updated ->
                    IslandPreferences.change(context, IslandPreferences.settings.value.copy(ongoingNotification = updated))
                }

                3 -> {
                    val report = diagReport
                    if (report == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    } else SystemDiagnosticsTab(report = report, onRefresh = { diagnosticRefresh++ })
                }
            }
        }
    }
}

private fun testIsland(context: Context, rule: IslandAutomationRule) {
    if (rule.visual.isMediaIsland) {
        Toast.makeText(context, tr("Для проверки запустите плеер, выбранный в правиле"), Toast.LENGTH_LONG).show()
        return
    }
    if (rule.trigger.sourceType == TriggerSourceType.CUSTOM_TIMER) {
        IslandCountdownTimers.start(context, rule.trigger.timerDurationSeconds, rule, TEST_TIMER_NOTIFICATION_ID)
        minimizeForIslandTest(context)
        return
    }
    val event = sampleEventContext(rule.trigger, rule.visual.defaultProgressValue.coerceIn(0, 100))
    val json = postIslandSafely(context, TEST_ISLAND_NOTIFICATION_ID, rule, event)
    if (json == null) {
        Toast.makeText(context, tr("Не удалось отправить: подробности во вкладке логов"), Toast.LENGTH_LONG).show()
        return
    }
    IslandRuleRepository.appendLog(IslandEventLog(
        timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
        ruleName = tr("[ТЕСТ] ") + rule.name,
        triggerType = rule.trigger.sourceType.title,
        summary = if (rule.visual.hideOnLockscreen) "Защищённое уведомление" else "${event.title} | ${event.text}",
        generatedJson = if (rule.visual.hideOnLockscreen) "" else json
    ))
    minimizeForIslandTest(context)
}

private val LocalStageSlots = compositionLocalOf { Pair(false, null as IslandEditorField?) }

@Composable
private fun Modifier.stageSlot(field: IslandEditorField, onEdit: (IslandEditorField) -> Unit): Modifier {
    val (showSlots, active) = LocalStageSlots.current
    val accent = MaterialTheme.colorScheme.primary
    return clickable(onClickLabel = tr(field.label)) { onEdit(field) }.drawWithContent {
        drawContent()
        if (showSlots || active == field) {
            val selected = active == field
            drawRoundRect(
                color = accent.copy(alpha = if (selected) 1f else .65f),
                cornerRadius = CornerRadius(5.dp.toPx()),
                style = Stroke(if (selected) 2.dp.toPx() else 1.dp.toPx(),
                    pathEffect = if (selected) null else PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())))
            )
        }
    }
}

@Composable
private fun IslandPreviewText(
    title: String,
    titleColor: Color,
    titleField: IslandEditorField,
    onEdit: (IslandEditorField) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    labelField: IslandEditorField = titleField,
    detail: String = "",
    detailField: IslandEditorField = titleField,
    alignEnd: Boolean = false
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // The status-bar template uses device dimensions, rather than app font scaling.
    val titleStyle = TextStyle(fontSize = with(density) { 11.dp.toSp() })
    val detailStyle = TextStyle(fontSize = with(density) { 9.dp.toSp() })
    BoxWithConstraints(modifier, contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart) {
        fun width(text: String, style: TextStyle) =
            measurer.measure(text, style, maxLines = 1, softWrap = false).size.width

        // HyperOS lays out the text on one line and drops secondary text if it doesn't fit.
        val available = with(density) { maxWidth.roundToPx() }
        val gap = with(density) { 2.dp.roundToPx() }
        val titleWidth = width(title, titleStyle)
        val labelWidth = if (label.isBlank()) 0 else width(label, detailStyle) + gap
        val showLabel = labelWidth > 0 && titleWidth + labelWidth <= available
        val showDetail = detail.isNotBlank() &&
            titleWidth + (if (showLabel) labelWidth else 0) + width(detail, detailStyle) + gap <= available
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (showLabel) Text(label, style = detailStyle, color = Color.LightGray, maxLines = 1,
                 modifier = Modifier.stageSlot(labelField, onEdit))
            Text(title, style = titleStyle, color = titleColor, maxLines = 1, softWrap = false,
                 modifier = Modifier.stageSlot(titleField, onEdit)
                    .padding(vertical = 5.dp).ruleTextMarquee())
            if (showDetail) Text(detail, style = detailStyle, color = Color.LightGray, maxLines = 1,
                 modifier = Modifier.stageSlot(detailField, onEdit))
        }
    }
}

@Composable
private fun LiveIslandPreviewCard(
    visual: IslandVisualConfig,
    trigger: TriggerConditionConfig,
    previewPager: PagerState,
    activeSlot: IslandEditorField?,
    onVisualChange: (IslandVisualConfig) -> Unit,
    onEdit: (IslandEditorField) -> Unit
) {
    val context = LocalContext.current
    val sampleCtx = remember(visual.defaultProgressValue, trigger) {
        sampleEventContext(trigger, visual.defaultProgressValue)
    }
    val colors = remember(context, visual, sampleCtx) { visual.resolveColors(context, sampleCtx) }
    val fallbackIcon = remember(context) { Icon.createWithResource(context, R.drawable.ic_island_notification) }

    val accentColor = remember(colors.highlightColorHex) {
        Color(AndroidColor.parseColor(validAccentColor(colors.highlightColorHex)))
    }
    val cardAccentColor = remember(colors.highlightColorHex, colors.cardAccentColorHex) {
        Color(AndroidColor.parseColor(validAccentColor(
            colors.cardAccentColorHex.takeIf { it.isNotBlank() } ?: colors.highlightColorHex
        )))
    }

    val show = visual.presentation(sampleCtx)
    val text = visual.focusText(sampleCtx, show)
    val rightZone = show.rightZone
    val rightValue = show.rightValue
    val timer = trigger.sourceType == TriggerSourceType.CUSTOM_TIMER
    val valueField = if (timer || visual.bigRightZoneType == BigIslandRightZoneType.ICON_ONLY) {
        IslandEditorField.RIGHT_MODULE
    } else IslandEditorField.RIGHT_VALUE
    val labelField = if (visual.bigRightZoneType == BigIslandRightZoneType.TEXT_PAIR) {
        IslandEditorField.RIGHT_LABEL
    } else IslandEditorField.RIGHT_MODULE
    val rightContentField = if (visual.bigRightZoneType == BigIslandRightZoneType.ICON_ONLY) {
        IslandEditorField.RIGHT_MODULE
    } else IslandEditorField.RIGHT_CONTENT
    var showSlots by rememberSaveable { mutableStateOf(true) }
    val haptic = LocalHapticFeedback.current
    val canSwap = !timer && rightZone == BigIslandRightZoneType.TEXT_PAIR &&
        visual.bigRightZoneType == BigIslandRightZoneType.TEXT_PAIR
    val swap by rememberUpdatedState {
        val leftTitle = visual.bigLeftFrontTitleTemplate.ifBlank { visual.bigLeftTitleTemplate }
        val rightTitle = visual.bigRightTitleTemplate.ifBlank { visual.smallIslandTextTemplate }
        onVisualChange(visual.copy(
            bigLeftFrontTitleTemplate = rightTitle,
            bigLeftTitleTemplate = rightTitle,
            bigRightTitleTemplate = leftTitle,
            smallIslandTextTemplate = leftTitle,
            bigLeftContentTemplate = visual.bigRightContentTemplate,
            bigRightContentTemplate = visual.bigLeftContentTemplate,
            bigLeftIconSource = visual.bigRightIconSource,
            bigRightIconSource = visual.bigLeftIconSource,
            bigLeftUseHighlight = visual.accentValueText,
            accentValueText = visual.bigLeftUseHighlight
        ))
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    @Composable
    fun Modifier.edit(field: IslandEditorField) = stageSlot(field, onEdit)

    @Composable
    fun IconSlot(source: IslandIconSource, size: Int = 20) {
        if (source == IslandIconSource.NONE) return
        Box(
            Modifier.size(size.dp).edit(IslandEditorField.ICON),
            contentAlignment = Alignment.Center
        ) {
            if (visual.animatedHourglass || source == IslandIconSource.HOURGLASS) {
                Icon(Icons.Default.HourglassBottom, "Иконка острова", Modifier.size(size.dp), tint = accentColor)
            } else {
                val drawable = remember(context, source, sampleCtx, fallbackIcon) {
                    HyperIslandPayloadBuilder.resolveIcon(source, sampleCtx, fallbackIcon)?.loadDrawable(context)
                }
                if (drawable != null) AndroidAppIcon(drawable, Modifier.fillMaxSize())
            }
        }
    }
    val progress by animateFloatAsState(
        ((sampleCtx.progressPercent() ?: 0) / 100f).coerceIn(0f, 1f),
        animationSpec = tween(450), label = "Прогресс острова"
    )
    val page = IslandPreviewPage.entries[previewPager.settledPage]
    val previewScope = rememberCoroutineScope()

    HyperOsCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (page == IslandPreviewPage.ISLAND && canSwap) "Нажмите на слот или перетащите для обмена"
                    else "Предпросмотр · нажмите на элемент для настройки", Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (page == IslandPreviewPage.ISLAND && canSwap) {
                    IconButton(onClick = { swap() }) { Icon(Icons.Default.SwapHoriz, tr("Поменять слоты местами")) }
                }
                IconToggleButton(showSlots, { showSlots = it }) {
                    Icon(Icons.Default.GridView, tr("Подсветка слотов"),
                        tint = if (showSlots) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            CompositionLocalProvider(LocalStageSlots provides (showSlots to activeSlot)) {
            StudioAdaptivePager(previewPager, pageSpacing = 12.dp, fitPreview = true) { pageIndex ->
            val shownPage = IslandPreviewPage.entries[pageIndex]
            if (shownPage == IslandPreviewPage.SMALL) {
                if (visual.smallIslandIconSource == IslandIconSource.NONE) {
                    Text("В малом острове нет иконки", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.edit(IslandEditorField.ICON).padding(vertical = 8.dp))
                } else Box(
                    modifier = Modifier.size(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (sampleCtx.progressPercent() != null && !timer) {
                        CircularProgressIndicator({ progress }, Modifier.size(24.dp), color = accentColor, strokeWidth = 2.dp)
                    }
                    IconSlot(visual.smallIslandIconSource, 18)
                }
            }

            if (shownPage == IslandPreviewPage.ISLAND) {
                val valueColor = if (visual.accentValueText) accentColor else Color.White
                val drag = if (canSwap) Modifier.pointerInput(haptic) {
                    var start = 0f
                    var target = 0f
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            start = it.x
                            target = start
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragEnd = {
                            if ((start < size.width / 2f) != (target < size.width / 2f) &&
                                target in 0f..size.width.toFloat()) swap()
                        }
                    ) { change, amount ->
                        change.consume()
                        target += amount.x
                    }
                } else Modifier
                Row(
                    // Use the physical size of the HyperIsland status-bar capsule.
                    modifier = Modifier.width(168.dp).height(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .then(drag)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Зона А (imageTextInfoLeft)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        IconSlot(visual.bigLeftIconSource)
                        IslandPreviewText(text.leftTitle, if (visual.bigLeftUseHighlight) accentColor else Color.White,
                            IslandEditorField.LEFT_TITLE, onEdit, Modifier.weight(1f),
                            detail = text.leftContent, detailField = IslandEditorField.LEFT_CONTENT)
                    }

                    Spacer(Modifier.width(26.dp))

                    // Зона Б (Правая часть большого острова)
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End)) {
                        when (rightZone) {
                            BigIslandRightZoneType.ICON_ONLY ->
                                if (visual.bigRightZoneType == BigIslandRightZoneType.ICON_ONLY) {
                                    IconSlot(visual.bigRightIconSource)
                                }
                            BigIslandRightZoneType.CIRCULAR_PROGRESS -> {
                                IslandPreviewText(rightValue, valueColor, valueField, onEdit, Modifier.weight(1f), alignEnd = true)
                                val module = Modifier.size(20.dp).edit(IslandEditorField.RIGHT_MODULE)
                                if (trigger.sourceType == TriggerSourceType.BATTERY_CHARGING) {
                                    Icon(Icons.Default.BatteryChargingFull, "Модуль зарядки", module, tint = accentColor)
                                } else if (sampleCtx.progressPercent() != null) {
                                    CircularProgressIndicator({ progress }, module, color = accentColor, strokeWidth = 2.dp)
                                }
                            }
                            else -> {
                                val textPair = rightZone == BigIslandRightZoneType.TEXT_PAIR
                                IslandPreviewText(rightValue, valueColor, valueField, onEdit, Modifier.weight(1f),
                                    label = if (textPair) text.rightLabel else "", labelField = labelField,
                                    detail = text.rightContent, detailField = rightContentField, alignEnd = true)
                            }
                        }
                    }
                }
            }
            if (shownPage == IslandPreviewPage.CARD) {
                val dark = isSystemInDarkTheme()
                val focusOptions = visual.nativeOptions.takeIf {
                    visual.editorMode(LiveUpdates.isSupported(context)) == IslandEditorMode.FOCUS
                } ?: IslandNativeOptions()
                val cardBg = runCatching { Color(AndroidColor.parseColor(colors.backgroundColorHex)) }
                    .getOrDefault(MaterialTheme.colorScheme.surface)
                val cardTitle = Color(AndroidColor.parseColor(validColorOrDefault(
                    if (dark) colors.titleColorDarkHex else colors.titleColorHex, if (dark) "#F2F2F5" else "#17181C")))
                val cardContent = Color(AndroidColor.parseColor(validColorOrDefault(
                    if (dark) colors.contentColorDarkHex else colors.contentColorHex, if (dark) "#A8A8AD" else "#5B5B60")))
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(cardBg).padding(horizontal = 12.dp, vertical = 4.dp)) {
                    val badge = TemplateVariableEngine.render(focusOptions.badgeTemplate, sampleCtx).trim()
                    if (badge.isNotEmpty()) {
                        Text(badge, color = cardTitle, fontSize = 11.sp, maxLines = 1, softWrap = false,
                            modifier = Modifier.edit(IslandEditorField.CARD_BADGE).clip(CircleShape)
                                .background(cardAccentColor.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 2.dp)
                                .ruleTextMarquee())
                    }
                    Text(text.cardTitle,
                        color = cardTitle, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 80.dp)
                            .edit(IslandEditorField.CARD_TITLE).padding(vertical = 4.dp)
                            .verticalScroll(rememberScrollState()))
                    if (text.cardContent.isNotBlank()) Text(text.cardContent,
                        color = cardContent, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 96.dp)
                            .edit(IslandEditorField.CARD_CONTENT).padding(vertical = 4.dp)
                            .verticalScroll(rememberScrollState()))
                    val first = TemplateVariableEngine.render(focusOptions.primaryTemplate, sampleCtx).trim()
                    val second = TemplateVariableEngine.render(focusOptions.secondaryTemplate, sampleCtx).trim()
                    val block = when (focusOptions.accessory) {
                        FocusCardAccessory.STAGES -> sampleCtx.progressPercent()?.let { "$it%" + tr(" · Этапов: ") + focusOptions.stageCount }.orEmpty()
                        FocusCardAccessory.COMPARISON -> if (first.isNotEmpty() && second.isNotEmpty()) "$first · $second" else ""
                        FocusCardAccessory.CALLOUT -> if (first.isNotEmpty()) listOf(first, second).filter(String::isNotEmpty).joinToString(" · ") else ""
                        FocusCardAccessory.STANDARD -> ""
                    }
                    if (block.isNotEmpty()) {
                        Text(block, color = cardTitle, fontSize = 13.sp, maxLines = 1, softWrap = false,
                            modifier = Modifier.fillMaxWidth().edit(IslandEditorField.CARD_BLOCK)
                                .clip(RoundedCornerShape(8.dp)).background(cardAccentColor.copy(alpha = 0.12f)).padding(6.dp)
                                .ruleTextMarquee())
                    }
                    if (!timer && visual.actionMode != CustomActionType.NONE) {
                        Text(visual.actionMode.label, color = cardTitle, style = MaterialTheme.typography.labelMedium,
                            maxLines = 1, softWrap = false,
                            modifier = Modifier.padding(vertical = 4.dp).clip(CircleShape)
                                .background(cardAccentColor.copy(alpha = 0.16f))
                                .edit(IslandEditorField.CARD_ACTION)
                                .padding(horizontal = 10.dp, vertical = 5.dp).ruleTextMarquee())
                    }
                }
            }
            }
            }
            StudioSegments(IslandPreviewPage.entries, previewPager, IslandPreviewPage::label,
                Modifier.padding(top = 8.dp)) { target ->
                previewScope.launch { previewPager.animateScrollToPage(target.ordinal) }
            }
        }
    }
}

private enum class IslandPreviewPage(val label: String) {
    SMALL("Малый"), ISLAND("Большой"), CARD("Карточка")
}

private fun sourceName(source: TriggerSourceType): String = when (source) {
    TriggerSourceType.NOTIFICATION -> "Уведомление"
    TriggerSourceType.BATTERY_CHARGING -> "Зарядка"
    TriggerSourceType.BLUETOOTH_EVENT -> "Bluetooth"
    TriggerSourceType.NETWORK_CONNECTIVITY -> "Подключение к сети"
    TriggerSourceType.AUDIO_RINGER_HEADSET -> "Звук и наушники"
    TriggerSourceType.CLIPBOARD_MATCH -> "Буфер обмена"
    TriggerSourceType.SCREEN_UNLOCK -> "Разблокировка"
    TriggerSourceType.CUSTOM_TIMER -> "Таймер"
}

private fun sourceHint(source: TriggerSourceType): String = when (source) {
    TriggerSourceType.NOTIFICATION -> "Сообщения, коды и прогресс из приложений"
    TriggerSourceType.BATTERY_CHARGING -> "Подключение питания и уровень батареи"
    TriggerSourceType.BLUETOOTH_EVENT -> "Подключение и отключение устройств"
    TriggerSourceType.NETWORK_CONNECTIVITY -> "Wi-Fi, мобильная сеть и VPN"
    TriggerSourceType.AUDIO_RINGER_HEADSET -> "Режим звука и подключение гарнитуры"
    TriggerSourceType.CLIPBOARD_MATCH -> "Текст, скопированный при открытом приложении"
    TriggerSourceType.SCREEN_UNLOCK -> "Событие при разблокировке экрана"
    TriggerSourceType.CUSTOM_TIMER -> "Обратный отсчёт и фокус-сессии"
}

private fun sourceIcon(source: TriggerSourceType): ImageVector = when (source) {
    TriggerSourceType.NOTIFICATION -> Icons.Default.Notifications
    TriggerSourceType.BATTERY_CHARGING -> Icons.Default.BatteryChargingFull
    TriggerSourceType.BLUETOOTH_EVENT -> Icons.Default.Bluetooth
    TriggerSourceType.NETWORK_CONNECTIVITY -> Icons.Default.Wifi
    TriggerSourceType.AUDIO_RINGER_HEADSET -> Icons.Default.Headphones
    TriggerSourceType.CLIPBOARD_MATCH -> Icons.Default.ContentPaste
    TriggerSourceType.SCREEN_UNLOCK -> Icons.Default.LockOpen
    TriggerSourceType.CUSTOM_TIMER -> Icons.Default.Timer
}

@Composable
private fun EditorSection(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expandedInitially: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(expandedInitially) }
    HyperOsCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            HyperOsSettingsIcon(icon)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
internal fun SettingToggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        HyperOsSwitch(checked, onChange, Modifier.semantics { contentDescription = title })
    }
}

@Composable
private fun PackagePickerField(
    trigger: TriggerConditionConfig,
    onSelectionChange: (TriggerConditionConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var pickerOpen by remember { mutableStateOf(false) }
    val selection = remember(trigger) { PackagePickerSelection.from(trigger) }
    val partial = selection.channels.values.count { !it.allChannels }

    HyperOsButton(onClick = { pickerOpen = true }, modifier = modifier.fillMaxWidth()) {
        Icon(Icons.Default.Apps, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text("Выбрать приложения и каналы", fontWeight = FontWeight.Medium)
            Text(
                when {
                    selection.allApps -> buildString {
                        append(tr("Все приложения"))
                        if (selection.excluded.isNotEmpty()) append(tr(" · исключено: ") + selection.excluded.size)
                        if (partial > 0) append(tr(" · свои каналы: ") + partial)
                    }
                    selection.included.isEmpty() -> tr("Ничего не выбрано")
                    partial == 0 -> "${tr("Выбрано приложений: ")}${selection.included.size}${tr(" · все каналы")}"
                    else -> "${tr("Приложений: ")}${selection.included.size}${tr(" · свои каналы: ")}$partial"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null)
    }
    if (selection.included.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            selection.included.forEach { pkg ->
                val channels = selection.channels[pkg]
                val detail = when {
                    channels == null || channels.allChannels -> tr("все каналы")
                    channels.channelIds.isEmpty() -> tr("без каналов")
                    else -> "${tr("каналы: ")}${channels.channelIds.size}"
                }
                InputChip(
                    selected = true,
                    onClick = { onSelectionChange(selection.withApp(pkg, false).applyTo(trigger)) },
                    label = { Text("$pkg · $detail", maxLines = 1, softWrap = false) },
                    trailingIcon = { Icon(Icons.Default.Close, tr("Убрать приложение"), Modifier.size(16.dp)) }
                )
            }
        }
    }
    if (pickerOpen) {
        PackageChannelPickerSheet(
            initialSelection = selection,
            onApply = { next ->
                pickerOpen = false
                if (next != selection) onSelectionChange(next.applyTo(trigger))
            },
            onDismiss = { pickerOpen = false }
        )
    }
}

@Composable
private fun AndroidAppIcon(drawable: Drawable, modifier: Modifier = Modifier.size(38.dp)) {
    val bitmap = remember(drawable) {
        runCatching {
            val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, 64, 64)
            drawable.draw(canvas)
            bmp
        }.getOrNull()
    }
    if (bitmap != null) Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = null,
        modifier = modifier
    )
}

@Composable
private fun FlowRowChips(items: List<String>, label: (String) -> String = { it }, onRemove: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            InputChip(
                selected = true,
                onClick = { onRemove(item) },
                label = { Text(label(item), maxLines = 1) },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Убрать", modifier = Modifier.size(16.dp)) }
            )
        }
    }
}

internal val userFriendlyPalette = listOf(
    "#FFFFFF", "#F4F4F6", "#DDE1E7", "#9AA0AA", "#5B5B60", "#17181C", "#1C1D21",
    "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5", "#2196F3", "#03A9F4",
    "#00BCD4", "#009688", "#4CAF50", "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107",
    "#FF9800", "#FF5722", "#795548"
)

@Composable
private fun PaletteColorField(
    label: String,
    value: String,
    onColorSelected: (String) -> Unit,
    allowSystemDefault: Boolean = false,
    allowAuto: Boolean = false,
    allowInherit: Boolean = false
) {
    AdaptiveColorPill(
        label = label,
        value = value,
        onColorSelected = onColorSelected,
        allowSystemDefault = allowSystemDefault,
        allowAuto = allowAuto,
        allowInherit = allowInherit
    )
}

internal fun colorName(hex: String): String = when (hex.uppercase()) {
    "AUTO" -> "Авто · по иконке приложения"
    "#FFFFFF" -> "Белый"
    "#17181C", "#1C1D21" -> "Почти чёрный"
    "#F44336" -> "Красный"
    "#E91E63" -> "Розовый"
    "#9C27B0", "#673AB7" -> "Фиолетовый"
    "#3F51B5", "#2196F3", "#03A9F4" -> "Синий"
    "#009688", "#00BCD4" -> "Бирюзовый"
    "#4CAF50", "#8BC34A" -> "Зелёный"
    "#FFC107", "#FFEB3B" -> "Жёлтый"
    "#FF9800", "#FF5722" -> "Оранжевый"
    "" -> "Цвет темы устройства"
    else -> "Выбранный цвет"
}

internal fun TriggerConditionConfig.hasTemplateToken(token: String): Boolean = when (token) {
    "{regex_1}", "{regex_2}" -> sourceType.providesRegex && effectiveRegexFilters.any { it.pattern.isNotBlank() }
    "{progress_pct}", "{progress}" -> sourceType.providesProgress
    "{channel}", "{bigtext}", "{subtext}", "{pkg}" -> sourceType == TriggerSourceType.NOTIFICATION
    "{battery_pct}", "{charging_status}", "{battery_temp}" -> sourceType == TriggerSourceType.BATTERY_CHARGING
    "{bt_device}" -> sourceType == TriggerSourceType.BLUETOOTH_EVENT
    "{net_type}" -> sourceType == TriggerSourceType.NETWORK_CONNECTIVITY
    "{timer}" -> sourceType == TriggerSourceType.CUSTOM_TIMER
    "{ringer_mode}" -> sourceType == TriggerSourceType.AUDIO_RINGER_HEADSET
    "{clipboard}" -> sourceType == TriggerSourceType.CLIPBOARD_MATCH
    else -> true
}

private val TriggerSourceType.providesProgress: Boolean
    get() = this == TriggerSourceType.NOTIFICATION || this == TriggerSourceType.BATTERY_CHARGING ||
        this == TriggerSourceType.CUSTOM_TIMER

private val TriggerSourceType.providesRegex: Boolean
    get() = this == TriggerSourceType.NOTIFICATION || this == TriggerSourceType.CLIPBOARD_MATCH

@Composable
private fun TemplateBuilderField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    placeholder: String? = null,
    trigger: TriggerConditionConfig
) {
    InlineTemplateEditor(
        label = label,
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        placeholder = placeholder,
        trigger = trigger
    )
}

/**
 * Вкладка 1: компактный список правил, контекстные действия и запуск таймера.
 */
@Composable
fun RulesAndTriggersTab(
    rules: List<IslandAutomationRule>,
    onSelectForEdit: (IslandAutomationRule) -> Unit,
    onCreateNew: (IslandAutomationRule?) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onStartCustomTimer: (Int, IslandAutomationRule) -> Unit,
    onDuplicate: (IslandAutomationRule) -> Unit,
    onTest: (IslandAutomationRule) -> Unit,
    testEnabled: Boolean
) {
    var showCreateSheet by rememberSaveable { mutableStateOf(false) }
    var menuRuleId by remember { mutableStateOf<String?>(null) }
    var rulePendingDelete by remember { mutableStateOf<IslandAutomationRule?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Мои острова", style = MaterialTheme.typography.headlineSmall)
                Text(
                    rulesTabEnabledSummary(rules.count { it.enabled }, rules.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HyperOsButton(
                    onClick = { showCreateSheet = true },
                    modifier = Modifier.fillMaxWidth(),
                    prominent = true
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Новое правило")
                }
            }
        }

        if (rules.isEmpty()) {
            item {
                HyperOsCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Пока нет правил", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Создайте первое правило — выберите событие и настройте оформление.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        items(rules, key = { it.id }) { rule ->
            RuleCompactCard(
                rule = rule,
                testEnabled = testEnabled,
                menuExpanded = menuRuleId == rule.id,
                onOpenMenu = { menuRuleId = rule.id },
                onDismissMenu = { if (menuRuleId == rule.id) menuRuleId = null },
                onClick = { onSelectForEdit(rule) },
                onToggle = { onToggle(rule.id, it) },
                onDuplicate = {
                    menuRuleId = null
                    onDuplicate(rule)
                },
                onTest = {
                    menuRuleId = null
                    if (testEnabled) onTest(rule)
                },
                onStartTimer = {
                    menuRuleId = null
                    onStartCustomTimer(rule.trigger.timerDurationSeconds, rule)
                },
                onDelete = {
                    menuRuleId = null
                    rulePendingDelete = rule
                }
            )
        }
    }

    if (showCreateSheet) {
        NewRuleSheet(
            onDismiss = { showCreateSheet = false },
            onCreate = { preset ->
                showCreateSheet = false
                onCreateNew(preset)
            }
        )
    }

    rulePendingDelete?.let { rule ->
        HyperOsDialog(
            onDismissRequest = { rulePendingDelete = null },
            title = { Text("Удалить правило?") },
            text = { Text(rulesTabDeleteMessage(rule.name)) },
            confirmButton = {
                TextButton(onClick = {
                    rulePendingDelete = null
                    onDelete(rule.id)
                }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { rulePendingDelete = null }) { Text("Отмена") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RuleCompactCard(
    rule: IslandAutomationRule,
    testEnabled: Boolean,
    menuExpanded: Boolean,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDuplicate: () -> Unit,
    onTest: () -> Unit,
    onStartTimer: () -> Unit,
    onDelete: () -> Unit
) {
    Box {
        HyperOsCard(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClickLabel = tr("Действия с правилом"),
                    onLongClick = onOpenMenu
                ),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HyperOsSettingsIcon(sourceIcon(rule.trigger.sourceType))
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        rule.name,
                        modifier = Modifier.ruleTextMarquee(),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        compactRuleSubtitle(rule),
                        modifier = Modifier.ruleTextMarquee(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                HyperOsSwitch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.semantics { contentDescription = rule.name }
                )
                Box {
                    IconButton(onClick = onOpenMenu) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = rulesTabActionsFor(rule.name)
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismissMenu) {
                        DropdownMenuItem(
                            text = { Text("Изменить") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                onDismissMenu()
                                onClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Дублировать") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                            onClick = onDuplicate
                        )
                        DropdownMenuItem(
                            text = { Text("Тест") },
                            leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                            enabled = testEnabled,
                            onClick = onTest
                        )
                        if (rule.trigger.sourceType == TriggerSourceType.CUSTOM_TIMER) {
                            DropdownMenuItem(
                                text = { Text("Запустить таймер") },
                                leadingIcon = { Icon(Icons.Default.Timer, contentDescription = null) },
                                onClick = onStartTimer
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = onDelete
                        )
                    }
                }
            }
        }
    }
}

private fun compactRuleSubtitle(rule: IslandAutomationRule): String {
    val source = tr(sourceName(rule.trigger.sourceType))
    val scene = rule.visual.businessScene
    if (scene == IslandBusinessScene.CUSTOM ||
        (rule.trigger.sourceType == TriggerSourceType.CUSTOM_TIMER && scene == IslandBusinessScene.TIMER)
    ) {
        return source
    }
    return "$source · ${tr(scene.label)}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewRuleSheet(
    onDismiss: () -> Unit,
    onCreate: (IslandAutomationRule?) -> Unit
) {
    val presets = remember { IslandRuleRepository.createRuleTemplates() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Новое правило", style = MaterialTheme.typography.titleLarge)
            Text(
                "Начните с готового шаблона или создайте пустое правило.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "Готовые шаблоны",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            presets.forEach { preset ->
                HyperOsCard(
                    modifier = Modifier.fillMaxWidth().clickable { onCreate(preset) },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HyperOsSettingsIcon(sourceIcon(preset.trigger.sourceType))
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                preset.name,
                                modifier = Modifier.ruleTextMarquee(),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                compactRuleSubtitle(preset),
                                modifier = Modifier.ruleTextMarquee(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            HyperOsButton(
                onClick = { onCreate(null) },
                modifier = Modifier.fillMaxWidth(),
                prominent = true
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Пустое правило")
            }
        }
    }
}

/**
 * Вкладка 2: Полный конструктор триггера, макета острова и выводимой информации.
 */
@Composable
fun IslandVisualConstructorTab(
    rule: IslandAutomationRule,
    onRuleChanged: (IslandAutomationRule) -> Unit
) {
    val context = LocalContext.current
    val liveSupported = remember(context) { LiveUpdates.isSupported(context) }
    val mode = rule.visual.editorMode(liveSupported)
    var slot by rememberSaveable(rule.id) { mutableStateOf<IslandEditorField?>(null) }
    val previewPager = rememberPagerState(initialPage = IslandPreviewPage.ISLAND.ordinal) {
        IslandPreviewPage.entries.size
    }
    val settingsPager = rememberPagerState { RuleEditorTab.entries.size }
    val previewPage = IslandPreviewPage.entries[previewPager.settledPage]
    val settingsScope = rememberCoroutineScope()
    val settingsState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val updateVisual: (IslandVisualConfig) -> Unit = { onRuleChanged(rule.copy(visual = it)) }
    val updateRegex: (String) -> Unit = { pattern ->
        val filters = rule.trigger.effectiveRegexFilters
        val updated = if (filters.isEmpty()) listOf(IslandRegexFilter(pattern = pattern))
        else filters.mapIndexed { index, filter -> if (index == 0) filter.copy(pattern = pattern) else filter }
        onRuleChanged(rule.copy(trigger = rule.trigger.copy(
            regexFilters = updated,
            regexPattern = pattern
        )))
    }
    CompositionLocalProvider(LocalRegexPatternUpdater provides updateRegex) {
    Column(Modifier.fillMaxSize()) {
        if (mode == IslandEditorMode.FOCUS) {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                LiveIslandPreviewCard(rule.visual, rule.trigger, previewPager,
                    slot, updateVisual) { slot = it }
            }
        }
        StudioSegments(RuleEditorTab.entries, settingsPager, RuleEditorTab::label,
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { target ->
            settingsScope.launch { settingsPager.animateScrollToPage(target.ordinal) }
        }
        StudioAdaptivePager(
            state = settingsPager,
            pageSpacing = 16.dp,
            modifier = Modifier.weight(1f, fill = false)
        ) { pageIndex ->
            val pageTab = RuleEditorTab.entries[pageIndex]
            settingsState.SaveableStateProvider(pageTab.name) {
                IslandRuleSettings(rule, mode, previewPage, pageTab, { slot = it }, onRuleChanged,
                    Modifier.fillMaxWidth())
            }
        }
    }
    val activeSlot = slot
    if (activeSlot != null && mode == IslandEditorMode.FOCUS) {
        StudioSheet(activeSlot.label, onDismiss = { slot = null }) {
            when (activeSlot) {
                IslandEditorField.ICON -> IslandIconEditor(rule.trigger, rule.visual, updateVisual)
                IslandEditorField.CARD_ACTION -> IslandActionEditor(rule.trigger, rule.visual, updateVisual)
                IslandEditorField.CARD_TITLE, IslandEditorField.CARD_CONTENT, IslandEditorField.CARD_BADGE,
                IslandEditorField.CARD_BLOCK -> FocusNativeCardEditor(rule.trigger, rule.visual, updateVisual, activeSlot)
                else -> FocusLayoutEditor(rule.trigger, rule.visual, updateVisual,
                    left = activeSlot == IslandEditorField.LEFT_TITLE || activeSlot == IslandEditorField.LEFT_CONTENT)
            }
        }
    }
    }
}

private enum class RuleEditorTab(val label: String) {
    APPEARANCE("Вид"), TRIGGER("Триггер"), BEHAVIOR("Поведение")
}

@Composable
private fun IslandRuleSettings(
    rule: IslandAutomationRule,
    mode: IslandEditorMode,
    previewPage: IslandPreviewPage,
    tab: RuleEditorTab,
    onSlot: (IslandEditorField) -> Unit,
    onRuleChanged: (IslandAutomationRule) -> Unit,
    modifier: Modifier
) {
    val updateVisual: (IslandVisualConfig) -> Unit = { onRuleChanged(rule.copy(visual = it)) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (tab) {
            RuleEditorTab.TRIGGER -> TriggerSettings(rule, onRuleChanged)
            RuleEditorTab.APPEARANCE -> IslandAppearanceEditor(rule, mode, previewPage, onSlot, updateVisual)
            RuleEditorTab.BEHAVIOR -> {
                if (rule.trigger.sourceType != TriggerSourceType.CUSTOM_TIMER) {
                    RulePriorityEditor(rule, onRuleChanged)
                }
                SharedRuleBehavior(rule.trigger.sourceType, rule.visual, updateVisual)
                if (mode == IslandEditorMode.FOCUS) {
                    FocusBehaviorEditor(rule.trigger, rule.visual, IslandPreviewPage.ISLAND, updateVisual)
                    FocusBehaviorEditor(rule.trigger, rule.visual, IslandPreviewPage.CARD, updateVisual)
                }
            }
        }
    }
}

@Composable
private fun RulePriorityEditor(rule: IslandAutomationRule, onRuleChanged: (IslandAutomationRule) -> Unit) {
    EditorSection("Приоритет и повторы", "Порядок правил и поведение серии событий", Icons.Default.LowPriority,
        expandedInitially = true) {
        HapticScrubber("Приоритет правила", (0..10).toList(), rule.matchPriority, 0, Int::toString) {
            onRuleChanged(rule.copy(matchPriority = it))
        }
        SettingToggle("Не запускать остальные правила",
            "После показа острова следующие по порядку правила пропускаются",
            rule.stopAfterMatch) { onRuleChanged(rule.copy(stopAfterMatch = it)) }
        // Keep imported custom intervals available while moving through the presets.
        val importedInterval = rememberSaveable(rule.id) { rule.quietIntervalSeconds }
        HapticScrubber("Не раскрывать повторно",
            (listOf(0, 5, 15, 30, 60, 120, 300) + importedInterval).distinct().sorted(),
            rule.quietIntervalSeconds, 0, { if (it == 0) tr("Выключено") else "${it} ${tr("сек")}" }) {
            onRuleChanged(rule.copy(quietIntervalSeconds = it))
        }
        Text("В течение этого интервала новые события обновляют остров без повторного всплытия.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun TriggerSettings(rule: IslandAutomationRule, onRuleChanged: (IslandAutomationRule) -> Unit) {
    val trig = rule.trigger
    var showExtraFilters by rememberSaveable(rule.id) { mutableStateOf(false) }
    var sourceMenuOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HyperOsTextField(
            value = rule.name,
            onValueChange = { onRuleChanged(rule.copy(name = it)) },
            label = { Text("Название правила") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        HyperOsCard(Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Событие", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                Text("Когда запускать", fontSize = 13.sp)
                Box {
                    HyperOsButton(onClick = { sourceMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Bolt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(sourceName(trig.sourceType), modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Start)
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    if (sourceMenuOpen) HyperOsDialog(
                        onDismissRequest = { sourceMenuOpen = false },
                        title = { Text("Выберите событие") },
                        text = {
                            LazyColumn(Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(TriggerSourceType.entries) { src ->
                                    val selected = trig.sourceType == src
                                    Surface(
                                        onClick = {
                                            onRuleChanged(rule.copy(trigger = trig.copy(sourceType = src)))
                                            sourceMenuOpen = false
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                                    ) {
                                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(sourceIcon(src), null, modifier = Modifier.size(22.dp),
                                                tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(sourceName(src), style = MaterialTheme.typography.titleSmall)
                                                Text(sourceHint(src), style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (selected) Icon(Icons.Default.Check, "Выбрано", Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { sourceMenuOpen = false }) { Text("Закрыть") } }
                    )
                }
                Text(sourceHint(trig.sourceType), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HyperOsButton(onClick = {
                    onRuleChanged(rule.copy(visual = recommendedVisual(trig.sourceType)))
                }, modifier = Modifier.fillMaxWidth()) {
                    Text("Применить оформление для этого источника")
                }

                if (trig.sourceType == TriggerSourceType.NOTIFICATION) {
                    PackagePickerField(
                        trigger = trig,
                        onSelectionChange = { onRuleChanged(rule.copy(trigger = it)) }
                    )

                    SettingToggle(
                        "Применять общие слова в уведомлении",
                        "Проверять текст до списка регулярных выражений",
                        trig.applyGeneralKeywords
                    ) { onRuleChanged(rule.copy(trigger = trig.copy(applyGeneralKeywords = it))) }
                    if (trig.applyGeneralKeywords) {
                        HyperOsTextField(
                            value = trig.keywordContains,
                            onValueChange = { onRuleChanged(rule.copy(trigger = trig.copy(keywordContains = it))) },
                            label = { Text("Слова в уведомлении (необязательно)") },
                            placeholder = { Text("код, заказ, доставка") },
                            modifier = Modifier.fillMaxWidth().heightIn(max = 144.dp)
                        )
                    }
                    SettingToggle(
                        "Применять общие стоп-слова",
                        "Отклонять уведомление до проверки выражений",
                        trig.applyGeneralStopWords
                    ) { onRuleChanged(rule.copy(trigger = trig.copy(applyGeneralStopWords = it))) }
                    if (trig.applyGeneralStopWords) {
                        HyperOsTextField(
                            value = trig.spoilerBlockedWords,
                            onValueChange = { onRuleChanged(rule.copy(trigger = trig.copy(spoilerBlockedWords = it))) },
                            label = { Text("Общие стоп-слова (необязательно)") },
                            placeholder = { Text("реклама, акция, спам") },
                            modifier = Modifier.fillMaxWidth().heightIn(max = 144.dp)
                        )
                    }

                    NotificationFilterPresets(trig) { onRuleChanged(rule.copy(trigger = it)) }
                    RegexFiltersEditor(trig) { onRuleChanged(rule.copy(trigger = it)) }
                    TextButton(onClick = { showExtraFilters = !showExtraFilters }) {
                        Icon(if (showExtraFilters) Icons.Default.ExpandLess else Icons.Default.Tune, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (showExtraFilters) "Скрыть фильтры" else "Дополнительные фильтры")
                    }
                    AnimatedVisibility(showExtraFilters) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HyperOsTextField(
                        value = trig.channelIdFilter,
                        onValueChange = { onRuleChanged(rule.copy(trigger = trig.copy(channelIdFilter = it))) },
                        label = { Text("Ручной фильтр по channelId") },
                        placeholder = { Text("messages, promo…") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = trig.onlyWithProgress,
                            onCheckedChange = { onRuleChanged(rule.copy(trigger = trig.copy(onlyWithProgress = it))) }
                        )
                        Text("Только уведомления с прогресс-баром", fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = trig.onlyOngoing,
                            onCheckedChange = { onRuleChanged(rule.copy(trigger = trig.copy(onlyOngoing = it))) }
                        )
                        Text("Только постоянные уведомления", fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = trig.cancelOriginalNotification,
                            onCheckedChange = { onRuleChanged(rule.copy(trigger = trig.copy(cancelOriginalNotification = it))) }
                        )
                        Text("Скрывать исходное уведомление после вывода в остров", fontSize = 13.sp)
                    }
                        }
                    }
                }
                if (trig.sourceType == TriggerSourceType.BATTERY_CHARGING) {
                    SettingToggle("При подключении питания", "Показывать процесс зарядки", trig.triggerOnChargingStart) {
                        onRuleChanged(rule.copy(trigger = trig.copy(triggerOnChargingStart = it)))
                    }
                    if (!rule.visual.dismissOnCompletion) SettingToggle("При отключении питания",
                        "Показать отдельное состояние после отключения", trig.triggerOnChargingStop) {
                        onRuleChanged(rule.copy(trigger = trig.copy(triggerOnChargingStop = it)))
                    }
                }

                if (trig.sourceType == TriggerSourceType.BLUETOOTH_EVENT) {
                    HyperOsTextField(
                        value = trig.bluetoothDeviceNameFilter,
                        onValueChange = { onRuleChanged(rule.copy(trigger = trig.copy(bluetoothDeviceNameFilter = it))) },
                        label = { Text("Фильтр имени Bluetooth-устройства (пусто = любые)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (trig.sourceType == TriggerSourceType.CLIPBOARD_MATCH) {
                    RegexFiltersEditor(trig) { onRuleChanged(rule.copy(trigger = it)) }
                }
                if (trig.sourceType == TriggerSourceType.CUSTOM_TIMER) {
                    HyperOsTextField(
                        value = trig.timerDurationSeconds.toString(),
                        onValueChange = { value -> value.toIntOrNull()?.let {
                            onRuleChanged(rule.copy(trigger = trig.copy(timerDurationSeconds = it.coerceIn(0, 86400))))
                        } },
                        label = { Text("Длительность в секундах (5–86400)") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                }
            }
        }

    }
}

@Composable
private fun NotificationFilterPresets(trigger: TriggerConditionConfig, onChange: (TriggerConditionConfig) -> Unit) {
    val presets = listOf(
        Triple("Код из SMS", "\\b(\\d{4,8})\\b", Icons.Default.Key),
        Triple("Номер заказа", "(?:заказ|order)[^\\d]*(\\d+)", Icons.Default.ShoppingBag),
        Triple("Трек-номер", "\\b([A-Z]{2}\\d{9}[A-Z]{2})\\b", Icons.Default.LocalShipping)
    )
    Text("Быстрые фильтры", style = MaterialTheme.typography.titleSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { (label, pattern, icon) ->
            FilterChip(trigger.effectiveRegexFilters.any { it.pattern == pattern } && trigger.requireRegexMatch,
                {
                    val current = trigger.effectiveRegexFilters
                    val next = if (current.any { it.pattern == pattern }) current
                    else current + IslandRegexFilter(name = label, pattern = pattern)
                    onChange(trigger.copy(
                        regexFilters = next,
                        regexPattern = next.firstOrNull()?.pattern.orEmpty(),
                        requireRegexMatch = true
                    ))
                },
                label = { Text(label) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) }, border = null)
        }
        FilterChip(trigger.onlyWithProgress, { onChange(trigger.copy(onlyWithProgress = !trigger.onlyWithProgress)) },
            label = { Text("Прогресс") },
            leadingIcon = { Icon(Icons.Default.Download, null, Modifier.size(18.dp)) }, border = null)
        FilterChip(!trigger.requireRegexMatch && !trigger.onlyWithProgress,
            { onChange(trigger.copy(requireRegexMatch = false, onlyWithProgress = false)) },
            label = { Text("Без проверки формата") }, border = null)
    }
}

private enum class IslandEditorMode(val label: String) {
    FOCUS("Остров HyperOS"),
    MEDIA("Медиа-остров"),
    LIVE("Live Updates"),
    JSON("Свой JSON")
}

private fun IslandVisualConfig.editorMode(liveSupported: Boolean) = when {
    isMediaIsland -> IslandEditorMode.MEDIA
    liveUpdateMode == LiveUpdateMode.ALWAYS && liveSupported -> IslandEditorMode.LIVE
    useRawJsonOverride -> IslandEditorMode.JSON
    else -> IslandEditorMode.FOCUS
}

private enum class IslandEditorField(val label: String) {
    CARD_TITLE("Заголовок карточки"),
    CARD_CONTENT("Текст карточки"),
    CARD_BADGE("Бейдж"),
    CARD_BLOCK("Дополнительный блок"),
    RIGHT_MODULE("Модуль справа"),
    RIGHT_LABEL("Подпись перед значением"),
    RIGHT_VALUE("Значение справа"),
    RIGHT_CONTENT("Дополнительная строка справа"),
    LEFT_TITLE("Заголовок слева"),
    LEFT_CONTENT("Описание слева"),
    ICON("Иконка в острове"),
    CARD_ACTION("Кнопки карточки")
}

@Composable
private fun IslandAppearanceEditor(
    rule: IslandAutomationRule,
    mode: IslandEditorMode,
    previewPage: IslandPreviewPage,
    onSlot: (IslandEditorField) -> Unit,
    onChange: (IslandVisualConfig) -> Unit
) {
    val context = LocalContext.current
    val trigger = rule.trigger
    val source = trigger.sourceType
    val visual = rule.visual
    val timer = source == TriggerSourceType.CUSTOM_TIMER
    val liveSupported = remember(context) { LiveUpdates.isSupported(context) }
    val cardPage = previewPage == IslandPreviewPage.CARD
    EditorSection("Оформление", mode.label, Icons.Default.Palette, expandedInitially = mode != IslandEditorMode.FOCUS) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceChips(
                IslandEditorMode.entries.filter {
                    when (it) {
                        IslandEditorMode.MEDIA -> source == TriggerSourceType.NOTIFICATION || mode == it
                        IslandEditorMode.LIVE -> liveSupported && (!timer || mode == it)
                        else -> true
                    }
                },
                mode,
                IslandEditorMode::label
            ) { selected ->
                val scene = when {
                    selected == IslandEditorMode.MEDIA -> IslandBusinessScene.MUSIC
                    visual.businessScene == IslandBusinessScene.MUSIC -> recommendedVisual(source).businessScene
                    else -> visual.businessScene
                }
                onChange(visual.copy(
                    businessScene = scene,
                    useMediaSessionIsland = selected == IslandEditorMode.MEDIA,
                    liveUpdateMode = if (selected == IslandEditorMode.LIVE) LiveUpdateMode.ALWAYS else LiveUpdateMode.OFF,
                    useRawJsonOverride = selected == IslandEditorMode.JSON,
                ))
            }
            when (mode) {
                IslandEditorMode.FOCUS -> Unit
                IslandEditorMode.MEDIA -> Text("Работает с реальным уведомлением плеера. Управление передаётся плееру, раскладку выбирает HyperOS.",
                    style = MaterialTheme.typography.bodySmall)
                IslandEditorMode.LIVE -> {
                    TemplateBuilderField("Короткий текст чипа", visual.liveUpdateShortTextTemplate,
                        { onChange(visual.copy(liveUpdateShortTextTemplate = it)) },
                        placeholder = "Пусто — значение события", trigger = trigger)
                    Text("HyperOS оформляет чип сам. Разрешение Live Updates можно проверить во вкладке «Система».",
                        style = MaterialTheme.typography.bodySmall)
                    if (source == TriggerSourceType.NOTIFICATION) {
                        SettingToggle("Иконка исходного уведомления", "В чипе и в шторке", visual.nativeOptions.liveSourceIcon) {
                            onChange(visual.copy(nativeOptions = visual.nativeOptions.copy(liveSourceIcon = it)))
                        }
                    }
                    Text("Текст в карточке", style = MaterialTheme.typography.titleSmall)
                    ChoiceChips(LiveCardStyle.entries, visual.nativeOptions.liveCardStyle, LiveCardStyle::label) {
                        onChange(visual.copy(nativeOptions = visual.nativeOptions.copy(liveCardStyle = it)))
                    }
                    Text("Для событий с прогрессом используется системная карточка прогресса.",
                        style = MaterialTheme.typography.bodySmall)
                }
                IslandEditorMode.JSON -> HyperOsTextField(
                    value = visual.rawParamV2JsonTemplate,
                    onValueChange = { onChange(visual.copy(rawParamV2JsonTemplate = it)) },
                    label = { Text("Шаблон JSON miui.focus.param") },
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                )
            }

        }
    }

    when (mode) {
        IslandEditorMode.MEDIA -> Unit
        IslandEditorMode.JSON, IslandEditorMode.LIVE -> if (!timer) {
            EditorSection("Кнопки карточки", "Действия для этого источника", Icons.Default.TouchApp) {
                IslandActionEditor(trigger, visual, onChange)
            }
        }
        IslandEditorMode.FOCUS -> {
            if (cardPage) {
                StudioSlotButtons(listOf(IslandEditorField.CARD_TITLE, IslandEditorField.CARD_CONTENT,
                    IslandEditorField.CARD_BADGE, IslandEditorField.CARD_BLOCK), onSlot)
                EditorSection("Карточка HyperOS", "Основной блок и системная анимация", Icons.Default.Palette) {
                    FocusNativeCardEditor(trigger, visual, onChange)
                }
                CardColorsEditor(visual, onChange)
                if (!timer) StudioSlotButtons(listOf(IslandEditorField.CARD_ACTION), onSlot)
            } else {
                val fields = if (previewPage == IslandPreviewPage.SMALL) {
                    listOf(IslandEditorField.ICON, IslandEditorField.LEFT_TITLE, IslandEditorField.RIGHT_MODULE)
                } else listOf(IslandEditorField.LEFT_TITLE, IslandEditorField.RIGHT_MODULE, IslandEditorField.ICON)
                StudioSlotButtons(fields, onSlot)
                HyperOsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        PaletteColorField("Цвет острова", visual.highlightColorHex,
                            onColorSelected = { onChange(visual.copy(highlightColorHex = it)) }, allowAuto = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioSlotButtons(fields: List<IslandEditorField>, onSlot: (IslandEditorField) -> Unit) {
    HyperOsCard {
        Column(Modifier.fillMaxWidth()) {
            fields.forEach { field ->
                ListItem(
                    headlineContent = { Text(field.label) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onSlot(field) }
                )
            }
        }
    }
}

@Composable
private fun SharedRuleBehavior(
    source: TriggerSourceType,
    visual: IslandVisualConfig,
    onChange: (IslandVisualConfig) -> Unit
) {
    HyperOsCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingToggle("Скрывать уведомление на экране блокировки",
                "Содержимое заменяется маской ****** до разблокировки",
                visual.hideOnLockscreen) { onChange(visual.copy(hideOnLockscreen = it)) }
            if (source.providesProgress) {
                val detail = when (source) {
                    TriggerSourceType.BATTERY_CHARGING -> "При полном заряде или отключении питания"
                    TriggerSourceType.CUSTOM_TIMER -> "Когда истекает время"
                    else -> "Когда прогресс завершён или исходное уведомление удалено"
                }
                SettingToggle("Убирать после завершения", detail, visual.dismissOnCompletion) {
                    onChange(visual.copy(dismissOnCompletion = it))
                }
            }
        }
    }
}

@Composable
private fun FocusLayoutEditor(
    trigger: TriggerConditionConfig,
    visual: IslandVisualConfig,
    onChange: (IslandVisualConfig) -> Unit,
    left: Boolean
) {
    val source = trigger.sourceType
    val timer = source == TriggerSourceType.CUSTOM_TIMER
    val zone = visual.bigRightZoneType
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!left) {
            Column {
                Text("Модуль справа", style = MaterialTheme.typography.titleSmall)
                IslandModuleCarousel(BigIslandRightZoneType.entries.filter {
                    when (it) {
                        BigIslandRightZoneType.CIRCULAR_PROGRESS -> source.providesProgress || zone == it
                        BigIslandRightZoneType.ANIMATED_TIMER -> timer || zone == it
                        BigIslandRightZoneType.FIXED_DIGITS -> !timer || zone == it
                        else -> true
                    }
                }, zone) { selected ->
                    val leftTemplate = if (visual.usesLeftFrontTitle()) {
                        visual.bigLeftFrontTitleTemplate.ifBlank { visual.bigLeftTitleTemplate }
                    } else visual.bigLeftTitleTemplate
                    val enteringIconOnly = selected == BigIslandRightZoneType.ICON_ONLY
                    val enteringTextPair = selected == BigIslandRightZoneType.TEXT_PAIR
                    onChange(visual.copy(
                        bigRightZoneType = selected,
                        bigLeftTitleTemplate = if (enteringIconOnly) leftTemplate else visual.bigLeftTitleTemplate,
                        bigLeftFrontTitleTemplate = if (enteringIconOnly) visual.bigLeftFrontTitleTemplate else leftTemplate,
                        // «Значение» в TEXT_PAIR и подпись рядом с прогрессом — один слот.
                        bigRightTitleTemplate = if (enteringTextPair) visual.smallIslandTextTemplate else visual.bigRightTitleTemplate,
                        smallIslandTextTemplate = if (zone == BigIslandRightZoneType.TEXT_PAIR && !enteringTextPair)
                            visual.bigRightTitleTemplate else visual.smallIslandTextTemplate,
                        showProgressInIsland = selected == BigIslandRightZoneType.CIRCULAR_PROGRESS || visual.showProgressInIsland
                    ))
                }
            }
            if (zone == BigIslandRightZoneType.TEXT_PAIR) {
                TemplateBuilderField("Подпись перед значением", visual.smallIslandLabelTemplate,
                    { onChange(visual.copy(smallIslandLabelTemplate = it)) },
                     trigger = trigger)
                if (!timer) TemplateBuilderField("Значение", visual.bigRightTitleTemplate,
                    { onChange(visual.copy(bigRightTitleTemplate = it, smallIslandTextTemplate = it)) },
                    placeholder = "Пусто — значение события", trigger = trigger)
            }
            if (zone == BigIslandRightZoneType.CIRCULAR_PROGRESS && !timer) {
                TemplateBuilderField("Значение рядом с прогрессом", visual.smallIslandTextTemplate,
                    { onChange(visual.copy(smallIslandTextTemplate = it)) },
                    placeholder = "Пусто — процент", trigger = trigger)
            }
            if (zone == BigIslandRightZoneType.FIXED_DIGITS || (zone == BigIslandRightZoneType.ANIMATED_TIMER && !timer)) {
                TemplateBuilderField("Цифры", visual.bigRightTitleTemplate,
                    { onChange(visual.copy(bigRightTitleTemplate = it)) },
                    placeholder = if (zone == BigIslandRightZoneType.FIXED_DIGITS) "Например, 125 или 12.5" else null,
                    trigger = trigger)
            }
            if (zone == BigIslandRightZoneType.TEXT_PAIR || zone == BigIslandRightZoneType.ANIMATED_TIMER ||
                zone == BigIslandRightZoneType.FIXED_DIGITS) {
                TemplateBuilderField("Дополнительная строка справа", visual.bigRightContentTemplate,
                    { onChange(visual.copy(bigRightContentTemplate = it)) },
                     trigger = trigger)
            }
            if (zone != BigIslandRightZoneType.ICON_ONLY) {
                SettingToggle("Акцентное значение", "Окрашивать текст справа", visual.accentValueText) {
                    onChange(visual.copy(accentValueText = it))
                }
            }

        } else {
            val usesCompactDescription = visual.usesLeftFrontTitle()
            TemplateBuilderField("Заголовок слева",
                if (usesCompactDescription) visual.bigLeftFrontTitleTemplate.ifBlank { visual.bigLeftTitleTemplate }
                else visual.bigLeftTitleTemplate,
                { onChange(visual.copy(bigLeftFrontTitleTemplate = it, bigLeftTitleTemplate = it)) },
                trigger = trigger)
            TemplateBuilderField("Описание слева", visual.bigLeftContentTemplate,
                { onChange(visual.copy(bigLeftContentTemplate = it)) },
                trigger = trigger)
            SettingToggle("Акцент слева", "Окрашивать заголовок слева", visual.bigLeftUseHighlight) {
                onChange(visual.copy(bigLeftUseHighlight = it))
            }
        }
    }
}


@Composable
private fun IslandIconEditor(
    trigger: TriggerConditionConfig,
    visual: IslandVisualConfig,
    onChange: (IslandVisualConfig) -> Unit
) {
    val source = trigger.sourceType
    val zone = visual.bigRightZoneType
    val iconOptions = if (source == TriggerSourceType.NOTIFICATION) {
        listOf(IslandIconSource.SENDER_AVATAR, IslandIconSource.SOURCE_APP_ICON,
            IslandIconSource.HOURGLASS, IslandIconSource.NONE)
    } else {
        listOf(IslandIconSource.HOURGLASS, IslandIconSource.NONE)
    }
    val selectedIcon = when {
        visual.animatedHourglass || visual.smallIslandIconSource == IslandIconSource.HOURGLASS ->
            IslandIconSource.HOURGLASS
        visual.smallIslandIconSource == IslandIconSource.NONE -> IslandIconSource.NONE
        visual.smallIslandIconSource == IslandIconSource.SENDER_AVATAR ||
            visual.smallIslandIconSource == IslandIconSource.NOTIFICATION_LARGE -> IslandIconSource.SENDER_AVATAR
        else -> IslandIconSource.SOURCE_APP_ICON
    }
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceGrid(iconOptions,
                selectedIcon.takeIf { it in iconOptions } ?: iconOptions.first(),
                { icon ->
                    when (icon) {
                        IslandIconSource.SENDER_AVATAR -> "Аватар"
                        IslandIconSource.SOURCE_APP_ICON -> "Иконка приложения"
                        IslandIconSource.HOURGLASS -> "Песочные часы"
                        IslandIconSource.NONE -> "Без иконки"
                        else -> icon.label
                    }
                }
            ) { icon ->
                val needsText = icon == IslandIconSource.NONE && zone == BigIslandRightZoneType.ICON_ONLY
                onChange(visual.copy(
                    smallIslandIconSource = icon,
                    bigLeftIconSource = icon,
                    bigRightIconSource = icon,
                    animatedHourglass = icon == IslandIconSource.HOURGLASS,
                    bigRightZoneType = if (needsText) BigIslandRightZoneType.TEXT_PAIR else zone,
                    bigLeftFrontTitleTemplate = if (needsText) visual.bigLeftTitleTemplate else visual.bigLeftFrontTitleTemplate
                ))
            }
            Text(
                if (source == TriggerSourceType.NOTIFICATION) {
                    "Если в уведомлении нет аватара, используется иконка приложения."
                } else {
                    "У системных событий нет приложения-источника, поэтому доступны часы или пустая зона."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
}

@Composable
private fun IslandActionEditor(
    trigger: TriggerConditionConfig,
    visual: IslandVisualConfig,
    onChange: (IslandVisualConfig) -> Unit
) {
    if (trigger.sourceType == TriggerSourceType.CUSTOM_TIMER) return
    val notification = trigger.sourceType == TriggerSourceType.NOTIFICATION
    val regex = trigger.hasTemplateToken("{regex_1}")
    val actions = CustomActionType.entries.filter {
        when (it) {
            CustomActionType.FORWARD_ORIGINAL, CustomActionType.OPEN_SOURCE_APP -> notification
            CustomActionType.COPY_REGEX_GROUP_1 -> regex
            else -> true
        }
    }
    val selected = visual.actionMode.takeIf { it in actions } ?: CustomActionType.NONE
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Действие", style = MaterialTheme.typography.titleSmall)
        ChoiceChips(actions, selected, CustomActionType::label) {
            onChange(visual.copy(actionMode = it))
        }
        if (selected != CustomActionType.NONE && selected != CustomActionType.FORWARD_ORIGINAL &&
            !(selected == CustomActionType.COPY_REGEX_GROUP_1 && notification)) {
            TemplateBuilderField("Название кнопки", visual.customActionButtonLabel,
                { onChange(visual.copy(customActionButtonLabel = it)) }, trigger = trigger)
        }
        if (selected != CustomActionType.NONE && !visual.useRawJsonOverride && visual.liveUpdateMode == LiveUpdateMode.OFF) {
            Text("Вид кнопок", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(FocusButtonStyle.entries, visual.nativeOptions.buttonStyle, FocusButtonStyle::label) {
                onChange(visual.copy(nativeOptions = visual.nativeOptions.copy(buttonStyle = it)))
            }
            SettingToggle("Сворачивать после нажатия", "Свернуть карточку после действия",
                visual.nativeOptions.collapseOnAction) {
                onChange(visual.copy(nativeOptions = visual.nativeOptions.copy(collapseOnAction = it)))
            }
        }
    }
}

@Composable
private fun FocusNativeCardEditor(
    trigger: TriggerConditionConfig,
    visual: IslandVisualConfig,
    onChange: (IslandVisualConfig) -> Unit,
    field: IslandEditorField? = null
) {
    val options = visual.nativeOptions
    val notification = trigger.sourceType == TriggerSourceType.NOTIFICATION
    val timer = trigger.sourceType == TriggerSourceType.CUSTOM_TIMER
    fun change(updated: IslandNativeOptions) = onChange(visual.copy(nativeOptions = updated))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (field) {
            IslandEditorField.CARD_TITLE -> TemplateBuilderField("Заголовок карточки", visual.expandedTitleTemplate,
                { onChange(visual.copy(expandedTitleTemplate = it)) }, trigger = trigger)
            IslandEditorField.CARD_CONTENT -> TemplateBuilderField("Текст карточки", visual.expandedContentTemplate,
                { onChange(visual.copy(expandedContentTemplate = it)) }, singleLine = false, trigger = trigger)
            IslandEditorField.CARD_BADGE -> TemplateBuilderField("Бейдж", options.badgeTemplate,
                { change(options.copy(badgeTemplate = it)) }, placeholder = "Например, LIVE", trigger = trigger)
            IslandEditorField.CARD_BLOCK -> {
                ChoiceChips(FocusCardAccessory.entries.filter { it != FocusCardAccessory.STAGES || trigger.sourceType.providesProgress },
                    options.accessory, FocusCardAccessory::label) { change(options.copy(accessory = it)) }
                when (options.accessory) {
                    FocusCardAccessory.STANDARD -> Unit
                    FocusCardAccessory.STAGES -> {
                        Text("Количество этапов", style = MaterialTheme.typography.titleSmall)
                        ChoiceChips((2..8).toList(), options.stageCount, Int::toString) { change(options.copy(stageCount = it)) }
                        Text("Этапы показываются, если источник передаёт числовой прогресс.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    FocusCardAccessory.COMPARISON, FocusCardAccessory.CALLOUT -> {
                        TemplateBuilderField("Первое значение", options.primaryTemplate,
                            { change(options.copy(primaryTemplate = it)) }, trigger = trigger)
                        TemplateBuilderField("Второе значение", options.secondaryTemplate,
                            { change(options.copy(secondaryTemplate = it)) }, trigger = trigger)
                    }
                }
            }
            null -> {
                if (!timer) {
                Text("Основной блок", style = MaterialTheme.typography.titleSmall)
                ChoiceChips(FocusCardHeader.entries.filter { it != FocusCardHeader.CHAT || notification },
                    options.header, FocusCardHeader::label) {
                    change(options.copy(header = it, animation = FocusAnimation.DEFAULT))
                }
                }
                if (options.header == FocusCardHeader.STANDARD || timer) {
                Text("Системная анимация", style = MaterialTheme.typography.titleSmall)
                ChoiceChips(FocusAnimation.entries, options.animation, FocusAnimation::label) {
                    change(options.copy(animation = it))
                }
                }
                if (notification) {
                SettingToggle("Картинка на фоне", "Использовать фото, обложку или большую иконку уведомления",
                    options.artworkBackground) { change(options.copy(artworkBackground = it)) }
                }
                Text("Доступность блоков зависит от версии плагина HyperOS. Проверить на устройстве можно кнопкой «Тест».",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> Unit
        }
    }
}

@Composable
private fun CardColorsEditor(
    visual: IslandVisualConfig,
    onChange: (IslandVisualConfig) -> Unit
) {
    var themeTarget by rememberSaveable { mutableStateOf(IslandColorThemeTarget.LIGHT) }
    EditorSection("Цвета карточки", "Акцент, текст и фон развёрнутой карточки", Icons.Default.Palette) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PaletteColorField("Акцент карточки", visual.cardAccentColorHex,
                onColorSelected = { onChange(visual.copy(cardAccentColorHex = it)) }, allowInherit = true)
            ThemeColorRow(
                label = "Заголовок",
                target = themeTarget,
                onTargetChange = { themeTarget = it },
                lightHex = visual.titleColorHex,
                darkHex = visual.titleColorDarkHex,
                onLight = { onChange(visual.copy(titleColorHex = it)) },
                onDark = { onChange(visual.copy(titleColorDarkHex = it)) },
                onBoth = { onChange(visual.copy(titleColorHex = it, titleColorDarkHex = it)) }
            )
            ThemeColorRow(
                label = "Текст",
                target = themeTarget,
                onTargetChange = { themeTarget = it },
                lightHex = visual.contentColorHex,
                darkHex = visual.contentColorDarkHex,
                onLight = { onChange(visual.copy(contentColorHex = it)) },
                onDark = { onChange(visual.copy(contentColorDarkHex = it)) },
                onBoth = { onChange(visual.copy(contentColorHex = it, contentColorDarkHex = it)) }
            )
            PaletteColorField("Фон карточки", visual.backgroundColorHex,
                { onChange(visual.copy(backgroundColorHex = it)) }, allowSystemDefault = true)
            Text("Пустой акцент карточки использует цвет острова. Светлая и тёмная темы хранят свои цвета независимо.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FocusBehaviorEditor(
    trigger: TriggerConditionConfig,
    visual: IslandVisualConfig,
    page: IslandPreviewPage,
    onChange: (IslandVisualConfig) -> Unit
) {
    val source = trigger.sourceType
    val context = LocalContext.current
    val glowSupported = remember(context) { supportsIslandGlow(context) }
    val cardPage = page == IslandPreviewPage.CARD
    EditorSection(
        if (cardPage) "Поведение карточки" else "Поведение острова",
        if (cardPage) "Уведомление, шторка и Always-On Display" else "Свечение, приоритет и раскрытие",
        Icons.Default.Tune,
        expandedInitially = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!cardPage && source == TriggerSourceType.NOTIFICATION) {
                Text("Сценарий HyperOS", style = MaterialTheme.typography.titleSmall)
                ChoiceChips(IslandBusinessScene.entries.filter { it != IslandBusinessScene.MUSIC },
                    visual.businessScene, IslandBusinessScene::label) { onChange(visual.copy(businessScene = it)) }
            }
            if (cardPage) {
                SettingToggle("Карточка в шторке", "Показывать фокус-уведомление в шторке",
                    visual.showInNotificationShade) {
                    onChange(visual.copy(showInNotificationShade = it))
                }
                SettingToggle("Смахивание удаляет уведомление", "Иначе смахивание скрывает только остров",
                    visual.dismissOnSwipe || !visual.updatable) {
                    onChange(visual.copy(dismissOnSwipe = it, updatable = !it))
                }
                SettingToggle("Тихо обновлять раскрытый остров",
                    "Без повторного всплытия, пока открыт любой системный остров",
                    visual.nativeOptions.quietWhileExpanded) {
                    onChange(visual.copy(nativeOptions = visual.nativeOptions.copy(quietWhileExpanded = it)))
                }
                Text("Текст на AOD", style = MaterialTheme.typography.titleSmall)
                ChoiceChips(IslandAodMode.entries, visual.aodMode, IslandAodMode::label) {
                    onChange(visual.copy(aodMode = it))
                }
                if (visual.aodMode != IslandAodMode.OFF) {
                    TemplateBuilderField("Текст Always-On Display", visual.aodTitleTemplate,
                        { onChange(visual.copy(aodTitleTemplate = it)) }, trigger = trigger)
                    Text("На AOD помещается короткая фраза. Показ зависит от настроек HyperOS.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!visual.showInNotificationShade) {
                        Text("Если текст не появляется, включите «Карточка в шторке».",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (visual.liveUpdateMode == LiveUpdateMode.ALWAYS) {
                    Text("Для Live Updates текст на AOD выбирает система. Этот параметр действует в режиме Focus.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                if (glowSupported) {
                    Text("Свечение острова", style = MaterialTheme.typography.titleSmall)
                    ChoiceChips(IslandGlowMode.entries, visual.islandGlowMode, IslandGlowMode::label) {
                        onChange(visual.copy(islandGlowMode = it))
                    }
                }
                if (source.providesProgress && source != TriggerSourceType.CUSTOM_TIMER &&
                    visual.bigRightZoneType != BigIslandRightZoneType.CIRCULAR_PROGRESS) {
                    SettingToggle("Прогресс в острове", "Показывать полосу, когда источник передаёт прогресс",
                        visual.showProgressInIsland) { onChange(visual.copy(showProgressInIsland = it)) }
                }
                if (source != TriggerSourceType.CUSTOM_TIMER) {
                    HapticScrubber("Время показа острова", (5..300).toList(), visual.islandTimeoutSeconds,
                        IslandVisualConfig().islandTimeoutSeconds, { "${it} ${tr("сек")}" }, tickWidth = 12.dp) {
                        onChange(visual.copy(islandTimeoutSeconds = it))
                    }
                }
                val priorities = if (supportsIslandPropertyZero(context)) listOf(0, 1, 2) else listOf(1, 2)
                HapticScrubber("Приоритет острова", priorities, visual.islandPriority, 1, { priority ->
                    tr(when (priority) {
                        0 -> "Низкий"
                        1 -> "Обычный"
                        else -> "Высокий"
                    })
                }) { onChange(visual.copy(islandPriority = it)) }
                if (supportsIslandPropertyZero(context)) {
                    SettingToggle("Только остров", "Не дублировать событие уведомлением в шторке",
                        visual.islandProperty == 0) {
                        onChange(visual.copy(islandProperty = if (it) 0 else 1))
                    }
                }
                SettingToggle("Раскрывать при появлении", "Открывать остров при первом показе",
                    visual.islandFirstFloat) {
                    onChange(visual.copy(islandFirstFloat = it))
                }
                if (source == TriggerSourceType.NOTIFICATION) {
                    SettingToggle("Раскрывать при обновлении", "Повторно открывать при обновлении источника",
                        visual.enableFloat) {
                        onChange(visual.copy(enableFloat = it))
                    }
                }
                if (visual.bigRightZoneType != BigIslandRightZoneType.ICON_ONLY) {
                    SettingToggle("Анимировать изменение текста", "Перелистывать изменившееся значение",
                        visual.animateIslandText) {
                        onChange(visual.copy(animateIslandText = it))
                    }
                }
            }
        }
    }
}

/** Сетка 2×N: все варианты видны сразу, без горизонтальной прокрутки. */
@Composable
private fun <T> ChoiceGrid(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { option ->
                    HyperOsChoice(
                        selected = option == selected,
                        onClick = { if (option != selected) onSelect(option) },
                        label = { Text(label(option), fontSize = 12.sp) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            HyperOsChoice(selected == option, onClick = { if (option != selected) onSelect(option) },
                label = { Text(label(option)) })
        }
    }
}

/**
 * Вкладка 4: единая карточка здоровья системы, компактные разрешения и футер устройства.
 */
@Composable
fun SystemDiagnosticsTab(
    report: HyperOsDiagnosticReport,
    onRefresh: () -> Unit
) {
    IslandSystemScreen(report, onRefresh)
}

@Composable
internal fun SettingsLink(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        HyperOsSettingsIcon(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Запускает таймер из списка правил. */
fun startIslandCountdownTimer(context: Context, durationSeconds: Int, rule: IslandAutomationRule) =
    IslandCountdownTimers.start(context.applicationContext, durationSeconds, rule)
