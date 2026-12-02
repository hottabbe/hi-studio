package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IslandSettingsTest {
    @Test
    fun privacyMaskReplacesRawLayoutAndNativeDigits() {
        val rule = IslandAutomationRule(visual = IslandVisualConfig(
            hideOnLockscreen = true,
            useRawJsonOverride = true,
            rawParamV2JsonTemplate = """{"param_v2":{"title":"123456"}}""",
            bigRightZoneType = BigIslandRightZoneType.FIXED_DIGITS,
            expandedTitleTemplate = "Пароль 123456",
            actionMode = CustomActionType.COPY_REGEX_GROUP_1
        ))
        val masked = rule.maskedForLockscreen().visual
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION, suppressIslandAlert = true)
        val json = HyperIslandPayloadBuilder.buildParamV2Json(masked, event, emptyList())
        val param = JSONObject(json).getJSONObject("param_v2")
        val big = param.getJSONObject("param_island").getJSONObject("bigIslandArea")
        assertEquals(LOCKSCREEN_MASK,
            big.getJSONObject("imageTextInfoRight").getJSONObject("textInfo").getString("title"))
        assertEquals(LOCKSCREEN_MASK, param.getJSONObject("baseInfo").getString("content"))
        assertFalse(json.contains("123456"))
        assertFalse(param.has("actions"))
        assertFalse(param.getBoolean("enableFloat"))
    }

    @Test
    fun jsonBackupRoundTripsRulesAndAppSettings() {
        val backup = IslandRuleRepository.Backup(listOf(IslandAutomationRule(
            matchPriority = 9, stopAfterMatch = true, quietIntervalSeconds = 15,
            visual = IslandVisualConfig(hideOnLockscreen = true, bigRightTitleTemplate = "Код {regex_1}",
                nativeOptions = IslandNativeOptions(header = FocusCardHeader.CHAT, badgeTemplate = "Вход"))
        )), IslandSettings(enabled = false, fileLogging = true, language = AppLanguage.ENGLISH))
        assertEquals(backup, IslandRuleRepository.parseBackup(IslandRuleRepository.encodeBackup(backup)))
        assertThrows(IllegalArgumentException::class.java) {
            IslandRuleRepository.parseBackup(IslandRuleRepository.encodeBackup(backup.copy(rules = backup.rules + backup.rules)))
        }
    }

    @Test
    fun quietUpdateDisablesFloatAndQueuePromotion() {
        val visual = IslandVisualConfig(enableFloat = true, islandFirstFloat = true, updateIslandOrder = true)
        val ctx = TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "Заголовок")
        fun payload(event: TriggerEventContext) = JSONObject(
            HyperIslandPayloadBuilder.buildParamV2Json(visual, event, emptyList())).getJSONObject("param_v2")
        assertTrue(payload(ctx).getBoolean("enableFloat"))
        val silent = payload(ctx.copy(suppressIslandAlert = true))
        assertFalse(silent.getBoolean("islandFirstFloat"))
        assertFalse(silent.getBoolean("enableFloat"))
        assertFalse(silent.getJSONObject("param_island").getBoolean("islandOrder"))
    }
}
