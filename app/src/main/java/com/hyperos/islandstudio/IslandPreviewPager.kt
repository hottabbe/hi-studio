package com.hyperos.islandstudio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun IslandPreviewPager(state: PagerState, content: @Composable (Int) -> Unit) {
    val pageHeights = remember(state) { mutableStateMapOf<Int, Int>() }

    fun viewportHeight(fallback: Int): Int {
        val current = state.currentPage
        val offset = state.currentPageOffsetFraction
        val adjacent = if (offset < 0f) current - 1 else current + 1
        val from = pageHeights[current] ?: fallback
        val to = pageHeights[adjacent] ?: from
        return (from + (to - from) * abs(offset)).roundToInt()
    }

    // Measure all three previews at their natural heights. The outer layout follows the
    // swipe, while each preview can fit inside that viewport without being cropped.
    HorizontalPager(
        state = state,
        modifier = Modifier.fillMaxWidth().layout { measurable, constraints ->
            val pager = measurable.measure(constraints)
            val height = viewportHeight(pager.height).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(pager.width, height) {
                pager.placeRelative(0, (height - pager.height) / 2)
            }
        },
        beyondViewportPageCount = state.pageCount - 1,
        pageSpacing = 12.dp,
        verticalAlignment = Alignment.CenterVertically
    ) { index ->
        Box(
            Modifier.fillMaxWidth()
                .onSizeChanged { pageHeights[index] = it.height }
                .graphicsLayer {
                    val height = size.height
                    if (height > 0f) {
                        val fit = (viewportHeight(height.roundToInt()) / height).coerceAtMost(1f)
                        scaleX = fit
                        scaleY = fit
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            content(index)
        }
    }
}
