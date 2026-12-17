package com.typefree.ime.ime

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.i18n.AppStrings
import kotlin.math.abs

data class TextEditSnapshot(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int
) {
    val selectedCharCount: Int
        get() = abs(selectionEnd - selectionStart)
}

data class TextEditExecutionResult(
    val isSelectionMode: Boolean,
    val selectedCharCount: Int,
    val toastMessage: String? = null
)

internal interface TextEditConnection {
    fun readSnapshot(): TextEditSnapshot?
    fun readSelectedLength(): Int
    fun sendKeyEvent(keyCode: Int, metaState: Int = 0): Boolean
    fun setSelection(start: Int, end: Int): Boolean
    fun performContextMenuAction(id: Int): Boolean
    fun commitText(text: String): Boolean
}

private class AndroidTextEditConnection(
    private val ic: InputConnection
) : TextEditConnection {

    override fun readSnapshot(): TextEditSnapshot? {
        val ext = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull() ?: return null
        val text = ext.text?.toString() ?: return null
        if (ext.selectionStart < 0 || ext.selectionEnd < 0) return null
        return TextEditSnapshot(
            text = text,
            selectionStart = ext.selectionStart.coerceIn(0, text.length),
            selectionEnd = ext.selectionEnd.coerceIn(0, text.length)
        )
    }

    override fun readSelectedLength(): Int {
        val snap = readSnapshot()
        if (snap != null) return snap.selectedCharCount
        return runCatching { ic.getSelectedText(0)?.length ?: 0 }.getOrDefault(0)
    }

    override fun sendKeyEvent(keyCode: Int, metaState: Int): Boolean {
        val now = runCatching { SystemClock.uptimeMillis() }.getOrDefault(0L)
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        val down = KeyEvent(
            now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags
        )
        val up = KeyEvent(
            now, now, KeyEvent.ACTION_UP, keyCode, 0, metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags
        )
        val downOk = runCatching { ic.sendKeyEvent(down) }.getOrDefault(false)
        val upOk = runCatching { ic.sendKeyEvent(up) }.getOrDefault(false)
        return downOk || upOk
    }

    override fun setSelection(start: Int, end: Int): Boolean {
        val ok = runCatching { ic.setSelection(start, end) }.getOrDefault(false)
        if (!ok && start > end) {
            return runCatching { ic.setSelection(end, start) }.getOrDefault(false)
        }
        return ok
    }

    override fun performContextMenuAction(id: Int): Boolean {
        return runCatching { ic.performContextMenuAction(id) }.getOrDefault(false)
    }

    override fun commitText(text: String): Boolean {
        return runCatching { ic.commitText(text, 1) }.getOrDefault(false)
    }
}

/**
 * Real InputConnection controller for TypeFree's Plan B Full-Panel Text Editor.
 *
 * - Dispatches real DPAD / MOVE_HOME / MOVE_END KeyEvents with `META_SHIFT_ON` when selection lock
 *   is active so standard EditTexts preserve visual-line wrapping and native behavior.
 * - Tracks selection anchor and automatically falls back to `ExtractedText` + `setSelection(...)`
 *   when WebViews or OEM fields ignore `META_SHIFT_ON` or `KEYCODE_MOVE_HOME/END`.
 */
class TextEditPanelController {

    var isSelectionLocked: Boolean = false
        private set

    private var selectionAnchor: Int? = null

    fun reset() {
        isSelectionLocked = false
        selectionAnchor = null
    }

    fun onExternalSelectionChanged(selStart: Int, selEnd: Int) {
        if (!isSelectionLocked) {
            selectionAnchor = null
            return
        }
        if (selStart >= 0 && selEnd >= 0 && selectionAnchor == null) {
            selectionAnchor = selStart
        }
    }

    fun currentSelectedCharCount(ic: InputConnection?): Int {
        if (ic == null) return 0
        return AndroidTextEditConnection(ic).readSelectedLength()
    }

