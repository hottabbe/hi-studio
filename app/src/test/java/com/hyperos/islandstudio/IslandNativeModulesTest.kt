package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IslandNativeModulesTest {
    private val event = TriggerEventContext(TriggerSourceType.NOTIFICATION, packageName = "example.app",
        title = "Заказ", text = "В пути", progress = 50, progressMax = 100)

    private fun payload(options: IslandNativeOptions, event: TriggerEventContext = this.event) =
        JSONObject(HyperIslandPayloadBuilder.buildParamV2Json(
            IslandVisualConfig(nativeOptions = options), event, listOf("miui.focus.action_1")
        )).getJSONObject("param_v2")

    @Test fun chatReplacesHigherPriorityBaseAndCarriesBadge() {
        val json = payload(IslandNativeOptions(header = FocusCardHeader.CHAT, badgeTemplate = "LIVE"))
        assertFalse(json.has("baseInfo"))
        val chat = json.getJSONObject("chatInfo")
        assertEquals("example.app", chat.getString("appIconPkg"))
        assertEquals(FOCUS_PROFILE, chat.getString("picProfile"))
        assertEquals("LIVE", chat.getString("specialTitle"))
    }

    @Test fun onlySelectedAccessoryIsEmittedAndStagesNeedProgress() {
        val stages = IslandNativeOptions(accessory = FocusCardAccessory.STAGES, stageCount = 5)
        assertEquals(5, payload(stages).getJSONObject("multiProgressInfo").getInt("points"))
        assertFalse(payload(stages, event.copy(progress = -1)).has("multiProgressInfo"))
        val comparison = payload(stages.copy(accessory = FocusCardAccessory.COMPARISON,
            primaryTemplate = "{title}", secondaryTemplate = "{text}"))
        assertFalse(comparison.has("multiProgressInfo"))
        assertEquals("В пути", comparison.getJSONObject("competitionIconTextInfo").getString("subField"))
        val callout = payload(stages.copy(accessory = FocusCardAccessory.CALLOUT, primaryTemplate = "{text}"))
        assertEquals("miui.focus.action_1", callout.getJSONObject("highlightInfoV3")
            .getJSONObject("actionInfo").getString("action"))
    }

    @Test fun settingsRoundTripAndProtectedCardDropsPrivateTemplates() {
        val options = IslandNativeOptions(animation = FocusAnimation.VOICE, badgeTemplate = "{text}",
            artworkBackground = true, buttonStyle = FocusButtonStyle.TEXT, collapseOnAction = true,
            quietWhileExpanded = true, liveSourceIcon = true, liveCardStyle = LiveCardStyle.LINES)
        assertEquals(options, IslandNativeOptions.fromJson(options.toJson()))
        assertEquals(IslandNativeOptions(), IslandNativeOptions.fromJson(null))
        val shown = IslandAutomationRule(visual = IslandVisualConfig(nativeOptions = options))
        assertEquals(IslandNativeOptions(), shown.maskedForLockscreen().visual.nativeOptions)
        val json = payload(options)
        assertEquals("voiceWaveBig", json.getJSONObject("animTextInfo").getJSONObject("animIconInfo").getString("src"))
        val action = json.getJSONArray("actions").getJSONObject(0)
        assertEquals(2, action.getInt("type"))
        assertTrue(action.getBoolean("clickWithCollapse"))
    }
}
