package com.typefree.core.ime.lexicon

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Deterministic, pure-JVM streaming dictionary verifier, noise sanitizer, and unified-scale
 * reweighter for upstream OTA Rime Pinyin lexicons (`base.dict.yaml`, `ext.dict.yaml`, and
 * `tencent.dict.yaml`).
 *
 * Responsibilities:
 * 1. Verifies raw upstream SHA-256 digest before accepting or transforming an OTA dictionary file.
 * 2. Strips malformed entries and broken syntactic noise (`DROP_NOISE_WORDS` such as `有不`, `不与`,
 *    single-syllable or syllable-truncated multi-character garbage compounds, repeated-character
 *    spam, and low-quality 4+ char agglutinated particle/clause fragments in `ext`/`tencent`).
 * 3. Damps written/legal/forum outlier spikes and blends oral weights into full `base.dict.yaml`
 *    using the bundled compact lexicon's spoken-blended weights and character priors.
 * 4. Replaces uniform placeholder `100` weights in `ext.dict.yaml` and `tencent.dict.yaml` with
 *    deterministic character + 2/3-char prefix/suffix compositional priors on the unified `base`
 *    tail scale (`[5, 1_800]`), preserving high-utility phrases above obscure transliterations
 *    without overriding core `base` vocabulary.
 */
object RimeOtaDictSanitizer {

    const val SANITIZED_HEADER_MARKER = "# TypeFree-Sanitized-OTA: v1"

    const val UPSTREAM_BASE_SHA256 =
        "5a10ef44d5939071c026d954e181c5ebea2b96468da84da391966866d12cbe9f"
    const val UPSTREAM_EXT_SHA256 =
        "436a551937c496c5d6a46e95f8858d239d226a2204c2d64c8beefbff744f6bdd"
    const val UPSTREAM_TENCENT_SHA256 =
        "a57c5d1bdd0f4803cc2747b06447992eb8aa0f7f868404b78a0953f08cc0a7c2"

    enum class OtaDictKind {
        BASE,
        EXT,
        TENCENT
    }

    data class SanitizeReport(
        val kind: OtaDictKind,
        val inputEntries: Int,
        val outputEntries: Int,
        val droppedNoiseCount: Int,
        val dampedSpikeCount: Int,
        val reweightedCount: Int
    )

    /**
     * Broken high-weight non-word artifacts in upstream `base.dict.yaml`.
     */
    val DROP_NOISE_WORDS: Set<String> = setOf(
        "有不",
        "不与",
        "日至",
        "在这里的"
    )

    /**
     * Legal, political, forum-crawler, and easter-egg outlier spikes (> 500,000 in upstream `base`)
     * whose raw written weight must be smoothly log-damped.
     */
    val OUTLIER_SPIKE_WORDS: Set<String> = setOf(
        "江泽民", "江泽民同志", "三国群英传", "五个亿", "版权", "守法", "侵犯",
        "执法", "违法", "非法", "猥琐", "欺诈", "拆迁", "查处", "债券", "披露",
        "全国人大常委会", "有限责任公司", "宏观调控", "市场经济", "判决", "承包",
        "证券", "招标", "章程", "不与", "有不", "精神", "超级版主", "阅读权限",
        "发表时间", "文章来源", "注册时间", "本论坛", "本帖", "发帖", "头衔"
    )

    private val TRAILING_CLAUSE_PARTICLES: Set<Int> = buildCodePointSet(
        "了吗呢吧啊呀哦嘛啦哈呗么的"
    )

    private val INTERNAL_GLUE_PARTICLES: Set<Int> = buildCodePointSet(
        "的了"
    )

    private val FOUR_CHAR_GLUE_PREFIXES: Set<String> = setOf(
        "啊的", "啊了", "一个", "一下", "一两", "这几", "那几"
    )

