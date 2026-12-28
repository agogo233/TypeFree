package com.typefree.core.ime.enhancer

import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Arrays
import java.util.Collections
import java.util.Locale

/**
 * Single Rime `encoder.rules` entry (`length_equal` or `length_in_range` + `formula`,
 * e.g. `AaAbBaBb`, `AaBaCaCb`, `AaBaCaZa`, `AaAzBaBz`).
 */
data class RimeEncoderRule(
    val exactLength: Int? = null,
    val minLength: Int = 0,
    val maxLength: Int = 0,
    val formula: String
) {
    fun matchesLength(charCount: Int): Boolean {
        if (exactLength != null) return charCount == exactLength
        return charCount in minLength..maxLength
    }

    companion object {
        val DEFAULT_FOUR_CODE_RULES: List<RimeEncoderRule> = listOf(
            RimeEncoderRule(exactLength = 2, formula = "AaAbBaBb"),
            RimeEncoderRule(exactLength = 3, formula = "AaBaCaCb"),
            RimeEncoderRule(minLength = 4, maxLength = 32, formula = "AaBaCaZa")
        )

        /**
         * Evaluates a Rime 2-letter token formula (`[A-Z][a-z]` pairs):
         * - `A..Y` selects character index `0..24`, `Z` selects `charCodes.last()`
         *   (and in Rime convention, uppercase `U..Z` can also index from tail when `charIdx >= size`,
         *   with `Z` always meaning the final character).
         * - `a..y` selects letter index `0..24` of that character's stem/code, `z` selects the last letter.
         */
        fun evaluateFormula(formula: String, charCodes: List<String>): String? {
            val clean = formula.trim()
            if (clean.isEmpty() || clean.length % 2 != 0 || charCodes.isEmpty()) return null
            val out = StringBuilder(clean.length / 2)
            var i = 0
            while (i < clean.length) {
                val charSel = clean[i]
                val codeSel = clean[i + 1]
                if (charSel !in 'A'..'Z' || codeSel !in 'a'..'z') return null

                val charIdx = when {
                    charSel == 'Z' -> charCodes.lastIndex
                    (charSel - 'A') < charCodes.size -> charSel - 'A'
                    // Rime tail-relative convention: Y = second-to-last, X = third-to-last, etc.
                    else -> charCodes.size - 1 - ('Z' - charSel)
                }
                if (charIdx !in charCodes.indices) return null
                val unitCode = charCodes[charIdx]
                if (unitCode.isEmpty()) return null

                val letterIdx = when {
                    codeSel == 'z' -> unitCode.lastIndex
                    (codeSel - 'a') < unitCode.length -> codeSel - 'a'
                    else -> return null
                }
                if (letterIdx !in unitCode.indices) return null
                out.append(unitCode[letterIdx])
                i += 2
            }
            return out.toString()
        }
    }
}

data class RimeDictRow(
    val text: String,
    val code: String,
    val weight: String? = null,
    val stem: String? = null
)

data class ParsedRimeDictTable(
    val reverseLookupMap: Map<String, List<String>>,
    val stemByChar: Map<String, String>,
    val encoderRules: List<RimeEncoderRule>,
    val excludeCodePrefixes: List<String>,
    val importTables: List<String>,
    val existingCodeCounts: Map<String, Int>
)

/**
 * Header-aware parser for Rime `.dict.yaml` and two-column `.tsv` reverse-lookup tables.
 *
 * Respects `columns:` declarations in arbitrary order (e.g. `[text, code, weight, stem]` in Wubi 86
 * AND `[text, weight, code, stem]` in Tiger Code `tigress.dict.yaml`), extracts per-character
 * `stem` construction codes, `encoder.rules` formulas, `import_tables`, and code collision counts.
 */
object RimeDictTableParser {

