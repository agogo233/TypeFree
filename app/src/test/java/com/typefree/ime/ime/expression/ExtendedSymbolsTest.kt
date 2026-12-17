package com.typefree.ime.ime.expression

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtendedSymbolsTest {
    @Test
    fun `all categories are populated with nonempty unique display and commit keys`() {
        assertEquals(SymbolCategory.entries.toSet(), ExtendedSymbols.byCategory.keys)

        for ((category, items) in ExtendedSymbols.byCategory) {
            assertTrue("$category should not be empty", items.isNotEmpty())
            assertTrue("$category has an empty display", items.all { it.display.isNotEmpty() })
            assertTrue("$category has an empty commitText", items.all { it.commitText.isNotEmpty() })
            assertEquals(
                "$category display values must be unique",
                items.size,
                items.map { it.display }.toSet().size
            )
            assertEquals(
                "$category commitText values must be unique",
                items.size,
                items.map { it.commitText }.toSet().size
            )
        }
    }

    @Test
    fun `legacy six categories retain every original value and semantic`() {
        for ((category, expected) in legacyEntries()) {
            val actual = requireNotNull(ExtendedSymbols.byCategory[category])
            for (item in expected) {
                assertTrue("$category lost legacy item $item", actual.contains(item))
            }
        }
    }

    @Test
    fun `legacy nondefault commits and paired cursor metadata are preserved`() {
        val commonCn = requireNotNull(ExtendedSymbols.byCategory[SymbolCategory.COMMON_CN])
        assertEquals("@", commonCn.single { it.display == "＠" }.commitText)
        assertEquals("#", commonCn.single { it.display == "＃" }.commitText)
        assertEquals("\u3000", commonCn.single { it.display == "　" }.commitText)

        val expectedPairs = mapOf(
            "“”" to ("“" to "”"),
            "（）" to ("（" to "）"),
            "《》" to ("《" to "》"),
            "【】" to ("【" to "】"),
            "「」" to ("「" to "」"),
            "『』" to ("『" to "』"),
            "‘’" to ("‘" to "’")
        )
        for ((display, pair) in expectedPairs) {
            val item = commonCn.single { it.display == display }
            assertTrue("$display should be paired", item.isPaired)
            assertEquals(pair.first, item.pairedOpen)
            assertEquals(pair.second, item.pairedClose)
            assertEquals(display, item.commitText)
        }

        val commonEn = requireNotNull(ExtendedSymbols.byCategory[SymbolCategory.COMMON_EN])
        for ((display, pair) in mapOf(
            "()" to ("(" to ")"),
            "[]" to ("[" to "]"),
            "{}" to ("{" to "}"),
            "<>" to ("<" to ">")
        )) {
            val item = commonEn.single { it.display == display }
            assertTrue(item.isPaired)
            assertEquals(pair.first, item.pairedOpen)
            assertEquals(pair.second, item.pairedClose)
        }
    }

    @Test
    fun `all paired entries describe their exact display boundaries`() {
        for ((category, items) in ExtendedSymbols.byCategory) {
            for (item in items) {
                assertEquals(
                    "$category has a one-sided pair for ${item.display}",
                    item.pairedOpen == null,
                    item.pairedClose == null
                )
                if (item.isPaired) {
                    assertEquals(
                        "$category pair display mismatch for ${item.display}",
                        item.display,
                        requireNotNull(item.pairedOpen) + requireNotNull(item.pairedClose)
                    )
                }
            }
        }
    }

    @Test
    fun `numbered category covers every requested Unicode range and Chinese sequences`() {
        val numbered = requireNotNull(ExtendedSymbols.byCategory[SymbolCategory.NUMBERED])
        val displays = numbered.map { it.display }
        val displaySet = displays.toSet()

        val circled = codePoints(
            0x2460..0x2473, // ①–⑳
            0x3251..0x325F, // ㉑–㉟
            0x32B1..0x32BF  // ㊱–㊿
        )
        val parenthesized = codePoints(0x2474..0x2487) // ⑴–⒇
        val romanUpper = codePoints(0x2160..0x216B) // Ⅰ–Ⅻ
        val romanLower = codePoints(0x2170..0x217B) // ⅰ–ⅻ

        assertEquals(50, circled.size)
        assertEquals(circled, displays.filter { it in circled.toSet() })
        assertEquals(parenthesized, displays.filter { it in parenthesized.toSet() })
        assertEquals(romanUpper, displays.filter { it in romanUpper.toSet() })
        assertEquals(romanLower, displays.filter { it in romanLower.toSet() })
        assertTrue(displaySet.containsAll(circled + parenthesized + romanUpper + romanLower))

        val chinese = listOf(
            "一、", "二、", "三、", "四、", "五、", "六、", "七、", "八、", "九、", "十、", "十一、", "十二、",
            "十三、", "十四、", "十五、", "十六、", "十七、", "十八、", "十九、", "二十、",
            "甲、", "乙、", "丙、", "丁、", "戊、", "己、", "庚、", "辛、", "壬、", "癸、"
        )
        assertTrue(displaySet.containsAll(chinese))

        val expectedSequenceOrder = circled + parenthesized + romanUpper + romanLower + chinese
        assertEquals(
            "numbering families must be contiguous in their actual display order",
            expectedSequenceOrder,
            displays.take(expectedSequenceOrder.size)
        )
        assertEquals(
            listOf("•", "▪", "◦", "※", "§", "№", "・"),
            displays.drop(expectedSequenceOrder.size)
        )
    }

    @Test
    fun `Greek category contains the full alphabet including final sigma`() {
        val greek = requireNotNull(ExtendedSymbols.byCategory[SymbolCategory.GREEK]).map { it.display }.toSet()
        val uppercase = "ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩ".map { it.toString() }
        val lowercase = "αβγδεζηθικλμνξοπρστυφχψω".map { it.toString() }

        assertEquals(24, uppercase.size)
        assertEquals(24, lowercase.size)
        assertTrue(greek.containsAll(uppercase))
        assertTrue(greek.containsAll(lowercase + "ς"))
        assertTrue(greek.containsAll(listOf("ϵ", "ϑ", "ϕ", "ϖ", "ϱ", "ϰ")))
        assertTrue(greek.contains("Ω"))
        assertTrue(greek.contains("ω"))
    }

    @Test
    fun `units include requested compact symbols and practical compound forms`() {
        val units = requireNotNull(ExtendedSymbols.byCategory[SymbolCategory.UNITS]).map { it.display }.toSet()
        assertTrue(
            units.containsAll(
                listOf(
                    "㎡", "㎥", "㎏", "㎜", "㎝", "㎞", "㎖", "㎐", "㎩", "℃", "℉",
                    "m²", "m³", "m/s", "km/h", "kg/m³", "g/cm³", "kWh", "mAh", "mg/dL", "mol/L"
                )
            )
        )
    }

    @Test
    fun `math arrows and currency contain representative practical expansions`() {
        val math = requireNotNull(ExtendedSymbols.byCategory[SymbolCategory.MATH]).map { it.display }.toSet()
        assertTrue(math.containsAll(listOf("<", ">", "≡", "⊆", "∪", "∀", "∃", "∂", "∇", "∬", "∮")))

        val arrows = requireNotNull(ExtendedSymbols.byCategory[SymbolCategory.ARROWS_SHAPES]).map { it.display }.toSet()
        assertTrue(arrows.containsAll(listOf("↩", "↪", "↺", "↻", "⇄", "⇆", "⟶", "⟺", "⤴")))

        val currency = requireNotNull(ExtendedSymbols.byCategory[SymbolCategory.CURRENCY_SPECIAL]).map { it.display }.toSet()
        assertTrue(currency.containsAll(listOf("₫", "₴", "₺", "₦", "₱", "₸", "₾")))
    }

    private fun legacyEntries(): Map<SymbolCategory, List<SymbolItem>> = linkedMapOf(
        SymbolCategory.COMMON_CN to listOf(
            SymbolItem("，"), SymbolItem("。"), SymbolItem("？"), SymbolItem("！"), SymbolItem("、"), SymbolItem("："),
            SymbolItem("；"), SymbolItem("……"), SymbolItem("——"),
            SymbolItem("“”", pairedOpen = "“", pairedClose = "”"),
            SymbolItem("（）", pairedOpen = "（", pairedClose = "）"),
            SymbolItem("《》", pairedOpen = "《", pairedClose = "》"),
            SymbolItem("【】", pairedOpen = "【", pairedClose = "】"),
            SymbolItem("「」", pairedOpen = "「", pairedClose = "」"),
            SymbolItem("『』", pairedOpen = "『", pairedClose = "』"),
            SymbolItem("‘’", pairedOpen = "‘", pairedClose = "’"),
            SymbolItem("·"), SymbolItem("～"), SymbolItem("＠", "@"), SymbolItem("＃", "#"), SymbolItem("¥"), SymbolItem("%"),
            SymbolItem("—"), SymbolItem("　", "\u3000")
        ),
        SymbolCategory.COMMON_EN to listOf(
            SymbolItem(","), SymbolItem("."), SymbolItem("?"), SymbolItem("!"), SymbolItem(":"), SymbolItem(";"),
            SymbolItem("'"), SymbolItem("\""),
            SymbolItem("()", pairedOpen = "(", pairedClose = ")"),
            SymbolItem("[]", pairedOpen = "[", pairedClose = "]"),
            SymbolItem("{}", pairedOpen = "{", pairedClose = "}"),
            SymbolItem("<>", pairedOpen = "<", pairedClose = ">"),
            SymbolItem("/"), SymbolItem("\\"), SymbolItem("|"), SymbolItem("_"), SymbolItem("-"), SymbolItem("+"),
            SymbolItem("="), SymbolItem("*"), SymbolItem("&"), SymbolItem("^"), SymbolItem("%"), SymbolItem("$"),
            SymbolItem("#"), SymbolItem("@"), SymbolItem("~"), SymbolItem("`")
        ),
        SymbolCategory.MATH to listOf(
            SymbolItem("+"), SymbolItem("-"), SymbolItem("×"), SymbolItem("÷"), SymbolItem("="), SymbolItem("≠"),
            SymbolItem("≈"), SymbolItem("≤"), SymbolItem("≥"), SymbolItem("±"), SymbolItem("∞"), SymbolItem("√"),
            SymbolItem("∑"), SymbolItem("∏"), SymbolItem("∫"), SymbolItem("π"), SymbolItem("°"), SymbolItem("℃"),
            SymbolItem("℉"), SymbolItem("‰"), SymbolItem("²"), SymbolItem("³"), SymbolItem("½"), SymbolItem("¼"),
            SymbolItem("¾"), SymbolItem("∠"), SymbolItem("⊥"), SymbolItem("∥"), SymbolItem("∈"), SymbolItem("∉")
        ),
        SymbolCategory.NUMBERED to listOf(
            SymbolItem("①"), SymbolItem("②"), SymbolItem("③"), SymbolItem("④"), SymbolItem("⑤"), SymbolItem("⑥"),
            SymbolItem("⑦"), SymbolItem("⑧"), SymbolItem("⑨"), SymbolItem("⑩"), SymbolItem("⑴"), SymbolItem("⑵"),
            SymbolItem("⑶"), SymbolItem("⑷"), SymbolItem("⑸"), SymbolItem("Ⅰ"), SymbolItem("Ⅱ"), SymbolItem("Ⅲ"),
            SymbolItem("Ⅳ"), SymbolItem("Ⅴ"), SymbolItem("一、"), SymbolItem("二、"), SymbolItem("三、"), SymbolItem("•"),
            SymbolItem("▪"), SymbolItem("◦"), SymbolItem("※"), SymbolItem("§"), SymbolItem("№"), SymbolItem("・")
        ),
        SymbolCategory.ARROWS_SHAPES to listOf(
            SymbolItem("→"), SymbolItem("←"), SymbolItem("↑"), SymbolItem("↓"), SymbolItem("↔"), SymbolItem("↕"),
            SymbolItem("↗"), SymbolItem("↘"), SymbolItem("↙"), SymbolItem("↖"), SymbolItem("⇒"), SymbolItem("⇐"),
            SymbolItem("⇔"), SymbolItem("➜"), SymbolItem("➤"), SymbolItem("▶"), SymbolItem("◀"), SymbolItem("▲"),
            SymbolItem("▼"), SymbolItem("★"), SymbolItem("☆"), SymbolItem("◆"), SymbolItem("◇"), SymbolItem("✓"),
            SymbolItem("✗"), SymbolItem("♥"), SymbolItem("♦"), SymbolItem("♠"), SymbolItem("♣"), SymbolItem("●")
        ),
        SymbolCategory.CURRENCY_SPECIAL to listOf(
            SymbolItem("¥"), SymbolItem("$"), SymbolItem("€"), SymbolItem("£"), SymbolItem("¢"), SymbolItem("₽"),
            SymbolItem("₩"), SymbolItem("₹"), SymbolItem("₿"), SymbolItem("©"), SymbolItem("®"), SymbolItem("™"),
            SymbolItem("℗"), SymbolItem("℠"), SymbolItem("♀"), SymbolItem("♂"), SymbolItem("♫"), SymbolItem("♪"),
            SymbolItem("☀"), SymbolItem("☁"), SymbolItem("☂"), SymbolItem("❄"), SymbolItem("☎"), SymbolItem("✉")
        )
    )

    private fun codePoints(vararg ranges: IntRange): List<String> =
        ranges.flatMap { range -> range.map { codePoint -> codePoint.toChar().toString() } }
}
