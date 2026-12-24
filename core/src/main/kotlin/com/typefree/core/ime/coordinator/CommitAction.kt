package com.typefree.core.ime.coordinator

enum class DirectCommandType {
    TOGGLE_FULL_CODE_DICT, // oqm: 热切换 flypy_full 全码字分类词库开关
    TOGGLE_ASCII_PUNCT,    // ovy: 中英标点切换
    TOGGLE_SIMPLIFICATION, // ojf: 简繁切换 (s2tw.json)
    OPEN_HELP_ME_WRITE,    // 一键联动 ✍️ AI 帮写
    OPEN_ASK_AI,           // /ai / oai: 一键打开 💡 问 AI
    TOGGLE_SINGLE_CHAR_MODE, // odz / /dz: 单字模式开关
    OPEN_QUICK_ADD_WORD,   // /jc / ojc / Ctrl+=: 快捷造词
    TRIGGER_DUAL_LOOKUP    // /ul / $cmd(newkey(ocul)): 触发暗词库双检索
}

/**
 * Fixed safe allowlist of built-in OS tools executable via headless action executor.
 */
enum class SafeSystemTool {
    CALCULATOR,
    TEXT_EDITOR
}

/**
 * Safe allowlisted editor navigation/editing primitives and high-level semantic presets.
 *
 * - Legacy single-key actions preserve their exact Windows virtual-key code (`windowsVirtualKey > 0`)
 *   for `$ddcmd(keyboard(<vk>))` compatibility.
 * - Cross-platform semantic primitives (`windowsVirtualKey == 0`) translate automatically to
 *   platform-native shortcuts (e.g. `MOD_*` -> `Ctrl+*` on Windows, `⌘*` on macOS).
 * - Composite presets (`DELETE_LINE`, `COPY_LINE`, `INSERT_LINE_ABOVE`, etc.) expand cleanly into
 *   atomic [EditorActionStep] sequences via [EditorActionSequence.fromAction].
 */
enum class SafeEditorAction(val windowsVirtualKey: Int = 0) {
    // 1. Legacy single keys (exact Windows VK codes preserved)
    BACKSPACE(8),
    TAB(9),
    ENTER(13),
    ESCAPE(27),
    END(35),
    HOME(36),
    LEFT(37),
    UP(38),
    RIGHT(39),
    DOWN(40),
    DELETE(46),

    // 2. Cross-platform semantic navigation & selection primitives
    SELECT_LINE_HOME(0),
    SELECT_LINE_END(0),
    WORD_LEFT(0),
    WORD_RIGHT(0),
    SELECT_WORD_LEFT(0),
    SELECT_WORD_RIGHT(0),
    DOC_HOME(0),
    DOC_END(0),
    SHIFT_TAB(0),

    // 3. Strict allowlist of safe cross-platform editing shortcuts (`Mod` = Ctrl on Win / ⌘ on macOS)
    MOD_A(0),
    MOD_C(0),
    MOD_X(0),
    MOD_V(0),
    MOD_Z(0),
    MOD_SHIFT_Z(0),
    MOD_S(0),
    MOD_F(0),

    // 4. High-level semantic composite presets (expand to atomic sequences)
    DELETE_LINE(0),
    DELETE_LINE_FULL(0),
    DELETE_TO_LINE_START(0),
    DELETE_TO_LINE_END(0),
    SELECT_LINE(0),
    COPY_LINE(0),
    INSERT_LINE_ABOVE(0),
    INSERT_LINE_BELOW(0);

    val isCompositePreset: Boolean
        get() = when (this) {
            DELETE_LINE,
            DELETE_LINE_FULL,
            DELETE_TO_LINE_START,
            DELETE_TO_LINE_END,
            SELECT_LINE,
            COPY_LINE,
            INSERT_LINE_ABOVE,
            INSERT_LINE_BELOW -> true
            else -> false
        }

    companion object {
        fun fromVirtualKey(vk: Int): SafeEditorAction? =
            if (vk <= 0) null else entries.firstOrNull { it.windowsVirtualKey == vk }
    }
}

/**
 * Platform-agnostic commit action emitted by `:core` (`OverlaySymbolController`,
 * `DirectCommandEngine`, `ReverseSplitEngine`, and `TypeFreeKeyCoordinator`) and executed
 * on Android by `AndroidCommitExecutor` (or macOS host executor).
 */
sealed interface CommitAction {
    data class PlainText(
        val text: String,
        val fromRimeNative: Boolean = false
    ) : CommitAction

    data class PairedText(
        val left: String,
        val right: String
    ) : CommitAction

    data object UndoLastCommit : CommitAction

    data object RepeatLastCommit : CommitAction

    data class CopyToClipboard(
        val text: String,
        val toastMessage: String = "✓ 已复制拆码: $text"
    ) : CommitAction

    data class Command(
        val commandType: DirectCommandType,
        val payload: String = ""
    ) : CommitAction

    data class OpenUrl(
        val url: String
    ) : CommitAction

    data class OpenLocalPath(
        val path: String
    ) : CommitAction

    data class OpenSystemTool(
        val tool: SafeSystemTool
    ) : CommitAction

    data class LaunchApp(
        val path: String
    ) : CommitAction

    data class EditorAction(
        val editorAction: SafeEditorAction
    ) : CommitAction

    data class EditorSequence(
        val sequence: EditorActionSequence
    ) : CommitAction

    /**
     * Atomically deletes [deleteCodeUnits] UTF-16 code units immediately preceding the cursor
     * (the non-shared tail of the matched committed prefix) and executes [replacement]
     * (`PlainText` or `PairedText` carrying only the delta suffix/rewrite).
     *
     * When Longest-Common-Prefix (LCP) diffing preserves a leading prefix on screen
     * (including `deleteCodeUnits == 0` pure-suffix expansions), [logicalFullText] records the
     * complete logical resulting phrase so `;i` (`UndoLastCommit`) and `;f` (`RepeatLastCommit`)
     * operate on the full expanded phrase rather than only the delta tail.
     */
    data class ReplacePrefix(
        val deleteCodeUnits: Int,
        val replacement: CommitAction,
        val logicalFullText: String = ""
    ) : CommitAction

    data class Composite(
        val steps: List<CommitAction>
    ) : CommitAction
}

/**
 * Candidate model carrying separate `displayText` (rendered on candidate bar, e.g. suffix-only `困难`
 * for reverse-split #2) and `commitAction` (actual action executed upon selection, e.g. `PlainText("很困难")`).
 */
data class EnhancedCandidate(
    val displayText: String,
    val commitText: String = displayText,
    val codeHint: String = "",
    val action: CommitAction = CommitAction.PlainText(commitText)
)

/**
 * Slash-guided snippet entry (`/` prefix mode) where [code] is the pure lowercase letters
 * after stripping any leading `/` or `;` (e.g. `sd`, `yx`, `dz`).
 */
data class SlashSnippetEntry(
    val code: String,
    val title: String,
    val content: String,
    val allowAiSlot: Boolean = true
)
