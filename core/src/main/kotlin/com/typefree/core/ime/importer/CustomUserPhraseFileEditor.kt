package com.typefree.core.ime.importer

import java.io.File
import java.nio.charset.StandardCharsets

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
}
