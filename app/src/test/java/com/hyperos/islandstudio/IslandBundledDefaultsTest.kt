package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The merged config is the only first-run source. These tests guard the exact
 * checked-in file, the OTP merge and the update semantics of rule storage.
 */
class IslandBundledDefaultsTest {

    private fun sourceText(): String = listOf(
        File("docs/hi-studio-merged-config.json"),
        File("../docs/hi-studio-merged-config.json"),
        File("../../docs/hi-studio-merged-config.json")
    ).firstOrNull(File::isFile)?.readText(Charsets.UTF_8)
        ?: error("docs/hi-studio-merged-config.json not found (cwd=${File(".").absolutePath})")

    private fun bundled() = IslandBundledDefaults.parse(sourceText())

    @Test
    fun bundledConfigContainsMergedOtpRulesAndSettings() {
        val backup = bundled()

        assertEquals(6, backup.rules.size)
        val otp = backup.rules.first { it.name.startsWith("OTP-коды") }
        assertEquals(9, otp.trigger.regexFilters.size)
        assertTrue(otp.trigger.regexFilters.all { it.pattern.isNotBlank() })
        assertTrue(backup.rules.any { it.trigger.sourceType == TriggerSourceType.NETWORK_CONNECTIVITY })
        assertTrue(backup.rules.any { it.visual.useMediaSessionIsland })
        assertEquals(IslandSettings(true, true, AppLanguage.RUSSIAN), backup.settings)

        // The bundled JSON must survive the same serializer used by backups.
        assertEquals(backup, IslandRuleRepository.parseBackup(IslandRuleRepository.encodeBackup(backup)))
    }

    @Test
    fun firstRunLoadsBundledRulesButUserDataAndEmptyListArePreserved() {
        val bundled = bundled().rules

        assertEquals(bundled, IslandRuleRepository.resolveInitialRules(null, legacy = false) { bundled })
        assertEquals(bundled, IslandRuleRepository.resolveInitialRules("", legacy = false) { bundled })

        // Explicitly deleted all rules -> must stay empty after an app update.
        assertTrue(IslandRuleRepository.resolveInitialRules("[]", legacy = false) { bundled }.isEmpty())

        // Existing user rule is not replaced by the bundled defaults.
        val existing = JSONObject(sourceText()).getJSONArray("rules")
        existing.getJSONObject(0).put("name", "Моё правило")
        val resolved = IslandRuleRepository.resolveInitialRules(existing.toString(), legacy = false) { bundled }
        assertEquals("Моё правило", resolved.first().name)
        assertEquals(bundled.size, resolved.size)

        // Corrupt storage falls back to the bundled config instead of old hardcoded rules.
        assertEquals(bundled, IslandRuleRepository.resolveInitialRules("{broken", legacy = false) { bundled })
    }

    @Test
    fun existingRulesDoNotTouchBundledAsset() {
        val bundled = bundled().rules
        var loads = 0
        fun loadBundled(): List<IslandAutomationRule> {
            loads++
            return bundled
        }

        val existing = JSONObject(sourceText()).getJSONArray("rules").toString()
        IslandRuleRepository.resolveInitialRules(existing, legacy = false, ::loadBundled)
        IslandRuleRepository.resolveInitialRules("[]", legacy = false, ::loadBundled)
        assertEquals(0, loads)

        IslandRuleRepository.resolveInitialRules(null, legacy = false, ::loadBundled)
        IslandRuleRepository.resolveInitialRules("{broken", legacy = false, ::loadBundled)
        assertEquals(2, loads)
    }
}
