package com.typefree.core.ime.predict

import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import kotlin.math.pow

/**
 * Pure Kotlin JVM 17 recency decay, word-hygiene validators, and offline Rime lexicon prefix
 * continuation index shared across Android (`:app`) and Desktop (`:desktop-shared` / `core-daemon`).
 *
 * Strictly zero platform dependencies and zero wall-clock calls (all timestamps are injected).
 */
object PredictionRecencyDecay {

    const val RECENCY_HALF_LIFE_DAYS: Double = 30.0
    const val MS_PER_DAY: Double = 86_400_000.0
    const val JITTER_FREE_WINDOW_MS: Long = 3_600_000L
    const val REAL_EPOCH_THRESHOLD_MS: Long = 946_684_800_000L // 2000-01-01T00:00:00Z

    /**
     * Entries decayed below this effective observation threshold (e.g., a 1-count observation
     * older than ~110 days) are treated as negligible aged dust during probability fusion.
     */
    const val MIN_EFFECTIVE_DECAYED_SCORE: Double = 0.08

    /**
     * Resolves a deterministic reference timestamp for decay calculation.
     * Preserves synthetic monotonic test timestamps (`< 2000-01-01`) when mixed with wall-clock defaults.
     */
    fun resolveReferenceNowMs(nowMs: Long, maxLastUsedMs: Long): Long {
        if (maxLastUsedMs in 1L until REAL_EPOCH_THRESHOLD_MS && nowMs >= REAL_EPOCH_THRESHOLD_MS) {
            return maxLastUsedMs
        }
        return maxOf(nowMs, maxLastUsedMs)
    }

    /**
     * Computes a recency-decayed ranking score with a 30-day half-life:
     * `score = count * 0.5^(ageDays / 30)`.
     *
     * Records within the same 1-hour window ([JITTER_FREE_WINDOW_MS]) are treated without decay
     * jitter so tie-breaking falls cleanly to `count DESC`, then `lastUsedMs DESC`.
     */
    fun computeDecayedScore(count: Int, lastUsedMs: Long, referenceNowMs: Long): Double {
        if (count <= 0) return 0.0
        if (lastUsedMs <= 0L || referenceNowMs <= lastUsedMs) return count.toDouble()
        val ageMs = referenceNowMs - lastUsedMs
        if (ageMs <= JITTER_FREE_WINDOW_MS) return count.toDouble()
        val ageDays = ageMs / MS_PER_DAY
        val decay = 0.5.pow(ageDays / RECENCY_HALF_LIFE_DAYS)
        return (count * decay).coerceAtLeast(1e-9)
    }

    private val EXPLICIT_PUNCTUATION_CHARS: Set<Char> = setOf(
        '，', '。', '？', '！', '；', '：', '、', '“', '”', '‘', '’',
        '（', '）', '【', '】', '《', '》', '…', '—', '～', '·', '「', '」',
        '『', '』', '〖', '〗', '￥', '％',
        ',', '.', '?', '!', ';', ':', '\'', '"', '(', ')', '[', ']', '{', '}',
        '<', '>', '-', '_', '+', '=', '*', '/', '\\', '|', '@', '#', '$', '%',
        '^', '&', '~', '`'
    )

    fun isPunctuationChar(ch: Char): Boolean {
        if (ch in EXPLICIT_PUNCTUATION_CHARS) return true
        return when (Character.getType(ch).toByte()) {
            Character.CONNECTOR_PUNCTUATION,
            Character.DASH_PUNCTUATION,
            Character.START_PUNCTUATION,
            Character.END_PUNCTUATION,
            Character.INITIAL_QUOTE_PUNCTUATION,
            Character.FINAL_QUOTE_PUNCTUATION,
            Character.OTHER_PUNCTUATION,
            Character.MATH_SYMBOL,
            Character.CURRENCY_SYMBOL,
            Character.MODIFIER_SYMBOL,
            Character.OTHER_SYMBOL -> true
            else -> false
        }
    }

    fun isPunctuationOrSymbolOnly(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.all { isPunctuationChar(it) || it.isWhitespace() }
    }

