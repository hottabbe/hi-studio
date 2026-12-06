package com.hyperos.islandstudio

import java.util.Locale
import java.util.regex.Pattern

/**
 * Лёгкий автономный анализатор регулярных выражений для человекочитаемых названий.
 *
 * Движок не выполняет regex и не зависит от Android. Он строит компактное AST
 * (последовательности, альтернативы, группы, классы, квантификаторы), находит
 * главную цель (группу захвата или значимый атом) и контекст (слова-якоря,
 * валюту, lookaround-исключения). Сложность ограничена длиной шаблона, глубиной
 * вложенности и размером списков, поэтому подпись можно строить прямо в UI.
 * Сами совпадения по-прежнему считает java.util.regex в TemplateVariableEngine.
 */
internal object RegexHumanizer {

    /** Выше этого предела шаблон считаем слишком большим для подписи в UI. */
    private const val MAX_PATTERN_LENGTH = 8_192

    /** Небольшой LRU: список карточек перерисовывается часто, а шаблоны редко меняются. */
    private val summaryCache = object : LinkedHashMap<SummaryKey, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SummaryKey, String>): Boolean =
            size > 64
    }

    fun summarize(pattern: String, locale: Locale = activeAppLocale): String {
        val english = locale.language.startsWith("en")
        if (pattern.isBlank()) return pick(english, "Без выражения", "No expression")
        if (pattern.length > MAX_PATTERN_LENGTH) {
            return pick(english, "Слишком сложное выражение", "Pattern is too complex")
        }
        val key = SummaryKey(pattern, english)
        synchronized(summaryCache) {
            summaryCache[key]?.let { return it }
        }
        val summary = summarizeUncached(pattern, english)
        synchronized(summaryCache) {
            summaryCache[key] = summary
        }
        return summary
    }

    private fun summarizeUncached(pattern: String, english: Boolean): String {
        if (!isValid(pattern)) {
            return pick(english, "Некорректное выражение", "Invalid expression")
        }
        val ast = runCatching { RegexAstParser(pattern).parse() }.getOrNull()
            ?: return pick(english, "Сложный шаблон", "Complex pattern")
        return runCatching { RegexSemanticSummary(ast, english).build() }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
            ?: pick(english, "Сложный шаблон", "Complex pattern")
    }

    private data class SummaryKey(val pattern: String, val english: Boolean)

    private fun isValid(pattern: String): Boolean =
        runCatching { Pattern.compile(pattern) }.isSuccess

    private fun pick(english: Boolean, russian: String, englishText: String): String =
        if (english) englishText else russian
}

private sealed interface RegexAst {
    val start: Int
    val end: Int
}

private data class RegexSequence(
    val items: List<RegexAst>,
    override val start: Int,
    override val end: Int
) : RegexAst

private data class RegexAlternation(
    val branches: List<RegexAst>,
    override val start: Int,
    override val end: Int
) : RegexAst

private enum class RegexGroupKind {
    CAPTURE,
    NON_CAPTURE,
    LOOK_AHEAD,
    NEG_LOOK_AHEAD,
    LOOK_BEHIND,
    NEG_LOOK_BEHIND,
    ATOMIC
}

private fun RegexGroupKind.isLookaround(): Boolean = when (this) {
    RegexGroupKind.LOOK_AHEAD,
    RegexGroupKind.NEG_LOOK_AHEAD,
    RegexGroupKind.LOOK_BEHIND,
    RegexGroupKind.NEG_LOOK_BEHIND -> true
    else -> false
}

private data class RegexGroup(
    val kind: RegexGroupKind,
    val child: RegexAst,
    override val start: Int,
    override val end: Int
) : RegexAst

private data class RegexLiteral(
    val text: String,
    override val start: Int,
    override val end: Int
) : RegexAst

private data class RegexCharClass(
    val raw: String,
    val negated: Boolean,
    override val start: Int,
    override val end: Int
) : RegexAst

private data class RegexEscapeClass(
    val code: Char,
    override val start: Int,
    override val end: Int
) : RegexAst

private data class RegexAny(override val start: Int, override val end: Int) : RegexAst

private data class RegexAnchor(
    val symbol: Char,
    override val start: Int,
    override val end: Int
) : RegexAst

private data class RegexQuantified(
    val node: RegexAst,
    val min: Int,
    val max: Int?,
    override val start: Int,
    override val end: Int
) : RegexAst

private data class RegexFlag(override val start: Int, override val end: Int) : RegexAst

private data class RegexBackReference(override val start: Int, override val end: Int) : RegexAst

/**
 * Рекурсивный разборщик. Он намеренно не валидирует regex (это делает
 * Pattern.compile до вызова), а только раскладывает синтаксис на узлы.
 */
private class RegexAstParser(private val source: String) {
    private var position = 0
    private var order = 0
    private var depth = 0

    fun parse(): RegexAst = parseAlternation()

    private fun parseAlternation(): RegexAst {
        val branches = mutableListOf<RegexAst>()
        branches += parseSequence()
        while (peek() == '|') {
            position++
            branches += parseSequence()
        }
        if (branches.size == 1) return branches.first()
        val start = branches.minOfOrNull { it.start } ?: order
        val end = branches.maxOfOrNull { it.end } ?: order
        return RegexAlternation(branches, start, end)
    }

    private fun parseSequence(): RegexAst {
        val items = mutableListOf<RegexAst>()
        while (position < source.length) {
            val c = source[position]
            if (c == ')' || c == '|') break
            items += parseAtom()
        }
        val start = items.firstOrNull()?.start ?: order
        val end = items.lastOrNull()?.end ?: order
        return if (items.size == 1) items.first() else RegexSequence(items, start, end)
    }

    private fun parseAtom(): RegexAst {
        if (position >= source.length) return RegexLiteral("", order, order)
        val start = order++
        val atom = when (val c = source[position]) {
            '(' -> parseGroup(start)
            '[' -> parseCharClass(start)
            '\\' -> parseEscape(start)
            '.' -> {
                position++
                RegexAny(start, order)
            }
            '^', '$' -> {
                position++
                RegexAnchor(c, start, order)
            }
            else -> parseLiteral(start)
        }
        return parseQuantifier(atom)
    }

