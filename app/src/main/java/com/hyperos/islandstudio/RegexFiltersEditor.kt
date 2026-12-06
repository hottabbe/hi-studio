package com.hyperos.islandstudio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Список регулярных выражений правила. Каждое выражение раскрывается в
 * отдельную панель со своими словами и стоп-словами; порядок задаёт приоритет.
 */
@Composable
internal fun RegexFiltersEditor(
    trigger: TriggerConditionConfig,
    onChange: (TriggerConditionConfig) -> Unit
) {
    val filters = trigger.effectiveRegexFilters
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var testOpen by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    fun writeFilters(next: List<IslandRegexFilter>) {
        onChange(trigger.copy(
            regexFilters = next,
            regexPattern = next.firstOrNull()?.pattern.orEmpty(),
            requireRegexMatch = next.isNotEmpty() && trigger.requireRegexMatch
        ))
    }

    fun updateFilter(id: String, transform: (IslandRegexFilter) -> IslandRegexFilter) {
        writeFilters(filters.map { if (it.id == id) transform(it) else it })
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text("Регулярные выражения", style = MaterialTheme.typography.titleSmall)
            Text(
                if (filters.isEmpty()) "Добавьте выражение или готовый фильтр"
                else "${tr("Проверяются сверху вниз · ")}${filters.size}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }

        filters.forEachIndexed { index, filter ->
            val error = TemplateVariableEngine.regexError(filter.pattern)
            Surface(
                onClick = { editingId = filter.id },
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}", style = MaterialTheme.typography.labelMedium,
                            color = colors.primary, modifier = Modifier.width(22.dp))
                        Text(
                            filter.displayName(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.weight(1f).ruleTextMarquee()
                        )
                        if (error != null) {
                            Icon(
                                Icons.Default.ErrorOutline,
                                tr("Ошибка regex"),
                                modifier = Modifier.size(18.dp),
                                tint = colors.error
                            )
                        }
                        IconButton(
                            enabled = index > 0,
                            onClick = { writeFilters(filters.toMutableList().apply { add(index - 1, removeAt(index)) }) },
                            modifier = Modifier.size(32.dp)
                        ) { Icon(Icons.Default.ArrowUpward, tr("Выше"), Modifier.size(16.dp)) }
                        IconButton(
                            enabled = index < filters.lastIndex,
                            onClick = { writeFilters(filters.toMutableList().apply { add(index + 1, removeAt(index)) }) },
                            modifier = Modifier.size(32.dp)
                        ) { Icon(Icons.Default.ArrowDownward, tr("Ниже"), Modifier.size(16.dp)) }
                    }
                    Text(
                        filter.pattern.ifBlank { "Нажмите, чтобы задать выражение" },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 48.dp)
                            .verticalScroll(rememberScrollState()),
                        color = if (error != null) colors.error else colors.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (filter.keywordContains.isNotBlank()) MiniBadge("Слова в уведомлении")
                        if (filter.spoilerBlockedWords.isNotBlank()) MiniBadge("Стоп-слова")
                    }
                }
            }
        }

        TextButton(
            onClick = {
                val created = IslandRegexFilter()
                writeFilters(filters + created)
                editingId = created.id
            }
        ) {
            Icon(Icons.Default.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Добавить регулярное выражение")
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { testOpen = !testOpen }) {
                Icon(Icons.Default.Science, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (testOpen) "Скрыть проверку" else "Текст для проверки")
            }
            Spacer(Modifier.weight(1f))
            if (filters.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = trigger.requireRegexMatch,
                        onCheckedChange = { onChange(trigger.copy(requireRegexMatch = it)) }
                    )
                    Text("Только при совпадении", fontSize = 12.sp)
                }
            }
        }
        if (testOpen) RegexPipelineTester(trigger)

        if (filters.isNotEmpty() && trigger.requireRegexMatch &&
            filters.none { it.pattern.isNotBlank() }) {
            Text("Заполните хотя бы одно выражение, иначе правило не сработает.",
                style = MaterialTheme.typography.bodySmall, color = colors.error)
        }
    }

    val editing = editingId?.let { id -> filters.firstOrNull { it.id == id } }
    if (editing != null) {
        RegexFilterSheet(
            filter = editing,
            onDismiss = { editingId = null },
            onChange = { updateFilter(editing.id, it) },
            onDelete = {
                writeFilters(filters.filterNot { it.id == editing.id })
                editingId = null
            }
        )
    }
}

@Composable
private fun MiniBadge(text: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(text, Modifier.padding(horizontal = 7.dp, vertical = 2.dp).ruleTextMarquee(),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1, softWrap = false)
    }
}

