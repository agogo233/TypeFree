package com.typefree.core.ime.enhancer

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.EnhancedCandidate
import com.typefree.core.ime.importer.CustomUserPhraseFileEditor
import com.typefree.core.ime.overlay.OverlaySymbolEntry
import com.typefree.core.ime.overlay.SymbolTrie
import com.typefree.core.spi.SystemClockProvider
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.ZoneId
import java.util.Locale

data class ContextTriggerTarget(
    val commitText: String,
    val displayLabel: String
)

sealed interface CompiledPrefixMatcher {
    fun matchSuffix(recentContext: String): String?

    data class Literal(val suffix: String) : CompiledPrefixMatcher {
        override fun matchSuffix(recentContext: String): String? =
            if (suffix.isNotEmpty() && recentContext.endsWith(suffix)) suffix else null
    }

    data class RegexSuffix(val rawSpec: String, val suffixRegex: Regex) : CompiledPrefixMatcher {
        override fun matchSuffix(recentContext: String): String? {
            if (recentContext.isEmpty()) return null
            val hit = suffixRegex.find(recentContext)?.value ?: return null
            return hit.takeIf { it.isNotEmpty() }
        }
    }
}

data class ContextTriggerRule(
    val orderIndex: Int,
    val prefixSpecs: List<String>,
    val matchers: List<CompiledPrefixMatcher>,
    val targets: List<ContextTriggerTarget>,
    val triggerCode: String,
    val rank: Int,
    val replacePrefix: Boolean,
    val rawLine: String
)

data class ContextTriggerCandidateMatch(
    val candidate: EnhancedCandidate,
    val rank: Int,
    val replacePrefix: Boolean,
    val matchedPrefix: String,
    val orderIndex: Int
)

/**
 * Structured import result produced when parsing a PangIME (`小胖输入法`) mixed user-encoding file:
 * - [contextRules]: 5+-segment `#` or `&` context-trigger / dual-lookup (`双检` & `暗词库`) rules,
 * - [plainUserPhrases]: regular `word\tcode` (or single-space `word code`) user phrases,
 * - [pinnedTopPhrases]: `word\tcode#固` top-pinned phrases,
 * - [blockedWords]: `word\tcode#删` shadow-blocked words,
 * - [directCommands]: standalone `$cmd(...)` / `$ddcmd(...)` direct commands,
 * - [overlaySymbolOverrides]: `$cmd(newkey(ocul),...)\t;x` semicolon quick-symbol dual-lookup bindings,
 * - [rejectedLines]: malformed or unsafe lines rejected with reasons.
 */
data class ParsedPangDictBundle(
    val contextRules: List<ContextTriggerRule> = emptyList(),
    val plainUserPhrases: List<Pair<String, String>> = emptyList(),
    val pinnedTopPhrases: List<Pair<String, String>> = emptyList(),
    val blockedWords: List<String> = emptyList(),
    val directCommands: List<UserDirectCommand> = emptyList(),
    val overlaySymbolOverrides: List<OverlaySymbolEntry> = emptyList(),
    val rejectedLines: List<Pair<String, String>> = emptyList()
) {
    val totalImportedItems: Int
        get() = contextRules.size +
            plainUserPhrases.size +
            pinnedTopPhrases.size +
            blockedWords.size +
            directCommands.size +
            overlaySymbolOverrides.size
}

data class PangWorkspaceApplyReport(
    val ok: Boolean,
    val contextRulesImported: Int = 0,
    val totalActiveContextRules: Int = 0,
    val userPhrasesAdded: Int = 0,
    val pinnedPhrasesAdded: Int = 0,
    val blockedWordsAdded: Int = 0,
    val directCommandsImported: Int = 0,
    val overlaySymbolsUpdated: Int = 0,
    val rejectedCount: Int = 0,
    val updatedSymbolTrie: SymbolTrie? = null,
    val summaryMessage: String = ""
)

data class ContextTriggerRulePage(
    val totalCount: Int,
    val matchedCount: Int,
    val rules: List<ContextTriggerRule>
)

data class ContextTriggerTextSaveResult(
    val ok: Boolean,
    val activeRuleCount: Int,
    val rejectedLineNumber: Int? = null,
    val errorMessage: String? = null
)

/**
 * Manages PangIME-compatible context-trigger (`暗词库`) and dual-lookup (`双检`) rules persisted
 * per schema at `<schemaDir>/<schemaId>.context_triggers.txt` in UTF-8.
 *
 * Lookup complexity is `O(1)` hash bucket lookup by `triggerCode`: typing codes that have no
 * registered context-trigger rule incurs zero regex/prefix evaluation overhead.
 */
