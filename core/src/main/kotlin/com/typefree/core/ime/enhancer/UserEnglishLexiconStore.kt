package com.typefree.core.ime.enhancer

import com.typefree.core.ime.predict.PredictionRecencyDecay
import com.typefree.core.spi.SystemClockProvider
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Persistent personal English vocabulary auto-learner & dynamic prefix suggester.
 *
 * Architecture:
 * - **Local Staging Observation Pool** (`en_personal.staging.tsv`, capacity [maxStagingEntries] = 500,
 *   `.tsv` extension so WebDAV & LAN sync never upload unverified drafts; also persists local deletion
 *   tombstones `#!tombstone\t<lowerKey>`).
 * - **Promoted Personal English Lexicon** (`en_personal_user.txt`, Rime `stabledb` user-phrase format
 *   `<canonicalWord>\t<lowerKey>\t<count>` ending in `_user.txt` so WebDAV & LAN peer sync automatically
 *   line-merge it and apply `RimeLexiconMutationLog` deletion tombstones across Android, macOS, and Windows).
 * - **Promotion Rules**:
 *   - Mixed-case / CamelCase / capitalized non-common identifiers (`TypeFree`, `ZCode`, `WorkBuddy`, `Joplin`):
 *     silently promote at **2** occurrences.
 *   - Pure lowercase unseen words (`typefree`, `immortalwrt`): silently promote at **3** occurrences.
 *   - Rejects passwords/incognito (guarded by caller), URLs/emails/non-alpha tokens, `<3` or `>24` length,
 *     3+ identical consecutive letters (`kkkk`), sentence-initial TitleCase of common built-in words (`The`, `Hello`),
 *     and pure-lowercase Mandarin multi-syllable Pinyin (`nihao`, `ceshi`) committed via Chinese raw `Enter`.
 */