@Composable
private fun RegexFilterSheet(
    filter: IslandRegexFilter,
    onDismiss: () -> Unit,
    onChange: ((IslandRegexFilter) -> IslandRegexFilter) -> Unit,
    onDelete: () -> Unit
) {
    val error = TemplateVariableEngine.regexError(filter.pattern)
    val suggestedName = if (filter.name.isBlank() && filter.pattern.isNotBlank()) {
        filter.displayName()
    } else ""
    StudioSheet("Регулярное выражение", onDismiss) {
        HyperOsTextField(
            value = filter.name,
            onValueChange = { value -> onChange { it.copy(name = value) } },
            label = { Text("Название (необязательно)") },
            placeholder = if (suggestedName.isEmpty()) {
                { Text(tr("Например, Шестизначный код")) }
            } else null,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        if (suggestedName.isNotEmpty()) {
            Text(
                suggestedName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        HyperOsTextField(
            value = filter.pattern,
            onValueChange = { value -> onChange { it.copy(pattern = value) } },
            label = { Text("Регулярное выражение") },
            placeholder = { Text("\\b(\\d{4,8})\\b") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp, max = 180.dp),
            isError = error != null
        )
        if (error != null) Text("${tr("Ошибка regex: ")}$error", color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        else if (filter.pattern.isNotBlank()) Text("Синтаксис корректный",
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)

        HyperOsTextField(
            value = filter.keywordContains,
            onValueChange = { value -> onChange { it.copy(keywordContains = value) } },
            label = { Text("Слова в уведомлении для этого Regex (необязательно)") },
            placeholder = { Text("код, code, пароль") },
            modifier = Modifier.fillMaxWidth().heightIn(max = 144.dp)
        )
        Text("Если поле заполнено, выражение проверяется только когда в тексте есть хотя бы одно из этих слов.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        HyperOsTextField(
            value = filter.spoilerBlockedWords,
            onValueChange = { value -> onChange { it.copy(spoilerBlockedWords = value) } },
            label = { Text("Стоп-слова для этого Regex (необязательно)") },
            placeholder = { Text("промокод, реклама") },
            modifier = Modifier.fillMaxWidth().heightIn(max = 144.dp)
        )
        Text("При найденном стоп-слове это выражение пропускается, остальные продолжают проверку.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Удалить выражение", color = MaterialTheme.colorScheme.error)
        }
    }
}

/**
 * Живой прогон тестового текста через общий конвейер фильтров и список Regex.
 */
@Composable
private fun RegexPipelineTester(trigger: TriggerConditionConfig) {
    val defaultText = when {
        trigger.sourceType == TriggerSourceType.CLIPBOARD_MATCH -> "Код: 482910"
        trigger.primaryRegexPattern.contains("order", true) -> "Заказ #849"
        trigger.primaryRegexPattern.contains("[A-Z]{2}", true) -> "Трек-номер: RR123456789CN"
        else -> "Код: 482910"
    }
    var edited by rememberSaveable { mutableStateOf<String?>(null) }
    val sample = edited ?: tr(defaultText)
    val evaluation by produceState<RegexPipelineResult?>(null, trigger, sample) {
        value = null
        delay(180)
        value = withContext(Dispatchers.Default) { evaluateRegexPipeline(trigger, sample) }
    }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HyperOsTextField(
            value = sample,
            onValueChange = { edited = it.take(240) },
            label = { Text("Текст для проверки") },
            modifier = Modifier.fillMaxWidth().heightIn(max = 144.dp)
        )
        val result = evaluation ?: return@Column
        val rejection = result.generalRejection
        if (rejection != null) {
            Text(rejection, color = colors.error, style = MaterialTheme.typography.bodySmall)
        } else if (result.matchedFilter != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CheckCircle, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    tr("Сработало: ") + result.matchedFilter.displayName(),
                    style = MaterialTheme.typography.bodySmall, color = colors.primary
                )
            }
            val values = result.groups.regexValues()
            if (values.isEmpty()) Text(tr("Нет групп захвата"), style = MaterialTheme.typography.bodySmall)
            values.forEachIndexed { index, value ->
                Text("{regex_${index + 1}}: $value", style = MaterialTheme.typography.bodySmall)
            }
        } else {
            Text("Совпадений нет", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
        result.outcomes.forEachIndexed { index, outcome ->
            val color = when (outcome.status) {
                RegexFilterStatus.MATCHED -> colors.primary
                RegexFilterStatus.NO_MATCH, RegexFilterStatus.NOT_EVALUATED -> colors.onSurfaceVariant
                else -> colors.error
            }
            val name = outcome.filter.displayName(emptyPattern = "")
            Text("${index + 1}. ${if (name.isBlank()) outcome.reason else "$name — ${outcome.reason}"}",
                style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

private fun IslandRegexFilter.displayName(emptyPattern: String = tr("Без выражения")) =
    name.ifBlank { if (pattern.isBlank()) emptyPattern else RegexHumanizer.summarize(pattern) }