    fun execute(
        command: TextEditPanelCommand,
        ic: InputConnection?,
        lang: AppLang = AppLang.ZH_CN,
        readClipboardText: () -> String = { "" },
        onCommitFallbackPaste: ((String) -> Unit)? = null,
        onNativePasteSucceeded: () -> Unit = {},
        onCutOrDelete: () -> Unit = {},
        onClipboardMutated: () -> Unit = {},
        onFallbackUndo: () -> Boolean = { false },
        onClearAll: (() -> Unit)? = null
    ): TextEditExecutionResult {
        if (ic == null) {
            if (command == TextEditPanelCommand.TOGGLE_SELECT_LOCK) {
                isSelectionLocked = !isSelectionLocked
                if (!isSelectionLocked) selectionAnchor = null
            }
            return TextEditExecutionResult(
                isSelectionMode = isSelectionLocked,
                selectedCharCount = 0
            )
        }
        return executeWithConnection(
            command = command,
            conn = AndroidTextEditConnection(ic),
            lang = lang,
            readClipboardText = readClipboardText,
            onCommitFallbackPaste = onCommitFallbackPaste,
            onNativePasteSucceeded = onNativePasteSucceeded,
            onCutOrDelete = onCutOrDelete,
            onClipboardMutated = onClipboardMutated,
            onFallbackUndo = onFallbackUndo,
            onClearAll = onClearAll
        )
    }

