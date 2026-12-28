package com.typefree.core.ime

import com.typefree.core.ime.coordinator.EnhancedCandidate
import com.typefree.core.ime.enhancer.Common8105RareCharFilter
import com.typefree.core.ime.enhancer.DoubleTapFlipResult
import com.typefree.core.ime.enhancer.DoubleTapPunctFlipTracker
import com.typefree.core.ime.enhancer.ShuangpinTrailingAuxBooster
import com.typefree.core.ime.enhancer.XiaoheAuxCodeFilter
import com.typefree.core.ime.policy.DesktopAppCompatRule
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExperimentalTypingEnhancementsTest {

    // =========================================================================
    // 1. 0.5s double-tap Chinese punctuation flip (default OFF, strict allowlist)
    // =========================================================================

    @Test
    fun `01_double_tap_flip_disabled_by_default_does_nothing`() {
        val tracker = DoubleTapPunctFlipTracker()
        assertNull(tracker.onIdlePunctuationKey('.', 1000L, enabled = false, asciiPunct = false))
        assertNull(tracker.onIdlePunctuationKey('.', 1100L, enabled = false, asciiPunct = false))
    }

    @Test
    fun `02_double_tap_flip_works_for_period_colon_semicolon_comma_within_500ms_only`() {
        for (ch in listOf('.', ':', ';', ',')) {
            val tracker = DoubleTapPunctFlipTracker()
            assertNull(tracker.onIdlePunctuationKey(ch, 1000L, enabled = true, asciiPunct = false))
            val flipped = tracker.onIdlePunctuationKey(ch, 1300L, enabled = true, asciiPunct = false)
            assertEquals("Expected flip for '$ch'", DoubleTapFlipResult(1, ch.toString()), flipped)

            // 3rd tap must NOT flip again immediately
            assertNull(tracker.onIdlePunctuationKey(ch, 1400L, enabled = true, asciiPunct = false))

            // Exceeding 500ms window (>500ms) does not flip
            val slowTracker = DoubleTapPunctFlipTracker()
            assertNull(slowTracker.onIdlePunctuationKey(ch, 1000L, enabled = true, asciiPunct = false))
            assertNull(slowTracker.onIdlePunctuationKey(ch, 1501L, enabled = true, asciiPunct = false))
        }
    }

    @Test
    fun `03_double_tap_flip_strictly_excludes_question_exclamation_and_ideographic_comma`() {
        val tracker = DoubleTapPunctFlipTracker()
        for (excluded in listOf('?', '!', '\\')) {
            assertNull(tracker.onIdlePunctuationKey(excluded, 1000L, enabled = true, asciiPunct = false))
            assertNull(
                "Excluded key '$excluded' MUST NEVER flip on double-tap (protects ？？ / ！！ / 、、)",
                tracker.onIdlePunctuationKey(excluded, 1100L, enabled = true, asciiPunct = false)
            )
        }
    }

    @Test
    fun `04_double_tap_flip_backs_off_under_unreliable_backspace_hosts`() {
        val tracker = DoubleTapPunctFlipTracker()
        val chromiumRule = DesktopAppCompatRule.CHROMIUM_WEBVIEW_DEFAULT
        val ideRule = DesktopAppCompatRule.IDE_OR_TERMINAL_DEFAULT

        assertNull(tracker.onIdlePunctuationKey('.', 1000L, enabled = true, asciiPunct = false, compatRule = chromiumRule))
        assertNull(tracker.onIdlePunctuationKey('.', 1150L, enabled = true, asciiPunct = false, compatRule = chromiumRule))

        assertNull(tracker.onIdlePunctuationKey(',', 2000L, enabled = true, asciiPunct = false, compatRule = ideRule))
        assertNull(tracker.onIdlePunctuationKey(',', 2150L, enabled = true, asciiPunct = false, compatRule = ideRule))
    }

    // =========================================================================
    // 2. Regular pinyin 8105 / 41448 layering + end-of-page relaxation
    // =========================================================================

    @Test
    fun `05_common_8105_filter_hides_rare_single_chars_but_never_clips_multi_char_phrases`() {
        val common8105 = setOf("苯", "酸", "你", "好", "布")
        val raw = listOf(
            EnhancedCandidate("苯磺酸"), // Multi-char phrase containing uncommon `磺` -> MUST NEVER BE CLIPPED
            EnhancedCandidate("布"),
            EnhancedCandidate("瓿"),    // Rare single char outside 8105 -> hidden in strict layer
            EnhancedCandidate("𩽾"),    // Ext-B rare single char -> hidden in strict layer
            EnhancedCandidate("饕餮")    // Multi-char phrase -> MUST NEVER BE CLIPPED
        )

        val strict = Common8105RareCharFilter.applyLayering(
            candidates = raw,
            common8105Chars = common8105,
            relaxRareCharsForCurrentSession = false
        )
        assertEquals(listOf("苯磺酸", "布", "饕餮"), strict.candidates.map { it.displayText })
        assertEquals(listOf(0, 1, 4), strict.originIndices)
        assertEquals(2, strict.hiddenRareCount)
        assertFalse(strict.rareCharsRelaxed)

        // End-of-page next-page press relaxes filter and appends rare single chars tagged `〔罕〕`
        val relaxed = Common8105RareCharFilter.applyLayering(
            candidates = raw,
            common8105Chars = common8105,
            relaxRareCharsForCurrentSession = true
        )
        assertEquals(listOf("苯磺酸", "布", "饕餮", "瓿", "𩽾"), relaxed.candidates.map { it.displayText })
        assertEquals(listOf(0, 1, 4, 2, 3), relaxed.originIndices)
        assertEquals(0, relaxed.hiddenRareCount)
        assertTrue(relaxed.rareCharsRelaxed)
        assertTrue(relaxed.candidates[3].codeHint.contains(Common8105RareCharFilter.RARE_TAG))
        assertTrue(relaxed.candidates[4].codeHint.contains(Common8105RareCharFilter.RARE_TAG))
        assertFalse(relaxed.candidates[0].codeHint.contains(Common8105RareCharFilter.RARE_TAG))
    }

    @Test
    fun `06_common_8105_filter_falls_back_when_all_candidates_are_rare_single_chars`() {
        val common8105 = setOf("你", "好")
        val allRare = listOf(EnhancedCandidate("瓿"), EnhancedCandidate("𩽾"))
        val res = Common8105RareCharFilter.applyLayering(
            candidates = allRare,
            common8105Chars = common8105,
            relaxRareCharsForCurrentSession = false
        )
        assertEquals(2, res.candidates.size)
        assertTrue(res.candidates.all { it.codeHint.contains(Common8105RareCharFilter.RARE_TAG) })
    }

    // =========================================================================
    // 3. Double-pinyin trailing direct auxiliary code (default OFF, double_pinyin* ONLY)
    // =========================================================================

    @Test
    fun `07_shuangpin_trailing_aux_boosts_matching_single_char_on_3_and_4_codes`() {
        val dpProfile = SchemaProfile.defaultSentencePinyin("double_pinyin_flypy", "小鹤双拼")
        val auxFilter = XiaoheAuxCodeFilter(
            mapOf(
                "泥" to listOf("db"),
                "拟" to listOf("fy"),
                "你" to listOf("rx")
            )
        )
        val baseLookup: (String) -> List<EnhancedCandidate> = { code ->
            if (code == "ni") {
                listOf(EnhancedCandidate("泥"), EnhancedCandidate("拟"), EnhancedCandidate("你"))
            } else {
                emptyList()
            }
        }

        // Single-char 3-code `nir` (ni + shape `r`): no valid high-freq 2-char word -> boosts `你` to #1
        val boosted3 = ShuangpinTrailingAuxBooster.tryBoost(
            profile = dpProfile,
            rawCode = "nir",
            currentCandidates = listOf(EnhancedCandidate("泥")),
            auxFilter = auxFilter,
            baseCandidatesProvider = baseLookup
        )
        assertNotNull(boosted3)
        assertEquals("你", boosted3!!.candidates[0].displayText)
        assertTrue(boosted3.candidates[0].codeHint.contains("形:r"))

        // Single-char 4-code `nirx` (ni + shape `rx`): no valid 2-char word -> boosts `你` to #1
        val boosted4 = ShuangpinTrailingAuxBooster.tryBoost(
            profile = dpProfile,
            rawCode = "nirx",
            currentCandidates = emptyList(),
            auxFilter = auxFilter,
            baseCandidatesProvider = baseLookup
        )
        assertNotNull(boosted4)
        assertEquals("你", boosted4!!.candidates[0].displayText)
        assertTrue(boosted4.candidates[0].codeHint.contains("形:rx"))
    }

    @Test
    fun `08_shuangpin_trailing_aux_never_jitters_during_continuous_sentence_typing`() {
        val dpProfile = SchemaProfile.defaultSentencePinyin("double_pinyin_flypy", "小鹤双拼")
        val auxFilter = XiaoheAuxCodeFilter(
            mapOf(
                "你" to listOf("rx"),
                "泥" to listOf("db"),
                "好" to listOf("nz"),
                "吗" to listOf("km")
            )
        )
        val freqTable = mapOf("你好" to 5000, "你好吗" to 1200)
        val baseLookup: (String) -> List<EnhancedCandidate> = { code ->
            when (code) {
                "ni" -> listOf(EnhancedCandidate("你"), EnhancedCandidate("泥"))
                "nihc" -> listOf(EnhancedCandidate("你好"))
                else -> emptyList()
            }
        }

        // 4-code `nihc` -> valid 2-char phrase `你好`: MUST NOT activate trailing aux
        assertNull(
            ShuangpinTrailingAuxBooster.tryBoost(
                profile = dpProfile,
                rawCode = "nihc",
                currentCandidates = listOf(EnhancedCandidate("你好")),
                auxFilter = auxFilter,
                baseCandidatesProvider = baseLookup,
                wordFrequencyLookup = { freqTable[it] ?: 0 }
            )
        )

        // 5-code `nihcm` -> high-freq 3-char continuation `你好吗`: MUST NOT jitter mid-sentence
        assertNull(
            ShuangpinTrailingAuxBooster.tryBoost(
                profile = dpProfile,
                rawCode = "nihcm",
                currentCandidates = listOf(EnhancedCandidate("你好吗")),
                auxFilter = auxFilter,
                baseCandidatesProvider = baseLookup,
                wordFrequencyLookup = { freqTable[it] ?: 0 }
            )
        )

        // 6-code `nihcma` -> full 3-char sentence `你好吗`: MUST NOT activate
        assertNull(
            ShuangpinTrailingAuxBooster.tryBoost(
                profile = dpProfile,
                rawCode = "nihcma",
                currentCandidates = listOf(EnhancedCandidate("你好吗")),
                auxFilter = auxFilter,
                baseCandidatesProvider = baseLookup,
                wordFrequencyLookup = { freqTable[it] ?: 0 }
            )
        )
    }

    @Test
    fun `09_shuangpin_trailing_aux_strictly_ignores_full_pinyin_and_codetables`() {
        val auxFilter = XiaoheAuxCodeFilter(mapOf("你" to listOf("rx")))
        val baseLookup: (String) -> List<EnhancedCandidate> = { listOf(EnhancedCandidate("你")) }

        assertNull(
            ShuangpinTrailingAuxBooster.tryBoost(
                profile = SchemaProfile.defaultSentencePinyin("rime_ice"),
                rawCode = "nir",
                currentCandidates = emptyList(),
                auxFilter = auxFilter,
                baseCandidatesProvider = baseLookup
            )
        )
        assertNull(
            ShuangpinTrailingAuxBooster.tryBoost(
                profile = SchemaProfile.defaultXiaoheFlypy(),
                rawCode = "nir",
                currentCandidates = emptyList(),
                auxFilter = auxFilter,
                baseCandidatesProvider = baseLookup
            )
        )
    }

    @Test
    fun `10_pinyin_partial_segment_preserves_confirmed_prefix_on_punct_topup_and_skips_full_buffer_injections`() {
        val port = object : com.typefree.core.ime.coordinator.RimeCoreSessionPort {
            var raw = ""
            var preedit = ""
            var currentCands = emptyList<Pair<String, String>>()
            private val opts = mutableMapOf<String, Boolean>()

            override fun sendChar(ch: Char): com.typefree.core.ime.coordinator.RimeDecodeFrame {
                raw += ch
                preedit = if (raw == "moren") "mo ren" else raw
                currentCands = if (raw == "moren") listOf("默认" to "", "摸" to "") else listOf("摸" to "")
                return currentFrame(24)
            }

            override fun sendBackspace(): com.typefree.core.ime.coordinator.RimeDecodeFrame {
                if (raw.isNotEmpty()) raw = raw.dropLast(1)
                preedit = raw
                return currentFrame(24)
            }

            override fun selectCandidate(index: Int): Pair<String?, com.typefree.core.ime.coordinator.RimeDecodeFrame> {
                if (raw == "moren" && preedit == "mo ren" && index == 1) {
                    preedit = "摸 ren"
                    currentCands = listOf("人" to "", "仁" to "")
                    return null to currentFrame(24)
                }
                val chosen = currentCands.getOrNull(index)?.first.orEmpty()
                val prefix = if (preedit.startsWith("摸 ")) "摸" else ""
                raw = ""
                preedit = ""
                currentCands = emptyList()
                return (prefix + chosen) to currentFrame(24)
            }

            override fun commitCurrentComposition(): String? {
                val top = currentCands.firstOrNull()?.first.orEmpty()
                val prefix = if (preedit.startsWith("摸 ")) "摸" else ""
                val out = (prefix + top).ifEmpty { null }
                raw = ""
                preedit = ""
                currentCands = emptyList()
                return out
            }

            override fun clearComposition() {
                raw = ""
                preedit = ""
                currentCands = emptyList()
            }

            override fun currentFrame(maxCandidates: Int): com.typefree.core.ime.coordinator.RimeDecodeFrame =
                com.typefree.core.ime.coordinator.RimeDecodeFrame(
                    rawInput = raw,
                    preedit = preedit,
                    candidates = currentCands
                )

            override fun moveCursor(left: Boolean): com.typefree.core.ime.coordinator.RimeDecodeFrame = currentFrame(24)
            override fun sendEditKey(keysym: Int, mask: Int): com.typefree.core.ime.coordinator.RimeDecodeFrame = currentFrame(24)
            override fun setOption(option: String, value: Boolean) { opts[option] = value }
            override fun getOption(option: String): Boolean = opts[option] ?: false
        }

        val coord = com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultSentencePinyin("rime_ice"),
            rimePort = port
        )
        coord.updateExtraUserWordsByCode(mapOf("moren" to listOf("整串自定义词")))
        coord.updateTempUserWordsByCode(mapOf("moren" to listOf("整串临时词")))

        for (c in "moren") coord.onCharKey(c, 1000L)
        assertEquals("摸", coord.extractConfirmedPinyinPrefix("摸 ren"))
        assertEquals("", coord.extractConfirmedPinyinPrefix("mo ren"))

        // Before selecting segment 1, full-buffer extra word is present
        val seg1Cands = coord.snapshotUi(1000L).candidates
        assertTrue(seg1Cands.any { it.commitText == "整串自定义词" })
        val moIdx = seg1Cands.indexOfFirst { it.commitText == "摸" }
        assertTrue("Expected 摸 in seg1 candidates, got ${seg1Cands.map { it.commitText }}", moIdx >= 0)

        // Select `摸` -> advances to `preedit = "摸 ren"`, full-buffer injections MUST be suppressed
        val seg1 = coord.selectCandidate(moIdx, 1000L)
        assertTrue(seg1 is com.typefree.core.ime.coordinator.CoordinatorKeyOutcome.Consumed)
        val seg2Cands = coord.snapshotUi(1000L).candidates.map { it.commitText }
        assertEquals(listOf("人", "仁"), seg2Cands)

        // Pressing `,` while composing segment 2 commits `摸人，` (never drops `摸`)
        val commaCommit = coord.onCharKey(',', 1000L) as com.typefree.core.ime.coordinator.CoordinatorKeyOutcome.Commit
        val composite = commaCommit.action as com.typefree.core.ime.coordinator.CommitAction.Composite
        val committedText = composite.steps.filterIsInstance<com.typefree.core.ime.coordinator.CommitAction.PlainText>()
            .joinToString("") { it.text }
        assertEquals("摸人，", committedText)
    }
}
