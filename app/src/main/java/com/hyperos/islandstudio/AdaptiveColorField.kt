package com.hyperos.islandstudio

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Balanced accent colours shown on the folded pill; the full palette stays in the sheet. */
internal val islandQuickColorSwatches = listOf("#2196F3", "#4CAF50", "#FFC107", "#FF9800", "#F44336")

/** Accepts `#RGB`, `#RRGGBB` (with or without the hash) and returns `#RRGGBB`, else null. */
internal fun normalizeHexColor(input: String): String? {
    val raw = input.trim().removePrefix("#").uppercase()
    fun isHex(text: String) = text.all { it in '0'..'9' || it in 'A'..'F' }
    return when {
        raw.length == 6 && isHex(raw) -> "#$raw"
        raw.length == 3 && isHex(raw) -> "#" + raw.map { "$it$it" }.joinToString("")
        else -> null
    }
}

/** Name for values like `` (system), `auto` or a raw hex picked outside the palette. */
internal fun colorDisplayName(hex: String): String {
    val trimmed = hex.trim()
    if (trimmed.equals(AUTO_ISLAND_COLOR, true)) return "Авто · по иконке приложения"
    if (trimmed.isEmpty()) return "Не задан"
    val name = colorName(trimmed)
    return if (name == "Выбранный цвет") trimmed.uppercase() else name
}

/** Which stored colour a card colour control currently edits. */
internal enum class IslandColorThemeTarget(val label: String) {
    LIGHT("Светлая тема"),
    DARK("Тёмная тема"),
    SINGLE("Одна для обеих тем")
}

/**
 * Compact ☀️/🌙/⇄ switch. Light and dark values are stored side by side and stay
 * untouched unless the user explicitly writes the same colour to both.
 */
@Composable
internal fun ColorThemeSplitToggle(
    target: IslandColorThemeTarget,
    onTargetChange: (IslandColorThemeTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerHigh)
            .padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IslandColorThemeTarget.entries.forEach { option ->
            val selected = option == target
            Box(
                Modifier.size(38.dp, 32.dp).clip(RoundedCornerShape(16.dp))
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onTargetChange(option) })
                    .semantics { contentDescription = tr(option.label) }
                    .background(if (selected) colors.primaryContainer else Color.Transparent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (option) {
                        IslandColorThemeTarget.LIGHT -> Icons.Default.LightMode
                        IslandColorThemeTarget.DARK -> Icons.Default.DarkMode
                        IslandColorThemeTarget.SINGLE -> Icons.Default.Contrast
                    },
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                    tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Adaptive color pill: Auto, system, inherit, quick swatches and a `+` that opens
 * the palette sheet with HEX input.
 */
@Composable
internal fun AdaptiveColorPill(
    label: String,
    value: String,
    onColorSelected: (String) -> Unit,
    allowSystemDefault: Boolean = false,
    allowAuto: Boolean = false,
    allowInherit: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val quickSwatches = remember(value) {
        val custom = value.trim().uppercase()
        val isSpecial = value.isBlank() || custom == AUTO_ISLAND_COLOR.uppercase()
        val isKnown = islandQuickColorSwatches.any { it.equals(custom, true) }
        if (!isSpecial && !isKnown && normalizeHexColor(custom) != null) {
            (listOf(custom) + islandQuickColorSwatches).take(6)
        } else {
            islandQuickColorSwatches
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                colorDisplayName(value),
                modifier = Modifier.weight(1f, fill = false).ruleTextMarquee(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp))
                .background(colors.surfaceContainerHigh).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f).height(48.dp).horizontalScroll(rememberScrollState())
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (allowAuto) {
                    ColorMarkerSwatch(
                        selected = value.equals(AUTO_ISLAND_COLOR, true),
                        label = "Авто · по иконке приложения",
                        icon = Icons.Default.AutoAwesome,
                        onClick = { onColorSelected(AUTO_ISLAND_COLOR) }
                    )
                }
                if (allowSystemDefault) {
                    ColorMarkerSwatch(
                        selected = value.isBlank(),
                        label = "Цвет темы устройства",
                        brush = Brush.linearGradient(
                            listOf(Color(0xFF4285F4), Color(0xFF34A853), Color(0xFFFBBC05), Color(0xFFEA4335))
                        ),
                        onClick = { onColorSelected("") }
                    )
                }
                if (allowInherit) {
                    ColorMarkerSwatch(
                        selected = value.isBlank(),
                        label = "Как на острове",
                        icon = Icons.Default.Link,
                        onClick = { onColorSelected("") }
                    )
                }
                quickSwatches.forEach { hex ->
                    ColorDotSwatch(
                        hex = hex,
                        selected = value.equals(hex, true),
                        label = colorDisplayName(hex),
                        onClick = { onColorSelected(hex) }
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { open = true },
                modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.primaryContainer)
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = tr("Выбрать цвет"),
                    modifier = Modifier.size(20.dp),
                    tint = colors.onPrimaryContainer
                )
            }
        }
    }
    if (open) {
        ColorPaletteSheet(
            label = label,
            value = value,
            allowSystemDefault = allowSystemDefault,
            allowAuto = allowAuto,
            allowInherit = allowInherit,
            onColorSelected = onColorSelected,
            onDismiss = { open = false }
        )
    }
}

