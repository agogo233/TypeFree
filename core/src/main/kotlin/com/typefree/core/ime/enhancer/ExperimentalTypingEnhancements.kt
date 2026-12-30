package com.typefree.core.ime.enhancer

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.EnhancedCandidate
import com.typefree.core.ime.policy.DesktopAppCompatRule
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaProfile
import java.util.Locale

data class DoubleTapFlipResult(
    val deleteBackwardCount: Int,
    val commitText: String
)

/**
 * Experimental opt-in (`default = false`) 0.5-second same-key Chinese punctuation double-tap flipper.
 *
 * Hard safety invariants:
 * - Strictly restricted to `.` (`。`), `:` (`：`), `;` (`；`), `,` (`，`).
 * - Strictly EXCLUDES `?` (`？`), `!` (`！`), `\` (`、`) so consecutive `？？` / `！！` are NEVER broken.
 * - Automatically backs off on hosts whose [DesktopAppCompatRule.allowAutoBackspaceReedit] is false
 *   (e.g. Chromium/Electron/WebView/IDE hosts without reliable synthetic backspace).
 */
class DoubleTapPunctFlipTracker(
    private val windowMs: Long = DEFAULT_WINDOW_MS
) {
    private var lastKey: Char? = null
    private var lastTimestampMs: Long = Long.MIN_VALUE

    fun reset() {
        lastKey = null
        lastTimestampMs = Long.MIN_VALUE
    }

    fun onIdlePunctuationKey(
        ch: Char,
        nowMillis: Long,
        enabled: Boolean,
        asciiPunct: Boolean,
        compatRule: DesktopAppCompatRule = DesktopAppCompatRule.NATIVE_STANDARD_DEFAULT
    ): DoubleTapFlipResult? {
        if (!enabled || asciiPunct || !compatRule.allowAutoBackspaceReedit) {
            reset()
            return null
        }
        if (ch !in ALLOWED_FLIP_KEYS) {
            reset()
            return null
        }
        val prev = lastKey
        val elapsed = nowMillis - lastTimestampMs
        if (prev == ch && elapsed in 0L..windowMs) {
            reset()
            return DoubleTapFlipResult(
                deleteBackwardCount = 1,
                commitText = ch.toString()
            )
        }
        lastKey = ch
        lastTimestampMs = nowMillis
        return null
    }

    companion object {
        const val DEFAULT_WINDOW_MS: Long = 500L

        /** Strictly limited to `。` / `：` / `；` / `，`; NEVER includes `?`, `!`, `\`. */
        val ALLOWED_FLIP_KEYS: Set<Char> = setOf('.', ':', ';', ',')

        val EXCLUDED_KEYS: Set<Char> = setOf('?', '!', '\\')
    }
}

data class Layered8105Result(
    val candidates: List<EnhancedCandidate>,
    val hiddenRareCount: Int,
    val rareCharsRelaxed: Boolean,
    val originIndices: List<Int> = emptyList()
)

/**
 * Experimental opt-in (`default = false`) 8105 / 41448 single-character layering filter for regular
 * pinyin schemas (`SENTENCE_PINYIN`).
 *
 * Invariants:
 * - NEVER filters multi-character words/phrases (e.g. `苯磺酸` stays untouched even if a constituent
 *   character is uncommon).
 * - Filters only rare single CJK characters outside `common8105Chars` while
 *   `relaxRareCharsForCurrentSession == false`.
 * - When relaxed on end-of-page next-page press, appends rare single characters tagged with `〔罕〕`.
 */
object Common8105RareCharFilter {

    const val RARE_TAG = "〔罕〕"