    /**
     * Immutable character and lexical prior table built from bundled `8105.dict.yaml`
     * and bundled spoken-reweighted `base.dict.yaml`.
     */
    class PriorContext private constructor(
        private val charWeights: Map<Int, Long>,
        private val oralBaseEntryWeights: Map<String, Int>,
        private val oralWordMaxWeights: Map<String, Int>
    ) {
        fun charPrior(codePoint: Int): Long {
            return charWeights[codePoint] ?: DEFAULT_RARE_CHAR_WEIGHT
        }

        fun lookupOralBaseWeight(word: String, code: String?): Int? {
            if (!code.isNullOrEmpty()) {
                oralBaseEntryWeights["$word\t$code"]?.let { return it }
            }
            return null
        }

        fun lookupWordMaxWeight(word: String): Int {
            return oralWordMaxWeights[word] ?: 0
        }

        fun hasOralLexicon(): Boolean = oralWordMaxWeights.isNotEmpty()

        fun hasCharPriors(): Boolean = charWeights.isNotEmpty()

        /**
         * Estimates a unified `base`-scale prior weight from single-character geometric frequency
         * and 2-char/3-char prefix & suffix lexical priors.
         */
        fun estimateWordBaseScalePrior(word: String): Int {
            val cps = toCodePoints(word)
            if (cps.isEmpty()) return 10
            var logSum = 0.0
            var minCpWt = Long.MAX_VALUE
            for (cp in cps) {
                val w = max(1L, charPrior(cp))
                if (w < minCpWt) minCpWt = w
                logSum += ln(w.toDouble())
            }
            val geomChar = kotlin.math.exp(logSum / cps.size.toDouble())

            var compPrior = 0.0
            if (cps.size >= 3) {
                val p2 = String(cps, 0, 2)
                val s2 = String(cps, cps.size - 2, 2)
                val wP2 = lookupWordMaxWeight(p2)
                val wS2 = lookupWordMaxWeight(s2)
                if (wP2 > 0 && wS2 > 0) {
                    compPrior = sqrt(wP2.toDouble() * wS2.toDouble()) * 0.18
                } else if (wP2 > 0 || wS2 > 0) {
                    compPrior = max(wP2, wS2).toDouble() * 0.07
                }
                if (cps.size >= 4) {
                    val p3 = String(cps, 0, 3)
                    val wP3 = lookupWordMaxWeight(p3)
                    if (wP3 > 0) {
                        compPrior = max(compPrior, wP3.toDouble() * 0.16)
                    }
                }
            }

            // Scale geometric single-char mass (~1e3..5e6) onto 2..4 char base word scale (~80..180,000)
            val lengthDecay = when {
                cps.size <= 2 -> 0.085
                cps.size == 3 -> 0.032
                cps.size == 4 -> 0.018
                else -> 0.010 / (cps.size - 3).toDouble()
            }
            val minRatio = if (geomChar > 0.0 && minCpWt < Long.MAX_VALUE) {
                (minCpWt.toDouble() / geomChar).coerceIn(0.15, 1.0)
            } else {
                0.5
            }
            val charScaled = geomChar * lengthDecay * sqrt(minRatio)
            return max(8, (0.65 * charScaled + 0.35 * compPrior).roundToInt())
        }

        /**
         * Replaces uniform `100` placeholder weights in `ext.dict.yaml` / `tencent.dict.yaml`
         * on the unified `base` tail scale (`[8, 1_800]` for `EXT`, `[5, 1_400]` for `TENCENT`).
         */
        fun estimatePlaceholderReplacementWeight(word: String, kind: OtaDictKind): Int {
            val cps = toCodePoints(word)
            if (cps.isEmpty()) return if (kind == OtaDictKind.EXT) 8 else 5

            var log10Sum = 0.0
            var minCharWt = Long.MAX_VALUE
            var hasNonCjk = false
            for (cp in cps) {
                if (!isCjkHan(cp)) {
                    hasNonCjk = true
                }
                val cw = max(1L, charPrior(cp))
                if (cw < minCharWt) minCharWt = cw
                log10Sum += log10(cw.toDouble())
            }
            val meanLog10Char = log10Sum / cps.size.toDouble() // Typically 2.0 (rare) .. 6.6 (very common)
            val minLog10Char = log10(max(1L, minCharWt).toDouble())

            // Normalized character familiarity score in [0.0, 1.0]
            val charNorm = ((0.70 * meanLog10Char + 0.30 * minLog10Char - 2.60) / 3.60)
                .coerceIn(0.0, 1.0)

            var prefixBoost = 0.0
            if (cps.size >= 3) {
                val p2 = String(cps, 0, 2)
                val s2 = String(cps, cps.size - 2, 2)
                val wP2 = lookupWordMaxWeight(p2)
                val wS2 = lookupWordMaxWeight(s2)
                if (wP2 > 0 && wS2 > 0) {
                    val jointLog = (log10(wP2.toDouble()) + log10(wS2.toDouble())) * 0.5
                    prefixBoost = ((jointLog - 2.5) / 3.3).coerceIn(0.05, 1.0)
                } else if (wP2 > 0 || wS2 > 0) {
                    val singleLog = log10(max(wP2, wS2).toDouble())
                    prefixBoost = ((singleLog - 2.7) / 3.5).coerceIn(0.02, 0.62)
                }
                if (cps.size >= 4) {
                    val p3 = String(cps, 0, 3)
                    val s3 = String(cps, cps.size - 3, 3)
                    val best3 = max(lookupWordMaxWeight(p3), lookupWordMaxWeight(s3))
                    if (best3 > 0) {
                        val log3 = log10(best3.toDouble())
                        prefixBoost = max(prefixBoost, ((log3 - 2.5) / 3.2).coerceIn(0.05, 0.85))
                    }
                }
            }

            val combinedScore = (0.52 * charNorm + 0.48 * prefixBoost).coerceIn(0.0, 1.0)
            val lengthFactor = when {
                cps.size <= 3 -> 1.00
                cps.size == 4 -> 0.92
                cps.size == 5 -> 0.68
                cps.size == 6 -> 0.48
                else -> 0.30
            } * (if (hasNonCjk) 0.55 else 1.0)

            val (minWt, maxWt) = if (kind == OtaDictKind.EXT) 8 to 1_800 else 5 to 1_400
            // Exponential curve preserves fine order across low, mid, and high familiarity compounds
            val curved = combinedScore.pow(2.15) * lengthFactor
            val mapped = (minWt + (maxWt - minWt) * curved).roundToInt()
            return mapped.coerceIn(minWt, maxWt)
        }

        companion object {
            private const val DEFAULT_RARE_CHAR_WEIGHT = 1_200L

            fun empty(): PriorContext = PriorContext(emptyMap(), emptyMap(), emptyMap())

            fun fromFiles(
                charDict8105File: File?,
                compactBaseDictFile: File?
            ): PriorContext {
                val charStream = charDict8105File?.takeIf { it.isFile && it.length() > 0L }
                    ?.let { BufferedInputStream(FileInputStream(it), 32 * 1024) }
                val baseStream = compactBaseDictFile?.takeIf { it.isFile && it.length() > 0L }
                    ?.let { BufferedInputStream(FileInputStream(it), 64 * 1024) }
                return try {
                    fromStreams(charStream, baseStream)
                } finally {
                    runCatching { charStream?.close() }
                    runCatching { baseStream?.close() }
                }
            }

            fun fromStreams(
                charDict8105Stream: InputStream?,
                compactBaseDictStream: InputStream?
            ): PriorContext {
                val charMap = HashMap<Int, Long>(10_240)
                if (charDict8105Stream != null) {
                    parseRimeBodyLines(charDict8105Stream) { line ->
                        val tab1 = line.indexOf('\t')
                        if (tab1 <= 0) return@parseRimeBodyLines
                        val word = line.substring(0, tab1).trim()
                        if (word.isEmpty() || word.codePointCount(0, word.length) != 1) {
                            return@parseRimeBodyLines
                        }
                        val tab2 = line.indexOf('\t', tab1 + 1)
                        val wt = if (tab2 > tab1) {
                            line.substring(tab2 + 1).trim().toLongOrNull() ?: 0L
                        } else {
                            0L
                        }
                        if (wt > 0L) {
                            val cp = word.codePointAt(0)
                            charMap[cp] = (charMap[cp] ?: 0L) + wt
                        }
                    }
                }

                val entryMap = HashMap<String, Int>(81_920)
                val wordMaxMap = HashMap<String, Int>(81_920)
                if (compactBaseDictStream != null) {
                    parseRimeBodyLines(compactBaseDictStream) { line ->
                        val tab1 = line.indexOf('\t')
                        if (tab1 <= 0) return@parseRimeBodyLines
                        val tab2 = line.indexOf('\t', tab1 + 1)
                        if (tab2 <= tab1) return@parseRimeBodyLines
                        val word = line.substring(0, tab1).trim()
                        val code = line.substring(tab1 + 1, tab2).trim()
                        val wt = line.substring(tab2 + 1).trim().toIntOrNull() ?: return@parseRimeBodyLines
                        if (word.isNotEmpty() && code.isNotEmpty() && wt > 0) {
                            val key = "$word\t$code"
                            val prevEntry = entryMap[key] ?: 0
                            if (wt > prevEntry) entryMap[key] = wt
                            val prevMax = wordMaxMap[word] ?: 0
                            if (wt > prevMax) wordMaxMap[word] = wt
                        }
                    }
                }

                return PriorContext(
                    charWeights = charMap,
                    oralBaseEntryWeights = entryMap,
                    oralWordMaxWeights = wordMaxMap
                )
            }

            private inline fun parseRimeBodyLines(
                stream: InputStream,
                onBodyLine: (String) -> Unit
            ) {
                val reader = BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024)
                var sawYamlStart = false
                var inHeader = false
                while (true) {
                    val raw = reader.readLine() ?: break
                    val trimmed = raw.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                    if (!sawYamlStart && trimmed == "---") {
                        sawYamlStart = true
                        inHeader = true
                        continue
                    }
                    if (inHeader) {
                        if (trimmed == "...") {
                            inHeader = false
                        }
                        continue
                    }
                    onBodyLine(raw)
                }
            }
        }
    }

    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        BufferedInputStream(FileInputStream(file), 32 * 1024).use { input ->
            val buf = ByteArray(32 * 1024)
            var n = input.read(buf)
            while (n > 0) {
                digest.update(buf, 0, n)
                n = input.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyOrThrowSha256(file: File, expectedSha256: String, label: String = file.name): String {
        val actual = computeSha256Hex(file)
        val normalizedExpected = expectedSha256.trim().lowercase(Locale.ROOT)
        if (normalizedExpected.isNotEmpty() && actual != normalizedExpected) {
            throw SecurityException(
                "$label SHA-256 校验失败 (expected=${normalizedExpected.take(12)}…, actual=${actual.take(12)}…)"
            )
        }
        return actual
    }

    fun isAlreadySanitized(file: File): Boolean {
        if (!file.isFile || file.length() == 0L) return false
        return runCatching {
            BufferedReader(InputStreamReader(FileInputStream(file), StandardCharsets.UTF_8), 4 * 1024).use { reader ->
                repeat(32) {
                    val line = reader.readLine() ?: return@use false
                    if (line.trim() == SANITIZED_HEADER_MARKER) return@use true
                    if (line.trim() == "...") return@use false
                }
                false
            }
        }.getOrDefault(false)
    }

    /**
     * Verifies [expectedRawSha256] (if non-blank) on [targetFile], then deterministically
     * stream-sanitizes [targetFile] via a sibling temporary file and atomically swaps it back.
     */
    fun sanitizeFileInPlace(
        kind: OtaDictKind,
        targetFile: File,
        priors: PriorContext = PriorContext.empty(),
        expectedRawSha256: String? = null
    ): SanitizeReport {
        require(targetFile.isFile && targetFile.length() > 0L) {
            "OTA dictionary file missing or empty: ${targetFile.path}"
        }
        if (!expectedRawSha256.isNullOrBlank()) {
            verifyOrThrowSha256(targetFile, expectedRawSha256, label = targetFile.name)
        }
        val tmpOut = File(targetFile.parentFile, "${targetFile.name}.sanitized.tmp")
        return try {
            val report = BufferedInputStream(FileInputStream(targetFile), 64 * 1024).use { input ->
                BufferedOutputStream(FileOutputStream(tmpOut), 64 * 1024).use { output ->
                    sanitizeStream(kind = kind, input = input, output = output, priors = priors)
                }
            }
            if (report.outputEntries <= 0) {
                throw IllegalArgumentException("Sanitized OTA dictionary produced 0 valid entries: ${targetFile.name}")
            }
            replaceFileAtomically(tmpOut, targetFile)
            report
        } catch (t: Throwable) {
            runCatching { tmpOut.delete() }
            throw t
        }
    }

    /**
     * Inspects an already-retained on-disk OTA dictionary (e.g. when `preserveFullBaseDict = true`
     * across an app upgrade). If and only if its on-disk digest equals [rawUpstreamSha256]
     * (meaning it is a genuine unsanitized raw upstream OTA file rather than an already-sanitized
     * file or custom user dictionary), sanitizes it deterministically in-place.
     */
    fun sanitizeRetainedRawOtaFileIfNeeded(
        kind: OtaDictKind,
        targetFile: File,
        rawUpstreamSha256: String,
        priorsLoader: () -> PriorContext
    ): SanitizeReport? {
        if (!targetFile.isFile || targetFile.length() == 0L) return null
        if (isAlreadySanitized(targetFile)) return null
        val normalizedExpected = rawUpstreamSha256.trim().lowercase(Locale.ROOT)
        if (normalizedExpected.isEmpty()) return null
        val actualSha = runCatching { computeSha256Hex(targetFile) }.getOrNull() ?: return null
        if (actualSha != normalizedExpected) return null
        return sanitizeFileInPlace(
            kind = kind,
            targetFile = targetFile,
            priors = priorsLoader(),
            expectedRawSha256 = null
        )
    }

    /**
     * Pure streaming sanitizer (`InputStream` -> `OutputStream`, UTF-8 LF normalized).
     */
    fun sanitizeStream(
        kind: OtaDictKind,
        input: InputStream,
        output: OutputStream,
        priors: PriorContext = PriorContext.empty()
    ): SanitizeReport {
        val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8), 64 * 1024)
        val writer = BufferedWriter(OutputStreamWriter(output, StandardCharsets.UTF_8), 64 * 1024)

        var wroteMarker = false
        var inYamlHeader = false
        var sawHeaderEnd = false
        var inColumnsList = false
        val declaredColumns = ArrayList<String>(4)

        var inputEntries = 0
        var outputEntries = 0
        var droppedNoise = 0
        var dampedSpikes = 0
        var reweighted = 0

        while (true) {
            val rawLine = reader.readLine() ?: break
            val line = rawLine.removePrefix("\uFEFF")
            val trimmed = line.trim()

            if (!wroteMarker) {
                writer.write(SANITIZED_HEADER_MARKER)
                writer.write("\n")
                wroteMarker = true
                if (trimmed == SANITIZED_HEADER_MARKER) {
                    continue
                }
            }

            if (!sawHeaderEnd) {
                if (!inYamlHeader && trimmed == "---") {
                    inYamlHeader = true
                    writer.write(line)
                    writer.write("\n")
                    continue
                }
                if (inYamlHeader) {
                    if (trimmed == "...") {
                        inYamlHeader = false
                        sawHeaderEnd = true
                        inColumnsList = false
                    } else if (trimmed == "columns:") {
                        inColumnsList = true
                    } else if (inColumnsList) {
                        if (trimmed.startsWith("-")) {
                            declaredColumns.add(trimmed.removePrefix("-").trim())
                        } else if (!trimmed.startsWith("#") && trimmed.isNotEmpty()) {
                            inColumnsList = false
                        }
                    }
                    writer.write(line)
                    writer.write("\n")
                    continue
                }
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    writer.write(line)
                    writer.write("\n")
                    continue
                }
                // Body started without explicit `--- ...` YAML header
                sawHeaderEnd = true
            }

            if (trimmed.isEmpty() || trimmed.startsWith("#") || !line.contains('\t')) {
                writer.write(line)
                writer.write("\n")
                continue
            }

            val parsed = parseBodyEntry(line, kind, declaredColumns)
            if (parsed == null) {
                droppedNoise++
                continue
            }
            inputEntries++

            val word = parsed.word
            val code = parsed.code
            val rawWeight = parsed.weight

            if (shouldDropNoiseEntry(word = word, code = code, kind = kind)) {
                droppedNoise++
                continue
            }

            val (newWeight, wasDamped) = calibrateEntryWeight(
                kind = kind,
                word = word,
                code = code,
                rawWeight = rawWeight,
                priors = priors
            )
            if (wasDamped) dampedSpikes++
            if (newWeight != rawWeight) reweighted++

            writer.write(word)
            if (code != null) {
                writer.write("\t")
                writer.write(code)
            }
            writer.write("\t")
            writer.write(newWeight.toString())
            writer.write("\n")
            outputEntries++
        }

        writer.flush()
        return SanitizeReport(
            kind = kind,
            inputEntries = inputEntries,
            outputEntries = outputEntries,
            droppedNoiseCount = droppedNoise,
            dampedSpikeCount = dampedSpikes,
            reweightedCount = reweighted
        )
    }

    private data class ParsedEntry(
        val word: String,
        val code: String?,
        val weight: Int
    )

    private fun parseBodyEntry(
        line: String,
        kind: OtaDictKind,
        declaredColumns: List<String>
    ): ParsedEntry? {
        val tab1 = line.indexOf('\t')
        if (tab1 <= 0) return null
        val word = line.substring(0, tab1).trim()
        if (word.isEmpty()) return null

        val isTwoColTextWeight = (declaredColumns == listOf("text", "weight"))
        val tab2 = line.indexOf('\t', tab1 + 1)

        if (tab2 < 0) {
            val col2 = line.substring(tab1 + 1).trim()
            if (col2.isEmpty()) return null
            val asInt = col2.toIntOrNull()
            return if (isTwoColTextWeight || (kind == OtaDictKind.TENCENT && asInt != null)) {
                ParsedEntry(word = word, code = null, weight = (asInt ?: 100).coerceAtLeast(0))
            } else if (asInt != null && kind != OtaDictKind.BASE && kind != OtaDictKind.EXT) {
                ParsedEntry(word = word, code = null, weight = asInt.coerceAtLeast(0))
            } else {
                // `word\tcode` without explicit weight
                ParsedEntry(word = word, code = col2, weight = 100)
            }
        }

        val code = line.substring(tab1 + 1, tab2).trim()
        if (code.isEmpty()) return null
        val rest = line.substring(tab2 + 1)
        val tab3 = rest.indexOf('\t')
        val wtToken = (if (tab3 >= 0) rest.substring(0, tab3) else rest).trim()
        val wt = wtToken.toIntOrNull() ?: 0
        return ParsedEntry(word = word, code = code, weight = wt.coerceAtLeast(0))
    }

    internal fun shouldDropNoiseEntry(
        word: String,
        code: String?,
        kind: OtaDictKind
    ): Boolean {
        if (word in DROP_NOISE_WORDS) return true

        val cps = toCodePoints(word)
        if (cps.isEmpty()) return true

        // 1. Strip single-syllable or syllable-truncated multi-character CJK garbage compounds
        if (code != null) {
            var cjkCount = 0
            for (cp in cps) {
                if (isCjkHan(cp)) cjkCount++
            }
            if (cjkCount >= 2) {
                val sylCount = countSpaceSeparatedTokens(code)
                if (sylCount < cjkCount) {
                    return true
                }
            }
        }

        // 2. Strip repeated single-character spam (4+ identical chars in BASE, 3+ in EXT/TENCENT)
        val minRepeatDrop = if (kind == OtaDictKind.BASE) 4 else 3
        if (cps.size >= minRepeatDrop) {
            val first = cps[0]
            var allSame = true
            for (i in 1 until cps.size) {
                if (cps[i] != first) {
                    allSame = false
                    break
                }
            }
            if (allSame) return true
        }

        // 3. Filter low-quality 4+ char agglutinated particle/clause fragments in EXT & TENCENT
        if ((kind == OtaDictKind.EXT || kind == OtaDictKind.TENCENT) && cps.size >= 4) {
            val lastCp = cps[cps.size - 1]
            if (lastCp in TRAILING_CLAUSE_PARTICLES) {
                return true
            }
            if (cps.size >= 5) {
                for (i in 1 until cps.size - 1) {
                    if (cps[i] in INTERNAL_GLUE_PARTICLES) {
                        return true
                    }
                }
            } else if (cps.size == 4) {
                val prefix2 = String(cps, 0, 2)
                if (prefix2 in FOUR_CHAR_GLUE_PREFIXES) {
                    return true
                }
            }
        }

        return false
    }

    private fun calibrateEntryWeight(
        kind: OtaDictKind,
        word: String,
        code: String?,
        rawWeight: Int,
        priors: PriorContext
    ): Pair<Int, Boolean> {
        return when (kind) {
            OtaDictKind.BASE -> calibrateBaseWeight(word, code, rawWeight, priors)
            OtaDictKind.EXT, OtaDictKind.TENCENT -> {
                if (rawWeight <= 100 || rawWeight == 0) {
                    val est = priors.estimatePlaceholderReplacementWeight(word, kind)
                    est to false
                } else {
                    // Preserve any non-placeholder custom weight while capping extreme spikes
                    val capped = if (rawWeight > 500_000) {
                        (180_000 + 70_000 * log10(rawWeight / 200_000.0)).roundToInt()
                    } else {
                        rawWeight
                    }
                    capped to (capped < rawWeight)
                }
            }
        }
    }

    private fun calibrateBaseWeight(
        word: String,
        code: String?,
        rawWeight: Int,
        priors: PriorContext
    ): Pair<Int, Boolean> {
        // 1. Exact oral+written blended weight from bundled 56k+ corpus-reweighted base dictionary
        val bundledOral = priors.lookupOralBaseWeight(word, code)
        if (bundledOral != null) {
            val damped = (rawWeight > 500_000 && bundledOral < (rawWeight * 0.85).toInt())
            return max(1, bundledOral) to damped
        }

        // 2. Remaining full-lexicon entries: unsquash [500k, 512.5k], damp outlier spikes, blend char/prefix prior
        var dampedFlag = false
        var written = when {
            word in OUTLIER_SPIKE_WORDS && rawWeight > 300_000 -> {
                dampedFlag = true
                (165_000 + 65_000 * log10(max(1.0, rawWeight / 200_000.0))).roundToInt()
            }
            rawWeight in 500_000..512_500 -> {
                500_000 + (rawWeight - 500_000) * 200
            }
            rawWeight > 1_600_000 -> {
                dampedFlag = true
                (230_000 + 95_000 * log10(rawWeight / 1_000_000.0)).roundToInt()
            }
            rawWeight > 512_500 -> {
                // Secondary un-squashed upstream spike band (512.5k..1.6M) not present in top oral lexicon
                dampedFlag = true
                (175_000 + 60_000 * log10(rawWeight / 200_000.0)).roundToInt()
            }
            else -> rawWeight
        }

        if (priors.hasCharPriors() || priors.hasOralLexicon()) {
            val estPrior = priors.estimateWordBaseScalePrior(word)
            if (written > 220_000 && written > estPrior * 16) {
                written = max(estPrior * 6, (160_000 + 55_000 * log10(written / 100_000.0)).roundToInt())
                dampedFlag = true
            }
            val cappedPrior = min(estPrior.toDouble(), max(50.0, written * 1.8))
            val blended = (0.80 * written + 0.20 * cappedPrior).roundToInt()
            return max(1, blended) to dampedFlag
        }

        return max(1, written) to dampedFlag
    }

    private fun countSpaceSeparatedTokens(s: String): Int {
        var count = 0
        var inTok = false
        for (i in s.indices) {
            if (s[i].isWhitespace()) {
                inTok = false
            } else if (!inTok) {
                inTok = true
                count++
            }
        }
        return count
    }

    private fun toCodePoints(text: String): IntArray {
        val count = text.codePointCount(0, text.length)
        val out = IntArray(count)
        var offset = 0
        var idx = 0
        while (offset < text.length) {
            val cp = text.codePointAt(offset)
            out[idx++] = cp
            offset += Character.charCount(cp)
        }
        return out
    }

    private fun buildCodePointSet(chars: String): Set<Int> {
        val arr = toCodePoints(chars)
        val set = HashSet<Int>(arr.size * 2)
        for (cp in arr) set.add(cp)
        return set
    }

    private fun isCjkHan(cp: Int): Boolean {
        return (cp in 0x4E00..0x9FFF) ||
            (cp in 0x3400..0x4DBF) ||
            (cp in 0x20000..0x2CEAF)
    }

    private fun replaceFileAtomically(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        try {
            Files.move(
                src.toPath(),
                dst.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            try {
                Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                src.copyTo(dst, overwrite = true)
                src.delete()
            }
        }
    }
}