    /**
     * Validates whether [word] can participate in n-gram learning/lookup:
     * - Rejects blank strings, strings > 24 UTF-16 chars, or strings containing control/whitespace/punctuation
     * - Rejects single-character ASCII letters/digits/control chars (`length == 1 && code < 128`)
     * - Rejects pure digits
     */
    fun isValidPredictionWord(word: String): Boolean {
        val trimmed = word.trim()
        if (trimmed.isEmpty() || trimmed.length > 24) return false
        if (trimmed.any { it.isISOControl() || it.isWhitespace() || isPunctuationChar(it) }) {
            return false
        }
        if (trimmed.length == 1 && trimmed[0].code < 128) {
            return false
        }
        if (trimmed.all { it.isDigit() }) {
            return false
        }
        return true
    }
}

/**
 * Pure Kotlin JVM 17 prefix-continuation index built offline from Rime `.dict.yaml` files
 * (`cn_dicts/base.dict.yaml`, `cn_dicts/ext.dict.yaml`, `cn_dicts/others.dict.yaml`).
 *
 * Shared across Desktop and `:core-oss` callers without introducing new files into frozen `:desktop-shared`.
 */
class CoreLexiconPrefixIndex(
    private val maxSuffixesPerPrefix: Int = DEFAULT_MAX_SUFFIXES_PER_PREFIX,
    private val maxPrefixes: Int = DEFAULT_MAX_PREFIXES
) {

    @Volatile
    private var prefixTable: Map<String, List<ScoredContinuation>> = emptyMap()

    @Volatile
    var indexedEntryCount: Int = 0
        private set

    private val rebuildLock = Any()

    @Volatile
    private var lastBuiltStamps: List<DictFileStamp> = emptyList()

    var diskRebuildCount: Int = 0
        private set

    val prefixCount: Int
        get() = prefixTable.size

    fun queryScoredSuffixes(
        prefix: String,
        limit: Int = DEFAULT_MAX_SUFFIXES_PER_PREFIX
    ): List<ScoredContinuation> {
        if (limit <= 0) return emptyList()
        val clean = prefix.trim()
        if (clean.isEmpty() || clean.length > MAX_PREFIX_LEN) return emptyList()
        val hits = prefixTable[clean] ?: return emptyList()
        return if (hits.size <= limit) hits else hits.subList(0, limit)
    }

    fun querySuffixes(prefix: String, limit: Int = DEFAULT_MAX_SUFFIXES_PER_PREFIX): List<String> {
        return queryScoredSuffixes(prefix, limit).map { it.text }
    }

    fun clear() {
        synchronized(rebuildLock) {
            prefixTable = emptyMap()
            indexedEntryCount = 0
            lastBuiltStamps = emptyList()
        }
    }

    fun rebuildFromRimeSharedDir(sharedDir: File): Int {
        val cnDicts = File(sharedDir, "cn_dicts")
        if (!cnDicts.isDirectory) {
            clear()
            return 0
        }
        val files = listOf(
            File(cnDicts, "base.dict.yaml"),
            File(cnDicts, "ext.dict.yaml"),
            File(cnDicts, "others.dict.yaml")
        ).filter { it.isFile && it.length() > 0L }

        if (files.isEmpty()) {
            clear()
            return 0
        }

        val stamps = files.map { DictFileStamp.capture(it) }
        if (stamps == lastBuiltStamps && prefixTable.isNotEmpty()) {
            return indexedEntryCount
        }

        synchronized(rebuildLock) {
            if (stamps == lastBuiltStamps && prefixTable.isNotEmpty()) {
                return indexedEntryCount
            }
            val builder = Builder(maxSuffixesPerPrefix, maxPrefixes)
            for (file in files) {
                runCatching {
                    FileInputStream(file).use { input ->
                        builder.consumeRimeDictStream(input)
                    }
                }
            }
            val built = builder.build()
            prefixTable = built.first
            indexedEntryCount = built.second
            lastBuiltStamps = stamps
            diskRebuildCount++
            return built.second
        }
    }

    fun rebuildFromStreams(streams: List<InputStream>): Int {
        synchronized(rebuildLock) {
            val builder = Builder(maxSuffixesPerPrefix, maxPrefixes)
            for (stream in streams) {
                builder.consumeRimeDictStream(stream)
            }
            val built = builder.build()
            prefixTable = built.first
            indexedEntryCount = built.second
            lastBuiltStamps = emptyList()
            diskRebuildCount++
            return built.second
        }
    }

    private class Builder(
        private val maxSuffixesPerPrefix: Int,
        private val maxPrefixes: Int
    ) {
        private val rawMap = HashMap<String, HashMap<String, Int>>(16_384)
        private val prefixMaxWeight = HashMap<String, Int>(16_384)
        private val wordSelfWeights = HashMap<String, Int>(32_768)
        private var acceptedEntries = 0

        fun consumeRimeDictStream(inputStream: InputStream) {
            BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
                var inYamlHeader = false
                var line = reader.readLine()
                while (line != null) {
                    val trimmed = line.trim()
                    if (trimmed == "---") {
                        inYamlHeader = true
                    } else if (inYamlHeader) {
                        if (trimmed == "...") inYamlHeader = false
                    } else if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        val firstTab = trimmed.indexOf('\t')
                        if (firstTab > 0) {
                            val word = trimmed.substring(0, firstTab).trim()
                            if (word.length in 2..MAX_WORD_LEN && isPureCjk(word)) {
                                val weight = parseWeight(trimmed, firstTab)
                                indexWord(word, weight)
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }
        }

        private fun parseWeight(line: String, firstTab: Int): Int {
            val secondTab = line.indexOf('\t', firstTab + 1)
            if (secondTab < 0) return DEFAULT_IMPLICIT_WEIGHT
            val thirdTab = line.indexOf('\t', secondTab + 1)
            val endIdx = if (thirdTab > secondTab) thirdTab else line.length
            return parsePositiveIntSlice(line, secondTab + 1, endIdx) ?: DEFAULT_IMPLICIT_WEIGHT
        }

        private fun indexWord(word: String, weight: Int) {
            val len = word.length
            // `wordSelfWeights` is ONLY queried for `prefix` keys (`length <= MAX_PREFIX_LEN`).
            // Skipping 5..7 char phrases eliminates hundreds of thousands of unreachable HashMap entries.
            if (len <= MAX_PREFIX_LEN) {
                val prevSelf = wordSelfWeights[word] ?: 0
                if (weight > prevSelf) {
                    wordSelfWeights[word] = weight
                }
            }
            if (weight < MIN_WEIGHT_THRESHOLD && len == 2) return
            acceptedEntries++
            if (len >= 3) {
                val maxPLen = minOf(MAX_PREFIX_LEN, len - 1)
                for (pLen in 2..maxPLen) {
                    val prefix = word.substring(0, pLen)
                    val suffix = word.substring(pLen)
                    if (suffix.isNotEmpty() && suffix != prefix) {
                        addCandidate(prefix, suffix, weight)
                    }
                }
            }

            if (len in 2..4 && weight >= SINGLE_CHAR_PREFIX_MIN_WEIGHT) {
                val prefix = word.substring(0, 1)
                val suffix = word.substring(1)
                if (suffix.isNotEmpty() && suffix != prefix) {
                    addCandidate(prefix, suffix, weight)
                }
            }
        }

        private fun addCandidate(prefix: String, suffix: String, weight: Int) {
            val existingBucket = rawMap[prefix]
            if (existingBucket != null) {
                val prev = existingBucket[suffix]
                if (prev == null || weight > prev) {
                    existingBucket[suffix] = weight
                }
                val prevMax = prefixMaxWeight[prefix] ?: 0
                if (weight > prevMax) prefixMaxWeight[prefix] = weight
                return
            }
            if (rawMap.size >= maxPrefixes * 2) return
            val bucket = HashMap<String, Int>(4)
            bucket[suffix] = weight
            rawMap[prefix] = bucket
            prefixMaxWeight[prefix] = weight
        }

        fun build(): Pair<Map<String, List<ScoredContinuation>>, Int> {
            if (rawMap.isEmpty()) return emptyMap<String, List<ScoredContinuation>>() to 0

            val selectedKeys = if (rawMap.size <= maxPrefixes) {
                rawMap.keys.toList()
            } else {
                rawMap.keys
                    .sortedByDescending { prefixMaxWeight[it] ?: 0 }
                    .take(maxPrefixes)
            }

            val result = HashMap<String, List<ScoredContinuation>>(selectedKeys.size * 4 / 3 + 16)
            for (prefix in selectedKeys) {
                val bucket = rawMap[prefix] ?: continue
                val totalBucketWeight = bucket.values.sumOf { it.toLong() }.toDouble()
                val isSingleCharPrefix = prefix.length == 1
                val selfWeight = (wordSelfWeights[prefix] ?: 0).toDouble()
                val selfFactor = when {
                    isSingleCharPrefix -> 0.35
                    prefix.length >= 3 -> 0.45
                    else -> 2.20
                }
                val scale = if (isSingleCharPrefix) 0.52 else 0.68
                val smoothing = if (isSingleCharPrefix) 45_000.0 else 18_000.0
                val denom = (totalBucketWeight + selfFactor * selfWeight + smoothing).coerceAtLeast(1.0)

                val topSuffixes = bucket.entries
                    .sortedWith(
                        compareByDescending<Map.Entry<String, Int>> { it.value }
                            .thenBy { it.key.length }
                            .thenBy { it.key }
                    )
                    .take(maxSuffixesPerPrefix)
                    .map { entry ->
                        val prob = (scale * (entry.value.toDouble() / denom)).toFloat().coerceIn(0.015f, 0.76f)
                        ScoredContinuation(
                            text = entry.key,
                            probability = prob,
                            completesPartialWord = isSingleCharPrefix
                        )
                    }
                if (topSuffixes.isNotEmpty()) {
                    result[prefix] = topSuffixes
                }
            }
            return result to acceptedEntries
        }
    }

    companion object {
        const val DEFAULT_MAX_SUFFIXES_PER_PREFIX = 8
        const val DEFAULT_MAX_PREFIXES = 36_000
        const val MAX_PREFIX_LEN = 4
        const val MAX_WORD_LEN = 7
        const val DEFAULT_IMPLICIT_WEIGHT = 100
        const val MIN_WEIGHT_THRESHOLD = 10
        const val SINGLE_CHAR_PREFIX_MIN_WEIGHT = 500

        private fun isPureCjk(text: String): Boolean {
            if (text.isEmpty()) return false
            for (i in text.indices) {
                val c = text[i].code
                if (c !in 0x4E00..0x9FFF) return false
            }
            return true
        }

        private fun parsePositiveIntSlice(s: String, start: Int, end: Int): Int? {
            var i = start
            var j = end
            while (i < j && s[i].isWhitespace()) i++
            while (j > i && s[j - 1].isWhitespace()) j--
            if (i >= j) return null
            if (s[i] == '-') return 1
            if (s[i] == '+') {
                i++
                if (i >= j) return null
            }
            var acc = 0L
            for (k in i until j) {
                val ch = s[k]
                if (ch !in '0'..'9') return null
                acc = acc * 10L + (ch - '0')
                if (acc > Int.MAX_VALUE) return Int.MAX_VALUE
            }
            return acc.toInt().coerceAtLeast(1)
        }
    }

    data class DictFileStamp(
        val path: String,
        val length: Long,
        val lastModified: Long,
        val smallFileCrc32: Long
    ) {
        companion object {
            private const val SMALL_FILE_CRC_LIMIT_BYTES = 64 * 1024L

            fun capture(file: File): DictFileStamp {
                val len = file.length()
                val mtime = file.lastModified()
                val crc = if (len in 1..SMALL_FILE_CRC_LIMIT_BYTES) {
                    runCatching {
                        val crc32 = CRC32()
                        FileInputStream(file).use { input ->
                            val buf = ByteArray(4096)
                            var n = input.read(buf)
                            while (n > 0) {
                                crc32.update(buf, 0, n)
                                n = input.read(buf)
                            }
                        }
                        crc32.value
                    }.getOrDefault(-1L)
                } else {
                    -1L
                }
                return DictFileStamp(
                    path = file.absolutePath,
                    length = len,
                    lastModified = mtime,
                    smallFileCrc32 = crc
                )
            }
        }
    }
}