    private fun parseLiteral(start: Int): RegexAst {
        val text = StringBuilder()
        while (position < source.length) {
            val c = source[position]
            if (c == ')' || c == '|' || c == '(' || c == '[' || c == '\\' ||
                c == '.' || c == '^' || c == '$' || c == '*' || c == '+' || c == '?' ||
                c == '{') break
            text.append(c)
            position++
        }
        if (text.isEmpty()) {
            text.append(source[position])
            position++
        }
        return RegexLiteral(text.toString(), start, order)
    }

    private fun parseQuantifier(atom: RegexAst): RegexAst {
        if (position >= source.length) return atom
        val min: Int
        val max: Int?
        when (source[position]) {
            '*' -> {
                min = 0
                max = null
                position++
            }
            '+' -> {
                min = 1
                max = null
                position++
            }
            '?' -> {
                min = 0
                max = 1
                position++
            }
            '{' -> {
                val quantifier = tryBraceQuantifier() ?: return atom
                min = quantifier.first
                max = quantifier.second
            }
            else -> return atom
        }
        if (position < source.length) {
            val suffix = source[position]
            if (suffix == '?' || suffix == '+') position++
        }
        return RegexQuantified(atom, min, max, atom.start, order)
    }

    private fun tryBraceQuantifier(): Pair<Int, Int?>? {
        val saved = position
        position++
        val min = readInt() ?: run {
            position = saved
            return null
        }
        var max: Int? = min
        when {
            peek() == '}' -> Unit
            peek() == ',' -> {
                position++
                max = if (peek() == '}') null else readInt() ?: run {
                    position = saved
                    return null
                }
            }
            else -> {
                position = saved
                return null
            }
        }
        if (peek() != '}') {
            position = saved
            return null
        }
        position++
        return min to max
    }

    private fun readInt(): Int? {
        val start = position
        while (position < source.length && source[position].isDigit()) position++
        if (position == start) return null
        return source.substring(start, position).toIntOrNull()?.coerceAtMost(1_000_000)
    }

    private fun parseGroup(start: Int): RegexAst {
        position++ // (
        var kind = RegexGroupKind.CAPTURE
        if (peek() == '?') {
            position++
            kind = when {
                peek() == ':' -> {
                    position++
                    RegexGroupKind.NON_CAPTURE
                }
                peek() == '=' -> {
                    position++
                    RegexGroupKind.LOOK_AHEAD
                }
                peek() == '!' -> {
                    position++
                    RegexGroupKind.NEG_LOOK_AHEAD
                }
                startsWith("<=") -> {
                    position += 2
                    RegexGroupKind.LOOK_BEHIND
                }
                startsWith("<!") -> {
                    position += 2
                    RegexGroupKind.NEG_LOOK_BEHIND
                }
                peek() == '>' -> {
                    position++
                    RegexGroupKind.ATOMIC
                }
                peek() == '#' -> {
                    while (position < source.length && source[position] != ')') position++
                    if (position < source.length) position++
                    return RegexFlag(start, order)
                }
                peek() == 'P' && source.getOrNull(position + 1) == '<' -> {
                    position += 2
                    skipName()
                    RegexGroupKind.CAPTURE
                }
                peek() == '<' -> {
                    position++
                    skipName()
                    RegexGroupKind.CAPTURE
                }
                else -> {
                    while (position < source.length && source[position] != ':' && source[position] != ')') {
                        position++
                    }
                    if (peek() == ':') {
                        position++
                        RegexGroupKind.NON_CAPTURE
                    } else {
                        if (peek() == ')') position++
                        return RegexFlag(start, order)
                    }
                }
            }
        }
        if (depth >= MAX_GROUP_DEPTH) error("regex hierarchy is too deep")
        depth++
        val child = try {
            parseAlternation()
        } finally {
            depth--
        }
        if (peek() == ')') position++
        return RegexGroup(kind, child, start, order)
    }

    private fun skipName() {
        while (position < source.length && source[position] != '>') position++
        if (position < source.length) position++
    }

    private fun parseCharClass(start: Int): RegexAst {
        position++ // [
        val raw = StringBuilder()
        var negated = false
        if (peek() == '^') {
            negated = true
            position++
        }
        var first = true
        while (position < source.length) {
            val c = source[position]
            if (c == '\\' && position + 1 < source.length) {
                raw.append(c).append(source[position + 1])
                position += 2
                first = false
                continue
            }
            if (c == ']' && !first) {
                position++
                break
            }
            raw.append(c)
            position++
            first = false
        }
        return RegexCharClass(raw.toString(), negated, start, order)
    }

    private fun parseEscape(start: Int): RegexAst {
        position++ // backslash
        if (position >= source.length) return RegexLiteral("\\", start, order)
        val code = source[position++]
        return when (code) {
            'd', 'D', 'w', 'W', 's', 'S', 'h', 'H', 'v', 'V' ->
                RegexEscapeClass(code, start, order)
            'b', 'B', 'A', 'z', 'Z', 'G' -> RegexAnchor(code, start, order)
            'Q' -> {
                val text = StringBuilder()
                while (position < source.length) {
                    if (source[position] == '\\' && source.getOrNull(position + 1) == 'E') {
                        position += 2
                        break
                    }
                    text.append(source[position++])
                }
                RegexLiteral(text.toString(), start, order)
            }
            'E' -> RegexLiteral("", start, order)
            'p', 'P' -> {
                if (peek() == '{') {
                    while (position < source.length && source[position] != '}') position++
                    if (position < source.length) position++
                }
                RegexEscapeClass('p', start, order)
            }
            'n' -> RegexLiteral("\n", start, order)
            't' -> RegexLiteral("\t", start, order)
            'r' -> RegexLiteral("\r", start, order)
            'f' -> RegexLiteral("\u000C", start, order)
            'x' -> {
                val value = readHex(2)
                if (value != null) RegexLiteral(value.toChar().toString(), start, order)
                else RegexLiteral("\\x", start, order)
            }
            'u' -> {
                val value = readHex(4)
                if (value != null) RegexLiteral(value.toChar().toString(), start, order)
                else RegexLiteral("\\u", start, order)
            }
            in '0'..'9' -> {
                while (position < source.length && source[position].isDigit()) position++
                RegexBackReference(start, order)
            }
            else -> RegexLiteral(code.toString(), start, order)
        }
    }

