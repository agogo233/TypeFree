package com.typefree.core.ime

import com.typefree.core.ime.clipboard.ClipboardBigBangTokenizer
import com.typefree.core.ime.predict.PassiveCalculatorHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreDeduplicatedHelpersTest {

    @Test
    fun `ClipboardBigBangTokenizer segments Chinese phrases and preserves entities`() {
        val sms = "【丰巢】凭取件码3-2-1048到软件园南门取件，有问题联系 user@example.com"
        val tokens = ClipboardBigBangTokenizer.tokenize(sms)
        assertTrue(tokens.any { it.text == "3-2-1048" && it.isEntity })
        assertTrue(tokens.any { it.text == "user@example.com" && it.isEntity })
        val entityIndices = tokens.filter { it.isEntity }.map { it.index }.toSet()
        assertEquals("3-2-1048 user@example.com", ClipboardBigBangTokenizer.joinSelectedTokens(tokens, entityIndices))
    }

    @Test
    fun `PassiveCalculatorHelper evaluates trailing expressions and ignores identifiers`() {
        val res = PassiveCalculatorHelper.evaluateTrailing("单价(35+15)*2=")
        assertEquals("(35+15)*2", res?.expression)
        assertEquals("100", res?.formattedResult)
        assertEquals(true, res?.endsWithEquals)
        assertNull(PassiveCalculatorHelper.evaluateTrailing("var_1+2"))
        assertNull(PassiveCalculatorHelper.evaluateTrailing("a=50"))
    }
}
