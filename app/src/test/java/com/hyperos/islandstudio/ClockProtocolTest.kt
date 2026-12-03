package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ClockProtocolTest {
    @Test fun swipeDismissMustNotLeaveUpdatableNotificationBehind() {
        val event = timerEvent(60, 30)
        assertFalse(payload(IslandVisualConfig(updatable = true, dismissOnSwipe = true), event).getBoolean("updatable"))
        assertTrue(payload(IslandVisualConfig(updatable = true, dismissOnSwipe = false), event).getBoolean("updatable"))
    }
    private fun payload(visual: IslandVisualConfig, event: TriggerEventContext, keys: List<String> = emptyList()) =
        JSONObject(HyperIslandPayloadBuilder.buildParamV2Json(visual, event, keys)).getJSONObject("param_v2")

    @Test fun countdownUsesMillisecondsAndPausedClockTypeFromDeskClock() {
        val event = timerEvent(300, 125)
        val running = event.nativeTimerInfo(1000L)!!
        assertEquals(126_900L, running.getLong("timerWhen"))
        assertEquals(1000L, running.getLong("timerSystemCurrent"))
        assertEquals(300_000L, running.getLong("timerTotal"))
        assertEquals(-1, running.getInt("timerType"))
        assertEquals(-2, event.copy(timerPaused = true).nativeTimerInfo(1000L)!!.getInt("timerType"))
        // An OTP that looks numeric must never become an autonomous countdown.
        assertNull(TriggerEventContext(TriggerSourceType.NOTIFICATION,
            regexGroups = listOf("123456", "123456")).nativeTimerInfo())
    }

    @Test fun nativeTimerSelectsRollingDigitsAndAnimatedCardInsteadOfStaticDigit() {
        val json = payload(recommendedVisual(TriggerSourceType.CUSTOM_TIMER), timerEvent(300, 125))
        val island = json.getJSONObject("param_island")
        val big = island.getJSONObject("bigIslandArea")
        val digits = big.getJSONObject("sameWidthDigitInfo")
        assertFalse(digits.has("digit"))
        assertTrue(digits.has("timerInfo"))
        assertEquals("hourglass", big.getJSONObject("imageTextInfoLeft").getJSONObject("picInfo").getString("pic"))
        assertEquals("hourglass_big", json.getJSONObject("animTextInfo").getJSONObject("animIconInfo").getString("src"))
        // Static {timer} must not duplicate the native countdown.
        assertEquals("Таймер", json.getJSONObject("animTextInfo").getString("content"))
        assertFalse(big.has("imageTextInfoRight"))
        // A second bottom progress module created the unwanted extra card height.
        assertFalse(json.has("progressInfo"))
        assertEquals(-1, json.getInt("timerType"))
        assertTrue(json.getLong("timerWhen") > 0L)
    }

    @Test fun dynamicIconCanBeEnabledForOrdinaryNotificationsWithoutAddingTimer() {
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "Заказ", text = "В пути")
        val json = payload(IslandVisualConfig(animatedHourglass = true), event)
        assertFalse(json.has("iconTextInfo")) // type=2 here selects FlashLightView, regardless of src!
        assertFalse(json.getJSONObject("animTextInfo").has("timerInfo"))
        assertEquals("Заказ", json.getJSONObject("animTextInfo").getString("title"))
        val icon = json.getJSONObject("animTextInfo").getJSONObject("animIconInfo")
        assertEquals("hourglass_big", icon.getString("src"))
        assertTrue(icon.getBoolean("autoplay"))
        assertTrue(json.getJSONObject("animTextInfo").has("colorContentDark"))
    }

    @Test fun progressAndCodeTextUseOptionalAccentAndTurnAnimation() {
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION, progress = 72, progressMax = 100)
        val visual = IslandVisualConfig(bigRightZoneType = BigIslandRightZoneType.CIRCULAR_PROGRESS,
            accentValueText = true, animateIslandText = true)
        fun text(config: IslandVisualConfig) = payload(config, event).getJSONObject("param_island")
            .getJSONObject("bigIslandArea").getJSONObject("progressTextInfo").getJSONObject("textInfo")
        assertTrue(text(visual).getBoolean("showHighlightColor"))
        assertTrue(text(visual).getBoolean("turnAnim"))
        assertFalse(text(visual.copy(accentValueText = false)).getBoolean("showHighlightColor"))
    }

    @Test fun pausedTimerFreezesAnimationAndButtonRing() {
        val json = payload(recommendedVisual(TriggerSourceType.CUSTOM_TIMER),
            timerEvent(300, 125).copy(timerPaused = true), listOf("miui.focus.action_1", "miui.focus.action_2"))
        val anim = json.getJSONObject("animTextInfo")
        assertEquals(-2, anim.getJSONObject("timerInfo").getInt("timerType"))
        assertFalse(anim.getJSONObject("animIconInfo").getBoolean("autoplay"))
        val buttons = json.getJSONArray("actions")
        assertEquals(2, buttons.length())
        assertEquals(1, buttons.getJSONObject(0).getInt("type"))
        assertFalse(buttons.getJSONObject(0).getJSONObject("progressInfo").getBoolean("isAutoProgress"))
        assertEquals(0, buttons.getJSONObject(1).getInt("type"))
        assertTrue(buttons.getJSONObject(0).has("actionBgColorDark"))
    }

    @Test fun studioCountdownTickUsesCurrentDigitsWithoutRefloating() {
        val visual = recommendedVisual(TriggerSourceType.CUSTOM_TIMER).copy(enableFloat = true)
        val event = timerEvent(300, 124).copy(timerUpdatedByStudio = true, suppressIslandAlert = true)
        val json = payload(visual, event, listOf("miui.focus.action_1", "miui.focus.action_2"))
        val digits = json.getJSONObject("param_island").getJSONObject("bigIslandArea").getJSONObject("sameWidthDigitInfo")
        assertEquals("02:04", digits.getString("digit"))
        assertFalse(digits.has("timerInfo"))
        assertFalse(json.getBoolean("enableFloat"))
        assertFalse(json.getJSONArray("actions").getJSONObject(0).getJSONObject("progressInfo").getBoolean("isAutoProgress"))
    }
}
