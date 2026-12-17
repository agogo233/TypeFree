package com.typefree.core.ime

import com.typefree.core.ime.policy.DesktopHostCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-E3 (Part A): Virtual host editor state machine simulation tests across
 * `STANDARD_NATIVE`, `ASYNC_CHROMIUM_ELECTRON`, and `AUTO_PAIR_IDE` personas.
 */
class VirtualHostEditorSimulatorTest {

    @Test
    fun `scenario 1 native host paired brackets double delete when empty vs single delete when non empty`() {
        val host = VirtualHostEditorSimulator(VirtualHostPersona.STANDARD_NATIVE)
        val driver = SimulatedHostImeDriver(host)
        assertEquals(DesktopHostCategory.NATIVE_STANDARD, driver.compatRule.category)

        // 1A. Type `[` -> `【】` centered at caret=1, then immediate Backspace double-deletes both brackets
        val pairResp = driver.sendIdleKey(SimKeyInput("["))
        assertTrue(pairResp.handled)
        assertEquals("【】", host.text())
        assertEquals(1, host.caret)

        val doubleDel = driver.sendIdleKey(SimKeyInput("Backspace"))
        assertTrue(doubleDel.handled)
        assertEquals(1, doubleDel.deleteBackwardCount)
        assertEquals(1, doubleDel.deleteForwardCount)
        assertEquals("", host.text())
        assertEquals(0, host.caret)

        // 1B. Type `[` -> `【】`, insert `测` -> `【测|】`, Backspace MUST only delete `测` and preserve `】`
        driver.sendIdleKey(SimKeyInput("["))
        assertEquals("【】", host.text())
        assertEquals(1, host.caret)

        driver.sendIdleKey(SimKeyInput("测"))
        assertEquals("【测】", host.text())
        assertEquals(2, host.caret)

        val singleDel = driver.sendIdleKey(SimKeyInput("Backspace"))
        assertFalse("Non-empty bracket backspace must not double-delete right bracket", singleDel.handled)
        assertEquals("【】", host.text())
        assertEquals(1, host.caret)
    }

    @Test
    fun `scenario 2 async chromium host blocks bare backspace reedit allows explicit ctrl backspace and prevents ghost chars`() {
        val clock = VirtualFakeClock(20_000L)
        val host = VirtualHostEditorSimulator(VirtualHostPersona.ASYNC_CHROMIUM_ELECTRON)
        val driver = SimulatedHostImeDriver(host = host, clock = clock)

        assertEquals(DesktopHostCategory.CHROMIUM_WEBVIEW, driver.compatRule.category)
        assertFalse(driver.compatRule.allowAutoBackspaceReedit)
        assertTrue(driver.compatRule.allowExplicitReeditShortcut)
        assertTrue(driver.compatRule.requireConfirmedPairForDoubleDelete)

        // 2A. Simulate preedit commit followed by focus-switch 50ms null context + stray async Backspace
        driver.setComposing("nihao")
        assertEquals("nihao", host.preedit)
        host.focusSwitchCountdownMs = 45L
        assertNull("Chromium host must report null context within 50ms focus switch window", host.cursorBeforeText())
        host.strayAsyncBackspaceOnPreeditClear = true

        driver.commitComposed(rawCode = "nihao", text = "你好")
        assertEquals(1, host.strayBackspaceInjectedCount)
        assertEquals("", host.preedit)
        assertEquals("你好", host.text())

        // Single Backspace on Chromium MUST NOT trigger reedit (no ghost preedit); only normal single-char delete
        clock.advance(200L)
        val bareBs = driver.sendIdleKey(SimKeyInput("Backspace"))
        assertFalse("Bare Backspace must not trigger auto-reedit on Chromium", bareBs.handled)
        assertEquals("", host.preedit)
        assertEquals("你", host.text())

        // 2B. Chromium must also refuse unconfirmed pair double-delete when context is null
        driver.sendIdleKey(SimKeyInput("["))
        assertEquals("你【】", host.text())
        assertEquals(2, host.caret)
        val unconfirmedBs = driver.sendIdleKey(SimKeyInput("Backspace"))
        assertFalse("Unconfirmed null-context Chromium must not double-delete right bracket", unconfirmedBs.handled)
        assertEquals("你】", host.text())

        // 2C. Restore stable context -> commit `测试` at caret=1 (`你|】`) -> explicit Ctrl+Backspace cleanly re-edits with zero ghost Hanzi
        host.focusSwitchCountdownMs = null
        assertEquals(1, host.caret)
        driver.setComposing("ceshi")
        driver.commitComposed(rawCode = "ceshi", text = "测试")
        assertEquals("你测试】", host.text())
        assertEquals(3, host.caret)

        clock.advance(500L)
        val explicitReedit = driver.sendIdleKey(SimKeyInput("Backspace", ctrl = true))
        assertTrue("Explicit Ctrl+Backspace must re-edit on Chromium", explicitReedit.handled)
        assertEquals(2, explicitReedit.deleteBackwardCount)
        assertEquals("ceshi", host.preedit)
        assertEquals("你】", host.text())
        assertEquals(1, host.caret)
    }

