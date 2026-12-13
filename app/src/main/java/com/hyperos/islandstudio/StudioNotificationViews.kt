package com.hyperos.islandstudio

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.provider.Settings
import android.util.TypedValue
import android.widget.RemoteViews

private val studioTileLayouts = intArrayOf(
    R.layout.studio_notification_tile_1,
    R.layout.studio_notification_tile_2,
    R.layout.studio_notification_tile_3,
    R.layout.studio_notification_tile_4
)

internal fun studioTileColor(metric: StudioTileMetric): Int = when (metric) {
    StudioTileMetric.BATTERY -> 0xFF246646.toInt()
    StudioTileMetric.BATTERY_TEMPERATURE, StudioTileMetric.BATTERY_VOLTAGE -> 0xFF8A470D.toInt()
    StudioTileMetric.POWER_SOURCE, StudioTileMetric.POWER_SAVER -> 0xFF426B23.toInt()
    StudioTileMetric.MEMORY -> 0xFF55428B.toInt()
    StudioTileMetric.STORAGE, StudioTileMetric.STORAGE_FREE -> 0xFF215D83.toInt()
    StudioTileMetric.NETWORK, StudioTileMetric.WIFI, StudioTileMetric.VPN -> 0xFF185F67.toInt()
    StudioTileMetric.CPU -> 0xFF8D315A.toInt()
    StudioTileMetric.CLOCK, StudioTileMetric.DATE, StudioTileMetric.UPTIME -> 0xFF345594.toInt()
    StudioTileMetric.ROTATION, StudioTileMetric.BRIGHTNESS, StudioTileMetric.DARK_MODE -> 0xFF565482.toInt()
    StudioTileMetric.RINGER -> 0xFF805246.toInt()
}

internal fun studioTileColor(tile: StudioNotificationTile): Int =
    tile.colorArgb?.or(0xFF000000.toInt()) ?: studioTileColor(tile.metric)

internal fun studioTileTextColor(background: Int): Int =
    if (Color.luminance(background) > 0.179f) Color.BLACK else Color.WHITE

private fun studioTileSettingsIntent(context: Context, metric: StudioTileMetric): PendingIntent {
    val section = Intent(metric.settingsAction)
    val intent = if (section.resolveActivity(context.packageManager) != null) section
        else Intent(Settings.ACTION_SETTINGS)
    return PendingIntent.getActivity(context, metric.ordinal, intent, PendingIntent.FLAG_IMMUTABLE)
}

internal fun studioNotificationViews(
    context: Context,
    rows: List<List<StudioNotificationTile>>,
    values: Map<StudioTileMetric, String>,
    expanded: Boolean
): RemoteViews = RemoteViews(context.packageName, R.layout.studio_notification_tiles).apply {
    removeAllViews(R.id.studio_tile_rows)
    for (row in rows) {
        val rowView = RemoteViews(context.packageName, R.layout.studio_notification_tile_row).apply {
            removeAllViews(R.id.studio_tile_row)
            val rowHeight = when {
                expanded -> 66f
                rows.size == 1 -> 36f
                else -> 48f
            }
            setViewLayoutHeight(R.id.studio_tile_row, rowHeight, TypedValue.COMPLEX_UNIT_DIP)
        }
        for (tile in row) {
            val label = tile.metric.title(context)
            val value = values[tile.metric] ?: "—"
            val tileView = RemoteViews(context.packageName, studioTileLayouts[tile.span - 1]).apply {
                val color = studioTileColor(tile)
                val textColor = studioTileTextColor(color)
                setInt(R.id.studio_tile_content, "setBackgroundColor", color)
                setTextViewText(R.id.studio_tile_label, label)
                setTextViewText(R.id.studio_tile_value, value)
                setTextColor(R.id.studio_tile_label, textColor)
                setTextColor(R.id.studio_tile_value, textColor)
                setContentDescription(R.id.studio_tile_content, "$label: $value")
                setOnClickPendingIntent(R.id.studio_tile_content, studioTileSettingsIntent(context, tile.metric))
                if (expanded) {
                    setViewLayoutHeight(R.id.studio_tile_label, 22f, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(R.id.studio_tile_value, 34f, TypedValue.COMPLEX_UNIT_DIP)
                } else if (rows.size == 1) {
                    setViewLayoutHeight(R.id.studio_tile_label, 13f, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(R.id.studio_tile_value, 19f, TypedValue.COMPLEX_UNIT_DIP)
                }
            }
            rowView.addView(R.id.studio_tile_row, tileView)
        }
        addView(R.id.studio_tile_rows, rowView)
    }
}
