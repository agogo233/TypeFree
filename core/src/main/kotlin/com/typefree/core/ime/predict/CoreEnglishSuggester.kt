package com.typefree.core.ime.predict

import com.typefree.core.ime.enhancer.EnglishWordTrie
import com.typefree.core.ime.enhancer.UserEnglishLexiconStore
import com.typefree.core.spi.SystemClockProvider
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.ln

/**
 * Compact static English next-word bigram table loaded lazily from `/typefree/en/en_bigrams_compact.tsv`.
 */
class EnglishBigramTable(
    private val rows: Map<String, List<ScoredEnglishNextWord>>
) {
    data class ScoredEnglishNextWord(
        val canonicalWord: String,
        val lowerWord: String,
        val probability: Float
    )

    val predecessorCount: Int
        get() = rows.size

    fun queryNextWords(
        prevWord: String,
        prefixFilter: String = "",
        limit: Int = 5
    ): List<ScoredEnglishNextWord> {
        if (limit <= 0 || rows.isEmpty()) return emptyList()
        val prevLower = prevWord.trim().lowercase(Locale.ROOT)
        if (prevLower.isEmpty()) return emptyList()
        val hits = rows[prevLower] ?: return emptyList()
        val filterLower = prefixFilter.trim().lowercase(Locale.ROOT)
        if (filterLower.isEmpty()) {
            return if (hits.size <= limit) hits else hits.subList(0, limit)
        }
        val filtered = ArrayList<ScoredEnglishNextWord>(minOf(limit, hits.size))
        for (h in hits) {
            if (h.lowerWord.startsWith(filterLower)) {
                filtered.add(h)
                if (filtered.size >= limit) break
            }
        }
        return filtered
    }

    companion object {
        const val BIGRAMS_RESOURCE_PATH = "/typefree/en/en_bigrams_compact.tsv"

        private val DEFAULT_INSTANCE: EnglishBigramTable by lazy {
            val stream = EnglishBigramTable::class.java.getResourceAsStream(BIGRAMS_RESOURCE_PATH)
                ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(BIGRAMS_RESOURCE_PATH.removePrefix("/"))
            if (stream != null) {
                val parsed = runCatching { stream.use(::parseTsvStream) }.getOrNull()
                if (!parsed.isNullOrEmpty()) {
                    return@lazy EnglishBigramTable(parsed)
                }
            }
            EnglishBigramTable(FALLBACK_BIGRAMS)
        }

        @JvmStatic
        fun defaultBuiltIn(): EnglishBigramTable = DEFAULT_INSTANCE

        @JvmStatic
        fun parseTsvStream(input: InputStream): Map<String, List<ScoredEnglishNextWord>> {
            val map = HashMap<String, List<ScoredEnglishNextWord>>(6_800)
            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        val parts = trimmed.split('\t')
                        if (parts.size >= 2) {
                            val prev = parts[0].trim().lowercase(Locale.ROOT)
                            if (prev.isNotEmpty()) {
                                val list = ArrayList<ScoredEnglishNextWord>(parts.size - 1)
                                for (i in 1 until parts.size) {
                                    val cell = parts[i].trim()
                                    if (cell.isEmpty()) continue
                                    val colon = cell.indexOf(':')
                                    val word = if (colon > 0) cell.substring(0, colon).trim() else cell
                                    val prob = if (colon > 0) {
                                        cell.substring(colon + 1).trim().toFloatOrNull()?.coerceIn(0.001f, 0.99f) ?: 0.05f
                                    } else {
                                        (0.45f - (i - 1) * 0.08f).coerceAtLeast(0.05f)
                                    }
                                    if (word.isNotEmpty()) {
                                        list.add(
                                            ScoredEnglishNextWord(
                                                canonicalWord = word,
                                                lowerWord = word.lowercase(Locale.ROOT),
                                                probability = prob
                                            )
                                        )
                                    }
                                }
                                if (list.isNotEmpty()) {
                                    map[prev] = list
                                }
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }
            return map
        }

        private val FALLBACK_BIGRAMS: Map<String, List<ScoredEnglishNextWord>> by lazy {
            mapOf(
                "thank" to listOf(
                    ScoredEnglishNextWord("you", "you", 0.92f),
                    ScoredEnglishNextWord("god", "god", 0.04f)
                ),
                "looking" to listOf(
                    ScoredEnglishNextWord("forward", "forward", 0.47f),
                    ScoredEnglishNextWord("for", "for", 0.32f),
                    ScoredEnglishNextWord("at", "at", 0.10f)
                ),
                "by" to listOf(
                    ScoredEnglishNextWord("the", "the", 0.52f),
                    ScoredEnglishNextWord("default", "default", 0.04f)
                ),
                "feel" to listOf(
                    ScoredEnglishNextWord("free", "free", 0.36f),
                    ScoredEnglishNextWord("like", "like", 0.30f)
                )
            )
        }
    }
}

data class CoreEnglishSuggestion(
    val prefix: String,
    val replaceLength: Int,
    val suggestions: List<String>,
    val prevWord: String? = null
)

data class EnglishCursorContext(
    val prevWord: String?,
    val activePrefix: String
)

/**
 * Pure Kotlin JVM 17 shared English prefix completion, post-space next-word Bigram association,
 * 1-letter contextual prefix filtering, and 1-edit QWERTY/transposition/omission fuzzy suggester.
 *
 * Shared across Android and Desktop (`macOS` + `Windows`) with zero platform dependencies.
 */
class CoreEnglishSuggester @JvmOverloads constructor(
    private val customTrie: EnglishWordTrie? = null,
    private var userEnglishStore: UserEnglishLexiconStore? = null,
    private val bigramTable: EnglishBigramTable = EnglishBigramTable.defaultBuiltIn()
) {

    fun setUserEnglishLexiconStore(store: UserEnglishLexiconStore?) {
        userEnglishStore = store
    }

    fun getUserEnglishLexiconStore(): UserEnglishLexiconStore? = userEnglishStore

    fun suggestForBeforeCursor(
        textBeforeCursor: String,
        limit: Int = 6,
        nextWordLimit: Int = DEFAULT_NEXT_WORD_LIMIT,
        nowMs: Long = SystemClockProvider.nowMs()
    ): CoreEnglishSuggestion? {
        if (limit <= 0 || textBeforeCursor.isEmpty()) return null
        val ctx = extractCursorContext(textBeforeCursor) ?: return null

        if (ctx.activePrefix.isEmpty()) {
            val prev = ctx.prevWord ?: return null
            val nextWords = suggestNextWords(
                prevWord = prev,
                limit = minOf(limit, nextWordLimit.coerceAtLeast(1)),
                nowMs = nowMs
            )
            if (nextWords.isEmpty()) return null
            return CoreEnglishSuggestion(
                prefix = "",
                replaceLength = 0,
                suggestions = nextWords,
                prevWord = prev
            )
        }

        if (ctx.activePrefix.length == 1 && ctx.prevWord == null) {
            return null
        }

        val words = suggestWords(
            prefix = ctx.activePrefix,
            limit = limit,
            prevWord = ctx.prevWord,
            allowSingleCharWithContext = ctx.prevWord != null,
            nowMs = nowMs
        )
        if (words.isEmpty()) return null
        return CoreEnglishSuggestion(
            prefix = ctx.activePrefix,
            replaceLength = ctx.activePrefix.length,
            suggestions = words,
            prevWord = ctx.prevWord
        )
    }

    /**
     * Suggests Top-[limit] next words immediately after committing [prevWord] (post-space / post-selection).
     * Fuses personal bigram memory (with 30-day recency decay) and bundled [EnglishBigramTable].
     */
    fun suggestNextWords(
        prevWord: String,
        limit: Int = DEFAULT_NEXT_WORD_LIMIT,
        nowMs: Long = SystemClockProvider.nowMs()
    ): List<String> {
        if (limit <= 0) return emptyList()
        val cleanPrev = prevWord.trim()
        if (cleanPrev.length !in 2..MAX_PREFIX_LEN || !cleanPrev.all(::isAsciiLetter)) return emptyList()

        val personalHits = userEnglishStore?.queryNextWords(
            prevWord = cleanPrev,
            prefixFilter = "",
            limit = limit * 2,
            nowMs = nowMs
        ).orEmpty()
        val staticHits = bigramTable.queryNextWords(
            prevWord = cleanPrev,
            prefixFilter = "",
            limit = limit * 2
        )
        if (personalHits.isEmpty() && staticHits.isEmpty()) return emptyList()

        val fusedByLower = HashMap<String, ScoredCandidate>(limit * 3)
        for (s in staticHits) {
            fusedByLower[s.lowerWord] = ScoredCandidate(
                displayWord = s.canonicalWord,
                lowerWord = s.lowerWord,
                score = s.probability.toDouble()
            )
        }
        for (p in personalHits) {
            // Smooth confidence boost: 2+ personal uses overtake static defaults; 1 use blends gently without hijacking strong idioms
            val personalStrength = if (p.decayedScore >= 1.8) {
                0.55 + p.probability.toDouble() * 0.65
            } else {
                p.probability.toDouble() * 0.42
            }
            val existing = fusedByLower[p.lowerWord]
            if (existing == null) {
                fusedByLower[p.lowerWord] = ScoredCandidate(
                    displayWord = p.canonicalWord,
                    lowerWord = p.lowerWord,
                    score = personalStrength
                )
            } else {
                val bestCasing = if (p.canonicalWord.any { it in 'A'..'Z' }) p.canonicalWord else existing.displayWord
                fusedByLower[p.lowerWord] = ScoredCandidate(
                    displayWord = bestCasing,
                    lowerWord = p.lowerWord,
                    score = existing.score + personalStrength
                )
            }
        }

        return fusedByLower.values
            .sortedWith(
                Comparator { a, b ->
                    val cmp = b.score.compareTo(a.score)
                    if (cmp != 0) return@Comparator cmp
                    a.lowerWord.compareTo(b.lowerWord)
                }
            )
            .take(limit)
            .map { it.displayWord }
    }

    /**
     * Produces frequency + context-bigram + personal-lexicon fused completions for [prefix],
     * falling back to Top-10,000 1-edit fuzzy recall when `prefix.length >= 3` and exact matches `< 3`.
     */
    @JvmOverloads
    fun suggestWords(
        prefix: String,
        limit: Int = 6,
        prevWord: String? = null,
        allowSingleCharWithContext: Boolean = !prevWord.isNullOrBlank(),
        nowMs: Long = SystemClockProvider.nowMs()
    ): List<String> {
        if (limit <= 0) return emptyList()
        val trimmed = prefix.trim()
        val minLen = if (allowSingleCharWithContext && !prevWord.isNullOrBlank()) 1 else MIN_PREFIX_LEN
        if (trimmed.length !in minLen..MAX_PREFIX_LEN) return emptyList()
        if (!trimmed.all(::isAsciiLetter)) return emptyList()

        val lowerPrefix = trimmed.lowercase(Locale.ROOT)
        val cleanPrev = prevWord?.trim()?.takeIf { it.length in 2..MAX_PREFIX_LEN && it.all(::isAsciiLetter) }
        val activeTrie = customTrie ?: CORE_DEFAULT_TRIE

        val result = ArrayList<String>(limit)
        val seenLower = HashSet<String>(limit * 3)

        // 1. High-confidence unambiguous contractions & classic typo replacements (`dont -> don't`, `im -> I'm`, `teh -> the`)
        if (trimmed.length >= 2) {
            val smartReplacement = resolveSmartReplacement(trimmed)?.takeIf { it != trimmed }
            if (smartReplacement != null && seenLower.add(smartReplacement.lowercase(Locale.ROOT))) {
                result.add(smartReplacement)
                if (result.size >= limit) return result
            }
        }

        // 2. Gather context bigram probabilities for `prevWord` filtered by `lowerPrefix`
        val staticBigramByLower = HashMap<String, EnglishBigramTable.ScoredEnglishNextWord>(8)
        val personalBigramByLower = HashMap<String, UserEnglishLexiconStore.PersonalEnglishBigramHit>(8)
        if (cleanPrev != null) {
            for (sb in bigramTable.queryNextWords(cleanPrev, prefixFilter = lowerPrefix, limit = 8)) {
                staticBigramByLower[sb.lowerWord] = sb
            }
            val pHits = userEnglishStore?.queryNextWords(
                prevWord = cleanPrev,
                prefixFilter = lowerPrefix,
                limit = 8,
                nowMs = nowMs
            ).orEmpty()
            for (pb in pHits) {
                personalBigramByLower[pb.lowerWord] = pb
            }
        }

        // 3. Fuse exact prefix candidates: Personal Promoted Words + Context Bigrams + Weighted Trie Entries
        val fusedExact = HashMap<String, ScoredCandidate>(limit * 4)

        val personalWords = userEnglishStore?.queryPromotedMatches(
            prefix = trimmed,
            limit = limit * 2,
            minPrefixLen = minLen
        ).orEmpty()
        for (pw in personalWords) {
            if (pw.lowerKey in seenLower) continue
            val exactBonus = if (pw.lowerKey == lowerPrefix) 2.2 else 0.0
            val bigramBoost = computeContextBigramBoost(
                lowerWord = pw.lowerKey,
                staticHit = staticBigramByLower[pw.lowerKey],
                personalHit = personalBigramByLower[pw.lowerKey]
            )
            val adapted = UserEnglishLexiconStore.adaptLearnedCase(pw.canonicalWord, trimmed)
            fusedExact[pw.lowerKey] = ScoredCandidate(
                displayWord = adapted,
                lowerWord = pw.lowerKey,
                score = 16.5 + ln(pw.count.toDouble() + 1.0) + exactBonus + bigramBoost
            )
        }

        val trieFetchLimit = (limit * 3).coerceAtLeast(16)
        val trieMatches = activeTrie.suggestRankedEntries(lowerPrefix, limit = trieFetchLimit)
        for (tm in trieMatches) {
            if (tm.lowerWord in seenLower || tm.lowerWord in fusedExact) continue
            val unigramScore = ln(tm.weight.toDouble() + 20.0)
            val exactMatchBonus = if (tm.lowerWord == lowerPrefix && trimmed.length >= 2) 1.15 else 0.0
            val bigramBoost = computeContextBigramBoost(
                lowerWord = tm.lowerWord,
                staticHit = staticBigramByLower[tm.lowerWord],
                personalHit = personalBigramByLower[tm.lowerWord]
            )
            fusedExact[tm.lowerWord] = ScoredCandidate(
                displayWord = adaptCase(tm.canonicalWord, trimmed),
                lowerWord = tm.lowerWord,
                score = unigramScore + exactMatchBonus + bigramBoost
            )
        }

        // Also include any context bigram match starting with `lowerPrefix` that was outside top `trieFetchLimit`
        // (including 1-letter `"I"` or `"a"` when typing `"think i"` / `"have a"`, or deeper prefix words like `"forward"` on `"looking f"`)
        if (cleanPrev != null && customTrie == null) {
            for ((lw, sb) in staticBigramByLower) {
                if (lw in seenLower || lw in fusedExact) continue
                val baseW = activeTrie.resolveWordWeight(lw).coerceAtLeast(400)
                val boost = computeContextBigramBoost(lw, sb, personalBigramByLower[lw])
                fusedExact[lw] = ScoredCandidate(
                    displayWord = adaptNextWordWithPrefix(sb.canonicalWord, trimmed),
                    lowerWord = lw,
                    score = ln(baseW.toDouble() + 20.0) + boost
                )
            }
            for ((lw, pb) in personalBigramByLower) {
                if (lw in seenLower || lw in fusedExact) continue
                val baseW = activeTrie.resolveWordWeight(lw).coerceAtLeast(400)
                val boost = computeContextBigramBoost(lw, staticBigramByLower[lw], pb)
                fusedExact[lw] = ScoredCandidate(
                    displayWord = adaptNextWordWithPrefix(pb.canonicalWord, trimmed),
                    lowerWord = lw,
                    score = ln(baseW.toDouble() + 20.0) + boost
                )
            }
        }

        if (fusedExact.isNotEmpty()) {
            val orderedExact = fusedExact.values.sortedWith(
                Comparator { a, b ->
                    val cmp = b.score.compareTo(a.score)
                    if (cmp != 0) return@Comparator cmp
                    val cmpLen = a.lowerWord.length.compareTo(b.lowerWord.length)
                    if (cmpLen != 0) return@Comparator cmpLen
                    a.lowerWord.compareTo(b.lowerWord)
                }
            )
            for (cand in orderedExact) {
                if (seenLower.add(cand.lowerWord)) {
                    result.add(cand.displayWord)
                    if (result.size >= limit) return result
                }
            }
        }

        // 4. Lightweight 1-edit fuzzy prefix recall (Top 10,000 words) strictly AFTER exact & personal matches
        if (trimmed.length >= EnglishWordTrie.MIN_FUZZY_PREFIX_LEN && result.size < MIN_EXACT_BEFORE_FUZZY) {
            val remaining = (limit - result.size).coerceAtLeast(0)
            if (remaining > 0) {
                val fuzzyMatches = activeTrie.suggestFuzzyRankedEntries(
                    prefix = lowerPrefix,
                    limit = remaining,
                    maxRank = EnglishWordTrie.DEFAULT_FUZZY_MAX_RANK,
                    excludeLowerWords = seenLower
                )
                for (fm in fuzzyMatches) {
                    if (seenLower.add(fm.lowerWord)) {
                        result.add(adaptCase(fm.canonicalWord, trimmed))
                        if (result.size >= limit) return result
                    }
                }
            }
        }

        return result
    }

    private fun computeContextBigramBoost(
        lowerWord: String,
        staticHit: EnglishBigramTable.ScoredEnglishNextWord?,
        personalHit: UserEnglishLexiconStore.PersonalEnglishBigramHit?
    ): Double {
        var boost = 0.0
        if (staticHit != null && staticHit.lowerWord == lowerWord) {
            boost += 8.8 * ln(1.0 + 6.5 * staticHit.probability.toDouble())
        }
        if (personalHit != null && personalHit.lowerWord == lowerWord) {
            val confidenceBonus = if (personalHit.decayedScore >= 1.8) 4.2 else 0.9
            boost += 9.5 * ln(1.0 + 6.5 * personalHit.probability.toDouble()) + confidenceBonus
        }
        return boost
    }

    private data class ScoredCandidate(
        val displayWord: String,
        val lowerWord: String,
        val score: Double
    )

    companion object {
        const val MIN_PREFIX_LEN = 2
        const val MAX_PREFIX_LEN = 24
        const val DEFAULT_NEXT_WORD_LIMIT = 5
        const val MIN_EXACT_BEFORE_FUZZY = 3

        private val CORE_DEFAULT_TRIE: EnglishWordTrie by lazy {
            EnglishWordTrie.defaultBuiltIn()
        }

        private val CONTRACTION_MAP: Map<String, String> = mapOf(
            "i" to "I",
            "im" to "I'm",
            "ive" to "I've",
            "dont" to "don't",
            "cant" to "can't",
            "wont" to "won't",
            "didnt" to "didn't",
            "doesnt" to "doesn't",
            "isnt" to "isn't",
            "arent" to "aren't",
            "wasnt" to "wasn't",
            "werent" to "weren't",
            "hasnt" to "hasn't",
            "havent" to "haven't",
            "hadnt" to "hadn't",
            "wouldnt" to "wouldn't",
            "couldnt" to "couldn't",
            "shouldnt" to "shouldn't",
            "thats" to "that's",
            "whats" to "what's",
            "heres" to "here's",
            "theres" to "there's",
            "youre" to "you're",
            "theyre" to "they're"
        )

        private val TYPO_MAP: Map<String, String> = mapOf(
            "teh" to "the",
            "recieve" to "receive",
            "becuase" to "because",
            "definately" to "definitely",
            "seperate" to "separate",
            "occured" to "occurred",
            "adress" to "address",
            "thier" to "their",
            "wierd" to "weird",
            "untill" to "until",
            "alot" to "a lot",
            "wich" to "which",
            "tommorow" to "tomorrow",
            "accomodate" to "accommodate"
        )

        // Characters glued directly before a word that indicate URLs, emails, paths, identifiers, or numbers
        private const val NON_PROSE_GLUE_CHARS = "_./\\:@-#$"

        @JvmStatic
        fun resolveSmartReplacement(word: String): String? {
            if (word.isEmpty()) return null
            val lower = word.lowercase(Locale.ROOT)
            val canonical = CONTRACTION_MAP[lower] ?: TYPO_MAP[lower] ?: return null
            if (lower == "i") {
                return if (word == "i") "I" else null
            }
            if (word == "IM") return null
            if (word.all { it.isLowerCase() }) return canonical
            if (word[0].isUpperCase() && word.drop(1).all { it.isLowerCase() }) {
                return canonical.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
            }
            if (word.length >= 2 && word.all { it.isUpperCase() }) {
                return canonical.uppercase(Locale.ROOT)
            }
            return null
        }

        /**
         * Inspects [textBeforeCursor] for:
         * 1. Trailing ASCII prefix (`1..24` letters) plus optional preceding prose word (`"thank y"`, `"imp"`), or
         * 2. Trailing horizontal space(s) right after a prose English word (`"thank "`, `"looking "`).
         *
         * Strictly rejects URL/email/path/code tokens glued to `/`, `\`, `@`, `.`, `:`, `_`, `-`, `#`, or digits.
         */
        @JvmStatic
        fun extractCursorContext(textBeforeCursor: String): EnglishCursorContext? {
            if (textBeforeCursor.isEmpty()) return null
            var effectiveLen = textBeforeCursor.length
            while (effectiveLen > 0 && isZeroWidthFormatChar(textBeforeCursor[effectiveLen - 1])) {
                effectiveLen--
            }
            if (effectiveLen <= 0) return null
            val last = textBeforeCursor[effectiveLen - 1]

            // Case 1: Cursor sits immediately after horizontal space(s) (`"thank "`, `"你好thank "`)
            if (last == ' ' || last == '\t') {
                var wsStart = effectiveLen - 1
                while (wsStart > 0 && (
                        textBeforeCursor[wsStart - 1] == ' ' ||
                            textBeforeCursor[wsStart - 1] == '\t' ||
                            isZeroWidthFormatChar(textBeforeCursor[wsStart - 1])
                        )
                ) {
                    wsStart--
                }
                if (wsStart <= 0 || !isAsciiLetter(textBeforeCursor[wsStart - 1])) return null
                val prevWord = extractCleanWordEndingAt(textBeforeCursor, wsStart) ?: return null
                if (prevWord.length !in 2..MAX_PREFIX_LEN) return null
                return EnglishCursorContext(prevWord = prevWord, activePrefix = "")
            }

            // Case 2: Cursor sits on an active ASCII letter prefix
            if (effectiveLen != textBeforeCursor.length || !isAsciiLetter(last)) return null
            var prefixStart = effectiveLen - 1
            while (prefixStart > 0 && isAsciiLetter(textBeforeCursor[prefixStart - 1])) {
                prefixStart--
            }
            val prefix = textBeforeCursor.substring(prefixStart, effectiveLen)
            if (prefix.length > MAX_PREFIX_LEN) return null

            if (prefixStart > 0) {
                if (!hasValidProseLeadingBoundary(textBeforeCursor, prefixStart)) {
                    return null
                }
            }

            // Check if there is an immediately preceding word on the same clause separated only by horizontal spaces
            var prevWord: String? = null
            var boundaryPos = prefixStart - 1
            while (boundaryPos >= 0 && isZeroWidthFormatChar(textBeforeCursor[boundaryPos])) {
                boundaryPos--
            }
            if (boundaryPos >= 0 && (textBeforeCursor[boundaryPos] == ' ' || textBeforeCursor[boundaryPos] == '\t')) {
                var wsStart = boundaryPos
                while (wsStart > 0 && (
                        textBeforeCursor[wsStart - 1] == ' ' ||
                            textBeforeCursor[wsStart - 1] == '\t' ||
                            isZeroWidthFormatChar(textBeforeCursor[wsStart - 1])
                        )
                ) {
                    wsStart--
                }
                if (wsStart > 0 && isAsciiLetter(textBeforeCursor[wsStart - 1])) {
                    val candidatePrev = extractCleanWordEndingAt(textBeforeCursor, wsStart)
                    if (candidatePrev != null && candidatePrev.length in 2..MAX_PREFIX_LEN) {
                        prevWord = candidatePrev
                    }
                }
            }
            return EnglishCursorContext(prevWord = prevWord, activePrefix = prefix)
        }

        /**
         * Returns `true` when [cursorBeforeText] is compatible with prose English completion/prediction
         * (not mid-URL, mid-email, mid-file-path, or mid-identifier).
         */
        @JvmStatic
        fun isProseCursorPrefixAllowed(cursorBeforeText: String?): Boolean {
            if (cursorBeforeText.isNullOrEmpty()) return true
            var endIdx = cursorBeforeText.length - 1
            while (endIdx >= 0 && isZeroWidthFormatChar(cursorBeforeText[endIdx])) {
                endIdx--
            }
            if (endIdx < 0) return true
            val last = cursorBeforeText[endIdx]
            if (last.isDigit() || last in NON_PROSE_GLUE_CHARS || last == '\'') return false
            // Detect active URL/email/member-access token with no separating whitespace or CJK/fullwidth boundary (`https://...`, `user@...`, `user.name`, `foo_bar`)
            var i = endIdx
            while (i >= 0 && !cursorBeforeText[i].isWhitespace() && !isCjkOrFullwidthBoundaryChar(cursorBeforeText[i])) {
                val c = cursorBeforeText[i]
                if (c == '@' || c == '/' || c == '\\' || c == '.' || c == '_') return false
                i--
            }
            return true
        }

        @JvmStatic
        fun extractTrailingEnglishPrefix(textBeforeCursor: String): String? {
            val ctx = extractCursorContext(textBeforeCursor) ?: return null
            return ctx.activePrefix.takeIf { it.length in MIN_PREFIX_LEN..MAX_PREFIX_LEN }
        }

        @JvmStatic
        fun adaptCase(word: String, prefix: String): String {
            if (prefix.isEmpty() || word.isEmpty()) return word
            val allUpper = prefix.length >= 2 && prefix.all { it in 'A'..'Z' }
            if (allUpper) return word.uppercase(Locale.ROOT)
            if (word.any { it in 'A'..'Z' }) return word
            val titleCase = prefix[0] in 'A'..'Z' && prefix.drop(1).all { it in 'a'..'z' }
            if (titleCase) {
                return word.replaceFirstChar { it.uppercaseChar() }
            }
            return word.lowercase(Locale.ROOT)
        }

        private fun adaptNextWordWithPrefix(canonicalWord: String, prefix: String): String {
            if (canonicalWord == "I") {
                return "I"
            }
            return adaptCase(canonicalWord, prefix)
        }

        private fun extractCleanWordEndingAt(text: String, endExclusive: Int): String? {
            if (endExclusive <= 0 || !isAsciiLetter(text[endExclusive - 1])) return null
            var start = endExclusive - 1
            while (start > 0 && isAsciiLetter(text[start - 1])) {
                start--
            }
            if (start > 0) {
                if (!hasValidProseLeadingBoundary(text, start)) {
                    return null
                }
            }
            return text.substring(start, endExclusive)
        }

        private fun hasValidProseLeadingBoundary(text: String, wordStart: Int): Boolean {
            var idx = wordStart - 1
            while (idx >= 0 && isZeroWidthFormatChar(text[idx])) {
                idx--
            }
            if (idx < 0) return true
            return isProseWordLeadingBoundary(text, idx, text[idx])
        }

        private fun isProseWordLeadingBoundary(text: String, idx: Int, ch: Char): Boolean {
            if (ch.isWhitespace()) return true
            if (ch in NON_PROSE_GLUE_CHARS || ch == '\'') return false
            if (isCjkOrFullwidthBoundaryChar(ch)) return true
            if (ch.isLetterOrDigit()) return false
            // Allow standard opening/closing quotes, brackets, dashes & clause punctuation (`(GIT`, `"Hello`, `你好，imp`)
            val type = Character.getType(ch)
            if (
                type == Character.START_PUNCTUATION.toInt() ||
                type == Character.END_PUNCTUATION.toInt() ||
                type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
                type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
                (type == Character.DASH_PUNCTUATION.toInt() && ch != '-') ||
                ch in "([{\",;!?+=<>|~^"
            ) {
                // Ensure `(` / `[` / `{` isn't glued inside an ASCII/Latin code call like `foo(bar`
                if (ch == '(' || ch == '[' || ch == '{') {
                    var prevIdx = idx - 1
                    while (prevIdx >= 0 && isZeroWidthFormatChar(text[prevIdx])) {
                        prevIdx--
                    }
                    if (prevIdx >= 0) {
                        val prevCh = text[prevIdx]
                        if ((prevCh.isLetterOrDigit() && !isCjkIdeographOrSyllable(prevCh)) || prevCh == '_') {
                            return false
                        }
                    }
                }
                return true
            }
            return false
        }

        @JvmStatic
        fun isZeroWidthFormatChar(ch: Char): Boolean {
            return ch == '\u200B' || ch == '\u200C' || ch == '\u200D' || ch == '\uFEFF' || ch == '\u2060'
        }

        /**
         * Returns `true` for CJK ideographs/kana/hangul and CJK/fullwidth punctuation (`，。！？：；、（）【】《》…—～·`)
         * where mixed Chinese-English typing naturally starts an English word without an intervening space.
         */
        @JvmStatic
        fun isCjkOrFullwidthBoundaryChar(ch: Char): Boolean {
            if (isCjkIdeographOrSyllable(ch)) return true
            val code = ch.code
            // CJK Symbols & Punctuation (U+3000..U+303F: 、。〃《》「」『』【】〒〓〔〕〖〗)
            if (code in 0x3000..0x303F) return true
            // Vertical / CJK Compatibility / Small Form Variants (U+FE10..U+FE6F)
            if (code in 0xFE10..0xFE6F) return true
            // Fullwidth ASCII Punctuation (U+FF01..U+FF0F, U+FF1A..U+FF20, U+FF3B..U+FF40, U+FF5B..U+FF65: ！，：；？（）～･)
            if (code in 0xFF01..0xFF0F || code in 0xFF1A..0xFF20 || code in 0xFF3B..0xFF40 || code in 0xFF5B..0xFF65) {
                return true
            }
            // Common Chinese ellipsis / middle-dot / dash punctuation (`…`, `⋯`, `—`, `–`, `·`)
            return ch == '…' || ch == '⋯' || ch == '—' || ch == '–' || ch == '·'
        }

        @JvmStatic
        fun isCjkIdeographOrSyllable(ch: Char): Boolean {
            val code = ch.code
            if (code < 0x2E80) return false
            return (code in 0x4E00..0x9FFF) || // CJK Unified Ideographs
                (code in 0x3400..0x4DBF) || // CJK Extension A
                (code in 0x2E80..0x2FFF) || // CJK Radicals / Kangxi / Ideographic Description
                (code in 0x3040..0x31FF) || // Hiragana, Katakana, Bopomofo, Hangul Compat, Kanbun
                (code in 0xAC00..0xD7AF) || // Hangul Syllables
                (code in 0xF900..0xFAFF) || // CJK Compatibility Ideographs
                ch.isSurrogate() // Supplementary CJK Extensions B..I (paired UTF-16 surrogates; emojis are symbols, not glued identifiers)
        }

        private fun isAsciiLetter(ch: Char): Boolean {
            return ch in 'a'..'z' || ch in 'A'..'Z'
        }
    }
}