    fun applyLayering(
        candidates: List<EnhancedCandidate>,
        common8105Chars: Set<String>,
        relaxRareCharsForCurrentSession: Boolean
    ): Layered8105Result {
        if (candidates.isEmpty() || common8105Chars.isEmpty()) {
            return Layered8105Result(
                candidates = candidates,
                hiddenRareCount = 0,
                rareCharsRelaxed = relaxRareCharsForCurrentSession,
                originIndices = candidates.indices.toList()
            )
        }

        val commonLayer = ArrayList<EnhancedCandidate>(candidates.size)
        val commonIndices = ArrayList<Int>(candidates.size)
        val rareSingleChars = ArrayList<EnhancedCandidate>()
        val rareIndices = ArrayList<Int>()

        candidates.forEachIndexed { idx, cand ->
            val word = cand.commitText.ifEmpty { cand.displayText }
            if (isRareSingleCjkChar(word, common8105Chars)) {
                rareSingleChars.add(cand)
                rareIndices.add(idx)
            } else {
                commonLayer.add(cand)
                commonIndices.add(idx)
            }
        }

        if (rareSingleChars.isEmpty()) {
            return Layered8105Result(
                candidates = commonLayer,
                hiddenRareCount = 0,
                rareCharsRelaxed = relaxRareCharsForCurrentSession,
                originIndices = commonIndices
            )
        }

        // If every single candidate is a rare single char, never show an empty candidate bar
        if (commonLayer.isEmpty() || relaxRareCharsForCurrentSession) {
            val taggedRare = rareSingleChars.map(::tagRareCandidate)
            return Layered8105Result(
                candidates = commonLayer + taggedRare,
                hiddenRareCount = 0,
                rareCharsRelaxed = true,
                originIndices = commonIndices + rareIndices
            )
        }

        return Layered8105Result(
            candidates = commonLayer,
            hiddenRareCount = rareSingleChars.size,
            rareCharsRelaxed = false,
            originIndices = commonIndices
        )
    }

    fun isRareSingleCjkChar(text: String, common8105Chars: Set<String>): Boolean {
        if (text.isEmpty() || common8105Chars.isEmpty()) return false
        if (!Utf8Safety.isSingleCharacter(text)) return false
        val cp = text.codePointAt(0)
        if (!Utf8Safety.isCjkCodePoint(cp)) return false
        return text !in common8105Chars
    }

    private fun tagRareCandidate(cand: EnhancedCandidate): EnhancedCandidate {
        val hint = cand.codeHint.trim()
        val taggedHint = when {
            hint.contains(RARE_TAG) -> hint
            hint.isEmpty() -> RARE_TAG
            else -> "$hint $RARE_TAG"
        }
        return cand.copy(codeHint = taggedHint)
    }
}

data class TrailingAuxBoostResult(
    val baseCode: String,
    val auxCode: String,
    val candidates: List<EnhancedCandidate>,
    val originIndices: List<Int?> = emptyList()
)

/**
 * Experimental opt-in (`default = false`, double-pinyin ONLY) trailing direct auxiliary shape-code
 * booster backed by [XiaoheAuxCodeFilter].
 *
 * Anti-jitter contract:
 * - Only active on `double_pinyin*` (`SENTENCE_PINYIN`) schemas.
 * - Never activates when `currentCandidates` already contains a valid high-frequency multi-character
 *   double-pinyin continuation covering the full syllable length (e.g. `nihc` -> `你好`, `nihcm` ->
 *   `你好吗`, `nihcma` -> `你好吗`), preventing mid-sentence initial-consonant candidate jitter.
 * - Activates cleanly on single-char 3/4-code states (e.g. `nir` / `nire` -> `你`) or when trailing
 *   1-2 keys cannot form a high-frequency valid double-pinyin continuation word.
 */
object ShuangpinTrailingAuxBooster {

    fun isDoublePinyinProfile(profile: SchemaProfile): Boolean {
        return profile.archetype == SchemaArchetype.SENTENCE_PINYIN &&
            profile.schemaId.startsWith("double_pinyin")
    }

