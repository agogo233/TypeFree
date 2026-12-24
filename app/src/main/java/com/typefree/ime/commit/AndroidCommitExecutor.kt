package com.typefree.ime.commit

import android.view.KeyEvent
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.EditorActionSequence
import com.typefree.core.ime.coordinator.EditorActionStep
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.profile.SchemaProfile
import com.typefree.ime.ime.AiInlineInputEditor
import com.typefree.ime.ime.ImeUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Test-friendly abstraction over Android [InputConnection] batch editing so both live Android
 * editors and pure JVM unit tests (`QA-OVERLAY-02`) run the exact same batch cursor-centering
 * and atomic undo state machine.
 */
interface EditorBatchConnection {
    fun beginBatchEdit(): Boolean
    fun endBatchEdit(): Boolean
    fun commitText(text: CharSequence, newCursorPosition: Int): Boolean
    fun getExtractedSelectionStart(): Int?
    fun setSelection(start: Int, end: Int): Boolean
    fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean
    fun sendDpadLeftKeyEvent()
    fun getTextBeforeCursor(n: Int): CharSequence? = null
    fun getTextAfterCursor(n: Int): CharSequence? = null
    fun performContextMenuAction(id: Int): Boolean = false
}

class RealInputConnectionAdapter(
    private val ic: InputConnection
) : EditorBatchConnection {
    override fun beginBatchEdit(): Boolean = ic.beginBatchEdit()
    override fun endBatchEdit(): Boolean = ic.endBatchEdit()
    override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean =
        ic.commitText(text, newCursorPosition)

    override fun getExtractedSelectionStart(): Int? {
        return runCatching {
            ic.getExtractedText(ExtractedTextRequest(), 0)?.selectionStart?.takeIf { it >= 0 }
        }.getOrNull()
    }

    override fun setSelection(start: Int, end: Int): Boolean = ic.setSelection(start, end)

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
        ic.deleteSurroundingText(beforeLength, afterLength)

    override fun sendDpadLeftKeyEvent() {
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
    }

    override fun getTextBeforeCursor(n: Int): CharSequence? =
        runCatching { ic.getTextBeforeCursor(n, 0) }.getOrNull()

    override fun getTextAfterCursor(n: Int): CharSequence? =
        runCatching { ic.getTextAfterCursor(n, 0) }.getOrNull()

    override fun performContextMenuAction(id: Int): Boolean =
        runCatching { ic.performContextMenuAction(id) }.getOrDefault(false)
}

/**
 * [EditorBatchConnection] backed directly by [ImeUiState.aiInlineInputBuffer] so enhanced codetable
 * engines (`CodetableEnhancedInputEngine` — Xiaohe Yinxing, Tiger, Wubi, Jiandao) route all
 * candidate commits, paired brackets (`;o`), repeat (`;f`), and undo (`;i`) into the in-keyboard
 * AI prompt box whenever [ImeUiState.isAiInlineInputActive] is true, without touching the host
 * app's [InputConnection] or overwriting active editor selections.
 */
