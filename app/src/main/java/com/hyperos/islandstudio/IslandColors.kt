package com.hyperos.islandstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import java.util.Locale

internal const val AUTO_ISLAND_COLOR = "auto"

internal fun IslandVisualConfig.resolveColors(
    context: Context,
    event: TriggerEventContext
): IslandVisualConfig {
    if (highlightColorHex != AUTO_ISLAND_COLOR) return this
    // Для системных событий (зарядка, Bluetooth, таймер) appIcon нет: берём
    // аватар/картинку уведомления, чтобы «авто» не сваливался в логотип Studio.
    val candidates = if (event.sourceType == TriggerSourceType.NOTIFICATION) {
        listOf(event.appIcon, event.senderIcon, event.largeIcon, event.smallIcon)
    } else {
        listOf(event.senderIcon, event.largeIcon, event.smallIcon, event.appIcon)
    }
    val seed = when (event.sourceType) {
        TriggerSourceType.BATTERY_CHARGING -> Color.parseColor("#00FF75")
        TriggerSourceType.CUSTOM_TIMER -> Color.parseColor("#FFB300")
        else -> {
            val icon = candidates.firstNotNullOfOrNull { candidate ->
                runCatching { candidate?.loadDrawable(context) }.getOrNull()
            } ?: context.applicationInfo.loadIcon(context.packageManager)
            iconAccent(icon)
        }
    }
    return copy(
        highlightColorHex = hex(ColorUtils.blendARGB(seed, Color.WHITE, 0.21f)),
        titleColorHex = hex(ColorUtils.blendARGB(seed, Color.BLACK, 0.79f)),
        titleColorDarkHex = hex(ColorUtils.blendARGB(seed, Color.WHITE, 0.83f)),
        contentColorHex = hex(ColorUtils.blendARGB(seed, Color.BLACK, 0.64f)),
        contentColorDarkHex = hex(ColorUtils.blendARGB(seed, Color.WHITE, 0.71f)),
        backgroundColorHex = ""
    )
}

private fun iconAccent(icon: Drawable): Int {
    val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
    val previousBounds = icon.copyBounds()
    val scores = FloatArray(24)
    val hue = FloatArray(24)
    val saturation = FloatArray(24)
    val brightness = FloatArray(24)
    val hsv = FloatArray(3)
    try {
        icon.setBounds(0, 0, bitmap.width, bitmap.height)
        icon.draw(Canvas(bitmap))
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (color in pixels) {
            if (Color.alpha(color) < 128) continue
            Color.colorToHSV(color, hsv)
            if (hsv[1] < 0.15f || hsv[2] < 0.16f) continue
            val bucket = (hsv[0] / 15).toInt().coerceIn(scores.indices)
            val weight = hsv[1] * hsv[2]
            scores[bucket] += weight
            hue[bucket] += hsv[0] * weight
            saturation[bucket] += hsv[1] * weight
            brightness[bucket] += hsv[2] * weight
        }
    } finally {
        icon.bounds = previousBounds
        bitmap.recycle()
    }
    val best = scores.indices.maxBy { scores[it] }
    val score = scores[best]
    if (score == 0f) return 0xFF687683.toInt()
    return Color.HSVToColor(floatArrayOf(
        hue[best] / score, saturation[best] / score, maxOf(0.65f, brightness[best] / score)
    ))
}

private fun hex(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)
