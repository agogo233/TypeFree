package com.typefree.ime.ime.expression

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM-only contract tests for the Unicode 18.0 Emoji resource and runtime index. */
class ExpressionCatalogResourceTest {

    @Test
    fun `Unicode resource is available through the absolute Java classpath`() {
        ExpressionCatalog::class.java.getResourceAsStream(ExpressionCatalog.EMOJI_RESOURCE_PATH).use { stream ->
            assertNotNull("Emoji TSV must be an absolute Java classpath resource", stream)
        }
    }

    @Test
    fun `resource index preserves every category and deduplicates base glyphs`() {
        val expectedCategories = setOf(
            EmojiCategory.SMILEYS,
            EmojiCategory.GESTURES,
            EmojiCategory.HEARTS_SYMBOLS,
            EmojiCategory.ANIMALS_NATURE,
            EmojiCategory.FOOD_DRINK,
            EmojiCategory.TRAVEL_PLACES,
            EmojiCategory.ACTIVITIES,
            EmojiCategory.OBJECTS,
            EmojiCategory.SYMBOLS,
            EmojiCategory.FLAGS
        )
        val byCategory = ExpressionCatalog.EMOJIS_BY_CATEGORY
        assertEquals(expectedCategories, byCategory.keys)
        expectedCategories.forEach { category ->
            assertTrue("Missing Emoji rows for $category", byCategory.getValue(category).isNotEmpty())
        }

        val all = ExpressionCatalog.ALL_SEARCHABLE_EMOJIS
        assertEquals("Unicode 18.0 base row count changed", 1923, all.size)
        assertEquals(
            "Unicode 18.0 fully-qualified sequence count changed",
            3963,
            all.sumOf { 1 + it.skinVariants.size }
        )
        assertEquals(all.size, all.map { it.glyph }.distinct().size)
        assertTrue(all.all { it.skinVariants.distinct() == it.skinVariants })
    }

    @Test
    fun `keywords search returns retained common labels without duplicate items`() {
        val laugh = ExpressionCatalog.searchEmojis("笑")
        assertTrue(laugh.any { it.glyph == "😂" })
        assertEquals(laugh.size, laugh.map { it.glyph }.distinct().size)

        val english = ExpressionCatalog.searchEmojis("thumbs")
        assertTrue(english.any { it.glyph == "👍" })
        assertTrue(ExpressionCatalog.searchEmojis("捂脸").any { it.glyph == "🤦" })
        assertTrue(ExpressionCatalog.searchEmojis("中国").any { it.glyph == "🇨🇳" })
    }

    @Test
    fun `official composites and multi-person skin sequences round trip to their bases`() {
        val all = ExpressionCatalog.ALL_SEARCHABLE_EMOJIS
        val coder = all.first { it.glyph == "🧑‍💻" }
        assertTrue(coder.skinVariants.contains("🧑🏽\u200D💻"))
        assertFalse(coder.skinVariants.contains(coder.glyph))
        assertEquals(coder.glyph, ExpressionCatalog.resolveBaseGlyph("🧑🏽\u200D💻"))
        assertEquals(coder.glyph, ExpressionCatalog.resolveBaseGlyph(coder.glyph))

        val gestureGlyphs = ExpressionCatalog.EMOJIS_BY_CATEGORY.getValue(EmojiCategory.GESTURES)
            .map { it.glyph }
            .toSet()
        listOf(
            "👯", "👯‍♂️", "👯‍♀️", "🤼", "🤼‍♂️", "🤼‍♀️",
            "🤝", "👫", "👭", "👬", "🧑‍🤝‍🧑"
        ).forEach { glyph ->
            assertTrue("$glyph must be classified as People & Body", glyph in gestureGlyphs)
        }
        listOf("🫱‍🫲", "👩‍🤝‍👨", "👩‍🤝‍👩", "👨‍🤝‍👨").forEach { glyph ->
            assertFalse("Unskinned synthetic $glyph must not be a base grid item", glyph in gestureGlyphs)
        }
        assertEquals("🤝", ExpressionCatalog.resolveBaseGlyph("🫱🏻‍🫲🏿"))
        assertEquals("👫", ExpressionCatalog.resolveBaseGlyph("👩🏻‍🤝‍👨🏿"))
        assertEquals("👭", ExpressionCatalog.resolveBaseGlyph("👩🏻‍🤝‍👩🏿"))
        assertEquals("👬", ExpressionCatalog.resolveBaseGlyph("👨🏻‍🤝‍👨🏿"))

        listOf("👯", "💑", "🤝").forEach { base ->
            val item = all.first { it.glyph == base }
            assertTrue("$base must use official TSV variants", item.skinVariants.isNotEmpty())
            item.skinVariants.forEach { variant ->
                assertTrue(variant.isNotBlank())
                assertFalse(variant == base)
                assertEquals(base, ExpressionCatalog.resolveBaseGlyph(variant))
            }
        }
        assertTrue("Mixed-person variants must support the full 25-item row", all.any { it.skinVariants.size >= 25 })
    }

    @Test
    fun `recents preserve each stored variant and recent recording keeps valid history`() {
        val item = ExpressionCatalog.ALL_SEARCHABLE_EMOJIS.first { it.skinVariants.size >= 2 }
        val first = item.skinVariants[0]
        val second = item.skinVariants[1]
        val recents = ExpressionCatalog.resolveRecentEmojis(listOf(first, second))
        assertEquals(first, ExpressionCatalog.resolveDisplayGlyph(recents[0], emptyMap()))
        assertEquals(second, ExpressionCatalog.resolveDisplayGlyph(recents[1], emptyMap()))

        val existing = listOf("older", "oldest")
        assertEquals(existing, ExpressionCatalog.recordRecentEmoji(existing, "   "))
        assertEquals(listOf("new", "older", "oldest"), ExpressionCatalog.recordRecentEmoji(existing, "new", maxCount = 4))
        assertEquals(listOf("new"), ExpressionCatalog.recordRecentEmoji(existing, "new", maxCount = 1))
    }

    @Test
    fun `device filtering removes unsupported variants and stale saved preferences fall back`() {
        val item = ExpressionCatalog.ALL_SEARCHABLE_EMOJIS.first { it.skinVariants.isNotEmpty() }
        val unsupportedVariant = item.skinVariants.first()
        val filtered = ExpressionCatalog.filterSupportedEmojis(listOf(item)) { glyph ->
            glyph != unsupportedVariant
        }
        assertEquals(1, filtered.size)
        assertTrue(filtered.single().skinVariants.contains(unsupportedVariant))
        assertFalse(
            ExpressionCatalog.filterSupportedEmojiVariants(item) { glyph -> glyph != unsupportedVariant }
                .contains(unsupportedVariant)
        )
        assertTrue(ExpressionCatalog.filterSupportedEmojis(listOf(item)) { false }.isEmpty())

        val preferred = item.skinVariants.last()
        assertEquals(
            preferred,
            ExpressionCatalog.resolveDisplayGlyph(item, mapOf(item.glyph to preferred))
        )
        assertEquals(
            item.glyph,
            ExpressionCatalog.resolveDisplayGlyph(
                item = item,
                skinTonePrefs = mapOf(item.glyph to preferred),
                isGlyphSupported = { glyph -> glyph != preferred }
            )
        )
    }
}
