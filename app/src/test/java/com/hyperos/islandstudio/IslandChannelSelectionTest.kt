package com.hyperos.islandstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Каналы уведомлений в [TriggerEngine.evaluateRule].
 *
 * Семантика, которую фиксируют тесты:
 *  - выбор каналов в карточке приложения сравнивает РЕАЛЬНЫЙ channelId
 *    события с сохранённым id точно и с учётом регистра;
 *  - allChannels=true пропускает любой канал, включая будущие и пустой id;
 *  - allChannels=false с пустым списком не пропускает ни одного канала;
 *  - запись выбирается по пакету события (пакет сравнивается без регистра);
 *  - старый ручной channelIdFilter — подстрока без учёта регистра, но он
 *    только сужает выбор каналов, а не заменяет его.
 */
class IslandChannelSelectionTest {

    private val telegram = "org.telegram.messenger"
    private val whatsapp = "com.whatsapp"

    private fun trigger(
        selections: List<PackageChannelSelection> = emptyList(),
        channelIdFilter: String = ""
    ) = TriggerConditionConfig(
        sourceType = TriggerSourceType.NOTIFICATION,
        excludedPackages = "",
        packageFilter = "",
        channelIdFilter = channelIdFilter,
        packageChannelSelections = selections,
        applyGeneralKeywords = false,
        applyGeneralStopWords = false
    )

