package com.typefree.core.ime.enhancer

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class ShadowRuleMutationKind {
    PIN,
    BLOCK
}

data class ShadowRuleMutationEvent(
    val fileName: String,
    val kind: ShadowRuleMutationKind,
    val code: String,
    val word: String,
    val added: Boolean
)

/**
 * Manages per-schema candidate pinning (`pinnedByCode`) and global word blocking (`blockedWords`)
 * persisted atomically to `<schemaId>.shadow.yaml` in UTF-8 without modifying `.dict.yaml`.
 */
class ShadowDictManager @JvmOverloads constructor(
    private val schemaDir: File,
    private val schemaId: String,
    private val onRuleMutated: ((ShadowRuleMutationEvent) -> Unit)? = null
) {
    data class ShadowRuleState(
        val pinnedByCode: Map<String, List<String>> = emptyMap(),
        val blockedWords: Set<String> = emptySet()
    )

    private val shadowFile: File
        get() = File(schemaDir, "$schemaId.shadow.yaml")

    private var cachedExists: Boolean? = null
    private var cachedLastModified: Long = -1L
    private var cachedLength: Long = -1L
    private var cachedState: ShadowRuleState = ShadowRuleState()

    @Synchronized
    fun hasExternalModification(): Boolean {
        val file = shadowFile
        val exists = file.exists() && file.isFile
        val mtime = if (exists) file.lastModified() else -1L
        val len = if (exists) file.length() else -1L
        return cachedExists == null ||
            cachedExists != exists ||
            cachedLastModified != mtime ||
            cachedLength != len
    }

    @Synchronized
    fun loadRules(): ShadowRuleState {
        val file = shadowFile
        val exists = file.exists() && file.isFile
        if (!exists) {
            cachedExists = false
            cachedLastModified = -1L
            cachedLength = -1L
            cachedState = ShadowRuleState()
            return cachedState
        }
        val mtime = file.lastModified()
        val len = file.length()
        if (cachedExists == true && cachedLastModified == mtime && cachedLength == len) {
            return cachedState
        }
        val lines = runCatching { file.readLines(StandardCharsets.UTF_8) }.getOrNull() ?: return ShadowRuleState()
        val parsed = parseYaml(lines)
        cachedExists = true
        cachedLastModified = mtime
        cachedLength = len
        cachedState = parsed
        return parsed
    }

    @Synchronized
    fun pinWord(code: String, word: String) {
        val cleanCode = code.trim()
        val cleanWord = word.trim()
        if (cleanCode.isEmpty() || cleanWord.isEmpty()) return

        val cur = loadRules()
        val nextPinned = LinkedHashMap<String, List<String>>(cur.pinnedByCode.size + 1)
        for ((k, v) in cur.pinnedByCode) {
            nextPinned[k] = v.toList()
        }
        val existing = nextPinned[cleanCode].orEmpty()
        val updatedList = ArrayList<String>(existing.size + 1)
        updatedList.add(cleanWord)
        for (item in existing) {
            if (item != cleanWord) updatedList.add(item)
        }
        nextPinned[cleanCode] = updatedList

        val wasBlocked = cleanWord in cur.blockedWords
        val nextBlocked = cur.blockedWords - cleanWord
        persistRules(ShadowRuleState(pinnedByCode = nextPinned, blockedWords = nextBlocked))
        val fileName = shadowFile.name
        onRuleMutated?.invoke(
            ShadowRuleMutationEvent(
                fileName = fileName,
                kind = ShadowRuleMutationKind.PIN,
                code = cleanCode,
                word = cleanWord,
                added = true
            )
        )
        if (wasBlocked) {
            onRuleMutated?.invoke(
                ShadowRuleMutationEvent(
                    fileName = fileName,
                    kind = ShadowRuleMutationKind.BLOCK,
                    code = "",
                    word = cleanWord,
                    added = false
                )
            )
        }
    }

    @Synchronized
    fun unpinWord(code: String, word: String) {
        val cleanCode = code.trim()
        val cleanWord = word.trim()
        if (cleanCode.isEmpty() || cleanWord.isEmpty()) return

        val cur = loadRules()
        val existing = cur.pinnedByCode[cleanCode] ?: return
        val filtered = existing.filter { it != cleanWord }
        if (filtered.size == existing.size) return

        val nextPinned = LinkedHashMap<String, List<String>>(cur.pinnedByCode.size)
        for ((k, v) in cur.pinnedByCode) {
            if (k == cleanCode) {
                if (filtered.isNotEmpty()) nextPinned[k] = filtered
            } else {
                nextPinned[k] = v
            }
        }
        persistRules(cur.copy(pinnedByCode = nextPinned))
        onRuleMutated?.invoke(
            ShadowRuleMutationEvent(
                fileName = shadowFile.name,
                kind = ShadowRuleMutationKind.PIN,
                code = cleanCode,
                word = cleanWord,
                added = false
            )
        )
    }

    @Synchronized
    fun blockWord(word: String) {
        val cleanWord = word.trim()
        if (cleanWord.isEmpty()) return

        val cur = loadRules()
        if (cleanWord in cur.blockedWords) return
        val nextBlocked = LinkedHashSet<String>(cur.blockedWords.size + 1)
        nextBlocked.addAll(cur.blockedWords)
        nextBlocked.add(cleanWord)

        val removedPinCodes = ArrayList<String>()
        val nextPinned = LinkedHashMap<String, List<String>>(cur.pinnedByCode.size)
        for ((k, v) in cur.pinnedByCode) {
            val kept = v.filter { it != cleanWord }
            if (kept.size != v.size) {
                removedPinCodes.add(k)
            }
            if (kept.isNotEmpty()) nextPinned[k] = kept
        }
        persistRules(ShadowRuleState(pinnedByCode = nextPinned, blockedWords = nextBlocked))
        val fileName = shadowFile.name
        onRuleMutated?.invoke(
            ShadowRuleMutationEvent(
                fileName = fileName,
                kind = ShadowRuleMutationKind.BLOCK,
                code = "",
                word = cleanWord,
                added = true
            )
        )
        for (removedCode in removedPinCodes) {
            onRuleMutated?.invoke(
                ShadowRuleMutationEvent(
                    fileName = fileName,
                    kind = ShadowRuleMutationKind.PIN,
                    code = removedCode,
                    word = cleanWord,
                    added = false
                )
            )
        }
    }

    @Synchronized
    fun unblockWord(word: String) {
        val cleanWord = word.trim()
        if (cleanWord.isEmpty()) return

        val cur = loadRules()
        if (cleanWord !in cur.blockedWords) return
        persistRules(cur.copy(blockedWords = cur.blockedWords - cleanWord))
        onRuleMutated?.invoke(
            ShadowRuleMutationEvent(
                fileName = shadowFile.name,
                kind = ShadowRuleMutationKind.BLOCK,
                code = "",
                word = cleanWord,
                added = false
            )
        )
    }

    @Synchronized
    fun clearAll() {
        val prev = if (onRuleMutated != null) loadRules() else null
        persistRules(ShadowRuleState())
        val listener = onRuleMutated
        if (listener != null && prev != null) {
            val fileName = shadowFile.name
            for ((code, words) in prev.pinnedByCode) {
                for (w in words) {
                    listener.invoke(
                        ShadowRuleMutationEvent(
                            fileName = fileName,
                            kind = ShadowRuleMutationKind.PIN,
                            code = code,
                            word = w,
                            added = false
                        )
                    )
                }
            }
            for (w in prev.blockedWords) {
                listener.invoke(
                    ShadowRuleMutationEvent(
                        fileName = fileName,
                        kind = ShadowRuleMutationKind.BLOCK,
                        code = "",
                        word = w,
                        added = false
                    )
                )
            }
        }
    }

    /**
     * Applies multiple `(word, code)` pins and blocked words in a single atomic YAML write.
     */
    @Synchronized
    fun applyBatchMutations(
        pinsWordToCode: List<Pair<String, String>> = emptyList(),
        blocks: Collection<String> = emptyList()
    ): Pair<Int, Int> {
        if (pinsWordToCode.isEmpty() && blocks.isEmpty()) return 0 to 0
        val cur = loadRules()
        val nextBlocked = LinkedHashSet<String>(cur.blockedWords.size + blocks.size)
        nextBlocked.addAll(cur.blockedWords)

        val nextPinned = LinkedHashMap<String, MutableList<String>>(cur.pinnedByCode.size + pinsWordToCode.size)
        for ((k, v) in cur.pinnedByCode) {
            nextPinned[k] = v.toMutableList()
        }

        val events = if (onRuleMutated != null) ArrayList<ShadowRuleMutationEvent>() else null
        val fileName = shadowFile.name
        var pinnedAdded = 0
        for ((rawWord, rawCode) in pinsWordToCode) {
            val cleanWord = rawWord.trim()
            val cleanCode = rawCode.trim()
            if (cleanWord.isEmpty() || cleanCode.isEmpty()) continue
            if (nextBlocked.remove(cleanWord)) {
                events?.add(
                    ShadowRuleMutationEvent(
                        fileName = fileName,
                        kind = ShadowRuleMutationKind.BLOCK,
                        code = "",
                        word = cleanWord,
                        added = false
                    )
                )
            }
            val list = nextPinned.getOrPut(cleanCode) { ArrayList() }
            if (cleanWord !in list) {
                list.add(0, cleanWord)
                pinnedAdded++
                events?.add(
                    ShadowRuleMutationEvent(
                        fileName = fileName,
                        kind = ShadowRuleMutationKind.PIN,
                        code = cleanCode,
                        word = cleanWord,
                        added = true
                    )
                )
            }
        }

        var blockedAdded = 0
        for (rawBlock in blocks) {
            val cleanWord = rawBlock.trim()
            if (cleanWord.isEmpty()) continue
            if (nextBlocked.add(cleanWord)) {
                blockedAdded++
                events?.add(
                    ShadowRuleMutationEvent(
                        fileName = fileName,
                        kind = ShadowRuleMutationKind.BLOCK,
                        code = "",
                        word = cleanWord,
                        added = true
                    )
                )
            }
            for ((codeKey, list) in nextPinned) {
                if (list.remove(cleanWord)) {
                    events?.add(
                        ShadowRuleMutationEvent(
                            fileName = fileName,
                            kind = ShadowRuleMutationKind.PIN,
                            code = codeKey,
                            word = cleanWord,
                            added = false
                        )
                    )
                }
            }
        }

        if (pinnedAdded > 0 || blockedAdded > 0) {
            val finalizedPinned = LinkedHashMap<String, List<String>>(nextPinned.size)
            for ((k, list) in nextPinned) {
                if (list.isNotEmpty()) finalizedPinned[k] = list.toList()
            }
            persistRules(ShadowRuleState(pinnedByCode = finalizedPinned, blockedWords = nextBlocked))
            val listener = onRuleMutated
            if (listener != null && events != null) {
                for (ev in events) {
                    listener.invoke(ev)
                }
            }
        }
        return pinnedAdded to blockedAdded
    }

    private fun persistRules(state: ShadowRuleState) {
        val yaml = serializeYaml(state)
        writeAtomically(yaml)
        val file = shadowFile
        val exists = file.exists() && file.isFile
        cachedExists = exists
        cachedLastModified = if (exists) file.lastModified() else -1L
        cachedLength = if (exists) file.length() else -1L
        cachedState = state
    }

    private fun writeAtomically(content: String) {
        schemaDir.mkdirs()
        val target = shadowFile
        val tmp = File(schemaDir, "$schemaId.shadow.yaml.tmp.${System.nanoTime()}")
        tmp.writeText(content, StandardCharsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    target.writeText(content, StandardCharsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    companion object {

        @JvmStatic
        fun serializeYaml(state: ShadowRuleState): String = buildString {
            appendLine("# TypeFree Shadow Dictionary Rules (UTF-8)")
            if (state.pinnedByCode.isEmpty()) {
                appendLine("pinned: {}")
            } else {
                appendLine("pinned:")
                for ((code, words) in state.pinnedByCode) {
                    if (words.isEmpty()) continue
                    appendLine("  \"${escapeYaml(code)}\":")
                    for (w in words) {
                        appendLine("    - \"${escapeYaml(w)}\"")
                    }
                }
            }
            if (state.blockedWords.isEmpty()) {
                appendLine("blocked: []")
            } else {
                appendLine("blocked:")
                for (w in state.blockedWords) {
                    appendLine("  - \"${escapeYaml(w)}\"")
                }
            }
        }

        @JvmStatic
        fun parseYaml(lines: List<String>): ShadowRuleState {
            val pinned = LinkedHashMap<String, MutableList<String>>()
            val blocked = LinkedHashSet<String>()

            var section = ""
            var currentCode: String? = null

            for (raw in lines) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val indent = raw.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)

                if (indent == 0) {
                    currentCode = null
                    when {
                        trimmed == "pinned:" -> section = "pinned"
                        trimmed == "pinned: {}" -> section = ""
                        trimmed == "blocked:" -> section = "blocked"
                        trimmed == "blocked: []" -> section = ""
                        else -> section = ""
                    }
                    continue
                }

                when (section) {
                    "pinned" -> {
                        if (trimmed.startsWith("- ")) {
                            val word = unquoteYaml(trimmed.removePrefix("- ").trim())
                            val code = currentCode
                            if (!code.isNullOrEmpty() && word.isNotEmpty()) {
                                val list = pinned.getOrPut(code) { ArrayList() }
                                if (word !in list) list.add(word)
                            }
                        } else if (trimmed.endsWith(":")) {
                            val rawKey = trimmed.removeSuffix(":").trim()
                            val code = unquoteYaml(rawKey)
                            currentCode = code.ifEmpty { null }
                        }
                    }
                    "blocked" -> {
                        if (trimmed.startsWith("- ")) {
                            val word = unquoteYaml(trimmed.removePrefix("- ").trim())
                            if (word.isNotEmpty()) blocked.add(word)
                        }
                    }
                }
            }

            val immutablePinned = LinkedHashMap<String, List<String>>(pinned.size)
            for ((k, v) in pinned) {
                if (v.isNotEmpty()) immutablePinned[k] = v.toList()
            }
            return ShadowRuleState(pinnedByCode = immutablePinned, blockedWords = blocked)
        }

        private fun escapeYaml(value: String): String {
            val sb = StringBuilder(value.length + 4)
            for (ch in value) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun unquoteYaml(raw: String): String {
            val t = raw.trim()
            if (t.length >= 2 && t.startsWith('"') && t.endsWith('"')) {
                val inner = t.substring(1, t.length - 1)
                val sb = StringBuilder(inner.length)
                var i = 0
                while (i < inner.length) {
                    val ch = inner[i]
                    if (ch == '\\' && i + 1 < inner.length) {
                        when (val nxt = inner[i + 1]) {
                            '\\' -> sb.append('\\')
                            '"' -> sb.append('"')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            else -> sb.append(nxt)
                        }
                        i += 2
                    } else {
                        sb.append(ch)
                        i++
                    }
                }
                return sb.toString()
            }
            if (t.length >= 2 && t.startsWith('\'') && t.endsWith('\'')) {
                return t.substring(1, t.length - 1).replace("''", "'")
            }
            return t
        }
    }
}
