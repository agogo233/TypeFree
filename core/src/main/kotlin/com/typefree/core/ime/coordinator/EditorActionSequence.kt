package com.typefree.core.ime.coordinator

import java.util.Locale

/**
 * Single atomic execution step inside a cross-platform safe [EditorActionSequence].
 *
 * Security invariants:
 * - [Key] only accepts non-composite, strictly allowlisted [SafeEditorAction] primitives.
 * - [Text] only accepts bounded literal strings (no NUL or unsafe control characters).
 */
sealed interface EditorActionStep {
    data class Key(val action: SafeEditorAction) : EditorActionStep
    data class Text(val text: String) : EditorActionStep
}

sealed interface EditorActionParseResult {
    data class Valid(val sequence: EditorActionSequence) : EditorActionParseResult
    data class Invalid(val reason: String) : EditorActionParseResult
}

/**
 * Validated, bounded cross-platform sequence of safe editor key primitives and optional text steps.
 *
 * Human-readable DSL examples:
 * - `LineEnd > SelectLineHome > Backspace`
 * - `Mod+X > Text("「") > Mod+V > Text("」")`
 * - `LineHome > Enter > Up`
 * - `Left*3`
 *
 * Wire protocol for native platform bridges (`AccessibilityBridge.swift` & `WindowsPlatformBridge.cs`):
 * - Single primitive key: raw enum name (e.g. `"END"`, `"MOD_Z"`) for 100% legacy compatibility.
 * - Multi-step or text-containing sequence: `"SEQ:"` + compact JSON array of `{"k":"..."}` / `{"t":"..."}`.
 */
