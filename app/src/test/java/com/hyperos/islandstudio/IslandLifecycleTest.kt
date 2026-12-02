package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IslandLifecycleTest {
    private fun event(key: String = "source", progress: Int = 74, ongoing: Boolean = true) =
        TriggerEventContext(TriggerSourceType.NOTIFICATION, appName = "Nagram", progress = progress,
            progressMax = 100, isOngoing = ongoing, notificationKey = key)

    @Test fun leftProgressIsNotDuplicatedButOtherCaptionsArePreserved() {
        fun text(caption: String): JSONObject {
            val visual = IslandVisualConfig(bigLeftFrontTitleTemplate = "{app_name}",
                bigLeftContentTemplate = caption, bigRightZoneType = BigIslandRightZoneType.CIRCULAR_PROGRESS)
            return JSONObject(HyperIslandPayloadBuilder.buildParamV2Json(visual, event(), emptyList()))
                .getJSONObject("param_v2").getJSONObject("param_island").getJSONObject("bigIslandArea")
                .getJSONObject("imageTextInfoLeft").getJSONObject("textInfo")
        }
        assertEquals("Nagram", text("{progress_pct}").getString("title"))
        assertFalse(text("{progress_pct}").has("content"))
        assertEquals("Скачивание", text("Скачивание").getString("content"))
    }

    @Test fun notificationShadeVisibilityIsIndependentFromIslandPayload() {
        val json = JSONObject(HyperIslandPayloadBuilder.buildParamV2Json(
            IslandVisualConfig(showInNotificationShade = false), event(), emptyList())).getJSONObject("param_v2")
        assertFalse(json.getBoolean("isShowNotification"))
        assertTrue(json.has("param_island"))
    }

    @Test fun progressCompletionIsNotConfusedWithIndeterminateOrOrdinaryEvents() {
        assertTrue(event(progress = 100).isCompletedAction())
        assertFalse(event(progress = 74).isCompletedAction())
        assertFalse(event(progress = 100).copy(isIndeterminate = true).isCompletedAction())
        assertFalse(event(progress = -1, ongoing = false).isCompletedAction())
        assertTrue(timerEvent(60, 0).isCompletedAction())
        assertFalse(timerEvent(60, 1).isCompletedAction())
    }

    @Test fun finishedUpdateIsDetectedEvenWhenItNoLongerMatchesOngoingFilter() {
        IslandLifecycle.remember(701, event("download-701"))
        assertTrue(IslandLifecycle.endedByUpdate(701, event("download-701", progress = 100, ongoing = false)))
        assertTrue(IslandLifecycle.endedByUpdate(701, event("download-701", progress = -1, ongoing = false)))
        assertFalse(IslandLifecycle.endedByUpdate(701, event("other", progress = 100)))
    }

    @Test fun removalOfOldSourceDoesNotDismissReplacement() {
        IslandLifecycle.remember(702, event("old-702"))
        IslandLifecycle.remember(702, event("new-702"))
        assertFalse(702 in IslandLifecycle.removedIds("old-702"))
        assertTrue(702 in IslandLifecycle.removedIds("new-702"))
    }

    @Test fun intentionallyHiddenOriginalDoesNotDismissItsIsland() {
        IslandLifecycle.remember(703, event("hidden-703"))
        IslandLifecycle.hideOriginal("hidden-703")
        assertTrue(IslandLifecycle.removedIds("hidden-703").isEmpty())
    }
}
