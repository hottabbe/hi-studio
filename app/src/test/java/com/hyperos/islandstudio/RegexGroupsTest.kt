package com.hyperos.islandstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegexGroupsTest {

    private val branchPattern = """(?i)(?:(?<![•*#])(?<![•*#]\s)\b(\d{4,8})\b(?:[^\d\n]|[•*#]+\s*\d+){0,60}?\b(?:код|code|пароль|password|otp|pin|пин)\b|\b(?:код|code|пароль|password|otp|pin|пин)\b(?:[^\d\n]|[•*#]+\s*\d+){0,60}?(?<![•*#])(?<![•*#]\s)\b(\d{4,8})\b)"""

    private fun context(text: String, pattern: String = "($branchPattern)"): TriggerEventContext {
        val groups = TemplateVariableEngine.extractRegexGroups(pattern, text)
        return TriggerEventContext(
            sourceType = TriggerSourceType.NOTIFICATION,
            appName = "Telegram",
            title = "Сообщение",
            text = text,
            regexGroups = groups
        )
    }


    private val longUserPattern = """(?i)(?:(?<![•*#])(?<![•*#]\s)\b(\d{4,8})\b(?:[^\d\n]|[•*#]+\s*\d+){0,60}?\b(?:код|code|пароль|password|otp|pin|пин)\b|\b(?:код|code|пароль|password|otp|pin|пин)\b(?:[^\d\n]|[•*#]+\s*\d+){0,60}?(?<![•*#])(?<![•*#]\s)\b(\d{4,8})\b)"""

    @Test
    fun longUserRegexMatchesWhenTitleAndBodyAreSeparatedByNewline() {
        val input = "Код подтверждения:\nКод входа в Telegram: 482910"
        val groups = TemplateVariableEngine.extractRegexGroups("($longUserPattern)", input)
        assertEquals("482910", groups.regexValues().first())
    }

    @Test
    fun otpFallbackCrossesNewlineBetweenKeywordAndCode() {
        val groups = extractGroupsWithOtpFallback("\\b(\\d{4,8})\\b", "код", "Код\n739184")
        assertEquals("739184", groups.regexValues().first())
    }

    @Test
    fun otpFallbackCompensatesForBrokenUserRegex() {
        val groups = extractGroupsWithOtpFallback("(?<!bad", "код", "Код подтверждения: 482910")
        assertEquals("482910", groups.regexValues().first())
    }

    @Test
    fun codeBeforeKeywordUsesFirstAlternative() {
        val ctx = context("Ваш код 482910")
        assertEquals("482910", ctx.regexGroups.regexValues().first())
        assertEquals("482910", TemplateVariableEngine.render("{regex_1}", ctx))
    }

    @Test
    fun codeAfterKeywordUsesSecondAlternativeAndStillBecomesRegexOne() {
        val ctx = context("Код подтверждения: 482910")
        assertEquals("482910", ctx.regexGroups.regexValues().first())
        assertEquals("482910", TemplateVariableEngine.render("{regex_1}", ctx))
    }

    @Test
    fun outerWrapperGroupIsNotTreatedAsCode() {
        val ctx = context("Код: 482910")
        // Внешняя скобка не должна попадать в {regex_1}: там должен быть только код.
        assertEquals("482910", TemplateVariableEngine.render("{regex_1}", ctx))
    }

    @Test
    fun copyActionAppearsForSecondAlternative() {
        val ctx = context("Код подтверждения: 482910")
        val visual = IslandVisualConfig(
            actionMode = CustomActionType.COPY_REGEX_GROUP_1,
            smallIslandTextTemplate = "{regex_1}",
            bigRightTitleTemplate = "{regex_1}"
        )
        assertEquals("482910", visual.compactCode(ctx))
        assertNotNull(visual.compactCode(ctx))
        assertTrue(visual.usesCodeActionPair(ctx))
    }
}
