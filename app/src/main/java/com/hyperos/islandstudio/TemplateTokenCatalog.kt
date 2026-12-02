package com.hyperos.islandstudio

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Single source of truth for the tokens offered by the inline template editor.
 * Descriptions were moved here from the old variable reference on the logs screen
 * so the editor can show them in its «?» sheet; the logs screen reference can go away.
 */
internal enum class IslandTokenGroup(val label: String) {
    NOTIFICATION("Уведомление"),
    DEVICE("Устройство"),
    REGEX("Regex и коды"),
    TIME("Время")
}

internal data class IslandToken(
    val token: String,
    val title: String,
    val description: String,
    val group: IslandTokenGroup,
    val icon: ImageVector
)

internal val islandTokenCatalog: List<IslandToken> = listOf(
    IslandToken(
        "{title}", "Заголовок", "Заголовок уведомления или системного события",
        IslandTokenGroup.NOTIFICATION, Icons.Default.Notifications
    ),
    IslandToken(
        "{text}", "Текст", "Основной текст уведомления",
        IslandTokenGroup.NOTIFICATION, Icons.Default.Message
    ),
    IslandToken(
        "{subtext}", "Доп. текст", "Дополнительная строка уведомления (EXTRA_SUB_TEXT)",
        IslandTokenGroup.NOTIFICATION, Icons.Default.Subject
    ),
    IslandToken(
        "{bigtext}", "Полный текст", "Полный развернутый текст (EXTRA_BIG_TEXT)",
        IslandTokenGroup.NOTIFICATION, Icons.Default.Notes
    ),
    IslandToken(
        "{app_name}", "Приложение", "Имя приложения-источника",
        IslandTokenGroup.NOTIFICATION, Icons.Default.Apps
    ),
    IslandToken(
        "{pkg}", "Пакет", "Package Name приложения-источника",
        IslandTokenGroup.NOTIFICATION, Icons.Default.Android
    ),
    IslandToken(
        "{channel}", "Канал", "ID канала уведомлений (NotificationChannel)",
        IslandTokenGroup.NOTIFICATION, Icons.Default.Tag
    ),
    IslandToken(
        "{progress_pct}", "Прогресс %", "Процент прогресса с символом % (например, 75%)",
        IslandTokenGroup.NOTIFICATION, Icons.Default.Percent
    ),
    IslandToken(
        "{progress}", "Прогресс", "Текущее числовое значение прогресса",
        IslandTokenGroup.NOTIFICATION, Icons.Default.TrendingUp
    ),
    IslandToken(
        "{regex_1}", "Код из текста", "Первая скобочная группа захвата из вашего Regex-выражения",
        IslandTokenGroup.REGEX, Icons.Default.Key
    ),
    IslandToken(
        "{regex_2}", "Второй код", "Вторая скобочная группа захвата из вашего Regex-выражения",
        IslandTokenGroup.REGEX, Icons.Default.Key
    ),
    IslandToken(
        "{clipboard}", "Буфер обмена", "Текст из буфера обмена",
        IslandTokenGroup.REGEX, Icons.Default.ContentPaste
    ),
    IslandToken(
        "{battery_pct}", "Заряд", "Текущий уровень заряда аккумулятора (%)",
        IslandTokenGroup.DEVICE, Icons.Default.BatteryStd
    ),
    IslandToken(
        "{battery_temp}", "Температура", "Температура батареи в °C",
        IslandTokenGroup.DEVICE, Icons.Default.Thermostat
    ),
    IslandToken(
        "{charging_status}", "Зарядка", "Статус зарядки («Заряжается» / «От батареи»)",
        IslandTokenGroup.DEVICE, Icons.Default.BatteryChargingFull
    ),
    IslandToken(
        "{bt_device}", "Bluetooth-устройство", "Имя подключенного/отключенного Bluetooth-устройства",
        IslandTokenGroup.DEVICE, Icons.Default.Bluetooth
    ),
    IslandToken(
        "{net_type}", "Тип сети", "Текущий тип сети (Wi-Fi, VPN, Мобильная сеть)",
        IslandTokenGroup.DEVICE, Icons.Default.Wifi
    ),
    IslandToken(
        "{ringer_mode}", "Режим звука", "Режим звука (Без звука, Вибрация, Обычный)",
        IslandTokenGroup.DEVICE, Icons.Default.VolumeUp
    ),
    IslandToken(
        "{time}", "Время", "Время срабатывания события (ЧЧ:ММ)",
        IslandTokenGroup.TIME, Icons.Default.Schedule
    ),
    IslandToken(
        "{timer}", "Таймер", "Оставшееся время таймера (ММ:СС)",
        IslandTokenGroup.TIME, Icons.Default.Timer
    )
)

internal fun islandTokenFor(token: String): IslandToken? =
    islandTokenCatalog.firstOrNull { it.token == token }

/** Human label for a stored token; unknown tokens fall back to a readable form. */
internal fun islandTokenTitle(token: String): String =
    islandTokenFor(token)?.title ?: token.removeSurrounding("{", "}").replace('_', ' ')

internal fun islandTokenIcon(token: String): ImageVector =
    islandTokenFor(token)?.icon ?: Icons.Default.DataObject
