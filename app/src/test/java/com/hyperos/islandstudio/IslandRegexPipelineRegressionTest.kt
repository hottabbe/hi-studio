package com.hyperos.islandstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Регрессия для единого конвейера регулярных выражений.
 *
 * Проверяем порядок общих фильтров, индивидуальные пропуски, первое реальное
 * совпадение (включая выражение без групп захвата), упаковку непустых групп
 * и границы OTP-страховки для legacy-правил.
 */
class IslandRegexPipelineRegressionTest {

    private fun filter(
        id: String,
        pattern: String,
        keywords: String = "",
        stopWords: String = ""
    ) = IslandRegexFilter(
        id = id,
        pattern = pattern,
        keywordContains = keywords,
        spoilerBlockedWords = stopWords
    )

    private fun notification(
        keywords: String = "",
        stopWords: String = "",
        applyKeywords: Boolean = false,
        applyStopWords: Boolean = false,
        filters: List<IslandRegexFilter> = emptyList(),
        regexPattern: String = "",
        requireRegex: Boolean = false
    ) = TriggerConditionConfig(
        sourceType = TriggerSourceType.NOTIFICATION,
        keywordContains = keywords,
        spoilerBlockedWords = stopWords,
        applyGeneralKeywords = applyKeywords,
        applyGeneralStopWords = applyStopWords,
        regexFilters = filters,
        regexPattern = regexPattern,
        requireRegexMatch = requireRegex
    )

    private fun notificationContext(text: String) = TriggerEventContext(
        sourceType = TriggerSourceType.NOTIFICATION,
        packageName = "org.telegram.messenger",
        channelId = "default",
        title = "Сообщение",
        text = text
    )

    @Test
    fun previewUsesOtpSampleWhenOnlyLaterFilterMentionsCode() {
        val trigger = notification(filters = listOf(
            filter("warning", "никому не сообщайте: (\\d{6})"),
            filter("otp", "код[^\\d]+(\\d{6})")
        ))

        val preview = sampleEventContext(trigger, progressValue = 0)

        assertEquals(listOf("482910"), preview.regexGroups.regexValues())
    }

    @Test
    fun generalStopWordIsCheckedBeforeGeneralKeyword() {
        val trigger = notification(
            keywords = "код",
            stopWords = "секрет",
            applyKeywords = true,
            applyStopWords = true,
            filters = listOf(filter("match", "\\b(\\d{6})\\b"))
        )

        val result = evaluateRegexPipeline(trigger, "Код 482910, секрет")

        assertFalse(result.matched)
        assertTrue(result.groups.isEmpty())
        assertNotNull(result.generalRejection)
        assertTrue(result.generalRejection!!.contains("секрет"))
    }

    @Test
    fun generalKeywordRejectsBeforeAnyExpressionWhenEnabled() {
        val trigger = notification(
            keywords = "код",
            applyKeywords = true,
            filters = listOf(filter("match", "\\b(\\d{6})\\b"))
        )

        val result = evaluateRegexPipeline(trigger, "Заказ 482910")

        assertFalse(result.matched)
        assertNotNull(result.generalRejection)
    }

    @Test
    fun notificationKeywordToggleOffStillMatchesRegex() {
        val trigger = notification(
            keywords = "секрет",
            applyKeywords = false,
            filters = listOf(filter("match", "\\b(\\d{6})\\b")),
            requireRegex = true
        )

        val matched = TriggerEngine.evaluateRule(trigger, notificationContext("Ваш код 482910"))

        assertNotNull(matched)
        assertEquals(listOf("482910"), matched!!.regexGroups.regexValues())
    }

    @Test
    fun notificationStopWordToggleOffStillMatchesRegex() {
        val trigger = notification(
            stopWords = "секрет",
            applyStopWords = false,
            filters = listOf(filter("match", "\\b(\\d{6})\\b")),
            requireRegex = true
        )

        val matched = TriggerEngine.evaluateRule(trigger, notificationContext("секрет 482910"))

        assertNotNull(matched)
        assertEquals(listOf("482910"), matched!!.regexGroups.regexValues())
    }

    @Test
    fun notificationGeneralFiltersStillApplyWhenTogglesAreOn() {
        val keywordTrigger = notification(
            keywords = "секрет",
            applyKeywords = true,
            filters = listOf(filter("match", "\\b(\\d{6})\\b"))
        )
        val stopWordTrigger = notification(
            stopWords = "секрет",
            applyStopWords = true,
            filters = listOf(filter("match", "\\b(\\d{6})\\b"))
        )

        assertNull(TriggerEngine.evaluateRule(keywordTrigger, notificationContext("482910")))
        assertNull(TriggerEngine.evaluateRule(stopWordTrigger, notificationContext("секрет 482910")))
    }