    fun tryBoost(
        profile: SchemaProfile,
        rawCode: String,
        currentCandidates: List<EnhancedCandidate>,
        auxFilter: XiaoheAuxCodeFilter,
        baseCandidatesProvider: (baseCode: String) -> List<EnhancedCandidate>,
        wordFrequencyLookup: ((String) -> Int)? = null,
        highFreqThreshold: Int = DEFAULT_HIGH_FREQ_THRESHOLD
    ): TrailingAuxBoostResult? {
        if (!isDoublePinyinProfile(profile)) return null
        if (auxFilter.charCount == 0) return null
        val clean = rawCode.trim().lowercase(Locale.ROOT)
        if (clean.length < 3 || !clean.all { it in 'a'..'z' }) return null

        val auxLen = if (clean.length % 2 == 1) 1 else 2
        val baseLen = clean.length - auxLen
        if (baseLen < 2 || baseLen % 2 != 0) return null

        val expectedFullChars = (clean.length + 1) / 2
        if (hasHighFreqValidContinuation(currentCandidates, expectedFullChars, wordFrequencyLookup, highFreqThreshold)) {
            return null
        }

        val baseCode = clean.substring(0, baseLen)
        val auxCode = clean.substring(baseLen)
        val baseCands = baseCandidatesProvider(baseCode)
        if (baseCands.isEmpty()) return null

        val matched = ArrayList<EnhancedCandidate>()
        val seen = HashSet<String>()
        for (cand in baseCands) {
            val word = cand.commitText.ifEmpty { cand.displayText }
            if (auxFilter.matches(word, auxCode) && seen.add(word)) {
                val hint = cand.codeHint.trim()
                val auxTag = "形:$auxCode"
                val mergedHint = if (hint.isEmpty()) auxTag else "$auxTag · $hint"
                matched.add(
                    cand.copy(
                        codeHint = mergedHint,
                        action = CommitAction.PlainText(word, fromRimeNative = false)
                    )
                )
            }
        }
        if (matched.isEmpty()) return null

        val merged = ArrayList<EnhancedCandidate>(matched.size + currentCandidates.size)
        val mergedOriginIndices = ArrayList<Int?>(matched.size + currentCandidates.size)
        merged.addAll(matched)
        repeat(matched.size) { mergedOriginIndices.add(null) }
        currentCandidates.forEachIndexed { origIdx, orig ->
            val word = orig.commitText.ifEmpty { orig.displayText }
            if (seen.add(word)) {
                merged.add(orig)
                mergedOriginIndices.add(origIdx)
            }
        }
        return TrailingAuxBoostResult(
            baseCode = baseCode,
            auxCode = auxCode,
            candidates = merged,
            originIndices = mergedOriginIndices
        )
    }

    private fun hasHighFreqValidContinuation(
        candidates: List<EnhancedCandidate>,
        expectedFullChars: Int,
        wordFrequencyLookup: ((String) -> Int)?,
        highFreqThreshold: Int
    ): Boolean {
        if (candidates.isEmpty()) return false
        val inspectCount = minOf(3, candidates.size)
        for (i in 0 until inspectCount) {
            val cand = candidates[i]
            val text = cand.commitText.ifEmpty { cand.displayText }
            val visibleLen = Utf8Safety.countVisibleCharacters(text)
            if (visibleLen < expectedFullChars) continue
            // Exact multi-char phrase covering all typed syllables -> valid double-pinyin continuation!
            val isCompletion = cand.codeHint.trim().startsWith("~")
            if (wordFrequencyLookup != null) {
                val freq = wordFrequencyLookup(text)
                if (freq >= highFreqThreshold) return true
                // If frequency table doesn't know a longer phrase (>=2 chars) at rank 0 and it's exact, treat carefully:
                if (i == 0 && !isCompletion && freq > 0) return true
            } else {
                // Without external frequency table, top-ranked multi-char exact phrase covering all syllables blocks jitter
                if (i == 0 && !isCompletion) return true
            }
        }
        return false
    }

    const val DEFAULT_HIGH_FREQ_THRESHOLD: Int = 100
}
