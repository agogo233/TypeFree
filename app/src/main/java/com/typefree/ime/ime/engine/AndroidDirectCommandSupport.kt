package com.typefree.ime.ime.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.EditorActionSequence
import com.typefree.core.ime.coordinator.EditorActionStep
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.enhancer.CommandScope
import com.typefree.core.ime.enhancer.DdcmdCompatibilityParser
import com.typefree.core.ime.enhancer.DdcmdParseResult
import com.typefree.core.ime.enhancer.DirectCommandActionType
import com.typefree.core.ime.enhancer.DirectCommandSafety
import com.typefree.core.ime.enhancer.PhraseBatchCodec
import com.typefree.core.ime.enhancer.UserDirectCommand
import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.ime.data.BatchSnippetImportResult
import com.typefree.ime.data.SnippetEntry
import com.typefree.ime.data.SnippetMatcher
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings

/**
 * Android mobile permission contraction policy for cross-platform `direct_commands.yaml`.
 *
 * All desktop-only actions (`LAUNCH_APP`, `OPEN_LOCAL_PATH`, `OPEN_SYSTEM_TOOL`, and desktop-only
 * composite editor sequences) are hidden from mobile candidate bars and execution, while remaining
 * untouched in `direct_commands.yaml` so WebDAV cloud sync across macOS / Windows / Android is 100% lossless.
 */
object AndroidDirectCommandPolicy {

    /** Exact subset of [SafeEditorAction] natively supported by Android `AndroidCommitExecutor`. */
    val MOBILE_SUPPORTED_EDITOR_ACTIONS: Set<SafeEditorAction> = setOf(
        SafeEditorAction.DELETE_LINE,
        SafeEditorAction.DELETE_LINE_FULL,
        SafeEditorAction.DELETE_TO_LINE_START,
        SafeEditorAction.DELETE_TO_LINE_END,
        SafeEditorAction.BACKSPACE,
        SafeEditorAction.DELETE,
        SafeEditorAction.ENTER,
        SafeEditorAction.TAB,
        SafeEditorAction.LEFT,
        SafeEditorAction.MOD_A,
        SafeEditorAction.MOD_C,
        SafeEditorAction.MOD_X,
        SafeEditorAction.MOD_V,
        SafeEditorAction.MOD_Z,
        SafeEditorAction.MOD_SHIFT_Z
    )

    /** Curated editor actions exposed in Android's visual Direct Command creation dialog. */
    val MOBILE_EDITOR_ACTION_PRESETS: List<Pair<SafeEditorAction, String>> = listOf(
        SafeEditorAction.MOD_A to "全选 (Select All)",
        SafeEditorAction.MOD_C to "复制 (Copy)",
        SafeEditorAction.MOD_X to "剪切 (Cut)",
        SafeEditorAction.MOD_V to "粘贴 (Paste)",
        SafeEditorAction.MOD_Z to "撤销 (Undo)",
        SafeEditorAction.DELETE_LINE to "删除当前行",
        SafeEditorAction.DELETE_TO_LINE_START to "删至行首",
        SafeEditorAction.DELETE_TO_LINE_END to "删至行尾"
    )

    /** Curated IME toggle commands exposed in Android's visual Direct Command creation dialog. */
    val MOBILE_IME_TOGGLE_PRESETS: List<Pair<DirectCommandType, String>> = listOf(
        DirectCommandType.TOGGLE_SIMPLIFICATION to "繁简切换",
        DirectCommandType.TOGGLE_SINGLE_CHAR_MODE to "单字模式开关",
        DirectCommandType.TOGGLE_ASCII_PUNCT to "中英标点切换",
        DirectCommandType.OPEN_ASK_AI to "随手问 AI",
        DirectCommandType.OPEN_QUICK_ADD_WORD to "在线录词 (/jc)"
    )

    fun isMobileExecutable(cmd: UserDirectCommand): Boolean {
        return when (cmd.actionType) {
            DirectCommandActionType.TEXT_TEMPLATE -> true
            DirectCommandActionType.IME_TOGGLE -> cmd.imeToggle != null
            DirectCommandActionType.OPEN_URL -> DirectCommandSafety.isSafeHttpUrl(cmd.payload)
            DirectCommandActionType.EDITOR_ACTION -> isEditorActionMobileSupported(cmd)
            DirectCommandActionType.OPEN_LOCAL_PATH,
            DirectCommandActionType.OPEN_SYSTEM_TOOL,
            DirectCommandActionType.LAUNCH_APP -> false
        }
    }

    fun isDesktopOnly(cmd: UserDirectCommand): Boolean = !isMobileExecutable(cmd)

