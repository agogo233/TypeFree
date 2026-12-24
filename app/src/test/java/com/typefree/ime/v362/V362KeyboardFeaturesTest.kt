package com.typefree.ime.v362

import com.typefree.core.ime.enhancer.EnglishWordTrie
import com.typefree.ime.ime.EditorShortcutAction
import com.typefree.ime.ime.KeyGestureActionType
import com.typefree.ime.ime.KeyGestureBinding
import com.typefree.ime.ime.KeyGestureConfig
import com.typefree.ime.ime.predict.EnglishWordSuggester
import com.typefree.core.ime.predict.PassiveCalculatorHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V362KeyboardFeaturesTest {

    @Test
    fun keyGestureConfig_defaultProfileCovers26SwipeUpQuickSymbolsAnd26LongPressSecondaryKeys() {
        val cnProfile = KeyGestureConfig.defaultProfile(isChinese = true, showNumberRow = false)
        assertEquals(26, cnProfile.swipeUpMap.size)
        assertEquals(26, cnProfile.longPressMap.size)

        // Verify Xiaohe quick_symbols.yaml 1-to-1 swipe-up mapping
        assertEquals("：“", cnProfile.resolveSwipeUp('q')?.text)
        assertEquals("？", cnProfile.resolveSwipeUp('w')?.text)
        assertEquals("（", cnProfile.resolveSwipeUp('e')?.text)
        assertEquals("）", cnProfile.resolveSwipeUp('r')?.text)
        assertEquals("\t", cnProfile.resolveSwipeUp('t')?.text)
        assertEquals("Tab", cnProfile.resolveSwipeUp('t')?.displayBadge())
        assertEquals("⇥", cnProfile.resolveSwipeUp('t')?.compactKeycapBadge())
        assertEquals("↩", cnProfile.resolveSwipeUp('i')?.compactKeycapBadge())
        assertEquals("↻", cnProfile.resolveSwipeUp('f')?.compactKeycapBadge())
        assertEquals("␣", cnProfile.resolveSwipeUp('b')?.compactKeycapBadge())
        assertEquals("…", cnProfile.resolveSwipeUp('s')?.compactKeycapBadge())
        assertEquals("—", cnProfile.resolveSwipeUp('v')?.compactKeycapBadge())
        assertEquals(":“", cnProfile.resolveSwipeUp('q')?.compactKeycapBadge())

        val ySwipe = cnProfile.resolveSwipeUp('y')!!
        assertEquals(KeyGestureActionType.COMMIT_PAIRED, ySwipe.type)
        assertEquals("《", ySwipe.text)
        assertEquals("》", ySwipe.rightText)

        assertEquals("『", cnProfile.resolveSwipeUp('u')?.text)
        assertEquals(KeyGestureActionType.UNDO_LAST, cnProfile.resolveSwipeUp('i')?.type)
        assertEquals(KeyGestureActionType.COMMIT_PAIRED, cnProfile.resolveSwipeUp('o')?.type)
        assertEquals("「", cnProfile.resolveSwipeUp('o')?.text)
        assertEquals("」", cnProfile.resolveSwipeUp('o')?.rightText)
        assertEquals(KeyGestureActionType.COMMIT_PAIRED, cnProfile.resolveSwipeUp('p')?.type)
        assertEquals("『", cnProfile.resolveSwipeUp('p')?.text)
        assertEquals("』", cnProfile.resolveSwipeUp('p')?.rightText)

        assertEquals("！", cnProfile.resolveSwipeUp('a')?.text)
        assertEquals("……", cnProfile.resolveSwipeUp('s')?.text)
        assertEquals("、", cnProfile.resolveSwipeUp('d')?.text)
        assertEquals(KeyGestureActionType.REPEAT_LAST, cnProfile.resolveSwipeUp('f')?.type)
        assertEquals("·", cnProfile.resolveSwipeUp('g')?.text)
        assertEquals("[", cnProfile.resolveSwipeUp('h')?.text)
        assertEquals("]", cnProfile.resolveSwipeUp('h')?.rightText)
        assertEquals("“", cnProfile.resolveSwipeUp('j')?.text)
        assertEquals("”", cnProfile.resolveSwipeUp('j')?.rightText)
        assertEquals("（", cnProfile.resolveSwipeUp('k')?.text)
        assertEquals("）", cnProfile.resolveSwipeUp('k')?.rightText)
        assertEquals("〔", cnProfile.resolveSwipeUp('l')?.text)
        assertEquals("〕", cnProfile.resolveSwipeUp('l')?.rightText)

        assertEquals("”", cnProfile.resolveSwipeUp('z')?.text)
        assertEquals("→", cnProfile.resolveSwipeUp('x')?.text)
        assertEquals("’", cnProfile.resolveSwipeUp('c')?.text)
        assertEquals("——", cnProfile.resolveSwipeUp('v')?.text)
        assertEquals("\u3000", cnProfile.resolveSwipeUp('b')?.text)
        assertEquals("=", cnProfile.resolveSwipeUp('n')?.text)
        assertEquals("@", cnProfile.resolveSwipeUp('m')?.text)

        // Verify long-press secondary map in Chinese vs English modes
        val topRow = "qwertyuiop"
        val digits = "1234567890"
        topRow.forEachIndexed { i, ch ->
            assertEquals(digits[i].toString(), cnProfile.resolveLongPress(ch)?.text)
        }
        assertEquals(EditorShortcutAction.SELECT_ALL, cnProfile.resolveLongPress('a')?.editorShortcut)
        assertEquals(EditorShortcutAction.CUT, cnProfile.resolveLongPress('x')?.editorShortcut)
        assertEquals(EditorShortcutAction.COPY, cnProfile.resolveLongPress('c')?.editorShortcut)
        assertEquals(EditorShortcutAction.PASTE, cnProfile.resolveLongPress('v')?.editorShortcut)
        assertEquals("¥", cnProfile.resolveLongPress('f')?.text)
        assertEquals("：", cnProfile.resolveLongPress('l')?.text)
        assertEquals("、", cnProfile.resolveLongPress('b')?.text)
        assertEquals("！", cnProfile.resolveLongPress('n')?.text)
        assertEquals("？", cnProfile.resolveLongPress('m')?.text)

        val enProfile = KeyGestureConfig.defaultProfile(isChinese = false, showNumberRow = true)
        assertEquals("$", enProfile.resolveLongPress('f')?.text)
        assertEquals(":", enProfile.resolveLongPress('l')?.text)
        assertEquals("/", enProfile.resolveLongPress('b')?.text)
        assertEquals("!", enProfile.resolveLongPress('n')?.text)
        assertEquals("?", enProfile.resolveLongPress('m')?.text)
        assertEquals("\"", enProfile.resolveLongPress('j')?.text)
        assertEquals("(", enProfile.resolveLongPress('k')?.text)
        assertEquals(")", enProfile.resolveLongPress('k')?.rightText)
        // Top row remains customizable / populated even when showNumberRow = true
        assertEquals("1", enProfile.resolveLongPress('q')?.text)
    }

    @Test
    fun keyGestureConfig_jsonRoundTripPartialOverridesAndFallbackAreSafe() {
        val original = KeyGestureConfig.defaultProfile(isChinese = true, showNumberRow = false)
        val json = KeyGestureConfig.toJson(original)
        val restored = KeyGestureConfig.fromJson(json, original)
        assertEquals(original, restored)

        // Partial override JSON with NONE disable + custom paired + escaped tab
        val partialJson = """
            {
              "swipeUp": {
                "q": {"type": "COMMIT_TEXT", "text": "【", "rightText": "", "label": "【"},
                "w": {"type": "NONE"},
                "y": {"type": "COMMIT_PAIRED", "text": "<", "rightText": ">", "label": "<>"}
              },
              "longPress": {
                "a": {"type": "EDITOR_SHORTCUT", "text": "", "rightText": "", "label": "全", "editorShortcut": "SELECT_ALL"}
              }
            }
        """.trimIndent()
        val merged = KeyGestureConfig.fromJson(partialJson, original)
        assertEquals("【", merged.resolveSwipeUp('q')?.text)
        assertNull("Disabled NONE binding must resolve to null", merged.resolveSwipeUp('w'))
        assertEquals(KeyGestureActionType.NONE, merged.swipeUpMap['w']?.type)
        assertEquals("<", merged.resolveSwipeUp('y')?.text)
        assertEquals(">", merged.resolveSwipeUp('y')?.rightText)
        // Untouched keys retain fallback defaults
        assertEquals("（", merged.resolveSwipeUp('e')?.text)
        assertEquals(EditorShortcutAction.SELECT_ALL, merged.resolveLongPress('a')?.editorShortcut)

        // Malformed or blank JSON safely returns fallback
        assertEquals(original, KeyGestureConfig.fromJson("", original))
        assertEquals(original, KeyGestureConfig.fromJson("{broken json", original))
    }

    @Test
    fun passiveCalculatorHelper_evaluatesTrailingExpressionsAndFiltersNonMath() {
        val mulEq = PassiveCalculatorHelper.evaluateTrailing("125*8=")
        assertNotNull(mulEq)
        assertEquals("125*8", mulEq!!.expression)
        assertEquals("1000", mulEq.formattedResult)
        assertTrue(mulEq.endsWithEquals)

        val cjkPrefixParen = PassiveCalculatorHelper.evaluateTrailing("价格(35+15)*2=")
        assertNotNull(cjkPrefixParen)
        assertEquals("(35+15)*2", cjkPrefixParen!!.expression)
        assertEquals("100", cjkPrefixParen.formattedResult)
        assertTrue(cjkPrefixParen.endsWithEquals)

        val withoutEquals = PassiveCalculatorHelper.evaluateTrailing("100+25")
        assertNotNull(withoutEquals)
        assertEquals("100+25", withoutEquals!!.expression)
        assertEquals("125", withoutEquals.formattedResult)
        assertFalse(withoutEquals.endsWithEquals)

        val unicodeOps = PassiveCalculatorHelper.evaluateTrailing("金额＝（12×3）÷4＝")
        assertNotNull(unicodeOps)
        assertEquals("9", unicodeOps!!.formattedResult)
        assertTrue(unicodeOps.endsWithEquals)

        val powerAndMod = PassiveCalculatorHelper.evaluateTrailing("2^3+10%4")
        assertNotNull(powerAndMod)
        assertEquals("10", powerAndMod!!.formattedResult)

        val negativePlus = PassiveCalculatorHelper.evaluateTrailing("-50+15")
        assertNotNull(negativePlus)
        assertEquals("-35", negativePlus!!.formattedResult)

        // Lookback window capped at 64 chars
        val longPrefix = "x".repeat(80) + " 12+8="
        val capped = PassiveCalculatorHelper.evaluateTrailing(longPrefix)
        assertNotNull(capped)
        assertEquals("20", capped!!.formattedResult)

        // Ignored cases
        assertNull("Bare assignment a=50 must be ignored", PassiveCalculatorHelper.evaluateTrailing("a=50"))
        assertNull("Bare number must be ignored", PassiveCalculatorHelper.evaluateTrailing("12345"))
        assertNull("Bare number with equals must be ignored", PassiveCalculatorHelper.evaluateTrailing("123="))
        assertNull("Unary-only negative must be ignored", PassiveCalculatorHelper.evaluateTrailing("-50"))
        assertNull("Identifier token v1+2 must be ignored", PassiveCalculatorHelper.evaluateTrailing("v1+2"))
        assertNull("Completed result 2+2=4 must be ignored", PassiveCalculatorHelper.evaluateTrailing("2+2=4"))
        assertNull("Trailing whitespace stops evaluation", PassiveCalculatorHelper.evaluateTrailing("10+20 "))
        assertNull("Incomplete operator 10+ must be ignored", PassiveCalculatorHelper.evaluateTrailing("10+"))
        assertNull("Division by zero must return null", PassiveCalculatorHelper.evaluateTrailing("10/0="))
    }

    @Test
    fun englishWordSuggester_extractsPrefixAdaptsCaseAndSuggestsFromTrie() {
        val suggester = EnglishWordSuggester()

        // Short high-freq 2-letter prefix -> lowercase completions
        val resLower = suggester.suggestForBeforeCursor("hello th")
        assertNotNull(resLower)
        assertEquals("th", resLower!!.prefix)
        assertEquals(2, resLower.replaceLength)
        assertTrue(resLower.suggestions.isNotEmpty())
        assertTrue(resLower.suggestions.all { it.startsWith("th") && it == it.lowercase() })
        assertTrue("the" in resLower.suggestions)

        // TitleCase adaptation
        val resTitle = suggester.suggestForBeforeCursor("Greeting: And")
        assertNotNull(resTitle)
        assertEquals("And", resTitle!!.prefix)
        assertEquals(3, resTitle.replaceLength)
        assertTrue(resTitle.suggestions.all { it[0].isUpperCase() && it.drop(1).all(Char::isLowerCase) })
        assertTrue("Android" in resTitle.suggestions)

        // ALL CAPS adaptation
        val resUpper = suggester.suggestForBeforeCursor("(GIT")
        assertNotNull(resUpper)
        assertEquals("GIT", resUpper!!.prefix)
        assertEquals(3, resUpper.replaceLength)
        assertTrue(resUpper.suggestions.all { it.all(Char::isUpperCase) })
        assertTrue("GITHUB" in resUpper.suggestions)

        // Boundary rules
        assertNull("Single char too short", suggester.suggestForBeforeCursor("a"))
        assertNull("Over 24 chars rejected", suggester.suggestForBeforeCursor("a".repeat(25)))
        assertNull("Digit before prefix rejected", suggester.suggestForBeforeCursor("v2git"))
        assertNull("Underscore before prefix rejected", suggester.suggestForBeforeCursor("my_git"))
        assertNull("Trailing space has no active prefix", suggester.suggestForBeforeCursor("git "))

        // Custom trie injection
        val customSuggester = EnglishWordSuggester(
            customTrie = EnglishWordTrie(listOf("typefree", "typescript", "typing"))
        )
        val customRes = customSuggester.suggestForBeforeCursor("Use Ty")
        assertNotNull(customRes)
        assertEquals("Ty", customRes!!.prefix)
        assertTrue("Typefree" in customRes.suggestions)
        assertTrue("Typing" in customRes.suggestions)
    }

    @Test
    fun qwertySwipeDownAndT9ThreeWayGestureConfig_defaultsAndDeltaRoundTrip() {
        // 1. 26-Key defaults: swipeDown disabled on all 26 keys
        val qwDefault = KeyGestureConfig.defaultProfile(isChinese = true, showNumberRow = false)
        for (ch in KeyGestureConfig.ALL_QWERTY_KEYS) {
            assertNull("26-key swipeDown must be disabled by default ($ch)", qwDefault.resolveSwipeDown(ch))
            assertEquals(KeyGestureActionType.NONE, qwDefault.swipeDownMap[ch]?.type)
        }

        // Customizing 26-key swipeDown round-trips via delta JSON cleanly
        val customDown = LinkedHashMap(qwDefault.swipeDownMap).apply {
            put('j', KeyGestureBinding(KeyGestureActionType.COMMIT_PAIRED, text = "【", rightText = "】", label = "【】"))
        }
        val qwDelta = KeyGestureConfig.toDeltaJson(qwDefault.copy(swipeDownMap = customDown), qwDefault)
        assertTrue(qwDelta.contains("\"swipeDown\""))
        val qwRestored = KeyGestureConfig.fromJson(qwDelta, qwDefault)
        assertEquals("【", qwRestored.resolveSwipeDown('j')?.text)
        assertEquals("】", qwRestored.resolveSwipeDown('j')?.rightText)
        assertNull(qwRestored.resolveSwipeDown('k'))

        // 2. 9-Key T9 defaults:
        //    - Swipe-Up: '1'..'9' -> "1".."9", '0' (Space) -> "0"
        //    - Swipe-Down: all 10 keys disabled (NONE)
        //    - Long-Press: '1' -> "1", '2'..'9' -> T9_LETTER_STRIP, '0' -> SPACE_DEFAULT_HOLD
        val t9Def = KeyGestureConfig.defaultT9Profile()
        for (k in KeyGestureConfig.ALL_T9_KEYS) {
            assertEquals(k.toString(), t9Def.resolveSwipeUp(k)?.text)
            assertNull("T9 swipeDown must be disabled by default ($k)", t9Def.resolveSwipeDown(k))
        }
        assertEquals(KeyGestureActionType.COMMIT_TEXT, t9Def.resolveLongPress('1')?.type)
        assertEquals("1", t9Def.resolveLongPress('1')?.text)
        for (k in '2'..'9') {
            assertEquals(KeyGestureActionType.T9_LETTER_STRIP, t9Def.resolveLongPress(k)?.type)
        }
        assertEquals(KeyGestureActionType.SPACE_DEFAULT_HOLD, t9Def.resolveLongPress('0')?.type)
        assertEquals("", KeyGestureConfig.t9ToDeltaJson(t9Def, t9Def))

        // Customizing T9 swipeDown ('2' -> "？"), swipeUp ('1' -> "！"), longPress ('3' -> SELECT_ALL)
        val t9Custom = t9Def.copy(
            swipeUpMap = LinkedHashMap(t9Def.swipeUpMap).apply {
                put('1', KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "！", label = "！"))
            },
            swipeDownMap = LinkedHashMap(t9Def.swipeDownMap).apply {
                put('2', KeyGestureBinding(KeyGestureActionType.COMMIT_TEXT, text = "？", label = "？"))
            },
            longPressMap = LinkedHashMap(t9Def.longPressMap).apply {
                put(
                    '3',
                    KeyGestureBinding(
                        KeyGestureActionType.EDITOR_SHORTCUT,
                        label = "全",
                        editorShortcut = com.typefree.ime.ime.EditorShortcutAction.SELECT_ALL
                    )
                )
            }
        )
        val t9Delta = KeyGestureConfig.t9ToDeltaJson(t9Custom, t9Def)
        assertTrue(t9Delta.isNotEmpty())
        val t9Restored = KeyGestureConfig.t9FromJson(t9Delta, t9Def)
        assertEquals("！", t9Restored.resolveSwipeUp('1')?.text)
        assertEquals("2", t9Restored.resolveSwipeUp('2')?.text)
        assertEquals("？", t9Restored.resolveSwipeDown('2')?.text)
        assertNull(t9Restored.resolveSwipeDown('5'))
        assertEquals(com.typefree.ime.ime.EditorShortcutAction.SELECT_ALL, t9Restored.resolveLongPress('3')?.editorShortcut)
        assertEquals(KeyGestureActionType.T9_LETTER_STRIP, t9Restored.resolveLongPress('4')?.type)
    }

    @Test
    fun hideKeyboardGesture_badgesOptionsAnd26And9KeyJsonRoundTripPreserveDefaults() {
        val defaultBinding = KeyGestureBinding(KeyGestureActionType.HIDE_KEYBOARD)
        assertEquals("收起", defaultBinding.displayBadge())
        assertEquals("⌄", defaultBinding.compactKeycapBadge())
        assertEquals(
            "隐藏",
            KeyGestureBinding(KeyGestureActionType.HIDE_KEYBOARD, label = "隐藏").displayBadge()
        )
        assertEquals(
            "⌄",
            KeyGestureBinding(KeyGestureActionType.HIDE_KEYBOARD, label = "隐藏").compactKeycapBadge()
        )

        // Editor action kind catalog + trilingual titles + core type round-trip
        val kind = com.typefree.ime.ui.screens.KeyGestureActionKind.HIDE_KEYBOARD
        assertTrue(kind in com.typefree.ime.ui.screens.KeyGestureActionKind.STANDARD_OPTIONS)
        assertTrue(kind in com.typefree.ime.ui.screens.KeyGestureActionKind.optionsFor(isT9 = false, keyChar = 'q', gestureTab = 1))
        assertTrue(kind in com.typefree.ime.ui.screens.KeyGestureActionKind.optionsFor(isT9 = true, keyChar = '2', gestureTab = 2))
        assertEquals("收起键盘", kind.titleFor(com.typefree.ime.i18n.AppLang.ZH_CN))
        assertEquals("Hide Keyboard", kind.titleFor(com.typefree.ime.i18n.AppLang.EN))
        assertEquals("收起鍵盤", kind.titleFor(com.typefree.ime.i18n.AppLang.ZH_TW))
        assertEquals(KeyGestureActionType.HIDE_KEYBOARD, kind.toCoreType())
        assertEquals(kind, com.typefree.ime.ui.screens.KeyGestureActionKind.fromCoreType(KeyGestureActionType.HIDE_KEYBOARD))

        // Default profiles remain untouched (no key pre-bound to HIDE_KEYBOARD)
        val qwDef = KeyGestureConfig.defaultProfile(isChinese = true, showNumberRow = false)
        assertTrue(qwDef.swipeUpMap.values.none { it.type == KeyGestureActionType.HIDE_KEYBOARD })
        assertTrue(qwDef.swipeDownMap.values.none { it.type == KeyGestureActionType.HIDE_KEYBOARD })
        assertTrue(qwDef.longPressMap.values.none { it.type == KeyGestureActionType.HIDE_KEYBOARD })

        val t9Def = KeyGestureConfig.defaultT9Profile()
        assertTrue(t9Def.swipeUpMap.values.none { it.type == KeyGestureActionType.HIDE_KEYBOARD })
        assertTrue(t9Def.swipeDownMap.values.none { it.type == KeyGestureActionType.HIDE_KEYBOARD })
        assertTrue(t9Def.longPressMap.values.none { it.type == KeyGestureActionType.HIDE_KEYBOARD })

        // 26-key full JSON + delta JSON round-trip with HIDE_KEYBOARD
        val qwCustom = qwDef.copy(
            swipeDownMap = LinkedHashMap(qwDef.swipeDownMap).apply {
                put('m', KeyGestureBinding(KeyGestureActionType.HIDE_KEYBOARD, label = "收起"))
            }
        )
        val qwDelta = KeyGestureConfig.toDeltaJson(qwCustom, qwDef)
        assertTrue(qwDelta.contains("\"HIDE_KEYBOARD\""))
        val qwDecoded = KeyGestureConfig.fromJson(qwDelta, qwDef)
        assertEquals(KeyGestureActionType.HIDE_KEYBOARD, qwDecoded.resolveSwipeDown('m')?.type)
        assertEquals("⌄", qwDecoded.resolveSwipeDown('m')?.compactKeycapBadge())
        assertNull(qwDecoded.resolveSwipeDown('n'))

        // 9-key full JSON + delta JSON round-trip with HIDE_KEYBOARD
        val t9Custom = t9Def.copy(
            swipeDownMap = LinkedHashMap(t9Def.swipeDownMap).apply {
                put('0', KeyGestureBinding(KeyGestureActionType.HIDE_KEYBOARD, label = "收起"))
            },
            longPressMap = LinkedHashMap(t9Def.longPressMap).apply {
                put('9', KeyGestureBinding(KeyGestureActionType.HIDE_KEYBOARD, label = "收起"))
            }
        )
        val t9Delta = KeyGestureConfig.t9ToDeltaJson(t9Custom, t9Def)
        assertTrue(t9Delta.contains("\"HIDE_KEYBOARD\""))
        val t9Decoded = KeyGestureConfig.t9FromJson(t9Delta, t9Def)
        assertEquals(KeyGestureActionType.HIDE_KEYBOARD, t9Decoded.resolveSwipeDown('0')?.type)
        assertEquals(KeyGestureActionType.HIDE_KEYBOARD, t9Decoded.resolveLongPress('9')?.type)
        assertEquals(KeyGestureActionType.T9_LETTER_STRIP, t9Decoded.resolveLongPress('8')?.type)
    }
}