    private fun readHex(maxDigits: Int): Int? {
        val start = position
        var value = 0
        var count = 0
        while (count < maxDigits && position < source.length) {
            val digit = source[position].digitToIntOrNull(16) ?: break
            value = value * 16 + digit
            position++
            count++
        }
        return if (count == maxDigits) value else {
            position = start
            null
        }
    }

    private fun peek(): Char? = source.getOrNull(position)

    private fun startsWith(text: String): Boolean = source.startsWith(text, position)

    private companion object {
        const val MAX_GROUP_DEPTH = 128
    }
}

private enum class TargetKind {
    DIGITS,
    DECIMAL,
    LETTERS,
    WORD_CHARS,
    WORDS,
    ANY,
    MIXED,
    OTHER
}

private data class TargetInfo(
    val kind: TargetKind,
    val ru: String,
    val en: String,
    val digitMin: Int? = null,
    val digitMax: Int? = null,
    val exactDigits: Int? = null,
    val hasStructure: Boolean = false,
    val words: List<String> = emptyList()
)

private data class DigitCount(val min: Int, val max: Int?)

private data class Target(val node: RegexAst, val path: List<RegexAst>)

private data class AnchorWord(val word: String, val start: Int, val end: Int)

private data class ContextInfo(
    val words: List<String>,
    val rank: Int,
    val before: Int,
    val after: Int
)

private enum class Currency {
    RUBLE,
    DOLLAR,
    EURO,
    POUND,
    HRYVNIA,
    TENGE,
    YEN,
    MIXED,
    OTHER
}