    fun isEditorSequenceMobileSupported(seq: EditorActionSequence): Boolean {
        val preset = seq.matchKnownPreset()
        if (preset != null) return preset in MOBILE_SUPPORTED_EDITOR_ACTIONS
        return seq.steps.all { step ->
            when (step) {
                is EditorActionStep.Text -> true
                is EditorActionStep.Key -> step.action in MOBILE_SUPPORTED_EDITOR_ACTIONS
            }
        }
    }

    private fun isEditorActionMobileSupported(cmd: UserDirectCommand): Boolean {
        val rawPayload = cmd.payload.trim()
        if (rawPayload.isNotEmpty()) {
            val seq = EditorActionSequence.parseOrNull(rawPayload)
            if (seq != null) {
                return isEditorSequenceMobileSupported(seq)
            }
        }
        return cmd.editorAction != null && cmd.editorAction in MOBILE_SUPPORTED_EDITOR_ACTIONS
    }

    fun actionTypeBadge(type: DirectCommandActionType, lang: AppLang): String = when (type) {
        DirectCommandActionType.TEXT_TEMPLATE -> AppStrings.pick(lang, "文本模板", "Template", "文字範本")
        DirectCommandActionType.OPEN_URL -> AppStrings.pick(lang, "网页直达", "Open URL", "網頁直達")
        DirectCommandActionType.IME_TOGGLE -> AppStrings.pick(lang, "输入开关", "IME Toggle", "輸入開關")
        DirectCommandActionType.EDITOR_ACTION -> AppStrings.pick(lang, "编辑动作", "Editor Key", "編輯動作")
        DirectCommandActionType.OPEN_LOCAL_PATH -> AppStrings.pick(lang, "仅桌面·目录", "Desktop Path", "僅桌面·目錄")
        DirectCommandActionType.OPEN_SYSTEM_TOOL -> AppStrings.pick(lang, "仅桌面·工具", "Desktop Tool", "僅桌面·工具")
        DirectCommandActionType.LAUNCH_APP -> AppStrings.pick(lang, "仅桌面·应用", "Desktop App", "僅桌面·應用")
    }

    fun scopeBadge(scope: CommandScope, boundSchemaId: String?, lang: AppLang): String = when (scope) {
        CommandScope.SLASH_GLOBAL -> AppStrings.pick(lang, "全方案 /", "Global /", "全方案 /")
        CommandScope.FLYPY_DIRECT -> AppStrings.pick(lang, "小鹤直通", "Flypy", "小鶴直通")
        CommandScope.SCHEMA_BOUND -> boundSchemaId?.takeIf { it.isNotBlank() }?.let { "方案:$it" }
            ?: AppStrings.pick(lang, "方案专属", "Schema", "方案專屬")
    }
}

/**
 * Safe Android URL launcher for `DirectCommandActionType.OPEN_URL` (`http://` / `https://` only).
 * Falls back cleanly to copying the URL with an actionable hint when OEM ROMs block background
 * activity launches from an IME service (MIUI / OriginOS / MagicOS).
 */
object AndroidDirectCommandUrlLauncher {

    fun openSafeUrl(
        context: Context,
        rawUrl: String,
        onCopyFallback: (String) -> Unit,
        onToast: (String) -> Unit
    ): Boolean {
        val clean = rawUrl.trim()
        if (!DirectCommandSafety.isSafeHttpUrl(clean)) {
            onToast("已拦截不安全链接（仅支持 http:// 或 https://）")
            return false
        }
        val launched = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            onCopyFallback(clean)
            onToast("已复制链接（如需直达浏览器，请在系统设置允许后台弹出界面）")
        }
        return launched
    }
}

