package com.hyperos.islandstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackagePickerSelectionTest {
    private val installed = setOf("app.one", "app.two", "app.system")

    @Test
    fun masterTracksWholeAppsAndIndividualChannels() {
        val all = PackagePickerSelection()
        assertEquals(PackagePickerMark.Checked, all.masterMark(installed))
        assertTrue(installed.all(all::includes))

        val exceptOne = all.toggleApp("app.two", installed)
        assertEquals(PackagePickerMark.Indeterminate, exceptOne.masterMark(installed))
        assertFalse(exceptOne.includes("app.two"))
        assertTrue(exceptOne.includes("app.system"))
        assertEquals(all, exceptOne.toggleMaster(installed))
        assertEquals(all, exceptOne.toggleApp("app.two", installed))

        val partial = all.withChannels(PackageChannelSelection("app.two", listOf("chat"), false))
        assertEquals(PackagePickerMark.Indeterminate, partial.masterMark(installed))
        assertEquals(all, partial.toggleMaster(installed))
    }

    @Test
    fun manualSelectionReachesCheckedAndReturnsToUnchecked() {
        val none = PackagePickerSelection().toggleMaster(installed)
        assertEquals(PackagePickerMark.Unchecked, none.masterMark(installed))
        assertTrue(installed.none(none::includes))
        val one = none.toggleApp("app.one", installed)
        assertEquals(PackagePickerMark.Indeterminate, one.masterMark(installed))
        assertEquals(none, one.toggleApp("app.one", installed))
        val allExplicit = installed.fold(none) { state, pkg -> state.toggleApp(pkg, installed) }
        assertEquals(PackagePickerMark.Checked, allExplicit.masterMark(installed))
        assertEquals(none, allExplicit.toggleMaster(installed))
        assertFalse(allExplicit.includes("app.future"))
    }

    @Test
    fun wildcardWithExclusionsAndExactChannelsSurvivesBackupAndMatchesEvents() {
        val selection = PackagePickerSelection().toggleApp("app.two", installed)
            .withChannels(PackageChannelSelection("app.one", listOf("chat"), false))
        val trigger = roundTrip(selection.applyTo(TriggerConditionConfig()))
        assertEquals(selection, PackagePickerSelection.from(trigger))
        assertNull(TriggerEngine.evaluateRule(trigger, event("APP.TWO")))
        assertNull(TriggerEngine.evaluateRule(trigger, event("app.one", "other")))
        assertNotNull(TriggerEngine.evaluateRule(trigger, event("APP.ONE", "chat")))
        assertNotNull(TriggerEngine.evaluateRule(trigger, event("app.future")))
    }

    @Test
    fun explicitNoneSurvivesBackupWithoutBecomingLegacyWildcard() {
        val selection = PackagePickerSelection(allApps = false)
        val trigger = roundTrip(selection.applyTo(TriggerConditionConfig()))
        assertEquals(selection, PackagePickerSelection.from(trigger))
        assertNull(TriggerEngine.evaluateRule(trigger, event("app.one")))

        val legacy = TriggerConditionConfig(packageFilter = "", excludedPackages = "App.Two")
        val migrated = PackagePickerSelection.from(legacy)
        assertTrue(migrated.allApps)
        assertFalse(migrated.includes("app.two"))
        assertNotNull(TriggerEngine.evaluateRule(legacy, event("app.one")))
    }

    private fun roundTrip(trigger: TriggerConditionConfig): TriggerConditionConfig {
        val backup = IslandRuleRepository.Backup(
            listOf(IslandAutomationRule(name = "Picker", trigger = trigger)),
            IslandSettings()
        )
        return IslandRuleRepository.parseBackup(IslandRuleRepository.encodeBackup(backup))
            .rules.single().trigger
    }

    private fun event(pkg: String, channelId: String = "default") =
        TriggerEventContext(sourceType = TriggerSourceType.NOTIFICATION, packageName = pkg, channelId = channelId)
}