private class RegexSemanticSummary(
    private val root: RegexAst,
    private val english: Boolean
) {
    fun build(): String {
        val target = selectTarget()
        val info = describeTarget(target.node)
        val currency = when (info.kind) {
            TargetKind.DIGITS, TargetKind.DECIMAL -> detectCurrency(target)
            else -> null
        }
        val context = collectContext(target)
        val phrase = if (currency != null) {
            amountPhrase(currency)
        } else {
            composeTargetPhrase(info, context)
        }
        return applyExceptions(phrase, info, context, currency)
    }

    // ---- Выбор цели -------------------------------------------------------

    private fun selectTarget(): Target {
        val captures = mutableListOf<Target>()
        collectCaptures(root, emptyList(), captures)
        if (captures.isNotEmpty()) return bestTarget(captures)
        val atoms = mutableListOf<Target>()
        collectAtoms(root, emptyList(), atoms)
        if (atoms.isNotEmpty()) return bestTarget(atoms)
        return Target(root, listOf(root))
    }

    private fun bestTarget(targets: List<Target>): Target = targets.sortedWith(
        compareByDescending<Target> { targetScore(it.node) }
            .thenByDescending { it.path.size }
            .thenBy { it.node.start }
    ).first()

    private fun collectCaptures(
        node: RegexAst,
        path: List<RegexAst>,
        out: MutableList<Target>
    ) {
        val next = path + node
        when (node) {
            is RegexGroup -> {
                if (node.kind.isLookaround()) return
                if (node.kind == RegexGroupKind.CAPTURE) out += Target(node, next)
                collectCaptures(node.child, next, out)
            }
            is RegexSequence -> node.items.forEach { collectCaptures(it, next, out) }
            is RegexAlternation -> node.branches.forEach { collectCaptures(it, next, out) }
            is RegexQuantified -> collectCaptures(node.node, next, out)
            else -> Unit
        }
    }

    private fun collectAtoms(
        node: RegexAst,
        path: List<RegexAst>,
        out: MutableList<Target>
    ) {
        val next = path + node
        when (node) {
            is RegexGroup -> if (!node.kind.isLookaround()) collectAtoms(node.child, next, out)
            is RegexSequence -> {
                if (separatorPhrase(node) != null) out += Target(node, next)
                node.items.forEach { collectAtoms(it, next, out) }
            }
            is RegexAlternation -> {
                if (wordsIn(node).isNotEmpty()) out += Target(node, next)
                node.branches.forEach { collectAtoms(it, next, out) }
            }
            is RegexQuantified -> {
                if (digitInfo(node) != null || letterInfo(node) != null ||
                    wordCharInfo(node) != null
                ) {
                    out += Target(node, next)
                }
                collectAtoms(node.node, next, out)
            }
            is RegexEscapeClass, is RegexCharClass -> {
                if (digitInfo(node) != null || letterInfo(node) != null ||
                    wordCharInfo(node) != null
                ) {
                    out += Target(node, next)
                }
            }
            is RegexLiteral -> if (wordsIn(node).isNotEmpty()) out += Target(node, next)
            else -> Unit
        }
    }

    private fun targetScore(node: RegexAst): Int {
        val digits = countDigitAtoms(node)
        if (digits > 0) return 1_000 + digits * 100 + countFiniteQuantifiers(node) * 10
        val letters = countLetterAtoms(node)
        if (letters > 0) return 500 + letters * 20
        val wordChars = countWordCharAtoms(node)
        if (wordChars > 0) return 400 + wordChars * 20
        val words = wordsIn(node).size
        if (words > 0) return 300 + words * 5
        return 0
    }

    private fun countDigitAtoms(node: RegexAst): Int = when (node) {
        is RegexEscapeClass -> if (node.code == 'd') 1 else 0
        is RegexCharClass -> if (isDigitClass(node)) 1 else 0
        is RegexGroup -> if (node.kind.isLookaround()) 0 else countDigitAtoms(node.child)
        is RegexSequence -> node.items.sumOf(::countDigitAtoms)
        is RegexAlternation -> node.branches.maxOfOrNull(::countDigitAtoms) ?: 0
        is RegexQuantified -> countDigitAtoms(node.node)
        else -> 0
    }

    private fun countLetterAtoms(node: RegexAst): Int = when (node) {
        is RegexCharClass -> if (isLetterClass(node)) 1 else 0
        is RegexGroup -> if (node.kind.isLookaround()) 0 else countLetterAtoms(node.child)
        is RegexSequence -> node.items.sumOf(::countLetterAtoms)
        is RegexAlternation -> node.branches.maxOfOrNull(::countLetterAtoms) ?: 0
        is RegexQuantified -> countLetterAtoms(node.node)
        else -> 0
    }

    private fun countWordCharAtoms(node: RegexAst): Int = when (node) {
        is RegexEscapeClass -> if (node.code == 'w') 1 else 0
        is RegexCharClass -> if (isWordCharClass(node)) 1 else 0
        is RegexGroup -> if (node.kind.isLookaround()) 0 else countWordCharAtoms(node.child)
        is RegexSequence -> node.items.sumOf(::countWordCharAtoms)
        is RegexAlternation -> node.branches.maxOfOrNull(::countWordCharAtoms) ?: 0
        is RegexQuantified -> countWordCharAtoms(node.node)
        else -> 0
    }

    private fun countFiniteQuantifiers(node: RegexAst): Int = when (node) {
        is RegexGroup -> if (node.kind.isLookaround()) 0 else countFiniteQuantifiers(node.child)
        is RegexSequence -> node.items.sumOf(::countFiniteQuantifiers)
        is RegexAlternation -> node.branches.maxOfOrNull(::countFiniteQuantifiers) ?: 0
        is RegexQuantified ->
            (if (node.max != null && digitInfo(node) != null) 1 else 0) +
                countFiniteQuantifiers(node.node)
        else -> 0
    }

    // ---- Описание цели ---------------------------------------------------

    private fun describeTarget(node: RegexAst): TargetInfo {
        separatorPhrase(node)?.let { return it }
        digitInfo(node)?.let { count ->
            return TargetInfo(
                kind = TargetKind.DIGITS,
                ru = digitPhrase(count.min, count.max),
                en = digitPhraseEn(count.min, count.max),
                digitMin = count.min,
                digitMax = count.max,
                exactDigits = count.min.takeIf { it == count.max }
            )
        }
        if (hasDecimalShape(node)) {
            return TargetInfo(
                kind = TargetKind.DECIMAL,
                ru = "Число с десятичной частью",
                en = "Decimal number"
            )
        }
        letterInfo(node)?.let { count ->
            return TargetInfo(
                kind = TargetKind.LETTERS,
                ru = letterPhrase(count.min, count.max),
                en = letterPhraseEn(count.min, count.max),
                digitMin = count.min,
                digitMax = count.max,
                exactDigits = count.min.takeIf { it == count.max }
            )
        }
        wordCharInfo(node)?.let { count ->
            return TargetInfo(
                kind = TargetKind.WORD_CHARS,
                ru = charPhrase(count.min, count.max),
                en = charPhraseEn(count.min, count.max),
                digitMin = count.min,
                digitMax = count.max,
                exactDigits = count.min.takeIf { it == count.max }
            )
        }
        val words = wordsIn(node)
        if (words.isNotEmpty()) {
            return TargetInfo(
                kind = TargetKind.WORDS,
                ru = wordPhrase(words, english = false),
                en = wordPhrase(words, english = true),
                words = words
            )
        }
        if (containsAny(node)) {
            return TargetInfo(TargetKind.ANY, "Любой символ", "Any character")
        }
        val parts = collectParts(node)
        if (parts.size > 1) {
            return TargetInfo(
                kind = TargetKind.MIXED,
                ru = joinParts(parts, english = false),
                en = joinParts(parts, english = true)
            )
        }
        return TargetInfo(TargetKind.OTHER, "Сложный шаблон", "Complex pattern")
    }

    private fun separatorPhrase(node: RegexAst): TargetInfo? {
        val items = topLevelItems(node)
        val digitIndices = items.indices.filter { digitInfo(items[it]) != null }
        if (digitIndices.size != 2) return null
        if (digitIndices[1] != digitIndices[0] + 2) return null
        val separator = separatorWords(items[digitIndices[0] + 1]) ?: return null
        val first = digitInfo(items[digitIndices[0]]) ?: return null
        val second = digitInfo(items[digitIndices[1]]) ?: return null
        if (first.min != first.max || second.min != second.max) return null
        val total = first.min + second.min
        return TargetInfo(
            kind = TargetKind.DIGITS,
            ru = "$total ${digitsWord(total)} через ${separator.first}",
            en = "$total ${if (total == 1) "digit" else "digits"} separated by ${separator.second}",
            digitMin = total,
            digitMax = total,
            exactDigits = total,
            hasStructure = true
        )
    }

    private fun separatorWords(node: RegexAst): Pair<String, String>? = when (node) {
        is RegexCharClass -> {
            if (node.negated) null else {
                val raw = node.raw
                val space = raw.contains("\\s") || raw.any { it.isWhitespace() }
                val hyphen = raw.contains('-') || raw.contains('–')
                val dot = raw.contains('.')
                val comma = raw.contains(',')
                when {
                    space && hyphen -> "пробел или дефис" to "space or hyphen"
                    space -> "пробел" to "space"
                    hyphen -> "дефис" to "hyphen"
                    dot && comma -> "точку или запятую" to "dot or comma"
                    dot -> "точку" to "dot"
                    comma -> "запятую" to "comma"
                    raw.contains(":") -> "двоеточие" to "colon"
                    else -> null
                }
            }
        }
        is RegexLiteral -> when (node.text.trim()) {
            " " -> "пробел" to "space"
            "-", "–" -> "дефис" to "hyphen"
            "." -> "точку" to "dot"
            "," -> "запятую" to "comma"
            ":" -> "двоеточие" to "colon"
            else -> null
        }
        is RegexGroup -> if (node.kind.isLookaround()) null else separatorWords(node.child)
        is RegexQuantified -> separatorWords(node.node)
        else -> null
    }

    private fun hasDecimalShape(node: RegexAst): Boolean =
        countDigitAtoms(node) >= 2 && containsDecimalMark(node)

    private fun containsDecimalMark(node: RegexAst): Boolean = when (node) {
        is RegexCharClass ->
            !node.negated && (node.raw.contains(',') || node.raw.contains('.'))
        is RegexLiteral -> node.text.contains(',') || node.text.contains('.')
        is RegexGroup -> if (node.kind.isLookaround()) false else containsDecimalMark(node.child)
        is RegexSequence -> node.items.any(::containsDecimalMark)
        is RegexAlternation -> node.branches.any(::containsDecimalMark)
        is RegexQuantified -> containsDecimalMark(node.node)
        else -> false
    }

    private fun containsAny(node: RegexAst): Boolean = when (node) {
        is RegexAny -> true
        is RegexGroup -> if (node.kind.isLookaround()) false else containsAny(node.child)
        is RegexSequence -> node.items.any(::containsAny)
        is RegexAlternation -> node.branches.any(::containsAny)
        is RegexQuantified -> containsAny(node.node)
        else -> false
    }

    private fun collectParts(node: RegexAst): List<Pair<TargetKind, DigitCount>> {
        val out = mutableListOf<Pair<TargetKind, DigitCount>>()
        for (item in topLevelItems(node)) {
            if (isTransparent(item)) continue
            val digits = digitInfo(item)
            if (digits != null) {
                out += TargetKind.DIGITS to digits
            } else {
                letterInfo(item)?.let { out += TargetKind.LETTERS to it }
            }
        }
        return out
    }

    private fun joinParts(
        parts: List<Pair<TargetKind, DigitCount>>,
        english: Boolean
    ): String {
        val phrases = parts.take(3).map { (kind, count) ->
            when (kind) {
                TargetKind.DIGITS -> if (english) {
                    digitPhraseEn(count.min, count.max)
                } else {
                    digitPhrase(count.min, count.max)
                }
                else -> if (english) {
                    letterPhraseEn(count.min, count.max)
                } else {
                    letterPhrase(count.min, count.max)
                }
            }
        }
        if (phrases.isEmpty()) return if (english) "Complex pattern" else "Сложный шаблон"
        return if (english) {
            phrases.dropLast(1).joinToString(", ").let {
                if (it.isEmpty()) phrases.last() else "$it and ${phrases.last()}"
            }
        } else {
            phrases.dropLast(1).joinToString(", ").let {
                if (it.isEmpty()) phrases.last() else "$it и ${phrases.last()}"
            }
        }
    }

    // ---- Композиция подписи ---------------------------------------------

    private fun composeTargetPhrase(info: TargetInfo, context: ContextInfo): String {
        val phrase = targetPhrase(info, context)
        if (context.words.isEmpty()) return phrase
        val joined = joinedWords(context.words)
        return when {
            context.before > 0 && context.after == 0 ->
                pick("$phrase после «$joined»", "$phrase after “$joined”")
            context.after > 0 && context.before == 0 ->
                pick("$phrase перед «$joined»", "$phrase before “$joined”")
            else -> pick("$phrase рядом с «$joined»", "$phrase near “$joined”")
        }
    }

    private fun targetPhrase(info: TargetInfo, context: ContextInfo): String {
        if (info.kind == TargetKind.WORD_CHARS) {
            if (context.words.isNotEmpty()) return pick(info.ru, info.en)
            val exact = info.exactDigits
            return when {
                exact != null -> pick(
                    "Слово из $exact ${genitiveChars(exact)}",
                    if (exact == 1) "1-character word" else "$exact-character word"
                )
                info.digitMin == 0 -> pick("Слово", "Word")
                info.digitMax == null && (info.digitMin ?: 0) <= 1 -> pick("Слово", "Word")
                else -> pick("Слово из ${info.ru}", "Word of ${info.en}")
            }
        }
        if (info.kind != TargetKind.DIGITS) return pick(info.ru, info.en)
        if (context.rank == RANK_ORDER) {
            val exact = info.exactDigits
            return if (exact != null) {
                pick("Номер из $exact ${genitiveDigits(exact)}", "$exact-digit number")
            } else {
                pick("Номер", "Number")
            }
        }
        if (context.words.isNotEmpty() || info.hasStructure) return pick(info.ru, info.en)
        val exact = info.exactDigits
        return when {
            exact == 6 -> pick("Код из 6 цифр", "6-digit code")
            exact != null -> pick(
                "Число из $exact ${genitiveDigits(exact)}",
                "Number of $exact digits"
            )
            info.digitMin == 0 -> pick("Число", "Number")
            info.digitMax == null && (info.digitMin ?: 0) <= 1 -> pick("Число", "Number")
            info.digitMax == null -> pick(
                "Число из ${info.digitMin}+ цифр",
                "Number of ${info.digitMin}+ digits"
            )
            else -> pick("Число из ${info.ru}", "Number of ${info.en}")
        }
    }

    private fun applyExceptions(
        phrase: String,
        info: TargetInfo,
        context: ContextInfo,
        currency: Currency?
    ): String {
        if (currency != null || context.words.isNotEmpty()) return phrase
        if (info.kind != TargetKind.DIGITS && info.kind != TargetKind.DECIMAL) return phrase
        if (!hasLookaround(root)) return phrase
        return pick("$phrase (с исключениями)", "$phrase (with exclusions)")
    }

    private fun amountPhrase(currency: Currency): String = when (currency) {
        Currency.RUBLE -> pick("Сумма в рублях", "Amount in rubles")
        Currency.DOLLAR -> pick("Сумма в долларах", "Amount in dollars")
        Currency.EURO -> pick("Сумма в евро", "Amount in euros")
        Currency.POUND -> pick("Сумма в фунтах", "Amount in pounds")
        Currency.HRYVNIA -> pick("Сумма в гривнах", "Amount in hryvnias")
        Currency.TENGE -> pick("Сумма в тенге", "Amount in tenge")
        Currency.YEN -> pick("Сумма в юанях", "Amount in yuan")
        Currency.MIXED, Currency.OTHER -> pick("Денежная сумма", "Money amount")
    }

    private fun pick(russian: String, englishText: String): String =
        if (english) englishText else russian

    // ---- Контекст и валюта ----------------------------------------------

    private fun collectContext(target: Target): ContextInfo {
        val anchors = mutableListOf<AnchorWord>()
        collectAnchors(root, anchors)
        val filtered = anchors.filter { anchor ->
            !(anchor.start >= target.node.start && anchor.end <= target.node.end) &&
                !isNoiseWord(anchor.word) &&
                !isCurrencyWord(anchor.word)
        }
        if (filtered.isEmpty()) return ContextInfo(emptyList(), 0, 0, 0)
        val rank = filtered.maxOf { wordRank(it.word) }
        val chosen = filtered
            .filter { wordRank(it.word) == rank }
            .distinctBy { it.word }
        return ContextInfo(
            words = chosen.map { it.word },
            rank = rank,
            before = chosen.count { it.end <= target.node.start },
            after = chosen.count { it.start >= target.node.end }
        )
    }

    private fun collectAnchors(node: RegexAst, out: MutableList<AnchorWord>) {
        when (node) {
            is RegexGroup -> if (!node.kind.isLookaround()) collectAnchors(node.child, out)
            is RegexSequence -> node.items.forEach { collectAnchors(it, out) }
            is RegexAlternation -> node.branches.forEach { collectAnchors(it, out) }
            is RegexQuantified -> collectAnchors(node.node, out)
            is RegexLiteral -> WORD_PATTERN.findAll(node.text).forEach { match ->
                out += AnchorWord(
                    word = match.value.lowercase(Locale.ROOT),
                    start = node.start,
                    end = node.end
                )
            }
            else -> Unit
        }
    }

    private fun detectCurrency(target: Target): Currency? {
        currencyIn(target.node)?.let { return it }
        for (index in target.path.indices.reversed()) {
            val node = target.path[index]
            if (node !is RegexSequence) continue
            val child = target.path.getOrNull(index + 1) ?: continue
            val childIndex = node.items.indexOfFirst { it === child }
            if (childIndex < 0) continue
            var after = childIndex + 1
            while (after < node.items.size && isTransparent(node.items[after])) after++
            if (after < node.items.size) {
                currencyIn(node.items[after])?.let { return it }
            }
            var before = childIndex - 1
            while (before >= 0 && isTransparent(node.items[before])) before--
            if (before >= 0) {
                currencyIn(node.items[before])?.let { return it }
            }
            return null
        }
        return null
    }

    private fun currencyIn(node: RegexAst): Currency? = when (node) {
        is RegexLiteral -> currencyOfText(node.text)
        is RegexCharClass -> if (node.negated) null else currencyOfText(node.raw)
        is RegexGroup -> if (node.kind.isLookaround()) null else currencyIn(node.child)
        is RegexSequence -> mergeCurrencies(node.items.mapNotNull(::currencyIn))
        is RegexAlternation -> mergeCurrencies(node.branches.mapNotNull(::currencyIn))
        is RegexQuantified -> currencyIn(node.node)
        else -> null
    }

    private fun mergeCurrencies(found: List<Currency>): Currency? {
        val distinct = found.toSet()
        return when {
            distinct.isEmpty() -> null
            distinct.size == 1 -> distinct.first()
            else -> Currency.MIXED
        }
    }

    private fun currencyOfText(text: String): Currency? {
        val lower = text.lowercase(Locale.ROOT)
        val symbols = buildSet {
            if (lower.contains('₽')) add(Currency.RUBLE)
            if (lower.contains('$')) add(Currency.DOLLAR)
            if (lower.contains('€')) add(Currency.EURO)
            if (lower.contains('£')) add(Currency.POUND)
            if (lower.contains('₴')) add(Currency.HRYVNIA)
            if (lower.contains('₸')) add(Currency.TENGE)
            if (lower.contains('¥')) add(Currency.YEN)
        }
        if (symbols.size == 1) return symbols.first()
        if (symbols.size > 1) return Currency.MIXED
        val tokens = lower.split(NON_LETTER_PATTERN).filter(String::isNotEmpty)
        val currencies = tokens.mapNotNull { token ->
            when (token) {
                in RUBLE_WORDS -> Currency.RUBLE
                in DOLLAR_WORDS -> Currency.DOLLAR
                in EURO_WORDS -> Currency.EURO
                in POUND_WORDS -> Currency.POUND
                in HRYVNIA_WORDS -> Currency.HRYVNIA
                in TENGE_WORDS -> Currency.TENGE
                in YEN_WORDS -> Currency.YEN
                else -> null
            }
        }
        return mergeCurrencies(currencies)
    }

    // ---- Служебные проверки ---------------------------------------------

    private fun digitInfo(node: RegexAst): DigitCount? {
        return when (node) {
            is RegexEscapeClass -> if (node.code == 'd') DigitCount(1, 1) else null
            is RegexCharClass -> if (isDigitClass(node)) DigitCount(1, 1) else null
            is RegexGroup -> if (node.kind.isLookaround()) null else digitInfo(node.child)
            is RegexSequence -> {
                val significant = node.items.filterNot(::isTransparent)
                if (significant.size == 1) digitInfo(significant.first()) else null
            }
            is RegexQuantified -> {
                val base = digitUnitCount(node.node) ?: return null
                DigitCount(
                    min = multiply(base.min, node.min),
                    max = if (base.max == null || node.max == null) null
                    else multiply(base.max, node.max)
                )
            }
            else -> null
        }
    }

    private fun digitUnitCount(node: RegexAst): DigitCount? = when (node) {
        is RegexEscapeClass -> if (node.code == 'd') DigitCount(1, 1) else null
        is RegexCharClass -> if (isDigitClass(node)) DigitCount(1, 1) else null
        is RegexGroup -> if (node.kind.isLookaround()) null else digitUnitCount(node.child)
        is RegexSequence -> {
            val significant = node.items.filterNot(::isTransparent)
            if (significant.size == 1) digitUnitCount(significant.first()) else null
        }
        is RegexQuantified -> digitInfo(node)
        else -> null
    }

    private fun letterInfo(node: RegexAst): DigitCount? {
        return when (node) {
            is RegexCharClass -> if (isLetterClass(node)) DigitCount(1, 1) else null
            is RegexGroup -> if (node.kind.isLookaround()) null else letterInfo(node.child)
            is RegexSequence -> {
                val significant = node.items.filterNot(::isTransparent)
                if (significant.size == 1) letterInfo(significant.first()) else null
            }
            is RegexQuantified -> {
                val base = letterUnitCount(node.node) ?: return null
                DigitCount(
                    min = multiply(base.min, node.min),
                    max = if (base.max == null || node.max == null) null
                    else multiply(base.max, node.max)
                )
            }
            else -> null
        }
    }

    private fun letterUnitCount(node: RegexAst): DigitCount? = when (node) {
        is RegexCharClass -> if (isLetterClass(node)) DigitCount(1, 1) else null
        is RegexGroup -> if (node.kind.isLookaround()) null else letterUnitCount(node.child)
        is RegexSequence -> {
            val significant = node.items.filterNot(::isTransparent)
            if (significant.size == 1) letterUnitCount(significant.first()) else null
        }
        is RegexQuantified -> letterInfo(node)
        else -> null
    }

    private fun wordCharInfo(node: RegexAst): DigitCount? {
        return when (node) {
            is RegexEscapeClass -> if (node.code == 'w') DigitCount(1, 1) else null
            is RegexCharClass -> if (isWordCharClass(node)) DigitCount(1, 1) else null
            is RegexGroup -> if (node.kind.isLookaround()) null else wordCharInfo(node.child)
            is RegexSequence -> {
                val significant = node.items.filterNot(::isTransparent)
                if (significant.size == 1) wordCharInfo(significant.first()) else null
            }
            is RegexQuantified -> {
                val base = wordCharUnitCount(node.node) ?: return null
                DigitCount(
                    min = multiply(base.min, node.min),
                    max = if (base.max == null || node.max == null) null
                    else multiply(base.max, node.max)
                )
            }
            else -> null
        }
    }

    private fun wordCharUnitCount(node: RegexAst): DigitCount? = when (node) {
        is RegexEscapeClass -> if (node.code == 'w') DigitCount(1, 1) else null
        is RegexCharClass -> if (isWordCharClass(node)) DigitCount(1, 1) else null
        is RegexGroup -> if (node.kind.isLookaround()) null else wordCharUnitCount(node.child)
        is RegexSequence -> {
            val significant = node.items.filterNot(::isTransparent)
            if (significant.size == 1) wordCharUnitCount(significant.first()) else null
        }
        is RegexQuantified -> wordCharInfo(node)
        else -> null
    }

    private fun isTransparent(node: RegexAst): Boolean = when (node) {
        is RegexAnchor, is RegexFlag -> true
        is RegexGroup -> if (node.kind.isLookaround()) true else isTransparent(node.child)
        is RegexLiteral -> node.text.all { it.isWhitespace() }
        is RegexEscapeClass -> node.code == 's'
        is RegexCharClass -> !node.negated && isWhitespaceClass(node)
        is RegexQuantified -> node.min == 0 && isTransparent(node.node)
        is RegexSequence -> node.items.all(::isTransparent)
        is RegexAlternation -> node.branches.all(::isTransparent)
        else -> false
    }

    private fun isWhitespaceClass(node: RegexCharClass): Boolean {
        val raw = node.raw
        return raw.contains("\\s") || raw.all { it.isWhitespace() }
    }

    private fun topLevelItems(node: RegexAst): List<RegexAst> = when (node) {
        is RegexGroup -> if (node.kind.isLookaround()) listOf(node) else topLevelItems(node.child)
        is RegexSequence -> node.items
        else -> listOf(node)
    }

    private fun hasLookaround(node: RegexAst): Boolean = when (node) {
        is RegexGroup ->
            node.kind.isLookaround() || hasLookaround(node.child)
        is RegexSequence -> node.items.any(::hasLookaround)
        is RegexAlternation -> node.branches.any(::hasLookaround)
        is RegexQuantified -> hasLookaround(node.node)
        else -> false
    }

    private fun multiply(a: Int, b: Int): Int =
        (a.toLong() * b.toLong()).coerceAtMost(1_000_000L).toInt()

    private fun isDigitClass(node: RegexCharClass): Boolean {
        if (node.negated) return false
        val raw = node.raw
        return raw == "0-9" || raw == "\\d" ||
            raw == "0-9\\d" || raw == "\\d0-9"
    }

    private fun isLetterClass(node: RegexCharClass): Boolean {
        if (node.negated) return false
        val raw = node.raw
        if (raw == "\\p{L}" || raw == "\\p{Alpha}") return true
        val lower = raw.lowercase(Locale.ROOT)
        val latin = lower.contains("a-z")
        val cyrillic = lower.contains("а-я")
        if (!latin && !cyrillic) return false
        return !lower.contains("0-9") && !lower.contains("\\d")
    }

    private fun isWordCharClass(node: RegexCharClass): Boolean {
        if (node.negated) return false
        val raw = node.raw
        if (raw == "\\w") return true
        val lower = raw.lowercase(Locale.ROOT)
        val digits = lower.contains("0-9")
        return digits && (lower.contains("a-z") || lower.contains("а-я"))
    }

    private fun wordsIn(node: RegexAst): List<String> {
        val out = mutableListOf<String>()
        collectWords(node, out)
        return out
            .filterNot(::isNoiseWord)
            .filterNot(::isCurrencyWord)
            .distinct()
    }

    private fun collectWords(node: RegexAst, out: MutableList<String>) {
        when (node) {
            is RegexGroup -> if (!node.kind.isLookaround()) collectWords(node.child, out)
            is RegexSequence -> node.items.forEach { collectWords(it, out) }
            is RegexAlternation -> node.branches.forEach { collectWords(it, out) }
            is RegexQuantified -> collectWords(node.node, out)
            is RegexLiteral -> WORD_PATTERN.findAll(node.text).forEach {
                out += it.value.lowercase(Locale.ROOT)
            }
            else -> Unit
        }
    }

    private fun wordPhrase(words: List<String>, english: Boolean): String {
        val joined = joinedWords(words)
        return if (words.size == 1) {
            if (english) "Word “$joined”" else "Слово «$joined»"
        } else {
            if (english) "Words “$joined”" else "Слова «$joined»"
        }
    }

    private fun joinedWords(words: List<String>): String {
        val head = words.take(3).map(::displayWord).distinct().joinToString(", ")
        return if (words.size > 3) "$head…" else head
    }

    private fun displayWord(word: String): String =
        if (english) KEYWORD_TRANSLATIONS[word] ?: word else word

    private fun wordRank(word: String): Int = when {
        word in OTP_WORDS -> RANK_OTP
        word in ORDER_WORDS -> RANK_ORDER
        else -> RANK_GENERIC
    }

    private fun isNoiseWord(word: String): Boolean = word in NOISE_WORDS

    private fun isCurrencyWord(word: String): Boolean =
        word in RUBLE_WORDS || word in DOLLAR_WORDS || word in EURO_WORDS ||
            word in POUND_WORDS || word in HRYVNIA_WORDS || word in TENGE_WORDS ||
            word in YEN_WORDS

    private fun digitPhrase(min: Int, max: Int?): String = when {
        max != null && min == max -> "$min ${digitsWord(min)}"
        max != null && min == 0 -> "до $max ${digitsWord(max)}"
        max != null -> "$min–$max ${digitsWord(max)}"
        min == 0 -> "цифры"
        min == 1 -> "одна или несколько цифр"
        else -> "от $min цифр"
    }

    private fun digitPhraseEn(min: Int, max: Int?): String = when {
        max != null && min == max -> if (min == 1) "1 digit" else "$min digits"
        max != null && min == 0 -> "up to $max digits"
        max != null -> "$min–$max digits"
        min == 0 -> "digits"
        min == 1 -> "one or more digits"
        else -> "$min+ digits"
    }

    private fun letterPhrase(min: Int, max: Int?): String = when {
        max != null && min == max -> "$min ${lettersWord(min)}"
        max != null && min == 0 -> "до $max ${lettersWord(max)}"
        max != null -> "$min–$max ${lettersWord(max)}"
        min == 0 -> "буквы"
        min == 1 -> "одна или несколько букв"
        else -> "от $min букв"
    }

    private fun letterPhraseEn(min: Int, max: Int?): String = when {
        max != null && min == max -> if (min == 1) "1 letter" else "$min letters"
        max != null && min == 0 -> "up to $max letters"
        max != null -> "$min–$max letters"
        min == 0 -> "letters"
        min == 1 -> "one or more letters"
        else -> "$min+ letters"
    }

    private fun charPhrase(min: Int, max: Int?): String = when {
        max != null && min == max -> "$min ${charsWord(min)}"
        max != null && min == 0 -> "до $max ${charsWord(max)}"
        max != null -> "$min–$max ${charsWord(max)}"
        min == 0 -> "символы"
        min == 1 -> "один или несколько символов"
        else -> "от $min символов"
    }

    private fun charPhraseEn(min: Int, max: Int?): String = when {
        max != null && min == max -> if (min == 1) "1 character" else "$min characters"
        max != null && min == 0 -> "up to $max characters"
        max != null -> "$min–$max characters"
        min == 0 -> "characters"
        min == 1 -> "one or more characters"
        else -> "$min+ characters"
    }

    private fun digitsWord(n: Int): String = when {
        n % 10 == 1 && n % 100 != 11 -> "цифра"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "цифры"
        else -> "цифр"
    }

    private fun lettersWord(n: Int): String = when {
        n % 10 == 1 && n % 100 != 11 -> "буква"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "буквы"
        else -> "букв"
    }

    private fun charsWord(n: Int): String = when {
        n % 10 == 1 && n % 100 != 11 -> "символ"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "символа"
        else -> "символов"
    }

    private fun genitiveDigits(n: Int): String =
        if (n % 10 == 1 && n % 100 != 11) "цифры" else "цифр"

    private fun genitiveChars(n: Int): String =
        if (n % 10 == 1 && n % 100 != 11) "символа" else "символов"

    private companion object {
        const val RANK_OTP = 3
        const val RANK_ORDER = 2
        const val RANK_GENERIC = 1
    }
}