    @Test
    fun `scenario 3 auto pair IDE host produces exact single pair for open paren and intercepts passthrough Tab`() {
        val host = VirtualHostEditorSimulator(VirtualHostPersona.AUTO_PAIR_IDE)
        val driver = SimulatedHostImeDriver(host)

        assertEquals(DesktopHostCategory.IDE_OR_TERMINAL, driver.compatRule.category)
        assertFalse(driver.compatRule.allowAutoPairPunct)
        assertTrue(driver.compatRule.defaultEnglishMode)

        // Pressing `(` yields strictly `()` (not `(())`) with caret centered at 1
        val parenResp = driver.sendIdleKey(SimKeyInput("("))
        assertFalse("IDE host compat policy must delegate `(` pairing to host", parenResp.handled)
        assertEquals("()", host.text())
        assertEquals(1, host.caret)

        // Pressing `Tab` passes through so IDE intercepts it
        val tabResp = driver.sendIdleKey(SimKeyInput("Tab"))
        assertFalse(tabResp.handled)
        assertEquals(1, host.tabInterceptedCount)
        assertEquals("()", host.text())

        // Contrast check: ignoring compat policy causes the classic `(())` double-pairing bug
        val buggyHost = VirtualHostEditorSimulator(VirtualHostPersona.AUTO_PAIR_IDE)
        val buggyDriver = SimulatedHostImeDriver(buggyHost, ignoreCompatPolicyForAutoPair = true)
        buggyDriver.sendIdleKey(SimKeyInput("("))
        assertEquals("(())", buggyHost.text())
    }

    @Test
    fun `scenario 4 double tap punct flip tracker flips at 320ms preserves at 700ms and never flips question or bang`() {
        val clock = VirtualFakeClock(50_000L)
        val host = VirtualHostEditorSimulator(VirtualHostPersona.STANDARD_NATIVE, initialText = "你好")
        val driver = SimulatedHostImeDriver(
            host = host,
            clock = clock,
            doubleTapPunctFlipEnabled = true
        )

        // 320ms double-tap `.` flips `。` -> `.`
        driver.sendIdleKey(SimKeyInput("."))
        assertEquals("你好。", host.text())
        clock.advance(320L)
        val flipResp = driver.sendIdleKey(SimKeyInput("."))
        assertEquals(1, flipResp.deleteBackwardCount)
        assertEquals(".", flipResp.commitText)
        assertEquals("你好.", host.text())

        // 700ms (> 500ms window) preserves `。。`
        val slowHost = VirtualHostEditorSimulator(VirtualHostPersona.STANDARD_NATIVE, initialText = "测试")
        val slowClock = VirtualFakeClock(60_000L)
        val slowDriver = SimulatedHostImeDriver(
            host = slowHost,
            clock = slowClock,
            doubleTapPunctFlipEnabled = true
        )
        slowDriver.sendIdleKey(SimKeyInput("."))
        slowClock.advance(700L)
        slowDriver.sendIdleKey(SimKeyInput("."))
        assertEquals("测试。。", slowHost.text())

        // `？？` and `！！` MUST NEVER flip even at 120ms
        val qHost = VirtualHostEditorSimulator(VirtualHostPersona.STANDARD_NATIVE, initialText = "为什么")
        val qClock = VirtualFakeClock(70_000L)
        val qDriver = SimulatedHostImeDriver(host = qHost, clock = qClock, doubleTapPunctFlipEnabled = true)
        qDriver.sendIdleKey(SimKeyInput("?"))
        qClock.advance(120L)
        qDriver.sendIdleKey(SimKeyInput("?"))
        assertEquals("为什么？？", qHost.text())

        qClock.advance(120L)
        qDriver.sendIdleKey(SimKeyInput("!"))
        qClock.advance(120L)
        qDriver.sendIdleKey(SimKeyInput("!"))
        assertEquals("为什么？？！！", qHost.text())

        // On Chromium host (`allowAutoBackspaceReedit == false`), fast 200ms `.` backs off safely
        val chromiumHost = VirtualHostEditorSimulator(VirtualHostPersona.ASYNC_CHROMIUM_ELECTRON, initialText = "微信")
        val chromiumClock = VirtualFakeClock(80_000L)
        val chromiumDriver = SimulatedHostImeDriver(
            host = chromiumHost,
            clock = chromiumClock,
            doubleTapPunctFlipEnabled = true
        )
        chromiumDriver.sendIdleKey(SimKeyInput("."))
        chromiumClock.advance(200L)
        chromiumDriver.sendIdleKey(SimKeyInput("."))
        assertEquals("微信。。", chromiumHost.text())
    }