class UserEnglishLexiconStore @JvmOverloads constructor(
    private val sharedDir: File? = null,
    private val builtInTrie: EnglishWordTrie = DEFAULT_BUILTIN_TRIE,
    private val maxStagingEntries: Int = DEFAULT_MAX_STAGING_ENTRIES,
    private val lowercasePromoteCount: Int = DEFAULT_LOWERCASE_PROMOTE_COUNT,
    private val casedPromoteCount: Int = DEFAULT_CASED_PROMOTE_COUNT,
    private val onPhraseMutated: ((fileName: String, code: String, word: String, added: Boolean) -> Unit)? = null
) {
    data class LearnedEnglishWord(
        val lowerKey: String,
        var canonicalWord: String,
        var count: Int,
        var updatedAtMs: Long = 0L
    )

    data class StagingEnglishSnapshot(
        val word: String,
        val lowerKey: String,
        val count: Int,
        val targetCount: Int,
        val updatedAtMs: Long
    )

    data class BatchEnglishImportResult(
        val addedCount: Int,
        val skippedDuplicateCount: Int,
        val invalidLineCount: Int
    )

    data class PersonalEnglishBigramHit(
        val canonicalWord: String,
        val lowerWord: String,
        val count: Int,
        val decayedScore: Double,
        val probability: Float
    )

    private data class PersonalBigramEntry(
        val nextLower: String,
        var canonicalWord: String,
        var count: Int,
        var updatedAtMs: Long
    )

    private data class StagingEntry(
        val lowerKey: String,
        val variantCounts: LinkedHashMap<String, Int> = LinkedHashMap(),
        var totalCount: Int = 0,
        var updatedAtMs: Long = 0L
    ) {
        fun bestCanonicalWord(): String {
            var bestWord = lowerKey
            var bestScore = -1
            for ((variant, cnt) in variantCounts) {
                val hasInternalUpper = variant.drop(1).any { it in 'A'..'Z' }
                val hasLeadingUpper = variant.firstOrNull()?.isUpperCase() == true
                // Prefer highest count; break ties in favor of CamelCase > Capitalized > lowercase
                val score = cnt * 10 + (if (hasInternalUpper) 3 else if (hasLeadingUpper) 2 else 0)
                if (score > bestScore) {
                    bestScore = score
                    bestWord = variant
                }
            }
            return bestWord
        }
    }

    private class DynamicPrefixNode {
        val children = arrayOfNulls<DynamicPrefixNode>(26)
        var entry: LearnedEnglishWord? = null
        var hasChild: Boolean = false
    }

    private val userFile: File? = sharedDir?.let { File(it, USER_ENGLISH_FILENAME) }
    private val stagingFile: File? = sharedDir?.let { File(it, STAGING_ENGLISH_FILENAME) }
    private val bigramFile: File? = sharedDir?.let { File(it, PERSONAL_BIGRAMS_FILENAME) }

    @Volatile
    var isIncognitoMode: Boolean = false

    private val promotedByLower = LinkedHashMap<String, LearnedEnglishWord>()
    private val stagingByLower = LinkedHashMap<String, StagingEntry>(128, 0.75f, true)
    private val bigramsByPrevLower = LinkedHashMap<String, LinkedHashMap<String, PersonalBigramEntry>>(128, 0.75f, true)
    private val tombstones = LinkedHashSet<String>()
    private var trieRoot = DynamicPrefixNode()
    private var lastStagingSig: String? = null
    private var lastUserSig: String? = null
    private var lastBigramSig: String? = null

    private fun computeFileSig(f: File?): String {
        if (f == null || !f.isFile) return "missing"
        return "${f.lastModified()}:${f.length()}"
    }

    init {
        reloadFromDisk()
    }

    @Synchronized
    fun reloadIfModified(): Boolean {
        val curStagingSig = computeFileSig(stagingFile)
        val curUserSig = computeFileSig(userFile)
        val curBigramSig = computeFileSig(bigramFile)
        if (curStagingSig == lastStagingSig && curUserSig == lastUserSig && curBigramSig == lastBigramSig) {
            return false
        }
        reloadFromDisk()
        return true
    }

    @Synchronized
    fun reloadFromDisk() {
        promotedByLower.clear()
        stagingByLower.clear()
        bigramsByPrevLower.clear()
        tombstones.clear()

        stagingFile?.takeIf { it.isFile }?.let { f ->
            val lines = runCatching { f.readLines(StandardCharsets.UTF_8) }.getOrNull().orEmpty()
            for (raw in lines) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed.startsWith(TOMBSTONE_PREFIX)) {
                    val key = trimmed.removePrefix(TOMBSTONE_PREFIX).trim().lowercase(Locale.ROOT)
                    if (key.isNotEmpty()) tombstones.add(key)
                    continue
                }
                if (trimmed.startsWith("#")) continue
                val parts = raw.split('\t')
                if (parts.size < 2) continue
                val variant = parts[0].trim()
                val lower = variant.lowercase(Locale.ROOT)
                if (!isValidAsciiAlphaWord(variant)) continue
                val count = parts[1].trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
                val ts = parts.getOrNull(2)?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val entry = stagingByLower.getOrPut(lower) { StagingEntry(lowerKey = lower) }
                entry.variantCounts[variant] = (entry.variantCounts[variant] ?: 0) + count
                entry.totalCount += count
                if (ts > entry.updatedAtMs) entry.updatedAtMs = ts
            }
        }

        userFile?.takeIf { it.isFile }?.let { f ->
            val lines = runCatching { f.readLines(StandardCharsets.UTF_8) }.getOrNull().orEmpty()
            for (raw in lines) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val parts = raw.split('\t')
                val word = parts[0].trim()
                if (!isValidAsciiAlphaWord(word)) continue
                val lower = word.lowercase(Locale.ROOT)
                if (lower in tombstones) continue
                val count = parts.getOrNull(2)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 3
                val existing = promotedByLower[lower]
                if (existing == null) {
                    promotedByLower[lower] = LearnedEnglishWord(
                        lowerKey = lower,
                        canonicalWord = word,
                        count = count
                    )
                } else {
                    existing.count = maxOf(existing.count, count)
                    if (prefersNewCasing(existing.canonicalWord, word)) {
                        existing.canonicalWord = word
                    }
                }
                stagingByLower.remove(lower)
            }
        }

        bigramFile?.takeIf { it.isFile }?.let { f ->
            val lines = runCatching { f.readLines(StandardCharsets.UTF_8) }.getOrNull().orEmpty()
            for (raw in lines) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val parts = raw.split('\t')
                if (parts.size < 3) continue
                val prevLower = parts[0].trim().lowercase(Locale.ROOT)
                val nextWord = parts[1].trim()
                val nextLower = nextWord.lowercase(Locale.ROOT)
                if (!isValidBigramPrevWord(prevLower) || !isValidBigramNextWord(nextWord)) continue
                if (prevLower == nextLower || prevLower in tombstones || nextLower in tombstones) continue
                val count = parts[2].trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
                val ts = parts.getOrNull(3)?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val bucket = bigramsByPrevLower.getOrPut(prevLower) { LinkedHashMap() }
                val existing = bucket[nextLower]
                if (existing == null) {
                    bucket[nextLower] = PersonalBigramEntry(
                        nextLower = nextLower,
                        canonicalWord = resolveBigramCanonicalLocked(nextWord, nextLower),
                        count = count,
                        updatedAtMs = ts
                    )
                } else {
                    existing.count = maxOf(existing.count, count)
                    existing.updatedAtMs = maxOf(existing.updatedAtMs, ts)
                    val resolved = resolveBigramCanonicalLocked(nextWord, nextLower)
                    if (prefersNewCasing(existing.canonicalWord, resolved)) {
                        existing.canonicalWord = resolved
                    }
                }
            }
        }

        rebuildTrieLocked()
        lastStagingSig = computeFileSig(stagingFile)
        lastUserSig = computeFileSig(userFile)
        lastBigramSig = computeFileSig(bigramFile)
    }

    @Synchronized
    fun promotedWordCount(): Int = promotedByLower.size

    @Synchronized
    fun stagingWordCount(): Int = stagingByLower.size

    @Synchronized
    fun containsPromoted(wordOrLower: String): Boolean {
        val lower = wordOrLower.trim().lowercase(Locale.ROOT)
        return promotedByLower.containsKey(lower)
    }

    @Synchronized
    fun listStagingWords(): List<StagingEnglishSnapshot> {
        if (stagingByLower.isEmpty()) return emptyList()
        return stagingByLower.values
            .asSequence()
            .filter { it.lowerKey !in tombstones }
            .map { entry ->
                val best = entry.bestCanonicalWord()
                val threshold = if (best.any { it in 'A'..'Z' }) {
                    casedPromoteCount.coerceAtLeast(1)
                } else {
                    lowercasePromoteCount.coerceAtLeast(1)
                }
                StagingEnglishSnapshot(
                    word = best,
                    lowerKey = entry.lowerKey,
                    count = entry.totalCount,
                    targetCount = threshold,
                    updatedAtMs = entry.updatedAtMs
                )
            }
            .sortedWith(
                compareByDescending<StagingEnglishSnapshot> { it.updatedAtMs }
                    .thenByDescending { it.count }
            )
            .toList()
    }

    @Synchronized
    fun upsertPromotedWord(
        word: String,
        nowMs: Long = SystemClockProvider.nowMs()
    ): Boolean {
        val clean = word.trim()
        if (!isValidAsciiAlphaWord(clean)) return false
        val lower = clean.lowercase(Locale.ROOT)
        val stagingChanged = tombstones.remove(lower) or (stagingByLower.remove(lower) != null)
        val existing = promotedByLower[lower]
        if (existing == null) {
            promotedByLower[lower] = LearnedEnglishWord(
                lowerKey = lower,
                canonicalWord = clean,
                count = maxOf(lowercasePromoteCount, 3),
                updatedAtMs = nowMs
            )
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, clean, true)
        } else if (existing.canonicalWord != clean) {
            val oldCanonical = existing.canonicalWord
            existing.canonicalWord = clean
            existing.updatedAtMs = nowMs
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, oldCanonical, false)
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, clean, true)
        } else {
            existing.updatedAtMs = nowMs
        }
        rebuildTrieLocked()
        persistUserFileLocked()
        if (stagingChanged) {
            persistStagingFileLocked()
        }
        return true
    }

    @Synchronized
    fun updatePromotedWord(
        oldWord: String,
        newWord: String,
        nowMs: Long = SystemClockProvider.nowMs()
    ): Boolean {
        val cleanOld = oldWord.trim()
        val cleanNew = newWord.trim()
        if (!isValidAsciiAlphaWord(cleanNew)) return false
        val oldLower = cleanOld.lowercase(Locale.ROOT)
        val newLower = cleanNew.lowercase(Locale.ROOT)
        if (oldLower == newLower) {
            return upsertPromotedWord(cleanNew, nowMs)
        }
        val removedOld = promotedByLower.remove(oldLower) ?: return false
        onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, oldLower, removedOld.canonicalWord, false)
        val stagingChanged = tombstones.remove(newLower) or (stagingByLower.remove(newLower) != null)
        val existingNew = promotedByLower[newLower]
        if (existingNew != null && existingNew.canonicalWord != cleanNew) {
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, newLower, existingNew.canonicalWord, false)
        }
        promotedByLower[newLower] = LearnedEnglishWord(
            lowerKey = newLower,
            canonicalWord = cleanNew,
            count = maxOf(removedOld.count, existingNew?.count ?: 3),
            updatedAtMs = nowMs
        )
        onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, newLower, cleanNew, true)
        rebuildTrieLocked()
        persistUserFileLocked()
        if (stagingChanged) {
            persistStagingFileLocked()
        }
        return true
    }

    @Synchronized
    fun promoteStagingWordNow(
        word: String,
        nowMs: Long = SystemClockProvider.nowMs()
    ): String? {
        val clean = word.trim()
        if (!isValidAsciiAlphaWord(clean)) return null
        val lower = clean.lowercase(Locale.ROOT)
        val staged = stagingByLower.remove(lower)
        val canonical = staged?.bestCanonicalWord()?.takeIf { isValidAsciiAlphaWord(it) } ?: clean
        tombstones.remove(lower)
        val existing = promotedByLower[lower]
        if (existing == null) {
            promotedByLower[lower] = LearnedEnglishWord(
                lowerKey = lower,
                canonicalWord = canonical,
                count = maxOf(staged?.totalCount ?: 3, 3),
                updatedAtMs = nowMs
            )
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, canonical, true)
        } else if (prefersNewCasing(existing.canonicalWord, canonical)) {
            val prev = existing.canonicalWord
            existing.canonicalWord = canonical
            existing.updatedAtMs = nowMs
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, prev, false)
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, canonical, true)
        }
        rebuildTrieLocked()
        persistUserFileLocked()
        persistStagingFileLocked()
        return promotedByLower[lower]?.canonicalWord ?: canonical
    }

    @Synchronized
    fun exportPromotedWordsTsv(): String {
        if (promotedByLower.isEmpty()) return ""
        return buildString {
            for (entry in promotedByLower.values) {
                append(entry.canonicalWord).append('\t').appendLine(entry.lowerKey)
            }
        }.trimEnd()
    }

    @Synchronized
    fun importPromotedWordsTsv(
        rawText: String,
        nowMs: Long = SystemClockProvider.nowMs()
    ): BatchEnglishImportResult {
        if (rawText.isBlank()) return BatchEnglishImportResult(0, 0, 0)
        var added = 0
        var skippedDup = 0
        var invalid = 0
        var stagingChanged = false
        for (rawLine in rawText.lineSequence()) {
            val clean = rawLine.removePrefix("\uFEFF").trim()
            if (clean.isEmpty() || clean.startsWith("#") || clean == "---" || clean == "...") continue
            val token = clean.split('\t', ' ').firstOrNull()?.trim().orEmpty()
            if (!isValidAsciiAlphaWord(token)) {
                invalid++
                continue
            }
            val lower = token.lowercase(Locale.ROOT)
            val existing = promotedByLower[lower]
            if (existing != null && existing.canonicalWord == token) {
                skippedDup++
                continue
            }
            if (tombstones.remove(lower)) stagingChanged = true
            if (stagingByLower.remove(lower) != null) stagingChanged = true
            if (existing != null) {
                onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, existing.canonicalWord, false)
                existing.canonicalWord = token
                existing.updatedAtMs = nowMs
            } else {
                promotedByLower[lower] = LearnedEnglishWord(
                    lowerKey = lower,
                    canonicalWord = token,
                    count = maxOf(lowercasePromoteCount, 3),
                    updatedAtMs = nowMs
                )
            }
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, token, true)
            added++
        }
        if (added > 0) {
            rebuildTrieLocked()
            persistUserFileLocked()
        }
        if (stagingChanged) {
            persistStagingFileLocked()
        }
        return BatchEnglishImportResult(
            addedCount = added,
            skippedDuplicateCount = skippedDup,
            invalidLineCount = invalid
        )
    }

    /**
     * Observes committed English text (either a single raw token from Chinese `Enter` / `QuoteGuideMode` /
     * `mixedEnBuffer`, or free text containing ASCII words from `EN` mode).
     *
     * @param fromChineseRawEnter `true` when committed via pressing `Enter` on raw letters in Chinese mode
     *        (enables the Mandarin Pinyin multi-syllable filter so accidental unchosen Pinyin like `nihao`
     *        is not mistaken for an English word).
     * @return list of newly promoted canonical English words (empty if none promoted on this turn).
     */
    @Synchronized
    fun observeCommittedText(
        rawText: String,
        fromChineseRawEnter: Boolean = false,
        nowMs: Long = SystemClockProvider.nowMs(),
        incognito: Boolean = isIncognitoMode
    ): List<String> {
        if (incognito || isIncognitoMode) return emptyList()
        if (rawText.isBlank()) return emptyList()
        // Reject obvious URLs, emails, file paths, or command flags
        val trimmedAll = rawText.trim()
        if (trimmedAll.contains("://") || trimmedAll.contains('@') || trimmedAll.contains('/') || trimmedAll.contains('\\')) {
            return emptyList()
        }

        val promotedNow = ArrayList<String>(1)
        var stagingDirty = false
        var userDirty = false
        var bigramDirty = false
        val tokens = extractCandidateTokens(trimmedAll)

        for (token in tokens) {
            if (!isEligibleForLearning(token, fromChineseRawEnter)) continue
            val lower = token.lowercase(Locale.ROOT)
            if (lower in tombstones) continue

            val existingPromoted = promotedByLower[lower]
            if (existingPromoted != null) {
                existingPromoted.count += 1
                existingPromoted.updatedAtMs = nowMs
                if (prefersNewCasing(existingPromoted.canonicalWord, token)) {
                    val oldWord = existingPromoted.canonicalWord
                    existingPromoted.canonicalWord = token
                    userDirty = true
                    onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, oldWord, false)
                    onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, token, true)
                } else {
                    userDirty = true
                }
                continue
            }

            val entry = stagingByLower.getOrPut(lower) { StagingEntry(lowerKey = lower) }
            entry.variantCounts[token] = (entry.variantCounts[token] ?: 0) + 1
            entry.totalCount += 1
            entry.updatedAtMs = nowMs
            stagingDirty = true

            val bestWord = entry.bestCanonicalWord()
            val hasDistinctiveCase = bestWord.any { it in 'A'..'Z' }
            val threshold = if (hasDistinctiveCase) {
                casedPromoteCount.coerceAtLeast(1)
            } else {
                lowercasePromoteCount.coerceAtLeast(1)
            }

            if (entry.totalCount >= threshold) {
                stagingByLower.remove(lower)
                val promotedEntry = LearnedEnglishWord(
                    lowerKey = lower,
                    canonicalWord = bestWord,
                    count = entry.totalCount,
                    updatedAtMs = nowMs
                )
                promotedByLower[lower] = promotedEntry
                promotedNow.add(bestWord)
                userDirty = true
                onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, bestWord, true)
            } else {
                evictStagingOverflowLocked()
            }
        }

        if (!fromChineseRawEnter && tokens.size >= 2) {
            for (i in 0 until tokens.size - 1) {
                if (recordEnglishBigramLocked(tokens[i], tokens[i + 1], nowMs)) {
                    bigramDirty = true
                }
            }
        }

        if (userDirty) {
            rebuildTrieLocked()
            persistUserFileLocked()
        }
        if (stagingDirty) {
            persistStagingFileLocked()
        }
        if (bigramDirty) {
            persistBigramFileLocked()
        }
        return promotedNow
    }

    /**
     * Records a personal English word transition (`prevWord -> nextWord`) when not in `_incognito` mode.
     */
    @Synchronized
    fun recordEnglishBigram(
        prevWord: String,
        nextWord: String,
        incognito: Boolean = isIncognitoMode,
        nowMs: Long = SystemClockProvider.nowMs()
    ): Boolean {
        if (incognito || isIncognitoMode) return false
        val changed = recordEnglishBigramLocked(prevWord.trim(), nextWord.trim(), nowMs)
        if (changed) {
            persistBigramFileLocked()
        }
        return changed
    }

    @Synchronized
    fun getPersonalBigramCount(prevWord: String, nextWord: String): Int {
        val prevLower = prevWord.trim().lowercase(Locale.ROOT)
        val nextLower = nextWord.trim().lowercase(Locale.ROOT)
        return bigramsByPrevLower[prevLower]?.get(nextLower)?.count ?: 0
    }

    @Synchronized
    fun queryNextWords(
        prevWord: String,
        prefixFilter: String = "",
        limit: Int = 5,
        nowMs: Long = SystemClockProvider.nowMs()
    ): List<PersonalEnglishBigramHit> {
        if (limit <= 0 || bigramsByPrevLower.isEmpty()) return emptyList()
        val prevLower = prevWord.trim().lowercase(Locale.ROOT)
        if (prevLower.isEmpty() || prevLower in tombstones) return emptyList()
        val bucket = bigramsByPrevLower[prevLower] ?: return emptyList()
        if (bucket.isEmpty()) return emptyList()

        val filterLower = prefixFilter.trim().lowercase(Locale.ROOT)
        var maxTs = 0L
        for (entry in bucket.values) {
            if (entry.updatedAtMs > maxTs) maxTs = entry.updatedAtMs
        }
        val refNow = PredictionRecencyDecay.resolveReferenceNowMs(nowMs, maxTs)
        var totalDecayed = 0.0
        val scored = ArrayList<Pair<PersonalBigramEntry, Double>>(bucket.size)
        for (entry in bucket.values) {
            if (entry.nextLower in tombstones) continue
            val decayed = PredictionRecencyDecay.computeDecayedScore(entry.count, entry.updatedAtMs, refNow)
            if (decayed < PredictionRecencyDecay.MIN_EFFECTIVE_DECAYED_SCORE) continue
            totalDecayed += decayed
            if (filterLower.isEmpty() || entry.nextLower.startsWith(filterLower)) {
                scored.add(entry to decayed)
            }
        }
        if (scored.isEmpty()) return emptyList()

        scored.sortWith(
            Comparator { a, b ->
                val cmpDecayed = b.second.compareTo(a.second)
                if (cmpDecayed != 0) return@Comparator cmpDecayed
                val cmpCnt = b.first.count.compareTo(a.first.count)
                if (cmpCnt != 0) return@Comparator cmpCnt
                val cmpTs = b.first.updatedAtMs.compareTo(a.first.updatedAtMs)
                if (cmpTs != 0) return@Comparator cmpTs
                a.first.nextLower.compareTo(b.first.nextLower)
            }
        )

        val denom = (totalDecayed + 2.2).coerceAtLeast(1.0)
        val out = ArrayList<PersonalEnglishBigramHit>(minOf(limit, scored.size))
        for ((entry, decayed) in scored) {
            val canonical = promotedByLower[entry.nextLower]?.canonicalWord ?: entry.canonicalWord
            val prob = (decayed / denom).toFloat().coerceIn(0.01f, 0.92f)
            out.add(
                PersonalEnglishBigramHit(
                    canonicalWord = canonical,
                    lowerWord = entry.nextLower,
                    count = entry.count,
                    decayedScore = decayed,
                    probability = prob
                )
            )
            if (out.size >= limit) break
        }
        return out
    }

    @Synchronized
    fun queryPromotedMatches(
        prefix: String,
        limit: Int = 6,
        minPrefixLen: Int = 2
    ): List<LearnedEnglishWord> {
        if (limit <= 0 || promotedByLower.isEmpty()) return emptyList()
        val trimmed = prefix.trim()
        if (trimmed.length < minPrefixLen || !trimmed.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            return emptyList()
        }
        val lowerPrefix = trimmed.lowercase(Locale.ROOT)
        var node: DynamicPrefixNode? = trieRoot
        for (ch in lowerPrefix) {
            node = node?.children?.get(ch - 'a') ?: return emptyList()
        }
        val start = node ?: return emptyList()
        val matches = ArrayList<LearnedEnglishWord>(16)
        collectSubtree(start, matches)
        if (matches.isEmpty()) return emptyList()

        matches.sortWith(
            Comparator { a, b ->
                val aExact = a.lowerKey == lowerPrefix
                val bExact = b.lowerKey == lowerPrefix
                if (aExact != bExact) return@Comparator if (aExact) -1 else 1
                val cmpCount = b.count.compareTo(a.count)
                if (cmpCount != 0) return@Comparator cmpCount
                val cmpLen = a.lowerKey.length.compareTo(b.lowerKey.length)
                if (cmpLen != 0) return@Comparator cmpLen
                a.lowerKey.compareTo(b.lowerKey)
            }
        )
        return if (matches.size <= limit) matches else matches.subList(0, limit)
    }

    /**
     * Suggests promoted personal English words matching [prefix] (`length >= minPrefixLen`),
     * preserving learned CamelCase (`WorkBuddy`, `TypeFree`, `ZCode`) when [prefix] is lowercase
     * or matching prefix, and uppercasing when [prefix] is ALL-CAPS (`WOR` -> `WORKBUDDY`).
     */
    @Synchronized
    fun suggestWords(
        prefix: String,
        limit: Int = 6,
        minPrefixLen: Int = 2
    ): List<String> {
        if (limit <= 0 || promotedByLower.isEmpty()) return emptyList()
        val trimmed = prefix.trim()
        if (trimmed.length < minPrefixLen || !trimmed.all { it in 'a'..'z' || it in 'A'..'Z' }) {
            return emptyList()
        }
        val lowerPrefix = trimmed.lowercase(Locale.ROOT)
        var node: DynamicPrefixNode? = trieRoot
        for (ch in lowerPrefix) {
            node = node?.children?.get(ch - 'a') ?: return emptyList()
        }
        val start = node ?: return emptyList()
        val matches = ArrayList<LearnedEnglishWord>(16)
        collectSubtree(start, matches)
        if (matches.isEmpty()) return emptyList()

        matches.sortWith(
            Comparator { a, b ->
                // Exact full-word match first so typing `zcode` puts `ZCode` at top of learned list
                val aExact = a.lowerKey == lowerPrefix
                val bExact = b.lowerKey == lowerPrefix
                if (aExact != bExact) return@Comparator if (aExact) -1 else 1
                val cmpCount = b.count.compareTo(a.count)
                if (cmpCount != 0) return@Comparator cmpCount
                val cmpLen = a.lowerKey.length.compareTo(b.lowerKey.length)
                if (cmpLen != 0) return@Comparator cmpLen
                a.lowerKey.compareTo(b.lowerKey)
            }
        )

        val out = ArrayList<String>(minOf(limit, matches.size))
        for (m in matches) {
            out.add(adaptLearnedCase(m.canonicalWord, trimmed))
            if (out.size >= limit) break
        }
        return out
    }

    @Synchronized
    fun hasPrefix(prefix: String): Boolean {
        if (prefix.isEmpty() || promotedByLower.isEmpty()) return false
        var node: DynamicPrefixNode? = trieRoot
        for (ch in prefix) {
            val lower = ch.lowercaseChar()
            if (lower !in 'a'..'z') return false
            node = node?.children?.get(lower - 'a') ?: return false
        }
        return node != null
    }

    /**
     * Deletes a learned/staged personal English word and records a local + sync tombstone
     * so it does not resurrect.
     */
    @Synchronized
    fun removeAndTombstoneWord(word: String): Boolean {
        val clean = word.trim()
        if (!isValidAsciiAlphaWord(clean)) return false
        val lower = clean.lowercase(Locale.ROOT)
        var removedAny = false

        val removedPromoted = promotedByLower.remove(lower)
        if (removedPromoted != null) {
            removedAny = true
            rebuildTrieLocked()
            persistUserFileLocked()
            onPhraseMutated?.invoke(USER_ENGLISH_FILENAME, lower, removedPromoted.canonicalWord, false)
        }
        if (stagingByLower.remove(lower) != null) {
            removedAny = true
        }
        var bigramRemoved = false
        if (bigramsByPrevLower.remove(lower) != null) {
            bigramRemoved = true
        }
        val predIter = bigramsByPrevLower.entries.iterator()
        while (predIter.hasNext()) {
            val bucket = predIter.next().value
            if (bucket.remove(lower) != null) {
                bigramRemoved = true
                if (bucket.isEmpty()) {
                    predIter.remove()
                }
            }
        }
        if (bigramRemoved) {
            removedAny = true
            persistBigramFileLocked()
        }
        if (tombstones.add(lower)) {
            while (tombstones.size > MAX_TOMBSTONES) {
                val oldest = tombstones.firstOrNull() ?: break
                tombstones.remove(oldest)
            }
            persistStagingFileLocked()
        } else if (removedAny) {
            persistStagingFileLocked()
        }
        return removedAny
    }

    private fun isEligibleForLearning(token: String, fromChineseRawEnter: Boolean): Boolean {
        if (!isValidAsciiAlphaWord(token)) return false
        if (hasTripleRepeatedChar(token)) return false

        val lower = token.lowercase(Locale.ROOT)
        val isPureLower = token.all { it in 'a'..'z' }
        val hasInternalUpper = token.drop(1).any { it in 'A'..'Z' }
        val isSimpleTitleCase = token[0] in 'A'..'Z' && !hasInternalUpper

        if (builtInTrie.containsWord(lower)) {
            // Pure lowercase (`work`) or standard sentence-initial TitleCase (`The`, `Hello`, `Work`)
            // of an already built-in dictionary word does not need personal learning;
            // ONLY distinctive internal CamelCase / ALL-CAPS (`iPhone`, `macOS`, `GitHub`) upgrades built-in words!
            if (isPureLower || isSimpleTitleCase) {
                return false
            }
        }

        if (fromChineseRawEnter && isPureLower && MandarinPinyinSyllableGuard.isPureMultiSyllablePinyin(lower)) {
            // Guard against accidental Enter on unchosen Pinyin (`nihao`, `ceshi`, `shenme`)
            return false
        }
        return true
    }

    private fun recordEnglishBigramLocked(
        prevToken: String,
        nextToken: String,
        nowMs: Long
    ): Boolean {
        if (!isValidBigramPrevWord(prevToken) || !isValidBigramNextWord(nextToken)) return false
        if (hasTripleRepeatedChar(prevToken) || hasTripleRepeatedChar(nextToken)) return false
        val prevLower = prevToken.lowercase(Locale.ROOT)
        val nextLower = nextToken.lowercase(Locale.ROOT)
        if (prevLower == nextLower || prevLower in tombstones || nextLower in tombstones) return false

        val canonicalNext = resolveBigramCanonicalLocked(nextToken, nextLower)
        val bucket = bigramsByPrevLower.getOrPut(prevLower) { LinkedHashMap() }
        val existing = bucket[nextLower]
        if (existing != null) {
            existing.count += 1
            existing.updatedAtMs = nowMs
            if (prefersNewCasing(existing.canonicalWord, canonicalNext)) {
                existing.canonicalWord = canonicalNext
            }
        } else {
            if (bucket.size >= MAX_SUCCESSORS_PER_PREDECESSOR) {
                val weakestKey = bucket.values
                    .minWithOrNull(compareBy<PersonalBigramEntry> { it.count }.thenBy { it.updatedAtMs })
                    ?.nextLower
                if (weakestKey != null) bucket.remove(weakestKey)
            }
            bucket[nextLower] = PersonalBigramEntry(
                nextLower = nextLower,
                canonicalWord = canonicalNext,
                count = 1,
                updatedAtMs = nowMs
            )
            while (bigramsByPrevLower.size > MAX_BIGRAM_PREDECESSORS) {
                val eldest = bigramsByPrevLower.keys.firstOrNull() ?: break
                bigramsByPrevLower.remove(eldest)
            }
        }
        return true
    }

    private fun resolveBigramCanonicalLocked(nextToken: String, nextLower: String): String {
        promotedByLower[nextLower]?.let { return it.canonicalWord }
        if (nextLower == "i") return "I"
        if (nextLower == "a") return "a"
        // Preserve distinctive internal CamelCase / ALL-CAPS (`TypeFree`, `GitHub`, `iPhone`, `API`)
        val hasInternalUpper = nextToken.drop(1).any { it in 'A'..'Z' }
        if (hasInternalUpper) return nextToken
        builtInTrie.resolveCanonicalWord(nextLower)?.let { return it }
        return nextLower
    }

    private fun persistBigramFileLocked() {
        val f = bigramFile ?: return
        val content = buildString {
            appendLine("# TypeFree local personal English bigrams (not synced)")
            for ((prevLower, bucket) in bigramsByPrevLower) {
                for (entry in bucket.values) {
                    append(prevLower).append('\t')
                        .append(entry.canonicalWord).append('\t')
                        .append(entry.count.coerceAtLeast(1)).append('\t')
                        .appendLine(entry.updatedAtMs)
                }
            }
        }
        atomicWriteText(f, content)
        lastBigramSig = computeFileSig(f)
    }

    private fun evictStagingOverflowLocked() {
        val cap = maxStagingEntries.coerceAtLeast(32)
        while (stagingByLower.size > cap) {
            val eldestKey = stagingByLower.keys.firstOrNull() ?: break
            stagingByLower.remove(eldestKey)
        }
    }

    private fun rebuildTrieLocked() {
        val nextRoot = DynamicPrefixNode()
        for (entry in promotedByLower.values) {
            var cur = nextRoot
            for (ch in entry.lowerKey) {
                if (ch !in 'a'..'z') break
                val idx = ch - 'a'
                var child = cur.children[idx]
                if (child == null) {
                    child = DynamicPrefixNode()
                    cur.children[idx] = child
                    cur.hasChild = true
                }
                cur = child
            }
            cur.entry = entry
        }
        trieRoot = nextRoot
    }

    private fun collectSubtree(node: DynamicPrefixNode, out: MutableList<LearnedEnglishWord>) {
        node.entry?.let { out.add(it) }
        if (!node.hasChild) return
        for (i in 0 until 26) {
            val child = node.children[i] ?: continue
            collectSubtree(child, out)
        }
    }

    private fun persistUserFileLocked() {
        val f = userFile ?: return
        val content = buildString {
            appendLine("# Rime table")
            appendLine("# coding: utf-8")
            appendLine("#@/db_name\ten_personal_user")
            appendLine("#@/db_type\tstabledb")
            for (entry in promotedByLower.values) {
                append(entry.canonicalWord).append('\t')
                    .append(entry.lowerKey).append('\t')
                    .appendLine(entry.count.coerceAtLeast(1))
            }
        }
        atomicWriteText(f, content)
        lastUserSig = computeFileSig(f)
    }

    private fun persistStagingFileLocked() {
        val f = stagingFile ?: return
        val content = buildString {
            appendLine("# TypeFree local English staging pool (not synced)")
            for (t in tombstones) {
                append(TOMBSTONE_PREFIX).appendLine(t)
            }
            for (entry in stagingByLower.values) {
                for ((variant, cnt) in entry.variantCounts) {
                    append(variant).append('\t')
                        .append(cnt).append('\t')
                        .appendLine(entry.updatedAtMs)
                }
            }
        }
        atomicWriteText(f, content)
        lastStagingSig = computeFileSig(f)
    }

    private fun atomicWriteText(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp.${System.nanoTime()}")
        runCatching {
            tmp.writeText(content, StandardCharsets.UTF_8)
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Exception) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }.onFailure {
            runCatching { target.writeText(content, StandardCharsets.UTF_8) }
            runCatching { tmp.delete() }
        }
    }

    companion object {
        const val USER_ENGLISH_FILENAME: String = "en_personal_user.txt"
        const val STAGING_ENGLISH_FILENAME: String = "en_personal.staging.tsv"
        const val PERSONAL_BIGRAMS_FILENAME: String = "en_personal_bigrams.tsv"
        const val DEFAULT_MAX_STAGING_ENTRIES: Int = 500
        const val DEFAULT_LOWERCASE_PROMOTE_COUNT: Int = 3
        const val DEFAULT_CASED_PROMOTE_COUNT: Int = 2
        private const val MAX_BIGRAM_PREDECESSORS: Int = 1_024
        private const val MAX_SUCCESSORS_PER_PREDECESSOR: Int = 8
        private const val MAX_TOMBSTONES: Int = 256
        private const val TOMBSTONE_PREFIX: String = "#!tombstone\t"
        private const val MIN_WORD_LEN: Int = 3
        private const val MAX_WORD_LEN: Int = 24

        private fun isValidBigramPrevWord(s: String): Boolean {
            if (s.length !in 2..MAX_WORD_LEN) return false
            return s.all { it in 'a'..'z' || it in 'A'..'Z' }
        }

        private fun isValidBigramNextWord(s: String): Boolean {
            if (s == "I" || s == "a" || s == "A") return true
            if (s.length !in 2..MAX_WORD_LEN) return false
            return s.all { it in 'a'..'z' || it in 'A'..'Z' }
        }

        private val DEFAULT_BUILTIN_TRIE: EnglishWordTrie by lazy { EnglishWordTrie.defaultBuiltIn() }

        @JvmStatic
        fun adaptLearnedCase(canonicalWord: String, typedPrefix: String): String {
            if (canonicalWord.isEmpty() || typedPrefix.isEmpty()) return canonicalWord
            if (typedPrefix.length >= 2 && typedPrefix.all { it in 'A'..'Z' }) {
                return canonicalWord.uppercase(Locale.ROOT)
            }
            // If the learned word carries intentional CamelCase / Brand capitalization (`WorkBuddy`, `ZCode`, `TypeFree`),
            // always preserve its exact learned casing even when recalled via lowercase prefix (`wor`, `'wor`, `zco`).
            if (canonicalWord.any { it in 'A'..'Z' }) {
                return canonicalWord
            }
            if (typedPrefix[0] in 'A'..'Z') {
                return canonicalWord.replaceFirstChar { it.uppercaseChar() }
            }
            return canonicalWord
        }

        private fun prefersNewCasing(currentCanonical: String, incoming: String): Boolean {
            if (currentCanonical == incoming) return false
            val curHasInternalUpper = currentCanonical.drop(1).any { it in 'A'..'Z' }
            val incHasInternalUpper = incoming.drop(1).any { it in 'A'..'Z' }
            if (!curHasInternalUpper && incHasInternalUpper) return true
            val curAllLower = currentCanonical.all { it in 'a'..'z' }
            val incHasUpper = incoming.any { it in 'A'..'Z' }
            return curAllLower && incHasUpper
        }

        @JvmStatic
        fun isValidAsciiAlphaWord(s: String): Boolean {
            if (s.length !in MIN_WORD_LEN..MAX_WORD_LEN) return false
            return s.all { it in 'a'..'z' || it in 'A'..'Z' }
        }

        private fun hasTripleRepeatedChar(s: String): Boolean {
            if (s.length < 3) return false
            var run = 1
            var prev = s[0].lowercaseChar()
            for (i in 1 until s.length) {
                val cur = s[i].lowercaseChar()
                if (cur == prev) {
                    run += 1
                    if (run >= 3) return true
                } else {
                    prev = cur
                    run = 1
                }
            }
            return false
        }

        private fun extractCandidateTokens(text: String): List<String> {
            val out = ArrayList<String>(4)
            val sb = StringBuilder()
            var prevNonLetter: Char? = null
            for (i in text.indices) {
                val ch = text[i]
                if (ch in 'a'..'z' || ch in 'A'..'Z') {
                    sb.append(ch)
                } else {
                    if (sb.isNotEmpty()) {
                        // Skip tokens glued to digits/underscores/dots like `v4`, `foo_bar`, `.com`
                        val badBefore = prevNonLetter != null && (prevNonLetter.isDigit() || prevNonLetter in "_./:@-")
                        val badAfter = ch.isDigit() || ch in "_/@"
                        if (!badBefore && !badAfter) {
                            out.add(sb.toString())
                        }
                        sb.setLength(0)
                    }
                    prevNonLetter = ch
                }
            }
            if (sb.isNotEmpty()) {
                val badBefore = prevNonLetter != null && (prevNonLetter.isDigit() || prevNonLetter in "_./:@-")
                if (!badBefore) {
                    out.add(sb.toString())
                }
            }
            return out
        }
    }
}

