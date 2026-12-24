package com.typefree.core.ime.importer

import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Edits Rime `custom_phrase` user files (`<schemaId>_top.txt` for top-pinned entries and
 * `<schemaId>_user.txt` for user-created phrases) in UTF-8 while preserving `# ...` header lines.
 */
class CustomUserPhraseFileEditor @JvmOverloads constructor(
    private val schemaDir: File,
    private val schemaId: String,
    private val onPhraseMutated: ((fileName: String, code: String, word: String, added: Boolean) -> Unit)? = null
) {
    data class UserPhraseEntry(
        val word: String,
        val code: String,
        val isTopPinned: Boolean
    )

    data class BatchImportResult(
        val addedTopCount: Int,
        val addedUserCount: Int,
        val skippedDuplicateCount: Int,
        val invalidLineCount: Int
    ) {
        val totalAdded: Int get() = addedTopCount + addedUserCount
    }

    init {
        require(schemaId.isNotBlank() && !schemaId.contains('/') && !schemaId.contains('\\') && !schemaId.contains("..")) {
            "无效的方案标识: $schemaId"
        }
    }

    private fun targetFile(isTopPinned: Boolean): File {
        val suffix = if (isTopPinned) "top" else "user"
        return File(schemaDir, "${schemaId}_${suffix}.txt")
    }

    private fun defaultHeaderLines(isTopPinned: Boolean): List<String> {
        val dbName = "${schemaId}_${if (isTopPinned) "top" else "user"}"
        return listOf(
            "# Rime table",
            "# coding: utf-8",
            "#@/db_name\t$dbName",
            "#@/db_type\tstabledb"
        )
    }

    private data class ParsedFile(
        val headerLines: List<String>,
        val bodyLines: MutableList<String>,
        val entries: MutableList<UserPhraseEntry>
    )

    private fun readParsedFile(isTopPinned: Boolean): ParsedFile {
        val file = targetFile(isTopPinned)
        if (!file.isFile) {
            return ParsedFile(
                headerLines = defaultHeaderLines(isTopPinned),
                bodyLines = mutableListOf(),
                entries = mutableListOf()
            )
        }
        val rawLines = file.readLines(StandardCharsets.UTF_8)
        val headerLines = ArrayList<String>()
        val bodyLines = ArrayList<String>()
        val entries = ArrayList<UserPhraseEntry>()
        var inHeader = true
        for (line in rawLines) {
            val clean = line.removePrefix("\uFEFF")
            if (inHeader && (clean.startsWith("#") || clean.isBlank())) {
                if (clean.startsWith("#")) {
                    headerLines.add(clean)
                }
                continue
            }
            inHeader = false
            if (clean.isBlank()) continue
            val tabIdx = clean.indexOf('\t')
            if (tabIdx > 0 && tabIdx < clean.length - 1) {
                val word = clean.substring(0, tabIdx).trim()
                val code = clean.substring(tabIdx + 1).substringBefore('\t').trim()
                if (word.isNotEmpty() && code.isNotEmpty()) {
                    bodyLines.add(clean)
                    entries.add(UserPhraseEntry(word = word, code = code, isTopPinned = isTopPinned))
                }
            }
        }
        val effectiveHeaders = if (headerLines.isNotEmpty()) headerLines else defaultHeaderLines(isTopPinned)
        return ParsedFile(effectiveHeaders, bodyLines, entries)
    }

    private fun writeParsedFile(isTopPinned: Boolean, parsed: ParsedFile) {
        schemaDir.mkdirs()
        val file = targetFile(isTopPinned)
        val content = buildString {
            parsed.headerLines.forEach { appendLine(it) }
            parsed.bodyLines.forEach { appendLine(it) }
        }
        file.writeText(content, StandardCharsets.UTF_8)
    }

    fun listPhrases(isTopPinned: Boolean): List<UserPhraseEntry> {
        return readParsedFile(isTopPinned).entries
    }

    fun addPhrase(word: String, code: String, isTopPinned: Boolean) {
        require(!word.contains('\r') && !word.contains('\n') && !word.contains('\t')) {
            "词条不能包含换行符或制表符"
        }
        require(!code.contains('\r') && !code.contains('\n') && !code.contains('\t')) {
            "编码不能包含换行符或制表符"
        }
        val cleanWord = word.trim()
        val cleanCode = code.trim()
        require(cleanWord.isNotEmpty() && cleanCode.isNotEmpty()) {
            "词条和编码不能为空"
        }

        val parsed = readParsedFile(isTopPinned)
        val alreadyExists = parsed.entries.any { it.word == cleanWord && it.code == cleanCode }
        if (alreadyExists) return

        parsed.bodyLines.add("$cleanWord\t$cleanCode")
        parsed.entries.add(UserPhraseEntry(word = cleanWord, code = cleanCode, isTopPinned = isTopPinned))
        writeParsedFile(isTopPinned, parsed)
        onPhraseMutated?.invoke(targetFile(isTopPinned).name, cleanCode, cleanWord, true)
    }

    /**
     * Batch-appends `(word, code)` pairs in a single disk read/write pass, deduplicating against
     * existing entries and within [items]. Returns the count of newly inserted phrases.
     */
    fun addPhrasesBatch(items: List<Pair<String, String>>, isTopPinned: Boolean): Int {
        if (items.isEmpty()) return 0
        val parsed = readParsedFile(isTopPinned)
        val seen = HashSet<String>(parsed.entries.size + items.size)
        for (e in parsed.entries) {
            seen.add("${e.word}\t${e.code}")
        }
        var added = 0
        val addedItems = if (onPhraseMutated != null) ArrayList<Pair<String, String>>() else null
        for ((rawWord, rawCode) in items) {
            val cleanWord = rawWord.trim()
            val cleanCode = rawCode.trim()
            if (cleanWord.isEmpty() || cleanCode.isEmpty()) continue
            if (cleanWord.contains('\r') || cleanWord.contains('\n') || cleanWord.contains('\t')) continue
            if (cleanCode.contains('\r') || cleanCode.contains('\n') || cleanCode.contains('\t')) continue
            val key = "$cleanWord\t$cleanCode"
            if (seen.add(key)) {
                parsed.bodyLines.add(key)
                parsed.entries.add(UserPhraseEntry(word = cleanWord, code = cleanCode, isTopPinned = isTopPinned))
                addedItems?.add(cleanCode to cleanWord)
                added++
            }
        }
        if (added > 0) {
            writeParsedFile(isTopPinned, parsed)
            val listener = onPhraseMutated
            if (listener != null && addedItems != null) {
                val fileName = targetFile(isTopPinned).name
                for ((code, word) in addedItems) {
                    listener.invoke(fileName, code, word, true)
                }
            }
        }
        return added
    }

    fun removePhrase(word: String, code: String, isTopPinned: Boolean): Boolean {
        val file = targetFile(isTopPinned)
        if (!file.isFile) return false
        val cleanWord = word.trim()
        val cleanCode = code.trim()
        if (cleanWord.isEmpty() || cleanCode.isEmpty()) return false

        val parsed = readParsedFile(isTopPinned)
        var removed = false
        val keptBody = ArrayList<String>(parsed.bodyLines.size)
        for (i in parsed.entries.indices) {
            val entry = parsed.entries[i]
            if (entry.word == cleanWord && entry.code == cleanCode) {
                removed = true
            } else {
                keptBody.add(parsed.bodyLines[i])
            }
        }
        if (!removed) return false

        parsed.bodyLines.clear()
        parsed.bodyLines.addAll(keptBody)
        writeParsedFile(isTopPinned, parsed)
        onPhraseMutated?.invoke(file.name, cleanCode, cleanWord, false)
        return true
    }

    /**
     * Atomically updates an existing phrase in-place (preserving row order when [oldIsTopPinned] == [newIsTopPinned],
     * or migrating between `_top.txt` and `_user.txt` when toggling pin state).
     */
    fun updatePhrase(
        oldWord: String,
        oldCode: String,
        oldIsTopPinned: Boolean,
        newWord: String,
        newCode: String,
        newIsTopPinned: Boolean
    ): Boolean {
        require(!newWord.contains('\r') && !newWord.contains('\n') && !newWord.contains('\t')) {
            "词条不能包含换行符或制表符"
        }
        require(!newCode.contains('\r') && !newCode.contains('\n') && !newCode.contains('\t')) {
            "编码不能包含换行符或制表符"
        }
        val cleanOldWord = oldWord.trim()
        val cleanOldCode = oldCode.trim()
        val cleanNewWord = newWord.trim()
        val cleanNewCode = normalizeCodeForSchema(newCode)
        require(cleanNewWord.isNotEmpty() && cleanNewCode.isNotEmpty()) {
            "词条和编码不能为空"
        }

        if (cleanOldWord == cleanNewWord && cleanOldCode == cleanNewCode && oldIsTopPinned == newIsTopPinned) {
            return listPhrases(oldIsTopPinned).any { it.word == cleanOldWord && it.code == cleanOldCode }
        }

        if (oldIsTopPinned == newIsTopPinned) {
            val parsed = readParsedFile(oldIsTopPinned)
            var matchedOld = false
            val targetAlreadyPresent = parsed.entries.any {
                it.word == cleanNewWord && it.code == cleanNewCode
            }
            val nextBody = ArrayList<String>(parsed.bodyLines.size)
            for (i in parsed.entries.indices) {
                val entry = parsed.entries[i]
                if (entry.word == cleanOldWord && entry.code == cleanOldCode) {
                    if (!matchedOld) {
                        matchedOld = true
                        if (!targetAlreadyPresent) {
                            nextBody.add("$cleanNewWord\t$cleanNewCode")
                        }
                    }
                } else {
                    nextBody.add(parsed.bodyLines[i])
                }
            }
            if (!matchedOld) return false
            parsed.bodyLines.clear()
            parsed.bodyLines.addAll(nextBody)
            writeParsedFile(oldIsTopPinned, parsed)
            val fileName = targetFile(oldIsTopPinned).name
            onPhraseMutated?.invoke(fileName, cleanOldCode, cleanOldWord, false)
            if (!targetAlreadyPresent) {
                onPhraseMutated?.invoke(fileName, cleanNewCode, cleanNewWord, true)
            }
            return true
        } else {
            val removed = removePhrase(cleanOldWord, cleanOldCode, oldIsTopPinned)
            if (!removed) return false
            addPhrase(cleanNewWord, cleanNewCode, newIsTopPinned)
            return true
        }
    }

    /**
     * Exports phrases in clean TSV (`词条\t编码`) format with `# [置顶词]` / `# [自造词]` section comments
     * so output can be directly pasted into Rime/清风/Excel or round-tripped back via [importPhrasesTsv].
     */
    fun exportPhrasesTsv(
        includeTopPinned: Boolean = true,
        includeUser: Boolean = true
    ): String {
        val topList = if (includeTopPinned) listPhrases(isTopPinned = true) else emptyList()
        val userList = if (includeUser) listPhrases(isTopPinned = false) else emptyList()
        if (topList.isEmpty() && userList.isEmpty()) return ""
        return buildString {
            if (topList.isNotEmpty()) {
                if (includeTopPinned && includeUser) {
                    appendLine("# [置顶词]")
                }
                for (entry in topList) {
                    append(entry.word).append('\t').appendLine(entry.code)
                }
            }
            if (userList.isNotEmpty()) {
                if (topList.isNotEmpty()) appendLine()
                if (includeTopPinned && includeUser) {
                    appendLine("# [自造词]")
                }
                for (entry in userList) {
                    append(entry.word).append('\t').appendLine(entry.code)
                }
            }
        }.trimEnd()
    }

    /**
     * Batch-imports multi-line TSV / Rime `.dict.yaml` / space-separated / auto-derived phrase lines
     * in a single disk pass per target file.
     *
     * Supported line formats:
     * - `词条\t编码` or `词条\t编码\t权重` (standard Rime TSV / `.dict.yaml`)
     * - `纯字母编码\t汉字词条` (清风 / 多多码表导出格式)
     * - `汉字词条 字母编码` (space-separated)
     * - `词条` (single phrase column — derives code automatically when [codeDeriver] is supplied)
     * - `# [置顶词]` / `# [自造词]` section markers (switches target bucket mid-paste)
     */
    fun importPhrasesTsv(
        rawText: String,
        defaultIsTopPinned: Boolean = false,
        codeDeriver: ((String) -> String?)? = null
    ): BatchImportResult {
        if (rawText.isBlank()) {
            return BatchImportResult(0, 0, 0, 0)
        }
        val existingTop = readParsedFile(isTopPinned = true).entries
            .mapTo(HashSet()) { "${it.word}\t${it.code}" }
        val existingUser = readParsedFile(isTopPinned = false).entries
            .mapTo(HashSet()) { "${it.word}\t${it.code}" }

        val toAddTop = ArrayList<Pair<String, String>>()
        val toAddUser = ArrayList<Pair<String, String>>()
        var skippedDuplicate = 0
        var invalidLines = 0
        var currentPinned = defaultIsTopPinned
        var inYamlHeader = false
        var sawDataLine = false

        for (rawLine in rawText.lineSequence()) {
            val clean = rawLine.removePrefix("\uFEFF").trim()
            if (clean.isEmpty()) continue

            if (!sawDataLine && clean == "---") {
                inYamlHeader = true
                continue
            }
            if (inYamlHeader) {
                if (clean == "...") {
                    inYamlHeader = false
                }
                continue
            }

            if (clean.startsWith("#")) {
                val marker = clean.removePrefix("#").trim().lowercase(Locale.ROOT)
                when {
                    marker.contains("[置顶") || marker.contains("[top") || marker.contains("[pinned") -> {
                        currentPinned = true
                    }
                    marker.contains("[自造") || marker.contains("[普通") || marker.contains("[用户") || marker.contains("[user") -> {
                        currentPinned = false
                    }
                }
                continue
            }

            // Skip stray Rime YAML metadata lines pasted without `---`
            if (!sawDataLine && !clean.contains('\t') && isLikelyRimeYamlMetaLine(clean)) {
                continue
            }

            val parsedPair = parseSingleImportLine(clean, codeDeriver)
            if (parsedPair == null) {
                invalidLines++
                continue
            }
            sawDataLine = true
            val (word, rawCode) = parsedPair
            val code = normalizeCodeForSchema(rawCode)
            if (word.isEmpty() || code.isEmpty() ||
                word.contains('\t') || word.contains('\r') || word.contains('\n') ||
                code.contains('\t') || code.contains('\r') || code.contains('\n')
            ) {
                invalidLines++
                continue
            }

            val targetPinned = if (schemaId == "en_personal") false else currentPinned
            val key = "$word\t$code"
            val seenBucket = if (targetPinned) existingTop else existingUser
            if (!seenBucket.add(key)) {
                skippedDuplicate++
            } else {
                if (targetPinned) {
                    toAddTop.add(word to code)
                } else {
                    toAddUser.add(word to code)
                }
            }
        }

        val addedTop = if (toAddTop.isNotEmpty()) addPhrasesBatch(toAddTop, isTopPinned = true) else 0
        val addedUser = if (toAddUser.isNotEmpty()) addPhrasesBatch(toAddUser, isTopPinned = false) else 0
        return BatchImportResult(
            addedTopCount = addedTop,
            addedUserCount = addedUser,
            skippedDuplicateCount = skippedDuplicate,
            invalidLineCount = invalidLines
        )
    }

    private fun normalizeCodeForSchema(rawCode: String): String {
        val trimmed = rawCode.trim().lowercase(Locale.ROOT)
        return if (schemaId == "rime_ice" || schemaId.startsWith("double_pinyin")) {
            trimmed.replace(" ", "")
        } else {
            trimmed
        }
    }

    private fun parseSingleImportLine(
        line: String,
        codeDeriver: ((String) -> String?)?
    ): Pair<String, String>? {
        if (line.contains('\t')) {
            val parts = line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                val col0 = parts[0]
                val col1 = parts[1]
                // Detect 清风/多多 `纯字母编码\t汉字词条` format
                return if (schemaId != "en_personal" && isPureAsciiCodeToken(col0) && containsHanCharacter(col1)) {
                    col1 to col0
                } else {
                    col0 to col1
                }
            }
            if (parts.size == 1) {
                val derived = codeDeriver?.invoke(parts[0])?.trim().orEmpty()
                return if (derived.isNotEmpty()) parts[0] to derived else null
            }
            return null
        }

        // Space-separated fallback: e.g. `双拼输入 uupb`, `uupb 双拼输入`, or `灵言测试 ling yan ce shi`
        val firstSpace = line.indexOfFirst { it == ' ' || it == '\u3000' }
        if (firstSpace > 0) {
            val head = line.substring(0, firstSpace).trim()
            val tail = line.substring(firstSpace + 1).trim()
            if (head.isNotEmpty() && tail.isNotEmpty()) {
                if (schemaId != "en_personal" && isPureAsciiCodeToken(head) && containsHanCharacter(tail) && !tail.contains(' ')) {
                    return tail to head
                }
                if (isPureAsciiCodeWithSpaces(tail) && (!isPureAsciiCodeWithSpaces(head) || schemaId == "en_personal")) {
                    return head to tail
                }
            }
        }

        val derived = codeDeriver?.invoke(line)?.trim().orEmpty()
        return if (derived.isNotEmpty()) line to derived else null
    }

    private fun isPureAsciiCodeToken(s: String): Boolean {
        return s.isNotEmpty() && s.all { it in 'a'..'z' || it in 'A'..'Z' || it == ';' || it == '\'' }
    }

    private fun isPureAsciiCodeWithSpaces(s: String): Boolean {
        return s.isNotEmpty() &&
            s.any { it in 'a'..'z' || it in 'A'..'Z' } &&
            s.all { it in 'a'..'z' || it in 'A'..'Z' || it == ' ' || it == ';' || it == '\'' }
    }

    private fun containsHanCharacter(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN) {
                return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    private fun isLikelyRimeYamlMetaLine(s: String): Boolean {
        val prefixes = listOf("name:", "version:", "sort:", "use_preset_vocabulary:", "import_tables:", "columns:", "- ")
        return prefixes.any { s.startsWith(it, ignoreCase = true) }
    }
}
