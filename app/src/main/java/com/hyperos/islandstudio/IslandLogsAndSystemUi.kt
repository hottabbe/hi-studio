package com.hyperos.islandstudio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// Экран истории событий и системной диагностики.
// ============================================================================

internal fun islandLogTimestamp(): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

/** Собирает безопасные детали только для незащищённого события. */
internal fun TriggerEventContext.toIslandLogDetails(contentProtected: Boolean): IslandEventDetails {
    if (contentProtected) {
        return IslandEventDetails(sourceType = sourceType, contentProtected = true)
    }
    return IslandEventDetails(
        sourceType = sourceType,
        appName = appName,
        packageName = packageName,
        channelId = channelId,
        title = title,
        text = text
    )
}

internal fun TriggerEventContext.toSkippedIslandLogDetails(
    reason: String,
    contentProtected: Boolean
): IslandEventDetails {
    val showApp = sourceType == TriggerSourceType.NOTIFICATION && !contentProtected
    return IslandEventDetails(
        sourceType = sourceType,
        appName = if (showApp) appName else "",
        packageName = if (showApp) packageName else "",
        reason = reason,
        contentProtected = contentProtected
    )
}

internal object IslandLogRuleFactory {
    /** Есть ли в записи безопасные данные для шаблона правила. */
    fun canCreateFromLog(log: IslandEventLog): Boolean {
        val details = log.details
        return log.status != IslandEventStatus.SKIPPED && !details.contentProtected &&
            details.sourceType == TriggerSourceType.NOTIFICATION &&
            details.packageName.isNotBlank()
    }

    /** Возвращает null, если в записи нет безопасных данных для шаблона правила. */
    fun fromLog(log: IslandEventLog): IslandAutomationRule? {
        if (!canCreateFromLog(log)) return null
        val details = log.details
        val baseName = details.appName.ifBlank { details.title }.ifBlank { log.ruleName }
        return IslandAutomationRule(
            name = "${tr("Правило из события")}: ${baseName.take(40)}",
            trigger = TriggerConditionConfig(
                sourceType = TriggerSourceType.NOTIFICATION,
                packageFilter = details.packageName,
                channelIdFilter = details.channelId
            )
        )
    }

    fun create(context: Context, log: IslandEventLog): IslandAutomationRule? {
        val rule = fromLog(log) ?: return null
        IslandRuleRepository.addOrUpdateRule(context, rule)
        return rule
    }
}

private enum class IslandLogFilter(val label: String) {
    ALL("Все"),
    MATCHED("Сработали"),
    SKIPPED("Пропущены")
}

private data class IslandHealthIssue(
    val title: String,
    val detail: String,
    val actionLabel: String,
    val onAction: (() -> Unit)?
)

