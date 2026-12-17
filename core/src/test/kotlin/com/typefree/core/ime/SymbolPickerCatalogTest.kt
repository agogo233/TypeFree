package com.typefree.core.ime

import com.typefree.core.ime.enhancer.SymbolPickerCatalog
import org.junit.Assert.assertTrue
import org.junit.Test

class SymbolPickerCatalogTest {

    @Test
    fun `loads complete Unicode 18 emoji, 6-mood kaomoji, extended symbols, and math units without sharedDir`() {
        val catalog = SymbolPickerCatalog(sharedDir = null)
        assertTrue(
            "Expected >= 2400 combined items (Unicode 18.0 + Kaomoji + Extended Symbols + Math/Units), got ${catalog.totalCount}",
            catalog.totalCount >= 2400
        )

        // Emoji sub-categories from emoji-18.0.tsv
        val smileys = catalog.search(
            category = SymbolPickerCatalog.CATEGORY_EMOJI,
            subCategory = "SMILEYS",
            limit = 400
        )
        assertTrue("Expected > 100 smiley emojis, got ${smileys.size}", smileys.size > 100)
        assertTrue(smileys.any { it.glyph == "😀" })
        assertTrue(smileys.all { it.subCategory == "SMILEYS" })

        val flags = catalog.search(
            category = SymbolPickerCatalog.CATEGORY_EMOJI,
            subCategory = "FLAGS",
            limit = 400
        )
        assertTrue("Expected > 200 flag emojis, got ${flags.size}", flags.size > 200)
        assertTrue(flags.any { it.glyph == "🇨🇳" })

        // Kaomoji 6 moods
        val happyKaomoji = catalog.search(
            category = SymbolPickerCatalog.CATEGORY_KAOMOJI,
            subCategory = "HAPPY",
            limit = 100
        )
        assertTrue("Expected >= 10 happy kaomoji, got ${happyKaomoji.size}", happyKaomoji.size >= 10)

        val allKaomoji = catalog.search(
            category = SymbolPickerCatalog.CATEGORY_KAOMOJI,
            limit = 200
        )
        assertTrue("Expected >= 70 total kaomoji, got ${allKaomoji.size}", allKaomoji.size >= 70)

        // Extended Symbols sub-categories (including circled numbers up to ㊿ & Chinese ordinals)
        val numbered = catalog.search(
            category = SymbolPickerCatalog.CATEGORY_SYMBOLS,
            subCategory = "NUMBERED",
            limit = 200
        )
        assertTrue("Expected circled 50 '㊿' in NUMBERED symbols", numbered.any { it.glyph == "㊿" })
        assertTrue("Expected Chinese ordinal '二十、' in NUMBERED symbols", numbered.any { it.glyph == "二十、" })
        assertTrue("Expected Roman 'Ⅻ' in NUMBERED symbols", numbered.any { it.glyph == "Ⅻ" })

        // Math & SI/Physics/Chemistry Units
        val units = catalog.search(
            category = SymbolPickerCatalog.CATEGORY_MATH,
            subCategory = "UNITS",
            limit = 200
        )
        assertTrue("Expected 'kg/m³' in UNITS", units.any { it.glyph == "kg/m³" })
        assertTrue("Expected '℃' in UNITS", units.any { it.glyph == "℃" })
        assertTrue("Expected 'kWh' in UNITS", units.any { it.glyph == "kWh" })

        val greek = catalog.search(
            category = SymbolPickerCatalog.CATEGORY_MATH,
            subCategory = "GREEK",
            limit = 100
        )
        assertTrue("Expected α and Ω in GREEK", greek.any { it.glyph == "α" } && greek.any { it.glyph == "Ω" })

        // Query search must span entire primary tab even if a different subCategory was active
        val crossSubSearch = catalog.search(
            category = SymbolPickerCatalog.CATEGORY_EMOJI,
            query = "火箭",
            subCategory = "SMILEYS",
            limit = 50
        )
        assertTrue("Expected 🚀 when searching '火箭' under EMOJI even with subCategory=SMILEYS", crossSubSearch.any { it.glyph == "🚀" })
    }
}
