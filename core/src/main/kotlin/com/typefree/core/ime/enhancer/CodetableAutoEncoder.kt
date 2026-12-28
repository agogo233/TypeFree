package com.typefree.core.ime.enhancer

import com.typefree.core.ime.importer.CustomUserPhraseFileEditor
import com.typefree.core.spi.SystemClockProvider
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

enum class CodetableAutoPhraseCollisionPolicy {
    /**
     * Default policy: when the active schema has `autoCommitUniqueFull == true` and the main table
     * has `existingCount == 1`, skip auto-coining so existing unique 4-code phrases (e.g. `tlvb -> 需要`)
     * never lose 4th-key auto-commit. Empty codes (`0`) and already-colliding slots (`>= 2`) are allowed.
     */
    PROTECT_UNIQUE_FULL,

    /** Strict policy: only auto-coin on empty codes (`existingCount == 0`). */
    EMPTY_CODE_ONLY,

    /** WindInput-style permissive policy: allow coining regardless of existing collision count. */
    UNRESTRICTED
}

data class EncodedPhrase(
    val word: String,
    val code: String
)

data class PhraseSuggestion(
    val word: String,
    val code: String
)

internal fun extractVisibleCodePoints(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val out = ArrayList<String>(text.length)
    var offset = 0
    while (offset < text.length) {
        val cp = text.codePointAt(offset)
        val len = Character.charCount(cp)
        out.add(text.substring(offset, offset + len))
        offset += len
    }
    return out
}

internal fun isPureCjkHanziUnit(singleChar: String): Boolean {
    if (singleChar.isEmpty()) return false
    val cp = singleChar.codePointAt(0)
    return Character.charCount(cp) == singleChar.length && Utf8Safety.isCjkCodePoint(cp)
}

/**
 * Stateless codetable phrase code deriver supporting per-character `stem` construction codes
 * (e.g. Wubi 86 `以 c -> stem ny`, Tiger `的 u -> stem un`) and Rime `encoder.rules` formulas
 * (`AaAbBaBb`, `AaBaCaCb`, `AaBaCaZa`, etc.).
 */
object CodetableCodeDeriver {

    @JvmStatic
    fun deriveXiaohe4Code(
        phrase: String,
        reverseLookupMap: Map<String, List<String>>
    ): String? = derivePhraseCode(
        phrase = phrase,
        reverseLookupMap = reverseLookupMap
    )

    @JvmStatic
    @JvmOverloads
    fun derivePhraseCode(
        phrase: String,
        reverseLookupMap: Map<String, List<String>>,
        stemByChar: Map<String, String> = emptyMap(),
        encoderRules: List<RimeEncoderRule> = RimeEncoderRule.DEFAULT_FOUR_CODE_RULES,
        excludeCodePrefixes: List<String> = emptyList(),
        fallbackReverseLookupMap: Map<String, List<String>> = emptyMap()
    ): String? {
        val clean = phrase.trim()
        if (clean.isEmpty() || (reverseLookupMap.isEmpty() && fallbackReverseLookupMap.isEmpty() && stemByChar.isEmpty())) return null
        val chars = extractVisibleCodePoints(clean)
        if (chars.size < 2 || !chars.all(::isPureCjkHanziUnit)) return null

        val rules = encoderRules.ifEmpty { RimeEncoderRule.DEFAULT_FOUR_CODE_RULES }
        val rule = rules.firstOrNull { it.matchesLength(chars.size) } ?: return null

        fun bestConstructionCode(ch: String): String? {
            val stem = stemByChar[ch]?.trim()?.lowercase(Locale.ROOT)
            if (!stem.isNullOrEmpty() && stem.all { it in 'a'..'z' }) {
                return stem
            }
            val primaryCodes = reverseLookupMap[ch].orEmpty()
            val fallbackCodes = fallbackReverseLookupMap[ch].orEmpty()
            if (primaryCodes.isEmpty() && fallbackCodes.isEmpty()) return null
            var best: String? = null
            for (raw in primaryCodes + fallbackCodes) {
                val candidate = raw.trim().lowercase(Locale.ROOT)
                if (candidate.isEmpty() || !candidate.all { it in 'a'..'z' }) continue
                if (excludeCodePrefixes.any { pref -> candidate.startsWith(pref) }) continue
                if (best == null || candidate.length > best.length) {
                    best = candidate
                }
            }
            return best
        }

        val charCodes = ArrayList<String>(chars.size)
        for (ch in chars) {
            val code = bestConstructionCode(ch) ?: return null
            charCodes.add(code)
        }
        return RimeEncoderRule.evaluateFormula(rule.formula, charCodes)
    }
}

/**
 * L2 pure in-memory bounded phrase suggestion tracker (sliding window of 4 + LRU tracked map +
 * bounded dismissed set). Never writes to disk automatically.
 */