@Composable
internal fun IslandLogsScreen(
    logs: List<IslandEventLog>,
    onOpenRule: (IslandAutomationRule) -> Unit
) {
    val context = LocalContext.current
    val settings by IslandPreferences.settings.collectAsState()
    var filterName by rememberSaveable { mutableStateOf(IslandLogFilter.ALL.name) }
    var clearDialog by remember { mutableStateOf(false) }
    var selectedLog by remember { mutableStateOf<IslandEventLog?>(null) }

    val filter = IslandLogFilter.entries.firstOrNull { it.name == filterName } ?: IslandLogFilter.ALL
    val filtered = when (filter) {
        IslandLogFilter.ALL -> logs
        IslandLogFilter.MATCHED -> logs.filter { it.status == IslandEventStatus.MATCHED }
        IslandLogFilter.SKIPPED -> logs.filter { it.status != IslandEventStatus.MATCHED }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("История событий", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (logs.isEmpty()) "Событий пока нет"
                        else "${tr("Последних событий")}: ${logs.size}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { clearDialog = true }, enabled = logs.isNotEmpty()) {
                    Icon(Icons.Default.DeleteOutline, "Очистить историю")
                }
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IslandLogFilter.entries.forEach { option ->
                    HyperOsChoice(filter == option, onClick = { filterName = option.name },
                        label = { Text(option.label) }, modifier = Modifier.weight(1f))
                }
            }
        }

        if (!settings.fileLogging && logs.isNotEmpty()) {
            item { FileLoggingNotice(onEnable = { setFileLogging(context, true) }) }
        }

        if (logs.isEmpty()) {
            item {
                EmptyLogsCard(
                    fileLogging = settings.fileLogging,
                    onEnable = { setFileLogging(context, true) }
                )
            }
        } else if (filtered.isEmpty()) {
            item {
                Text(
                    "Нет событий в этой категории",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(filtered) { log ->
                IslandLogRow(log, onClick = { selectedLog = log })
            }
        }
    }

    if (clearDialog) {
        HyperOsDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text("Очистить историю?") },
            text = {
                Text("Будут удалены записи в памяти приложения. Файловый журнал не изменится.")
            },
            confirmButton = {
                TextButton(onClick = {
                    IslandRuleRepository.clearLogs()
                    clearDialog = false
                }) { Text("Очистить") }
            },
            dismissButton = {
                TextButton(onClick = { clearDialog = false }) { Text("Отмена") }
            }
        )
    }

    selectedLog?.let { log ->
        IslandLogDetailsSheet(
            log = log,
            onDismiss = { selectedLog = null },
            onCreateRule = {
                val rule = IslandLogRuleFactory.create(context, log)
                if (rule == null) {
                    Toast.makeText(context, tr("Не удалось создать правило"), Toast.LENGTH_SHORT).show()
                } else {
                    selectedLog = null
                    onOpenRule(rule)
                }
            }
        )
    }
}

private fun setFileLogging(context: Context, enabled: Boolean) {
    val current = IslandPreferences.settings.value
    IslandPreferences.change(context, current.copy(fileLogging = enabled))
}

@Composable
private fun FileLoggingNotice(onEnable: () -> Unit) {
    HyperOsCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Info, null, Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Файловый журнал выключен", style = MaterialTheme.typography.titleSmall)
                Text("История хранится в памяти до перезапуска.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onEnable) { Text("Включить") }
        }
    }
}

@Composable
private fun EmptyLogsCard(fileLogging: Boolean, onEnable: () -> Unit) {
    HyperOsCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.History, null, Modifier.size(30.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (fileLogging) "Пока нет событий" else "Запись событий в файл выключена",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                if (fileLogging) {
                    "Здесь появятся входящие уведомления. Отправьте тестовое или дождитесь нового."
                } else {
                    "История в приложении ведётся, но для экспорта включите файловый журнал."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!fileLogging) {
                HyperOsButton(onClick = onEnable) { Text("Включить сейчас") }
            }
        }
    }
}

