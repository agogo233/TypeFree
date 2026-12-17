package com.typefree.core.ime.enhancer

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.EditorActionSequence
import com.typefree.core.ime.coordinator.EditorActionStep
import com.typefree.core.ime.coordinator.EnhancedCandidate
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.coordinator.SafeSystemTool
import java.util.Locale

sealed interface DdcmdParseResult {
    data class Accepted(val command: UserDirectCommand) : DdcmdParseResult

    data class Rejected(
        val rawLine: String,
        val code: String,
        val label: String,
        val reason: String
    ) : DdcmdParseResult {
        fun toSafeDegradedCandidate(): EnhancedCandidate = EnhancedCandidate(
            displayText = "[非法直通指令已拦截: ${label.ifBlank { code.ifBlank { "未知" } }}]",
            commitText = "",
            codeHint = reason,
            action = CommitAction.PlainText("")
        )
    }
}

/**
 * Safe Duoduo `$ddcmd(command,label)\tcode` compatibility parser.
 *
 * Security invariants:
 * - Unescapes Duoduo character escapes (`\1`->`,`, `\2`->`(`, `\3`->`)`, `\\\`->`\`) first —
 *   NEVER treated as regex capture groups.
 * - `run(http(s)://...)` allows ONLY HTTP(S) and maps `<last.0>`/`<last.1>` to `{{clipboard_or_last}}`
 *   (URL-encoded at expansion time). Rejects `file://`, `javascript:`, `cmd:`, etc.
 * - `run(calc.exe)` / `run(notepad.exe)` map strictly to preset [SafeSystemTool] enums.
 * - Other `run(<local path>)` allow ONLY directories or allowlisted non-executable extensions
 *   (`.txt`, `.yaml`, `.yml`, `.md`, `.json`, `.csv`, `.toml`).
 * - Any executable suffix (`.exe`, `.bat`, `.cmd`, `.ps1`, `.sh`, `.command`, `.app`, ...) or
 *   Shell metacharacter (`;`, `&`, `|`, `` ` ``, `$()`) is unconditionally rejected and safely degraded.
 */
object DdcmdCompatibilityParser {