class AiInlineBufferBatchConnection(
    private val stateFlow: MutableStateFlow<ImeUiState>,
    private val onReadClipboard: () -> String = { "" },
    private val onWriteClipboard: (String) -> Unit = {}
) : EditorBatchConnection {
    override fun beginBatchEdit(): Boolean = true
    override fun endBatchEdit(): Boolean = true

    override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
        val str = text.toString()
        stateFlow.update { st ->
            val safeCur = st.aiInlineInputCursor.coerceIn(0, st.aiInlineInputBuffer.length)
            val nextBuf = st.aiInlineInputBuffer.substring(0, safeCur) + str + st.aiInlineInputBuffer.substring(safeCur)
            val nextCur = if (newCursorPosition > 0) {
                (safeCur + str.length + newCursorPosition - 1).coerceIn(0, nextBuf.length)
            } else {
                (safeCur + newCursorPosition).coerceIn(0, nextBuf.length)
            }
            st.copy(aiInlineInputBuffer = nextBuf, aiInlineInputCursor = nextCur)
        }
        return true
    }

    override fun getExtractedSelectionStart(): Int? {
        val st = stateFlow.value
        return st.aiInlineInputCursor.coerceIn(0, st.aiInlineInputBuffer.length)
    }

    override fun setSelection(start: Int, end: Int): Boolean {
        stateFlow.update { st ->
            st.copy(aiInlineInputCursor = end.coerceIn(0, st.aiInlineInputBuffer.length))
        }
        return true
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        stateFlow.update { st ->
            val buf = st.aiInlineInputBuffer
            val cur = st.aiInlineInputCursor.coerceIn(0, buf.length)
            val delStart = (cur - beforeLength.coerceAtLeast(0)).coerceAtLeast(0)
            val delEnd = (cur + afterLength.coerceAtLeast(0)).coerceAtMost(buf.length)
            val nextBuf = buf.removeRange(delStart, delEnd)
            st.copy(aiInlineInputBuffer = nextBuf, aiInlineInputCursor = delStart)
        }
        return true
    }

    override fun sendDpadLeftKeyEvent() {
        stateFlow.update { st ->
            st.copy(
                aiInlineInputCursor = AiInlineInputEditor.moveCursor(
                    buffer = st.aiInlineInputBuffer,
                    cursor = st.aiInlineInputCursor,
                    deltaChars = -1
                )
            )
        }
    }

    override fun getTextBeforeCursor(n: Int): CharSequence? {
        val st = stateFlow.value
        return AiInlineInputEditor.textBeforeCursor(st.aiInlineInputBuffer, st.aiInlineInputCursor, n)
    }

    override fun getTextAfterCursor(n: Int): CharSequence? {
        val st = stateFlow.value
        return AiInlineInputEditor.textAfterCursor(st.aiInlineInputBuffer, st.aiInlineInputCursor, n)
    }

    override fun performContextMenuAction(id: Int): Boolean {
        return when (id) {
            android.R.id.paste -> {
                val clip = onReadClipboard()
                if (clip.isNotEmpty()) commitText(clip, 1) else false
            }
            android.R.id.copy -> {
                val buf = stateFlow.value.aiInlineInputBuffer
                if (buf.isNotEmpty()) {
                    onWriteClipboard(buf)
                    true
                } else {
                    false
                }
            }
            android.R.id.cut -> {
                val buf = stateFlow.value.aiInlineInputBuffer
                if (buf.isNotEmpty()) {
                    onWriteClipboard(buf)
                    stateFlow.update { it.copy(aiInlineInputBuffer = "", aiInlineInputCursor = 0) }
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }
}

/**
 * Executes [CommitAction] on Android [InputConnection]:
 * - Batch paired-bracket commit + flicker-free cursor centering (`;o -> 「|」`) with `DPAD_LEFT` fallback,
 * - Atomic `;i` (`UndoLastCommit`) across both centered pairs and 4-byte UTF-16 surrogate pairs,
 * - `;f` (`RepeatLastCommit`), clipboard copy (`ofi`), and `DirectCommandType` host callbacks,
 * - Strict `SchemaProfile.allowAutoLearn` isolation (`FIXED_YINXING` / `PUSH_TOPUP_CODE` / `FIXED_SHAPECODE`
 *   never feed `Auto-Learn Engine v2.0`).
 */
class AndroidCommitExecutor(
    private val connectionProvider: () -> EditorBatchConnection?,
    private val onCopyClipboard: (text: String, toast: String) -> Unit = { _, _ -> },
    private val onDirectCommand: (DirectCommandType) -> Unit = {},
    private val onOpenUrl: (String) -> Unit = {},
    private val onAutoLearnEligibleCommit: (String) -> Unit = {},
    private val onTextCommitted: (text: String, feedToAutoLearn: Boolean) -> Unit = { _, _ -> },
    private val onUndoExecuted: () -> Unit = {}
) {
    var lastCommittedText: String = ""
        private set

    var lastCommittedCodeUnits: Int = 0
        private set

    private var centeredPairUnits: Pair<Int, Int>? = null

    var expectedCenteredCursor: Int? = null
        private set

    private var isExecutingInternalCommit: Boolean = false

    val isInternalCommitInProgress: Boolean
        get() = isExecutingInternalCommit

    var autoLearnCommitCount: Int = 0
        private set

    fun execute(
        action: CommitAction,
        profile: SchemaProfile,
        feedToAutoLearn: Boolean = profile.allowAutoLearn
    ) {
        when (action) {
            is CommitAction.PlainText -> {
                if (action.text.isEmpty()) return
                val ic = connectionProvider() ?: return
                ic.beginBatchEdit()
                ic.commitText(action.text, 1)
                ic.endBatchEdit()

                lastCommittedText = action.text
                lastCommittedCodeUnits = action.text.length
                centeredPairUnits = null
                expectedCenteredCursor = null

                val allowLearn = profile.allowAutoLearn && feedToAutoLearn
                if (allowLearn) {
                    autoLearnCommitCount++
                    onAutoLearnEligibleCommit(action.text)
                }
                isExecutingInternalCommit = true
                try {
                    onTextCommitted(action.text, allowLearn)
                } finally {
                    isExecutingInternalCommit = false
                }
            }

            is CommitAction.PairedText -> {
                val ic = connectionProvider() ?: return
                val combined = action.left + action.right
                val cursorBefore = ic.getExtractedSelectionStart()
                ic.beginBatchEdit()
                ic.commitText(combined, 1)
                val cursorAfter = ic.getExtractedSelectionStart()
                // Guard against async custom-drawn editors (e.g. WeChat / Feishu) returning stale
                // pre-commit cursor inside beginBatchEdit(): fall back to `cursorBefore + left.length`.
                val targetCursor: Int? = when {
                    cursorBefore != null && cursorAfter != null &&
                        cursorAfter != cursorBefore && cursorAfter >= action.right.length ->
                        cursorAfter - action.right.length
                    cursorBefore != null ->
                        cursorBefore + action.left.length
                    cursorAfter != null && cursorAfter >= combined.length ->
                        cursorAfter - action.right.length
                    else -> null
                }
                if (targetCursor != null && targetCursor >= 0) {
                    ic.setSelection(targetCursor, targetCursor)
                } else {
                    repeat(action.right.codePointCount(0, action.right.length).coerceAtLeast(1)) {
                        ic.sendDpadLeftKeyEvent()
                    }
                }
                ic.endBatchEdit()

                lastCommittedText = combined
                lastCommittedCodeUnits = combined.length
                centeredPairUnits = action.left.length to action.right.length
                expectedCenteredCursor = targetCursor

                val allowLearn = profile.allowAutoLearn && feedToAutoLearn
                if (allowLearn) {
                    autoLearnCommitCount++
                    onAutoLearnEligibleCommit(combined)
                }
                isExecutingInternalCommit = true
                try {
                    onTextCommitted(combined, allowLearn)
                } finally {
                    isExecutingInternalCommit = false
                }
            }

            CommitAction.RepeatLastCommit -> {
                if (lastCommittedText.isEmpty()) return
                execute(
                    action = CommitAction.PlainText(lastCommittedText),
                    profile = profile,
                    feedToAutoLearn = false
                )
            }

            CommitAction.UndoLastCommit -> {
                if (lastCommittedCodeUnits <= 0) return
                val ic = connectionProvider() ?: return
                val pair = centeredPairUnits
                ic.beginBatchEdit()
                if (pair != null) {
                    ic.deleteSurroundingText(pair.first, pair.second)
                } else {
                    ic.deleteSurroundingText(lastCommittedCodeUnits, 0)
                }
                ic.endBatchEdit()

                lastCommittedCodeUnits = 0
                centeredPairUnits = null
                expectedCenteredCursor = null
                onUndoExecuted()
            }

            is CommitAction.CopyToClipboard -> {
                onCopyClipboard(action.text, action.toastMessage)
            }

            is CommitAction.Command -> {
                onDirectCommand(action.commandType)
            }

            is CommitAction.OpenUrl -> {
                onOpenUrl(action.url)
            }

            is CommitAction.OpenLocalPath,
            is CommitAction.OpenSystemTool,
            is CommitAction.LaunchApp -> {
                // Desktop headless host actions are safely no-op on Android IME
            }

            is CommitAction.EditorAction -> {
                val ic = connectionProvider() ?: return
                executeAndroidEditorAction(ic, action.editorAction)
            }

            is CommitAction.EditorSequence -> {
                val ic = connectionProvider() ?: return
                val preset = action.sequence.matchKnownPreset()
                if (preset != null) {
                    executeAndroidEditorAction(ic, preset)
                } else {
                    for (step in action.sequence.steps) {
                        when (step) {
                            is EditorActionStep.Key -> executeAndroidEditorAction(ic, step.action)
                            is EditorActionStep.Text -> ic.commitText(step.text, 1)
                        }
                    }
                }
            }

            is CommitAction.ReplacePrefix -> {
                val ic = connectionProvider() ?: return
                ic.beginBatchEdit()
                try {
                    if (action.deleteCodeUnits > 0) {
                        ic.deleteSurroundingText(action.deleteCodeUnits, 0)
                    }
                    execute(action.replacement, profile = profile, feedToAutoLearn = false)
                } finally {
                    ic.endBatchEdit()
                }
                if (action.logicalFullText.isNotEmpty()) {
                    lastCommittedText = action.logicalFullText
                    lastCommittedCodeUnits = action.logicalFullText.length
                    val rep = action.replacement
                    if (rep is CommitAction.PairedText) {
                        val pair = centeredPairUnits
                        val deltaLen = rep.left.length + rep.right.length
                        val preservedPrefixLen = (action.logicalFullText.length - deltaLen).coerceAtLeast(0)
                        if (pair != null && preservedPrefixLen > 0) {
                            centeredPairUnits = (pair.first + preservedPrefixLen) to pair.second
                        }
                    } else {
                        centeredPairUnits = null
                        expectedCenteredCursor = null
                    }
                }
            }

            is CommitAction.Composite -> {
                for (step in action.steps) {
                    execute(step, profile = profile, feedToAutoLearn = feedToAutoLearn)
                }
            }
        }
    }

    private fun executeAndroidEditorAction(ic: EditorBatchConnection, action: SafeEditorAction) {
        when (action) {
            SafeEditorAction.DELETE_LINE, SafeEditorAction.DELETE_LINE_FULL -> {
                val before = ic.getTextBeforeCursor(512)?.toString().orEmpty()
                val after = ic.getTextAfterCursor(512)?.toString().orEmpty()
                val lastNl = before.lastIndexOf('\n')
                val delBefore = if (lastNl >= 0) before.length - lastNl - 1 else before.length
                val nextNl = after.indexOf('\n')
                val delAfter = if (nextNl >= 0) nextNl else after.length
                val extraNewlineBefore = if (action == SafeEditorAction.DELETE_LINE_FULL && lastNl >= 0) 1 else 0
                val extraNewlineAfter = if (action == SafeEditorAction.DELETE_LINE_FULL && extraNewlineBefore == 0 && nextNl >= 0) 1 else 0
                val totalBefore = delBefore + extraNewlineBefore
                val totalAfter = delAfter + extraNewlineAfter
                if (totalBefore > 0 || totalAfter > 0) {
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(totalBefore, totalAfter)
                    ic.endBatchEdit()
                }
            }
            SafeEditorAction.DELETE_TO_LINE_START -> {
                val before = ic.getTextBeforeCursor(512)?.toString().orEmpty()
                val lastNl = before.lastIndexOf('\n')
                val delBefore = if (lastNl >= 0) before.length - lastNl - 1 else before.length
                if (delBefore > 0) ic.deleteSurroundingText(delBefore, 0)
            }
            SafeEditorAction.DELETE_TO_LINE_END -> {
                val after = ic.getTextAfterCursor(512)?.toString().orEmpty()
                val nextNl = after.indexOf('\n')
                val delAfter = if (nextNl >= 0) nextNl else after.length
                if (delAfter > 0) ic.deleteSurroundingText(0, delAfter)
            }
            SafeEditorAction.BACKSPACE -> ic.deleteSurroundingText(1, 0)
            SafeEditorAction.DELETE -> ic.deleteSurroundingText(0, 1)
            SafeEditorAction.ENTER -> ic.commitText("\n", 1)
            SafeEditorAction.TAB -> ic.commitText("\t", 1)
            SafeEditorAction.LEFT -> ic.sendDpadLeftKeyEvent()
            SafeEditorAction.MOD_A -> ic.performContextMenuAction(android.R.id.selectAll)
            SafeEditorAction.MOD_C -> ic.performContextMenuAction(android.R.id.copy)
            SafeEditorAction.MOD_X -> ic.performContextMenuAction(android.R.id.cut)
            SafeEditorAction.MOD_V -> ic.performContextMenuAction(android.R.id.paste)
            SafeEditorAction.MOD_Z -> ic.performContextMenuAction(android.R.id.undo)
            SafeEditorAction.MOD_SHIFT_Z -> ic.performContextMenuAction(android.R.id.redo)
            else -> {}
        }
    }

    fun recordExternalCommit(text: String) {
        if (isExecutingInternalCommit || text.isEmpty()) return
        lastCommittedText = text
        lastCommittedCodeUnits = text.length
        centeredPairUnits = null
        expectedCenteredCursor = null
    }

    fun notifyExternalCursorChange(newSelStart: Int = -1, newSelEnd: Int = -1) {
        if (newSelStart < 0 && newSelEnd < 0) {
            if (centeredPairUnits != null) {
                lastCommittedCodeUnits = 0
            }
            centeredPairUnits = null
            expectedCenteredCursor = null
            return
        }
        val movedAway = newSelStart != newSelEnd ||
            (expectedCenteredCursor != null && newSelStart != expectedCenteredCursor)
        if (movedAway) {
            if (centeredPairUnits != null) {
                lastCommittedCodeUnits = 0
            }
            centeredPairUnits = null
            expectedCenteredCursor = null
        }
    }

    companion object {
        fun fromInputConnection(
            inputConnectionProvider: () -> InputConnection?,
            onCopyClipboard: (text: String, toast: String) -> Unit = { _, _ -> },
            onDirectCommand: (DirectCommandType) -> Unit = {},
            onOpenUrl: (String) -> Unit = {},
            onAutoLearnEligibleCommit: (String) -> Unit = {},
            onTextCommitted: (text: String, feedToAutoLearn: Boolean) -> Unit = { _, _ -> },
            onUndoExecuted: () -> Unit = {}
        ): AndroidCommitExecutor {
            return AndroidCommitExecutor(
                connectionProvider = { inputConnectionProvider()?.let(::RealInputConnectionAdapter) },
                onCopyClipboard = onCopyClipboard,
                onDirectCommand = onDirectCommand,
                onOpenUrl = onOpenUrl,
                onAutoLearnEligibleCommit = onAutoLearnEligibleCommit,
                onTextCommitted = onTextCommitted,
                onUndoExecuted = onUndoExecuted
            )
        }
    }
}
