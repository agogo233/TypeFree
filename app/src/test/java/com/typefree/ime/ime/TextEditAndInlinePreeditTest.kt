package com.typefree.ime.ime

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.TopBarToolIds
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.ui.screens.KeyGestureActionKind
import com.typefree.ime.ui.screens.KeyGestureBindingSpec
import com.typefree.ime.ui.screens.KeyGestureConfigCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextEditAndInlinePreeditTest {

    private class FakeTextEditConnection(
        var text: String,
        var selStart: Int,
        var selEnd: Int = selStart,
        private val honorShiftDpad: Boolean = true,
        private val honorHomeEnd: Boolean = true,
        private val contextMenuSuccess: Boolean = true
    ) : TextEditConnection {
        val sentKeyEvents = mutableListOf<Pair<Int, Int>>()
        val contextActions = mutableListOf<Int>()

        override fun readSnapshot(): TextEditSnapshot =
            TextEditSnapshot(text = text, selectionStart = selStart, selectionEnd = selEnd)

        override fun readSelectedLength(): Int = kotlin.math.abs(selEnd - selStart)

        override fun sendKeyEvent(keyCode: Int, metaState: Int): Boolean {
            sentKeyEvents += (keyCode to metaState)
            val shift = (metaState and KeyEvent.META_SHIFT_ON) != 0
            if (shift && !honorShiftDpad) {
                // Simulate WebView / OEM EditText ignoring META_SHIFT_ON on DPAD/Home/End
                return true
            }
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val next = (selEnd - 1).coerceAtLeast(0)
                    if (shift) selEnd = next else { selStart = next; selEnd = next }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val next = (selEnd + 1).coerceAtMost(text.length)
                    if (shift) selEnd = next else { selStart = next; selEnd = next }
                }
                KeyEvent.KEYCODE_MOVE_HOME -> {
                    if (!honorHomeEnd) return true
                    val lineStart = text.lastIndexOf('\n', (selEnd - 1).coerceAtLeast(0)) + 1
                    val target = if (selEnd == 0) 0 else lineStart
                    if (shift) selEnd = target else { selStart = target; selEnd = target }
                }
                KeyEvent.KEYCODE_MOVE_END -> {
                    if (!honorHomeEnd) return true
                    val nl = text.indexOf('\n', selEnd)
                    val target = if (nl < 0) text.length else nl
                    if (shift) selEnd = target else { selStart = target; selEnd = target }
                }
                KeyEvent.KEYCODE_DEL -> {
                    if (selStart != selEnd) {
                        val s = minOf(selStart, selEnd)
                        val e = maxOf(selStart, selEnd)
                        text = text.removeRange(s, e)
                        selStart = s; selEnd = s
                    } else if (selStart > 0) {
                        text = text.removeRange(selStart - 1, selStart)
                        selStart -= 1; selEnd = selStart
                    }
                }
            }
            return true
        }

        override fun setSelection(start: Int, end: Int): Boolean {
            selStart = start.coerceIn(0, text.length)
            selEnd = end.coerceIn(0, text.length)
            return true
        }

        override fun performContextMenuAction(id: Int): Boolean {
            contextActions += id
            if (!contextMenuSuccess) return false
            when (id) {
                android.R.id.selectAll -> {
                    selStart = 0; selEnd = text.length
                }
                android.R.id.cut -> {
                    val s = minOf(selStart, selEnd)
                    val e = maxOf(selStart, selEnd)
                    text = text.removeRange(s, e)
                    selStart = s; selEnd = s
                }
            }
            return true
        }

        override fun commitText(text: String): Boolean {
            val s = minOf(selStart, selEnd)
            val e = maxOf(selStart, selEnd)
            this.text = this.text.substring(0, s) + text + this.text.substring(e)
            selStart = s + text.length
            selEnd = selStart
            return true
        }
    }

    @Test
    fun `selection lock expands selection with native Shift+DPAD and collapses on unlock`() {
        val conn = FakeTextEditConnection(text = "hello world", selStart = 5, honorShiftDpad = true)
        val controller = TextEditPanelController()

        val lockRes = controller.executeWithConnection(TextEditPanelCommand.TOGGLE_SELECT_LOCK, conn)
        assertTrue(lockRes.isSelectionMode)
        assertEquals(0, lockRes.selectedCharCount)

        val r1 = controller.executeWithConnection(TextEditPanelCommand.MOVE_RIGHT, conn)
        val r2 = controller.executeWithConnection(TextEditPanelCommand.MOVE_RIGHT, conn)
        assertTrue(r2.isSelectionMode)
        assertEquals(2, r2.selectedCharCount)
        assertEquals(5, conn.selStart)
        assertEquals(7, conn.selEnd)
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT to KeyEvent.META_SHIFT_ON, conn.sentKeyEvents.last())

        val unlockRes = controller.executeWithConnection(TextEditPanelCommand.TOGGLE_SELECT_LOCK, conn)
        assertFalse(unlockRes.isSelectionMode)
        assertEquals(0, unlockRes.selectedCharCount)
    }

    @Test
    fun `WebView ignoring Shift+DPAD falls back to ExtractedText setSelection for horizontal and vertical moves`() {
        val conn = FakeTextEditConnection(
            text = "abcde\nfghij\nklmno",
            selStart = 2,
            honorShiftDpad = false,
            honorHomeEnd = false
        )
        val controller = TextEditPanelController()

        controller.executeWithConnection(TextEditPanelCommand.TOGGLE_SELECT_LOCK, conn)
        val rightRes = controller.executeWithConnection(TextEditPanelCommand.MOVE_RIGHT, conn)
        assertEquals(1, rightRes.selectedCharCount)
        assertEquals(2, conn.selStart)
        assertEquals(3, conn.selEnd)

        val downRes = controller.executeWithConnection(TextEditPanelCommand.MOVE_DOWN, conn)
        // Line 2 column 3 => index 6 + 3 = 9, anchor 2 => 7 chars selected
        assertEquals(7, downRes.selectedCharCount)
        assertEquals(2, conn.selStart)
        assertEquals(9, conn.selEnd)

        val endRes = controller.executeWithConnection(TextEditPanelCommand.LINE_END, conn)
        // End of line 2 ("fghij") is index 11, anchor 2 => 9 chars selected
        assertEquals(9, endRes.selectedCharCount)
        assertEquals(11, conn.selEnd)
    }

    @Test
    fun `empty selection copy returns hint toast and non-empty cut clears selection lock`() {
        val conn = FakeTextEditConnection(text = "你好世界", selStart = 2)
        val controller = TextEditPanelController()

        val emptyCopy = controller.executeWithConnection(TextEditPanelCommand.COPY, conn, lang = AppLang.ZH_CN)
        assertNotNull(emptyCopy.toastMessage)
        assertTrue(conn.contextActions.isEmpty())

        val allRes = controller.executeWithConnection(TextEditPanelCommand.SELECT_ALL, conn)
        assertTrue(allRes.isSelectionMode)
        assertEquals(4, allRes.selectedCharCount)

        var cutNotified = false
        val cutRes = controller.executeWithConnection(
            TextEditPanelCommand.CUT,
            conn,
            onCutOrDelete = { cutNotified = true }
        )
        assertFalse(cutRes.isSelectionMode)
        assertEquals(0, cutRes.selectedCharCount)
        assertEquals("", conn.text)
        assertTrue(cutNotified)
    }

    @Test
    fun `paste and undo fall back cleanly when host context menu actions return false`() {
        val conn = FakeTextEditConnection(text = "abc", selStart = 3, contextMenuSuccess = false)
        val controller = TextEditPanelController()

        var pastedViaCallback: String? = null
        controller.executeWithConnection(
            TextEditPanelCommand.PASTE,
            conn,
            readClipboardText = { "XYZ" },
            onCommitFallbackPaste = { pastedViaCallback = it }
        )
        assertEquals("XYZ", pastedViaCallback)

        var undoCalled = false
        controller.executeWithConnection(
            TextEditPanelCommand.UNDO,
            conn,
            onFallbackUndo = {
                undoCalled = true
                true
            }
        )
        assertTrue(undoCalled)
    }

    @Test
    fun `inline preedit compatibility accepts QQ NO_SUGGESTIONS and filter fields while rejecting terminals, passwords, URIs`() {
        val normalText = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        val qqChatText = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val qqSearchFilter = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_FILTER or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

        assertTrue(TypingController.isInlinePreeditHostCompatible("com.tencent.mm", normalText, 0))
        assertTrue(TypingController.isInlinePreeditHostCompatible("com.tencent.mobileqq", qqChatText, 0))
        assertTrue(TypingController.isInlinePreeditHostCompatible("com.tencent.mobileqq", qqSearchFilter, 0))
        assertFalse(TypingController.isInlinePreeditHostCompatible("com.termux", normalText, 0))
        assertFalse(TypingController.isInlinePreeditHostCompatible("com.tencent.mm", InputType.TYPE_NULL, 0))
        assertFalse(
            TypingController.isInlinePreeditHostCompatible(
                "com.tencent.mm",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                0
            )
        )
        assertFalse(
            TypingController.isInlinePreeditHostCompatible(
                "com.tencent.mm",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
                0
            )
        )
        assertFalse(
            TypingController.isInlinePreeditHostCompatible(
                "com.tencent.mm",
                normalText,
                EditorInfo.IME_FLAG_FORCE_ASCII
            )
        )
    }

    @Test
    fun `comma and period built-in gesture defaults, custom overrides, and explicit disable round-trip to IME runtime`() {
        val def = KeyGestureConfigCodec.defaultProfile(isChinese = true)
        assertEquals(26, def.swipeUp.size)
        assertFalse(KeyGestureConfigCodec.isKeyGestureCustomized(def, def, ','))
        assertFalse(KeyGestureConfigCodec.isKeyGestureCustomized(def, def, '.'))

        // Built-in defaults match actual runtime behavior (not NONE)
        val commaUpCn = KeyGestureConfigCodec.defaultBottomRowGesture(
            ',', KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_UP, isChinese = true
        )
        assertEquals(KeyGestureActionKind.COMMIT_TEXT, commaUpCn.type)
        assertEquals(";", commaUpCn.text)
        val commaUpEn = KeyGestureConfigCodec.defaultBottomRowGesture(
            ',', KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_UP, isChinese = false
        )
        assertEquals(KeyGestureActionKind.NONE, commaUpEn.type)
        val periodUp = KeyGestureConfigCodec.defaultBottomRowGesture(
            '.', KeyGestureConfigCodec.BottomRowGestureSlot.SWIPE_UP, isChinese = true
        )
        assertEquals(KeyGestureActionKind.COMMIT_TEXT, periodUp.type)
        assertEquals("/", periodUp.text)
        val periodLongTempSp = KeyGestureConfigCodec.defaultBottomRowGesture(
            '.', KeyGestureConfigCodec.BottomRowGestureSlot.LONG_PRESS, isChinese = true, periodHoldTempShuangpin = true
        )
        assertEquals("'", periodLongTempSp.text)
        val periodLongPlain = KeyGestureConfigCodec.defaultBottomRowGesture(
            '.', KeyGestureConfigCodec.BottomRowGestureSlot.LONG_PRESS, isChinese = true, periodHoldTempShuangpin = false
        )
        assertEquals(".", periodLongPlain.text)

        // Explicit disable on `,` swipe-up AND custom override on `.` swipe-up must survive JSON -> IME runtime
        val edited = def.copy(
            swipeUp = def.swipeUp.toMutableMap().apply {
                put(',', KeyGestureBindingSpec(KeyGestureActionKind.NONE))
                put('.', KeyGestureBindingSpec(KeyGestureActionKind.COMMIT_TEXT, text = "？", label = "？"))
            }
        )
        assertTrue(KeyGestureConfigCodec.isKeyGestureCustomized(edited, def, ','))
        assertTrue(KeyGestureConfigCodec.isKeyGestureCustomized(edited, def, '.'))

        val deltaJson = KeyGestureConfigCodec.toDeltaJson(edited, isChinese = true)
        assertTrue(deltaJson.isNotBlank())

        // Runtime parser (KeyGestureConfig.fromJson) must preserve both `,` (explicit NONE) and `.` (custom "？")
        val runtimeProfile = KeyGestureConfig.fromJson(
            deltaJson,
            KeyGestureConfig.defaultProfile(isChinese = true, showNumberRow = false)
        )
        assertTrue(runtimeProfile.hasExplicitSwipeUp(','))
        assertNull(runtimeProfile.resolveSwipeUp(','))
        assertFalse(runtimeProfile.hasExplicitLongPress(','))
        assertTrue(runtimeProfile.hasExplicitSwipeUp('.'))
        assertEquals("？", runtimeProfile.resolveSwipeUp('.')?.text)

        // Settings UI parser must also round-trip the explicit NONE override
        val uiDecoded = KeyGestureConfigCodec.fromJsonOrDefault(deltaJson, isChinese = true)
        assertEquals(KeyGestureActionKind.NONE, uiDecoded.swipeUp[',']?.type)
        assertEquals("？", uiDecoded.swipeUp['.']?.text)
        assertTrue(KeyGestureConfigCodec.isKeyGestureCustomized(uiDecoded, def, ','))
    }

    @Test
    fun `space-adjacent symbol helpers and TopBar TEXT_EDIT customization work cleanly`() {
        val defaults = AppSettings()
        assertEquals("，", defaults.resolvedSpaceLeftSymbol(isChinese = true))
        assertEquals(",", defaults.resolvedSpaceLeftSymbol(isChinese = false))
        assertEquals("。", defaults.resolvedSpaceRightSymbol(isChinese = true))
        assertEquals(".", defaults.resolvedSpaceRightSymbol(isChinese = false))
        assertFalse(defaults.hasCustomSpaceAdjacentSymbols())

        val customized = defaults.copy(
            qwertySpaceLeftCnSymbol = "、",
            qwertySpaceRightEnSymbol = "/"
        )
        assertEquals("、", customized.resolvedSpaceLeftSymbol(isChinese = true))
        assertEquals(",", customized.resolvedSpaceLeftSymbol(isChinese = false))
        assertEquals("。", customized.resolvedSpaceRightSymbol(isChinese = true))
        assertEquals("/", customized.resolvedSpaceRightSymbol(isChinese = false))
        assertTrue(customized.hasCustomSpaceAdjacentSymbols())

        assertTrue(TopBarToolIds.TEXT_EDIT in TopBarToolIds.ALLOWED_LEFT_IDS)
        val pinned = defaults.withToggledTopBarTool(TopBarToolIds.TEXT_EDIT)
        assertTrue(pinned.isTopBarToolPinned(TopBarToolIds.TEXT_EDIT))
        assertEquals(listOf(TopBarToolIds.CLIPBOARD, TopBarToolIds.TEXT_EDIT), pinned.resolvedTopBarLeftTools())
    }
}