private val WORD_PATTERN = Regex("[A-Za-zА-Яа-яЁё]{2,}")

private val NON_LETTER_PATTERN = Regex("[^\\p{L}]+")

private val OTP_WORDS = setOf(
    "код", "кода", "коду", "кодом", "коды", "кодов", "code", "codes",
    "пароль", "пароля", "паролю", "паролем", "password", "passwords",
    "otp", "pin", "пин", "kod", "parol", "pincode"
)

private val ORDER_WORDS = setOf(
    "заказ", "заказа", "заказу", "заказом", "заказе", "заказы", "заказов",
    "order", "orders", "ordered"
)

private val NOISE_WORDS = setOf(
    "не", "ни", "и", "или", "в", "во", "на", "с", "со", "по", "от", "до",
    "за", "из", "к", "ко", "о", "об", "у", "для", "при", "как", "это",
    "the", "a", "an", "of", "to", "for", "and", "or", "in", "on", "at",
    "by", "with", "is", "are", "be"
)

private val RUBLE_WORDS = setOf(
    "руб", "рубль", "рубля", "рублей", "рублях", "р", "rub", "ruble", "rubles"
)

private val DOLLAR_WORDS = setOf(
    "доллар", "доллара", "долларов", "долларах", "dollar", "dollars", "usd"
)

