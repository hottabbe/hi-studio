package com.hyperos.islandstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateTest {

    private fun event(title: String = "Доставка", text: String = "Курьер в пути") =
        TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            appName = "Приложение",
            title = title,
            text = text
        )

    private fun presentation(value: String) = IslandPresentation(
        compactLabel = "Метка",
        compactValue = value,
        rightValue = value,
        rightZone = BigIslandRightZoneType.TEXT_PAIR,
        extractedCode = null
    )

    @Test
    fun shortTextUsesCompactValueAndTrimsToChipLimit() {
        val text = LiveUpdates.shortText(
            IslandVisualConfig(),
            event(),
            presentation("Очень длинное значение для чипа")
        )
        assertEquals(7, text.length)
        assertEquals("Очень д", text)
    }

    @Test
    fun shortTextUsesCustomTemplateAndRemovesLineBreaks() {
        val text = LiveUpdates.shortText(
            IslandVisualConfig(liveUpdateShortTextTemplate = "{title}\n{text}"),
            event(title = "Заказ", text = "Готов"),
            presentation("")
        )
        assertEquals("Заказ Г", text)
    }

    @Test
    fun shortTextFallsBackToTitleWhenEverythingIsEmpty() {
        val text = LiveUpdates.shortText(
            IslandVisualConfig(liveUpdateShortTextTemplate = ""),
            event(title = "Заголовок", text = ""),
            presentation("")
        )
        assertEquals("Заголов", text)
    }

    @Test
    fun hyperOs4ProtocolLabelIsExplicit() {
        val report = HyperOsDiagnosticReport(
            deviceModel = "Xiaomi",
            androidVersion = "Android 17",
            isIslandFeatureSupported = true,
            focusProtocolVersion = 4,
            canShowFocusPermission = false,
            isNotificationListenerEnabled = true,
            canPostNotifications = true,
            osVersionName = "HyperOS 4.0",
            isHyperOs4 = true,
            canPostPromotedNotifications = true
        )
        assertTrue(report.protocolLabel.contains("HyperOS 4"))
        assertEquals("Live Updates (Android 17)", report.islandRouteLabel)
    }

    @Test
    fun os3KeepsFocusRoute() {
        val report = HyperOsDiagnosticReport(
            deviceModel = "Xiaomi",
            androidVersion = "Android 16",
            isIslandFeatureSupported = true,
            focusProtocolVersion = 3,
            canShowFocusPermission = true,
            isNotificationListenerEnabled = true,
            canPostNotifications = true
        )
        assertEquals("Focus / param_v2", report.islandRouteLabel)
        assertTrue(report.protocolLabel.contains("HyperOS 3"))
    }
}