/** Card title / content row: one pill per logical colour plus the ☀️/🌙/⇄ switch. */
@Composable
internal fun ThemeColorRow(
    label: String,
    target: IslandColorThemeTarget,
    onTargetChange: (IslandColorThemeTarget) -> Unit,
    lightHex: String,
    darkHex: String,
    onLight: (String) -> Unit,
    onDark: (String) -> Unit,
    onBoth: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            ColorThemeSplitToggle(target, onTargetChange)
        }
        AdaptiveColorPill(
            label = when (target) {
                IslandColorThemeTarget.LIGHT -> "Светлая тема"
                IslandColorThemeTarget.DARK -> "Тёмная тема"
                IslandColorThemeTarget.SINGLE -> "Одна для обеих тем"
            },
            value = if (target == IslandColorThemeTarget.DARK) darkHex else lightHex,
            onColorSelected = { hex ->
                when (target) {
                    IslandColorThemeTarget.LIGHT -> onLight(hex)
                    IslandColorThemeTarget.DARK -> onDark(hex)
                    IslandColorThemeTarget.SINGLE -> onBoth(hex)
                }
            }
        )
    }
}

@Composable
private fun ColorDotSwatch(
    hex: String,
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    size: Dp = 40.dp
) {
    val colors = MaterialTheme.colorScheme
    val color = runCatching { Color(AndroidColor.parseColor(hex)) }.getOrDefault(Color(0xFF9E9E9E))
    Box(
        Modifier.size(size)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = tr(label) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(size - 8.dp).clip(CircleShape).background(color)
                .then(
                    if (selected) {
                        Modifier.border(2.dp, colors.primary, CircleShape)
                    } else {
                        Modifier.border(1.dp, colors.outlineVariant, CircleShape)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (color.luminance() > 0.5f) Color.Black else Color.White
                )
            }
        }
    }
}

@Composable
private fun ColorMarkerSwatch(
    selected: Boolean,
    label: String,
    icon: ImageVector? = null,
    brush: Brush? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(40.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = tr(label) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape)
                .then(
                    if (brush != null) {
                        Modifier.background(brush)
                    } else {
                        Modifier.background(colors.surfaceContainerHighest)
                    }
                )
                .then(
                    if (selected) Modifier.border(2.dp, colors.primary, CircleShape)
                    else Modifier.border(1.dp, colors.outlineVariant, CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (brush != null) Color.White else colors.primary
                )
            } else if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}

/** Full palette + HEX input. The original colour list is preserved as-is. */
@Composable
private fun ColorPaletteSheet(
    label: String,
    value: String,
    allowSystemDefault: Boolean,
    allowAuto: Boolean,
    allowInherit: Boolean,
    onColorSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var hexDraft by remember(value) {
        mutableStateOf(if (normalizeHexColor(value) != null) value.trim().uppercase() else "")
    }
    var hexError by remember { mutableStateOf(false) }
    val hexPreview = normalizeHexColor(hexDraft)?.let {
        runCatching { Color(AndroidColor.parseColor(it)) }.getOrNull()
    }
    HyperOsDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row {
                    Text(
                        "Текущий цвет",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Text(" · ", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text(
                        colorDisplayName(value),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                if (allowAuto) {
                    PaletteSpecialOption(
                        icon = Icons.Default.AutoAwesome,
                        title = "Авто · по иконке приложения",
                        selected = value.equals(AUTO_ISLAND_COLOR, true),
                        onClick = { onColorSelected(AUTO_ISLAND_COLOR); onDismiss() }
                    )
                }
                if (allowSystemDefault) {
                    PaletteSpecialOption(
                        icon = Icons.Default.AutoAwesome,
                        title = "Использовать цвет темы устройства",
                        selected = value.isBlank(),
                        onClick = { onColorSelected(""); onDismiss() }
                    )
                }
                if (allowInherit) {
                    PaletteSpecialOption(
                        icon = Icons.Default.Link,
                        title = "Как на острове",
                        selected = value.isBlank(),
                        onClick = { onColorSelected(""); onDismiss() }
                    )
                }
                Text("Палитра", style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (row in userFriendlyPalette.chunked(6)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            row.forEach { hex ->
                                ColorDotSwatch(
                                    hex = hex,
                                    selected = value.equals(hex, true),
                                    label = colorDisplayName(hex),
                                    onClick = { onColorSelected(hex); onDismiss() }
                                )
                            }
                            repeat(6 - row.size) { Spacer(Modifier.size(40.dp)) }
                        }
                    }
                }
                Text("Свой цвет", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HyperOsTextField(
                        value = hexDraft,
                        onValueChange = { hexDraft = it.take(9); hexError = false },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        isError = hexError,
                        label = { Text("HEX") },
                        placeholder = { Text("#RRGGBB") }
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(hexPreview ?: colors.surfaceContainerHighest)
                            .border(1.dp, colors.outlineVariant, CircleShape)
                    )
                }
                if (hexError) {
                    Text(
                        "Введите цвет в формате #RRGGBB",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error
                    )
                }
                HyperOsButton(
                    onClick = {
                        val normalized = normalizeHexColor(hexDraft)
                        if (normalized == null) {
                            hexError = true
                        } else {
                            onColorSelected(normalized)
                            onDismiss()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Применить")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

@Composable
private fun PaletteSpecialOption(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth()
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}