    internal fun executeWithConnection(
        command: TextEditPanelCommand,
        conn: TextEditConnection,
        lang: AppLang = AppLang.ZH_CN,
        readClipboardText: () -> String = { "" },
        onCommitFallbackPaste: ((String) -> Unit)? = null,
        onNativePasteSucceeded: () -> Unit = {},
        onCutOrDelete: () -> Unit = {},
        onClipboardMutated: () -> Unit = {},
        onFallbackUndo: () -> Boolean = { false },
        onClearAll: (() -> Unit)? = null
    ): TextEditExecutionResult {
        return when (command) {
            TextEditPanelCommand.MOVE_LEFT ->
                handleDirectionalMove(conn, KeyEvent.KEYCODE_DPAD_LEFT) { text, cur ->
                    computeHorizontalTarget(text, cur, delta = -1)
                }

            TextEditPanelCommand.MOVE_RIGHT ->
                handleDirectionalMove(conn, KeyEvent.KEYCODE_DPAD_RIGHT) { text, cur ->
                    computeHorizontalTarget(text, cur, delta = 1)
                }

            TextEditPanelCommand.MOVE_UP ->
                handleDirectionalMove(conn, KeyEvent.KEYCODE_DPAD_UP) { text, cur ->
                    computeVerticalTarget(text, cur, moveUp = true)
                }

            TextEditPanelCommand.MOVE_DOWN ->
                handleDirectionalMove(conn, KeyEvent.KEYCODE_DPAD_DOWN) { text, cur ->
                    computeVerticalTarget(text, cur, moveUp = false)
                }

            TextEditPanelCommand.LINE_START ->
                handleDirectionalMove(conn, KeyEvent.KEYCODE_MOVE_HOME) { text, cur ->
                    computeLineStart(text, cur)
                }

            TextEditPanelCommand.LINE_END ->
                handleDirectionalMove(conn, KeyEvent.KEYCODE_MOVE_END) { text, cur ->
                    computeLineEnd(text, cur)
                }

            TextEditPanelCommand.TOGGLE_SELECT_LOCK -> {
                val snap = conn.readSnapshot()
                val nextLocked = !isSelectionLocked
                isSelectionLocked = nextLocked
                if (nextLocked) {
                    selectionAnchor = snap?.selectionStart
                    val count = snap?.selectedCharCount ?: conn.readSelectedLength()
                    TextEditExecutionResult(isSelectionMode = true, selectedCharCount = count)
                } else {
                    selectionAnchor = null
                    if (snap != null && snap.selectionStart != snap.selectionEnd) {
                        val collapseAt = snap.selectionEnd.coerceIn(0, snap.text.length)
                        conn.setSelection(collapseAt, collapseAt)
                    }
                    TextEditExecutionResult(
                        isSelectionMode = false,
                        selectedCharCount = conn.readSelectedLength()
                    )
                }
            }

            TextEditPanelCommand.SELECT_ALL -> {
                val handled = conn.performContextMenuAction(android.R.id.selectAll)
                val after = conn.readSnapshot()
                if (after != null && after.text.isNotEmpty() && (!handled || after.selectedCharCount == 0)) {
                    conn.setSelection(0, after.text.length)
                }
                isSelectionLocked = true
                selectionAnchor = 0
                val count = conn.readSelectedLength()
                TextEditExecutionResult(
                    isSelectionMode = isSelectionLocked,
                    selectedCharCount = count,
                    toastMessage = if (count > 0) {
                        AppStrings.pick(lang, "✓ 已全选 $count 字", "✓ Selected all ($count)", "✓ 已全選 $count 字")
                    } else {
                        AppStrings.pick(lang, "输入框为空", "Field is empty", "輸入框為空")
                    }
                )
            }

            TextEditPanelCommand.CUT -> {
                val selectedCount = conn.readSelectedLength()
                if (selectedCount <= 0) {
                    TextEditExecutionResult(
                        isSelectionMode = isSelectionLocked,
                        selectedCharCount = 0,
                        toastMessage = AppStrings.pick(
                            lang,
                            "请先开启「选择」或点击「全选」",
                            "Enable Select or tap Select All first",
                            "請先開啟「選擇」或點擊「全選」"
                        )
                    )
                } else {
                    conn.performContextMenuAction(android.R.id.cut)
                    isSelectionLocked = false
                    selectionAnchor = null
                    onCutOrDelete()
                    onClipboardMutated()
                    TextEditExecutionResult(
                        isSelectionMode = false,
                        selectedCharCount = conn.readSelectedLength(),
                        toastMessage = AppStrings.pick(lang, "✓ 已剪切", "✓ Cut", "✓ 已剪下")
                    )
                }
            }

            TextEditPanelCommand.COPY -> {
                val selectedCount = conn.readSelectedLength()
                if (selectedCount <= 0) {
                    TextEditExecutionResult(
                        isSelectionMode = isSelectionLocked,
                        selectedCharCount = 0,
                        toastMessage = AppStrings.pick(
                            lang,
                            "请先开启「选择」或点击「全选」",
                            "Enable Select or tap Select All first",
                            "請先開啟「選擇」或點擊「全選」"
                        )
                    )
                } else {
                    conn.performContextMenuAction(android.R.id.copy)
                    isSelectionLocked = false
                    selectionAnchor = null
                    onClipboardMutated()
                    TextEditExecutionResult(
                        isSelectionMode = false,
                        selectedCharCount = conn.readSelectedLength(),
                        toastMessage = AppStrings.pick(lang, "✓ 已复制", "✓ Copied", "✓ 已複製")
                    )
                }
            }

            TextEditPanelCommand.PASTE -> {
                val handled = conn.performContextMenuAction(android.R.id.paste)
                var pasted = handled
                if (!handled) {
                    val clipText = readClipboardText()
                    if (clipText.isNotEmpty()) {
                        if (onCommitFallbackPaste != null) {
                            onCommitFallbackPaste(clipText)
                        } else {
                            conn.commitText(clipText)
                        }
                        pasted = true
                    }
                } else {
                    onNativePasteSucceeded()
                }
                isSelectionLocked = false
                selectionAnchor = null
                TextEditExecutionResult(
                    isSelectionMode = false,
                    selectedCharCount = conn.readSelectedLength(),
                    toastMessage = if (pasted) {
                        AppStrings.pick(lang, "✓ 已粘贴", "✓ Pasted", "✓ 已貼上")
                    } else {
                        AppStrings.pick(lang, "剪贴板为空", "Clipboard is empty", "剪貼簿為空")
                    }
                )
            }

            TextEditPanelCommand.UNDO -> {
                val before = conn.readSnapshot()
                val hostHandled = conn.performContextMenuAction(android.R.id.undo)
                val afterHost = conn.readSnapshot()
                val hostUnchanged = before != null && afterHost != null && before == afterHost
                if (!hostHandled || hostUnchanged) {
                    val fallbackHandled = onFallbackUndo()
                    if (!fallbackHandled) {
                        conn.sendKeyEvent(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON)
                    }
                }
                isSelectionLocked = false
                selectionAnchor = null
                TextEditExecutionResult(
                    isSelectionMode = false,
                    selectedCharCount = conn.readSelectedLength()
                )
            }

            TextEditPanelCommand.BACKSPACE -> {
                conn.sendKeyEvent(KeyEvent.KEYCODE_DEL, 0)
                onCutOrDelete()
                val remainingSelection = conn.readSelectedLength()
                if (remainingSelection == 0) {
                    isSelectionLocked = false
                    selectionAnchor = null
                }
                TextEditExecutionResult(
                    isSelectionMode = isSelectionLocked,
                    selectedCharCount = remainingSelection
                )
            }

            TextEditPanelCommand.CLEAR_ALL -> {
                if (onClearAll != null) {
                    onClearAll()
                } else {
                    val snap = conn.readSnapshot()
                    if (snap != null && snap.text.isNotEmpty()) {
                        conn.setSelection(0, snap.text.length)
                        conn.commitText("")
                    } else {
                        conn.performContextMenuAction(android.R.id.selectAll)
                        conn.sendKeyEvent(KeyEvent.KEYCODE_DEL, 0)
                    }
                }
                isSelectionLocked = false
                selectionAnchor = null
                TextEditExecutionResult(
                    isSelectionMode = false,
                    selectedCharCount = 0
                )
            }
        }
    }