    @Test
    fun generalStopWordStillRejectsWhenKeywordToggleIsOff() {
        val trigger = notification(
            keywords = "код",
            stopWords = "секрет",
            applyKeywords = false,
            applyStopWords = true,
            filters = listOf(filter("match", "\\b(\\d{6})\\b"))
        )

        val result = evaluateRegexPipeline(trigger, "секрет 482910")

        assertFalse(result.matched)
        assertNotNull(result.generalRejection)
        assertTrue(result.generalRejection!!.contains("секрет"))
    }

    @Test
    fun firstMatchingFilterWinsAndLaterEntriesAreNotEvaluated() {
        val first = filter("first", "\\b([A-Z]{4})\\b")
        val second = filter("second", "\\b(\\d{6})\\b")
        val third = filter("third", "\\b(\\d{6})\\b")
        val trigger = notification(filters = listOf(first, second, third))

        val result = evaluateRegexPipeline(trigger, "Ваш код: 482910")

        assertTrue(result.matched)
        assertEquals("second", result.matchedFilter?.id)
        assertEquals(listOf("482910"), result.groups.regexValues())
        assertEquals(3, result.outcomes.size)
        assertEquals(RegexFilterStatus.NO_MATCH, result.outcomes[0].status)
        assertEquals(RegexFilterStatus.MATCHED, result.outcomes[1].status)
        assertEquals(RegexFilterStatus.NOT_EVALUATED, result.outcomes[2].status)
        assertEquals("third", result.outcomes[2].filter.id)
    }

    @Test
    fun expressionWithoutCaptureGroupCountsAsRealMatch() {
        val first = filter("plain", "\\b\\d{6}\\b")
        val second = filter("capture", "\\b(\\d{6})\\b")
        val trigger = notification(filters = listOf(first, second))

        val result = evaluateRegexPipeline(trigger, "Ваш код: 482910")

        assertTrue(result.matched)
        assertEquals("plain", result.matchedFilter?.id)
        assertEquals(RegexFilterStatus.NOT_EVALUATED, result.outcomes[1].status)
    }

    @Test
    fun legacyOtpRuleCanStillExtractCodeWhenItsMatchHasNoCaptureGroup() {
        val trigger = notification(regexPattern = "код", requireRegex = true)

        val match = TriggerEngine.evaluateRule(trigger, notificationContext("Ваш код: 482910"))

        assertEquals(listOf("482910"), match?.regexGroups?.regexValues())
    }

    @Test
    fun perEntryKeywordsAndStopWordsSkipOnlyTheirOwnExpression() {
        val skippedByKeywords = filter("no-keyword", "\\b(\\d{6})\\b", keywords = "pin")
        val skippedByStopWord = filter("blocked", "\\b(\\d{6})\\b", stopWords = "секрет")
        val match = filter("match", "\\b(\\d{6})\\b")
        val trigger = notification(filters = listOf(skippedByKeywords, skippedByStopWord, match))

        val result = evaluateRegexPipeline(trigger, "Ваш код: 482910, секрет")

        assertTrue(result.matched)
        assertEquals("match", result.matchedFilter?.id)
        assertEquals(3, result.outcomes.size)
        assertEquals(RegexFilterStatus.SKIPPED_NO_KEYWORDS, result.outcomes[0].status)
        assertEquals(RegexFilterStatus.SKIPPED_STOP_WORD, result.outcomes[1].status)
        assertEquals(RegexFilterStatus.MATCHED, result.outcomes[2].status)
    }

    @Test
    fun blankAlternativeGroupsPackIntoRegexValuesWithoutShifting() {
        val trigger = notification(filters = listOf(filter("alt", "(\\d{6})|([A-Z]{3})")))

        val result = evaluateRegexPipeline(trigger, "ABC")

        assertTrue(result.matched)
        assertEquals(listOf("ABC", "", "ABC"), result.groups)
        assertEquals(listOf("ABC"), result.groups.regexValues())
        assertEquals(
            "ABC",
            TemplateVariableEngine.render(
                "{regex_1}",
                TriggerEventContext(TriggerSourceType.NOTIFICATION, regexGroups = result.groups)
            )
        )
    }

