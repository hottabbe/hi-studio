package com.hyperos.islandstudio

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Строки экрана живут рядом с разметкой: русская версия — ключ, английская — значение.
private fun ns(russian: String, english: String): String =
    if (activeAppLocale.language.startsWith("en")) english else russian

private const val SAMPLE_INTERVAL_MS = 15_000L

/**
 * Постоянное уведомление HI Studio: раскладка плиток, их содержимое и Live Update.
 * Пока экран виден, реальные показатели снимаются на IO-потоке и попадают в предпросмотр.
 */
@Composable
internal fun StudioNotificationScreen(
    config: StudioNotificationConfig,
    studioEnabled: Boolean,
    onChange: (StudioNotificationConfig) -> Unit
) {
    val context = LocalContext.current
    val metrics = remember(context) { StudioTileMetrics(context) }
    val visibleRows = config.visibleRows
    val metricsInUse = remember(visibleRows) { visibleRows.flatten().map { it.metric }.toSet() }
    val liveSupported = remember(context) { LiveUpdates.isSupported(context) }
    var promotionAvailable by remember(context, config.liveUpdate) {
        mutableStateOf(config.liveUpdate && LiveUpdates.isPromotionAvailable(context))
    }
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    var values by remember { mutableStateOf<Map<StudioTileMetric, String>>(emptyMap()) }
    var picker by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var colorPicker by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    fun updateRow(index: Int, row: List<StudioNotificationTile>) {
        if (index !in config.rows.indices) return
        onChange(config.copy(rows = config.rows.mapIndexed { i, existing ->
            if (i == index) row else existing
        }))
    }

    LaunchedEffect(lifecycle, metrics, metricsInUse, config.liveUpdate) {
        suspend fun tick() {
            values = withContext(Dispatchers.IO) { metrics.read(metricsInUse) }
            if (config.liveUpdate) promotionAvailable = LiveUpdates.isPromotionAvailable(context, force = true)
            delay(SAMPLE_INTERVAL_MS)
        }
        if (lifecycle == null) while (true) tick()
        else lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) tick() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(ns("Плитки уведомления", "Notification tiles"),
                    style = MaterialTheme.typography.headlineSmall)
                Text(ns("Постоянное уведомление со значениями системы: батарея, память, сеть и другие.",
                    "An ongoing notification with system values: battery, memory, network and more."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!studioEnabled) {
            item {
                HyperOsCard(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )) {
                    Text(ns("HI Studio выключен: раскладка сохранится, но уведомление не публикуется.",
                        "HI Studio is off: the layout is saved, but the notification is not published."),
                        Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
        item { StudioPreview(visibleRows, values, config.liveUpdate && promotionAvailable) }
        if (StudioTileMetric.CPU in metricsInUse && values[StudioTileMetric.CPU] == "—") {
            item {
                Text(ns("Если загрузка CPU остаётся «—», прошивка не даёт прочитать её.",
                    "If CPU usage stays at “—”, the firmware does not expose it."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            StudioLayoutCard(config.layout) { layout ->
                if (layout != config.layout) onChange(config.copy(layout = layout))
            }
        }
        item {
            StudioLiveUpdateCard(config.liveUpdate, liveSupported, promotionAvailable) { enabled ->
                onChange(config.copy(liveUpdate = enabled))
            }
        }
        itemsIndexed(visibleRows, key = { index, _ -> "studio-row-$index" }) { index, row ->
            StudioRowEditor(index + 1, row, values,
                onPickMetric = { tileIndex -> picker = index to tileIndex },
                onPickColor = { tileIndex -> colorPicker = index to tileIndex },
                onChange = { updated -> updateRow(index, updated) })
        }
    }

    picker?.let { (rowIndex, tileIndex) ->
        val row = config.rows.getOrNull(rowIndex) ?: return@let
        val tile = row.getOrNull(tileIndex) ?: return@let
        StudioSheet(ns("Показатель плитки", "Tile metric"), onDismiss = { picker = null }) {
            StudioTileMetric.entries.forEach { metric ->
                HyperOsChoice(
                    selected = metric == tile.metric,
                    onClick = {
                        updateRow(rowIndex, row.mapIndexed { index, item ->
                            if (index == tileIndex) item.copy(metric = metric) else item
                        })
                        picker = null
                    },
                    label = { Text(metric.title(context)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    colorPicker?.let { (rowIndex, tileIndex) ->
        val row = config.rows.getOrNull(rowIndex) ?: return@let
        val tile = row.getOrNull(tileIndex) ?: return@let
        StudioTileColorSheet(
            tile = tile,
            metricValue = values[tile.metric] ?: "—",
            onColor = { argb ->
                updateRow(rowIndex, row.mapIndexed { index, item ->
                    if (index == tileIndex) item.copy(colorArgb = argb) else item
                })
            },
            onDismiss = { colorPicker = null }
        )
    }
}

@Composable
private fun StudioPreview(
    rows: List<List<StudioNotificationTile>>,
    values: Map<StudioTileMetric, String>,
    promoted: Boolean
) {
    HyperOsCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("HI Studio", style = MaterialTheme.typography.titleSmall)
            HorizontalDivider()
            val context = LocalContext.current
            if (rows.all { it.isEmpty() }) {
                Text(ns("Перехват уведомлений активен", "Notification listener is active"))
            } else if (promoted) {
                rows.filter { it.isNotEmpty() }.forEach { row ->
                    Text(row.joinToString("  ·  ") { tile ->
                        "${tile.metric.title(context)}: ${values[tile.metric] ?: "—"}"
                    }, style = MaterialTheme.typography.bodySmall)
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.forEach { row ->
                    if (row.isEmpty()) return@forEach
                    Row(Modifier.fillMaxWidth().height(52.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { tile ->
                            StudioPreviewTile(tile, values[tile.metric] ?: "—",
                                Modifier.weight(tile.span.toFloat()).fillMaxHeight())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioPreviewTile(
    tile: StudioNotificationTile,
    value: String,
    modifier: Modifier = Modifier
) {
    val label = tile.metric.title(LocalContext.current)
    val background = studioTileColor(tile)
    val textColor = Color(studioTileTextColor(background))
    Column(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(Color(background))
            .padding(horizontal = 7.dp, vertical = 5.dp)
            .semantics { contentDescription = "$label: $value" },
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = textColor.copy(alpha = .82f),
            style = MaterialTheme.typography.labelSmall)
        Text(value, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 1, color = textColor,
            overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun StudioLayoutCard(
    selected: StudioNotificationLayout,
    onChange: (StudioNotificationLayout) -> Unit
) {
    HyperOsCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(ns("Раскладка", "Layout"), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioNotificationLayout.entries.forEach { layout ->
                    HyperOsChoice(selected == layout, { onChange(layout) },
                        label = { Text(layoutTitle(layout), maxLines = 1) },
                        modifier = Modifier.weight(1f))
                }
            }
            Text(layoutHint(selected), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StudioLiveUpdateCard(
    liveUpdate: Boolean,
    liveSupported: Boolean,
    promotionAvailable: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val context = LocalContext.current
    HyperOsCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingToggle(
                title = "Live Update",
                subtitle = ns("Системная сводка вместо ваших плиток",
                    "Native summary instead of your tiles"),
                checked = liveUpdate,
                onChange = onToggle
            )
            Text(
                ns("Необязательно. На поддерживаемых Android система показывает нативную сводку в чипе и шторке; без Live Update плитки остаются.",
                    "Optional. On supported Android versions the system shows a native summary in the chip and the shade; without Live Update the tiles stay."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (liveUpdate && !liveSupported) {
                Text(ns("Live Updates недоступны этой системе — плитки останутся.",
                    "Live Updates are unavailable on this system — your tiles stay."),
                    style = MaterialTheme.typography.bodySmall)
            } else if (liveUpdate && !promotionAvailable) {
                Text(ns("Разрешение не выдано, поэтому пока показываются плитки.",
                    "The permission is not granted, so the tiles are shown for now."),
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { HyperOsDiagnostics.openPromotedNotificationSettings(context) }) {
                    Icon(Icons.Default.Settings, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(ns("Настройки Live Updates", "Live Updates settings"))
                }
            }
        }
    }
}

@Composable
private fun StudioRowEditor(
    number: Int,
    row: List<StudioNotificationTile>,
    values: Map<StudioTileMetric, String>,
    onPickMetric: (Int) -> Unit,
    onPickColor: (Int) -> Unit,
    onChange: (List<StudioNotificationTile>) -> Unit
) {
    val free = (STUDIO_TILE_COLUMNS - row.sumOf { it.span }).coerceAtLeast(0)
    HyperOsCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ns("Строка ", "Row ") + number, Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall)
                Text("${row.sumOf { it.span }.coerceAtMost(STUDIO_TILE_COLUMNS)} / $STUDIO_TILE_COLUMNS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            row.forEachIndexed { tileIndex, tile ->
                StudioTileEditor(
                    tile = tile,
                    value = values[tile.metric] ?: "—",
                    canGrow = free > 0,
                    canMoveLeft = tileIndex > 0,
                    canMoveRight = tileIndex < row.lastIndex,
                    onPick = { onPickMetric(tileIndex) },
                    onPickColor = { onPickColor(tileIndex) },
                    onSpanChange = { span -> onChange(row.mapIndexed { index, item ->
                        if (index == tileIndex) item.copy(span = span) else item }) },
                    onMove = { offset ->
                        val target = tileIndex + offset
                        if (target in row.indices) {
                            val reordered = row.toMutableList()
                            val moved = reordered[tileIndex]
                            reordered[tileIndex] = reordered[target]
                            reordered[target] = moved
                            onChange(reordered)
                        }
                    },
                    onDelete = { onChange(row.filterIndexed { index, _ -> index != tileIndex }) }
                )
            }
            if (free > 0) {
                HyperOsButton(onClick = { onChange(row + StudioNotificationTile(defaultMetricFor(row))) },
                    modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(ns("Добавить плитку", "Add tile"))
                }
            }
        }
    }
}

@Composable
private fun StudioTileEditor(
    tile: StudioNotificationTile,
    value: String,
    canGrow: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onPick: () -> Unit,
    onPickColor: () -> Unit,
    onSpanChange: (Int) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit
) {
    val customColor = tile.colorArgb != null
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onPick)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (customColor) 14.dp else 10.dp).clip(CircleShape)
                .background(Color(studioTileColor(tile)))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(tile.metric.title(LocalContext.current),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onPickColor, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.Palette, ns("Цвет плитки", "Tile color"),
                    Modifier.size(19.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.DeleteOutline, ns("Удалить плитку", "Delete tile"),
                    Modifier.size(19.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton({ onSpanChange(tile.span - 1) }, enabled = tile.span > 1,
                modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Remove, ns("Уже", "Narrower"), Modifier.size(18.dp))
            }
            Text("${tile.span} / $STUDIO_TILE_COLUMNS",
                style = MaterialTheme.typography.labelLarge)
            IconButton({ onSpanChange(tile.span + 1) }, enabled = canGrow,
                modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Add, ns("Шире", "Wider"), Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            IconButton({ onMove(-1) }, enabled = canMoveLeft, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ChevronLeft,
                    ns("Переместить влево", "Move left"), Modifier.size(20.dp))
            }
            IconButton({ onMove(1) }, enabled = canMoveRight, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ChevronRight,
                    ns("Переместить вправо", "Move right"), Modifier.size(20.dp))
            }
        }
    }
}

/**
 * Цвет одной плитки: живой мини-предпросмотр, возврат к стандартному цвету
 * показателя и привычная палитра с вводом HEX. Значения сохраняются сразу.
 */
@Composable
private fun StudioTileColorSheet(
    tile: StudioNotificationTile,
    metricValue: String,
    onColor: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val background = studioTileColor(tile)
    val textColor = Color(studioTileTextColor(background))
    val customHex = tile.colorArgb?.let(::studioColorHex)
    StudioSheet(ns("Цвет плитки", "Tile color"), onDismiss = onDismiss) {
        Text(ns("Предпросмотр", "Preview"), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp))
            .background(Color(background)).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.Center) {
            Text(tile.metric.title(context), fontSize = 11.sp, lineHeight = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = textColor.copy(alpha = .82f))
            Text(metricValue, fontSize = 16.sp, lineHeight = 19.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = textColor,
                fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(ns("Текущий цвет", "Current color"), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium)
            Text(customHex ?: ns("Стандартный", "Default"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HyperOsChoice(
            selected = tile.colorArgb == null,
            onClick = { onColor(null) },
            label = { Text(ns("Стандартный цвет", "Default color")) },
            modifier = Modifier.fillMaxWidth()
        )
        Text(ns("Без своего цвета плитка окрашивается цветом показателя.",
            "Without a custom color the tile uses the metric color."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        AdaptiveColorPill(
            label = ns("Свой цвет", "Custom color"),
            value = customHex.orEmpty(),
            onColorSelected = { hex -> onColor(studioColorArgb(hex)) }
        )
    }
}

/** `#RRGGBB` для поля цвета, без альфы: палитра и HEX-редактор работают с шестью знаками. */
private fun studioColorHex(argb: Int): String =
    "#" + (argb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

private fun studioColorArgb(hex: String): Int? =
    normalizeHexColor(hex)?.let { runCatching { AndroidColor.parseColor(it) }.getOrNull() }

private fun layoutTitle(layout: StudioNotificationLayout): String = when (layout) {
    StudioNotificationLayout.STANDARD -> ns("Стандарт", "Standard")
    StudioNotificationLayout.ONE_ROW -> "1 × 4"
    StudioNotificationLayout.TWO_ROWS -> "2 × 4"
}

private fun layoutHint(layout: StudioNotificationLayout): String = when (layout) {
    StudioNotificationLayout.STANDARD -> ns("Обычное уведомление о работе HI Studio.", "Standard HI Studio status notification.")
    StudioNotificationLayout.ONE_ROW -> ns("Одна строка из четырёх ячеек.", "One row of four cells.")
    StudioNotificationLayout.TWO_ROWS -> ns("Две строки по четыре ячейки.", "Two rows of four cells each.")
}

private fun defaultMetricFor(row: List<StudioNotificationTile>): StudioTileMetric {
    val used = row.map { it.metric }.toSet()
    return StudioTileMetric.entries.firstOrNull { it !in used } ?: StudioTileMetric.entries.first()
}
