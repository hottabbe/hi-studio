package com.hyperos.islandstudio

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun IslandAppSettings() {
    val context = LocalContext.current
    val settings by IslandPreferences.settings.collectAsState()
    val hasSavedEvents by produceState(false, context, settings.fileLogging) {
        if (!settings.fileLogging) value = withContext(Dispatchers.IO) { IslandFileLog.hasSavedEvents(context) }
    }
    val scope = rememberCoroutineScope()
    var pendingImport by remember { mutableStateOf<IslandRuleRepository.Backup?>(null) }
    var languageDialog by remember { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val data = IslandRuleRepository.exportSettings()
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching { checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                        it.write(data.toByteArray(Charsets.UTF_8))
                    } }.isSuccess
                }
                if (saved) IslandFileLog.record(context, "settings_exported")
                message(if (saved) tr("Настройки сохранены") else tr("Не удалось записать JSON"))
            }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            pendingImport = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openInputStream(uri)).bufferedReader(Charsets.UTF_8).use { reader ->
                        val text = StringBuilder()
                        val buffer = CharArray(4096)
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) {
                                break
                            }
                            require(text.length + count <= 2 * 1024 * 1024)
                            text.append(buffer, 0, count)
                        }
                        IslandRuleRepository.parseBackup(text.toString())
                    }
                }.getOrNull()
            }
            if (pendingImport == null) message(tr("Не удалось прочитать файл настроек HI Studio"))
        }
    }
    val exportLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val data = IslandFileLog.snapshot(context)
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
                }.isSuccess
            }
            message(if (saved) tr("Журнал сохранён") else tr("Не удалось сохранить журнал"))
        }
    }

    if (languageDialog) {
        val current = appLanguage(context)
        HyperOsDialog(
            onDismissRequest = { languageDialog = false },
            title = { Text("Язык приложения") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppLanguage.entries.forEach { language ->
                        HyperOsChoice(language == current, {
                            languageDialog = false
                            applyAppLanguage(context, language)
                        }, label = { Text(language.label) }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = { TextButton(onClick = { languageDialog = false }) { Text("Отмена") } }
        )
    }

    pendingImport?.let { backup ->
        HyperOsDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Заменить настройки?") },
            text = { Text(
                "${tr("Текущие настройки и правила будут заменены.")} " +
                    "${tr("Правил в файле")}: ${backup.rules.size}."
            ) },
            confirmButton = { TextButton(onClick = {
                IslandRuleRepository.restoreBackup(context, backup)
                pendingImport = null
                message(tr("Настройки импортированы"))
            }) { Text("Заменить") } },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Отмена") } }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HyperOsCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Настройки приложения", style = MaterialTheme.typography.titleMedium)
                        Text(if (settings.enabled) "HI Studio включён" else "HI Studio выключен",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HyperOsSwitch(settings.enabled, {
                        IslandPreferences.change(context, settings.copy(enabled = it))
                    }, Modifier.semantics { contentDescription = "Включить HI Studio" })
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            SettingsLink("Язык приложения", appLanguage(context).label, Icons.Default.Language) {
                languageDialog = true
            }
            SettingsLink("Обновления через Obtainium", "Добавить HI Studio из GitHub", Icons.Default.SystemUpdateAlt) {
                val addSource = Uri.Builder().scheme("obtainium").authority("add")
                    .appendQueryParameter("url", "https://github.com/hottabbe/hi-studio")
                    .build()
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, addSource))
                } catch (_: ActivityNotFoundException) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://obtainium.imranr.dev/")))
                    } catch (_: ActivityNotFoundException) {
                        message(tr("Установите Obtainium и повторите попытку"))
                    }
                }
            }
            Text("Добавьте значок HI Studio через редактирование Центра управления",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall)

            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Вести логи", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (settings.fileLogging) "События без текста уведомлений и кодов"
                        else "Файловый журнал выключен",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HyperOsSwitch(settings.fileLogging, {
                    IslandPreferences.change(context, settings.copy(fileLogging = it))
                }, Modifier.semantics { contentDescription = "Вести логи" })
            }
            if (settings.fileLogging || hasSavedEvents) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsLink("Сохранить журнал", "Выгрузить события в файл", Icons.Default.Download) {
                    exportLog.launch("hyperisland-events.jsonl")
                }
            }
        }
        HyperOsCard(Modifier.fillMaxWidth()) {
            Text("Резервная копия · JSON", modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
                style = MaterialTheme.typography.titleMedium)
            SettingsLink("Экспорт настроек", "Сохранить правила и параметры", Icons.Default.Backup) {
                export.launch("hyperisland-settings.json")
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            SettingsLink("Импорт настроек", "Восстановить из файла", Icons.Default.UploadFile) {
                import.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }
    }
}