class PhraseSuggestionTracker(
    private val maxTrackedEntries: Int = 256,
    private val maxDismissedEntries: Int = 128,
    private val minRepeatCount: Int = 3
) {
    private data class CharSlot(val charText: String, val codePart: String)

    private val window = ArrayList<CharSlot>(4)

    private val trackedCounts = object : LinkedHashMap<String, Int>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean {
            return size > maxTrackedEntries.coerceAtLeast(0)
        }
    }

    private val dismissedWords = object : LinkedHashMap<String, Boolean>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean {
            return size > maxDismissedEntries.coerceAtLeast(0)
        }
    }

    @Synchronized
    fun recordCommittedUnit(
        text: String,
        code: String,
        existsInDict: (String) -> Boolean,
        isUniqueSingleCharCode: (String) -> Boolean
    ): PhraseSuggestion? {
        return recordCommittedUnitWithCodeCheck(
            text = text,
            code = code,
            existsInDict = { word, _ -> existsInDict(word) },
            isUniqueSingleCharCode = isUniqueSingleCharCode,
            singleCharCodeLookup = null
        )
    }

    @Synchronized
    fun recordCommittedUnitWithCodeCheck(
        text: String,
        code: String,
        existsInDict: (word: String, phraseCode: String) -> Boolean,
        isUniqueSingleCharCode: (String) -> Boolean,
        singleCharCodeLookup: ((String) -> String?)? = null
    ): PhraseSuggestion? {
        val cleanText = text.trim()
        val cleanCode = code.trim().lowercase(Locale.ROOT)
        if (cleanText.isEmpty() || cleanCode.isEmpty() || !cleanCode.all { it in 'a'..'z' }) {
            window.clear()
            return null
        }

        val chars = extractVisibleCodePoints(cleanText)
        if (chars.isEmpty() || chars.size > 2 || !chars.all(::isPureCjkHanziUnit)) {
            window.clear()
            return null
        }

        fun resolveFallbackCode(ch: String): String? {
            val raw = singleCharCodeLookup?.invoke(ch)?.trim()?.lowercase(Locale.ROOT)
            return raw?.takeIf { it.length >= 2 && it.all { c -> c in 'a'..'z' } }
        }

        val newSlots = when (chars.size) {
            1 -> {
                val effectiveCode = if (cleanCode.length >= 2) {
                    cleanCode
                } else {
                    resolveFallbackCode(chars[0]) ?: cleanCode
                }
                listOf(CharSlot(chars[0], effectiveCode))
            }
            2 -> {
                if (cleanCode.length >= 4) {
                    listOf(
                        CharSlot(chars[0], cleanCode.substring(0, 2)),
                        CharSlot(chars[1], cleanCode.substring(2, 4))
                    )
                } else {
                    // 2-code or 3-code brief phrase (e.g., Xiaohe 3-code two-char phrase):
                    // recover per-char full codes from single-char reverse lookup so it can still
                    // combine into 3/4-char phrases without dropping the sliding window.
                    val c0 = resolveFallbackCode(chars[0])
                    val c1 = resolveFallbackCode(chars[1])
                    if (c0 != null && c1 != null) {
                        listOf(
                            CharSlot(chars[0], c0.substring(0, 2)),
                            CharSlot(chars[1], c1.substring(0, 2))
                        )
                    } else {
                        window.clear()
                        return null
                    }
                }
            }
            else -> emptyList()
        }

        for (slot in newSlots) {
            if (window.size >= 4) {
                window.removeAt(0)
            }
            window.add(slot)
        }

        if (window.size < 2) return null

        var bestSuggestion: PhraseSuggestion? = null
        val maxLen = minOf(4, window.size)
        for (len in maxLen downTo 2) {
            val slice = window.subList(window.size - len, window.size)
            val phraseChars = slice.map { it.charText }
            if (isReduplicatedPhrase(phraseChars)) continue
            val phraseCode = encodeSlots(slice) ?: continue
            val phraseWord = phraseChars.joinToString(separator = "")

            if (phraseWord in dismissedWords) continue
            if (existsInDict(phraseWord, phraseCode)) continue
            if (isUniqueSingleCharCode(phraseCode)) continue

            val nextCount = (trackedCounts[phraseWord] ?: 0) + 1
            if (maxTrackedEntries > 0) {
                trackedCounts[phraseWord] = nextCount
            }
            if (nextCount >= minRepeatCount && bestSuggestion == null) {
                bestSuggestion = PhraseSuggestion(word = phraseWord, code = phraseCode)
            }
        }
        return bestSuggestion
    }

    @Synchronized
    fun markAccepted(word: String) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        trackedCounts.remove(clean)
        if (maxDismissedEntries > 0) {
            dismissedWords[clean] = true
        }
    }

    @Synchronized
    fun markDismissed(word: String) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        trackedCounts.remove(clean)
        if (maxDismissedEntries > 0) {
            dismissedWords[clean] = true
        }
    }

    @Synchronized
    fun resetWindow() {
        window.clear()
    }

    @Synchronized
    fun trackedCount(): Int = trackedCounts.size

    private fun isReduplicatedPhrase(chars: List<String>): Boolean {
        if (chars.size < 2) return false
        // Skip all-identical single-char repeats (e.g. `好好`, `哈哈哈`, `哈哈哈哈`)
        if (chars.all { it == chars[0] }) return true
        // Skip ABAB repeated halves (e.g. `你好你好`, `谢谢谢谢`)
        if (chars.size % 2 == 0) {
            val half = chars.size / 2
            var mirrored = true
            for (i in 0 until half) {
                if (chars[i] != chars[i + half]) {
                    mirrored = false
                    break
                }
            }
            if (mirrored) return true
        }
        return false
    }

    private fun encodeSlots(slots: List<CharSlot>): String? {
        return when (slots.size) {
            2 -> {
                val c1 = slots[0].codePart
                val c2 = slots[1].codePart
                if (c1.length < 2 || c2.length < 2) null else c1.substring(0, 2) + c2.substring(0, 2)
            }
            3 -> {
                val c1 = slots[0].codePart
                val c2 = slots[1].codePart
                val c3 = slots[2].codePart
                if (c1.isEmpty() || c2.isEmpty() || c3.length < 2) null
                else "${c1[0]}${c2[0]}${c3.substring(0, 2)}"
            }
            4 -> {
                val c1 = slots[0].codePart
                val c2 = slots[1].codePart
                val c3 = slots[2].codePart
                val c4 = slots[3].codePart
                if (c1.isEmpty() || c2.isEmpty() || c3.isEmpty() || c4.isEmpty()) null
                else "${c1[0]}${c2[0]}${c3[0]}${c4[0]}"
            }
            else -> null
        }
    }
}

