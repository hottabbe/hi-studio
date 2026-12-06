package com.hyperos.islandstudio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Updates the rule regex when the user edits a regex token block in the constructor. */
internal val LocalRegexPatternUpdater = compositionLocalOf<((String) -> Unit)?> { null }

/**
 * Inline token editor: plain text and variable pills share one compact field.
 * The stored template format is unchanged ([parseTemplateBlocks] / [asTemplate]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InlineTemplateEditor(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    placeholder: String? = null,
    trigger: TriggerConditionConfig
) {
    val available = remember(trigger.sourceType, trigger.regexFilters, trigger.regexPattern) {
        islandTokenCatalog.filter { trigger.hasTemplateToken(it.token) }
    }
    val blocks = remember(value) { parseTemplateBlocks(value) }
    var selected by remember { mutableIntStateOf(-1) }
    var textEditor by remember { mutableStateOf<Int?>(null) }
    var textDraft by remember { mutableStateOf("") }
    var pickerOpen by remember { mutableStateOf(false) }
    var replacing by remember { mutableStateOf(false) }
    var helpOpen by remember { mutableStateOf(false) }

    fun update(parts: List<TemplateBlock>) { onValueChange(parts.asTemplate()) }
    fun insertText() {
        textDraft = ""
        textEditor = -1
        selected = -1
    }

    val activeIndex = selected.takeIf { it in blocks.indices }
    val activeBlock = activeIndex?.let { blocks[it] }
    val colors = MaterialTheme.colorScheme

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    Modifier.weight(1f).heightIn(min = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (blocks.isEmpty()) {
                        Text(
                            placeholder ?: "Добавьте текст или данные события",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    }
                    blocks.forEachIndexed { index, block ->
                        val isSelected = index == activeIndex
                        if (block.variable) {
                            TokenBlockPill(
                                token = block.value,
                                selected = isSelected,
                                onClick = { selected = index },
                                onRemove = {
                                    update(blocks.filterIndexed { i, _ -> i != index })
                                    selected = -1
                                }
                            )
                        } else {
                            TextBlockPill(
                                text = block.value,
                                selected = isSelected,
                                onClick = {
                                    selected = index
                                    textDraft = block.value
                                    textEditor = index
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                IconButton(
                    onClick = { replacing = false; pickerOpen = true },
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.primaryContainer)
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = tr("Добавить переменную или текст"),
                        modifier = Modifier.size(20.dp),
                        tint = colors.onPrimaryContainer
                    )
                }
            }
        }
        if (activeIndex != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Положение блока",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    enabled = activeIndex > 0,
                    onClick = {
                        val next = blocks.toMutableList()
                        val block = next.removeAt(activeIndex)
                        next.add(activeIndex - 1, block)
                        selected = activeIndex - 1
                        update(next)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = tr("Передвинуть влево"),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    enabled = activeIndex < blocks.lastIndex,
                    onClick = {
                        val next = blocks.toMutableList()
                        val block = next.removeAt(activeIndex)
                        next.add(activeIndex + 1, block)
                        selected = activeIndex + 1
                        update(next)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = tr("Передвинуть вправо"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        val activeToken = activeBlock?.takeIf { it.variable }?.value
        val regexUpdater = LocalRegexPatternUpdater.current
        if ((activeToken == "{regex_1}" || activeToken == "{regex_2}") && regexUpdater != null) {
            val filters = trigger.effectiveRegexFilters
            val primary = filters.firstOrNull()?.pattern.orEmpty()
            val regexError = TemplateVariableEngine.regexError(primary)
            HyperOsTextField(
                value = primary,
                onValueChange = regexUpdater,
                label = { Text("${tr("Regex для")} $activeToken") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = regexError != null
            )
            Text(
                regexError?.let { "${tr("Ошибка regex: ")}$it" }
                    ?: if (filters.size > 1)
                        tr("Здесь редактируется первое выражение; остальные — на вкладке «Триггер».")
                    else "Это выражение используется блоками {regex_1} и {regex_2}.",
                style = MaterialTheme.typography.bodySmall,
                color = if (regexError != null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(visible = activeToken != null) {
            val currentGroup = activeToken?.let { islandTokenFor(it)?.group }
            val suggestions = if (currentGroup == null) {
                emptyList()
            } else {
                available.filter { it.group == currentGroup && it.token != activeToken }.take(4)
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                suggestions.forEach { spec ->
                    AssistChip(
                        onClick = {
                            val index = activeIndex ?: return@AssistChip
                            if (index in blocks.indices && blocks[index].variable) {
                                val next = blocks.toMutableList()
                                next[index] = TemplateBlock(spec.token, true)
                                update(next)
                            }
                        },
                        label = { Text(spec.title, maxLines = 1) },
                        leadingIcon = {
                            Icon(spec.icon, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    )
                }
                AssistChip(
                    onClick = { replacing = true; pickerOpen = true },
                    label = { Text("Все переменные", maxLines = 1) },
                    leadingIcon = {
                        Icon(Icons.Default.DataObject, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                )
            }
        }
    }
    if (pickerOpen) {
        TokenPickerSheet(
            replacing = replacing,
            available = available,
            onPick = { spec ->
                val next = blocks.toMutableList()
                if (replacing && activeIndex != null && activeIndex in next.indices && next[activeIndex].variable) {
                    next[activeIndex] = TemplateBlock(spec.token, true)
                } else {
                    val index = if (activeIndex != null) activeIndex + 1 else next.size
                    next.add(index, TemplateBlock(spec.token, true))
                    selected = index
                }
                update(next)
                pickerOpen = false
            },
            onAddText = {
                pickerOpen = false
                insertText()
            },
            onHelp = {
                pickerOpen = false
                helpOpen = true
            },
            onDismiss = { pickerOpen = false }
        )
    }
    if (helpOpen) {
        TokenHelpSheet(onDismiss = { helpOpen = false })
    }
    if (textEditor != null) {
        HyperOsDialog(
            onDismissRequest = { textEditor = null },
            title = { Text("Обычный текст") },
            text = {
                HyperOsTextField(
                    value = textDraft,
                    onValueChange = { textDraft = it },
                    modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                    singleLine = singleLine,
                    placeholder = { Text("Например: Осталось ") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val next = blocks.toMutableList()
                    val index = textEditor ?: -1
                    if (index in next.indices) {
                        if (textDraft.isEmpty()) next.removeAt(index) else next[index] = TemplateBlock(textDraft, false)
                    } else if (textDraft.isNotEmpty()) {
                        val insertion = if (activeIndex != null) activeIndex + 1 else next.size
                        next.add(insertion, TemplateBlock(textDraft, false))
                    }
                    update(next)
                    selected = -1
                    textEditor = null
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { textEditor = null }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun TokenBlockPill(
    token: String,
    selected: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.secondaryContainer else colors.primaryContainer)
            .clickable(onClickLabel = "Выбрать переменную", onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            islandTokenIcon(token),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = if (selected) colors.onSecondaryContainer else colors.onPrimaryContainer
        )
        Spacer(Modifier.width(5.dp))
        Text(
            islandTokenTitle(token),
            modifier = Modifier.weight(1f, fill = false).ruleTextMarquee(),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onSecondaryContainer else colors.onPrimaryContainer,
            maxLines = 1,
            softWrap = false
        )
        if (selected) {
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Default.Close,
                contentDescription = tr("Удалить переменную"),
                modifier = Modifier.size(14.dp).clip(CircleShape).clickable(onClick = onRemove),
                tint = colors.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun TextBlockPill(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        if (text.isBlank()) "Пробел" else text.replace("\n", " ↵ "),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurface,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.surfaceContainerHighest else Color.Transparent)
            .clickable(onClickLabel = "Изменить текст", onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .ruleTextMarquee()
    )
}

/** Grouped variable picker with search; opening it replaces or inserts a token. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TokenPickerSheet(
    replacing: Boolean,
    available: List<IslandToken>,
    onPick: (IslandToken) -> Unit,
    onAddText: () -> Unit,
    onHelp: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, available) {
        if (query.isBlank()) {
            available
        } else {
            available.filter { it.title.contains(query, true) || it.token.contains(query, true) }
        }
    }
    HyperOsDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (replacing) "Заменить переменную" else "Добавить в текст") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HyperOsTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Поиск переменной") }
                    )
                    IconButton(onClick = onHelp, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Default.HelpOutline,
                            contentDescription = tr("Справочник переменных"),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (!replacing) {
                    AssistChip(
                        onClick = onAddText,
                        label = { Text("Добавить текст") },
                        leadingIcon = {
                            Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
                IslandTokenGroup.entries.forEach { group ->
                    val items = filtered.filter { it.group == group }
                    if (items.isNotEmpty()) {
                        Text(
                            group.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items.forEach { spec ->
                                SuggestionChip(
                                    onClick = { onPick(spec) },
                                    label = { Text(spec.title, maxLines = 1) },
                                    icon = {
                                        Icon(spec.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                )
                            }
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    Text(
                        "Ничего не найдено",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

/** The variable reference that used to live on the logs screen. */
@Composable
private fun TokenHelpSheet(onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    HyperOsDialog(
        onDismissRequest = onDismiss,
        title = { Text("Справочник переменных") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "Данные, доступные в конструкторе текста",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                islandTokenCatalog.forEach { spec ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(
                            spec.token,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                            fontSize = 12.sp
                        )
                        Text(spec.description, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}
