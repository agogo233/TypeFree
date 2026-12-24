package com.typefree.ime.data

import com.typefree.core.ime.enhancer.DdcmdCompatibilityParser
import com.typefree.core.ime.enhancer.DdcmdParseResult
import com.typefree.core.ime.enhancer.DirectCommandActionType
import com.typefree.core.ime.enhancer.ParsedBatchPhrase
import com.typefree.core.ime.enhancer.PhraseBatchCodec
import com.typefree.core.ime.enhancer.SnippetTemplateExpander
import com.typefree.core.ime.enhancer.StarterPresetCatalog
import com.typefree.core.ime.enhancer.StarterPresetPack
import java.util.UUID

data class BatchSnippetImportResult(
    val snippets: List<SnippetEntry>,
    val addedCount: Int,
    val skippedCount: Int,
    val warnings: List<String> = emptyList()
)

object SnippetMatcher {

    private val LEADING_POLITE_REGEX = Regex(
        "^(呃+|啊+|嗯+|那个|就是|请帮我|帮我|麻烦|请|立?即)+"
    )
    private val LEADING_ACTION_VERB_REGEX = Regex(
        "^(呃+|啊+|嗯+|那个|就是|请帮我|帮我|麻烦|请|立?即)*(输入|发送|插入|展开|打上|打出|粘贴|发)(一下)?"
    )
    private val PUNCT_AND_SPACE_REGEX = Regex("[\\s,，.。!！?？;；:：\"'“”‘’、~～·\\-_]+")

    /**
     * Matches a spoken dictation utterance against enabled [SnippetEntry] voice triggers.
     * Only triggers when the entire utterance (modulo polite prefix / action verb / punctuation)
     * matches a configured trigger phrase, so normal sentences mentioning "邮箱" are never hijacked.
     */
    fun matchVoiceTranscript(
        rawTranscript: String,
        snippets: List<SnippetEntry>
    ): SnippetEntry? {
        if (rawTranscript.isBlank() || snippets.isEmpty()) return null
        val trimmed = rawTranscript.trim()
        val exactNormalized = normalizePhrase(trimmed)
        if (exactNormalized.isEmpty()) return null

        val withoutPoliteNormalized = normalizePhrase(trimmed.replaceFirst(LEADING_POLITE_REGEX, ""))
        val withoutVerbNormalized = normalizePhrase(trimmed.replaceFirst(LEADING_ACTION_VERB_REGEX, ""))

        for (snippet in snippets) {
            if (!snippet.enabled || snippet.content.isBlank()) continue
            val triggers = parseTriggerList(snippet.voiceTriggers)
            for (trigger in triggers) {
                val normTrigger = normalizePhrase(trigger)
                if (normTrigger.length < 2) continue
                if (exactNormalized == normTrigger ||
                    (withoutPoliteNormalized.isNotEmpty() && withoutPoliteNormalized == normTrigger) ||
                    (withoutVerbNormalized.isNotEmpty() && withoutVerbNormalized == normTrigger)
                ) {
                    return snippet
                }
            }
        }
        return null
    }

