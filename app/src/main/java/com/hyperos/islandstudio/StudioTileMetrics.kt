package com.hyperos.islandstudio

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Display
import android.view.Surface
import java.io.File
import java.util.Date
import java.util.Locale

/**
 * Показатели системного островка. Подписи переводятся по выбранному языку приложения.
 * [settingsAction] — системный экран, соответствующий показателю: main запускает его по клику.
 */
internal enum class StudioTileMetric(
    private val russianTitle: String,
    private val englishTitle: String,
    val settingsAction: String
) {
    BATTERY("Батарея", "Battery", Intent.ACTION_POWER_USAGE_SUMMARY),
    BATTERY_TEMPERATURE("Температура батареи", "Battery temperature", Intent.ACTION_POWER_USAGE_SUMMARY),
    MEMORY("ОЗУ", "RAM", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
    STORAGE("Хранилище", "Storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
    NETWORK("Сеть", "Network", Settings.ACTION_WIRELESS_SETTINGS),
    CPU("Процессор", "CPU", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
    CLOCK("Часы", "Clock", Settings.ACTION_DATE_SETTINGS),
    WIFI("Wi-Fi", "Wi-Fi", Settings.ACTION_WIFI_SETTINGS),
    VPN("VPN", "VPN", Settings.ACTION_VPN_SETTINGS),
    BATTERY_VOLTAGE("Напряжение батареи", "Battery voltage", Intent.ACTION_POWER_USAGE_SUMMARY),
    POWER_SOURCE("Источник питания", "Power source", Intent.ACTION_POWER_USAGE_SUMMARY),
    STORAGE_FREE("Свободное место", "Free storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
    UPTIME("Время работы", "Uptime", Settings.ACTION_DEVICE_INFO_SETTINGS),
    DATE("Дата", "Date", Settings.ACTION_DATE_SETTINGS),
    ROTATION("Поворот экрана", "Screen rotation", Settings.ACTION_DISPLAY_SETTINGS),
    BRIGHTNESS("Яркость", "Brightness", Settings.ACTION_DISPLAY_SETTINGS),
    RINGER("Режим звука", "Ringer", Settings.ACTION_SOUND_SETTINGS),
    DARK_MODE("Тёмная тема", "Dark mode", Settings.ACTION_DISPLAY_SETTINGS),
    POWER_SAVER("Экономия энергии", "Power saver", Settings.ACTION_BATTERY_SAVER_SETTINGS);

    fun title(context: Context): String = metricText(context, russianTitle, englishTitle)
}

/**
 * Общие переводы имеют приоритет; строки, которых нет в словарях, остаются здесь.
 * Локаль берём из контекста, поэтому подписи работают и вне Compose.
 */
private fun metricText(context: Context, russian: String, english: String): String {
    val locale = selectedLocale(context)
    if (!locale.language.startsWith("en")) return russian
    return IslandText.t(russian, locale).takeIf { it != russian } ?: english
}

/**
 * Читает выбранные метрики публичными API. Состояние сети и /proc/stat читаются
 * синхронно, поэтому вызывать [read] нужно на IO-потоке. Специальных разрешений нет.
 */
internal class StudioTileMetrics(context: Context) {

    private val appContext = context.applicationContext ?: context
    private val cpuLock = Any()

    /** Предыдущий замер (idle, total) для дельты /proc/stat; без него считаем среднее с загрузки. */
    private var lastCpu: Pair<Long, Long>? = null

    /** После отказа доступа к /proc/stat больше не пробуем: иначе каждый тик снова ждёт исключение. */
    private var cpuBlocked = false

    fun read(metrics: Set<StudioTileMetric>): Map<StudioTileMetric, String> {
        val values = LinkedHashMap<StudioTileMetric, String>(metrics.size)
        for (metric in StudioTileMetric.entries) {
            if (metric !in metrics) continue
            // Сбой одного системного API не должен ронять foreground service.
            values[metric] = runCatching { value(metric) }.getOrDefault(UNAVAILABLE)
        }
        return values
    }

    private fun value(metric: StudioTileMetric): String = when (metric) {
        StudioTileMetric.BATTERY -> batteryPercent()
        StudioTileMetric.BATTERY_TEMPERATURE -> batteryTemperature()
        StudioTileMetric.MEMORY -> memory()
        StudioTileMetric.STORAGE -> storage()
        StudioTileMetric.NETWORK -> network()
        StudioTileMetric.CPU -> cpu()
        StudioTileMetric.CLOCK -> clock()
        StudioTileMetric.WIFI -> wifi()
        StudioTileMetric.VPN -> vpn()
        StudioTileMetric.BATTERY_VOLTAGE -> batteryVoltage()
        StudioTileMetric.POWER_SOURCE -> powerSource()
        StudioTileMetric.STORAGE_FREE -> freeStorage()
        StudioTileMetric.UPTIME -> uptime()
        StudioTileMetric.DATE -> date()
        StudioTileMetric.ROTATION -> rotation()
        StudioTileMetric.BRIGHTNESS -> brightness()
        StudioTileMetric.RINGER -> ringer()
        StudioTileMetric.DARK_MODE -> darkMode()
        StudioTileMetric.POWER_SAVER -> powerSaver()
    }

    private fun batteryPercent(): String {
        val manager = appContext.getSystemService(BatteryManager::class.java)
        val status = batteryStatus()
        val charging = manager?.isCharging == true ||
            (status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val suffix = if (charging) "% ⚡" else "%"
        val capacity = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (capacity in 0..100) return "$capacity$suffix"
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, 0) ?: 0
        if (level < 0 || scale <= 0) return UNAVAILABLE
        return "${level * 100 / scale}$suffix"
    }

    private fun batteryTemperature(): String {
        val status = batteryStatus() ?: return UNAVAILABLE
        if (!status.hasExtra(BatteryManager.EXTRA_TEMPERATURE)) return UNAVAILABLE
        val celsius = status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        // Как и в шаблонах островка, температура печатается с точкой независимо от локали.
        return String.format(Locale.ROOT, "%.1f", celsius) + "°C"
    }

    /** Напряжение из ACTION_BATTERY_CHANGED в вольтах; доступно без разрешений. */
    private fun batteryVoltage(): String {
        val status = batteryStatus() ?: return UNAVAILABLE
        if (!status.hasExtra(BatteryManager.EXTRA_VOLTAGE)) return UNAVAILABLE
        val millivolts = status.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        if (millivolts <= 0) return UNAVAILABLE
        val volts = String.format(Locale.ROOT, "%.2f", millivolts / 1000f)
        return "$volts " + metricText(appContext, "В", "V")
    }

    /** Откуда сейчас питается устройство: сеть, USB, беспроводная зарядка, док или батарея. */
    private fun powerSource(): String {
        val status = batteryStatus() ?: return UNAVAILABLE
        if (!status.hasExtra(BatteryManager.EXTRA_PLUGGED)) return UNAVAILABLE
        return when (status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> metricText(appContext, "Сеть", "AC")
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> metricText(appContext, "Беспроводная", "Wireless")
            // BatteryManager.BATTERY_PLUGGED_DOCK есть только с API 33; значение стабильно.
            8 -> metricText(appContext, "Док", "Dock")
            else -> metricText(appContext, "Батарея", "Battery")
        }
    }

    /** Занятая память в процентах: одно число помещается в ячейку 1×1. */
    private fun memory(): String {
        val activity = appContext.getSystemService(ActivityManager::class.java) ?: return UNAVAILABLE
        val info = ActivityManager.MemoryInfo()
        activity.getMemoryInfo(info)
        if (info.totalMem <= 0) return UNAVAILABLE
        return percentUsed(info.totalMem - info.availMem, info.totalMem)
    }

    /** Занятое место во внутреннем хранилище в процентах, без двух чисел в узкой ячейке. */
    private fun storage(): String = runCatching {
        val stats = StatFs(Environment.getDataDirectory().path)
        val total = stats.totalBytes
        if (total <= 0) UNAVAILABLE else percentUsed(total - stats.availableBytes, total)
    }.getOrDefault(UNAVAILABLE)

    /** Текущий транспорт активной сети: VPN, Wi-Fi, мобильная, Ethernet, Bluetooth или офлайн. */
    private fun network(): String {
        val manager = appContext.getSystemService(ConnectivityManager::class.java) ?: return UNAVAILABLE
        val active = manager.activeNetwork ?: return metricText(appContext, "Офлайн", "Offline")
        val capabilities = manager.getNetworkCapabilities(active) ?: return UNAVAILABLE
        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                metricText(appContext, "Моб. сеть", "Cellular")
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
            else -> metricText(appContext, "Онлайн", "Online")
        }
    }

    /**
     * Wi-Fi без WifiManager: SSID и RSSI требуют доступа к геолокации, а состояние
     * подключения видно через ConnectivityManager и не требует новых разрешений.
     */
    private fun wifi(): String {
        val manager = appContext.getSystemService(ConnectivityManager::class.java) ?: return UNAVAILABLE
        val wifi = runCatching {
            manager.allNetworks.firstOrNull { network ->
                manager.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        }.getOrNull() ?: return metricText(appContext, "Не подключено", "Not connected")
        val capabilities = runCatching { manager.getNetworkCapabilities(wifi) }.getOrNull()
            ?: return "Wi-Fi"
        return if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            metricText(appContext, "Подключено", "Connected")
        } else {
            metricText(appContext, "Без интернета", "No internet")
        }
    }

    /** Любая активная сеть с транспортом VPN; отдельных разрешений не нужно. */
    private fun vpn(): String {
        val manager = appContext.getSystemService(ConnectivityManager::class.java) ?: return UNAVAILABLE
        val active = runCatching {
            manager.allNetworks.any { network ->
                manager.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(false)
        return if (active) metricText(appContext, "Включён", "On")
        else metricText(appContext, "Выключен", "Off")
    }

    /**
     * Суммарная загрузка всех ядер по первой строке /proc/stat. Значение всегда считается
     * по дельте: первый замер после создания объекта даёт среднее с момента загрузки,
     * последующие — фактическую загрузку за интервал. Загрузка приложения сюда не подставляется.
     * После отказа доступа файл больше не читается, метрика остаётся недоступной.
     */
    private fun cpu(): String = synchronized(cpuLock) {
        if (cpuBlocked) return@synchronized UNAVAILABLE
        val cpuLine = runCatching {
            File("/proc/stat").useLines { lines -> lines.firstOrNull { it.startsWith("cpu ") } }
        }.onFailure { cpuBlocked = true }.getOrNull()
        if (cpuLine == null) {
            cpuBlocked = true
            return@synchronized UNAVAILABLE
        }
        val fields = cpuLine.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (fields.size < 4) {
            cpuBlocked = true
            return@synchronized UNAVAILABLE
        }
        val idle = fields[3] + (fields.getOrNull(4) ?: 0L)
        val total = fields.take(8).sum()
        val (previousIdle, previousTotal) = lastCpu ?: (0L to 0L)
        lastCpu = idle to total
        val idleDelta = idle - previousIdle
        val totalDelta = total - previousTotal
        if (totalDelta <= 0 || idleDelta < 0) return@synchronized UNAVAILABLE
        val busy = ((totalDelta - idleDelta) * 100 / totalDelta).coerceIn(0L, 100L)
        "$busy%"
    }

    private fun clock(): String = DateFormat.getTimeFormat(appContext).format(Date())

    private fun date(): String = DateFormat.getDateFormat(appContext).format(Date())

    /** Свободное место в пользовательском разделе, человекочитаемо. */
    private fun freeStorage(): String = runCatching {
        val stats = StatFs(Environment.getDataDirectory().path)
        formatBytes(stats.availableBytes)
    }.getOrDefault(UNAVAILABLE)

    /** Время с загрузки, включая сон: elapsedRealtime не сбрасывается в deep sleep. */
    private fun uptime(): String {
        val totalMinutes = SystemClock.elapsedRealtime() / 60_000L
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60
        val dayUnit = metricText(appContext, "д", "d")
        val hourUnit = metricText(appContext, "ч", "h")
        val minuteUnit = metricText(appContext, "м", "m")
        return when {
            days > 0 -> "$days$dayUnit $hours$hourUnit"
            hours > 0 -> "$hours$hourUnit $minutes$minuteUnit"
            else -> "$minutes$minuteUnit"
        }
    }

    /** Текущий поворот дисплея в градусах; менять его приложению не нужно. */
    private fun rotation(): String {
        val display = runCatching {
            appContext.getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull() ?: return UNAVAILABLE
        val degrees = when (display.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return "$degrees°"
    }

    /** Яркость из Settings.System: чтение не требует WRITE_SETTINGS. */
    private fun brightness(): String {
        val value = runCatching {
            Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                -1
            )
        }.getOrDefault(-1)
        if (value < 0) return UNAVAILABLE
        return "${value.coerceIn(0, 255) * 100 / 255}%"
    }

    private fun ringer(): String {
        val audio = appContext.getSystemService(AudioManager::class.java) ?: return UNAVAILABLE
        return when (audio.ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> metricText(appContext, "Вибрация", "Vibrate")
            AudioManager.RINGER_MODE_SILENT -> metricText(appContext, "Тишина", "Silent")
            else -> metricText(appContext, "Звонок", "Ring")
        }
    }

    private fun darkMode(): String {
        val mode = appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return when (mode) {
            Configuration.UI_MODE_NIGHT_YES -> metricText(appContext, "Тёмная", "Dark")
            Configuration.UI_MODE_NIGHT_NO -> metricText(appContext, "Светлая", "Light")
            else -> metricText(appContext, "Авто", "Auto")
        }
    }

    private fun powerSaver(): String {
        val power = appContext.getSystemService(PowerManager::class.java) ?: return UNAVAILABLE
        return if (power.isPowerSaveMode) metricText(appContext, "Вкл.", "On")
        else metricText(appContext, "Выкл.", "Off")
    }

    private fun batteryStatus(): Intent? = runCatching {
        appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    private fun formatBytes(bytes: Long): String {
        if (bytes < 0) return UNAVAILABLE
        val gigabytes = bytes / 1024.0 / 1024.0 / 1024.0
        val megabytes = bytes / 1024.0 / 1024.0
        return if (gigabytes >= 1.0) {
            String.format(Locale.ROOT, "%.1f", gigabytes) + " " + metricText(appContext, "ГБ", "GB")
        } else {
            String.format(Locale.ROOT, "%.0f", megabytes) + " " + metricText(appContext, "МБ", "MB")
        }
    }

    private fun percentUsed(used: Long, total: Long): String {
        val percent = (used.coerceIn(0L, total) * 100 / total).coerceIn(0L, 100L)
        return "$percent% " + metricText(appContext, "занято", "used")
    }
}

private const val UNAVAILABLE = "—"