    private fun handleDirectionalMove(
        conn: TextEditConnection,
        keyCode: Int,
        computeTargetCursor: (text: String, activeCursor: Int) -> Int
    ): TextEditExecutionResult {
        val before = conn.readSnapshot()
        val selecting = isSelectionLocked
        val anchorBefore = if (selecting && before != null) {
            resolveAnchor(before, selectionAnchor).also { selectionAnchor = it }
        } else {
            null
        }
        val activeBefore = if (before != null) {
            if (selecting && anchorBefore != null) {
                resolveMovingCursor(before, anchorBefore)
            } else {
                before.selectionEnd.coerceIn(0, before.text.length)
            }
        } else {
            null
        }

        val metaState = if (selecting) KeyEvent.META_SHIFT_ON else 0
        conn.sendKeyEvent(keyCode, metaState)

        val after = conn.readSnapshot()
        if (before != null && activeBefore != null) {
            val expectedCursor = computeTargetCursor(before.text, activeBefore).coerceIn(0, before.text.length)
            if (selecting && anchorBefore != null) {
                val anchorClamped = anchorBefore.coerceIn(0, before.text.length)
                val needsFallback = if (after == null) {
                    true
                } else {
                    val hostMoved = after.selectionStart != before.selectionStart ||
                        after.selectionEnd != before.selectionEnd
                    val hostPreservedAnchor = after.selectionStart == anchorClamped ||
                        after.selectionEnd == anchorClamped
                    val hostKeptNonEmptyOrCollapsedToAnchor =
                        (after.selectionStart != after.selectionEnd) ||
                            (after.selectionStart == anchorClamped && expectedCursor == anchorClamped)
                    val hostSucceeded = hostMoved && hostPreservedAnchor && hostKeptNonEmptyOrCollapsedToAnchor
                    !hostSucceeded && (expectedCursor != activeBefore || !hostPreservedAnchor || !hostKeptNonEmptyOrCollapsedToAnchor)
                }
                if (needsFallback) {
                    conn.setSelection(anchorClamped, expectedCursor)
                }
            } else {
                val hostIgnoredMove = after != null &&
                    after.selectionStart == before.selectionStart &&
                    after.selectionEnd == before.selectionEnd &&
                    (expectedCursor != activeBefore || before.selectionStart != before.selectionEnd)
                if (hostIgnoredMove) {
                    conn.setSelection(expectedCursor, expectedCursor)
                }
            }
        }

        return TextEditExecutionResult(
            isSelectionMode = isSelectionLocked,
            selectedCharCount = conn.readSelectedLength()
        )
    }

