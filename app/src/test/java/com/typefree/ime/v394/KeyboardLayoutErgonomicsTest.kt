package com.typefree.ime.v394

import android.text.InputType
import com.typefree.ime.ime.LanguageKeyAlignment
import com.typefree.ime.ime.NineGridErgonomicsPolicy
import com.typefree.ime.ime.QwertyKeyboardLayer
import com.typefree.ime.ime.shouldAutoPopNineGridNumberPad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KeyboardLayoutErgonomicsTest {

    private fun resolveProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main").exists()) {
            cwd
        } else {
            cwd.parentFile ?: cwd
        }
    }

    @Test
    fun `LanguageKeyAlignment defaults to LEFT_ALIGNED as primary ordinal and exposes RIGHT_ALIGNED`() {
        val values = LanguageKeyAlignment.entries
        assertEquals(2, values.size)
        assertEquals(LanguageKeyAlignment.LEFT_ALIGNED, values.first())
        assertEquals(LanguageKeyAlignment.RIGHT_ALIGNED, values[1])
    }

    @Test
    fun `shouldAutoPopNineGridNumberPad matches phone, integer, decimal, and datetime editors`() {
        // Telephone editor
        assertTrue(shouldAutoPopNineGridNumberPad(InputType.TYPE_CLASS_PHONE))

        // Pure integer number editor
        assertTrue(shouldAutoPopNineGridNumberPad(InputType.TYPE_CLASS_NUMBER))
        assertTrue(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_NORMAL
            )
        )

        // Decimal and signed numeric editors
        assertTrue(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            )
        )
        assertTrue(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            )
        )
        assertTrue(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or
                    InputType.TYPE_NUMBER_FLAG_SIGNED or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL
            )
        )

        // Datetime / date / time editors
        assertTrue(shouldAutoPopNineGridNumberPad(InputType.TYPE_CLASS_DATETIME))
        assertTrue(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE
            )
        )
        assertTrue(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
            )
        )
    }

    @Test
    fun `shouldAutoPopNineGridNumberPad rejects password PINs, text editors, null inputType, and disabled toggle`() {
        // Numeric password / PIN editors must NEVER auto-pop nine-grid if guarded as password
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            )
        )
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL or
                    InputType.TYPE_NUMBER_VARIATION_PASSWORD
            )
        )
        // Defensive guard for apps that bit-OR text password variations onto TYPE_CLASS_NUMBER
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
        )
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        )
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )
        )

        // Text password editors
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
        )
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        )
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )
        )

        // Ordinary text / multiline / email / URI / null editors
        assertFalse(shouldAutoPopNineGridNumberPad(InputType.TYPE_NULL))
        assertFalse(shouldAutoPopNineGridNumberPad(InputType.TYPE_CLASS_TEXT))
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            )
        )
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
        )
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            )
        )

        // User toggle disabled -> never auto-pop even on phone/decimal boxes
        assertFalse(shouldAutoPopNineGridNumberPad(InputType.TYPE_CLASS_PHONE, autoPopEnabled = false))
        assertFalse(shouldAutoPopNineGridNumberPad(InputType.TYPE_CLASS_NUMBER, autoPopEnabled = false))
        assertFalse(
            shouldAutoPopNineGridNumberPad(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
                autoPopEnabled = false
            )
        )
    }

    @Test
    fun `Scheme A layer transitions respect preferredNineGridNumberPad and 1-step return to MAIN`() {
        assertEquals(
            QwertyKeyboardLayer.MAIN,
            NineGridErgonomicsPolicy.resolveInitialQwertyLayer(autoPopNineGridNumberPad = false)
        )
        assertEquals(
            QwertyKeyboardLayer.NUMBER_NINE_GRID,
            NineGridErgonomicsPolicy.resolveInitialQwertyLayer(autoPopNineGridNumberPad = true)
        )

        // Tapping Slot-1 `123` from MAIN enters horizontal symbols by default, or 9-Pad directly when preferred
        assertEquals(
            QwertyKeyboardLayer.SYMBOL_HORIZONTAL,
            NineGridErgonomicsPolicy.resolveLayerOnTapBottomLeft123(
                currentLayer = QwertyKeyboardLayer.MAIN,
                preferredNineGridNumberPad = false
            )
        )
        assertEquals(
            QwertyKeyboardLayer.NUMBER_NINE_GRID,
            NineGridErgonomicsPolicy.resolveLayerOnTapBottomLeft123(
                currentLayer = QwertyKeyboardLayer.MAIN,
                preferredNineGridNumberPad = true
            )
        )

        // Tapping Slot-1 `返回`/`ABC` from either number/symbol layer steps straight back to MAIN
        assertEquals(
            QwertyKeyboardLayer.MAIN,
            NineGridErgonomicsPolicy.resolveLayerOnTapBottomLeft123(
                currentLayer = QwertyKeyboardLayer.SYMBOL_HORIZONTAL,
                preferredNineGridNumberPad = false
            )
        )
        assertEquals(
            QwertyKeyboardLayer.MAIN,
            NineGridErgonomicsPolicy.resolveLayerOnTapBottomLeft123(
                currentLayer = QwertyKeyboardLayer.NUMBER_NINE_GRID,
                preferredNineGridNumberPad = true
            )
        )

        assertEquals(
            listOf("+", "-", "×", "÷", ":", "¥", "@", "%", "#", "=", "(", ")", "/", "~"),
            NineGridErgonomicsPolicy.NINE_GRID_SIDE_SYMBOLS
        )
        assertEquals(
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")),
            NineGridErgonomicsPolicy.NINE_GRID_DIGIT_ROWS
        )
    }

    @Test
    fun `Component signatures and regression guards hold across Nine-Grid, QWERTY, T9, and TopBar`() {
        val root = resolveProjectRoot()

        val sharedPadSrc = File(root, "app/src/main/java/com/typefree/ime/ime/SharedNineGridNumberPad.kt").readText()
        assertTrue(sharedPadSrc.contains("fun SharedNineGridNumberPad("))
        assertTrue(sharedPadSrc.contains("tr(\"返回\", \"ABC\", \"返回\")"))
        assertTrue(sharedPadSrc.contains("tr(\"横排\", \"123#\", \"橫排\")"))
        assertTrue(sharedPadSrc.contains("onOpenEmojiPanel: (() -> Unit)? = null"))
        assertTrue(sharedPadSrc.contains("onOpenSymbolPanel: (() -> Unit)? = null"))
        assertTrue(sharedPadSrc.contains("TypeFreeIcons.EmojiSmile"))
        assertTrue(sharedPadSrc.contains("tr(\"符号\", \"Sym\", \"符號\")"))

        val qwertySrc = File(root, "app/src/main/java/com/typefree/ime/ime/BuiltInQwertyKeyboard.kt").readText()
        assertTrue(qwertySrc.contains("languageKeyAlignment: LanguageKeyAlignment = LanguageKeyAlignment.LEFT_ALIGNED"))
        assertTrue(qwertySrc.contains("preferredNineGridNumberPad: Boolean = false"))
        assertTrue(qwertySrc.contains("autoPopNineGridNumberPad: Boolean = false"))
        assertTrue(qwertySrc.contains("onPreferredNineGridChanged: (Boolean) -> Unit = {}"))
        assertTrue(qwertySrc.contains("onNumberLayerStateChanged: (isNumberLayer: Boolean, isNineGrid: Boolean) -> Unit"))
        assertTrue(qwertySrc.contains("externalNineGridOverride: Boolean? = null"))
        assertTrue(qwertySrc.contains("TypeFreeIcons.EmojiSmile"))
        assertTrue(qwertySrc.contains("tr(\"符号\", \"Sym\", \"符號\")"))
        assertTrue(qwertySrc.contains("onOpenExpressionPanel(ExpressionTab.SYMBOL)"))
        assertFalse(qwertySrc.contains("height(44.dp)"))

        val t9Src = File(root, "app/src/main/java/com/typefree/ime/ime/BuiltInT9Keyboard.kt").readText()
        assertTrue(t9Src.contains("languageKeyAlignment: LanguageKeyAlignment = LanguageKeyAlignment.LEFT_ALIGNED"))
        assertTrue(t9Src.contains("onNumberLayerStateChanged: (isNumberLayer: Boolean, isNineGrid: Boolean) -> Unit"))
        assertTrue(t9Src.contains("SharedNineGridNumberPad("))
        assertTrue(t9Src.contains("FontWeight.Normal"))

        val exprSrc = File(root, "app/src/main/java/com/typefree/ime/ime/panels/ExpressionSymbolPanel.kt").readText()
        assertTrue(exprSrc.contains("StandaloneSymbolPanel("))
        assertTrue(exprSrc.contains("mutableStateOf(EmojiCategory.RECENT)"))
        assertTrue(exprSrc.contains("listOf(ExpressionTab.EMOJI, ExpressionTab.KAOMOJI)"))

        val topBarSrc = File(root, "app/src/main/java/com/typefree/ime/ime/chrome/TypeFreeTopBar.kt").readText()
        assertTrue(topBarSrc.contains("isNumberLayerActive: Boolean = false"))
        assertTrue(topBarSrc.contains("isNineGridNumberPad: Boolean = false"))
        assertTrue(topBarSrc.contains("onSelectNineGridNumberPad: (Boolean) -> Unit = {}"))
        assertTrue(topBarSrc.contains("tr(\"横排数符\", \"Row\", \"橫排數符\")"))
        assertTrue(topBarSrc.contains("tr(\"九宫数字\", \"9-Pad\", \"九宮數字\")"))
    }
}
