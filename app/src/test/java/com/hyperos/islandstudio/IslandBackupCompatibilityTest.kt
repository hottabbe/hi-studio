package com.hyperos.islandstudio

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Регрессия для импорта/экспорта правил: старое одиночное выражение должно
 * превращаться в legacy-regex, а частичные и полные выборы каналов — переживать
 * roundtrip без потери идентификаторов и флагов.
 */
class IslandBackupCompatibilityTest {

    private fun backupJson(trigger: JSONObject): String = JSONObject()
        .put("format", "HyperIslandStudio")
        .put("version", 1)
        .put("settings", JSONObject()
            .put("enabled", true)
            .put("fileLogging", false)
            .put("language", AppLanguage.SYSTEM.persisted))
        .put("rules", JSONArray().put(JSONObject()
            .put("id", "legacy-rule")
            .put("name", "Legacy")
            .put("trigger", trigger)
            .put("visual", JSONObject())))
        .toString()

    private fun parsedRule(trigger: JSONObject): IslandAutomationRule =
        IslandRuleRepository.parseBackup(backupJson(trigger)).rules.single()

    @Test
    fun notificationTilesRoundtripIncludingUnusedSecondRowAndEmptyFirstRow() {
        val config = StudioNotificationConfig(
            layout = StudioNotificationLayout.ONE_ROW,
            rows = listOf(emptyList(), listOf(StudioNotificationTile(StudioTileMetric.CLOCK, 4, 0xFFFFC107.toInt()))),
            liveUpdate = true
        )
        val backup = IslandRuleRepository.Backup(emptyList(), IslandSettings(ongoingNotification = config))
        val restored = IslandRuleRepository.parseBackup(IslandRuleRepository.encodeBackup(backup))

        assertEquals(config, restored.settings.ongoingNotification)
        assertEquals(listOf(emptyList<StudioNotificationTile>()), restored.settings.ongoingNotification.visibleRows)
    }

    @Test
    fun legacyBackupsKeepStandardNotificationAndImportedRowsCannotExceedFourColumns() {
        val backup = JSONObject(backupJson(JSONObject()))
        assertEquals(StudioNotificationConfig(), IslandRuleRepository.parseBackup(backup.toString()).settings.ongoingNotification)

        backup.getJSONObject("settings").put("ongoingNotification", JSONObject("""
            {"layout":"TWO_ROWS","rows":[
                [{"metric":"MEMORY","span":3},{"metric":"FUTURE","span":1},{"metric":"CLOCK","span":9},{"metric":"CPU","span":1}],
                [{"metric":"BATTERY","span":0}]
            ]}
        """.trimIndent()))
        val config = IslandRuleRepository.parseBackup(backup.toString()).settings.ongoingNotification

        assertEquals(listOf(
            listOf(StudioNotificationTile(StudioTileMetric.MEMORY, 3), StudioNotificationTile(StudioTileMetric.CLOCK)),
            listOf(StudioNotificationTile(StudioTileMetric.BATTERY))
        ), config.visibleRows)
    }

    @Test
    fun legacyRegexPatternParsesIntoLegacyFilter() {
        val rule = parsedRule(JSONObject()
            .put("sourceType", "NOTIFICATION")
            .put("regexPattern", "\\b(\\d{6})\\b"))

        val legacy = rule.trigger.effectiveRegexFilters.single()
        assertEquals("legacy-regex", legacy.id)
        assertEquals("\\b(\\d{6})\\b", legacy.pattern)
        assertTrue(legacy.keywordContains.isEmpty())

        val result = evaluateRegexPipeline(rule.trigger, "Код подтверждения: 482910")
        assertTrue(result.matched)
        assertEquals("legacy-regex", result.matchedFilter?.id)
        assertEquals(listOf("482910"), result.groups.regexValues())
    }