    companion object {
        internal fun resolveAnchor(snapshot: TextEditSnapshot, existingAnchor: Int?): Int {
            val clampedExisting = existingAnchor?.coerceIn(0, snapshot.text.length)
            if (clampedExisting != null &&
                (clampedExisting == snapshot.selectionStart || clampedExisting == snapshot.selectionEnd)
            ) {
                return clampedExisting
            }
            return snapshot.selectionStart.coerceIn(0, snapshot.text.length)
        }

        internal fun resolveMovingCursor(snapshot: TextEditSnapshot, anchor: Int): Int {
            val len = snapshot.text.length
            val start = snapshot.selectionStart.coerceIn(0, len)
            val end = snapshot.selectionEnd.coerceIn(0, len)
            return when {
                start == anchor -> end
                end == anchor -> start
                else -> end
            }
        }

        internal fun computeHorizontalTarget(text: String, cursor: Int, delta: Int): Int {
            val c = cursor.coerceIn(0, text.length)
            if (delta < 0) {
                if (c <= 0) return 0
                return if (
                    c >= 2 &&
                    Character.isLowSurrogate(text[c - 1]) &&
                    Character.isHighSurrogate(text[c - 2])
                ) {
                    c - 2
                } else {
                    c - 1
                }
            }
            if (delta > 0) {
                if (c >= text.length) return text.length
                return if (
                    c + 1 < text.length &&
                    Character.isHighSurrogate(text[c]) &&
                    Character.isLowSurrogate(text[c + 1])
                ) {
                    c + 2
                } else {
                    c + 1
                }
            }
            return c
        }

        internal fun computeLineStart(text: String, cursor: Int): Int {
            val c = cursor.coerceIn(0, text.length)
            if (c == 0) return 0
            val prevNewline = text.lastIndexOf('\n', c - 1)
            return prevNewline + 1
        }

        internal fun computeLineEnd(text: String, cursor: Int): Int {
            val c = cursor.coerceIn(0, text.length)
            val nextNewline = text.indexOf('\n', c)
            return if (nextNewline < 0) text.length else nextNewline
        }

        internal fun computeVerticalTarget(text: String, cursor: Int, moveUp: Boolean): Int {
            val c = cursor.coerceIn(0, text.length)
            val curStart = computeLineStart(text, c)
            val curEnd = computeLineEnd(text, c)
            val col = c - curStart
            val rawTarget = if (moveUp) {
                if (curStart == 0) {
                    0
                } else {
                    val prevEnd = curStart - 1
                    val prevStart = computeLineStart(text, prevEnd)
                    (prevStart + col).coerceAtMost(prevEnd)
                }
            } else {
                if (curEnd >= text.length) {
                    text.length
                } else {
                    val nextStart = curEnd + 1
                    val nextEnd = computeLineEnd(text, nextStart)
                    (nextStart + col).coerceAtMost(nextEnd)
                }
            }
            return if (
                rawTarget in 1 until text.length &&
                Character.isLowSurrogate(text[rawTarget]) &&
                Character.isHighSurrogate(text[rawTarget - 1])
            ) {
                rawTarget - 1
            } else {
                rawTarget
            }
        }
    }
}