    fun parseTriggerList(rawTriggers: String): List<String> {
        return rawTriggers
            .split(',', '，', '、', ';', '；', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    const val MAX_SNIPPET_CODE_LENGTH = 16

    fun normalizeFlypyCode(rawCode: String): String {
        val clean = rawCode.trim().lowercase()
        if (clean.isEmpty()) return ""
        val withoutPrefix = clean.trimStart('/', ';')
        val letters = buildString {
            for (c in withoutPrefix) {
                if (c in 'a'..'z') {
                    append(c)
                    if (length >= MAX_SNIPPET_CODE_LENGTH) break
                }
            }
        }
        return if (letters.isEmpty()) "" else "/$letters"
    }

    fun extractSlashSnippetCode(rawCode: String): String {
        return normalizeFlypyCode(rawCode).removePrefix("/")
    }

    /**
     * Expands dynamic phrase variables (`{{date}}`, `{{date:PATTERN}}`, `{{time}}`, `{{lunar}}`,
     * `{{clipboard}}`) and splits cursor markers (`{{cursor}}` / `$|`) via `:core-oss`.
     */
    fun expandPhraseTemplate(
        template: String,
        nowMillis: Long = System.currentTimeMillis(),
        clipboardText: String = "",
        incognito: Boolean = false,
        lastCommittedText: String = ""
    ): SnippetTemplateExpander.ExpandedSnippet {
        return SnippetTemplateExpander.expand(
            template = template,
            nowMillis = nowMillis,
            clipboardText = clipboardText,
            incognito = incognito,
            lastCommittedText = lastCommittedText
        )
    }

    /**
     * Returns true when synced phrase content represents a desktop-only launcher, local path,
     * system tool, or `$ddcmd(...)` macro that must NEVER be rendered in mobile candidate bars
     * or mobile keyboard panels. Sync preserves such entries untouched across devices.
     */
    fun isDesktopOnlySnippetContent(content: String): Boolean {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("\$ddcmd(", ignoreCase = true)) {
            val parsed = DdcmdCompatibilityParser.parseLine("$trimmed\t/tmp")
            return when (parsed) {
                is DdcmdParseResult.Rejected -> true
                is DdcmdParseResult.Accepted ->
                    StarterPresetCatalog.isDesktopOnlyActionType(parsed.command.actionType) ||
                        parsed.command.actionType != DirectCommandActionType.TEXT_TEMPLATE
            }
        }
        return false
    }

    /**
     * Filters a snippet list for mobile candidate bar and keyboard panel rendering,
     * excluding disabled, blank, or desktop-only launcher/local-path entries.
     */
    fun filterMobileRenderableSnippets(snippets: List<SnippetEntry>): List<SnippetEntry> {
        return snippets.filter { it.enabled && it.content.isNotBlank() && !isDesktopOnlySnippetContent(it.content) }
    }

    /**
     * Idempotently imports pure-text / dynamic-template phrases from a cross-platform [StarterPresetPack].
     * Strictly ignores desktop-only packs (`pack.desktopOnly`) and `desktopDirectCommands`, and NEVER
     * overwrites existing user snippets with the same normalized `/code` or trimmed content.
     *
     * @return Pair of `(updatedSnippetList, addedCount)`
     */
    fun importStarterPresetPack(
        existing: List<SnippetEntry>,
        pack: StarterPresetPack
    ): Pair<List<SnippetEntry>, Int> {
        if (pack.desktopOnly || pack.phrases.isEmpty()) return existing to 0
        val existingCodes = existing
            .map { extractSlashSnippetCode(it.flypyCode) }
            .filter { it.isNotEmpty() }
            .toHashSet()
        val existingContents = existing
            .map { it.content.trim() }
            .filter { it.isNotEmpty() }
            .toHashSet()
        val additions = ArrayList<SnippetEntry>(pack.phrases.size)
        for (tpl in pack.phrases) {
            val trimmedContent = tpl.content.trim()
            if (trimmedContent.isEmpty() || isDesktopOnlySnippetContent(trimmedContent)) continue
            val normCode = normalizeFlypyCode(tpl.code)
            val bareCode = extractSlashSnippetCode(normCode)
            if (bareCode.isNotEmpty()) {
                if (!existingCodes.add(bareCode)) continue
            } else if (!existingContents.add(trimmedContent)) {
                continue
            }
            existingContents.add(trimmedContent)
            additions.add(
                SnippetEntry(
                    id = tpl.id.ifBlank { UUID.randomUUID().toString() },
                    title = tpl.title.trim().ifBlank { trimmedContent.take(16) },
                    voiceTriggers = tpl.voiceTriggers.trim(),
                    flypyCode = normCode,
                    content = tpl.content,
                    enabled = true
                )
            )
        }
        return if (additions.isEmpty()) {
            existing to 0
        } else {
            (existing + additions) to additions.size
        }
    }

    /**
     * Returns true when every phrase in [pack] already exists in [existing] (by normalized `/code` or content).
     */
    fun isStarterPackApplied(
        existing: List<SnippetEntry>,
        pack: StarterPresetPack
    ): Boolean {
        if (pack.desktopOnly || pack.phrases.isEmpty()) return false
        val (_, addedCount) = importStarterPresetPack(existing, pack)
        return addedCount == 0
    }

    private fun isReplaceableDisabledBuiltinPlaceholder(entry: SnippetEntry): Boolean {
        return entry.id.startsWith("builtin_") && !entry.enabled
    }

    /**
     * Parses multi-format phrase batch text (Sogou/WeChat INI, TypeFree TSV, Rime custom_phrase,
     * or plain lines) via [PhraseBatchCodec] and idempotently merges into Android `snippets`.
     * Never overwrites any enabled snippet or user-created snippet with the same non-empty `/code`
     * or identical trimmed `content`, while allowing disabled `builtin_*` placeholder templates
     * (e.g. `builtin_email_tpl` `/yx`, `builtin_addr_tpl` `/dz`) to be replaced in-place on import.
     * Strictly filters out desktop-only `$ddcmd(...)` entries.
     */
    fun batchImportPhrases(
        existing: List<SnippetEntry>,
        rawText: String
    ): BatchSnippetImportResult {
        val report = PhraseBatchCodec.parseBatchText(rawText)
        val blockingExisting = existing.filterNot { isReplaceableDisabledBuiltinPlaceholder(it) }
        val existingCodes = blockingExisting
            .map { extractSlashSnippetCode(it.flypyCode) }
            .filter { it.isNotEmpty() }
            .toHashSet()
        val existingContents = blockingExisting
            .map { it.content.trim() }
            .filter { it.isNotEmpty() }
            .toHashSet()

        val mergedList = existing.toMutableList()
        val replaceableIndexByBareCode = HashMap<String, Int>()
        mergedList.forEachIndexed { idx, entry ->
            if (isReplaceableDisabledBuiltinPlaceholder(entry)) {
                val bare = extractSlashSnippetCode(entry.flypyCode)
                if (bare.isNotEmpty() && bare !in existingCodes && bare !in replaceableIndexByBareCode) {
                    replaceableIndexByBareCode[bare] = idx
                }
            }
        }

        var addedCount = 0
        var skippedCount = report.skippedLines

        for (item in report.items) {
            val trimmedContent = item.content.trim()
            if (trimmedContent.isEmpty() || isDesktopOnlySnippetContent(trimmedContent)) {
                skippedCount++
                continue
            }
            val normCode = normalizeFlypyCode(item.code)
            val bareCode = extractSlashSnippetCode(normCode)
            val codeConflict = bareCode.isNotEmpty() && bareCode in existingCodes
            val contentConflict = trimmedContent in existingContents
            if (codeConflict || contentConflict) {
                skippedCount++
                continue
            }
            if (bareCode.isNotEmpty()) {
                existingCodes.add(bareCode)
            }
            existingContents.add(trimmedContent)
            val fallbackTitle = trimmedContent.lineSequence()
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
                .take(16)
            val importedEntry = SnippetEntry(
                id = UUID.randomUUID().toString(),
                title = item.title.trim().ifBlank { fallbackTitle },
                voiceTriggers = item.voiceTriggers.trim(),
                flypyCode = normCode,
                content = item.content,
                enabled = true
            )
            val replaceIdx = if (bareCode.isNotEmpty()) replaceableIndexByBareCode.remove(bareCode) else null
            if (replaceIdx != null) {
                mergedList[replaceIdx] = importedEntry
            } else {
                mergedList.add(importedEntry)
            }
            addedCount++
        }

        val merged = if (addedCount == 0) existing else mergedList.toList()
        return BatchSnippetImportResult(
            snippets = merged,
            addedCount = addedCount,
            skippedCount = skippedCount,
            warnings = report.warnings
        )
    }

    /**
     * Exports mobile-visible common phrases into TypeFree lossless TSV text via [PhraseBatchCodec].
     */
    fun exportBatchPhrases(snippets: List<SnippetEntry>): String {
        val items = snippets
            .filter { it.content.isNotBlank() && !isDesktopOnlySnippetContent(it.content) }
            .map { entry ->
                ParsedBatchPhrase(
                    code = normalizeFlypyCode(entry.flypyCode),
                    title = entry.title.trim(),
                    content = entry.content,
                    voiceTriggers = entry.voiceTriggers.trim()
                )
            }
        return PhraseBatchCodec.exportBatchText(items)
    }

    /**
     * Parses inline `==` Ask-AI query in an input field (e.g. `==帮我用英文礼貌催一下合同进度`).
     * Returns the extracted query string when valid, or `null` if not an `==` command.
     */
    @Deprecated("Replaced in v3.5.0 by top bar [🔍 问AI] capsule and AskAiCardPanel; kept for unit test compatibility.")
    fun extractEqualEqualAskAiQuery(editorText: String): String? {
        val trimmed = editorText.trim()
        val body = when {
            trimmed.startsWith("==") -> trimmed.removePrefix("==")
            trimmed.startsWith("＝＝") -> trimmed.removePrefix("＝＝")
            trimmed.startsWith("=＝") -> trimmed.removePrefix("=＝")
            trimmed.startsWith("＝=") -> trimmed.removePrefix("＝=")
            else -> return null
        }.trim()
        // Avoid triggering on `===` divider lines or bare `==`
        if (body.length < 2 || body.all { it == '=' || it == '＝' }) return null
        return body
    }

    private fun normalizePhrase(input: String): String {
        return input.trim()
            .lowercase()
            .replace(PUNCT_AND_SPACE_REGEX, "")
    }
}