data class EditorActionSequence(
    val steps: List<EditorActionStep>
) {
    init {
        require(steps.isNotEmpty()) { "EditorActionSequence steps cannot be empty" }
        require(steps.size <= MAX_STEPS) { "EditorActionSequence exceeds max steps ($MAX_STEPS)" }
    }

    fun toCanonicalDsl(): String = steps.joinToString(" > ") { step ->
        when (step) {
            is EditorActionStep.Key -> canonicalToken(step.action)
            is EditorActionStep.Text -> "Text(\"${escapeQuoted(step.text)}\")"
        }
    }

    /**
     * Produces the exact wire target string consumed by macOS `tf_send_safe_editor_action`
     * and Windows `WindowsPlatformBridge.TryDispatchSafeEditorAction`.
     */
    fun toWireProtocol(): String {
        if (steps.size == 1) {
            val only = steps[0]
            if (only is EditorActionStep.Key && !only.action.isCompositePreset) {
                return only.action.name
            }
        }
        val sb = StringBuilder(steps.size * 16 + 8)
        sb.append(WIRE_PREFIX).append('[')
        steps.forEachIndexed { idx, step ->
            if (idx > 0) sb.append(',')
            when (step) {
                is EditorActionStep.Key -> sb.append("{\"k\":\"").append(step.action.name).append("\"}")
                is EditorActionStep.Text -> sb.append("{\"t\":\"").append(escapeJsonString(step.text)).append("\"}")
            }
        }
        sb.append(']')
        return sb.toString()
    }

    fun formatWindowsPreview(): String = steps.joinToString(" → ") { step ->
        when (step) {
            is EditorActionStep.Key -> windowsKeyLabel(step.action)
            is EditorActionStep.Text -> "输入「${compactPreviewText(step.text)}」"
        }
    }

    fun formatMacPreview(): String = steps.joinToString(" → ") { step ->
        when (step) {
            is EditorActionStep.Key -> macKeyLabel(step.action)
            is EditorActionStep.Text -> "输入「${compactPreviewText(step.text)}」"
        }
    }

    fun formatCompactLabel(): String {
        matchKnownPreset()?.let { return presetDisplayLabel(it) }
        return steps.joinToString(" → ") { step ->
            when (step) {
                is EditorActionStep.Key -> shortChineseStepLabel(step.action)
                is EditorActionStep.Text -> "「${compactPreviewText(step.text)}」"
            }
        }
    }

    /**
     * Returns the matching [SafeEditorAction] enum if this sequence equals a single primitive
     * or a canonical high-level preset (e.g. `DELETE_LINE`, `DELETE_LINE_FULL`, `COPY_LINE`).
     */
    fun matchKnownPreset(): SafeEditorAction? {
        if (steps.size == 1) {
            val only = steps[0]
            if (only is EditorActionStep.Key) return only.action
        }
        if (steps.any { it is EditorActionStep.Text }) return null
        val keys = steps.map { (it as EditorActionStep.Key).action }
        return when (keys) {
            listOf(SafeEditorAction.END, SafeEditorAction.SELECT_LINE_HOME, SafeEditorAction.BACKSPACE),
            listOf(SafeEditorAction.HOME, SafeEditorAction.SELECT_LINE_END, SafeEditorAction.BACKSPACE),
            listOf(SafeEditorAction.END, SafeEditorAction.SELECT_LINE_HOME, SafeEditorAction.DELETE),
            listOf(SafeEditorAction.HOME, SafeEditorAction.SELECT_LINE_END, SafeEditorAction.DELETE) ->
                SafeEditorAction.DELETE_LINE

            listOf(SafeEditorAction.END, SafeEditorAction.SELECT_LINE_HOME, SafeEditorAction.BACKSPACE, SafeEditorAction.BACKSPACE),
            listOf(SafeEditorAction.HOME, SafeEditorAction.SELECT_LINE_END, SafeEditorAction.BACKSPACE, SafeEditorAction.BACKSPACE) ->
                SafeEditorAction.DELETE_LINE_FULL

            listOf(SafeEditorAction.SELECT_LINE_HOME, SafeEditorAction.BACKSPACE),
            listOf(SafeEditorAction.SELECT_LINE_HOME, SafeEditorAction.DELETE) ->
                SafeEditorAction.DELETE_TO_LINE_START

            listOf(SafeEditorAction.SELECT_LINE_END, SafeEditorAction.BACKSPACE),
            listOf(SafeEditorAction.SELECT_LINE_END, SafeEditorAction.DELETE) ->
                SafeEditorAction.DELETE_TO_LINE_END

            listOf(SafeEditorAction.END, SafeEditorAction.SELECT_LINE_HOME),
            listOf(SafeEditorAction.HOME, SafeEditorAction.SELECT_LINE_END) ->
                SafeEditorAction.SELECT_LINE

            listOf(SafeEditorAction.END, SafeEditorAction.SELECT_LINE_HOME, SafeEditorAction.MOD_C, SafeEditorAction.END),
            listOf(SafeEditorAction.HOME, SafeEditorAction.SELECT_LINE_END, SafeEditorAction.MOD_C, SafeEditorAction.END) ->
                SafeEditorAction.COPY_LINE

            listOf(SafeEditorAction.HOME, SafeEditorAction.ENTER, SafeEditorAction.UP) ->
                SafeEditorAction.INSERT_LINE_ABOVE

            listOf(SafeEditorAction.END, SafeEditorAction.ENTER) ->
                SafeEditorAction.INSERT_LINE_BELOW

            else -> null
        }
    }

    fun expandTextTemplates(transform: (String) -> String): EditorActionSequence {
        if (steps.none { it is EditorActionStep.Text }) return this
        val mapped = ArrayList<EditorActionStep>(steps.size)
        for (step in steps) {
            when (step) {
                is EditorActionStep.Key -> mapped.add(step)
                is EditorActionStep.Text -> {
                    val out = transform(step.text).take(MAX_TEXT_STEP_LENGTH)
                    if (out.isNotEmpty() && isSafeLiteralText(out)) {
                        mapped.add(EditorActionStep.Text(out))
                    }
                }
            }
        }
        return if (mapped.isEmpty()) this else EditorActionSequence(mapped)
    }

    companion object {
        const val MAX_STEPS = 12
        const val MAX_TEXT_STEP_LENGTH = 256
        const val WIRE_PREFIX = "SEQ:"

        private val REPEAT_SUFFIX_REGEX = Regex("""^([A-Za-z0-9_+\-]+)\s*\*\s*(\d{1,2})$""")

        fun fromAction(action: SafeEditorAction): EditorActionSequence =
            EditorActionSequence(expandAtomicSteps(action))

        fun expandAtomicSteps(action: SafeEditorAction): List<EditorActionStep.Key> = when (action) {
            SafeEditorAction.DELETE_LINE -> listOf(
                EditorActionStep.Key(SafeEditorAction.END),
                EditorActionStep.Key(SafeEditorAction.SELECT_LINE_HOME),
                EditorActionStep.Key(SafeEditorAction.BACKSPACE)
            )
            SafeEditorAction.DELETE_LINE_FULL -> listOf(
                EditorActionStep.Key(SafeEditorAction.END),
                EditorActionStep.Key(SafeEditorAction.SELECT_LINE_HOME),
                EditorActionStep.Key(SafeEditorAction.BACKSPACE),
                EditorActionStep.Key(SafeEditorAction.BACKSPACE)
            )
            SafeEditorAction.DELETE_TO_LINE_START -> listOf(
                EditorActionStep.Key(SafeEditorAction.SELECT_LINE_HOME),
                EditorActionStep.Key(SafeEditorAction.BACKSPACE)
            )
            SafeEditorAction.DELETE_TO_LINE_END -> listOf(
                EditorActionStep.Key(SafeEditorAction.SELECT_LINE_END),
                EditorActionStep.Key(SafeEditorAction.BACKSPACE)
            )
            SafeEditorAction.SELECT_LINE -> listOf(
                EditorActionStep.Key(SafeEditorAction.END),
                EditorActionStep.Key(SafeEditorAction.SELECT_LINE_HOME)
            )
            SafeEditorAction.COPY_LINE -> listOf(
                EditorActionStep.Key(SafeEditorAction.END),
                EditorActionStep.Key(SafeEditorAction.SELECT_LINE_HOME),
                EditorActionStep.Key(SafeEditorAction.MOD_C),
                EditorActionStep.Key(SafeEditorAction.END)
            )
            SafeEditorAction.INSERT_LINE_ABOVE -> listOf(
                EditorActionStep.Key(SafeEditorAction.HOME),
                EditorActionStep.Key(SafeEditorAction.ENTER),
                EditorActionStep.Key(SafeEditorAction.UP)
            )
            SafeEditorAction.INSERT_LINE_BELOW -> listOf(
                EditorActionStep.Key(SafeEditorAction.END),
                EditorActionStep.Key(SafeEditorAction.ENTER)
            )
            else -> listOf(EditorActionStep.Key(action))
        }

        fun parseOrNull(raw: String?): EditorActionSequence? =
            (parseResult(raw.orEmpty()) as? EditorActionParseResult.Valid)?.sequence

        fun parseResult(raw: String): EditorActionParseResult {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                return EditorActionParseResult.Invalid("动作序列不能为空")
            }
            val rawTokens = splitStepsOutsideQuotes(trimmed)
                ?: return EditorActionParseResult.Invalid("文本引号未闭合，请检查 Text(\"...\") 格式")
            if (rawTokens.isEmpty()) {
                return EditorActionParseResult.Invalid("动作序列不能为空")
            }

            val expanded = ArrayList<EditorActionStep>(rawTokens.size)
            for (rawTok in rawTokens) {
                val token = rawTok.trim()
                if (token.isEmpty()) continue
                if (token.startsWith("Text(", ignoreCase = true) && token.endsWith(")")) {
                    val inner = token.substring(token.indexOf('(') + 1, token.length - 1).trim()
                    val literal = parseQuotedLiteral(inner)
                        ?: return EditorActionParseResult.Invalid("Text(...) 必须使用双引号或单引号包裹文本，如 Text(\"「\")")
                    if (literal.isEmpty()) {
                        return EditorActionParseResult.Invalid("Text(...) 内容不能为空")
                    }
                    if (literal.length > MAX_TEXT_STEP_LENGTH) {
                        return EditorActionParseResult.Invalid("单步 Text(...) 长度不能超过 $MAX_TEXT_STEP_LENGTH 个字符")
                    }
                    if (!isSafeLiteralText(literal)) {
                        return EditorActionParseResult.Invalid("Text(...) 包含不允许的控制字符")
                    }
                    expanded.add(EditorActionStep.Text(literal))
                    if (expanded.size > MAX_STEPS) {
                        return EditorActionParseResult.Invalid("动作序列展开后最多允许 $MAX_STEPS 步")
                    }
                    continue
                }

                val repeatMatch = REPEAT_SUFFIX_REGEX.matchEntire(token)
                val keyName = repeatMatch?.groupValues?.get(1) ?: token
                val repeatCount = repeatMatch?.groupValues?.get(2)?.toIntOrNull() ?: 1
                if (repeatCount !in 1..MAX_STEPS) {
                    return EditorActionParseResult.Invalid("重复次数必须在 1~$MAX_STEPS 之间: $token")
                }

                val action = resolveAlias(keyName)
                    ?: return EditorActionParseResult.Invalid("不支持或不在安全白名单内的按键: $keyName")
                val atomic = expandAtomicSteps(action)
                repeat(repeatCount) {
                    for (step in atomic) {
                        expanded.add(step)
                        if (expanded.size > MAX_STEPS) {
                            return EditorActionParseResult.Invalid("动作序列展开后最多允许 $MAX_STEPS 步")
                        }
                    }
                }
            }

            if (expanded.isEmpty()) {
                return EditorActionParseResult.Invalid("动作序列不能为空")
            }
            return EditorActionParseResult.Valid(EditorActionSequence(expanded))
        }

        fun resolveAlias(rawToken: String): SafeEditorAction? {
            val cleaned = rawToken.trim()
            if (cleaned.isEmpty()) return null
            // Direct enum match first (case-insensitive)
            SafeEditorAction.entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }?.let { return it }
            val key = cleaned.lowercase(Locale.ROOT)
                .replace(" ", "")
                .replace("_", "")
                .replace("-", "")
            return when (key) {
                "bs", "bksp", "backspace" -> SafeEditorAction.BACKSPACE
                "del", "delete", "forwarddelete" -> SafeEditorAction.DELETE
                "tab" -> SafeEditorAction.TAB
                "shifttab", "shift+tab" -> SafeEditorAction.SHIFT_TAB
                "enter", "return", "ret" -> SafeEditorAction.ENTER
                "esc", "escape" -> SafeEditorAction.ESCAPE
                "home", "linehome", "linestart" -> SafeEditorAction.HOME
                "end", "lineend" -> SafeEditorAction.END
                "left", "leftarrow" -> SafeEditorAction.LEFT
                "right", "rightarrow" -> SafeEditorAction.RIGHT
                "up", "uparrow" -> SafeEditorAction.UP
                "down", "downarrow" -> SafeEditorAction.DOWN
                "selectlinehome", "sellinehome", "selectlinestart", "shift+home", "shift+linehome" ->
                    SafeEditorAction.SELECT_LINE_HOME
                "selectlineend", "sellineend", "shift+end", "shift+lineend" ->
                    SafeEditorAction.SELECT_LINE_END
                "wordleft", "prevword" -> SafeEditorAction.WORD_LEFT
                "wordright", "nextword" -> SafeEditorAction.WORD_RIGHT
                "selectwordleft", "selwordleft" -> SafeEditorAction.SELECT_WORD_LEFT
                "selectwordright", "selwordright" -> SafeEditorAction.SELECT_WORD_RIGHT
                "dochome", "docstart", "top" -> SafeEditorAction.DOC_HOME
                "docend", "bottom" -> SafeEditorAction.DOC_END
                "mod+a", "ctrl+a", "cmd+a", "selectall" -> SafeEditorAction.MOD_A
                "mod+c", "ctrl+c", "cmd+c", "copy" -> SafeEditorAction.MOD_C
                "mod+x", "ctrl+x", "cmd+x", "cut" -> SafeEditorAction.MOD_X
                "mod+v", "ctrl+v", "cmd+v", "paste" -> SafeEditorAction.MOD_V
                "mod+z", "ctrl+z", "cmd+z", "undo" -> SafeEditorAction.MOD_Z
                "mod+shift+z", "shift+mod+z", "mod+y", "ctrl+y", "ctrl+shift+z", "cmd+shift+z", "redo" ->
                    SafeEditorAction.MOD_SHIFT_Z
                "mod+s", "ctrl+s", "cmd+s", "save" -> SafeEditorAction.MOD_S
                "mod+f", "ctrl+f", "cmd+f", "find" -> SafeEditorAction.MOD_F
                "deleteline", "delline", "clearline" -> SafeEditorAction.DELETE_LINE
                "deletelinefull", "dellinefull" -> SafeEditorAction.DELETE_LINE_FULL
                "deletetolinestart", "deletetolinehome", "dellinestart" -> SafeEditorAction.DELETE_TO_LINE_START
                "deletetolineend", "dellineend" -> SafeEditorAction.DELETE_TO_LINE_END
                "selectline", "selline" -> SafeEditorAction.SELECT_LINE
                "copyline" -> SafeEditorAction.COPY_LINE
                "insertlineabove", "openlineabove" -> SafeEditorAction.INSERT_LINE_ABOVE
                "insertlinebelow", "openlinebelow" -> SafeEditorAction.INSERT_LINE_BELOW
                else -> null
            }
        }

        fun canonicalToken(action: SafeEditorAction): String = when (action) {
            SafeEditorAction.BACKSPACE -> "Backspace"
            SafeEditorAction.TAB -> "Tab"
            SafeEditorAction.SHIFT_TAB -> "Shift+Tab"
            SafeEditorAction.ENTER -> "Enter"
            SafeEditorAction.ESCAPE -> "Escape"
            SafeEditorAction.HOME -> "LineHome"
            SafeEditorAction.END -> "LineEnd"
            SafeEditorAction.LEFT -> "Left"
            SafeEditorAction.UP -> "Up"
            SafeEditorAction.RIGHT -> "Right"
            SafeEditorAction.DOWN -> "Down"
            SafeEditorAction.DELETE -> "Delete"
            SafeEditorAction.SELECT_LINE_HOME -> "SelectLineHome"
            SafeEditorAction.SELECT_LINE_END -> "SelectLineEnd"
            SafeEditorAction.WORD_LEFT -> "WordLeft"
            SafeEditorAction.WORD_RIGHT -> "WordRight"
            SafeEditorAction.SELECT_WORD_LEFT -> "SelectWordLeft"
            SafeEditorAction.SELECT_WORD_RIGHT -> "SelectWordRight"
            SafeEditorAction.DOC_HOME -> "DocHome"
            SafeEditorAction.DOC_END -> "DocEnd"
            SafeEditorAction.MOD_A -> "Mod+A"
            SafeEditorAction.MOD_C -> "Mod+C"
            SafeEditorAction.MOD_X -> "Mod+X"
            SafeEditorAction.MOD_V -> "Mod+V"
            SafeEditorAction.MOD_Z -> "Mod+Z"
            SafeEditorAction.MOD_SHIFT_Z -> "Mod+Shift+Z"
            SafeEditorAction.MOD_S -> "Mod+S"
            SafeEditorAction.MOD_F -> "Mod+F"
            SafeEditorAction.DELETE_LINE -> "DeleteLine"
            SafeEditorAction.DELETE_LINE_FULL -> "DeleteLineFull"
            SafeEditorAction.DELETE_TO_LINE_START -> "DeleteToLineStart"
            SafeEditorAction.DELETE_TO_LINE_END -> "DeleteToLineEnd"
            SafeEditorAction.SELECT_LINE -> "SelectLine"
            SafeEditorAction.COPY_LINE -> "CopyLine"
            SafeEditorAction.INSERT_LINE_ABOVE -> "InsertLineAbove"
            SafeEditorAction.INSERT_LINE_BELOW -> "InsertLineBelow"
        }

        fun presetDisplayLabel(action: SafeEditorAction): String = when (action) {
            SafeEditorAction.DELETE_LINE -> "删除整行（清空内容）"
            SafeEditorAction.DELETE_LINE_FULL -> "删除整行（含换行）"
            SafeEditorAction.DELETE_TO_LINE_START -> "删至行首"
            SafeEditorAction.DELETE_TO_LINE_END -> "删至行尾"
            SafeEditorAction.SELECT_LINE -> "选中整行"
            SafeEditorAction.COPY_LINE -> "复制当前行"
            SafeEditorAction.INSERT_LINE_ABOVE -> "向上插入空行"
            SafeEditorAction.INSERT_LINE_BELOW -> "向下插入空行"
            SafeEditorAction.END -> "跳至行尾 (End)"
            SafeEditorAction.HOME -> "跳至行首 (Home)"
            SafeEditorAction.LEFT -> "光标左移 (←)"
            SafeEditorAction.RIGHT -> "光标右移 (→)"
            SafeEditorAction.UP -> "光标上移 (↑)"
            SafeEditorAction.DOWN -> "光标下移 (↓)"
            SafeEditorAction.SELECT_LINE_HOME -> "选中至行首"
            SafeEditorAction.SELECT_LINE_END -> "选中至行尾"
            SafeEditorAction.WORD_LEFT -> "按词左移"
            SafeEditorAction.WORD_RIGHT -> "按词右移"
            SafeEditorAction.SELECT_WORD_LEFT -> "按词向左选中"
            SafeEditorAction.SELECT_WORD_RIGHT -> "按词向右选中"
            SafeEditorAction.DOC_HOME -> "跳至文档开头"
            SafeEditorAction.DOC_END -> "跳至文档结尾"
            SafeEditorAction.TAB -> "制表符 (Tab)"
            SafeEditorAction.SHIFT_TAB -> "反向缩进 (Shift+Tab)"
            SafeEditorAction.ENTER -> "回车换行 (Enter)"
            SafeEditorAction.BACKSPACE -> "向前退格 (Backspace)"
            SafeEditorAction.DELETE -> "向后删除 (Delete)"
            SafeEditorAction.ESCAPE -> "取消 / 退出 (Esc)"
            SafeEditorAction.MOD_A -> "全选 (Ctrl/⌘+A)"
            SafeEditorAction.MOD_C -> "复制 (Ctrl/⌘+C)"
            SafeEditorAction.MOD_X -> "剪切 (Ctrl/⌘+X)"
            SafeEditorAction.MOD_V -> "粘贴 (Ctrl/⌘+V)"
            SafeEditorAction.MOD_Z -> "撤销 (Ctrl/⌘+Z)"
            SafeEditorAction.MOD_SHIFT_Z -> "重做 (Ctrl+Y / ⌘⇧Z)"
            SafeEditorAction.MOD_S -> "保存 (Ctrl/⌘+S)"
            SafeEditorAction.MOD_F -> "查找 (Ctrl/⌘+F)"
        }

        fun shortChineseStepLabel(action: SafeEditorAction): String = when (action) {
            SafeEditorAction.HOME -> "行首"
            SafeEditorAction.END -> "行尾"
            SafeEditorAction.SELECT_LINE_HOME -> "选至行首"
            SafeEditorAction.SELECT_LINE_END -> "选至行尾"
            SafeEditorAction.WORD_LEFT -> "词左"
            SafeEditorAction.WORD_RIGHT -> "词右"
            SafeEditorAction.SELECT_WORD_LEFT -> "选词左"
            SafeEditorAction.SELECT_WORD_RIGHT -> "选词右"
            SafeEditorAction.DOC_HOME -> "文首"
            SafeEditorAction.DOC_END -> "文尾"
            SafeEditorAction.LEFT -> "←"
            SafeEditorAction.RIGHT -> "→"
            SafeEditorAction.UP -> "↑"
            SafeEditorAction.DOWN -> "↓"
            SafeEditorAction.BACKSPACE -> "退格"
            SafeEditorAction.DELETE -> "删除"
            SafeEditorAction.ENTER -> "回车"
            SafeEditorAction.TAB -> "Tab"
            SafeEditorAction.SHIFT_TAB -> "⇧Tab"
            SafeEditorAction.ESCAPE -> "Esc"
            SafeEditorAction.MOD_A -> "全选"
            SafeEditorAction.MOD_C -> "复制"
            SafeEditorAction.MOD_X -> "剪切"
            SafeEditorAction.MOD_V -> "粘贴"
            SafeEditorAction.MOD_Z -> "撤销"
            SafeEditorAction.MOD_SHIFT_Z -> "重做"
            SafeEditorAction.MOD_S -> "保存"
            SafeEditorAction.MOD_F -> "查找"
            else -> presetDisplayLabel(action)
        }

        fun windowsKeyLabel(action: SafeEditorAction): String = when (action) {
            SafeEditorAction.HOME -> "Home"
            SafeEditorAction.END -> "End"
            SafeEditorAction.SELECT_LINE_HOME -> "Shift+Home"
            SafeEditorAction.SELECT_LINE_END -> "Shift+End"
            SafeEditorAction.WORD_LEFT -> "Ctrl+←"
            SafeEditorAction.WORD_RIGHT -> "Ctrl+→"
            SafeEditorAction.SELECT_WORD_LEFT -> "Ctrl+Shift+←"
            SafeEditorAction.SELECT_WORD_RIGHT -> "Ctrl+Shift+→"
            SafeEditorAction.DOC_HOME -> "Ctrl+Home"
            SafeEditorAction.DOC_END -> "Ctrl+End"
            SafeEditorAction.LEFT -> "←"
            SafeEditorAction.RIGHT -> "→"
            SafeEditorAction.UP -> "↑"
            SafeEditorAction.DOWN -> "↓"
            SafeEditorAction.BACKSPACE -> "Backspace"
            SafeEditorAction.DELETE -> "Delete"
            SafeEditorAction.ENTER -> "Enter"
            SafeEditorAction.TAB -> "Tab"
            SafeEditorAction.SHIFT_TAB -> "Shift+Tab"
            SafeEditorAction.ESCAPE -> "Esc"
            SafeEditorAction.MOD_A -> "Ctrl+A"
            SafeEditorAction.MOD_C -> "Ctrl+C"
            SafeEditorAction.MOD_X -> "Ctrl+X"
            SafeEditorAction.MOD_V -> "Ctrl+V"
            SafeEditorAction.MOD_Z -> "Ctrl+Z"
            SafeEditorAction.MOD_SHIFT_Z -> "Ctrl+Y"
            SafeEditorAction.MOD_S -> "Ctrl+S"
            SafeEditorAction.MOD_F -> "Ctrl+F"
            else -> fromAction(action).formatWindowsPreview()
        }

        fun macKeyLabel(action: SafeEditorAction): String = when (action) {
            SafeEditorAction.HOME -> "⌘←"
            SafeEditorAction.END -> "⌘→"
            SafeEditorAction.SELECT_LINE_HOME -> "⌘⇧←"
            SafeEditorAction.SELECT_LINE_END -> "⌘⇧→"
            SafeEditorAction.WORD_LEFT -> "⌥←"
            SafeEditorAction.WORD_RIGHT -> "⌥→"
            SafeEditorAction.SELECT_WORD_LEFT -> "⌥⇧←"
            SafeEditorAction.SELECT_WORD_RIGHT -> "⌥⇧→"
            SafeEditorAction.DOC_HOME -> "⌘↑"
            SafeEditorAction.DOC_END -> "⌘↓"
            SafeEditorAction.LEFT -> "←"
            SafeEditorAction.RIGHT -> "→"
            SafeEditorAction.UP -> "↑"
            SafeEditorAction.DOWN -> "↓"
            SafeEditorAction.BACKSPACE -> "⌫"
            SafeEditorAction.DELETE -> "⌦"
            SafeEditorAction.ENTER -> "↵"
            SafeEditorAction.TAB -> "⇥"
            SafeEditorAction.SHIFT_TAB -> "⇧⇥"
            SafeEditorAction.ESCAPE -> "⎋"
            SafeEditorAction.MOD_A -> "⌘A"
            SafeEditorAction.MOD_C -> "⌘C"
            SafeEditorAction.MOD_X -> "⌘X"
            SafeEditorAction.MOD_V -> "⌘V"
            SafeEditorAction.MOD_Z -> "⌘Z"
            SafeEditorAction.MOD_SHIFT_Z -> "⌘⇧Z"
            SafeEditorAction.MOD_S -> "⌘S"
            SafeEditorAction.MOD_F -> "⌘F"
            else -> fromAction(action).formatMacPreview()
        }

        fun isSafeLiteralText(text: String): Boolean {
            for (ch in text) {
                val code = ch.code
                if (code < 0x20 && ch != '\n' && ch != '\t') return false
                if (code == 0x7F) return false
            }
            return true
        }

        private fun splitStepsOutsideQuotes(raw: String): List<String>? {
            val out = ArrayList<String>()
            val cur = StringBuilder()
            var quote: Char? = null
            var escaped = false
            var i = 0
            while (i < raw.length) {
                val ch = raw[i]
                if (quote != null) {
                    cur.append(ch)
                    if (escaped) {
                        escaped = false
                    } else if (ch == '\\') {
                        escaped = true
                    } else if (ch == quote) {
                        quote = null
                    }
                } else {
                    when (ch) {
                        '"', '\'' -> {
                            quote = ch
                            cur.append(ch)
                        }
                        '>', '→' -> {
                            out.add(cur.toString())
                            cur.setLength(0)
                        }
                        else -> cur.append(ch)
                    }
                }
                i++
            }
            if (quote != null) return null
            if (cur.isNotEmpty()) out.add(cur.toString())
            return out
        }

        private fun parseQuotedLiteral(raw: String): String? {
            if (raw.length < 2) return null
            val quote = raw.first()
            if ((quote != '"' && quote != '\'') || raw.last() != quote) return null
            val sb = StringBuilder(raw.length - 2)
            var i = 1
            val end = raw.length - 1
            while (i < end) {
                val ch = raw[i]
                if (ch == '\\' && i + 1 < end) {
                    when (val next = raw[i + 1]) {
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        '\'' -> sb.append('\'')
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        else -> sb.append(next)
                    }
                    i += 2
                } else {
                    sb.append(ch)
                    i++
                }
            }
            return sb.toString()
        }

        private fun escapeQuoted(raw: String): String = buildString(raw.length + 4) {
            for (ch in raw) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }

        private fun escapeJsonString(raw: String): String = buildString(raw.length + 4) {
            for (ch in raw) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) {
                        append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
        }

        private fun compactPreviewText(text: String): String {
            val shown = text.replace("\n", "↵").replace("\t", "⇥")
            return if (shown.length > 10) shown.take(9) + "…" else shown
        }
    }
}
