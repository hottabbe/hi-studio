package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Регрессия на обновления индикатора зарядки.
 *
 * Обновление того же правила не должно разворачивать остров заново
 * (islandFirstFloat/enableFloat/islandOrder), но обязано приносить новый
 * процент заряда в том же уведомлении (стабильный id правила).
 */
class ChargingUpdateTest {

    private fun chargingVisual(
        islandFirstFloat: Boolean = true,
        enableFloat: Boolean = true,
        updateIslandOrder: Boolean = true
    ) = IslandVisualConfig(
        businessScene = IslandBusinessScene.CHARGING,
        islandFirstFloat = islandFirstFloat,
        enableFloat = enableFloat,
        updateIslandOrder = updateIslandOrder,
        islandTimeoutSeconds = 15,
        highlightColorHex = "#FFEA00",
        smallIslandTextTemplate = "{battery_pct}",
        bigLeftFrontTitleTemplate = "{charging_status}",
        bigLeftTitleTemplate = "{battery_pct}",
        bigLeftContentTemplate = "Температура: {battery_temp}",
        bigRightZoneType = BigIslandRightZoneType.CIRCULAR_PROGRESS,
        showProgressInIsland = true,
        expandedTitleTemplate = "{charging_status} • {battery_pct}",
        expandedContentTemplate = "Температура батареи: {battery_temp}"
    )

    private fun batteryEvent(level: Int, isUpdate: Boolean) = TriggerEventContext(
        sourceType = TriggerSourceType.BATTERY_CHARGING,
        appName = "Батарея",
        title = "Зарядка",
        text = "Заряд $level% • 34.5°C",
        batteryLevel = level,
        batteryTempCelsius = 34.5f,
        isCharging = true,
        isChargingUpdate = isUpdate,
        progress = level,
        progressMax = 100
    )

    private fun payload(level: Int, isUpdate: Boolean, visual: IslandVisualConfig = chargingVisual()) =
        JSONObject(HyperIslandPayloadBuilder.buildParamV2Json(visual, batteryEvent(level, isUpdate), emptyList()))
            .getJSONObject("param_v2")

    private fun nativeChargeTitle(json: JSONObject): String =
        json.getJSONObject("param_island").getJSONObject("bigIslandArea")
            .getJSONObject("imageTextInfoRight")
            .getJSONObject("textInfo").getString("title")

    @Test
    fun chargingUpdateSuppressesFloatAndOrderFlags() {
        val json = payload(level = 84, isUpdate = true)

        // Обновление того же уведомления не должно снова «выпрыгивать» наверх.
        assertFalse(json.getBoolean("islandFirstFloat"))
        assertFalse(json.getBoolean("enableFloat"))
        assertFalse(json.getJSONObject("param_island").getBoolean("islandOrder"))
    }

    @Test
    fun initialChargingEventUsesConfiguredFloatAndOrder() {
        val floating = payload(level = 41, isUpdate = false)
        assertTrue(floating.getBoolean("islandFirstFloat"))
        assertTrue(floating.getBoolean("enableFloat"))
        assertTrue(floating.getJSONObject("param_island").getBoolean("islandOrder"))

        // Начальное событие тоже конфигурируемо: выключенные опции не форсируются.
        val quiet = payload(
            level = 41,
            isUpdate = false,
            visual = chargingVisual(islandFirstFloat = false, enableFloat = false, updateIslandOrder = false)
        )
        assertFalse(quiet.getBoolean("islandFirstFloat"))
        assertFalse(quiet.getBoolean("enableFloat"))
        assertFalse(quiet.getJSONObject("param_island").getBoolean("islandOrder"))
    }

    @Test
    fun chargingUpdateCarriesBatteryPercentageDelta() {
        val first = payload(level = 41, isUpdate = false)
        val next = payload(level = 42, isUpdate = true)

        // Процент — единственная дельта между обновлениями, и она доезжает до payload.
        assertEquals("Заряжается • 41%", first.getJSONObject("baseInfo").getString("title"))
        assertEquals("Заряжается • 42%", next.getJSONObject("baseInfo").getString("title"))
        assertEquals("41%", nativeChargeTitle(first))
        assertEquals("42%", nativeChargeTitle(next))

        // Обновление остаётся тем же островом: сцена та же, растёт только sequence.
        assertEquals(first.getString("business"), next.getString("business"))
        assertTrue(next.getLong("sequence") > first.getLong("sequence"))
    }

    @Test
    fun chargingUpdatesKeepStableNotificationIdentity() {
        val ruleId = "preset-charging-indicator"
        val initial = ruleNotificationId(ruleId)
        val update = ruleNotificationId(ruleId)

        // Один и тот же id правила при каждом обновлении процента -> update, а не дубль.
        assertEquals(initial, update)
        assertTrue(initial and 0x40000000 != 0)
        // Разные правила не должны перетирать друг друга.
        assertNotEquals(initial, ruleNotificationId("preset-bluetooth"))
    }
}