    private const val DDCMD_PREFIX = "\$ddcmd("
    private const val PANG_CMD_PREFIX = "\$cmd("
    private val RUN_CALL_REGEX = Regex("^run\\((.*)\\)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val KEYBOARD_CALL_REGEX = Regex("^keyboard\\((.*)\\)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val NEWKEY_CALL_REGEX = Regex("^newkey\\(([a-zA-Z0-9_-]{1,32})\\)$", RegexOption.IGNORE_CASE)
    private val FORBIDDEN_CALL_REGEX = Regex("^(cmd|shell|sh|bash|zsh|powershell|pwsh|exec|system|eval|script)\\s*\\(", RegexOption.IGNORE_CASE)
    private val KEYBOARD_TOKEN_REGEX = Regex("<([^<>]+)>")
    private val KEYBOARD_MOD_VK_REGEX = Regex("^(\\d{1,3}(?:\\+\\d{1,3}){0,2})$")

    /**
     * Unescapes Duoduo `$ddcmd` character escapes in a single forward pass:
     * - `\\\` -> `\`
     * - `\1` -> `,`
     * - `\2` -> `(`
     * - `\3` -> `)`
     */
    fun unescapeDdcmd(raw: String): String {
        if (!raw.contains('\\')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\') {
                if (i + 2 < raw.length && raw[i + 1] == '\\' && raw[i + 2] == '\\') {
                    sb.append('\\')
                    i += 3
                    continue
                }
                if (i + 1 < raw.length) {
                    when (raw[i + 1]) {
                        '1' -> {
                            sb.append(',')
                            i += 2
                            continue
                        }
                        '2' -> {
                            sb.append('(')
                            i += 2
                            continue
                        }
                        '3' -> {
                            sb.append(')')
                            i += 2
                            continue
                        }
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    /**
     * Unescapes Duoduo/Pang `$ddcmd` / `$cmd` text-template escapes in a single forward pass
     * (preserving intentional leading/trailing full-width `\u3000` and ASCII spaces):
     * - `\\\` -> `\` (Duoduo 3-backslash literal backslash; protects `\\\n`, `\\\1`)
     * - `\\` -> `\` (standard double-backslash; protects `\\n`, `\\r\n`)
     * - `\r\n`, `\n`, `\r` -> real newline `'\n'`
     * - `\t` -> real tab `'\t'`
     * - `\1` -> `,`, `\2` -> `(`, `\3` -> `)`
     *
     * Kept separate from [unescapeDdcmd] so Windows file paths inside `run(...)` (e.g. `C:\notes\a.txt`)
     * never corrupt `\n` or `\r` into newlines.
     */
    fun unescapeDdcmdTextTemplate(raw: String): String {
        if (!raw.contains('\\')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\') {
                if (i + 2 < raw.length && raw[i + 1] == '\\' && raw[i + 2] == '\\') {
                    sb.append('\\')
                    i += 3
                    continue
                }
                if (i + 1 < raw.length) {
                    when (raw[i + 1]) {
                        '\\' -> {
                            sb.append('\\')
                            i += 2
                            continue
                        }
                        'r' -> {
                            sb.append('\n')
                            if (i + 3 < raw.length && raw[i + 2] == '\\' && raw[i + 3] == 'n') {
                                i += 4
                            } else {
                                i += 2
                            }
                            continue
                        }
                        'n' -> {
                            sb.append('\n')
                            i += 2
                            continue
                        }
                        't' -> {
                            sb.append('\t')
                            i += 2
                            continue
                        }
                        '1' -> {
                            sb.append(',')
                            i += 2
                            continue
                        }
                        '2' -> {
                            sb.append('(')
                            i += 2
                            continue
                        }
                        '3' -> {
                            sb.append(')')
                            i += 2
                            continue
                        }
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    fun isCmdExpression(expr: String): Boolean {
        val t = expr.trim()
        return (t.startsWith(DDCMD_PREFIX, ignoreCase = true) || t.startsWith(PANG_CMD_PREFIX, ignoreCase = true)) &&
            t.endsWith(")")
    }

    /**
     * Detects whether a user's Add-Word input (`rawWord`, optional `rawCode`) is a Duoduo/Pang
     * `$cmd(...)` or `$ddcmd(...)` directive — either pasted as a full tab-separated line
     * (`$cmd(...)\tjysi`) into the word box, or split across word + code fields.
     *
     * Returns `null` when the input is an ordinary word/phrase (not a `$cmd`/`$ddcmd` expression).
     */
    fun tryParseCmdPhraseInput(
        rawWord: String,
        rawCode: String = "",
        defaultScope: CommandScope = CommandScope.SCHEMA_BOUND,
        boundSchemaId: String? = null
    ): DdcmdParseResult? {
        val trimmedWord = rawWord.trim().removePrefix("\uFEFF")
        val trimmedCode = rawCode.trim()
        if (trimmedWord.isEmpty()) return null

        val parts = if (trimmedWord.contains('\t')) {
            trimmedWord.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }

        val (cmdExpr, resolvedCode) = when {
            parts.size >= 2 && isCmdExpression(parts[0]) ->
                parts[0] to trimmedCode.ifEmpty { parts[1] }
            parts.size >= 2 && isCmdExpression(parts[1]) ->
                parts[1] to trimmedCode.ifEmpty { parts[0] }
            isCmdExpression(trimmedWord) ->
                trimmedWord to trimmedCode
            else -> return null
        }

        if (resolvedCode.isEmpty()) {
            return DdcmdParseResult.Rejected(
                rawLine = rawWord,
                code = "",
                label = "",
                reason = "请为 \$cmd / \$ddcmd 规则填写触发编码（或用 Tab 分隔附带编码，例如：\$cmd(...)\\tjysi）"
            )
        }
        return parseLine(
            rawLine = "$cmdExpr\t$resolvedCode",
            defaultScope = defaultScope,
            boundSchemaId = boundSchemaId
        )
    }

    fun parseLines(
        lines: Sequence<String>,
        defaultScope: CommandScope = CommandScope.SLASH_GLOBAL,
        boundSchemaId: String? = null
    ): List<DdcmdParseResult> {
        val out = ArrayList<DdcmdParseResult>()
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("--")) continue
            if (!trimmed.contains(DDCMD_PREFIX, ignoreCase = true) &&
                !trimmed.contains(PANG_CMD_PREFIX, ignoreCase = true)
            ) {
                continue
            }
            // Skip 5-segment Pang context-trigger lines (`prefix&$cmd(...)&code&1&1` or `prefix#$cmd(...)#code#1#1`)
            if (!trimmed.contains('\t') && (trimmed.contains('&') || trimmed.contains('#'))) {
                continue
            }
            out.add(parseLine(rawLine, defaultScope = defaultScope, boundSchemaId = boundSchemaId))
        }
        return out
    }

    fun parseLine(
        rawLine: String,
        defaultScope: CommandScope = CommandScope.SLASH_GLOBAL,
        boundSchemaId: String? = null
    ): DdcmdParseResult {
        val trimmed = rawLine.trim().removePrefix("\uFEFF")
        val parts = trimmed.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
        val (ddcmdExpr, rawCode) = when {
            parts.size >= 2 && isCmdExpression(parts[0]) -> parts[0] to parts[1]
            parts.size >= 2 && isCmdExpression(parts[1]) -> parts[1] to parts[0]
            else -> return DdcmdParseResult.Rejected(
                rawLine = rawLine,
                code = parts.getOrNull(1).orEmpty(),
                label = "",
                reason = "不符合 \$ddcmd(命令串,说明)\\t编码 语法"
            )
        }

        val cleanCode = UserDirectCommandRegistry.normalizeCode(rawCode)
        if (cleanCode.isEmpty()) {
            return DdcmdParseResult.Rejected(
                rawLine = rawLine,
                code = rawCode,
                label = "",
                reason = "直通编码为空"
            )
        }

        val (rawCommand, rawLabel) = splitDdcmdArguments(ddcmdExpr) ?: return DdcmdParseResult.Rejected(
            rawLine = rawLine,
            code = cleanCode,
            label = "",
            reason = "无法解析 \$ddcmd(...) 参数括号"
        )

        val commandBody = unescapeDdcmd(rawCommand).trim()
        val label = unescapeDdcmd(rawLabel).trim()

        if (commandBody.isEmpty()) {
            return DdcmdParseResult.Rejected(rawLine, cleanCode, label, "命令串为空")
        }

        if (FORBIDDEN_CALL_REGEX.containsMatchIn(commandBody)) {
            return DdcmdParseResult.Rejected(rawLine, cleanCode, label, "禁止执行系统 Shell/脚本指令")
        }

        val runMatch = RUN_CALL_REGEX.matchEntire(commandBody)
        if (runMatch != null) {
            val target = runMatch.groupValues[1].trim()
            return translateRunCommand(
                rawLine = rawLine,
                code = cleanCode,
                label = label,
                target = target,
                scope = defaultScope,
                boundSchemaId = boundSchemaId
            )
        }

        val newKeyMatch = NEWKEY_CALL_REGEX.matchEntire(commandBody)
        if (newKeyMatch != null) {
            val targetCode = newKeyMatch.groupValues[1].trim().lowercase(Locale.ROOT)
            val effectiveBound = if (defaultScope == CommandScope.SCHEMA_BOUND) boundSchemaId else null
            return DdcmdParseResult.Accepted(
                UserDirectCommand(
                    code = cleanCode,
                    label = label.ifBlank { "双检 ($targetCode)" },
                    scope = defaultScope,
                    actionType = DirectCommandActionType.IME_TOGGLE,
                    payload = targetCode,
                    boundSchemaId = effectiveBound,
                    imeToggle = DirectCommandType.TRIGGER_DUAL_LOOKUP
                )
            )
        }

        val keyboardMatch = KEYBOARD_CALL_REGEX.matchEntire(commandBody)
        if (keyboardMatch != null) {
            val keySpec = keyboardMatch.groupValues[1].trim()
            return translateKeyboardCommand(
                rawLine = rawLine,
                code = cleanCode,
                label = label,
                keySpec = keySpec,
                scope = defaultScope,
                boundSchemaId = boundSchemaId
            )
        }

        // Reject shell injection even inside bare template expressions if suspicious executable/command injection appears
        if (DirectCommandSafety.containsShellMeta(commandBody) &&
            (commandBody.contains("rm ") || commandBody.contains("sh ") || commandBody.contains("cmd") || commandBody.contains("$(") || commandBody.contains('`'))
        ) {
            return DdcmdParseResult.Rejected(rawLine, cleanCode, label, "文本模板包含危险 Shell 元字符")
        }

        // Preserve intentional leading/trailing spaces (both `\u3000` and ASCII spaces) and
        // unescape literal `\r\n` / `\n` / `\t` for multi-line text templates (`$cmd(　　静夜思\r\n...,『静夜思』)`).
        val templateBody = unescapeDdcmdTextTemplate(rawCommand)
        val translatedTemplate = translateDuoduoTemplateMacros(templateBody)
        val cmd = UserDirectCommand(
            code = cleanCode,
            label = label.ifBlank { translatedTemplate.trim() },
            scope = defaultScope,
            actionType = DirectCommandActionType.TEXT_TEMPLATE,
            payload = translatedTemplate,
            boundSchemaId = if (defaultScope == CommandScope.SCHEMA_BOUND) boundSchemaId else null
        )
        return DdcmdParseResult.Accepted(cmd)
    }

    private fun translateRunCommand(
        rawLine: String,
        code: String,
        label: String,
        target: String,
        scope: CommandScope,
        boundSchemaId: String?
    ): DdcmdParseResult {
        if (target.isEmpty()) {
            return DdcmdParseResult.Rejected(rawLine, code, label, "run() 参数为空")
        }

        // Strip matching outer quotes if present (e.g. run("C:\Notes\a.txt"))
        val unquoted = if (target.length >= 2 &&
            ((target.startsWith('"') && target.endsWith('"')) || (target.startsWith('\'') && target.endsWith('\'')))
        ) {
            target.substring(1, target.length - 1).trim()
        } else {
            target
        }

        val effectiveBoundSchema = if (scope == CommandScope.SCHEMA_BOUND) boundSchemaId else null

        // 1. Preset system tools (`calc.exe` / `notepad.exe`) — MUST NOT contain any shell metacharacters!
        if (!DirectCommandSafety.containsShellMeta(unquoted)) {
            val leafLower = unquoted.substringAfterLast('/').substringAfterLast('\\').lowercase(Locale.ROOT)
            val isBareOrSystemCalc = leafLower == "calc.exe" || leafLower == "calc"
            val isBareOrSystemNotepad = leafLower == "notepad.exe" || leafLower == "notepad"
            if (isBareOrSystemCalc && isSafeSystemToolSpec(unquoted, leafLower)) {
                return DdcmdParseResult.Accepted(
                    UserDirectCommand(
                        code = code,
                        label = label.ifBlank { "计算器" },
                        scope = scope,
                        actionType = DirectCommandActionType.OPEN_SYSTEM_TOOL,
                        boundSchemaId = effectiveBoundSchema,
                        systemTool = SafeSystemTool.CALCULATOR
                    )
                )
            }
            if (isBareOrSystemNotepad && isSafeSystemToolSpec(unquoted, leafLower)) {
                return DdcmdParseResult.Accepted(
                    UserDirectCommand(
                        code = code,
                        label = label.ifBlank { "文本编辑器" },
                        scope = scope,
                        actionType = DirectCommandActionType.OPEN_SYSTEM_TOOL,
                        boundSchemaId = effectiveBoundSchema,
                        systemTool = SafeSystemTool.TEXT_EDITOR
                    )
                )
            }
        }

        // 2. HTTP(S) URLs with `<last.0>` / `<last.1>` -> `{{clipboard_or_last}}`
        val lower = unquoted.lowercase(Locale.ROOT)
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            val urlWithPlaceholders = unquoted
                .replace("<last.0>", "{{clipboard_or_last}}", ignoreCase = true)
                .replace("<last.1>", "{{clipboard_or_last}}", ignoreCase = true)
                .replace("<clipboard>", "{{clipboard}}", ignoreCase = true)
            if (!DirectCommandSafety.isSafeHttpUrl(urlWithPlaceholders)) {
                return DdcmdParseResult.Rejected(rawLine, code, label, "URL 包含不安全字符或格式非法")
            }
            return DdcmdParseResult.Accepted(
                UserDirectCommand(
                    code = code,
                    label = label.ifBlank { urlWithPlaceholders },
                    scope = scope,
                    actionType = DirectCommandActionType.OPEN_URL,
                    payload = urlWithPlaceholders,
                    boundSchemaId = effectiveBoundSchema
                )
            )
        }

        // Explicitly reject non-HTTP(S) URI schemes (`file://`, `javascript:`, `cmd:`, `data:`, etc.)
        if (lower.startsWith("file:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("cmd:") ||
            lower.startsWith("data:") ||
            lower.startsWith("vbscript:") ||
            unquoted.contains("://")
        ) {
            return DdcmdParseResult.Rejected(rawLine, code, label, "拒绝非 HTTP(S) 协议: ${unquoted.substringBefore(':')}")
        }

        // 3. Local paths — strictly allowlist directories or safe non-executable extensions
        val rejectReason = DirectCommandSafety.validateLocalPathReason(unquoted)
        if (rejectReason != null) {
            return DdcmdParseResult.Rejected(rawLine, code, label, rejectReason)
        }

        return DdcmdParseResult.Accepted(
            UserDirectCommand(
                code = code,
                label = label.ifBlank { unquoted },
                scope = scope,
                actionType = DirectCommandActionType.OPEN_LOCAL_PATH,
                payload = unquoted,
                boundSchemaId = effectiveBoundSchema
            )
        )
    }

    private fun isSafeSystemToolSpec(rawTarget: String, leafLower: String): Boolean {
        val norm = rawTarget.trim().lowercase(Locale.ROOT)
        if (norm == leafLower) return true
        // Allow canonical Windows System32 path (no extra args or spaces)
        return !norm.any { it.isWhitespace() } &&
            (norm.endsWith("\\system32\\$leafLower") || norm.endsWith("/system32/$leafLower"))
    }

    private fun translateKeyboardCommand(
        rawLine: String,
        code: String,
        label: String,
        keySpec: String,
        scope: CommandScope,
        boundSchemaId: String?
    ): DdcmdParseResult {
        if (DirectCommandSafety.containsShellMeta(keySpec)) {
            return DdcmdParseResult.Rejected(rawLine, code, label, "keyboard() 包含禁止的 Shell 元字符")
        }
        val cleanSpec = keySpec.trim()
        if (cleanSpec.isEmpty()) {
            return DdcmdParseResult.Rejected(rawLine, code, label, "keyboard() 按键序列为空")
        }

        // Verify the entire spec consists exclusively of `<...>` tokens (with optional whitespace between tokens)
        val matches = KEYBOARD_TOKEN_REGEX.findAll(cleanSpec).toList()
        val reconstructed = matches.joinToString("") { it.value }
        val stripped = cleanSpec.filterNot { it.isWhitespace() }
        if (matches.isEmpty() || reconstructed != stripped) {
            return DdcmdParseResult.Rejected(rawLine, code, label, "不支持的 keyboard() 按键序列: $keySpec")
        }

        val steps = ArrayList<EditorActionStep>(matches.size)
        for (tok in matches) {
            val inner = tok.groupValues[1].trim()
            if (!KEYBOARD_MOD_VK_REGEX.matches(inner)) {
                return DdcmdParseResult.Rejected(rawLine, code, label, "无效的虚拟键码组合: <$inner>")
            }
            val nums = inner.split('+').mapNotNull { it.toIntOrNull() }
            if (nums.isEmpty()) {
                return DdcmdParseResult.Rejected(rawLine, code, label, "无效的虚拟键码: <$inner>")
            }
            val mappedAction = mapDuoduoVkCombo(nums)
                ?: return DdcmdParseResult.Rejected(rawLine, code, label, "键码 <$inner> 不在安全编辑动作白名单中")
            steps.add(EditorActionStep.Key(mappedAction))
            if (steps.size > EditorActionSequence.MAX_STEPS) {
                return DdcmdParseResult.Rejected(rawLine, code, label, "keyboard() 步数超过安全上限 (${EditorActionSequence.MAX_STEPS})")
            }
        }

        val seq = EditorActionSequence(steps)
        val matchedPreset = seq.matchKnownPreset()
        val effectiveBound = if (scope == CommandScope.SCHEMA_BOUND) boundSchemaId else null
        return if (matchedPreset != null) {
            DdcmdParseResult.Accepted(
                UserDirectCommand(
                    code = code,
                    label = label.ifBlank { EditorActionSequence.presetDisplayLabel(matchedPreset) },
                    scope = scope,
                    actionType = DirectCommandActionType.EDITOR_ACTION,
                    boundSchemaId = effectiveBound,
                    editorAction = matchedPreset
                )
            )
        } else {
            DdcmdParseResult.Accepted(
                UserDirectCommand(
                    code = code,
                    label = label.ifBlank { seq.formatCompactLabel() },
                    scope = scope,
                    actionType = DirectCommandActionType.EDITOR_ACTION,
                    payload = seq.toCanonicalDsl(),
                    boundSchemaId = effectiveBound,
                    editorAction = null
                )
            )
        }
    }

    /**
     * Maps Duoduo Windows VK sequences (`<vk>`, `<16+vk>` Shift, `<17+vk>` Ctrl -> Mod, `<17+16+vk>`)
     * strictly into the allowlisted cross-platform [SafeEditorAction] primitives.
     * Alt (18), Win (91/92), and destructive chords (Ctrl+Q/W, Alt+F4, etc.) are always rejected.
     */
    private fun mapDuoduoVkCombo(vks: List<Int>): SafeEditorAction? {
        if (vks.size == 1) {
            return SafeEditorAction.fromVirtualKey(vks[0])
        }
        val mainVk = vks.last()
        val mods = vks.dropLast(1).toSet()
        // Allow only Shift (16) and Ctrl (17 -> cross-platform Mod); reject Alt (18), Win (91/92), etc.
        if (mods.any { it != 16 && it != 17 }) return null
        val hasShift = 16 in mods
        val hasCtrl = 17 in mods
        return when {
            hasShift && !hasCtrl -> when (mainVk) {
                36 -> SafeEditorAction.SELECT_LINE_HOME // Shift+Home
                35 -> SafeEditorAction.SELECT_LINE_END  // Shift+End
                9 -> SafeEditorAction.SHIFT_TAB         // Shift+Tab
                else -> null
            }
            hasCtrl && !hasShift -> when (mainVk) {
                37 -> SafeEditorAction.WORD_LEFT        // Ctrl+Left
                39 -> SafeEditorAction.WORD_RIGHT       // Ctrl+Right
                36 -> SafeEditorAction.DOC_HOME         // Ctrl+Home
                35 -> SafeEditorAction.DOC_END          // Ctrl+End
                65 -> SafeEditorAction.MOD_A            // Ctrl+A
                67 -> SafeEditorAction.MOD_C            // Ctrl+C
                88 -> SafeEditorAction.MOD_X            // Ctrl+X
                86 -> SafeEditorAction.MOD_V            // Ctrl+V
                90 -> SafeEditorAction.MOD_Z            // Ctrl+Z
                89 -> SafeEditorAction.MOD_SHIFT_Z      // Ctrl+Y (Redo)
                83 -> SafeEditorAction.MOD_S            // Ctrl+S
                70 -> SafeEditorAction.MOD_F            // Ctrl+F
                else -> null
            }
            hasCtrl && hasShift -> when (mainVk) {
                37 -> SafeEditorAction.SELECT_WORD_LEFT  // Ctrl+Shift+Left
                39 -> SafeEditorAction.SELECT_WORD_RIGHT // Ctrl+Shift+Right
                90 -> SafeEditorAction.MOD_SHIFT_Z       // Ctrl+Shift+Z (Redo)
                else -> null
            }
            else -> null
        }
    }

    fun translateDuoduoTemplateMacros(raw: String): String {
        var out = raw
        out = out.replace("<date.yyyy-MM-dd>", "{{date}}", ignoreCase = true)
        out = out.replace("<date.yyyy>", "{{date_yyyy}}", ignoreCase = true)
        out = out.replace("<date.MM>", "{{date_MM}}")
        out = out.replace("<date.mm>", "{{date_MM}}")
        out = out.replace("<date.dd>", "{{date_dd}}", ignoreCase = true)
        out = out.replace("<date.cn>", "{{date_cn}}", ignoreCase = true)
        out = out.replace("<date>", "{{date}}", ignoreCase = true)
        out = out.replace("<time.hh>", "{{time_hh}}", ignoreCase = true)
        out = out.replace("<time.mm>", "{{time_mm}}", ignoreCase = true)
        out = out.replace("<time.ss>", "{{time_ss}}", ignoreCase = true)
        out = out.replace("<time>", "{{time}}", ignoreCase = true)
        out = out.replace("<last.0>", "{{clipboard_or_last}}", ignoreCase = true)
        out = out.replace("<last.1>", "{{last}}", ignoreCase = true)
        out = out.replace("<clipboard>", "{{clipboard}}", ignoreCase = true)
        return out
    }

    /**
     * Splits `$ddcmd(rawCommand,rawLabel)` or Pang `$cmd(rawCommand,rawLabel)` balancing nested
     * parentheses. Uses the LAST top-level (`depth == 0`) comma so unescaped English commas inside
     * long medical/prose text bodies in `$cmd(body, label)` never prematurely split the body.
     */
    fun splitDdcmdArguments(expr: String): Pair<String, String>? {
        val trimmed = expr.trim()
        val prefixLen = when {
            trimmed.startsWith(DDCMD_PREFIX, ignoreCase = true) -> DDCMD_PREFIX.length
            trimmed.startsWith(PANG_CMD_PREFIX, ignoreCase = true) -> PANG_CMD_PREFIX.length
            else -> return null
        }
        if (!trimmed.endsWith(")")) return null
        val inner = trimmed.substring(prefixLen, trimmed.length - 1)
        var depth = 0
        var splitIdx = -1
        for (i in inner.indices) {
            when (inner[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                ',' -> if (depth == 0) {
                    splitIdx = i
                }
            }
        }
        return if (splitIdx >= 0) {
            inner.substring(0, splitIdx) to inner.substring(splitIdx + 1)
        } else {
            inner to ""
        }
    }
}
