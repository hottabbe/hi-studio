package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Регрессионные тесты по всем типам событий острова.
 * Проверяем форму payload, который реально уходит в miui.focus.param.
 *
 * Форма выверена по протоколу из SystemUI 16.03.251211 и MIUI-плагина
 * miui.systemui.plugin 17.1.4.75:
 *  - правая зона большого острова — ровно один модуль;
 *  - в smallIslandArea есть только picInfo/combinePicInfo;
 *  - цвета карточки приходят парами (обычный + тёмный).
 */
class IslandNotificationTypesTest {

    private fun paramV2(
        visual: IslandVisualConfig,
        event: TriggerEventContext,
        actionKeys: List<String> = emptyList()
    ): JSONObject = JSONObject(HyperIslandPayloadBuilder.buildParamV2Json(visual, event, actionKeys))
        .getJSONObject("param_v2")

    private fun bigArea(json: JSONObject) = json.getJSONObject("param_island").getJSONObject("bigIslandArea")

    private fun smallArea(json: JSONObject) = json.getJSONObject("param_island").getJSONObject("smallIslandArea")

    private fun rightTitle(json: JSONObject): String =
        bigArea(json).getJSONObject("imageTextInfoRight").getJSONObject("textInfo").getString("title")

    private fun presets() = IslandRuleRepository.createDefaultPresetRules()

    private fun preset(namePart: String): IslandVisualConfig =
        presets().first { it.name.contains(namePart, ignoreCase = true) }.visual

    // --- Общие требования протокола -----------------------------------------

    @Test
    fun payloadDeclaresProtocolAndSceneRequiredByPlugin() {
        val json = paramV2(IslandVisualConfig(), TriggerEventContext(TriggerSourceType.NOTIFICATION))
        assertEquals(1, json.getInt("protocol"))
        assertEquals("template_v2", json.getString("scene"))
        assertTrue(json.has("sequence"))
        assertTrue(json.has("tickerPic"))
        assertTrue(json.has("tickerPicDark"))
    }

    @Test
    fun rightZoneContainsExactlyOneModule() {
        val event = TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION, title = "Заказ", progress = 40, progressMax = 100
        )
        val progress = paramV2(IslandVisualConfig(bigRightZoneType = BigIslandRightZoneType.CIRCULAR_PROGRESS), event)
        assertTrue(bigArea(progress).has("progressTextInfo"))
        assertFalse(bigArea(progress).has("imageTextInfoRight"))

        val timer = paramV2(IslandVisualConfig(bigRightZoneType = BigIslandRightZoneType.ANIMATED_TIMER), event)
        assertTrue(bigArea(timer).has("sameWidthDigitInfo"))
        assertFalse(bigArea(timer).has("imageTextInfoRight"))
        assertFalse(bigArea(timer).has("progressTextInfo"))

