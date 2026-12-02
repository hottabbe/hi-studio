package com.hyperos.islandstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class IslandLocalizationTest {
    @Test fun coreScreensHaveEnglishLabels() {
        for (russian in listOf("Правила", "Логи", "Система", "Мои острова", "Новое правило",
            "Настройка правила", "Язык приложения", "Экспорт настроек", "Импорт настроек",
            "Скрывать уведомление на экране блокировки", "Тест острова")) {
            val english = islandEnglishUi[russian]
            assertTrue("Missing translation: $russian", !english.isNullOrBlank())
            assertFalse("Still Russian: $russian", english!!.any { it in "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя" })
        }
    }

    @Test fun runtimeTranslationFollowsSelectedLocale() {
        val previous = activeAppLocale
        try {
            activeAppLocale = Locale.ENGLISH
            assertEquals("My islands", tr("Мои острова"))
            assertEquals("user text", tr("user text"))
            activeAppLocale = Locale.forLanguageTag("ru")
            assertEquals("Мои острова", tr("Мои острова"))
        } finally {
            activeAppLocale = previous
        }
    }
}
