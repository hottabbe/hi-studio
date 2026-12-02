package com.hyperos.islandstudio

/** Lossless representation: storage and the rendering engine still use the original template. */
internal data class TemplateBlock(val value: String, val variable: Boolean)

internal fun parseTemplateBlocks(template: String): List<TemplateBlock> {
    val blocks = mutableListOf<TemplateBlock>()
    var offset = 0
    Regex("\\{[a-z_0-9]+\\}").findAll(template).forEach { match ->
        if (match.range.first > offset) blocks.add(TemplateBlock(template.substring(offset, match.range.first), false))
        blocks.add(TemplateBlock(match.value, true))
        offset = match.range.last + 1
    }
    if (offset < template.length) blocks.add(TemplateBlock(template.substring(offset), false))
    return blocks
}

internal fun List<TemplateBlock>.asTemplate(): String = joinToString("") { it.value }
