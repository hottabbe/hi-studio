package com.hyperos.islandstudio

import org.junit.Assert.*
import org.junit.Test

class TemplateBlocksTest {
    @Test fun mixedTextVariablesWhitespaceAndUnknownTokensRoundTripLosslessly() {
        val template = "  📦 {app_name}: {progress_pct}\n{future_field}  "
        val blocks = parseTemplateBlocks(template)
        assertEquals(template, blocks.asTemplate())
        assertEquals(listOf("{app_name}", "{progress_pct}", "{future_field}"),
            blocks.filter { it.variable }.map { it.value })
        assertEquals("  📦 ", blocks.first().value)
        assertEquals("  ", blocks.last().value)
    }

    @Test fun adjacentVariablesRemainIndependentlyEditable() {
        val blocks = parseTemplateBlocks("{title}{regex_1}{time}").toMutableList()
        assertEquals(3, blocks.size)
        blocks.removeAt(1)
        assertEquals("{title}{time}", blocks.asTemplate())
        blocks.add(1, TemplateBlock(" • ", false))
        assertEquals("{title} • {time}", blocks.asTemplate())
    }

    @Test fun emptyAndLiteralBracesArePreserved() {
        assertTrue(parseTemplateBlocks("").isEmpty())
        val literal = "Цена {не переменная} / {} / {42}"
        assertEquals(literal, parseTemplateBlocks(literal).asTemplate())
        assertEquals(1, parseTemplateBlocks(literal).count { it.variable })
    }

    @Test fun blockReorderingDoesNotChangeTheirContents() {
        val blocks = parseTemplateBlocks("{app_name} → {text}").toMutableList()
        val first = blocks.removeAt(0)
        blocks.add(first)
        assertEquals(" → {text}{app_name}", blocks.asTemplate())
    }
}
