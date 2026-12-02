package com.hyperos.islandstudio

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

/** Interface language. SYSTEM follows the device; unknown saved values fall back to it. */
enum class AppLanguage(val persisted: String) {
    SYSTEM("system"), RUSSIAN("ru"), ENGLISH("en");
    val label: String get() = when (this) {
        SYSTEM -> "Системный язык"
        RUSSIAN -> "Русский"
        ENGLISH -> "English"
    }
    val locale: Locale? get() = when (this) {
        SYSTEM -> null
        RUSSIAN -> Locale.forLanguageTag("ru")
        ENGLISH -> Locale.forLanguageTag("en")
    }
}

internal val LocalAppLanguage = staticCompositionLocalOf { Locale.ENGLISH }

/** Every Android context (activities, services, application) honours the in-app choice. */
internal class LocalizedContext(base: Context) : android.content.ContextWrapper(base) {
    override fun getResources(): android.content.res.Resources {
        val locale = selectedLocale(baseContext)
        val config = android.content.res.Configuration(baseContext.resources.configuration)
        config.setLocales(LocaleList(locale))
        return baseContext.createConfigurationContext(config).resources
    }
}

/**
 * UI strings are authored in Russian inside Compose. [t] swaps them for English
 * at render time, so rules already saved by users keep their original templates.
 * Add a full `values-ru` translation here when strings move to resources.
 */
internal object IslandText {
    fun t(text: String, locale: Locale): String {
        if (!locale.language.startsWith("en") || text.isEmpty()) return text
        return rulesTabEnglishUi[text] ?: islandEnglishUi[text] ?: islandEnglishTokenUi[text]
            ?: islandRedesignEnglishUi[text] ?: studioEditorEnglishUi[text] ?: text
    }
}

/** Locale used by background code and by the Compose Text bridge. */
@Volatile internal var activeAppLocale: Locale = Locale.getDefault()

internal fun tr(text: String): String = IslandText.t(text, activeAppLocale)

internal fun refreshActiveLocale(context: Context) {
    activeAppLocale = selectedLocale(context)
}

internal fun appLanguage(context: Context): AppLanguage {
    val tag = context.getSharedPreferences(ISLAND_PREFS_NAME, Context.MODE_PRIVATE)
        .getString("app_language", AppLanguage.SYSTEM.persisted).orEmpty()
    return AppLanguage.entries.firstOrNull { it.persisted == tag } ?: AppLanguage.SYSTEM
}

/** Locale used by Compose and application context for the selected language. */
internal fun selectedLocale(context: Context): Locale {
    val chosen = appLanguage(context).locale
    val system = context.resources.configuration.locales.takeIf { !it.isEmpty }?.get(0)
        ?: Locale.getDefault()
    return chosen ?: system
}

/** Persist the choice and recreate the process so manifest labels and services refresh too. */
internal fun applyAppLanguage(context: Context, language: AppLanguage) {
    IslandPreferences.change(context, IslandPreferences.settings.value.copy(language = language))
    activeAppLocale = language.locale ?: context.resources.configuration.locales.takeIf { !it.isEmpty }?.get(0)
        ?: Locale.getDefault()
    (context as? android.app.Activity)?.recreate()
}
