package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandPayloadTest {
    @Test
    fun otpActionsRemainButtonsInsteadOfBeingMovedIntoHint() {
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION,
            regexGroups = listOf("482910", "482910"))
        for (mode in listOf(CustomActionType.COPY_REGEX_GROUP_1, CustomActionType.OPEN_SOURCE_APP)) {
            val visual = IslandVisualConfig(actionMode = mode, smallIslandTextTemplate = "{regex_1}")
            assertTrue(visual.usesCodeActionPair(event))
            // No launchable app: copy still remains a real button, not hintInfo.actionInfo.
            for (keys in listOf(listOf("miui.focus.action_1"), listOf("miui.focus.action_1", "miui.focus.action_2"))) {
                val json = JSONObject(HyperIslandPayloadBuilder.buildParamV2Json(visual, event, keys))
                    .getJSONObject("param_v2")
                assertEquals(keys.size, json.getJSONArray("actions").length())
                assertFalse(json.has("hintInfo"))
                keys.forEachIndexed { index, key ->
                    assertEquals(key, json.getJSONArray("actions").getJSONObject(index).getString("action"))
                }
            }
        }
        assertFalse(IslandVisualConfig(actionMode = CustomActionType.COPY_REGEX_GROUP_1)
            .usesCodeActionPair(event.copy(regexGroups = emptyList())))
        assertFalse(IslandVisualConfig(actionMode = CustomActionType.DISMISS_ISLAND).usesCodeActionPair(event))
    }

    private fun payload(visual: IslandVisualConfig, event: TriggerEventContext) =
        JSONObject(HyperIslandPayloadBuilder.buildParamV2Json(visual, event, emptyList()))
            .getJSONObject("param_v2")

    @Test
    fun aodCanUseAppIconOrHideItsTextWithoutChangingTicker() {
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "Заголовок")
        val visual = IslandVisualConfig(aodTitleTemplate = "AOD: {title}")
        val legacy = payload(visual, event)
        val appIcon = payload(visual.copy(aodMode = IslandAodMode.APP_ICON), event)
        val hidden = payload(visual.copy(aodMode = IslandAodMode.OFF), event)

        assertEquals("miui.focus.pic_aod", legacy.getString("aodPic"))
        assertEquals("AOD: Заголовок", appIcon.getString("aodTitle"))
        assertFalse(appIcon.has("aodPic"))
        assertFalse(hidden.has("aodTitle"))
        assertFalse(hidden.has("aodPic"))
        assertEquals(legacy.getString("ticker"), hidden.getString("ticker"))
    }

    @Test
    fun legacyOtpShowsCodeWithoutClockRegardlessOfButtonAction() {
        for (action in listOf(CustomActionType.COPY_REGEX_GROUP_1, CustomActionType.OPEN_SOURCE_APP)) {
            val visual = IslandVisualConfig(
                smallIslandTextTemplate = "{regex_1}",
                bigRightTitleTemplate = "OTP",
                bigRightContentTemplate = "",
                bigRightZoneType = BigIslandRightZoneType.ICON_ONLY,
                expandedTitleTemplate = "Код: {regex_1}",
                actionMode = action
            )
            val json = payload(visual, TriggerEventContext(
                sourceType = TriggerSourceType.NOTIFICATION,
                regexGroups = listOf("482910", "482910")
            ))
            val island = json.getJSONObject("param_island")
            val right = island.getJSONObject("bigIslandArea")
                .getJSONObject("imageTextInfoRight").getJSONObject("textInfo")
            assertEquals("482910", right.getString("title"))
            assertFalse(right.has("content"))
            assertEquals("Код: 482910", json.getJSONObject("baseInfo").getString("title"))
        }
    }

    @Test
    fun leftIslandTitleHasFallbackEvenWhenTemplatesAreEmpty() {
        val visual = IslandVisualConfig(
            bigLeftFrontTitleTemplate = "",
            bigLeftTitleTemplate = "",
            bigLeftContentTemplate = ""
        )
        val json = payload(visual, TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            appName = "Приложение",
            title = "Заголовок",
            text = "Текст"
        ))
        val left = json.getJSONObject("param_island").getJSONObject("bigIslandArea")
            .getJSONObject("imageTextInfoLeft").getJSONObject("textInfo")
        assertEquals("Заголовок", left.getString("title"))
    }

    @Test
    fun otpKeepsDescriptionNextToValueInRightZone() {
        val visual = IslandVisualConfig(
            smallIslandLabelTemplate = "Telegram",
            smallIslandTextTemplate = "{regex_1}",
            bigRightZoneType = BigIslandRightZoneType.TEXT_PAIR
        )
        val json = payload(visual, TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            appName = "Telegram",
            regexGroups = listOf("482910", "482910")
        ))
        // 6-значный код не влезает в fixedWidthDigitInfo (максимум 3 цифры).
        // Название приложения уже есть слева и не дублируется справа.
        val text = json.getJSONObject("param_island").getJSONObject("bigIslandArea")
            .getJSONObject("imageTextInfoRight").getJSONObject("textInfo")
        assertFalse(text.has("frontTitle"))
        assertEquals("482910", text.getString("title"))
    }

    @Test
    fun editedBlocksReachThePayloadAndRemovingThemDoesNotRestoreHiddenText() {
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION,
            appName = "Почта", title = "Вход", text = "Новое письмо",
            regexGroups = listOf("482910", "482910"))
        val ordinaryEvent = event.copy(regexGroups = emptyList())
        val ordinary = IslandVisualConfig(bigRightTitleTemplate = "{title}", smallIslandTextTemplate = "{title}")
        val ordinaryBlocks = parseTemplateBlocks(ordinary.bigRightTitleTemplate)
        fun ordinaryRight(config: IslandVisualConfig) = payload(config, ordinaryEvent)
            .getJSONObject("param_island").getJSONObject("bigIslandArea").getJSONObject("imageTextInfoRight")
            .getJSONObject("textInfo").getString("title")
        val appendedText = (ordinaryBlocks + TemplateBlock(" / ", false) + TemplateBlock("{text}", true)).asTemplate()
        assertEquals("Вход / Новое письмо", ordinaryRight(ordinary.copy(bigRightTitleTemplate = appendedText)))
        assertEquals("Вход", ordinaryRight(ordinary.copy(bigRightTitleTemplate = ordinaryBlocks.asTemplate())))

        for (action in listOf(CustomActionType.NONE, CustomActionType.COPY_REGEX_GROUP_1)) {
            val original = IslandVisualConfig(
                actionMode = action,
                bigLeftFrontTitleTemplate = "{title}",
                bigLeftContentTemplate = "",
                smallIslandTextTemplate = "{regex_1}",
                bigRightTitleTemplate = "{regex_1}",
                expandedContentTemplate = "{text}"
            )
            val blocks = parseTemplateBlocks(original.bigRightTitleTemplate).toMutableList()
            blocks.add(0, TemplateBlock("Значение: ", false))
            blocks.add(1, TemplateBlock("{title}", true))
            blocks.add(2, TemplateBlock(" / ", false))
            fun assertRight(expected: String, config: IslandVisualConfig) {
                val right = payload(config, event).getJSONObject("param_island").getJSONObject("bigIslandArea")
                    .getJSONObject("imageTextInfoRight").getJSONObject("textInfo")
                assertEquals(expected, right.getString("title"))
                assertEquals(expected, config.presentation(event).rightValue)
            }
            val appended = blocks.asTemplate()
            val edited = original.copy(bigRightTitleTemplate = appended, smallIslandTextTemplate = appended,
                bigRightContentTemplate = "{app_name}: {title}", smallIslandLabelTemplate = "Событие")
            assertRight("Значение: Вход / 482910", edited)
            val editedRight = payload(edited, event).getJSONObject("param_island").getJSONObject("bigIslandArea")
                .getJSONObject("imageTextInfoRight").getJSONObject("textInfo")
            assertEquals("Событие", editedRight.getString("frontTitle"))
            assertEquals("Почта: Вход", editedRight.getString("content"))
            blocks.subList(2, blocks.size).clear()
            val shortened = blocks.asTemplate()
            assertRight("Значение: Вход", edited.copy(bigRightTitleTemplate = shortened, smallIslandTextTemplate = shortened))
            assertRight("Новое письмо", edited.copy(bigRightTitleTemplate = "", smallIslandTextTemplate = ""))
        }
    }

    @Test
    fun fixedDigitsUseNativeModuleAndFallBackForUnsupportedValues() {
        val visual = IslandVisualConfig(
            bigRightZoneType = BigIslandRightZoneType.FIXED_DIGITS,
            bigRightTitleTemplate = "{title}",
            bigRightContentTemplate = "км"
        )
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "12.5")
        val area = payload(visual, event).getJSONObject("param_island").getJSONObject("bigIslandArea")
        assertEquals("12.5", area.getJSONObject("fixedWidthDigitInfo").getString("digit"))
        assertEquals("км", area.getJSONObject("fixedWidthDigitInfo").getString("content"))
        assertFalse(area.has("imageTextInfoRight"))

        val fallback = payload(visual, event.copy(title = "123456789"))
            .getJSONObject("param_island").getJSONObject("bigIslandArea")
        assertFalse(fallback.has("fixedWidthDigitInfo"))
        assertEquals("123456789", fallback.getJSONObject("imageTextInfoRight")
            .getJSONObject("textInfo").getString("title"))
    }


    @Test
    fun textPairKeepsTheIconOnlyInTheLeftZone() {
        val visual = IslandVisualConfig(
            bigRightZoneType = BigIslandRightZoneType.TEXT_PAIR,
            bigLeftIconSource = IslandIconSource.NOTIFICATION_LARGE,
            bigRightIconSource = IslandIconSource.NOTIFICATION_SMALL
        )
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "Заказ", text = "В пути")
        val big = payload(visual, event).getJSONObject("param_island").getJSONObject("bigIslandArea")
        assertTrue(big.getJSONObject("imageTextInfoLeft").has("picInfo"))
        val right = big.getJSONObject("imageTextInfoRight")
        assertFalse(right.has("picInfo"))
        assertEquals("В пути", right.getJSONObject("textInfo").getString("title"))
    }

    @Test
    fun iconOnlyZoneStillRendersTheRightIcon() {
        val visual = IslandVisualConfig(bigRightZoneType = BigIslandRightZoneType.ICON_ONLY)
        val big = payload(visual, TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "Событие"))
            .getJSONObject("param_island").getJSONObject("bigIslandArea")
        assertTrue(big.has("picInfo"))
    }

    @Test
    fun hiddenIconDoesNotReturnAsProgressFallback() {
        val visual = IslandVisualConfig(
            bigRightZoneType = BigIslandRightZoneType.CIRCULAR_PROGRESS,
            bigRightIconSource = IslandIconSource.NOTIFICATION_SMALL
        )
        val event = TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "Событие")
        val big = payload(visual, event).getJSONObject("param_island").getJSONObject("bigIslandArea")
        assertFalse(big.has("picInfo"))
        assertFalse(big.has("imageTextInfoRight"))
    }

    @Test
    fun iconChoiceCanHidePicturesOrUseHourglass() {
        val hidden = payload(IslandVisualConfig(
            smallIslandIconSource = IslandIconSource.NONE,
            bigLeftIconSource = IslandIconSource.NONE,
            bigRightIconSource = IslandIconSource.NONE
        ), TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "Событие"))
        val island = hidden.getJSONObject("param_island")
        assertFalse(island.getJSONObject("smallIslandArea").has("picInfo"))
        assertFalse(island.getJSONObject("bigIslandArea")
            .getJSONObject("imageTextInfoLeft").has("picInfo"))

        val hourglass = payload(IslandVisualConfig(
            smallIslandIconSource = IslandIconSource.HOURGLASS,
            bigLeftIconSource = IslandIconSource.HOURGLASS,
            bigRightIconSource = IslandIconSource.HOURGLASS
        ), TriggerEventContext(TriggerSourceType.NOTIFICATION, title = "Событие"))
        val leftPic = hourglass.getJSONObject("param_island").getJSONObject("bigIslandArea")
            .getJSONObject("imageTextInfoLeft").getJSONObject("picInfo")
        assertEquals(2, leftPic.getInt("type"))
        assertEquals("hourglass", leftPic.getString("pic"))
    }
}
