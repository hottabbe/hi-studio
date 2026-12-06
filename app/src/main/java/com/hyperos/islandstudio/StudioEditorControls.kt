package com.hyperos.islandstudio

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onDismiss) { Text("Готово") }
            }
            content()
        }
    }
}

@Composable
internal fun <T> StudioSegments(
    options: List<T>, pager: PagerState, label: (T) -> String, modifier: Modifier = Modifier,
    onSelect: (T) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val position = (pager.currentPage + pager.currentPageOffsetFraction)
        .coerceIn(0f, options.lastIndex.toFloat())
    Row(
        modifier.fillMaxWidth().background(colors.surfaceContainerHigh, CircleShape)
            .padding(3.dp).selectableGroup()
            .drawBehind {
                val width = size.width / options.size
                val index = if (layoutDirection == LayoutDirection.Ltr) position
                    else options.lastIndex - position
                drawRoundRect(
                    color = colors.primaryContainer,
                    topLeft = Offset(width * index, 0f),
                    size = Size(width, size.height),
                    cornerRadius = CornerRadius(size.height / 2f)
                )
            }
    ) {
        options.forEachIndexed { index, option ->
            val active = index == pager.currentPage
            val emphasis = 1f - abs(index - position).coerceAtMost(1f)
            Box(Modifier.weight(1f).clip(CircleShape)
                .selectable(active, role = Role.Tab, onClick = {
                    if (index != pager.targetPage) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(option)
                    }
                }).heightIn(min = 40.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center) {
                Text(label(option), style = MaterialTheme.typography.labelLarge,
                    color = lerp(colors.onSurfaceVariant, colors.onPrimaryContainer, emphasis))
            }
        }
    }
}

@Composable
internal fun IslandModuleCarousel(
    modules: List<BigIslandRightZoneType>, selected: BigIslandRightZoneType,
    onSelect: (BigIslandRightZoneType) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        modules.forEach { module ->
            val active = selected == module
            val icon = when (module) {
                BigIslandRightZoneType.ICON_ONLY -> Icons.Default.Image
                BigIslandRightZoneType.TEXT_PAIR -> Icons.Default.ShortText
                BigIslandRightZoneType.CIRCULAR_PROGRESS -> Icons.Default.DonutLarge
                BigIslandRightZoneType.ANIMATED_TIMER -> Icons.Default.Timer
                BigIslandRightZoneType.FIXED_DIGITS -> Icons.Default.Numbers
            }
            Column(
                Modifier.width(108.dp).heightIn(min = 78.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (active) colors.primaryContainer else colors.surfaceContainerHigh)
                    .selectable(active, role = Role.RadioButton, onClick = {
                        if (!active) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(module)
                        }
                    }).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, null, tint = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
                Text(module.label, style = MaterialTheme.typography.labelMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HapticScrubber(
    label: String,
    values: List<Int>,
    value: Int,
    default: Int,
    format: (Int) -> String,
    tickWidth: Dp = 44.dp,
    onChange: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentValue by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val selected = values.indices.minBy { abs(values[it].toLong() - value) }
    val reset = values.indexOf(default).coerceAtLeast(0)
    val list = rememberLazyListState(selected)
    val centered by remember(list) {
        derivedStateOf {
            val layout = list.layoutInfo
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index
        }
    }
    LaunchedEffect(list, values) {
        var previous: Int? = null
        var scrolling = false
        snapshotFlow { centered to list.isScrollInProgress }.collect { (index, moving) ->
            if (index != null && index in values.indices) {
                if (moving && previous != null && previous != index) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                if (scrolling && !moving && values[index] != currentValue) change(values[index])
                previous = index
            }
            scrolling = moving
        }
    }
    fun seek(index: Int) {
        if (index == centered) {
            if (values[index] != currentValue) change(values[index])
        } else scope.launch {
            list.animateScrollToItem(index)
            if (values[index] != currentValue) change(values[index])
        }
    }
    val index = centered?.coerceIn(values.indices) ?: selected
    Text(label, style = MaterialTheme.typography.titleSmall)
    BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(18.dp))
        .background(scheme.surfaceContainerHigh)
        .pointerInput(values, reset) { detectTapGestures(onDoubleTap = { seek(reset) }) }
        .semantics(mergeDescendants = true) {
            contentDescription = tr(label)
            stateDescription = format(values[index])
            progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..values.lastIndex.toFloat(),
                (values.size - 2).coerceAtLeast(0))
            setProgress { requested ->
                seek(requested.roundToInt().coerceIn(values.indices))
                true
            }
            customActions = listOf(CustomAccessibilityAction(tr("Сбросить значение")) { seek(reset); true })
        }) {
        val padding = ((maxWidth - tickWidth) / 2f).coerceAtLeast(0.dp)
        LazyRow(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(32.dp), state = list,
            contentPadding = PaddingValues(horizontal = padding),
            flingBehavior = rememberSnapFlingBehavior(lazyListState = list),
            verticalAlignment = Alignment.CenterVertically) {
            items(values.size) { tick ->
                Box(Modifier.width(tickWidth), contentAlignment = Alignment.Center) {
                    val major = tickWidth >= 40.dp || values[tick] % 5 == 0
                    Box(Modifier.width(2.dp).height(if (major) 17.dp else 9.dp)
                        .background(scheme.onSurfaceVariant.copy(alpha = if (major) .60f else .30f), CircleShape))
                }
            }
        }
        Box(Modifier.align(Alignment.BottomStart).width(28.dp).height(32.dp)
            .background(Brush.horizontalGradient(listOf(scheme.surfaceContainerHigh, Color.Transparent))))
        Box(Modifier.align(Alignment.BottomEnd).width(28.dp).height(32.dp)
            .background(Brush.horizontalGradient(listOf(Color.Transparent, scheme.surfaceContainerHigh))))
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).width(3.dp).height(22.dp)
            .background(scheme.primary, CircleShape))
        Text(format(values[index]), Modifier.align(Alignment.TopCenter).padding(top = 5.dp).clearAndSetSemantics {},
            style = MaterialTheme.typography.titleMedium, color = scheme.primary)
    }
}
