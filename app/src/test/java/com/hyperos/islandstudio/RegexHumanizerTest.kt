package com.hyperos.islandstudio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Подписи карточек регулярных выражений. Проверяем простые шаблоны,
 * реальные объединённые фильтры HI Studio, lookaround-исключения,
 * валюту, невалидный синтаксис и английский язык.
 */
class RegexHumanizerTest {

    private val ru = Locale.forLanguageTag("ru")

    @Test
    fun digitRangeBecomesNumberDescription() {
        assertEquals(
            "Число из 4–8 цифр",
            RegexHumanizer.summarize("""\b(\d{4,8})\b""", ru)
        )
    }

    @Test
    fun sixDigitsBecomeCodeDescription() {
        assertEquals(
            "Код из 6 цифр",
            RegexHumanizer.summarize("""\b(\d{6})\b""", ru)
        )
    }

    @Test
    fun keywordsBeforeDigitsBecomeAfterContext() {
        assertEquals(
            "4–6 цифр после «код, code, otp…»",
            RegexHumanizer.summarize("""(?:код|code|otp|пароль)\D*(\d{4,6})""", ru)
        )
    }

    @Test
    fun orderKeywordTurnsDigitsIntoNumber() {
        assertEquals(
            "Номер после «заказ»",
            RegexHumanizer.summarize("""(?i)заказ\s*#?(\d+)""", ru)
        )
    }

    @Test
    fun currencySuffixBecomesAmount() {
        assertEquals(
            "Сумма в рублях",
            RegexHumanizer.summarize("""(\d+(?:[.,]\d{1,2})?)\s*(?:₽|руб)""", ru)
        )
    }

    @Test
    fun lookaroundsBecomeExclusionNote() {
        assertEquals(
            "Число из 4–8 цифр (с исключениями)",
            RegexHumanizer.summarize("""(?<!\d)(\d{4,8})(?!\d)""", ru)
        )
    }

    @Test
    fun separatorDigitsAreDescribedWithTotalLength() {
        assertEquals(
            "6 цифр через пробел или дефис",
            RegexHumanizer.summarize("""(\d{3}[\s-]\d{3})""", ru)
        )
    }

    @Test
    fun latinAndCyrillicLetterClassesBecomeLetterCounts() {
        assertEquals(
            "2–4 буквы",
            RegexHumanizer.summarize("""([A-Za-z]{2,4})""", ru)
        )
        assertEquals(
            "3–5 букв",
            RegexHumanizer.summarize("""([а-яА-Я]{3,5})""", ru)
        )
    }

    @Test
    fun wordAndDigitClassesBecomeCounts() {
        assertEquals(
            "Слово из 4–8 символов",
            RegexHumanizer.summarize("""(\w{4,8})""", ru)
        )
        assertEquals(
            "Число из 3 цифр",
            RegexHumanizer.summarize("""([0-9]{3})""", ru)
        )
    }

    @Test
    fun mixedLettersAndDigitsAreCombined() {
        assertEquals(
            "2 буквы и 4 цифры",
            RegexHumanizer.summarize("""([A-Z]{2}\d{4})""", ru)
        )
    }

    @Test
    fun wordAlternationBecomesWords() {
        assertEquals(
            "Слова «доставка, курьер»",
            RegexHumanizer.summarize("""(?i)^(доставка|курьер)$""", ru)
        )
    }

    @Test
    fun exclamationOnlyAndEmptyPatternsAreSafe() {
        assertTrue(RegexHumanizer.summarize("^^$$", ru).isNotBlank())
        assertEquals("Без выражения", RegexHumanizer.summarize("   ", ru))
    }

    @Test
    fun invalidSyntaxFallsBackWithoutThrowing() {
        assertEquals(
            "Некорректное выражение",
            RegexHumanizer.summarize("""(?<bad""", ru)
        )
        assertEquals(
            "Некорректное выражение",
            RegexHumanizer.summarize("""[a-""", ru)
        )
    }

    @Test
    fun oversizedPatternIsBounded() {
        assertEquals(
            "Слишком сложное выражение",
            RegexHumanizer.summarize("a".repeat(9_000), ru)
        )
    }

    @Test
    fun englishSummaryUsesTranslatedKeywords() {
        assertEquals(
            "4–6 digits after “code, otp”",
            RegexHumanizer.summarize("""(?:код|otp)\D*(\d{4,6})""", Locale.ENGLISH)
        )
    }

    @Test
    fun mergedConfigPatternsProduceReadableHumanTitles() {
        val patterns = mergedConfigPatterns()
        assertEquals("Expected nine merged OTP expressions", 9, patterns.size)

        val summaries = patterns.map { RegexHumanizer.summarize(it, ru) }
        summaries.forEachIndexed { index, summary ->
            assertTrue("Blank summary for pattern $index", summary.isNotBlank())
            assertFalse("Raw regex leaked at $index: $summary", summary.contains("(?"))
            assertFalse("Raw class leaked at $index: $summary", summary.contains("[^"))
            assertTrue("Too long at $index: $summary", summary.length <= 120)
        }

        assertTrue(summaries[0].contains("4–8 цифр"))
        assertTrue(summaries[0].contains("после"))
        assertTrue(summaries[1].contains("4–8 цифр"))
        assertTrue(summaries[1].contains("перед"))
        assertTrue(summaries[2].contains("4–8 цифр"))
        assertTrue(summaries[3].contains("4–8 цифр"))
        assertTrue(summaries[3].contains("код"))
        assertTrue(summaries[4].contains("6 цифр"))
        assertTrue(summaries[4].contains("дефис"))
        assertTrue(summaries[5].contains("6 цифр"))
        assertTrue(summaries[6].contains("4–8 цифр"))
        assertTrue(summaries[7].contains("4–8 цифр"))
        assertTrue(summaries[8].contains("4–8 цифр"))
    }

    private fun mergedConfigPatterns(): List<String> {
        val candidates = listOf(
            File("docs/hi-studio-merged-config.json"),
            File("../docs/hi-studio-merged-config.json"),
            File("../../docs/hi-studio-merged-config.json")
        )
        val file = candidates.firstOrNull(File::isFile)
            ?: error("hi-studio-merged-config.json not found from ${File(".").absolutePath}")
        val rules = JSONObject(file.readText()).getJSONArray("rules")
        val filters = rules.getJSONObject(0).getJSONObject("trigger").getJSONArray("regexFilters")
        return (0 until filters.length()).map { filters.getJSONObject(it).getString("pattern") }
    }
}