class ContextTriggerDictManager(
    private val schemaDir: File? = null,
    schemaId: String = "flypy"
) {
    private val schemaId: String = normalizeTriggerSchemaId(schemaId)

    @Volatile
    private var allRules: List<ContextTriggerRule> = emptyList()

    @Volatile
    private var rulesByTriggerCode: Map<String, List<ContextTriggerRule>> = emptyMap()

    @Volatile
    private var triggerCodePrefixes: Set<String> = emptySet()

    private var lastLoadedModifiedMs: Long = -1L
    private var lastLoadedLength: Long = -1L

    val rulesFile: File?
        get() = schemaDir?.let { File(it, "$schemaId.context_triggers.txt") }

    init {
        if (schemaDir != null) {
            loadFromDisk()
        }
    }

    val ruleCount: Int
        get() = allRules.size

    fun listRules(): List<ContextTriggerRule> = allRules

    fun hasRulesForCode(triggerCode: String): Boolean {
        val norm = triggerCode.trim().lowercase(Locale.ROOT)
        return rulesByTriggerCode[norm]?.isNotEmpty() == true
    }

    fun hasRulesWithCodePrefix(prefix: String): Boolean {
        val norm = prefix.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty()) return false
        return norm in triggerCodePrefixes
    }

    fun hasEmptyCodeRules(): Boolean =
        rulesByTriggerCode[""]?.isNotEmpty() == true

    @Synchronized
    fun loadFromDisk(force: Boolean = false): List<ContextTriggerRule> {
        val f = rulesFile ?: return allRules
        if (!f.exists() || !f.isFile) {
            updateIndex(emptyList())
            lastLoadedModifiedMs = -1L
            lastLoadedLength = -1L
            return emptyList()
        }
        val mtime = f.lastModified()
        val len = f.length()
        if (!force && mtime == lastLoadedModifiedMs && len == lastLoadedLength && allRules.isNotEmpty()) {
            return allRules
        }
        val parsed = runCatching {
            val decoded = decodeTextAutoCharset(f.readBytes())
            parseMixedDictLines(decoded.lineSequence(), boundSchemaId = schemaId).contextRules
        }.getOrDefault(emptyList())
        updateIndex(parsed)
        lastLoadedModifiedMs = mtime
        lastLoadedLength = len
        return allRules
    }

    @Synchronized
    fun searchRules(
        query: String = "",
        offset: Int = 0,
        limit: Int = 100
    ): ContextTriggerRulePage {
        loadFromDisk()
        val q = query.trim().lowercase(Locale.ROOT)
        val matched = if (q.isEmpty()) {
            allRules
        } else {
            allRules.filter { rule ->
                rule.rawLine.lowercase(Locale.ROOT).contains(q) ||
                    rule.triggerCode.lowercase(Locale.ROOT).contains(q) ||
                    rule.prefixSpecs.any { it.lowercase(Locale.ROOT).contains(q) } ||
                    rule.targets.any {
                        it.displayLabel.lowercase(Locale.ROOT).contains(q) ||
                            it.commitText.lowercase(Locale.ROOT).contains(q)
                    }
            }
        }
        val safeOffset = offset.coerceAtLeast(0).coerceAtMost(matched.size)
        val safeEnd = (safeOffset + limit.coerceAtLeast(1)).coerceAtMost(matched.size)
        return ContextTriggerRulePage(
            totalCount = allRules.size,
            matchedCount = matched.size,
            rules = matched.subList(safeOffset, safeEnd)
        )
    }

    @Synchronized
    fun removeRule(
        orderIndex: Int,
        expectedRawLine: String? = null
    ): Boolean {
        loadFromDisk()
        val current = allRules.toMutableList()
        if (current.isEmpty()) return false
        val cleanExpected = expectedRawLine?.trim().orEmpty()
        val targetIdx = when {
            orderIndex in current.indices &&
                (cleanExpected.isEmpty() || current[orderIndex].rawLine.trim() == cleanExpected) -> orderIndex
            cleanExpected.isNotEmpty() -> current.indexOfFirst { it.rawLine.trim() == cleanExpected }
            else -> -1
        }
        if (targetIdx < 0) return false
        current.removeAt(targetIdx)
        replaceRules(current, persist = true)
        return true
    }

    @Synchronized
    fun updateRule(
        orderIndex: Int,
        expectedRawLine: String? = null,
        newRawLine: String
    ): ContextTriggerRule {
        val cleanNew = newRawLine.trim()
        require(cleanNew.isNotEmpty() && !cleanNew.contains('\n') && !cleanNew.contains('\r')) {
            "请输入单行双检/暗词库规则（如：前缀#后缀#编码#1#1）"
        }
        val parsedBundle = parseMixedDictLines(sequenceOf(cleanNew), boundSchemaId = schemaId)
        val parsedRule = parsedBundle.contextRules.singleOrNull()
            ?: throw IllegalArgumentException(
                parsedBundle.rejectedLines.firstOrNull()?.second
                    ?: "非有效的五段式暗词库或双检规则（需使用 # 或 & 分隔五段）"
            )

        loadFromDisk()
        val current = allRules.toMutableList()
        val cleanExpected = expectedRawLine?.trim().orEmpty()
        val targetIdx = when {
            orderIndex in current.indices &&
                (cleanExpected.isEmpty() || current[orderIndex].rawLine.trim() == cleanExpected) -> orderIndex
            cleanExpected.isNotEmpty() -> current.indexOfFirst { it.rawLine.trim() == cleanExpected }
            else -> -1
        }
        require(targetIdx >= 0) { "未找到待修改的原双检规则" }
        current[targetIdx] = parsedRule.copy(orderIndex = targetIdx)
        replaceRules(current, persist = true)
        return allRules[targetIdx]
    }

    @Synchronized
    fun exportSourceText(): String {
        loadFromDisk()
        val f = rulesFile
        if (f != null && f.isFile) {
            val raw = runCatching { decodeTextAutoCharset(f.readBytes()) }.getOrNull()
            if (!raw.isNullOrBlank()) {
                return raw.replace("\r\n", "\n").trimEnd()
            }
        }
        if (allRules.isEmpty()) return ""
        return buildString {
            appendLine("# TypeFree 暗词库与双检规则 (兼容小胖语法, UTF-8)")
            for (r in allRules) {
                appendLine(r.rawLine)
            }
        }.trimEnd()
    }

    @Synchronized
    fun ensureEditableFileOnDisk(): File {
        val dir = requireNotNull(schemaDir) { "未配置词库目录" }
        dir.mkdirs()
        val target = File(dir, "$schemaId.context_triggers.txt")
        if (!target.isFile) {
            val template = buildString {
                appendLine("# TypeFree 暗词库与双检规则（方案：$schemaId，保存为 UTF-8 后自动热生效）")
                appendLine("# 语法示例 1（前词上屏无码自动展开）：阿莫西林#[阿莫西林胶囊|阿莫西林片]##1#1")
                appendLine("# 语法示例 2（敲 ocul 触发双检配液/模板）：检测#监测血压#ocul#1#1")
                appendLine()
            }
            target.writeText(template, StandardCharsets.UTF_8)
            lastLoadedModifiedMs = target.lastModified()
            lastLoadedLength = target.length()
        } else {
            // Normalize to UTF-8 if externally created in GBK
            runCatching {
                val decoded = decodeTextAutoCharset(target.readBytes())
                val utf8Bytes = decoded.toByteArray(StandardCharsets.UTF_8)
                if (!target.readBytes().contentEquals(utf8Bytes)) {
                    target.writeBytes(utf8Bytes)
                }
            }
        }
        return target
    }

    @Synchronized
    fun saveSourceTextStrict(rawText: String): ContextTriggerTextSaveResult {
        val normalized = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val nonCommentLines = normalized.lineSequence()
            .mapIndexed { idx, line -> (idx + 1) to line.trim() }
            .filter { (_, t) -> t.isNotEmpty() && !t.startsWith("#") && !t.startsWith("//") && !t.startsWith(";") }
            .toList()

        if (nonCommentLines.isEmpty()) {
            clearAll(persist = true)
            return ContextTriggerTextSaveResult(ok = true, activeRuleCount = 0)
        }

        // Validate line-by-line so exact 1-based line number in the editor is reported on syntax error
        val validatedRules = ArrayList<ContextTriggerRule>(nonCommentLines.size)
        for ((lineNo, cleanLine) in nonCommentLines) {
            val single = parseMixedDictLines(sequenceOf(cleanLine), boundSchemaId = schemaId)
            val rule = single.contextRules.singleOrNull()
            if (rule == null) {
                val reason = single.rejectedLines.firstOrNull()?.second
                    ?: "该行不是有效的五段式暗词库或双检规则（普通词条请在个人词库中添加）"
                return ContextTriggerTextSaveResult(
                    ok = false,
                    activeRuleCount = allRules.size,
                    rejectedLineNumber = lineNo,
                    errorMessage = "第 $lineNo 行语法有误：$reason"
                )
            }
            validatedRules.add(rule.copy(orderIndex = validatedRules.size))
        }

        val dir = schemaDir
        val target = rulesFile
        updateIndex(validatedRules)
        if (dir != null && target != null) {
            dir.mkdirs()
            val contentToWrite = if (normalized.endsWith("\n")) normalized else "$normalized\n"
            atomicWriteRawText(dir, target, contentToWrite)
            lastLoadedModifiedMs = target.lastModified()
            lastLoadedLength = target.length()
        }
        return ContextTriggerTextSaveResult(
            ok = true,
            activeRuleCount = allRules.size
        )
    }

    /**
     * Checks whether `<schemaId>.context_triggers.txt` was modified externally (e.g. via VS Code / Notepad
     * on Desktop or MT Manager via `DocumentsProvider` on Android). Auto-normalizes GBK to UTF-8 and
     * preserves the existing in-memory index if the external save introduced a syntax error.
     *
     * @return `(reloadedChanged, warningOrErrorMessage)`
     */
    @Synchronized
    fun reloadIfModifiedExternally(force: Boolean = false): Pair<Boolean, String?> {
        val dir = schemaDir ?: return false to null
        val f = rulesFile ?: return false to null
        if (!f.exists() || !f.isFile) {
            if (force || allRules.isNotEmpty() || lastLoadedModifiedMs != -1L) {
                updateIndex(emptyList())
                lastLoadedModifiedMs = -1L
                lastLoadedLength = -1L
                return true to null
            }
            return false to null
        }
        val mtime = f.lastModified()
        val len = f.length()
        if (!force && mtime == lastLoadedModifiedMs && len == lastLoadedLength) {
            return false to null
        }

        val rawBytes = runCatching { f.readBytes() }.getOrNull() ?: return false to null
        val decoded = decodeTextAutoCharset(rawBytes)
        val normalized = decoded.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')

        val nonCommentLines = normalized.lineSequence()
            .mapIndexed { idx, line -> (idx + 1) to line.trim() }
            .filter { (_, t) -> t.isNotEmpty() && !t.startsWith("#") && !t.startsWith("//") && !t.startsWith(";") }
            .toList()

        if (nonCommentLines.isEmpty()) {
            updateIndex(emptyList())
            lastLoadedModifiedMs = mtime
            lastLoadedLength = len
            return true to null
        }

        val parsedRules = ArrayList<ContextTriggerRule>(nonCommentLines.size)
        var firstError: Pair<Int, String>? = null
        for ((lineNo, cleanLine) in nonCommentLines) {
            val single = parseMixedDictLines(sequenceOf(cleanLine), boundSchemaId = schemaId)
            val rule = single.contextRules.singleOrNull()
            if (rule == null) {
                if (firstError == null) {
                    val reason = single.rejectedLines.firstOrNull()?.second ?: "非有效五段式暗词库/双检规则"
                    firstError = lineNo to reason
                }
            } else {
                parsedRules.add(rule.copy(orderIndex = parsedRules.size))
            }
        }

        if (firstError != null && parsedRules.isEmpty()) {
            // Keep existing active rules untouched so broken intermediate save never breaks typing!
            lastLoadedModifiedMs = mtime
            lastLoadedLength = len
            return false to "外部保存未生效（第 ${firstError.first} 行格式有误：${firstError.second}）"
        }

        // Rewrite as clean UTF-8 if external editor wrote GBK or UTF-8 BOM
        val cleanUtf8 = (if (normalized.endsWith("\n")) normalized else "$normalized\n").toByteArray(StandardCharsets.UTF_8)
        if (!rawBytes.contentEquals(cleanUtf8)) {
            atomicWriteRawText(dir, f, String(cleanUtf8, StandardCharsets.UTF_8))
        }
        updateIndex(parsedRules)
        lastLoadedModifiedMs = f.lastModified()
        lastLoadedLength = f.length()
        val warn = firstError?.let { "已跳过格式有误的第 ${it.first} 行（${it.second}）" }
        return true to warn
    }

    @Synchronized
    fun replaceRules(newRules: List<ContextTriggerRule>, persist: Boolean = true) {
        val reindexed = newRules.mapIndexed { idx, r -> r.copy(orderIndex = idx) }
        updateIndex(reindexed)
        if (persist) {
            persistToDisk(reindexed)
        }
    }

    @Synchronized
    fun importAndMergeRules(incomingRules: List<ContextTriggerRule>, overwriteExisting: Boolean = false): Int {
        if (incomingRules.isEmpty() && !overwriteExisting) return allRules.size
        val mergedRaw = LinkedHashMap<String, ContextTriggerRule>()
        if (!overwriteExisting) {
            for (existing in allRules) {
                mergedRaw[existing.rawLine.trim()] = existing
            }
        }
        for (rule in incomingRules) {
            mergedRaw[rule.rawLine.trim()] = rule
        }
        val finalRules = mergedRaw.values.mapIndexed { idx, r -> r.copy(orderIndex = idx) }
        updateIndex(finalRules)
        persistToDisk(finalRules)
        return finalRules.size
    }

    @Synchronized
    fun clearAll(persist: Boolean = true) {
        updateIndex(emptyList())
        if (persist) {
            val f = rulesFile
            if (f != null && f.exists()) {
                f.delete()
            }
            lastLoadedModifiedMs = -1L
            lastLoadedLength = -1L
        }
    }

    private fun updateIndex(rules: List<ContextTriggerRule>) {
        allRules = rules
        if (rules.isEmpty()) {
            rulesByTriggerCode = emptyMap()
            triggerCodePrefixes = emptySet()
            return
        }
        val grouped = HashMap<String, MutableList<ContextTriggerRule>>()
        val prefixes = HashSet<String>()
        for (rule in rules) {
            grouped.getOrPut(rule.triggerCode) { ArrayList() }.add(rule)
            val code = rule.triggerCode
            if (code.isNotEmpty()) {
                for (len in 1..code.length) {
                    prefixes.add(code.substring(0, len))
                }
            }
        }
        rulesByTriggerCode = grouped
        triggerCodePrefixes = prefixes
    }

    private fun persistToDisk(rules: List<ContextTriggerRule>) {
        val dir = schemaDir ?: return
        val target = rulesFile ?: return
        if (rules.isEmpty()) {
            if (target.exists()) target.delete()
            lastLoadedModifiedMs = -1L
            lastLoadedLength = -1L
            return
        }
        dir.mkdirs()
        val content = buildString {
            appendLine("# TypeFree Context-Trigger & Dual-Lookup Rules (PangIME Compatible, UTF-8)")
            for (rule in rules) {
                appendLine(rule.rawLine)
            }
        }
        atomicWriteRawText(dir, target, content)
        lastLoadedModifiedMs = target.lastModified()
        lastLoadedLength = target.length()
    }

    private fun atomicWriteRawText(dir: File, target: File, content: String) {
        val tmp = File(dir, "${target.name}.tmp.${System.nanoTime()}")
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

    /**
     * Evaluates context-trigger rules registered under [triggerCode] (`""` for post-commit auto
     * dual-lookup menus, `"ocul"` for explicit dual-lookup templates, or regular codes like `"jmce"`).
     *
     * When [allowPrefixReplacement] is `false` (e.g. inside terminal emulators where automatic
     * synthetic backspaces are unsafe), rules with `replacePrefix == true` are skipped cleanly.
     */
    @JvmOverloads
    fun matchCandidates(
        recentContext: String,
        triggerCode: String,
        allowPrefixReplacement: Boolean = true,
        nowMillis: Long = SystemClockProvider.nowMs(),
        clipboardText: String = "",
        incognito: Boolean = false,
        zoneId: ZoneId = ZoneId.of("Asia/Shanghai")
    ): List<ContextTriggerCandidateMatch> {
        if (recentContext.isEmpty()) return emptyList()
        val normCode = triggerCode.trim().lowercase(Locale.ROOT)
        val bucket = rulesByTriggerCode[normCode] ?: return emptyList()
        if (bucket.isEmpty()) return emptyList()

        data class RawHit(
            val rule: ContextTriggerRule,
            val matchedPrefix: String
        )

        val rawHits = ArrayList<RawHit>(4)
        for (rule in bucket) {
            if (rule.replacePrefix && !allowPrefixReplacement) continue
            var longestMatch: String? = null
            for (matcher in rule.matchers) {
                val hit = matcher.matchSuffix(recentContext)
                if (hit != null && (longestMatch == null || hit.length > longestMatch.length)) {
                    longestMatch = hit
                }
            }
            if (longestMatch != null) {
                rawHits.add(RawHit(rule, longestMatch))
            }
        }
        if (rawHits.isEmpty()) return emptyList()

        // Sort by longest matched suffix first, preserving file line order on ties
        rawHits.sortWith(
            compareByDescending<RawHit> { it.matchedPrefix.length }
                .thenBy { it.rule.orderIndex }
        )

        val out = ArrayList<ContextTriggerCandidateMatch>(rawHits.size * 2)
        val seenKey = HashSet<String>(rawHits.size * 2)
        for (hit in rawHits) {
            val rule = hit.rule
            for (target in rule.targets) {
                val expanded = SnippetTemplateExpander.expand(
                    template = target.commitText,
                    nowMillis = nowMillis,
                    clipboardText = clipboardText,
                    incognito = incognito,
                    zoneId = zoneId,
                    lastCommittedText = hit.matchedPrefix
                )
                if (expanded.text.isEmpty()) continue
                // Skip no-op self-replacement (e.g. `硫普罗宁 -> 注射用硫普罗宁` when `recentContext` already
                // ends with `注射用硫普罗宁`, preventing `注射用注射用硫普罗宁` re-trigger loops!).
                if (rule.replacePrefix && recentContext.endsWith(expanded.text)) {
                    continue
                }
                val display = target.displayLabel.ifBlank { expanded.text }
                val finalAction: CommitAction
                val deleteUnits: Int
                if (rule.replacePrefix) {
                    val hasCenteredPair = expanded.hasCursorMarker && expanded.rightPart.isNotEmpty()
                    val maxSharedLimit = if (hasCenteredPair) {
                        minOf(hit.matchedPrefix.length, expanded.leftPart.length)
                    } else {
                        minOf(hit.matchedPrefix.length, expanded.text.length)
                    }
                    val lcpLen = safeUtf16CommonPrefixLength(
                        a = hit.matchedPrefix,
                        b = expanded.text,
                        maxLen = maxSharedLimit
                    )
                    deleteUnits = (hit.matchedPrefix.length - lcpLen).coerceAtLeast(0)
                    val deltaAction: CommitAction = when {
                        lcpLen <= 0 -> expanded.toCommitAction()
                        hasCenteredPair -> CommitAction.PairedText(
                            left = expanded.leftPart.substring(lcpLen),
                            right = expanded.rightPart
                        )
                        else -> CommitAction.PlainText(
                            text = expanded.text.substring(lcpLen),
                            fromRimeNative = false
                        )
                    }
                    finalAction = CommitAction.ReplacePrefix(
                        deleteCodeUnits = deleteUnits,
                        replacement = deltaAction,
                        logicalFullText = expanded.text
                    )
                } else {
                    deleteUnits = 0
                    finalAction = expanded.toCommitAction()
                }
                val dedupKey = "$display\u0000${expanded.text}\u0000${rule.replacePrefix}\u0000${hit.matchedPrefix.length}"
                if (!seenKey.add(dedupKey)) continue
                val hint = when {
                    normCode.isEmpty() -> if (rule.replacePrefix) "双检" else "联想"
                    normCode == DEFAULT_DUAL_LOOKUP_CODE -> if (display != expanded.text) "双检" else ""
                    else -> ""
                }
                out.add(
                    ContextTriggerCandidateMatch(
                        candidate = EnhancedCandidate(
                            displayText = display,
                            commitText = expanded.text,
                            codeHint = hint,
                            action = finalAction
                        ),
                        rank = rule.rank,
                        replacePrefix = rule.replacePrefix,
                        matchedPrefix = hit.matchedPrefix,
                        orderIndex = rule.orderIndex
                    )
                )
            }
        }
        return out
    }

    companion object {
        const val DEFAULT_DUAL_LOOKUP_CODE = "ocul"
        private const val MAX_CARTESIAN_BRANCHES = 64

        /**
         * Returns the length (in UTF-16 code units, up to [maxLen]) of the shared leading prefix
         * between [a] and [b], stepping back by 1 unit if the boundary lands in the middle of a
         * UTF-16 surrogate pair (`\uD800..\uDBFF` high surrogate without matching low surrogate).
         */
        internal fun safeUtf16CommonPrefixLength(
            a: String,
            b: String,
            maxLen: Int = minOf(a.length, b.length)
        ): Int {
            val limit = maxLen.coerceIn(0, minOf(a.length, b.length))
            var idx = 0
            while (idx < limit && a[idx] == b[idx]) {
                idx++
            }
            if (idx > 0 && Character.isHighSurrogate(a[idx - 1])) {
                idx--
            }
            return idx
        }

        fun normalizeTriggerSchemaId(rawSchemaId: String): String {
            val clean = rawSchemaId.trim()
            return when {
                clean.isEmpty() || clean == "builtin_flypy" -> "flypy"
                else -> clean
            }
        }

        /**
         * Losslessly decodes a `.txt` dictionary byte array across UTF-8 (with or without BOM),
         * UTF-16LE/BE (with BOM), and legacy Windows GB18030/GBK encodings used by PangIME.
         */
        fun decodeTextAutoCharset(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            if (bytes.size >= 3 &&
                (bytes[0].toInt() and 0xFF) == 0xEF &&
                (bytes[1].toInt() and 0xFF) == 0xBB &&
                (bytes[2].toInt() and 0xFF) == 0xBF
            ) {
                return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
            }
            if (bytes.size >= 2) {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                if (b0 == 0xFF && b1 == 0xFE) {
                    return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
                }
                if (b0 == 0xFE && b1 == 0xFF) {
                    return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
                }
            }
            val strictUtf8 = runCatching {
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            }.getOrNull()
            if (strictUtf8 != null) return strictUtf8

            val gbCharset = runCatching { Charset.forName("GB18030") }
                .recoverCatching { Charset.forName("GBK") }
                .getOrDefault(StandardCharsets.UTF_8)
            return String(bytes, gbCharset)
        }

        /**
         * Parses [rawText] and atomically distributes all categories of a PangIME mixed dictionary
         * into the schema's workspace files (`<schemaId>.context_triggers.txt`, `<schemaId>_user.txt`,
         * `<schemaId>_top.txt`, `<schemaId>.shadow.yaml`, `direct_commands.yaml`, and optional `SymbolTrie`).
         */
        @JvmOverloads
        fun importMixedDictIntoWorkspace(
            rawText: String,
            schemaDir: File,
            schemaId: String,
            contextManager: ContextTriggerDictManager = ContextTriggerDictManager(schemaDir, schemaId),
            directCommandRegistry: UserDirectCommandRegistry? = null,
            currentSymbolTrie: SymbolTrie? = null,
            overwriteContextRules: Boolean = false
        ): PangWorkspaceApplyReport {
            val cleanSchema = schemaId.ifBlank { "flypy" }
            val defaultScope = if (cleanSchema == "flypy") CommandScope.FLYPY_DIRECT else CommandScope.SCHEMA_BOUND
            val bundle = parseMixedDictText(
                rawText = rawText,
                defaultCmdScope = defaultScope,
                boundSchemaId = cleanSchema
            )
            if (bundle.totalImportedItems == 0) {
                val reason = bundle.rejectedLines.firstOrNull()?.second ?: "未检测到有效的暗词库、双检或用户编码词条"
                return PangWorkspaceApplyReport(
                    ok = false,
                    rejectedCount = bundle.rejectedLines.size,
                    summaryMessage = "导入未生效：$reason"
                )
            }

            schemaDir.mkdirs()
            val totalContext = if (bundle.contextRules.isNotEmpty() || overwriteContextRules) {
                contextManager.importAndMergeRules(bundle.contextRules, overwriteExisting = overwriteContextRules)
            } else {
                contextManager.ruleCount
            }

            val phraseEditor = CustomUserPhraseFileEditor(schemaDir, cleanSchema)
            val userAdded = phraseEditor.addPhrasesBatch(bundle.plainUserPhrases, isTopPinned = false)
            val topAdded = phraseEditor.addPhrasesBatch(bundle.pinnedTopPhrases, isTopPinned = true)

            val shadowMgr = ShadowDictManager(schemaDir, cleanSchema)
            val (_, blockedAdded) = shadowMgr.applyBatchMutations(
                pinsWordToCode = bundle.pinnedTopPhrases,
                blocks = bundle.blockedWords
            )

            var cmdImported = 0
            if (directCommandRegistry != null && bundle.directCommands.isNotEmpty()) {
                for (cmd in bundle.directCommands) {
                    if (directCommandRegistry.upsert(cmd, persist = false)) {
                        cmdImported++
                    }
                }
                if (cmdImported > 0) {
                    directCommandRegistry.persistToDisk()
                }
            }

            var updatedTrie: SymbolTrie? = null
            var overlayUpdated = 0
            if (currentSymbolTrie != null && bundle.overlaySymbolOverrides.isNotEmpty()) {
                val entryMap = LinkedHashMap<String, OverlaySymbolEntry>()
                for (e in currentSymbolTrie.entriesList()) entryMap[e.key] = e
                for (ov in bundle.overlaySymbolOverrides) {
                    entryMap[ov.key] = ov
                    overlayUpdated++
                }
                updatedTrie = SymbolTrie(
                    guideKey = currentSymbolTrie.guideKey,
                    doubleTapCommit = currentSymbolTrie.doubleTapCommit,
                    doubleTapAsciiCommit = currentSymbolTrie.doubleTapAsciiCommit,
                    showAllOnEnter = currentSymbolTrie.showAllOnEnter,
                    entries = entryMap.values.toList()
                )
            }

            val parts = ArrayList<String>(5)
            if (bundle.contextRules.isNotEmpty()) parts.add("暗词库/双检 ${bundle.contextRules.size} 条")
            if (userAdded > 0) parts.add("用户词 $userAdded 条")
            if (topAdded > 0) parts.add("置顶词 $topAdded 条")
            if (blockedAdded > 0) parts.add("屏蔽词 $blockedAdded 条")
            if (cmdImported > 0) parts.add("直通指令 $cmdImported 条")
            if (overlayUpdated > 0) parts.add("快符绑定 $overlayUpdated 条")
            if (parts.isEmpty()) parts.add("全部词条已存在（当前生效暗词库/双检共 $totalContext 条）")

            val rejectNote = if (bundle.rejectedLines.isNotEmpty()) "（跳过 ${bundle.rejectedLines.size} 行）" else ""
            return PangWorkspaceApplyReport(
                ok = true,
                contextRulesImported = bundle.contextRules.size,
                totalActiveContextRules = totalContext,
                userPhrasesAdded = userAdded,
                pinnedPhrasesAdded = topAdded,
                blockedWordsAdded = blockedAdded,
                directCommandsImported = cmdImported,
                overlaySymbolsUpdated = overlayUpdated,
                rejectedCount = bundle.rejectedLines.size,
                updatedSymbolTrie = updatedTrie,
                summaryMessage = "✓ 导入完成：${parts.joinToString("、")}$rejectNote"
            )
        }
        private val NEWKEY_EXTRACT_REGEX = Regex("^newkey\\(([a-zA-Z0-9_-]{1,32})\\)$", RegexOption.IGNORE_CASE)
        private val SPACE_SEPARATED_PHRASE_REGEX = Regex("^(.+?)\\s+([a-zA-Z]{1,16})(#删|#固)?$")
        private val MULTI_OPTIONAL_SINGLE_BRACKET_REGEX = Regex("^(?:\\[[^\\[\\]|]+\\]){2,}$")
        private val SINGLE_BRACKET_TOKEN_REGEX = Regex("\\[([^\\[\\]|]+)\\]")

        fun parseMixedDictText(
            rawText: String,
            defaultCmdScope: CommandScope = CommandScope.FLYPY_DIRECT,
            boundSchemaId: String? = "flypy"
        ): ParsedPangDictBundle = parseMixedDictLines(
            lines = rawText.lineSequence(),
            defaultCmdScope = defaultCmdScope,
            boundSchemaId = boundSchemaId
        )

        fun parseMixedDictLines(
            lines: Sequence<String>,
            defaultCmdScope: CommandScope = CommandScope.FLYPY_DIRECT,
            boundSchemaId: String? = "flypy"
        ): ParsedPangDictBundle {
            val contextRules = ArrayList<ContextTriggerRule>()
            val plainPhrases = ArrayList<Pair<String, String>>()
            val pinnedPhrases = ArrayList<Pair<String, String>>()
            val blockedWords = LinkedHashSet<String>()
            val directCommands = ArrayList<UserDirectCommand>()
            val overlayOverrides = ArrayList<OverlaySymbolEntry>()
            val rejected = ArrayList<Pair<String, String>>()

            for (rawLine in lines) {
                val noBom = rawLine.removePrefix("\uFEFF").trimEnd('\r', '\n')
                val trimmed = noBom.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed.startsWith("--") || trimmed.startsWith("#")) continue

                // 1. Standalone `$cmd(...)` / `$ddcmd(...)` + TAB + code (including `;x` quick-symbol dual-lookup binding)
                if (noBom.contains('\t')) {
                    val tabParts = noBom.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
                    if (tabParts.size >= 2 &&
                        (DdcmdCompatibilityParser.isCmdExpression(tabParts[0]) ||
                            DdcmdCompatibilityParser.isCmdExpression(tabParts[1]))
                    ) {
                        val (cmdExpr, rawTrigger) = if (DdcmdCompatibilityParser.isCmdExpression(tabParts[0])) {
                            tabParts[0] to tabParts[1]
                        } else {
                            tabParts[1] to tabParts[0]
                        }
                        val overlayEntry = tryParseOverlayDualLookupBinding(cmdExpr, rawTrigger)
                        if (overlayEntry != null) {
                            overlayOverrides.add(overlayEntry)
                            continue
                        }
                        val effectiveScope = if (rawTrigger.startsWith("/")) {
                            CommandScope.SLASH_GLOBAL
                        } else {
                            defaultCmdScope
                        }
                        when (val parsedCmd = DdcmdCompatibilityParser.parseLine(noBom, effectiveScope, boundSchemaId)) {
                            is DdcmdParseResult.Accepted -> directCommands.add(parsedCmd.command)
                            is DdcmdParseResult.Rejected -> rejected.add(trimmed to parsedCmd.reason)
                        }
                        continue
                    }
                }

                // 2. 5+-segment Pang context-trigger / dual-lookup rule (`&` or `#` top-level delimiter)
                val contextRule = tryParseContextTriggerRule(noBom, contextRules.size)
                if (contextRule != null) {
                    contextRules.add(contextRule)
                    continue
                }

                // 3. Regular user phrase (`word\tcode`, `word\tcode#删`, `word\tcode#固`, or single-space `word code`)
                if (noBom.contains('\t')) {
                    val tabIdx = noBom.indexOf('\t')
                    val leftWord = noBom.substring(0, tabIdx).trim()
                    val rightRaw = noBom.substring(tabIdx + 1).substringBefore('\t').trim()
                    if (leftWord.isNotEmpty() && rightRaw.isNotEmpty()) {
                        classifyPlainPhraseEntry(
                            word = leftWord,
                            rawCodeWithFlag = rightRaw,
                            plainOut = plainPhrases,
                            pinnedOut = pinnedPhrases,
                            blockedOut = blockedWords,
                            rejectedOut = rejected,
                            rawLine = trimmed
                        )
                        continue
                    }
                }

                val spaceMatch = SPACE_SEPARATED_PHRASE_REGEX.matchEntire(trimmed)
                if (spaceMatch != null) {
                    val leftWord = spaceMatch.groupValues[1].trim()
                    val codePart = spaceMatch.groupValues[2].trim()
                    val flagPart = spaceMatch.groupValues[3]
                    // Require left side to contain at least one non-ASCII / CJK character so arbitrary English sentences aren't misparsed
                    if (leftWord.any { it.code > 127 }) {
                        classifyPlainPhraseEntry(
                            word = leftWord,
                            rawCodeWithFlag = codePart + flagPart,
                            plainOut = plainPhrases,
                            pinnedOut = pinnedPhrases,
                            blockedOut = blockedWords,
                            rejectedOut = rejected,
                            rawLine = trimmed
                        )
                        continue
                    }
                }

                rejected.add(trimmed to "无法识别的词库或双检规则格式")
            }

            return ParsedPangDictBundle(
                contextRules = contextRules,
                plainUserPhrases = plainPhrases,
                pinnedTopPhrases = pinnedPhrases,
                blockedWords = blockedWords.toList(),
                directCommands = directCommands,
                overlaySymbolOverrides = overlayOverrides,
                rejectedLines = rejected
            )
        }

        private fun classifyPlainPhraseEntry(
            word: String,
            rawCodeWithFlag: String,
            plainOut: MutableList<Pair<String, String>>,
            pinnedOut: MutableList<Pair<String, String>>,
            blockedOut: MutableSet<String>,
            rejectedOut: MutableList<Pair<String, String>>,
            rawLine: String
        ) {
            val isDelete = rawCodeWithFlag.endsWith("#删")
            val isPin = rawCodeWithFlag.endsWith("#固")
            val cleanCode = rawCodeWithFlag
                .removeSuffix("#删")
                .removeSuffix("#固")
                .trim()
                .lowercase(Locale.ROOT)
            if (isDelete) {
                blockedOut.add(word)
                return
            }
            if (cleanCode.isEmpty() || !cleanCode.all { it in 'a'..'z' || it in '0'..'9' || it == ';' }) {
                rejectedOut.add(rawLine to "无效的编码: $rawCodeWithFlag")
                return
            }
            if (isPin) {
                pinnedOut.add(word to cleanCode)
            } else {
                plainOut.add(word to cleanCode)
            }
        }

        private fun tryParseOverlayDualLookupBinding(cmdExpr: String, rawTrigger: String): OverlaySymbolEntry? {
            val trigger = rawTrigger.trim()
            if (!trigger.startsWith(";") && !trigger.startsWith("；")) return null
            val key = trigger.trimStart(';', '；').lowercase(Locale.ROOT)
            if (key.isEmpty() || key.length > 4 || !key.all { it in 'a'..'z' || it in '0'..'9' }) return null
            val (rawCmd, rawLabel) = DdcmdCompatibilityParser.splitDdcmdArguments(cmdExpr) ?: return null
            val unescapedCmd = DdcmdCompatibilityParser.unescapeDdcmd(rawCmd).trim()
            val m = NEWKEY_EXTRACT_REGEX.matchEntire(unescapedCmd) ?: return null
            val targetCode = m.groupValues[1].lowercase(Locale.ROOT)
            val label = DdcmdCompatibilityParser.unescapeDdcmd(rawLabel).trim().ifEmpty { "双检($targetCode)" }
            return OverlaySymbolEntry(
                key = key,
                displayText = "⚡双检",
                label = label,
                action = CommitAction.Command(DirectCommandType.TRIGGER_DUAL_LOOKUP, targetCode)
            )
        }

        fun tryParseContextTriggerRule(rawLine: String, orderIndex: Int = 0): ContextTriggerRule? {
            val clean = rawLine.removePrefix("\uFEFF").trim()
            if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith("--")) return null

            val ampSegs = splitTopLevel(clean, '&')
            val segs = if (isValidRuleSegmentTail(ampSegs)) {
                ampSegs
            } else {
                val hashSegs = splitTopLevel(clean, '#')
                if (isValidRuleSegmentTail(hashSegs)) hashSegs else return null
            }

            val n = segs.size
            val replaceStr = segs[n - 1].trim()
            val replacePrefix = replaceStr == "1"
            val rank = segs[n - 2].trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
            val triggerCode = segs[n - 3].trim().lowercase(Locale.ROOT)
            if (triggerCode.isNotEmpty() && !triggerCode.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' }) {
                return null
            }

            val targetRaw = segs[n - 4].trim()
            if (targetRaw.isEmpty()) return null
            val targets = parseTargetExpressions(targetRaw)
            if (targets.isEmpty()) return null

            val prefixSpecs = segs.subList(0, n - 4).map { it.trim() }.filter { it.isNotEmpty() }
            if (prefixSpecs.isEmpty()) return null

            val matchers = ArrayList<CompiledPrefixMatcher>()
            for (spec in prefixSpecs) {
                matchers.addAll(compilePrefixSpec(spec))
            }
            if (matchers.isEmpty()) return null

            return ContextTriggerRule(
                orderIndex = orderIndex,
                prefixSpecs = prefixSpecs,
                matchers = matchers,
                targets = targets,
                triggerCode = triggerCode,
                rank = rank,
                replacePrefix = replacePrefix,
                rawLine = clean
            )
        }

        private fun isValidRuleSegmentTail(segments: List<String>): Boolean {
            if (segments.size < 5) return false
            val rankSeg = segments[segments.size - 2].trim()
            val replaceSeg = segments[segments.size - 1].trim()
            if (rankSeg.toIntOrNull() == null) return false
            return replaceSeg == "0" || replaceSeg == "1" || replaceSeg.isEmpty()
        }

        /**
         * Splits [input] by [delimiter] only at top level (outside `(...)` and `[...]`).
         */
        fun splitTopLevel(input: String, delimiter: Char): List<String> {
            val out = ArrayList<String>()
            var parenDepth = 0
            var bracketDepth = 0
            var segStart = 0
            var i = 0
            while (i < input.length) {
                val ch = input[i]
                if (ch == '\\' && i + 1 < input.length) {
                    i += 2
                    continue
                }
                when (ch) {
                    '(' -> parenDepth++
                    ')' -> if (parenDepth > 0) parenDepth--
                    '[' -> bracketDepth++
                    ']' -> if (bracketDepth > 0) bracketDepth--
                    delimiter -> if (parenDepth == 0 && bracketDepth == 0) {
                        out.add(input.substring(segStart, i))
                        segStart = i + 1
                    }
                }
                i++
            }
            out.add(input.substring(segStart))
            return out
        }

        private fun parseTargetExpressions(targetRaw: String): List<ContextTriggerTarget> {
            val trimmed = targetRaw.trim()
            if (trimmed.isEmpty()) return emptyList()

            // Single `$cmd(body, label)` / `$ddcmd(body, label)`
            if (DdcmdCompatibilityParser.isCmdExpression(trimmed)) {
                return parseSingleCmdTarget(trimmed)?.let(::listOf) ?: emptyList()
            }

            // Multi-choice bracket list `[choice1|choice2|...]` spanning the entire target expression
            if (trimmed.startsWith("[") && trimmed.endsWith("]") && isSingleEnclosingBracket(trimmed)) {
                val inner = trimmed.substring(1, trimmed.length - 1)
                val parts = splitTopLevel(inner, '|')
                val results = ArrayList<ContextTriggerTarget>(parts.size)
                for (part in parts) {
                    val p = part.trim()
                    if (p.isEmpty()) continue
                    if (DdcmdCompatibilityParser.isCmdExpression(p)) {
                        parseSingleCmdTarget(p)?.let { results.add(it) }
                    } else {
                        val expandedText = DdcmdCompatibilityParser.translateDuoduoTemplateMacros(p)
                        results.add(ContextTriggerTarget(commitText = expandedText, displayLabel = expandedText))
                    }
                }
                return results
            }

            val expandedText = DdcmdCompatibilityParser.translateDuoduoTemplateMacros(trimmed)
            return listOf(ContextTriggerTarget(commitText = expandedText, displayLabel = expandedText))
        }

        private fun isSingleEnclosingBracket(s: String): Boolean {
            if (!s.startsWith("[") || !s.endsWith("]")) return false
            var depth = 0
            for (i in s.indices) {
                when (s[i]) {
                    '[' -> depth++
                    ']' -> {
                        depth--
                        if (depth == 0 && i < s.length - 1) {
                            return false
                        }
                    }
                }
            }
            return depth == 0
        }

        private fun parseSingleCmdTarget(expr: String): ContextTriggerTarget? {
            val (rawBody, rawLabel) = DdcmdCompatibilityParser.splitDdcmdArguments(expr) ?: return null
            val trimmedCheck = DdcmdCompatibilityParser.unescapeDdcmd(rawBody).trim()
            if (trimmedCheck.isEmpty()) return null
            // Block dangerous shell / run calls inside context-trigger text targets
            val lower = trimmedCheck.lowercase(Locale.ROOT)
            if (lower.startsWith("run(") || lower.startsWith("cmd(") || lower.startsWith("shell(")) {
                return null
            }
            val body = DdcmdCompatibilityParser.translateDuoduoTemplateMacros(
                DdcmdCompatibilityParser.unescapeDdcmdTextTemplate(rawBody)
            )
            if (body.isEmpty()) return null
            val label = DdcmdCompatibilityParser.unescapeDdcmd(rawLabel).trim()
            val display = label.ifEmpty {
                val singleLine = body.replace(Regex("\\s+"), " ").trim()
                if (singleLine.length > 24) singleLine.take(24) + "…" else singleLine
            }
            return ContextTriggerTarget(commitText = body, displayLabel = display)
        }

        fun compilePrefixSpec(spec: String): List<CompiledPrefixMatcher> {
            val clean = spec.trim()
            if (clean.isEmpty()) return emptyList()

            // Case 1: Consecutive single-token brackets `[外][内][骨][科][一][二][三][级]` -> optional sequence matching >= 1 token at end
            if (MULTI_OPTIONAL_SINGLE_BRACKET_REGEX.matches(clean)) {
                val tokens = SINGLE_BRACKET_TOKEN_REGEX.findAll(clean).map { it.groupValues[1] }.toList()
                if (tokens.size >= 2) {
                    val pattern = buildString {
                        for (tok in tokens) {
                            append("(?:")
                            append(Regex.escape(tok))
                            append(")?")
                        }
                        append('$')
                    }
                    return listOf(CompiledPrefixMatcher.RegexSuffix(clean, Regex(pattern)))
                }
            }

            // Case 2: Contains `_` wildcard -> compile to anchored suffix regex
            if (clean.contains('_')) {
                val pattern = buildWildcardSuffixRegex(clean)
                return listOf(CompiledPrefixMatcher.RegexSuffix(clean, Regex(pattern)))
            }

            // Case 3: Pure literal without `[` or `]`
            if (!clean.contains('[') && !clean.contains(']')) {
                return listOf(CompiledPrefixMatcher.Literal(clean))
            }

            // Case 4: Contains `[A|B|...]` choices -> expand Cartesian product up to MAX_CARTESIAN_BRANCHES
            val expandedLiterals = expandBracketChoices(clean)
            if (expandedLiterals != null) {
                return expandedLiterals
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .map { CompiledPrefixMatcher.Literal(it) }
            }

            // Fallback if Cartesian product exceeds cap: compile regex
            return listOf(CompiledPrefixMatcher.RegexSuffix(clean, Regex(buildWildcardSuffixRegex(clean))))
        }

        private fun expandBracketChoices(spec: String): List<String>? {
            var partials = listOf("")
            var i = 0
            while (i < spec.length) {
                val ch = spec[i]
                if (ch == '[') {
                    val closeIdx = spec.indexOf(']', i + 1)
                    if (closeIdx < 0) {
                        partials = partials.map { it + spec.substring(i) }
                        break
                    }
                    val inner = spec.substring(i + 1, closeIdx)
                    val options = inner.split('|').map { it.trim() }.filter { it.isNotEmpty() }
                    if (options.isNotEmpty()) {
                        if (partials.size.toLong() * options.size.toLong() > MAX_CARTESIAN_BRANCHES) {
                            return null
                        }
                        val next = ArrayList<String>(partials.size * options.size)
                        for (prefix in partials) {
                            for (opt in options) {
                                next.add(prefix + opt)
                            }
                        }
                        partials = next
                    }
                    i = closeIdx + 1
                } else {
                    val nextBracket = spec.indexOf('[', i)
                    val literalChunk = if (nextBracket < 0) spec.substring(i) else spec.substring(i, nextBracket)
                    partials = partials.map { it + literalChunk }
                    i = if (nextBracket < 0) spec.length else nextBracket
                }
            }
            return partials
        }

        private fun buildWildcardSuffixRegex(spec: String): String = buildString {
            var i = 0
            while (i < spec.length) {
                val ch = spec[i]
                when (ch) {
                    '_' -> {
                        append("[^\\s，。；！？、：,.;!?\\r\\n]{0,6}")
                        i++
                    }
                    '[' -> {
                        val closeIdx = spec.indexOf(']', i + 1)
                        if (closeIdx < 0) {
                            append(Regex.escape(spec.substring(i)))
                            i = spec.length
                        } else {
                            val inner = spec.substring(i + 1, closeIdx)
                            val options = inner.split('|').map { it.trim() }.filter { it.isNotEmpty() }
                            if (options.size > 1) {
                                append("(?:")
                                options.forEachIndexed { idx, opt ->
                                    if (idx > 0) append('|')
                                    append(Regex.escape(opt))
                                }
                                append(')')
                            } else if (options.size == 1) {
                                append(Regex.escape(options[0]))
                            }
                            i = closeIdx + 1
                        }
                    }
                    else -> {
                        append(Regex.escape(ch.toString()))
                        i++
                    }
                }
            }
            append('$')
        }
    }
}