    private fun event(packageName: String = telegram, channelId: String = "messages") =
        TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            packageName = packageName,
            channelId = channelId,
            title = "Сообщение",
            text = "Текст"
        )

    private fun selection(
        packageName: String = telegram,
        channelIds: List<String> = emptyList(),
        allChannels: Boolean = false
    ) = PackageChannelSelection(
        packageName = packageName,
        channelIds = channelIds,
        allChannels = allChannels
    )

    @Test
    fun exactEventChannelIdMatchesSelectedChannel() {
        val cond = trigger(selections = listOf(selection(channelIds = listOf("messages"))))

        val matched = TriggerEngine.evaluateRule(cond, event(channelId = "messages"))

        assertNotNull(matched)
        assertEquals("messages", matched!!.channelId)
    }

    @Test
    fun selectedChannelIdDoesNotMatchLongerOrShorterEventChannel() {
        val cond = trigger(selections = listOf(selection(channelIds = listOf("messages"))))

        // Ручной фильтр ниже работал бы по подстроке, но выбор канала — только точно.
        assertNull(TriggerEngine.evaluateRule(cond, event(channelId = "messages2")))
        assertNull(TriggerEngine.evaluateRule(cond, event(channelId = "messages_extra")))
        assertNull(TriggerEngine.evaluateRule(cond, event(channelId = "message")))
    }

    @Test
    fun selectedChannelIdIsCaseSensitive() {
        val cond = trigger(selections = listOf(selection(channelIds = listOf("Messages"))))

        assertNull(TriggerEngine.evaluateRule(cond, event(channelId = "messages")))
        assertNull(TriggerEngine.evaluateRule(cond, event(channelId = "MESSAGES")))
        assertNotNull(TriggerEngine.evaluateRule(cond, event(channelId = "Messages")))
    }

    @Test
    fun manualFilterCaseInsensitivityDoesNotRelaxSelectionCase() {
        val cond = trigger(
            selections = listOf(selection(channelIds = listOf("messages"))),
            channelIdFilter = "MESSAGES"
        )

        // Сам фильтр совпал бы с "Messages", но точный выбор канала — нет.
        assertNull(TriggerEngine.evaluateRule(cond, event(channelId = "Messages")))
        assertNotNull(TriggerEngine.evaluateRule(cond, event(channelId = "messages")))
    }

    @Test
    fun allChannelsAcceptsCurrentFutureAndMissingChannels() {
        val cond = trigger(selections = listOf(selection(allChannels = true)))

        for (channelId in listOf("messages", "brand_new_channel_2027", "", "default")) {
            assertNotNull(
                "allChannels must accept channelId='$channelId'",
                TriggerEngine.evaluateRule(cond, event(channelId = channelId))
            )
        }
    }

    @Test
    fun allChannelsWinsOverStoredChannelIdList() {
        val cond = trigger(
            selections = listOf(
                selection(channelIds = listOf("only.this"), allChannels = true)
            )
        )

        assertNotNull(TriggerEngine.evaluateRule(cond, event(channelId = "something.else")))
        assertNotNull(TriggerEngine.evaluateRule(cond, event(channelId = "")))
    }

    @Test
    fun selectionWithoutChannelsRejectsEveryEventChannel() {
        val cond = trigger(selections = listOf(selection(allChannels = false)))

        for (channelId in listOf("messages", "default", "")) {
            assertNull(
                "empty channel selection must reject channelId='$channelId'",
                TriggerEngine.evaluateRule(cond, event(channelId = channelId))
            )
        }
    }

    @Test
    fun noSelectionLeavesAllChannelsUnfiltered() {
        val cond = trigger()

        for (channelId in listOf("messages", "future_channel", "")) {
            assertNotNull(TriggerEngine.evaluateRule(cond, event(channelId = channelId)))
        }
    }

    @Test
    fun selectionForAnotherPackageDoesNotFilterThisPackage() {
        val cond = trigger(
            selections = listOf(
                selection(packageName = whatsapp, channelIds = listOf("chat"))
            )
        )

        // Для Telegram записи нет — каналы не ограничены.
        assertNotNull(TriggerEngine.evaluateRule(cond, event(packageName = telegram, channelId = "messages")))
        // Для WhatsApp действует его точный список.
        assertNull(TriggerEngine.evaluateRule(cond, event(packageName = whatsapp, channelId = "messages")))
        assertNotNull(TriggerEngine.evaluateRule(cond, event(packageName = whatsapp, channelId = "chat")))
    }

    @Test
    fun eachAppUsesItsOwnChannelSelection() {
        val cond = trigger(
            selections = listOf(
                selection(packageName = telegram, channelIds = listOf("messages")),
                selection(packageName = whatsapp, channelIds = listOf("chat", "calls"))
            )
        )

        assertNotNull(TriggerEngine.evaluateRule(cond, event(packageName = telegram, channelId = "messages")))
        assertNull(TriggerEngine.evaluateRule(cond, event(packageName = telegram, channelId = "chat")))
        assertNotNull(TriggerEngine.evaluateRule(cond, event(packageName = whatsapp, channelId = "calls")))
        assertNull(TriggerEngine.evaluateRule(cond, event(packageName = whatsapp, channelId = "messages")))
    }

    @Test
    fun packageSelectionIsMatchedCaseInsensitivelyButChannelIsNot() {
        val cond = trigger(
            selections = listOf(
                selection(packageName = "ORG.Telegram.Messenger", channelIds = listOf("messages"))
            )
        )

        // Пакет совпал без учёта регистра, значит точный фильтр канала применился.
        assertNull(TriggerEngine.evaluateRule(cond, event(packageName = telegram, channelId = "promo")))
        assertNotNull(TriggerEngine.evaluateRule(cond, event(packageName = telegram, channelId = "messages")))
    }

    @Test
    fun manualChannelFilterIntersectsWithSelectedChannels() {
        val onlyMessages = trigger(
            selections = listOf(selection(channelIds = listOf("messages"))),
            channelIdFilter = "promo"
        )
        val onlyPromo = trigger(
            selections = listOf(selection(channelIds = listOf("promo"))),
            channelIdFilter = "messages"
        )
        val both = trigger(
            selections = listOf(selection(channelIds = listOf("messages"))),
            channelIdFilter = "messages"
        )

        // Ручной фильтр не может расширить выбор каналов...
        assertNull(TriggerEngine.evaluateRule(onlyMessages, event(channelId = "messages")))
        // ...а выбор каналов не может обойти ручной фильтр.
        assertNull(TriggerEngine.evaluateRule(onlyPromo, event(channelId = "promo")))
        assertNotNull(TriggerEngine.evaluateRule(both, event(channelId = "messages")))
    }

    @Test
    fun manualFilterSubstringDoesNotReplaceExactChannelSelection() {
        val cond = trigger(
            selections = listOf(selection(channelIds = listOf("messages"))),
            channelIdFilter = "mess"
        )

        // "mess" — подстрока обоих id, но выбор канала требует точного "messages".
        assertNull(TriggerEngine.evaluateRule(cond, event(channelId = "messages_extra")))
        assertNotNull(TriggerEngine.evaluateRule(cond, event(channelId = "messages")))
    }
}