    @Test
    fun multipleCaptureGroupsKeepTheirOrder() {
        val trigger = notification(filters = listOf(filter("pair", "(\\d{3})-(\\d{3})")))

        val result = evaluateRegexPipeline(trigger, "123-456")

        assertTrue(result.matched)
        assertEquals(listOf("123", "456"), result.groups.regexValues())
    }

    @Test
    fun outerWrapperStillDoesNotBecomeRegexOne() {
        val trigger = notification(filters = listOf(filter("wrapped", "((\\d{6}))")))

        val result = evaluateRegexPipeline(trigger, "482910")

        assertTrue(result.matched)
        assertEquals(listOf("482910"), result.groups.regexValues())
    }

    @Test
    fun explicitEntryDoesNotUseOtpFallback() {
        val trigger = notification(
            filters = listOf(filter("explicit", "\\b([A-Z]{3})\\b", keywords = "код"))
        )

        val result = evaluateRegexPipeline(trigger, "Код подтверждения: 482910")

        assertFalse(result.matched)
        assertTrue(result.groups.isEmpty())
        assertEquals(1, result.outcomes.size)
        assertEquals(RegexFilterStatus.NO_MATCH, result.outcomes[0].status)
    }

    @Test
    fun legacySinglePatternKeepsOtpFallbackWhenKeywordToggleIsOn() {
        val trigger = notification(
            regexPattern = "\\b([A-Z]{3})\\b",
            keywords = "код",
            applyKeywords = true
        )

        val result = evaluateRegexPipeline(trigger, "Код подтверждения: 482910")

        assertTrue(result.matched)
        assertEquals("legacy-regex", result.matchedFilter?.id)
        assertEquals("482910", result.groups.regexValues().first())
    }

    @Test
    fun legacyOtpFallbackDoesNotUseKeywordWhenToggleIsOff() {
        val trigger = notification(
            regexPattern = "\\b([A-Z]{3})\\b",
            keywords = "код",
            applyKeywords = false
        )

        val result = evaluateRegexPipeline(trigger, "Код подтверждения: 482910")

        assertFalse(result.matched)
        assertTrue(result.groups.isEmpty())
        assertEquals(RegexFilterStatus.NO_MATCH, result.outcomes.single().status)
    }

    @Test
    fun clipboardEngineIgnoresNotificationLevelWords() {
        val trigger = TriggerConditionConfig(
            sourceType = TriggerSourceType.CLIPBOARD_MATCH,
            keywordContains = "код",
            spoilerBlockedWords = "секрет",
            applyGeneralKeywords = true,
            applyGeneralStopWords = true,
            regexFilters = listOf(filter("clip", "([A-Z]+)-(\\d{4})"))
        )
        val event = TriggerEventContext(
            sourceType = TriggerSourceType.CLIPBOARD_MATCH,
            title = "Буфер обмена",
            text = "Буфер обмена",
            clipboardText = "ABC-1234 секрет"
        )

        val matched = TriggerEngine.evaluateRule(trigger, event)

        assertNotNull(matched)
        assertEquals(listOf("ABC", "1234"), matched!!.regexGroups.regexValues())
    }

    @Test
    fun clipboardEngineUsesOnlyPerEntryKeywords() {
        val skipped = filter("clip-pin", "(\\w+)", keywords = "pin")
        val match = filter("clip-abc", "([A-Z]+)-(\\d{4})", keywords = "abc")
        val trigger = TriggerConditionConfig(
            sourceType = TriggerSourceType.CLIPBOARD_MATCH,
            keywordContains = "код",
            spoilerBlockedWords = "секрет",
            applyGeneralKeywords = true,
            applyGeneralStopWords = true,
            regexFilters = listOf(skipped, match)
        )
        val event = TriggerEventContext(
            sourceType = TriggerSourceType.CLIPBOARD_MATCH,
            clipboardText = "ABC-1234 секрет"
        )

        val matched = TriggerEngine.evaluateRule(trigger, event)

        assertNotNull(matched)
        assertEquals(listOf("ABC", "1234"), matched!!.regexGroups.regexValues())
    }

    @Test
    fun clipboardLegacyEmptyPatternWithRequireFlagStillPasses() {
        val trigger = TriggerConditionConfig(
            sourceType = TriggerSourceType.CLIPBOARD_MATCH,
            regexPattern = "",
            requireRegexMatch = true
        )
        val event = TriggerEventContext(
            sourceType = TriggerSourceType.CLIPBOARD_MATCH,
            clipboardText = "ABC-1234"
        )

        val matched = TriggerEngine.evaluateRule(trigger, event)

        assertNotNull(matched)
        assertTrue(matched!!.regexGroups.isEmpty())
    }
}
