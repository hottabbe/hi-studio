package com.hyperos.islandstudio

import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.Modifier

/** Scrolls compact rule labels only when their text exceeds the measured width. */
internal fun Modifier.ruleTextMarquee(): Modifier = basicMarquee(iterations = Int.MAX_VALUE)
