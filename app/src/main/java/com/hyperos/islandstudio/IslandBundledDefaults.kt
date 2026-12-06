package com.hyperos.islandstudio

import android.content.Context

/**
 * First-run defaults come from the merged config in docs/. Gradle copies that
 * single source into generated assets, so the JSON is not tracked twice.
 */
internal object IslandBundledDefaults {
    internal const val ASSET_NAME = "hi-studio-merged-config.json"

    fun load(context: Context): IslandRuleRepository.Backup? = runCatching {
        val raw = context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        parse(raw)
    }.getOrNull()

    internal fun parse(raw: String): IslandRuleRepository.Backup = IslandRuleRepository.parseBackup(raw)
}