private val EURO_WORDS = setOf("евро", "euro", "euros", "eur")

private val POUND_WORDS = setOf("фунт", "фунта", "фунтов", "фунтах", "pound", "pounds", "gbp")

private val HRYVNIA_WORDS = setOf("грн", "гривна", "гривны", "гривен", "гривнах", "uah", "hryvnia")

private val TENGE_WORDS = setOf("тенге", "kzt", "tenge")

private val YEN_WORDS = setOf("юань", "юаня", "юаней", "юанях", "yuan", "cny", "yen", "jpy")

private val KEYWORD_TRANSLATIONS = mapOf(
    "код" to "code",
    "кода" to "code",
    "коду" to "code",
    "кодом" to "code",
    "коды" to "codes",
    "кодов" to "codes",
    "пароль" to "password",
    "пароля" to "password",
    "паролю" to "password",
    "паролем" to "password",
    "пин" to "pin",
    "заказ" to "order",
    "заказа" to "order",
    "заказу" to "order",
    "заказом" to "order",
    "заказе" to "order",
    "заказы" to "orders",
    "заказов" to "orders",
    "входа" to "sign-in",
    "подтверждения" to "confirmation",
    "авторизации" to "authorization",
    "регистрации" to "registration",
    "оплаты" to "payment",
    "подтвердите" to "confirm",
    "введите" to "enter",
    "наберите" to "type",
    "укажите" to "specify",
    "никому" to "anyone",
    "говорите" to "tell",
    "сообщайте" to "share",
    "передавайте" to "forward",
    "доставка" to "delivery",
    "курьер" to "courier"
)