    @JvmStatic
    fun forEachRow(
        lines: Sequence<String>,
        onHeaderParsed: ((encoderRules: List<RimeEncoderRule>, excludePrefixes: List<String>, importTables: List<String>) -> Unit)? = null,
        onRow: (RimeDictRow) -> Unit
    ) {
        var inYamlHeader = false
        var isRimeDictYaml = false
        var activeSection = ""
        var inEncoderBlock = false
        var inEncoderRules = false
        var inExcludePatterns = false

        val columns = ArrayList<String>(4)
        val importTables = ArrayList<String>(4)
        val encoderRules = ArrayList<RimeEncoderRule>(4)
        val excludePrefixes = ArrayList<String>(2)

        var pendingExactLen: Int? = null
        var pendingRangeMin: Int? = null
        var pendingRangeMax: Int? = null
        var pendingFormula: String? = null

        fun flushPendingRule() {
            val f = pendingFormula?.trim()?.trim('"', '\'').orEmpty()
            if (f.isNotEmpty()) {
                when {
                    pendingExactLen != null -> encoderRules.add(
                        RimeEncoderRule(exactLength = pendingExactLen, formula = f)
                    )
                    pendingRangeMin != null && pendingRangeMax != null -> encoderRules.add(
                        RimeEncoderRule(minLength = pendingRangeMin!!, maxLength = pendingRangeMax!!, formula = f)
                    )
                }
            }
            pendingExactLen = null
            pendingRangeMin = null
            pendingRangeMax = null
            pendingFormula = null
        }

        var headerNotified = false
        var textColIdx = -1
        var codeColIdx = -1
        var weightColIdx = -1
        var stemColIdx = -1

        fun finalizeHeaderIndices() {
            if (headerNotified) return
            headerNotified = true
            flushPendingRule()
            if (columns.isNotEmpty()) {
                textColIdx = columns.indexOf("text")
                codeColIdx = columns.indexOf("code")
                weightColIdx = columns.indexOf("weight")
                stemColIdx = columns.indexOf("stem")
            }
            onHeaderParsed?.invoke(encoderRules.toList(), excludePrefixes.toList(), importTables.toList())
        }

        for (raw in lines) {
            val trimmed = raw.trim()
            if (!isRimeDictYaml && trimmed == "---") {
                inYamlHeader = true
                isRimeDictYaml = true
                continue
            }
            if (inYamlHeader) {
                if (trimmed == "...") {
                    inYamlHeader = false
                    finalizeHeaderIndices()
                    continue
                }
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val indent = raw.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }

                if (indent == 0 && trimmed.endsWith(":")) {
                    flushPendingRule()
                    val key = trimmed.removeSuffix(":").trim()
                    activeSection = key
                    inEncoderBlock = (key == "encoder")
                    inEncoderRules = false
                    inExcludePatterns = false
                    continue
                }
                if (indent == 0 && ':' in trimmed && !trimmed.startsWith("-")) {
                    flushPendingRule()
                    val key = trimmed.substringBefore(':').trim()
                    val inlineVal = trimmed.substringAfter(':').trim()
                    activeSection = key
                    inEncoderBlock = (key == "encoder")
                    inEncoderRules = false
                    inExcludePatterns = false
                    if (key == "columns" && inlineVal.startsWith("[") && inlineVal.endsWith("]")) {
                        inlineVal.removeSurrounding("[", "]")
                            .split(',')
                            .map { it.trim().trim('"', '\'').lowercase(Locale.ROOT) }
                            .filter { it.isNotEmpty() }
                            .forEach { columns.add(it) }
                    }
                    continue
                }

                if (activeSection == "columns" && trimmed.startsWith("-")) {
                    val col = trimmed.removePrefix("-").trim().trim('"', '\'').lowercase(Locale.ROOT)
                    if (col.isNotEmpty()) columns.add(col)
                    continue
                }
                if (activeSection == "import_tables" && trimmed.startsWith("-")) {
                    val tbl = trimmed.removePrefix("-").trim().trim('"', '\'')
                    if (tbl.isNotEmpty()) importTables.add(tbl)
                    continue
                }
                if (inEncoderBlock) {
                    if (trimmed == "rules:") {
                        flushPendingRule()
                        inEncoderRules = true
                        inExcludePatterns = false
                        continue
                    }
                    if (trimmed == "exclude_patterns:") {
                        flushPendingRule()
                        inExcludePatterns = true
                        inEncoderRules = false
                        continue
                    }
                    if (inExcludePatterns && trimmed.startsWith("-")) {
                        val pat = trimmed.removePrefix("-").trim().trim('"', '\'')
                        // Common simple prefix pattern like `^z.*$`
                        if (pat.startsWith("^") && pat.endsWith(".*$") && pat.length >= 5) {
                            val prefix = pat.removePrefix("^").removeSuffix(".*$")
                            if (prefix.isNotEmpty() && prefix.all { it in 'a'..'z' }) {
                                excludePrefixes.add(prefix)
                            }
                        }
                        continue
                    }
                    if (inEncoderRules) {
                        val itemBody = if (trimmed.startsWith("-")) {
                            flushPendingRule()
                            trimmed.removePrefix("-").trim()
                        } else {
                            trimmed
                        }
                        if (itemBody.startsWith("length_equal:")) {
                            pendingExactLen = itemBody.substringAfter("length_equal:").trim().toIntOrNull()
                        } else if (itemBody.startsWith("length_in_range:")) {
                            val rangeText = itemBody.substringAfter("length_in_range:").trim()
                                .removeSurrounding("[", "]")
                            val parts = rangeText.split(',')
                            if (parts.size == 2) {
                                pendingRangeMin = parts[0].trim().toIntOrNull()
                                pendingRangeMax = parts[1].trim().toIntOrNull()
                            }
                        } else if (itemBody.startsWith("formula:")) {
                            pendingFormula = itemBody.substringAfter("formula:").trim().trim('"', '\'')
                        }
                    }
                }
                continue
            }

            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (!headerNotified) finalizeHeaderIndices()
            if ('\t' !in raw) continue

            val parts = raw.split('\t')
            if (parts.size < 2) continue

            val row: RimeDictRow = if (textColIdx >= 0 && codeColIdx >= 0) {
                val t = parts.getOrNull(textColIdx)?.trim().orEmpty()
                val c = parts.getOrNull(codeColIdx)?.trim().orEmpty()
                val w = if (weightColIdx >= 0) parts.getOrNull(weightColIdx)?.trim() else null
                val s = if (stemColIdx >= 0) parts.getOrNull(stemColIdx)?.trim()?.takeIf { it.isNotEmpty() } else null
                RimeDictRow(text = t, code = c, weight = w, stem = s)
            } else {
                val c0 = parts[0].trim()
                val c1 = parts[1].trim()
                val c2 = parts.getOrNull(2)?.trim().orEmpty()
                val c3 = parts.getOrNull(3)?.trim().orEmpty()
                when {
                    // Unlabeled `[text, weight, code, stem?]` row (col 1 is pure digits, col 2 is code)
                    c1.isNotEmpty() && c1.all { it in '0'..'9' } && c2.isNotEmpty() && !c2.all { it in '0'..'9' } -> {
                        RimeDictRow(
                            text = c0,
                            code = c2,
                            weight = c1,
                            stem = c3.takeIf { it.isNotEmpty() && !it.all { ch -> ch in '0'..'9' } }
                        )
                    }
                    // Legacy TSV (`code \t char`) when not a Rime YAML dict and col 0 is pure ASCII code
                    !isRimeDictYaml && c0.isNotEmpty() && c0.all { it in 'a'..'z' || it == '\'' } &&
                        !c1.all { it in 'a'..'z' || it in '0'..'9' } -> {
                        RimeDictRow(text = c1, code = c0)
                    }
                    // Standard `[text, code, weight?, stem?]`
                    else -> {
                        val stemGuess = when {
                            c3.isNotEmpty() && c3.all { it in 'a'..'z' } -> c3
                            c2.isNotEmpty() && c2.all { it in 'a'..'z' } -> c2
                            else -> null
                        }
                        RimeDictRow(
                            text = c0,
                            code = c1,
                            weight = c2.takeIf { it.isNotEmpty() && it.all { ch -> ch in '0'..'9' } },
                            stem = stemGuess
                        )
                    }
                }
            }

            if (row.text.isNotEmpty() && row.code.isNotEmpty()) {
                onRow(row)
            }
        }
        if (!headerNotified) finalizeHeaderIndices()
    }

    private val SHORT_1_CODES: Array<String> = Array(26) { idx -> ('a' + idx).toString() }
    private val SHORT_2_CODES: Array<String> = Array(26 * 26) { idx ->
        val c0 = ('a' + (idx / 26))
        val c1 = ('a' + (idx % 26))
        "$c0$c1"
    }

    private fun internShortAsciiCode(code: String): String {
        return when (code.length) {
            1 -> {
                val c0 = code[0]
                if (c0 in 'a'..'z') SHORT_1_CODES[c0 - 'a'] else code
            }
            2 -> {
                val c0 = code[0]
                val c1 = code[1]
                if (c0 in 'a'..'z' && c1 in 'a'..'z') {
                    SHORT_2_CODES[(c0 - 'a') * 26 + (c1 - 'a')]
                } else {
                    code
                }
            }
            else -> code
        }
    }

    private fun compactCodeList(codes: List<String>): List<String> {
        return when (codes.size) {
            0 -> emptyList()
            1 -> Collections.singletonList(codes[0])
            else -> Collections.unmodifiableList(Arrays.asList(*codes.toTypedArray()))
        }
    }

    private data class MetadataCacheKey(
        val dirPath: String,
        val primaryDictName: String,
        val singleCharReverseOnly: Boolean,
        val includeCodeCounts: Boolean
    )

    private data class FileStatSnapshot(
        val path: String,
        val exists: Boolean,
        val lastModified: Long,
        val length: Long
    ) {
        fun matchesLiveFile(): Boolean {
            val f = File(path)
            val liveExists = f.isFile
            if (liveExists != exists) return false
            if (!liveExists) return true
            return f.lastModified() == lastModified && f.length() == length
        }

        companion object {
            fun capture(file: File): FileStatSnapshot {
                val exists = file.isFile
                return FileStatSnapshot(
                    path = file.absolutePath,
                    exists = exists,
                    lastModified = if (exists) file.lastModified() else -1L,
                    length = if (exists) file.length() else -1L
                )
            }
        }
    }

    private data class CachedDictMetadata(
        val fileStats: List<FileStatSnapshot>,
        val table: ParsedRimeDictTable
    ) {
        fun isFresh(): Boolean = fileStats.all { it.matchesLiveFile() }
    }

    private const val MAX_METADATA_CACHE_ENTRIES = 3
    private val metadataCacheLock = Any()
    private val metadataCache = object : LinkedHashMap<MetadataCacheKey, CachedDictMetadata>(4, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<MetadataCacheKey, CachedDictMetadata>?
        ): Boolean = size > MAX_METADATA_CACHE_ENTRIES
    }

    @JvmStatic
    fun clearMetadataCache() {
        synchronized(metadataCacheLock) {
            metadataCache.clear()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun parseTable(
        lines: Sequence<String>,
        singleCharReverseOnly: Boolean = false,
        includeCodeCounts: Boolean = true
    ): ParsedRimeDictTable {
        val reverseMap: MutableMap<String, MutableList<String>> = if (singleCharReverseOnly) {
            HashMap(9600)
        } else {
            LinkedHashMap(9600)
        }
        val stemMap: MutableMap<String, String> = if (singleCharReverseOnly) {
            HashMap(1024)
        } else {
            LinkedHashMap(4096)
        }
        val codeCounts: MutableMap<String, Int>? = if (includeCodeCounts) HashMap(16384) else null
        var parsedRules: List<RimeEncoderRule> = emptyList()
        var parsedExcludes: List<String> = emptyList()
        var parsedImports: List<String> = emptyList()

        forEachRow(
            lines = lines,
            onHeaderParsed = { rules, excludes, imports ->
                parsedRules = rules
                parsedExcludes = excludes
                parsedImports = imports
            }
        ) { row ->
            val rawCleanCode = row.code.trimEnd('\'')
            if (rawCleanCode.isEmpty() || rawCleanCode.startsWith("ok")) return@forEachRow
            val cleanCode = internShortAsciiCode(rawCleanCode)
            if (codeCounts != null && cleanCode.all { it in 'a'..'z' }) {
                codeCounts[cleanCode] = (codeCounts[cleanCode] ?: 0) + 1
            }
            if (singleCharReverseOnly && !Utf8Safety.isSingleCharacter(row.text)) {
                return@forEachRow
            }
            val list = reverseMap.getOrPut(row.text) { ArrayList(2) }
            if (cleanCode !in list) {
                list.add(cleanCode)
            }
            val cleanStem = row.stem?.trim()?.lowercase(Locale.ROOT)
            if (!cleanStem.isNullOrEmpty() && cleanStem.all { it in 'a'..'z' } && !stemMap.containsKey(row.text)) {
                stemMap[row.text] = internShortAsciiCode(cleanStem)
            }
        }

        val compactReverse: MutableMap<String, List<String>> = if (singleCharReverseOnly) {
            HashMap(reverseMap.size * 4 / 3 + 4)
        } else {
            LinkedHashMap(reverseMap.size)
        }
        for ((word, codes) in reverseMap) {
            if (codes.isNotEmpty()) {
                compactReverse[word] = compactCodeList(codes)
            }
        }

        return ParsedRimeDictTable(
            reverseLookupMap = if (compactReverse.isEmpty()) emptyMap() else Collections.unmodifiableMap(compactReverse),
            stemByChar = if (stemMap.isEmpty()) emptyMap() else Collections.unmodifiableMap(stemMap),
            encoderRules = parsedRules.ifEmpty { RimeEncoderRule.DEFAULT_FOUR_CODE_RULES },
            excludeCodePrefixes = parsedExcludes,
            importTables = parsedImports,
            existingCodeCounts = if (codeCounts.isNullOrEmpty()) emptyMap() else Collections.unmodifiableMap(codeCounts)
        )
    }

    /**
     * Loads merged codetable metadata (`reverseLookupMap`, `stemByChar`, `encoderRules`,
     * `existingCodeCounts`) from `<primaryDictName>.dict.yaml` plus any `import_tables` in [dir].
     *
     * - Streams rows directly into the target containers in a single pass without allocating
     *   intermediate per-file [ParsedRimeDictTable] maps (halving peak transient heap usage).
     * - When [singleCharReverseOnly] is `true`, skips multi-character phrase entries in
     *   `reverseLookupMap` and `stemByChar` (eliminating 130K+ phrase nodes on schemas like Tiger `tigress`).
     * - When [includeCodeCounts] is `false`, skips building the 170K-entry `existingCodeCounts` map
     *   (callers with a live native `librime` session probe candidate collisions via `mmap` on demand).
     * - Caches the immutable result keyed by file `(lastModified, length)` signatures across all
     *   participating `import_tables` so `RimeDataManager` and `CodetableEnhancedInputEngine` share
     *   a single in-memory instance with 0ms repeat cost.
     */
    @JvmStatic
    @JvmOverloads
    fun loadSchemaDictMetadataFromDir(
        dir: File,
        primaryDictName: String,
        singleCharReverseOnly: Boolean = false,
        includeCodeCounts: Boolean = true
    ): ParsedRimeDictTable? {
        val cleanPrimary = primaryDictName.trim().removeSuffix(".dict.yaml")
        if (cleanPrimary.isEmpty() || !dir.isDirectory) return null
        val mainFile = File(dir, "$cleanPrimary.dict.yaml")
        if (!mainFile.isFile) return null

        val cacheKey = MetadataCacheKey(
            dirPath = dir.absolutePath,
            primaryDictName = cleanPrimary,
            singleCharReverseOnly = singleCharReverseOnly,
            includeCodeCounts = includeCodeCounts
        )
        synchronized(metadataCacheLock) {
            val cached = metadataCache[cacheKey]
            if (cached != null && cached.isFresh()) {
                return cached.table
            }
        }

        val mergedReverse: MutableMap<String, MutableList<String>> = if (singleCharReverseOnly) {
            HashMap(16384)
        } else {
            LinkedHashMap(9600)
        }
        val mergedStems: MutableMap<String, String> = if (singleCharReverseOnly) {
            HashMap(1024)
        } else {
            LinkedHashMap(4096)
        }
        val mergedCounts: MutableMap<String, Int>? = if (includeCodeCounts) HashMap(32768) else null
        var chosenRules: List<RimeEncoderRule> = emptyList()
        var chosenExcludes: List<String> = emptyList()

        val visited = LinkedHashSet<String>()
        val queue = ArrayDeque<String>()
        val recordedStats = ArrayList<FileStatSnapshot>(4)
        var sawAnyValidRow = false
        queue.add(cleanPrimary)

        while (queue.isNotEmpty() && visited.size < 12) {
            val tableName = queue.removeFirst()
            if (!visited.add(tableName)) continue
            val file = File(dir, "$tableName.dict.yaml")
            recordedStats.add(FileStatSnapshot.capture(file))
            if (!file.isFile) continue

            var fileImports: List<String> = emptyList()
            val streamedOk = runCatching {
                file.bufferedReader(StandardCharsets.UTF_8).useLines { seq ->
                    forEachRow(
                        lines = seq,
                        onHeaderParsed = { rules, excludes, imports ->
                            if (chosenRules.isEmpty() && rules.isNotEmpty()) {
                                chosenRules = rules
                            }
                            if (chosenExcludes.isEmpty() && excludes.isNotEmpty()) {
                                chosenExcludes = excludes
                            }
                            fileImports = imports
                        }
                    ) { row ->
                        val rawCleanCode = row.code.trimEnd('\'')
                        if (rawCleanCode.isEmpty() || rawCleanCode.startsWith("ok")) return@forEachRow
                        sawAnyValidRow = true
                        val cleanCode = internShortAsciiCode(rawCleanCode)
                        if (mergedCounts != null && cleanCode.all { it in 'a'..'z' }) {
                            mergedCounts[cleanCode] = (mergedCounts[cleanCode] ?: 0) + 1
                        }
                        if (singleCharReverseOnly && !Utf8Safety.isSingleCharacter(row.text)) {
                            return@forEachRow
                        }
                        val dst = mergedReverse.getOrPut(row.text) { ArrayList(2) }
                        if (cleanCode !in dst) {
                            dst.add(cleanCode)
                        }
                        val cleanStem = row.stem?.trim()?.lowercase(Locale.ROOT)
                        if (!cleanStem.isNullOrEmpty() && cleanStem.all { it in 'a'..'z' } && !mergedStems.containsKey(row.text)) {
                            mergedStems[row.text] = internShortAsciiCode(cleanStem)
                        }
                    }
                }
                true
            }.getOrDefault(false)
            if (!streamedOk) continue

            for (imp in fileImports) {
                val cleanImp = imp.trim().removeSuffix(".dict.yaml")
                if (cleanImp.isNotEmpty() && cleanImp !in visited) {
                    queue.addLast(cleanImp)
                }
            }
        }

        if (!sawAnyValidRow && mergedReverse.isEmpty() && mergedCounts.isNullOrEmpty()) return null

        val compactReverse: MutableMap<String, List<String>> = if (singleCharReverseOnly) {
            HashMap(mergedReverse.size * 4 / 3 + 4)
        } else {
            LinkedHashMap(mergedReverse.size)
        }
        for ((word, codes) in mergedReverse) {
            if (codes.isNotEmpty()) {
                compactReverse[word] = compactCodeList(codes)
            }
        }
        mergedReverse.clear()

        val built = ParsedRimeDictTable(
            reverseLookupMap = if (compactReverse.isEmpty()) emptyMap() else Collections.unmodifiableMap(compactReverse),
            stemByChar = if (mergedStems.isEmpty()) emptyMap() else Collections.unmodifiableMap(mergedStems),
            encoderRules = chosenRules.ifEmpty { RimeEncoderRule.DEFAULT_FOUR_CODE_RULES },
            excludeCodePrefixes = chosenExcludes,
            importTables = visited.toList(),
            existingCodeCounts = if (mergedCounts.isNullOrEmpty()) emptyMap() else Collections.unmodifiableMap(mergedCounts)
        )
        synchronized(metadataCacheLock) {
            metadataCache[cacheKey] = CachedDictMetadata(
                fileStats = recordedStats,
                table = built
            )
        }
        return built
    }
}