        val text = paramV2(IslandVisualConfig(bigRightZoneType = BigIslandRightZoneType.TEXT_PAIR), event)
        assertTrue(bigArea(text).has("imageTextInfoRight"))
        assertFalse(bigArea(text).has("progressTextInfo"))
        assertFalse(bigArea(text).has("sameWidthDigitInfo"))
    }

    @Test
    fun smallIslandHasOnlyIconBecauseModelHasNoText() {
        val json = paramV2(IslandVisualConfig(), TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION, regexGroups = listOf("482910", "482910")
        ))
        val small = smallArea(json)
        assertTrue(small.has("picInfo"))
        assertFalse(small.has("imageTextInfoRight"))
        assertFalse(small.has("textInfo"))
    }

    @Test
    fun leftZoneTypeIsAlwaysValidForPlugin() {
        val json = paramV2(IslandVisualConfig(), TriggerEventContext(TriggerSourceType.NOTIFICATION))
        // Прошивка бросает IslandParamsException, если type не равен 1 или 5.
        assertEquals(1, bigArea(json).getJSONObject("imageTextInfoLeft").getInt("type"))
    }

    @Test
    fun cardColorsHaveLightAndDarkVariants() {
        val json = paramV2(IslandVisualConfig(), TriggerEventContext(TriggerSourceType.NOTIFICATION))
        val base = json.getJSONObject("baseInfo")
        assertTrue(base.has("colorTitle"))
        assertTrue(base.has("colorTitleDark"))
        assertTrue(base.has("colorContent"))
        assertTrue(base.has("colorContentDark"))
        // Фон по умолчанию рисует система под тему устройства.
        assertFalse(json.has("bgInfo"))
    }

    @Test
    fun customBackgroundIsSentOnlyWhenUserSetsIt() {
        val json = paramV2(
            IslandVisualConfig(backgroundColorHex = "#123456"),
            TriggerEventContext(TriggerSourceType.NOTIFICATION)
        )
        assertEquals("#123456", json.getJSONObject("bgInfo").getString("colorBg"))
    }

    // --- Таймер -------------------------------------------------------------

    @Test
    fun timerShowsRemainingTimeInsteadOfOtpCode() {
        val json = paramV2(preset("таймер"), timerEvent(300, 125))
        val timer = bigArea(json).getJSONObject("sameWidthDigitInfo").getJSONObject("timerInfo")
        assertEquals(125_000L, timer.getLong("timerWhen") - timer.getLong("timerSystemCurrent"))
        assertEquals(-1, timer.getInt("timerType"))
        // У таймера правая зона — это sameWidthDigitInfo, imageTextInfoRight не используется.
        assertFalse(bigArea(json).has("imageTextInfoRight"))
    }

    @Test
    fun timerEventIsNeverTreatedAsOtpCode() {
        val event = timerEvent(60, 30)
        assertEquals(listOf("00:30", "00:30"), event.regexGroups)
        assertNull(preset("таймер").compactCode(event))
    }

    // --- Доставка / прогресс ------------------------------------------------

    @Test
    fun deliveryShowsPercentageInProgressModule() {
        val json = paramV2(preset("доставки"), TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            appName = "Доставка", title = "Заказ #849",
            text = "Курьер прибудет через 7 минут", progress = 72, progressMax = 100
        ))
        val progress = bigArea(json).getJSONObject("progressTextInfo")
        assertEquals(72, progress.getJSONObject("progressInfo").getInt("progress"))
        assertEquals("72%", progress.getJSONObject("textInfo").getString("title"))
        assertEquals("Заказ #849 (72%)", json.getJSONObject("baseInfo").getString("title"))
    }

    @Test
    fun indeterminateProgressIsNotRenderedAsZeroPercent() {
        val json = paramV2(preset("доставки"), TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            title = "Загрузка", text = "Идёт", isIndeterminate = true
        ))
        assertFalse(bigArea(json).has("progressTextInfo"))
        assertEquals("…", bigArea(json).getJSONObject("textInfo").getString("title"))
    }

    // --- Батарея ------------------------------------------------------------

    @Test
    fun batteryShowsLevelAndChargingState() {
        val json = paramV2(preset("зарядки"), TriggerEventContext(
            sourceType = TriggerSourceType.BATTERY_CHARGING,
            appName = "Батарея", title = "Зарядка", text = "Заряд 84%",
            batteryLevel = 84, batteryTempCelsius = 34.5f, isCharging = true
        ))
        // У зарядки правая зона — нативный модуль аккумулятора.
        val charge = bigArea(json).getJSONObject("imageTextInfoRight")
        assertEquals(4, charge.getInt("type"))
        assertEquals("charger_mode", charge.getJSONObject("picInfo").getString("pic"))
        assertEquals("84%", charge.getJSONObject("textInfo").getString("title"))
        assertEquals("Заряжается • 84%", json.getJSONObject("baseInfo").getString("title"))
        assertTrue(json.getJSONObject("baseInfo").getString("content").contains("34.5"))
    }

    // --- Bluetooth ----------------------------------------------------------

    @Test
    fun bluetoothKeepsDeviceNameAndUsesIconOnlyRightZone() {
        val json = paramV2(preset("bluetooth"), TriggerEventContext(
            sourceType = TriggerSourceType.BLUETOOTH_EVENT,
            appName = "Bluetooth", title = "Xiaomi Buds 5 Pro", text = "Подключено",
            bluetoothDeviceName = "Xiaomi Buds 5 Pro"
        ))
        val big = bigArea(json)
        assertTrue(big.has("picInfo"))
        assertFalse(big.has("imageTextInfoRight"))
        val left = big.getJSONObject("imageTextInfoLeft").getJSONObject("textInfo").getString("title")
        assertEquals("Xiaomi Buds 5 Pro", left)
    }

    // --- Описание слева, значение справа --------------------------------------

    @Test
    fun descriptionAndValueLiveInRightZoneTextInfo() {
        val visual = IslandVisualConfig(
            smallIslandLabelTemplate = "Telegram",
            smallIslandTextTemplate = "{regex_1}"
        )
        val json = paramV2(visual, TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            appName = "Telegram", regexGroups = listOf("482910", "482910")
        ))
        val text = bigArea(json).getJSONObject("imageTextInfoRight").getJSONObject("textInfo")
        assertEquals("482910", text.getString("title"))
    }

    // --- Фильтры триггеров ---------------------------------------------------

    @Test
    fun ongoingFilterRejectsTransientNotifications() {
        val cond = TriggerConditionConfig(sourceType = TriggerSourceType.NOTIFICATION, onlyOngoing = true)
        val transient = TriggerEventContext(sourceType = TriggerSourceType.NOTIFICATION, title = "Ping")
        assertNull(TriggerEngine.evaluateRule(cond, transient))
        val ongoing = transient.copy(isOngoing = true)
        assertNotNull(TriggerEngine.evaluateRule(cond, ongoing))
    }

    @Test
    fun packageFilterMatchesExactly() {
        val cond = TriggerConditionConfig(
            sourceType = TriggerSourceType.NOTIFICATION,
            packageFilter = "org.telegram.messenger"
        )
        val evil = TriggerEventContext(sourceType = TriggerSourceType.NOTIFICATION, packageName = "evil.org.telegram.messenger")
        assertNull(TriggerEngine.evaluateRule(cond, evil))
        val real = evil.copy(packageName = "org.telegram.messenger")
        assertNotNull(TriggerEngine.evaluateRule(cond, real))
    }

    @Test
    fun progressFilterRejectsNotificationWithoutProgress() {
        val cond = TriggerConditionConfig(sourceType = TriggerSourceType.NOTIFICATION, onlyWithProgress = true)
        val plain = TriggerEventContext(sourceType = TriggerSourceType.NOTIFICATION, title = "Готово")
        assertNull(TriggerEngine.evaluateRule(cond, plain))
        val withProgress = plain.copy(progress = 10, progressMax = 100)
        assertNotNull(TriggerEngine.evaluateRule(cond, withProgress))
    }

    @Test
    fun ruleDoesNotMatchEventOfAnotherSource() {
        val cond = TriggerConditionConfig(sourceType = TriggerSourceType.NOTIFICATION)
        val event = TriggerEventContext(sourceType = TriggerSourceType.SCREEN_UNLOCK)
        assertNull(TriggerEngine.evaluateRule(cond, event))
    }

    // --- Шаблоны и JSON ------------------------------------------------------

    @Test
    fun variableRenderingDoesNotExpandTokensComingFromEventData() {
        val rendered = TemplateVariableEngine.render("{title}", TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION, title = "код {time} {progress_pct}"
        ))
        assertEquals("код {time} {progress_pct}", rendered)
    }

    @Test
    fun rawJsonOverrideKeepsPayloadValidWhenEventContainsQuotes() {
        val template = """{"param_v2":{"business":"custom","ticker":"{title}"}}"""
        val rendered = renderRawPayload(template, TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION, title = "Он сказал \"привет\""
        ))
        val parsed = JSONObject(rendered)
        assertEquals("Он сказал \"привет\"", parsed.getJSONObject("param_v2").getString("ticker"))
    }

    @Test
    fun rawJsonOverrideRequiresParamV2Object() {
        val error = runCatching {
            renderRawPayload("""{"param_v2":"нет"}""", TriggerEventContext(TriggerSourceType.NOTIFICATION))
        }.exceptionOrNull()
        assertNotNull(error)
    }

    @Test
    fun invalidAccentColorFallsBackToDefault() {
        val json = paramV2(IslandVisualConfig(highlightColorHex = "синий"), TriggerEventContext(TriggerSourceType.NOTIFICATION))
        assertEquals("#006EFF", json.getJSONObject("param_island").getString("highlightColor"))
    }

    @Test
    fun timeoutsAreClampedToProtocolLimits() {
        val json = paramV2(
            IslandVisualConfig(islandTimeoutSeconds = 0, notificationTimeoutMinutes = 99999),
            TriggerEventContext(TriggerSourceType.NOTIFICATION)
        )
        assertEquals(1, json.getJSONObject("param_island").getInt("islandTimeout"))
        assertEquals(720, json.getInt("timeout"))
    }

    @Test
    fun islandPropertyIsClampedToSupportedValues() {
        val json = paramV2(IslandVisualConfig(islandProperty = 7), TriggerEventContext(TriggerSourceType.NOTIFICATION))
        assertEquals(2, json.getJSONObject("param_island").getInt("islandProperty"))
    }

    @Test
    fun actionsArrayReferencesOnlyKnownBundleKeys() {
        val json = paramV2(
            IslandVisualConfig(),
            TriggerEventContext(TriggerSourceType.NOTIFICATION),
            listOf("miui.focus.action_1", "miui.focus.action_2")
        )
        val actions = json.getJSONArray("actions")
        assertEquals(2, actions.length())
        for (i in 0 until actions.length()) {
            val key = actions.getJSONObject(i).getString("action")
            assertTrue(key == "miui.focus.action_1" || key == "miui.focus.action_2")
        }
    }

    @Test
    fun turnAnimIsOnlyPresentWhenEnabled() {
        val plain = paramV2(IslandVisualConfig(), TriggerEventContext(TriggerSourceType.NOTIFICATION))
        assertFalse(plain.getJSONObject("param_island").getJSONObject("bigIslandArea")
            .getJSONObject("imageTextInfoLeft").getJSONObject("textInfo").has("turnAnim"))
        val animated = paramV2(IslandVisualConfig(animateIslandText = true), TriggerEventContext(TriggerSourceType.NOTIFICATION))
        assertTrue(animated.getJSONObject("param_island").getJSONObject("bigIslandArea")
            .getJSONObject("imageTextInfoLeft").getJSONObject("textInfo").getBoolean("turnAnim"))
    }

    // --- Пресеты ------------------------------------------------------------

    @Test
    fun mediaPresetUsesNativeMediaSessionPath() {
        val media = presets().first { it.visual.useMediaSessionIsland }
        assertTrue(media.visual.useMediaSessionIsland)
        assertEquals(IslandBusinessScene.MUSIC, media.visual.businessScene)
    }

    @Test
    fun everyPresetBuildsValidPayload() {
        val events = mapOf(
            TriggerSourceType.NOTIFICATION to TriggerEventContext(
                sourceType = TriggerSourceType.NOTIFICATION, appName = "Telegram",
                title = "Код 482910", text = "Войдите", regexGroups = listOf("482910", "482910"),
                progress = 72, progressMax = 100, isOngoing = true
            ),
            TriggerSourceType.BATTERY_CHARGING to TriggerEventContext(
                sourceType = TriggerSourceType.BATTERY_CHARGING, appName = "Батарея",
                title = "Зарядка", text = "84%", batteryLevel = 84, batteryTempCelsius = 34.5f, isCharging = true
            ),
            TriggerSourceType.BLUETOOTH_EVENT to TriggerEventContext(
                sourceType = TriggerSourceType.BLUETOOTH_EVENT, appName = "Bluetooth",
                title = "Buds", text = "Подключено", bluetoothDeviceName = "Buds"
            ),
            TriggerSourceType.CUSTOM_TIMER to timerEvent(300, 125)
        )
        presets().forEach { rule ->
            val event = events[rule.trigger.sourceType] ?: return@forEach
            val json = paramV2(rule.visual, event)
            assertNotNull(json.getJSONObject("param_island").getJSONObject("bigIslandArea"))
            assertNotNull(json.getJSONObject("param_island").getJSONObject("smallIslandArea"))
            assertNotNull(json.getJSONObject("baseInfo").getString("title"))
            // В правой зоне допустим только один модуль.
            val big = json.getJSONObject("param_island").getJSONObject("bigIslandArea")
            val modules = listOf("imageTextInfoRight", "progressTextInfo", "sameWidthDigitInfo", "fixedWidthDigitInfo")
                .count { big.has(it) }
            assertTrue("right zone modules: $modules", modules <= 1)
        }
    }
}