data class MobileDirectCommandImportReport(
    val importedCount: Int = 0,
    val skippedDesktopOnlyCount: Int = 0,
    val rejectedCount: Int = 0,
    val importedCodes: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

data class MixedBatchPreview(
    val phraseCount: Int = 0,
    val mobileDirectCount: Int = 0,
    val desktopOnlyDirectCount: Int = 0,
    val skippedLines: Int = 0
) {
    val totalRecognized: Int get() = phraseCount + mobileDirectCount

    fun formatPreview(lang: AppLang): String {
        val recognized = ArrayList<String>(2)
        if (phraseCount > 0) {
            recognized.add(
                AppStrings.pick(lang, "$phraseCount 条常用语", "$phraseCount phrase(s)", "$phraseCount 條常用語")
            )
        }
        if (mobileDirectCount > 0) {
            recognized.add(
                AppStrings.pick(lang, "$mobileDirectCount 条直通车", "$mobileDirectCount direct cmd(s)", "$mobileDirectCount 條直通車")
            )
        }
        val notes = ArrayList<String>(2)
        if (desktopOnlyDirectCount > 0) {
            notes.add(
                AppStrings.pick(
                    lang,
                    "自动跳过 $desktopOnlyDirectCount 条仅桌面命令",
                    "$desktopOnlyDirectCount desktop-only skipped",
                    "自動略過 $desktopOnlyDirectCount 條僅桌面命令"
                )
            )
        }
        if (skippedLines > 0) {
            notes.add(
                AppStrings.pick(
                    lang,
                    "跳过 $skippedLines 行",
                    "$skippedLines skipped",
                    "略過 $skippedLines 行"
                )
            )
        }
        val head = if (recognized.isNotEmpty()) {
            AppStrings.pick(lang, "预览：可识别 ", "Preview: ", "預覽：可識別 ") + recognized.joinToString(" · ")
        } else {
            AppStrings.pick(lang, "预览：未识别到手机端可用条目", "Preview: no mobile-usable items detected", "預覽：未識別到手機端可用條目")
        }
        return if (notes.isEmpty()) head else "$head（${notes.joinToString("，")}）"
    }
}

data class MixedPhraseAndDirectImportReport(
    val snippetResult: BatchSnippetImportResult,
    val directResult: MobileDirectCommandImportReport
) {
    val totalImported: Int get() = snippetResult.addedCount + directResult.importedCount

    fun formatSummary(lang: AppLang): String {
        val parts = ArrayList<String>(4)
        if (snippetResult.addedCount > 0) {
            parts.add(
                AppStrings.pick(
                    lang,
                    "${snippetResult.addedCount} 条常用语",
                    "${snippetResult.addedCount} phrase(s)",
                    "${snippetResult.addedCount} 條常用語"
                )
            )
        }
        if (directResult.importedCount > 0) {
            val previewCodes = directResult.importedCodes.take(3).joinToString("、")
            val codeNote = if (previewCodes.isNotEmpty()) "（$previewCodes）" else ""
            parts.add(
                AppStrings.pick(
                    lang,
                    "${directResult.importedCount} 条直通车$codeNote",
                    "${directResult.importedCount} direct command(s)$codeNote",
                    "${directResult.importedCount} 條直通車$codeNote"
                )
            )
        }
        val notes = ArrayList<String>(2)
        if (directResult.skippedDesktopOnlyCount > 0) {
            notes.add(
                AppStrings.pick(
                    lang,
                    "跳过 ${directResult.skippedDesktopOnlyCount} 条仅桌面命令",
                    "skipped ${directResult.skippedDesktopOnlyCount} desktop-only",
                    "略過 ${directResult.skippedDesktopOnlyCount} 條僅桌面命令"
                )
            )
        }
        val otherSkipped = snippetResult.skippedCount + directResult.rejectedCount
        if (otherSkipped > 0) {
            notes.add(
                AppStrings.pick(
                    lang,
                    "跳过 $otherSkipped 条重复或无效项",
                    "skipped $otherSkipped duplicate/invalid",
                    "略過 $otherSkipped 條重複或無效項"
                )
            )
        }
        return if (parts.isNotEmpty()) {
            val head = AppStrings.pick(lang, "✓ 已导入 ", "✓ Imported ", "✓ 已匯入 ") + parts.joinToString(" + ")
            if (notes.isEmpty()) head else "$head（${notes.joinToString("，")}）"
        } else if (notes.isNotEmpty()) {
            AppStrings.pick(lang, "未新增条目：", "Nothing imported: ", "未新增條目：") + notes.joinToString("，")
        } else {
            AppStrings.pick(lang, "未检测到可导入内容", "Nothing detected to import", "未偵測到可匯入內容")
        }
    }
}

/**
 * Shared mobile importer supporting both dedicated `$cmd(...)` / `$ddcmd(...)` import and smart
 * mixed routing when users paste `$cmd` / `$ddcmd` lines inside Common Phrases batch import.
 */
object AndroidDirectCommandImporter {

    fun containsDirectCommandLine(rawText: String): Boolean {
        return rawText.lineSequence().any { isDirectCommandLine(it) }
    }

    fun isDirectCommandLine(rawLine: String): Boolean {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) return false
        return trimmed.contains("\$ddcmd(", ignoreCase = true) ||
            trimmed.contains("\$cmd(", ignoreCase = true)
    }

    fun importDirectCommands(
        registry: UserDirectCommandRegistry,
        rawText: String,
        defaultScope: CommandScope = CommandScope.SLASH_GLOBAL,
        boundSchemaId: String? = null
    ): MobileDirectCommandImportReport {
        val cleaned = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        var imported = 0
        var desktopOnly = 0
        var rejected = 0
        val codes = ArrayList<String>()
        val warnings = ArrayList<String>()

        for (line in cleaned.split('\n')) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) continue
            when (val res = DdcmdCompatibilityParser.parseLine(trimmed, defaultScope = defaultScope, boundSchemaId = boundSchemaId)) {
                is DdcmdParseResult.Accepted -> {
                    val cmd = res.command
                    if (!AndroidDirectCommandPolicy.isMobileExecutable(cmd)) {
                        desktopOnly++
                        if (warnings.size < 8) {
                            warnings.add("已跳过仅桌面命令：${cmd.label.ifBlank { cmd.code }}")
                        }
                        continue
                    }
                    if (registry.upsert(cmd, persist = false)) {
                        imported++
                        val displayCode = if (cmd.scope == CommandScope.SLASH_GLOBAL) "/${cmd.code}" else cmd.code
                        codes.add(displayCode)
                    } else {
                        rejected++
                    }
                }
                is DdcmdParseResult.Rejected -> {
                    rejected++
                    if (warnings.size < 8) warnings.add(res.reason)
                }
            }
        }
        if (imported > 0) {
            registry.persistToDisk()
        }
        return MobileDirectCommandImportReport(
            importedCount = imported,
            skippedDesktopOnlyCount = desktopOnly,
            rejectedCount = rejected,
            importedCodes = codes,
            warnings = warnings
        )
    }

    fun previewMixedBatch(
        rawText: String,
        defaultScope: CommandScope = CommandScope.SLASH_GLOBAL
    ): MixedBatchPreview {
        if (rawText.isBlank()) return MixedBatchPreview()
        val cleaned = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        val directLines = ArrayList<String>()
        val phraseLines = ArrayList<String>()
        for (line in cleaned.split('\n')) {
            if (isDirectCommandLine(line)) {
                directLines.add(line)
            } else {
                phraseLines.add(line)
            }
        }
        var mobileDirect = 0
        var desktopOnly = 0
        var rejectedDirect = 0
        for (line in directLines) {
            when (val res = DdcmdCompatibilityParser.parseLine(line.trim(), defaultScope = defaultScope)) {
                is DdcmdParseResult.Accepted -> {
                    if (AndroidDirectCommandPolicy.isMobileExecutable(res.command)) {
                        mobileDirect++
                    } else {
                        desktopOnly++
                    }
                }
                is DdcmdParseResult.Rejected -> rejectedDirect++
            }
        }
        val phraseText = phraseLines.joinToString("\n")
        val phraseParsed = if (phraseText.isNotBlank()) {
            PhraseBatchCodec.parseBatchText(phraseText)
        } else {
            null
        }
        return MixedBatchPreview(
            phraseCount = phraseParsed?.items?.size ?: 0,
            mobileDirectCount = mobileDirect,
            desktopOnlyDirectCount = desktopOnly,
            skippedLines = (phraseParsed?.skippedLines ?: 0) + rejectedDirect
        )
    }

    /**
     * Smart router for Android's "Batch Import Common Phrases" dialog:
     * separates `$cmd(...)` / `$ddcmd(...)` lines into [UserDirectCommandRegistry] (mobile-safe subset)
     * while routing regular lines to [SnippetMatcher.batchImportPhrases], so users never see silent
     * "skipped invalid item" errors when pasting `$cmd` rules in the Phrases screen.
     */
    fun importMixedBatch(
        existingSnippets: List<SnippetEntry>,
        registry: UserDirectCommandRegistry,
        rawText: String,
        defaultScope: CommandScope = CommandScope.SLASH_GLOBAL
    ): MixedPhraseAndDirectImportReport {
        val cleaned = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        val directLines = ArrayList<String>()
        val phraseLines = ArrayList<String>()
        for (line in cleaned.split('\n')) {
            if (isDirectCommandLine(line)) {
                directLines.add(line)
            } else {
                phraseLines.add(line)
            }
        }
        val directReport = if (directLines.isNotEmpty()) {
            importDirectCommands(
                registry = registry,
                rawText = directLines.joinToString("\n"),
                defaultScope = defaultScope
            )
        } else {
            MobileDirectCommandImportReport()
        }
        val phraseText = phraseLines.joinToString("\n")
        val snippetResult = if (phraseText.isNotBlank()) {
            SnippetMatcher.batchImportPhrases(existingSnippets, phraseText)
        } else {
            BatchSnippetImportResult(snippets = existingSnippets, addedCount = 0, skippedCount = 0)
        }
        return MixedPhraseAndDirectImportReport(
            snippetResult = snippetResult,
            directResult = directReport
        )
    }
}
