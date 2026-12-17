package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.CoordinatorModeBadge
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.enhancer.QuoteGuideMode
import com.typefree.core.ime.enhancer.VModeAndStrokeHelper
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteGuideModeTest {

    private class SimpleRimePort(
        private val dict: Map<String, List<Pair<String, String>>> = emptyMap(),
        var asciiPunct: Boolean = false
    ) : RimeCoreSessionPort {
        private val buf = StringBuilder()

        override fun sendChar(ch: Char): RimeDecodeFrame {
            buf.append(ch)
            return currentFrame()
        }

        override fun sendBackspace(): RimeDecodeFrame {
            if (buf.isNotEmpty()) buf.deleteCharAt(buf.length - 1)
            return currentFrame()
        }

        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> {
            val out = dict[buf.toString()]?.getOrNull(index)?.first
            buf.clear()
            return out to RimeDecodeFrame()
        }

        override fun commitCurrentComposition(): String? = buf.toString().also { buf.clear() }.ifEmpty { null }
        override fun clearComposition() { buf.clear() }
        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame {
            val raw = buf.toString()
            return RimeDecodeFrame(raw, raw, dict[raw].orEmpty())
        }
        override fun setOption(option: String, value: Boolean) {
            if (option == "ascii_punct") asciiPunct = value
        }
        override fun getOption(option: String): Boolean = if (option == "ascii_punct") asciiPunct else false
    }

    @Test
    fun `01_vmode_year_month_branch_preserves_decimal_and_rmb_uppercase`() {
        val ym = VModeAndStrokeHelper.evaluateVMode("v2026.12", isDoublePinyin = false)
        assertNotNull(ym)
        val texts = ym!!.map { it.first }
        assertEquals("2026年12月", texts[0])
        assertEquals("二〇二六年十二月", texts[1])
        assertTrue("Expected decimal lowercase in $texts", texts.contains("二千零二十六点一二"))
        assertTrue("Expected RMB uppercase in $texts", texts.contains("贰仟零贰拾陆元壹角贰分"))

        val ymSingle = VModeAndStrokeHelper.evaluateVMode("v2026.5", isDoublePinyin = false)!!
        assertEquals("2026年5月", ymSingle[0].first)
        assertEquals("二〇二六年五月", ymSingle[1].first)
        assertTrue(ymSingle.any { it.first == "贰仟零贰拾陆元伍角整" })

        // Ordinary decimal outside year/month bounds MUST NOT emit year-month
        val normalDecimal = VModeAndStrokeHelper.evaluateVMode("v1234.56", isDoublePinyin = false)!!
        assertFalse(normalDecimal.any { it.first.contains("年") && it.first.contains("月") })
        assertTrue(normalDecimal.any { it.first == "壹仟贰佰叁拾肆元伍角陆分" })
    }

    @Test
    fun `02_route1_double_quote_commits_centered_chinese_pair_or_ascii_quote`() {
        val port = SimpleRimePort()
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = port
        )

        // Chinese punctuation mode: `''` -> PairedText("‘", "’")
        val first = coord.onCharKey('\'') as CoordinatorKeyOutcome.Consumed
        assertTrue(coord.isQuoteGuideActive)
        assertEquals(CoordinatorModeBadge.QUOTE_GUIDE, first.ui.badge)
        assertEquals("'", first.ui.preedit)

        val second = coord.onCharKey('\'') as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PairedText("‘", "’"), second.action)
        assertFalse(coord.isQuoteGuideActive)
        assertFalse(coord.isComposing)

        // ASCII punctuation mode: `''` -> PlainText("'")
        port.asciiPunct = true
        coord.onCharKey('\'')
        val asciiOut = coord.onCharKey('\'') as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("'"), asciiOut.action)
        assertFalse(coord.isQuoteGuideActive)
    }

    @Test
    fun `03_route2_digit_equals_paren_routes_to_vmode_date_year_month_rmb_and_math`() {
        val port = SimpleRimePort()
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = port
        )

        // '2026.12 -> year-month + RMB uppercase
        for (c in "'2026.12") coord.onCharKey(c)
        val ymSnap = coord.snapshotUi()
        assertEquals("'2026.12", ymSnap.preedit)
        assertEquals("2026年12月", ymSnap.candidates[0].commitText)
        assertEquals("二〇二六年十二月", ymSnap.candidates[1].commitText)
        assertTrue(ymSnap.candidates.any { it.commitText == "贰仟零贰拾陆元壹角贰分" })
        val commitYm = coord.onSpace() as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("2026年12月"), commitYm.action)
        assertFalse(coord.isQuoteGuideActive)

        // '=(125+37)*8 -> 1296
        for (c in "'=(125+37)*8") coord.onCharKey(c)
        assertEquals("1296", coord.snapshotUi().candidates[0].commitText)
        val mathCommit = coord.onSpace() as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("1296"), mathCommit.action)

        // '(2+3)*4 -> 20
        for (c in "'(2+3)*4") coord.onCharKey(c)
        assertEquals("20", coord.snapshotUi().candidates[0].commitText)
        coord.onEscape()
        assertFalse(coord.isQuoteGuideActive)
    }

    @Test
    fun `04_route3_one_to_four_lowercase_penetrates_full_code_rare_char_and_resets`() {
        val port = SimpleRimePort()
        val engine = DirectCommandEngine(
            reverseLookupMap = mapOf(
                "瓿" to listOf("bulw"),
                "鹤" to listOf("hebn")
            )
        )
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = port,
            directCommandEngine = engine
        )

        for (c in "'bulw") coord.onCharKey(c)
        val snap = coord.snapshotUi()
        assertEquals("瓿", snap.candidates[0].commitText)
        assertEquals("全码", snap.candidates[0].codeHint)
        assertEquals("bulw", snap.candidates[1].commitText)
        assertEquals("英文", snap.candidates[1].codeHint)

        val picked = coord.onSpace() as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("瓿"), picked.action)
        assertFalse(coord.isQuoteGuideActive)
        assertFalse(coord.isComposing)
    }

    @Test
    fun `05_route4_english_raw_and_trie_completion_ordering`() {
        val port = SimpleRimePort()
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = port,
            quoteGuideMode = QuoteGuideMode(
                fullCodeToCharsMap = mapOf("cod" to listOf("码"))
            )
        )

        // 1..4 lowercase with Hanzi hit -> Hanzi first, raw string second, English completions after
        for (c in "'cod") coord.onCharKey(c)
        val mixedTexts = coord.snapshotUi().candidates.map { it.commitText }
        assertEquals("码", mixedTexts[0])
        assertEquals("cod", mixedTexts[1])
        assertTrue("Expected 'code' in $mixedTexts", mixedTexts.contains("code"))
        coord.reset()

        // Uppercase / >4 chars / symbols -> raw string ranks #1 (no Hanzi penetration)
        for (c in "'GitHub") coord.onCharKey(c)
        assertEquals("GitHub", coord.snapshotUi().candidates[0].commitText)
        coord.reset()

        for (c in "'foo-bar_1") coord.onCharKey(c)
        assertEquals("foo-bar_1", coord.snapshotUi().candidates[0].commitText)
        coord.reset()

        for (c in "'kotlin") coord.onCharKey(c)
        assertEquals("kotlin", coord.snapshotUi().candidates[0].commitText)
    }

    @Test
    fun `06_route5_second_apostrophe_or_enter_force_commits_raw_english_and_exits`() {
        val port = SimpleRimePort()
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = port,
            quoteGuideMode = QuoteGuideMode(fullCodeToCharsMap = mapOf("bulw" to listOf("瓿")))
        )

        // Closing `'` commits raw `bulw` even though `瓿` is candidate #1
        for (c in "'bulw") coord.onCharKey(c)
        val closeQuote = coord.onCharKey('\'') as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("bulw"), closeQuote.action)
        assertFalse(coord.isQuoteGuideActive)

        // Enter commits raw `TypeFree` and exits
        for (c in "'TypeFree") coord.onCharKey(c)
        val enterCommit = coord.onEnter() as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("TypeFree"), enterCommit.action)
        assertFalse(coord.isQuoteGuideActive)
    }

    @Test
    fun `07_sentence_pinyin_supports_idle_quote_guide_and_preserves_xian_delimiter`() {
        // Real rime_ice speller/alphabet excludes `'` (it lives in delimiter)
        val rimeIceProfile = SchemaProfile.defaultSentencePinyin("rime_ice", "雾凇拼音")
            .copy(spellerAlphabet = "abcdefghijklmnopqrstuvwxyz")
        val port = SimpleRimePort(
            dict = mapOf(
                "xi" to listOf("西" to "", "喜" to "", "系" to ""),
                "xi'an" to listOf("西安" to "")
            )
        )
        val coord = TypeFreeKeyCoordinator(profile = rimeIceProfile, rimePort = port)

        // Idle `'` in SENTENCE_PINYIN enters QuoteGuideMode -> supports '' paired quote, '2026.12, 'TypeFree
        coord.onCharKey('\'')
        assertTrue(coord.isQuoteGuideActive)
        val paired = coord.onCharKey('\'') as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PairedText("‘", "’"), paired.action)
        assertFalse(coord.isQuoteGuideActive)

        for (c in "'2026.12") coord.onCharKey(c)
        val ym = coord.onSpace() as CoordinatorKeyOutcome.Commit
        assertEquals("2026年12月", (ym.action as CommitAction.PlainText).text)
        assertFalse(coord.isQuoteGuideActive)

        for (c in "'TypeFree") coord.onCharKey(c)
        val eng = coord.onEnter() as CoordinatorKeyOutcome.Commit
        assertEquals("TypeFree", (eng.action as CommitAction.PlainText).text)
        assertFalse(coord.isQuoteGuideActive)

        // Composing `xi'an` STILL preserves `'` syllable separator and produces 西安
        for (c in "xi'an") coord.onCharKey(c)
        assertFalse(coord.isQuoteGuideActive)
        assertEquals("xi'an", coord.snapshotUi().rawCode)
        assertEquals("西安", coord.snapshotUi().candidates[0].commitText)
        val commitXian = coord.onSpace() as CoordinatorKeyOutcome.Commit
        assertEquals("西安", (commitXian.action as CommitAction.PlainText).text)

        // Disabling quoteGuideEnabled restores direct single quote on idle `'`
        coord.setQuoteGuideEnabled(false)
        val idleQuote = coord.onCharKey('\'') as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("‘"), idleQuote.action)
        assertFalse(coord.isQuoteGuideActive)
    }

    @Test
    fun `08_disabling_quote_guide_restores_direct_chinese_single_quote_on_codetable`() {
        val port = SimpleRimePort()
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile("wubi86", "五笔86", SchemaArchetype.FIXED_SHAPECODE),
            rimePort = port
        )

        // Enabled by default on FIXED_SHAPECODE
        coord.onCharKey('\'')
        assertTrue(coord.isQuoteGuideActive)
        coord.onEscape()

        // Disabled -> directly commits alternating Chinese single quotes
        coord.setQuoteGuideEnabled(false)
        val q1 = coord.onCharKey('\'') as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("‘"), q1.action)
        assertFalse(coord.isQuoteGuideActive)
        val q2 = coord.onCharKey('\'') as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("’"), q2.action)
    }
}