    @Test
    fun `scenario 5 utf16 surrogate Ext-B Hanzi and ZWJ or skin tone emoji backspace leaves zero corruption`() {
        val extB = "\uD842\uDFB7" // 𠮷 (U+20BB7, 2 UTF-16 code units)
        val zwjFamily = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66" // 👨‍👩‍👧‍👦 (11 UTF-16 code units)
        val thumbsLight = "\uD83D\uDC4D\uD83C\uDFFB" // 👍🏻 (4 UTF-16 code units)

        // 5A. Ext-B Hanzi `𠮷` deletion between `汉` and `字`
        val host1 = VirtualHostEditorSimulator(VirtualHostPersona.STANDARD_NATIVE, initialText = "汉${extB}字")
        host1.setCaret(1 + extB.length)
        host1.deleteBackwardGraphemes(1)
        assertEquals("汉字", host1.text())
        assertEquals(0, host1.replacementCharCount())
        assertFalse(host1.hasUnpairedSurrogate())

        // 5B. ZWJ family emoji `👨‍👩‍👧‍👦` atomic single backspace between `家` and `庭`
        val host2 = VirtualHostEditorSimulator(VirtualHostPersona.STANDARD_NATIVE, initialText = "家${zwjFamily}庭")
        host2.setCaret(1 + zwjFamily.length)
        host2.deleteBackwardGraphemes(1)
        assertEquals("家庭", host2.text())
        assertEquals(0, host2.replacementCharCount())
        assertFalse(host2.hasUnpairedSurrogate())

        // 5C. Skin-tone modified emoji `👍🏻` atomic single backspace between `赞` and `好`
        val host3 = VirtualHostEditorSimulator(VirtualHostPersona.STANDARD_NATIVE, initialText = "赞${thumbsLight}好")
        host3.setCaret(1 + thumbsLight.length)
        host3.deleteBackwardGraphemes(1)
        assertEquals("赞好", host3.text())
        assertEquals(0, host3.replacementCharCount())
        assertFalse(host3.hasUnpairedSurrogate())

        // 5D. Sequential backspace across mixed ASCII + BMP Hanzi + Ext-B + ZWJ + Skin-tone
        val host4 = VirtualHostEditorSimulator(
            VirtualHostPersona.STANDARD_NATIVE,
            initialText = "前${extB}${zwjFamily}${thumbsLight}"
        )
        val expectedSteps = listOf(
            "前${extB}${zwjFamily}",
            "前${extB}",
            "前",
            ""
        )
        for (expected in expectedSteps) {
            host4.deleteBackwardGraphemes(1)
            assertEquals(expected, host4.text())
            assertEquals("U+FFFD count must remain 0", 0, host4.replacementCharCount())
            assertFalse("Buffer must never contain unpaired UTF-16 surrogates", host4.hasUnpairedSurrogate())
        }
    }
}