/**
 * Exact closed-set Mandarin toneless Pinyin multi-syllable recognizer used to avoid
 * misclassifying accidental unchosen Pinyin (`nihao`, `ceshi`, `shenme`) on raw `Enter`
 * as novel lowercase English vocabulary, while letting `typefree`, `zcode`, `workbuddy`,
 * `joplin`, `claude`, `immortalwrt` pass cleanly.
 */
internal object MandarinPinyinSyllableGuard {

    private val VALID_SYLLABLES: Set<String> by lazy {
        SYLLABLE_BLOB
            .splitToSequence(',', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toHashSet()
    }

    fun isPureMultiSyllablePinyin(lowerWord: String): Boolean {
        if (lowerWord.length < 4 || !lowerWord.all { it in 'a'..'z' }) return false
        // Reject single-syllable words; check if lowerWord can be partitioned into >= 2 valid Mandarin syllables
        val n = lowerWord.length
        // minSyl[i] = minimum number of syllables (>=1) covering lowerWord[0 until i], or 0 if unreachable
        val minSyl = IntArray(n + 1)
        val maxSyl = IntArray(n + 1)
        for (i in 0 until n) {
            if (i > 0 && maxSyl[i] == 0) continue
            val maxLen = minOf(6, n - i)
            for (len in 1..maxLen) {
                val sub = lowerWord.substring(i, i + len)
                // Disallow chained single-vowel syllables like `a`+`e`+`i` masquerading as Pinyin inside English
                if (len == 1 && i > 0 && sub != "a" && sub != "e" && sub != "o") continue
                if (sub in VALID_SYLLABLES) {
                    val nextMax = maxSyl[i] + 1
                    if (nextMax > maxSyl[i + len]) {
                        maxSyl[i + len] = nextMax
                    }
                    val nextMin = if (i == 0) 1 else minSyl[i] + 1
                    if (minSyl[i + len] == 0 || nextMin < minSyl[i + len]) {
                        minSyl[i + len] = nextMin
                    }
                }
            }
        }
        return maxSyl[n] >= 2 && (lowerWord !in VALID_SYLLABLES)
    }

    private const val SYLLABLE_BLOB = """
a,ai,an,ang,ao,
ba,bai,ban,bang,bao,bei,ben,beng,bi,bian,biao,bie,bin,bing,bo,bu,
ca,cai,can,cang,cao,ce,cen,ceng,cha,chai,chan,chang,chao,che,chen,cheng,chi,chong,chou,chu,chua,chuai,chuan,chuang,chui,chun,chuo,ci,cong,cou,cu,cuan,cui,cun,cuo,
da,dai,dan,dang,dao,de,dei,den,deng,di,dia,dian,diao,die,ding,diu,dong,dou,du,duan,dui,dun,duo,
e,ei,en,eng,er,
fa,fai,fan,fang,fei,fen,feng,fo,fou,fu,
ga,gai,gan,gang,gao,ge,gei,gen,geng,gong,gou,gu,gua,guai,guan,guang,gui,gun,guo,
ha,hai,han,hang,hao,he,hei,hen,heng,hong,hou,hu,hua,huai,huan,huang,hui,hun,huo,
ji,jia,jian,jiang,jiao,jie,jin,jing,jiong,jiu,ju,juan,jue,jun,
ka,kai,kan,kang,kao,ke,kei,ken,keng,kong,kou,ku,kua,kuai,kuan,kuang,kui,kun,kuo,
la,lai,lan,lang,lao,le,lei,leng,li,lia,lian,liang,liao,lie,lin,ling,liu,lo,long,lou,lu,lv,luan,lve,lun,luo,
ma,mai,man,mang,mao,me,mei,men,meng,mi,mian,miao,mie,min,ming,miu,mo,mou,mu,
na,nai,nan,nang,nao,ne,nei,nen,neng,ni,nian,niang,niao,nie,nin,ning,niu,nong,nou,nu,nv,nuan,nve,nuo,
o,ou,
pa,pai,pan,pang,pao,pei,pen,peng,pi,pian,piao,pie,pin,ping,po,pou,pu,
qi,qia,qian,qiang,qiao,qie,qin,qing,qiong,qiu,qu,quan,que,qun,
ran,rang,rao,re,ren,reng,ri,rong,rou,ru,rua,ruan,rui,run,ruo,
sa,sai,san,sang,sao,se,sen,seng,sha,shai,shan,shang,shao,she,shei,shen,sheng,shi,shou,shu,shua,shuai,shuan,shuang,shui,shun,shuo,si,song,sou,su,suan,sui,sun,suo,
ta,tai,tan,tang,tao,te,tei,teng,ti,tian,tiao,tie,ting,tong,tou,tu,tuan,tui,tun,tuo,
wa,wai,wan,wang,wei,wen,weng,wo,wu,
xi,xia,xian,xiang,xiao,xie,xin,xing,xiong,xiu,xu,xuan,xue,xun,
ya,yan,yang,yao,ye,yi,yin,ying,yo,yong,you,yu,yuan,yue,yun,
za,zai,zan,zang,zao,ze,zei,zen,zeng,zha,zhai,zhan,zhang,zhao,zhe,zhei,zhen,zheng,zhi,zhong,zhou,zhu,zhua,zhuai,zhuan,zhuang,zhui,zhun,zhuo,zi,zong,zou,zu,zuan,zui,zun,zuo
"""
}