    @Test
    fun legacyRegexSurvivesBackupRoundtrip() {
        val original = IslandAutomationRule(
            id = "legacy-rule",
            trigger = TriggerConditionConfig(
                regexPattern = "\\b([A-Z]{3})\\b",
                keywordContains = "код",
                applyGeneralKeywords = false,
                requireRegexMatch = true
            )
        )
        val backup = IslandRuleRepository.Backup(listOf(original), IslandSettings())
        val parsed = IslandRuleRepository.parseBackup(IslandRuleRepository.encodeBackup(backup)).rules.single()

        assertEquals(original.trigger.effectiveRegexFilters, parsed.trigger.effectiveRegexFilters)
        assertEquals("код", parsed.trigger.keywordContains)
        assertFalse(parsed.trigger.applyGeneralKeywords)
        assertTrue(parsed.trigger.requireRegexMatch)

        val result = evaluateRegexPipeline(parsed.trigger, "Код подтверждения: 482910")
        assertFalse(result.matched)
    }

    @Test
    fun legacyChannelSelectionsWithoutAllChannelsFlagParseSafely() {
        val rule = parsedRule(JSONObject()
            .put("sourceType", "NOTIFICATION")
            .put("packageChannelSelections", JSONArray()
                .put(JSONObject()
                    .put("packageName", "com.partial")
                    .put("channelIds", JSONArray(listOf("a", "a", "b"))))
                .put(JSONObject()
                    .put("packageName", "com.all")
                    .put("channelIds", JSONArray()))
                .put(JSONObject()
                    .put("packageName", "com.pinned")
                    .put("allChannels", true)
                    .put("channelIds", JSONArray(listOf("x"))))
                .put(JSONObject()
                    .put("packageName", "com.none")
                    .put("allChannels", false)
                    .put("channelIds", JSONArray()))
                .put(JSONObject().put("packageName", "  "))))

        assertEquals(
            listOf(
                PackageChannelSelection("com.partial", listOf("a", "b"), allChannels = false),
                PackageChannelSelection("com.all", emptyList(), allChannels = true),
                PackageChannelSelection("com.pinned", listOf("x"), allChannels = true),
                PackageChannelSelection("com.none", emptyList(), allChannels = false)
            ),
            rule.trigger.packageChannelSelections
        )
    }

    @Test
    fun partialAndAllChannelSelectionsSurviveBackupRoundtrip() {
        val selections = listOf(
            PackageChannelSelection("com.partial", listOf("news", "chat"), allChannels = false),
            PackageChannelSelection("com.all", emptyList(), allChannels = true),
            PackageChannelSelection("com.allWithKnownIds", listOf("promo"), allChannels = true)
        )
        val original = IslandAutomationRule(
            id = "channels-rule",
            trigger = TriggerConditionConfig(packageChannelSelections = selections)
        )
        val backup = IslandRuleRepository.Backup(listOf(original), IslandSettings())
        val parsed = IslandRuleRepository.parseBackup(IslandRuleRepository.encodeBackup(backup)).rules.single()

        assertEquals(selections, parsed.trigger.packageChannelSelections)
    }

    @Test
    fun legacyRegexAndChannelSelectionsRoundtripTogether() {
        val selections = listOf(
            PackageChannelSelection("com.partial", listOf("news"), allChannels = false),
            PackageChannelSelection("com.all", emptyList(), allChannels = true)
        )
        val original = IslandAutomationRule(
            id = "legacy-with-channels",
            trigger = TriggerConditionConfig(
                regexPattern = "\\b(\\d{4})\\b",
                packageChannelSelections = selections,
                requireRegexMatch = true
            )
        )
        val backup = IslandRuleRepository.Backup(listOf(original), IslandSettings())
        val parsed = IslandRuleRepository.parseBackup(IslandRuleRepository.encodeBackup(backup)).rules.single()

        assertEquals(selections, parsed.trigger.packageChannelSelections)
        assertEquals(original.trigger.effectiveRegexFilters, parsed.trigger.effectiveRegexFilters)
        assertTrue(parsed.trigger.requireRegexMatch)
    }
}