/**
 * Automatic phrase encoder (disabled by default) deriving 4-letter codetable entries from consecutive
 * single-char / short-unit commits and persisting them safely as `word\tcode\t1` in `<schemaId>_user.txt`.
 */
class CodetableAutoEncoder @JvmOverloads constructor(
    private val userDictFile: File,
    private val schemaId: String,
    private val onPhraseMutated: ((fileName: String, code: String, word: String, added: Boolean) -> Unit)? = null
) {
    private data class CharSlot(val charText: String, val codePart: String)

    private val sessionSlots = ArrayList<CharSlot>(4)
    private val codeToWords = LinkedHashMap<String, MutableList<String>>()
    private val headerLines = ArrayList<String>()
    private val entryLines = ArrayList<Pair<String, String>>() // (word, rawLine)

    init {
        loadFromDisk()
    }

    @Synchronized
    private fun loadFromDisk() {
        codeToWords.clear()
        headerLines.clear()
        entryLines.clear()

        if (!userDictFile.exists() || !userDictFile.isFile) {
            headerLines.addAll(defaultHeaderLines())
            return
        }

        val lines = runCatching { userDictFile.readLines(StandardCharsets.UTF_8) }.getOrNull() ?: emptyList()
        var sawBody = false
        for (raw in lines) {
            val trimmed = raw.trim()
            if (!sawBody && (trimmed.isEmpty() || trimmed.startsWith("#"))) {
                headerLines.add(raw)
                continue
            }
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            sawBody = true
            val parts = raw.split('\t')
            if (parts.size < 2) continue
            val word = parts[0].trim()
            val code = parts[1].trim()
            if (word.isEmpty() || code.isEmpty()) continue
            entryLines.add(word to raw)
            val list = codeToWords.getOrPut(code) { ArrayList(2) }
            if (word !in list) list.add(word)
        }

        if (headerLines.isEmpty()) {
            headerLines.addAll(defaultHeaderLines())
        }
    }

    private fun defaultHeaderLines(): List<String> = listOf(
        "# Rime table",
        "# coding: utf-8",
        "#@/db_name\t${schemaId}_user",
        "#@/db_type\ttabledb"
    )

    @Synchronized
    fun resetSession() {
        sessionSlots.clear()
    }

    @Synchronized
    fun lookupExact(code: String): List<String> {
        val clean = code.trim()
        if (clean.isEmpty()) return emptyList()
        return codeToWords[clean]?.toList().orEmpty()
    }

    @Synchronized
    fun recordCommittedUnit(
        text: String,
        code: String,
        existsInDict: ((word: String, code: String) -> Boolean)? = null,
        singleCharCodeLookup: ((String) -> String?)? = null
    ): EncodedPhrase? {
        val cleanText = text.trim()
        val cleanCode = code.trim().lowercase()
        if (cleanText.isEmpty() || cleanCode.isEmpty() || !cleanCode.all { it in 'a'..'z' }) {
            sessionSlots.clear()
            return null
        }

        val chars = extractAllVisibleChars(cleanText)
        if (chars.isEmpty() || chars.size > 2 || !chars.all(::isPureHanziUnit)) {
            sessionSlots.clear()
            return null
        }

        fun resolveFallbackCode(ch: String): String? {
            val raw = singleCharCodeLookup?.invoke(ch)?.trim()?.lowercase(Locale.ROOT)
            return raw?.takeIf { it.length >= 2 && it.all { c -> c in 'a'..'z' } }
        }

        val newSlots = when (chars.size) {
            1 -> {
                val effectiveCode = if (cleanCode.length >= 2) {
                    cleanCode
                } else {
                    resolveFallbackCode(chars[0]) ?: cleanCode
                }
                listOf(CharSlot(chars[0], effectiveCode))
            }
            2 -> {
                if (cleanCode.length >= 4) {
                    listOf(
                        CharSlot(chars[0], cleanCode.substring(0, 2)),
                        CharSlot(chars[1], cleanCode.substring(2, 4))
                    )
                } else {
                    val c0 = resolveFallbackCode(chars[0])
                    val c1 = resolveFallbackCode(chars[1])
                    if (c0 != null && c1 != null) {
                        listOf(
                            CharSlot(chars[0], c0.substring(0, 2)),
                            CharSlot(chars[1], c1.substring(0, 2))
                        )
                    } else {
                        sessionSlots.clear()
                        return null
                    }
                }
            }
            else -> emptyList()
        }

        if (sessionSlots.size + newSlots.size > 4) {
            sessionSlots.clear()
        }
        sessionSlots.addAll(newSlots)

        val phraseCode = encodeSlots(sessionSlots)
        val phraseWord = sessionSlots.joinToString(separator = "") { it.charText }
        if (sessionSlots.size >= 4) {
            sessionSlots.clear()
        }
        if (phraseCode == null) {
            return null
        }
        if (existsInDict?.invoke(phraseWord, phraseCode) == true) {
            return null
        }

        addPhraseEntry(phraseWord, phraseCode)
        return EncodedPhrase(word = phraseWord, code = phraseCode)
    }

    @Synchronized
    fun removePhrase(word: String, code: String): Boolean {
        val cleanWord = word.trim()
        val cleanCode = code.trim()
        if (cleanWord.isEmpty() || cleanCode.isEmpty()) return false

        val wordsForCode = codeToWords[cleanCode] ?: return false
        val removedFromMap = wordsForCode.remove(cleanWord)
        if (!removedFromMap) return false
        if (wordsForCode.isEmpty()) {
            codeToWords.remove(cleanCode)
        }

        val beforeSize = entryLines.size
        entryLines.removeAll { (w, raw) ->
            val parts = raw.split('\t')
            w == cleanWord && parts.getOrNull(1)?.trim() == cleanCode
        }
        if (entryLines.size != beforeSize) {
            persistToDisk()
        }
        onPhraseMutated?.invoke(userDictFile.name, cleanCode, cleanWord, false)
        return true
    }

    private fun encodeSlots(slots: List<CharSlot>): String? {
        return when (slots.size) {
            2 -> {
                val c1 = slots[0].codePart
                val c2 = slots[1].codePart
                if (c1.length < 2 || c2.length < 2) null else c1.substring(0, 2) + c2.substring(0, 2)
            }
            3 -> {
                val c1 = slots[0].codePart
                val c2 = slots[1].codePart
                val c3 = slots[2].codePart
                if (c1.isEmpty() || c2.isEmpty() || c3.length < 2) null
                else "${c1[0]}${c2[0]}${c3.substring(0, 2)}"
            }
            4 -> {
                val c1 = slots[0].codePart
                val c2 = slots[1].codePart
                val c3 = slots[2].codePart
                val c4 = slots[3].codePart
                if (c1.isEmpty() || c2.isEmpty() || c3.isEmpty() || c4.isEmpty()) null
                else "${c1[0]}${c2[0]}${c3[0]}${c4[0]}"
            }
            else -> null
        }
    }

    private fun addPhraseEntry(word: String, code: String) {
        val list = codeToWords.getOrPut(code) { ArrayList(2) }
        if (word in list) return
        list.add(word)
        entryLines.add(word to "$word\t$code\t1")
        persistToDisk()
        onPhraseMutated?.invoke(userDictFile.name, code, word, true)
    }

    private fun persistToDisk() {
        val content = buildString {
            for (h in headerLines) {
                appendLine(h)
            }
            for ((_, raw) in entryLines) {
                appendLine(raw)
            }
        }
        userDictFile.parentFile?.mkdirs()
        val tmp = File(userDictFile.parentFile, "${userDictFile.name}.tmp.${System.nanoTime()}")
        tmp.writeText(content, StandardCharsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                userDictFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            try {
                Files.move(tmp.toPath(), userDictFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                if (userDictFile.exists()) userDictFile.delete()
                if (!tmp.renameTo(userDictFile)) {
                    userDictFile.writeText(content, StandardCharsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    private fun extractAllVisibleChars(text: String): List<String> {
        val out = ArrayList<String>(text.length)
        var offset = 0
        while (offset < text.length) {
            val cp = text.codePointAt(offset)
            val len = Character.charCount(cp)
            out.add(text.substring(offset, offset + len))
            offset += len
        }
        return out
    }

    private fun isPureHanziUnit(singleChar: String): Boolean {
        if (singleChar.isEmpty()) return false
        val cp = singleChar.codePointAt(0)
        return Character.charCount(cp) == singleChar.length && Utf8Safety.isCjkCodePoint(cp)
    }
}

/**
 * Two-tier persistent codetable automatic phrase learner:
 * 1. Captures consecutive single-char / 2-char commits across hard boundaries, cutting at
 *    high-frequency Chinese particles (`的、了、吗、呢、吧、啊...`), trimming pronoun/copula affixes
 *    (`我、你、他、是、把、被`), and resetting after [idleTimeoutMs] inactivity.
 * 2. Derives phrase codes via `stem` construction codes + Rime `encoder.rules` formulas.
 * 3. Protects existing 4-code unique auto-commit slots (`existingCount == 1`) under
 *    [CodetableAutoPhraseCollisionPolicy.PROTECT_UNIQUE_FULL].
 * 4. Persists draft phrases locally in `<schemaId>.temp_phrases.tsv` (capacity [maxTempEntries] = 5000,
 *    never uploaded to WebDAV/LAN sync, immediately recallable as tail candidates without triggering
 *    4th-key auto-commit on empty codes) and silently promotes to `<schemaId>_user.txt` once repeated
 *    or actively selected [promoteCount] times (default 3).
 */
class PersistentCodetablePhraseLearner(
    private val schemaDir: File,
    private val schemaId: String,
    private val maxTempEntries: Int = DEFAULT_MAX_TEMP_ENTRIES,
    private val promoteCount: Int = DEFAULT_PROMOTE_COUNT,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val onPhraseMutated: ((fileName: String, code: String, word: String, added: Boolean) -> Unit)? = null
) {
    data class TempPhraseEntry(
        val word: String,
        val code: String,
        var count: Int,
        var updatedAtMs: Long
    )

    data class TempPhraseSnapshot(
        val word: String,
        val code: String,
        val count: Int,
        val targetCount: Int,
        val updatedAtMs: Long
    )

    data class LearnStepOutcome(
        val newlyStaged: List<EncodedPhrase> = emptyList(),
        val promoted: List<EncodedPhrase> = emptyList(),
        val tempSnapshotChanged: Boolean = false
    )

    private data class CharSlot(val charText: String, val constructionCode: String)

    private val tempFile = File(schemaDir, "$schemaId.temp_phrases.tsv")
    private val userEditor = CustomUserPhraseFileEditor(schemaDir, schemaId, onPhraseMutated)

    private val window = ArrayList<CharSlot>(4)
    private var lastCommitAtMs: Long = 0L
    private var windowTurnSeq: Long = 0L
    private val lastCountedTurnByKey = HashMap<String, Long>(64)

    // Key: "$word\t$code"
    private val tempEntries = LinkedHashMap<String, TempPhraseEntry>(256, 0.75f, false)
    private val dismissedWords = LinkedHashSet<String>(128)
    private var mutationsSinceFlush: Int = 0
    private var lastTempFileSig: String? = null

    private fun computeTempFileSig(): String {
        return if (tempFile.isFile) "${tempFile.lastModified()}:${tempFile.length()}" else "missing"
    }

    init {
        loadTempFromDisk()
    }

    @Synchronized
    fun resetWindow() {
        window.clear()
        lastCommitAtMs = 0L
    }

    @Synchronized
    fun reloadIfModified(): Boolean {
        if (computeTempFileSig() == lastTempFileSig) return false
        loadTempFromDisk()
        return true
    }

    @Synchronized
    fun reloadFromDisk() {
        loadTempFromDisk()
    }

    @Synchronized
    fun snapshotTempWordsByCode(): Map<String, List<String>> {
        if (tempEntries.isEmpty()) return emptyMap()
        val byCode = LinkedHashMap<String, MutableList<TempPhraseEntry>>()
        for (entry in tempEntries.values) {
            if (entry.word in dismissedWords) continue
            byCode.getOrPut(entry.code) { ArrayList(2) }.add(entry)
        }
        val out = LinkedHashMap<String, List<String>>(byCode.size)
        for ((code, list) in byCode) {
            list.sortWith(compareByDescending<TempPhraseEntry> { it.count }.thenByDescending { it.updatedAtMs })
            out[code] = list.map { it.word }
        }
        return out
    }

    @Synchronized
    fun tempEntryCount(): Int = tempEntries.size

    @Synchronized
    fun listTempPhrases(): List<TempPhraseSnapshot> {
        if (tempEntries.isEmpty()) return emptyList()
        return tempEntries.values
            .asSequence()
            .filter { it.word !in dismissedWords }
            .sortedWith(
                compareByDescending<TempPhraseEntry> { it.updatedAtMs }
                    .thenByDescending { it.count }
            )
            .map {
                TempPhraseSnapshot(
                    word = it.word,
                    code = it.code,
                    count = it.count,
                    targetCount = promoteCount,
                    updatedAtMs = it.updatedAtMs
                )
            }
            .toList()
    }

    /**
     * Immediately promotes a staged Tier-1 temporary phrase into `<schemaId>_user.txt` (or `_top.txt`
     * when [isTopPinned] is true) and removes it from `<schemaId>.temp_phrases.tsv`.
     */
    @Synchronized
    fun promoteTempPhraseNow(
        word: String,
        code: String,
        isTopPinned: Boolean = false
    ): Boolean {
        val cleanWord = word.trim()
        val cleanCode = code.trim().lowercase(Locale.ROOT)
        if (cleanWord.isEmpty() || cleanCode.isEmpty()) return false
        val key = "$cleanWord\t$cleanCode"
        val removed = tempEntries.remove(key) != null
        dismissedWords.remove(cleanWord)
        if (removed) {
            persistTempToDisk()
        }
        userEditor.addPhrase(word = cleanWord, code = cleanCode, isTopPinned = isTopPinned)
        return true
    }

    @Synchronized
    fun isTempPhrase(word: String, code: String): Boolean {
        return tempEntries.containsKey("${word.trim()}\t${code.trim().lowercase(Locale.ROOT)}")
    }

    /**
     * Records an explicit user selection/commit of an existing temporary phrase from the candidate bar.
     * Increments usage count and silently promotes to `<schemaId>_user.txt` once `count >= promoteCount`.
     */
    @Synchronized
    fun recordTempCandidateCommitted(
        word: String,
        code: String,
        nowMs: Long = SystemClockProvider.nowMs()
    ): EncodedPhrase? {
        val cleanWord = word.trim()
        val cleanCode = code.trim().lowercase(Locale.ROOT)
        if (cleanWord.isEmpty() || cleanCode.isEmpty()) return null
        val key = "$cleanWord\t$cleanCode"
        val existing = tempEntries[key] ?: return null

        existing.count += 1
        existing.updatedAtMs = nowMs
        if (existing.count >= promoteCount) {
            tempEntries.remove(key)
            persistTempToDisk()
            userEditor.addPhrase(word = cleanWord, code = cleanCode, isTopPinned = false)
            return EncodedPhrase(word = cleanWord, code = cleanCode)
        }
        persistTempToDisk()
        return null
    }

    @Synchronized
    fun removeOrDismissPhrase(word: String, code: String? = null): Boolean {
        val cleanWord = word.trim()
        if (cleanWord.isEmpty()) return false
        var removedFromTemp = false
        var dismissedChanged = false
        val cleanCode = code?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (cleanCode.isNotEmpty()) {
            if (tempEntries.remove("$cleanWord\t$cleanCode") != null) {
                removedFromTemp = true
            }
        } else {
            val iter = tempEntries.entries.iterator()
            while (iter.hasNext()) {
                if (iter.next().value.word == cleanWord) {
                    iter.remove()
                    removedFromTemp = true
                }
            }
        }
        if (dismissedWords.add(cleanWord)) {
            while (dismissedWords.size > MAX_DISMISSED_WORDS) {
                val first = dismissedWords.firstOrNull() ?: break
                dismissedWords.remove(first)
            }
            dismissedChanged = true
        }
        if (removedFromTemp || dismissedChanged) {
            persistTempToDisk()
        }
        return removedFromTemp
    }

    @Synchronized
    fun recordCommittedUnit(
        text: String,
        code: String,
        nowMs: Long = SystemClockProvider.nowMs(),
        autoCommitUniqueFull: Boolean = true,
        collisionPolicy: CodetableAutoPhraseCollisionPolicy = CodetableAutoPhraseCollisionPolicy.PROTECT_UNIQUE_FULL,
        reverseLookupMap: Map<String, List<String>> = emptyMap(),
        stemByChar: Map<String, String> = emptyMap(),
        encoderRules: List<RimeEncoderRule> = RimeEncoderRule.DEFAULT_FOUR_CODE_RULES,
        excludeCodePrefixes: List<String> = emptyList(),
        fallbackReverseLookupMap: Map<String, List<String>> = emptyMap(),
        existsInPermanentDict: (word: String, phraseCode: String) -> Boolean = { _, _ -> false },
        existingMainCandidateCount: (phraseCode: String) -> Int = { 0 }
    ): LearnStepOutcome {
        if (lastCommitAtMs > 0L && idleTimeoutMs > 0L && (nowMs - lastCommitAtMs) > idleTimeoutMs) {
            window.clear()
        }
        lastCommitAtMs = nowMs

        val cleanText = text.trim()
        val cleanCode = code.trim().lowercase(Locale.ROOT)
        if (cleanText.isEmpty() || cleanCode.isEmpty() || !cleanCode.all { it in 'a'..'z' }) {
            window.clear()
            return LearnStepOutcome()
        }

        val chars = extractVisibleCodePoints(cleanText)
        // Hard boundary: non-CJK or an already-formed >=3-char phrase immediately cuts the sliding window
        if (chars.isEmpty() || chars.size > 2 || !chars.all(::isPureCjkHanziUnit)) {
            window.clear()
            return LearnStepOutcome()
        }

        // Hard boundary: single-character grammatical particles (`的、了、吗、呢、吧、啊...`) act as
        // natural Chinese word separators and never join newly coined phrases.
        if (chars.size == 1 && chars[0] in HARD_BOUNDARY_PARTICLES) {
            window.clear()
            return LearnStepOutcome()
        }
        if (chars.size == 2 && (chars[0] in HARD_BOUNDARY_PARTICLES || chars[1] in HARD_BOUNDARY_PARTICLES)) {
            window.clear()
            return LearnStepOutcome()
        }

        val rules = encoderRules.ifEmpty { RimeEncoderRule.DEFAULT_FOUR_CODE_RULES }

        fun resolveCharConstructionCode(ch: String, typedFallback: String?): String? {
            val stem = stemByChar[ch]?.trim()?.lowercase(Locale.ROOT)
            if (!stem.isNullOrEmpty() && stem.all { it in 'a'..'z' }) {
                return stem
            }
            val primaryCodes = reverseLookupMap[ch].orEmpty()
            val fallbackCodes = fallbackReverseLookupMap[ch].orEmpty()
            if (primaryCodes.isNotEmpty() || fallbackCodes.isNotEmpty()) {
                var best: String? = null
                for (raw in primaryCodes + fallbackCodes) {
                    val c = raw.trim().lowercase(Locale.ROOT)
                    if (c.isEmpty() || !c.all { ch2 -> ch2 in 'a'..'z' }) continue
                    if (excludeCodePrefixes.any { pref -> c.startsWith(pref) }) continue
                    if (best == null || c.length > best.length) {
                        best = c
                    }
                }
                if (best != null && best.length >= 2) {
                    return best
                }
            }
            return typedFallback?.takeIf { it.length >= 2 && it.all { c -> c in 'a'..'z' } }
        }

        val newSlots: List<CharSlot> = when (chars.size) {
            1 -> {
                val resolved = resolveCharConstructionCode(chars[0], cleanCode)
                if (resolved == null) {
                    window.clear()
                    return LearnStepOutcome()
                }
                listOf(CharSlot(chars[0], resolved))
            }
            2 -> {
                val typed0 = if (cleanCode.length >= 4) cleanCode.substring(0, 2) else null
                val typed1 = if (cleanCode.length >= 4) cleanCode.substring(2, 4) else null
                val c0 = resolveCharConstructionCode(chars[0], typed0)
                val c1 = resolveCharConstructionCode(chars[1], typed1)
                if (c0 == null || c1 == null) {
                    window.clear()
                    return LearnStepOutcome()
                }
                listOf(CharSlot(chars[0], c0), CharSlot(chars[1], c1))
            }
            else -> emptyList()
        }

        for (slot in newSlots) {
            if (window.size >= 4) {
                window.removeAt(0)
            }
            window.add(slot)
        }
        if (window.size < 2) return LearnStepOutcome()

        windowTurnSeq += 1L
        val newlyStaged = ArrayList<EncodedPhrase>(2)
        val promoted = ArrayList<EncodedPhrase>(1)
        var tempChanged = false

        val maxLen = minOf(4, window.size)
        for (len in maxLen downTo 2) {
            val slice = window.subList(window.size - len, window.size)
            val phraseChars = slice.map { it.charText }
            if (isReduplicatedOrAffixStopPhrase(phraseChars)) continue

            val rule = rules.firstOrNull { it.matchesLength(phraseChars.size) } ?: continue
            val phraseCode = RimeEncoderRule.evaluateFormula(
                rule.formula,
                slice.map { it.constructionCode }
            ) ?: continue
            if (excludeCodePrefixes.any { pref -> phraseCode.startsWith(pref) }) continue

            val phraseWord = phraseChars.joinToString(separator = "")
            if (phraseWord in dismissedWords) continue
            if (existsInPermanentDict(phraseWord, phraseCode)) continue

            val key = "$phraseWord\t$phraseCode"
            val prevTurn = lastCountedTurnByKey[key]
            if (prevTurn == windowTurnSeq) continue

            val existingEntry = tempEntries[key]
            if (existingEntry == null) {
                val mainCount = existingMainCandidateCount(phraseCode).coerceAtLeast(0)
                val allowedByCollisionPolicy = when (collisionPolicy) {
                    CodetableAutoPhraseCollisionPolicy.EMPTY_CODE_ONLY -> mainCount == 0
                    CodetableAutoPhraseCollisionPolicy.PROTECT_UNIQUE_FULL ->
                        !(autoCommitUniqueFull && mainCount == 1) && mainCount < MAX_COLLISION_SLOT_CAP
                    CodetableAutoPhraseCollisionPolicy.UNRESTRICTED -> true
                }
                if (!allowedByCollisionPolicy) continue

                if (promoteCount <= 1) {
                    userEditor.addPhrase(word = phraseWord, code = phraseCode, isTopPinned = false)
                    promoted.add(EncodedPhrase(word = phraseWord, code = phraseCode))
                } else {
                    tempEntries[key] = TempPhraseEntry(
                        word = phraseWord,
                        code = phraseCode,
                        count = 1,
                        updatedAtMs = nowMs
                    )
                    lastCountedTurnByKey[key] = windowTurnSeq
                    newlyStaged.add(EncodedPhrase(word = phraseWord, code = phraseCode))
                    tempChanged = true
                    evictOverflowIfNeeded()
                }
            } else {
                existingEntry.count += 1
                existingEntry.updatedAtMs = nowMs
                lastCountedTurnByKey[key] = windowTurnSeq
                tempChanged = true
                if (existingEntry.count >= promoteCount) {
                    tempEntries.remove(key)
                    userEditor.addPhrase(word = phraseWord, code = phraseCode, isTopPinned = false)
                    promoted.add(EncodedPhrase(word = phraseWord, code = phraseCode))
                }
            }
        }

        if (tempChanged) {
            persistTempToDisk()
        }
        return LearnStepOutcome(
            newlyStaged = newlyStaged,
            promoted = promoted,
            tempSnapshotChanged = tempChanged
        )
    }

    private fun evictOverflowIfNeeded() {
        val cap = maxTempEntries.coerceAtLeast(32)
        if (tempEntries.size <= cap) return
        mutationsSinceFlush += 1
        // Evict lowest-count, oldest entries down to 90% of capacity in a single batch
        val targetSize = (cap * 9) / 10
        val victims = tempEntries.entries
            .sortedWith(compareBy<MutableMap.MutableEntry<String, TempPhraseEntry>> { it.value.count }.thenBy { it.value.updatedAtMs })
            .take((tempEntries.size - targetSize).coerceAtLeast(1))
            .map { it.key }
        for (k in victims) {
            tempEntries.remove(k)
        }
    }

    private fun isReduplicatedOrAffixStopPhrase(chars: List<String>): Boolean {
        if (chars.size < 2) return true
        // Trim pronoun / copula / preposition edge glue (`找我`, `你的`, `是他`, `把门`, `被他`)
        if (chars.first() in EDGE_STOP_CHARS || chars.last() in EDGE_STOP_CHARS) return true
        if (chars.any { it in HARD_BOUNDARY_PARTICLES }) return true
        if (chars.all { it == chars[0] }) return true
        if (chars.size % 2 == 0) {
            val half = chars.size / 2
            var mirrored = true
            for (i in 0 until half) {
                if (chars[i] != chars[i + half]) {
                    mirrored = false
                    break
                }
            }
            if (mirrored) return true
        }
        return false
    }

    private fun loadTempFromDisk() {
        tempEntries.clear()
        dismissedWords.clear()
        if (!tempFile.isFile) {
            lastTempFileSig = "missing"
            return
        }
        val lines = runCatching { tempFile.readLines(StandardCharsets.UTF_8) }.getOrNull() ?: return
        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith(DISMISSED_PREFIX)) {
                val w = trimmed.removePrefix(DISMISSED_PREFIX).trim()
                if (w.isNotEmpty()) dismissedWords.add(w)
                continue
            }
            if (trimmed.startsWith("#")) continue
            val parts = raw.split('\t')
            if (parts.size < 2) continue
            val word = parts[0].trim()
            val code = parts[1].trim().lowercase(Locale.ROOT)
            if (word.isEmpty() || code.isEmpty() || !code.all { it in 'a'..'z' }) continue
            val count = parts.getOrNull(2)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val ts = parts.getOrNull(3)?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            tempEntries["$word\t$code"] = TempPhraseEntry(word = word, code = code, count = count, updatedAtMs = ts)
        }
        lastTempFileSig = computeTempFileSig()
    }

    private fun persistTempToDisk() {
        val content = buildString {
            appendLine("# TypeFree local temporary codetable phrases (not synced)")
            for (w in dismissedWords) {
                append(DISMISSED_PREFIX).appendLine(w)
            }
            for (entry in tempEntries.values) {
                append(entry.word).append('\t')
                    .append(entry.code).append('\t')
                    .append(entry.count).append('\t')
                    .appendLine(entry.updatedAtMs)
            }
        }
        schemaDir.mkdirs()
        val tmp = File(schemaDir, "${tempFile.name}.tmp.${System.nanoTime()}")
        runCatching {
            tmp.writeText(content, StandardCharsets.UTF_8)
            try {
                Files.move(
                    tmp.toPath(),
                    tempFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Exception) {
                Files.move(tmp.toPath(), tempFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }.onFailure {
            runCatching { tempFile.writeText(content, StandardCharsets.UTF_8) }
            runCatching { tmp.delete() }
        }
        lastTempFileSig = computeTempFileSig()
    }

    companion object {
        const val DEFAULT_MAX_TEMP_ENTRIES: Int = 5_000
        const val DEFAULT_PROMOTE_COUNT: Int = 3
        const val DEFAULT_IDLE_TIMEOUT_MS: Long = 12_000L
        private const val MAX_COLLISION_SLOT_CAP: Int = 6
        private const val MAX_DISMISSED_WORDS: Int = 512
        private const val DISMISSED_PREFIX: String = "#!dismissed\t"

        val HARD_BOUNDARY_PARTICLES: Set<String> = setOf(
            "的", "了", "吗", "呢", "吧", "啊", "呀", "哦", "嘛", "啦", "喽", "着", "过"
        )

        val EDGE_STOP_CHARS: Set<String> = setOf(
            "我", "你", "他", "她", "它", "们", "是", "把", "被", "给", "和", "与", "在"
        )
    }
}
