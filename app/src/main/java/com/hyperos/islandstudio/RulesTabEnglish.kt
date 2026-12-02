package com.hyperos.islandstudio

/**
 * English strings for the redesigned Rules tab.
 *
 * Kept out of IslandEnglish.kt so the tab can evolve independently; IslandText
 * falls back to this map before the shared dictionary.
 */
internal val rulesTabEnglishUi: Map<String, String> = mapOf(
    "Готовые шаблоны" to "Templates",
    "Начните с готового шаблона или создайте пустое правило." to
        "Start from a template or create a blank rule.",
    "Пустое правило" to "Blank rule",
    "Изменить" to "Edit",
    "Дублировать" to "Duplicate",
    "Тест" to "Test",
    "Запустить таймер" to "Start timer",
    "Действия с правилом" to "Rule actions",
    "Удалить правило?" to "Delete rule?",
    "Пока нет правил" to "No rules yet",
    "Создайте первое правило — выберите событие и настройте оформление." to
        "Create your first rule — choose an event and customize its appearance."
)

private fun rulesTabUsesEnglish(): Boolean = activeAppLocale.language.startsWith("en")

internal fun rulesTabEnabledSummary(enabled: Int, total: Int): String =
    if (rulesTabUsesEnglish()) "$enabled of $total enabled · set up the event and appearance"
    else "Включено $enabled из $total · настройте событие и оформление"

internal fun rulesTabDeleteMessage(name: String): String =
    if (rulesTabUsesEnglish()) "“$name” will be deleted permanently."
    else "«$name» будет удалено без возможности отмены."

internal fun rulesTabActionsFor(name: String): String =
    if (rulesTabUsesEnglish()) "Actions for $name"
    else "Действия: $name"
