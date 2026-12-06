package com.hyperos.islandstudio

/**
 * Результат проверки одного регулярного выражения. Используется и движком,
 * и живым тестером на вкладке «Триггер», чтобы пользователь видел, почему
 * выражение было пропущено.
 */
internal enum class RegexFilterStatus {
    MATCHED,
    NO_MATCH,
    INVALID,
    NOT_EVALUATED,
    SKIPPED_NO_KEYWORDS,
    SKIPPED_STOP_WORD
}

internal data class RegexFilterOutcome(
    val filter: IslandRegexFilter,
    val status: RegexFilterStatus,
    val groups: List<String> = emptyList(),
    val reason: String = ""
)

internal data class RegexPipelineResult(
    val groups: List<String> = emptyList(),
    val matchedFilter: IslandRegexFilter? = null,
    val outcomes: List<RegexFilterOutcome> = emptyList(),
    val generalRejection: String? = null
) {
    val matched: Boolean get() = matchedFilter != null
}

internal const val LEGACY_REGEX_FILTER_ID = "legacy-regex"

private fun String.words(): List<String> =
    split(',').map { it.trim().lowercase(java.util.Locale.ROOT) }.filter(String::isNotEmpty)

/**
 * Единый конвейер: общие стоп-слова и слова, затем выражения по порядку.
 * Первое совпадение выигрывает; его группы становятся {regex_1}, {regex_2}.
 */
internal fun evaluateRegexPipeline(
    trigger: TriggerConditionConfig,
    combinedText: String
): RegexPipelineResult {
    val lowerText = combinedText.lowercase(java.util.Locale.ROOT)
    val notification = trigger.sourceType == TriggerSourceType.NOTIFICATION
    if (notification && trigger.applyGeneralStopWords && trigger.spoilerBlockedWords.isNotBlank()) {
        val blocked = trigger.spoilerBlockedWords.words().firstOrNull { lowerText.contains(it) }
        if (blocked != null) {
            return RegexPipelineResult(generalRejection = "${tr("Общее стоп-слово")}: $blocked")
        }
    }
    if (notification && trigger.applyGeneralKeywords && trigger.keywordContains.isNotBlank()) {
        val keywords = trigger.keywordContains.words()
        if (keywords.none { lowerText.contains(it) }) {
            return RegexPipelineResult(generalRejection = tr("Нет общих слов в уведомлении"))
        }
    }

    val filters = trigger.effectiveRegexFilters
    if (filters.isEmpty()) return RegexPipelineResult()
    val legacyKeywords = trigger.keywordContains.takeIf { trigger.applyGeneralKeywords }.orEmpty()

    val outcomes = ArrayList<RegexFilterOutcome>(filters.size)
    fun match(index: Int, groups: List<String>, reason: String): RegexPipelineResult {
        val filter = filters[index]
        val outcome = RegexFilterOutcome(filter, RegexFilterStatus.MATCHED, groups, tr(reason))
        if (index < outcomes.size) {
            outcomes[index] = outcome
        } else {
            outcomes += outcome
            for (later in filters.drop(index + 1)) {
                outcomes += RegexFilterOutcome(later, RegexFilterStatus.NOT_EVALUATED,
                    reason = tr("Пропущен: уже есть совпадение"))
            }
        }
        return RegexPipelineResult(groups, filter, outcomes)
    }

    filters.forEachIndexed { index, filter ->
        if (filter.keywordContains.isNotBlank()) {
            val keywords = filter.keywordContains.words()
            if (keywords.isNotEmpty() && keywords.none { lowerText.contains(it) }) {
                outcomes += RegexFilterOutcome(filter, RegexFilterStatus.SKIPPED_NO_KEYWORDS,
                    reason = tr("Пропущен: нет ключевых слов"))
                return@forEachIndexed
            }
        }
        if (filter.spoilerBlockedWords.isNotBlank()) {
            val blocked = filter.spoilerBlockedWords.words().firstOrNull { lowerText.contains(it) }
            if (blocked != null) {
                outcomes += RegexFilterOutcome(filter, RegexFilterStatus.SKIPPED_STOP_WORD,
                    reason = "${tr("Пропущен: стоп-слово")} «$blocked»")
                return@forEachIndexed
            }
        }
        val groups = TemplateVariableEngine.extractRegexGroups(filter.pattern, combinedText)
        if (groups.isNotEmpty()) {
            if (notification && filter.id == LEGACY_REGEX_FILTER_ID) {
                val resolved = extractGroupsWithOtpFallback(filter.pattern, legacyKeywords, combinedText, groups)
                if (resolved != groups) return match(index, resolved, "Совпадение (встроенный разбор кода)")
            }
            return match(index, groups, "Совпадение")
        }
        val error = TemplateVariableEngine.regexError(filter.pattern)
        outcomes += when {
            filter.pattern.isBlank() -> RegexFilterOutcome(filter, RegexFilterStatus.INVALID,
                reason = tr("Выражение пустое"))
            error != null -> RegexFilterOutcome(filter, RegexFilterStatus.INVALID,
                reason = "${tr("Ошибка regex")}: $error")
            else -> RegexFilterOutcome(filter, RegexFilterStatus.NO_MATCH,
                reason = tr("Нет совпадения"))
        }
    }

    // Retain the OTP fallback for migrated notification rules only.
    if (notification) {
        val index = outcomes.indexOfFirst {
            it.filter.id == LEGACY_REGEX_FILTER_ID && it.filter.pattern.isNotBlank() &&
                it.status in listOf(RegexFilterStatus.NO_MATCH, RegexFilterStatus.INVALID)
        }
        if (index >= 0) {
            val legacy = filters[index]
            val code = extractGroupsWithOtpFallback(legacy.pattern, legacyKeywords, combinedText, emptyList())
            if (code.isNotEmpty()) return match(index, code, "Совпадение (встроенный разбор кода)")
        }
    }

    return RegexPipelineResult(outcomes = outcomes)
}