@Composable
private fun IslandLogRow(log: IslandEventLog, onClick: () -> Unit) {
    HyperOsCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IslandStatusDot(log.status)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(log.ruleName, style = MaterialTheme.typography.titleSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        if (log.details.contentProtected) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Default.Lock, null, Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val app = if (log.details.sourceType == TriggerSourceType.NOTIFICATION) {
                        log.details.appName.ifBlank { log.details.packageName }
                    } else ""
                    Text(listOf(log.timestamp, app, log.triggerType).filter(String::isNotBlank).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                IslandStatusBadge(log.status)
            }
            if (log.summary.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(log.summary, style = MaterialTheme.typography.bodySmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun IslandStatusDot(status: IslandEventStatus) {
    Box(Modifier.size(9.dp).background(statusColor(status), CircleShape))
}

@Composable
private fun IslandStatusBadge(status: IslandEventStatus) {
    val color = statusColor(status)
    Surface(
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(statusLabel(status), modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun statusColor(status: IslandEventStatus): Color {
    val dark = isSystemInDarkTheme()
    return when (status) {
        IslandEventStatus.MATCHED -> if (dark) Color(0xFF83D9A4) else Color(0xFF1E8E4A)
        IslandEventStatus.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
        IslandEventStatus.FAILED -> MaterialTheme.colorScheme.error
    }
}

private fun statusLabel(status: IslandEventStatus): String = when (status) {
    IslandEventStatus.MATCHED -> tr("Сработало")
    IslandEventStatus.SKIPPED -> tr("Пропущено")
    IslandEventStatus.FAILED -> tr("Ошибка")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IslandLogDetailsSheet(
    log: IslandEventLog,
    onDismiss: () -> Unit,
    onCreateRule: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showJson by remember(log) { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(log.ruleName, style = MaterialTheme.typography.titleLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${log.timestamp} · ${log.triggerType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                IslandStatusBadge(log.status)
            }

            when {
                log.details.contentProtected -> {
                    ProtectedDetailsCard()
                    if (log.details.reason.isNotBlank()) ReasonCard(log.details.reason)
                }
                log.details.hasContent -> LogDetailsCard(log.details)
                log.details.reason.isNotBlank() -> ReasonCard(log.details.reason)
                log.summary.isNotBlank() -> ReasonCard(log.summary)
            }

            if (log.generatedJson.isNotBlank()) {
                TextButton(onClick = { showJson = !showJson }) {
                    Text(if (showJson) "Скрыть детали" else "Технические детали")
                }
                if (showJson) {
                    HyperOsCard(Modifier.fillMaxWidth()) {
                        Text(log.generatedJson, Modifier.padding(14.dp),
                            fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                            maxLines = 40, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (IslandLogRuleFactory.canCreateFromLog(log)) {
                HyperOsButton(onClick = onCreateRule, modifier = Modifier.fillMaxWidth(),
                    prominent = true) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Создать правило из этого события")
                }
            }
        }
    }
}

@Composable
private fun ProtectedDetailsCard() {
    HyperOsCard(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Lock, null, Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Содержимое скрыто", style = MaterialTheme.typography.titleSmall)
                Text("Для события включена защита на экране блокировки, поэтому текст не сохраняется.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ReasonCard(reason: String) {
    HyperOsCard(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Причина", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(reason, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LogDetailsCard(details: IslandEventDetails) {
    HyperOsCard(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DetailLine("Заголовок", details.title)
            DetailLine("Текст", details.text)
            DetailLine("Приложение", details.appName)
            DetailLine("Пакет", details.packageName)
            DetailLine("Канал", details.channelId)
            if (details.reason.isNotBlank()) DetailLine("Причина", details.reason)
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun IslandSystemScreen(report: HyperOsDiagnosticReport, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val settings by IslandPreferences.settings.collectAsState()
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        onRefresh()
    }

    fun openListenerSettings() {
        val listener = android.content.ComponentName(context, HyperIslandNotificationService::class.java)
        runCatching {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString()))
        }.onFailure { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    fun openAppNotificationSettings() {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }

    fun openBatterySettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.onFailure {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.fromParts("package", context.packageName, null)))
        }
    }

    val issues = mutableListOf<IslandHealthIssue>()
    if (!settings.enabled) {
        issues += IslandHealthIssue(
            title = tr("HI Studio выключен"),
            detail = tr("Остров не обрабатывает события"),
            actionLabel = tr("Включить"),
            onAction = {
                IslandPreferences.change(context,
                    IslandPreferences.settings.value.copy(enabled = true))
                onRefresh()
            }
        )
    } else {
        if (!report.isNotificationListenerEnabled) {
            issues += IslandHealthIssue(
                title = tr("Доступ к событиям"),
                detail = tr("Разрешите чтение уведомлений"),
                actionLabel = tr("Настроить"),
                onAction = { openListenerSettings() }
            )
        }
        if (!report.canPostNotifications) {
            issues += IslandHealthIssue(
                title = tr("Показ уведомлений"),
                detail = tr("Разрешите уведомления приложения"),
                actionLabel = tr("Настроить"),
                onAction = { openAppNotificationSettings() }
            )
        }
        if (!report.canShowFocusPermission && !report.canPostPromotedNotifications) {
            issues += IslandHealthIssue(
                title = tr("Доступ к острову"),
                detail = tr("Разрешите Focus или Live Updates"),
                actionLabel = tr("Настроить"),
                onAction = {
                    if (report.liveUpdatesSupported) {
                        HyperOsDiagnostics.openPromotedNotificationSettings(context)
                    } else HyperOsDiagnostics.openFocusNotificationSettings(context)
                }
            )
        }
        if (!report.isIslandFeatureSupported) {
            issues += IslandHealthIssue(
                title = tr("Поддержка острова"),
                detail = tr("Система не сообщает о поддержке HyperOS Island"),
                actionLabel = "",
                onAction = null
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Система", style = MaterialTheme.typography.headlineSmall)
                    Text("Подключение и разрешения", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, "Обновить диагностику")
                }
            }
        }

        item {
            IslandHealthCard(issues)
        }

        item { IslandAppSettings() }

        item {
            Text("Разрешения", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp))
            HyperOsCard(Modifier.fillMaxWidth()) {
                Column {
                    IslandPermissionRow(
                        "Доступ к событиям",
                        "Чтение событий из выбранных приложений",
                        report.isNotificationListenerEnabled,
                        onOpen = { openListenerSettings() }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    IslandPermissionRow(
                        "Показ уведомлений",
                        "Остров может показывать карточку",
                        report.canPostNotifications,
                        onOpen = { openAppNotificationSettings() }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    IslandPermissionRow(
                        "Уведомления в фокусе",
                        "Настройки Xiaomi HyperIsland",
                        report.canShowFocusPermission,
                        onOpen = { HyperOsDiagnostics.openFocusNotificationSettings(context) }
                    )
                    if (report.liveUpdatesSupported) {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        IslandPermissionRow(
                            "Live Updates",
                            "Системный чип в строке состояния",
                            report.canPostPromotedNotifications,
                            onOpen = { HyperOsDiagnostics.openPromotedNotificationSettings(context) }
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    IslandPermissionRow(
                        "Без ограничений батареи",
                        "Стабильная работа службы в фоне",
                        report.batteryUnrestricted,
                        onOpen = { openBatterySettings() }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    IslandPermissionRow(
                        "Bluetooth",
                        "Имена подключённых устройств",
                        report.bluetoothGranted,
                        onOpen = {
                            bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    IslandPermissionRow(
                        "Автозапуск",
                        "Проверьте вручную в настройках HyperOS",
                        null,
                        onOpen = { HyperOsDiagnostics.openXiaomiAutostartSettings(context) }
                    )
                }
            }
        }

        if (report.liveUpdatesSupported) {
            item {
                HyperOsCard(colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )) {
                    Text(
                        "Для системного чипа выберите «Live Updates» в настройках правила. " +
                            "Для собственной раскладки выберите «Остров HyperOS».",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(report.deviceModel, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                val osLine = listOfNotNull(
                    report.androidVersion,
                    report.osVersionName.takeIf { it.isNotBlank() && it != report.androidVersion }
                ).joinToString(" · ")
                if (osLine.isNotBlank()) {
                    Text(osLine, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${tr("Маршрут острова")}: ${report.islandRouteLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun IslandHealthCard(issues: List<IslandHealthIssue>) {
    val ready = issues.isEmpty()
    HyperOsCard(colors = CardDefaults.cardColors(
        containerColor = if (ready) MaterialTheme.colorScheme.tertiaryContainer
        else MaterialTheme.colorScheme.errorContainer
    )) {
        Column(Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (ready) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                    null,
                    Modifier.size(30.dp),
                    tint = if (ready) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (ready) "Остров готов" else "Нужна настройка",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (ready) "Все необходимые разрешения выданы"
                        else "Исправьте пункты ниже, чтобы остров работал",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            issues.forEach { issue ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable(enabled = issue.onAction != null) { issue.onAction?.invoke() }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(issue.title, style = MaterialTheme.typography.titleSmall)
                        Text(issue.detail, style = MaterialTheme.typography.bodySmall)
                    }
                    if (issue.onAction != null) {
                        Text(issue.actionLabel, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun IslandPermissionRow(
    title: String,
    subtitle: String,
    ready: Boolean?,
    onOpen: () -> Unit
) {
    val dotColor = when (ready) {
        true -> if (isSystemInDarkTheme()) Color(0xFF83D9A4) else Color(0xFF1E8E4A)
        false -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.outline
    }
    val statusLabel = when (ready) {
        true -> "Готово"
        false -> "Не выдано"
        null -> "Проверить"
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(dotColor, CircleShape))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Text(statusLabel, style = MaterialTheme.typography.labelMedium, color = dotColor)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
