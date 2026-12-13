package com.hyperos.islandstudio

import org.json.JSONArray
import org.json.JSONObject

internal const val STUDIO_TILE_COLUMNS = 4

internal enum class StudioNotificationLayout(val rowCount: Int) {
    STANDARD(0), ONE_ROW(1), TWO_ROWS(2)
}

internal data class StudioNotificationTile(
    val metric: StudioTileMetric,
    val span: Int = 1,
    val colorArgb: Int? = null
)

internal data class StudioNotificationConfig(
    val layout: StudioNotificationLayout = StudioNotificationLayout.STANDARD,
    val rows: List<List<StudioNotificationTile>> = listOf(
        listOf(StudioNotificationTile(StudioTileMetric.BATTERY), StudioNotificationTile(StudioTileMetric.MEMORY),
            StudioNotificationTile(StudioTileMetric.NETWORK, 2)),
        listOf(StudioNotificationTile(StudioTileMetric.STORAGE), StudioNotificationTile(StudioTileMetric.CPU),
            StudioNotificationTile(StudioTileMetric.CLOCK, 2))
    ),
    val liveUpdate: Boolean = false
) {
    val visibleRows get() = rows.take(layout.rowCount)

    fun toJson(): JSONObject = JSONObject()
        .put("layout", layout.name)
        .put("liveUpdate", liveUpdate)
        .put("rows", JSONArray(rows.map { row ->
            JSONArray(row.map { tile ->
                JSONObject().put("metric", tile.metric.name).put("span", tile.span).apply {
                    tile.colorArgb?.let { put("colorArgb", it) }
                }
            })
        }))

    companion object {
        fun fromJson(json: JSONObject?): StudioNotificationConfig {
            val defaults = StudioNotificationConfig()
            if (json == null) return defaults
            val layout = StudioNotificationLayout.entries.firstOrNull { it.name == json.optString("layout") }
                ?: defaults.layout
            val storedRows = json.optJSONArray("rows")
            val rows = defaults.rows.mapIndexed { index, defaultRow ->
                val row = storedRows?.optJSONArray(index) ?: return@mapIndexed defaultRow
                buildList {
                    var remaining = STUDIO_TILE_COLUMNS
                    for (tileIndex in 0 until row.length()) {
                        if (remaining == 0) break
                        val tile = row.optJSONObject(tileIndex) ?: continue
                        val metric = StudioTileMetric.entries.firstOrNull { it.name == tile.optString("metric") } ?: continue
                        val span = tile.optInt("span", 1).coerceIn(1, remaining)
                        val colorArgb = tile.opt("colorArgb")?.toString()?.toIntOrNull()
                        add(StudioNotificationTile(metric, span, colorArgb))
                        remaining -= span
                    }
                }
            }
            return StudioNotificationConfig(layout, rows, json.optBoolean("liveUpdate"))
        }
    }
}
