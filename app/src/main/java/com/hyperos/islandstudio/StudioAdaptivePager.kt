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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun StudioAdaptivePager(
    state: PagerState,
    pageSpacing: Dp,
    modifier: Modifier = Modifier,
    fitPreview: Boolean = false,
    content: @Composable (Int) -> Unit
) {
    val pageHeights = remember(state) { mutableStateMapOf<Int, Int>() }

    fun viewportHeight(fallback: Int): Int {
        val current = state.currentPage
        val offset = state.currentPageOffsetFraction
        val adjacent = if (offset < 0f) current - 1 else current + 1
        val from = pageHeights[current] ?: fallback
        val to = pageHeights[adjacent] ?: from
        return (from + (to - from) * abs(offset)).roundToInt()
    }

    // Keep adjacent pages measured, so changing which page is nearest cannot jump the height.
    // Settings stay top-aligned in their scroll viewport; previews shrink just enough to fit.
    HorizontalPager(
        state = state,
        modifier = modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
            val pager = measurable.measure(constraints)
            val height = viewportHeight(pager.height).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(pager.width, height) {
                val top = if (fitPreview) (height - pager.height) / 2 else 0
                pager.placeRelative(0, top)
            }
        },
        beyondViewportPageCount = state.pageCount - 1,
        pageSpacing = pageSpacing,
        verticalAlignment = if (fitPreview) Alignment.CenterVertically else Alignment.Top
    ) { index ->
        val page = Modifier.fillMaxWidth().onSizeChanged { pageHeights[index] = it.height }
        val fit = if (fitPreview) Modifier.graphicsLayer {
            val height = size.height
            if (height > 0f) {
                val scale = (viewportHeight(height.roundToInt()) / height).coerceAtMost(1f)
                scaleX = scale
                scaleY = scale
            }
        } else Modifier
        Box(page.then(fit), contentAlignment = if (fitPreview) Alignment.Center else Alignment.TopStart) {
            content(index)
        }
    }
}
