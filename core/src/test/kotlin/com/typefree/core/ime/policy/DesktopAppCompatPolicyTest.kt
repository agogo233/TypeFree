package com.typefree.core.ime.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DesktopAppCompatPolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun builtInMatrix_classifiesNativeStandardHostsWithFullCapabilities() {
        val policy = DesktopAppCompatPolicy.default()
        val nativeHosts = listOf(
            null,
            "",
            "   ",
            "notepad.exe",
            "WINWORD.EXE",
            "com.apple.TextEdit",
            "com.apple.Notes"
        )
        for (host in nativeHosts) {
            val rule = policy.resolve(host)
            assertEquals("Expected NATIVE_STANDARD for $host", DesktopHostCategory.NATIVE_STANDARD, rule.category)
            assertFalse(rule.defaultEnglishMode)
            assertTrue(rule.allowAutoBackspaceReedit)
            assertTrue(rule.allowExplicitReeditShortcut)
            assertTrue(rule.allowAutoPairPunct)
            assertFalse(rule.requireConfirmedPairForDoubleDelete)
            assertTrue(rule.allowAutoSpaceCjkLatin)
            assertTrue(rule.allowEnglishCompletionPopup)
            assertEquals(3_000L, rule.autoReeditWindowMs)
            assertEquals(15_000L, rule.explicitReeditWindowMs)
        }
    }

    @Test
    fun builtInMatrix_classifiesChromiumElectronWebViewHosts() {
        val policy = DesktopAppCompatPolicy.default()
        val chromiumHosts = listOf(
            "com.google.Chrome",
            "com.microsoft.edgemac",
            "org.mozilla.firefox",
            "com.alibaba.DingTalkMac",
            "com.electron.mycustomapp",
            "com.bytedance.feishu",
            "com.bytedance.doubao",
            "net.cozic.joplin-desktop",
            "chrome.exe",
            "MSEdge.EXE",
            "dingtalk.exe",
            "feishu.exe",
            "Doubao.exe",
            "yuanbao.exe",
            "kimi.exe",
            "joplin.exe",
            "siyuan.exe",
            "typora.exe",
            "QQ.exe",
            "WeChat.exe",
            "zcode.exe",
            "C:\\Users\\dev\\AppData\\Local\\Programs\\ZCode\\ZCode.exe",
            "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe"
        )
        for (host in chromiumHosts) {
            val rule = policy.resolve(host)
            assertEquals("Expected CHROMIUM_WEBVIEW for $host", DesktopHostCategory.CHROMIUM_WEBVIEW, rule.category)
            assertFalse(rule.defaultEnglishMode)
            assertFalse("Auto Backspace reedit must be disabled for $host", rule.allowAutoBackspaceReedit)
            assertTrue("Explicit shortcut reedit must remain enabled for $host", rule.allowExplicitReeditShortcut)
            assertTrue(rule.allowAutoPairPunct)
            assertTrue("Double-delete must require pair confirmation for $host", rule.requireConfirmedPairForDoubleDelete)
            assertTrue(rule.allowAutoSpaceCjkLatin)
            assertTrue(rule.allowEnglishCompletionPopup)
        }
        // Unknown future Electron / WebView2 app automatically classifies as CHROMIUM_WEBVIEW via runtime hint,
        // while Electron IDEs (VS Code / Cursor) still keep IDE_OR_TERMINAL (defaultEnglishMode = true)!
        val unknownTauri = policy.resolve("BrandNewUnknownAiClient.exe", DesktopHostCategory.fromWireToken("chromium_webview"))
        assertEquals(DesktopHostCategory.CHROMIUM_WEBVIEW, unknownTauri.category)
        assertFalse(unknownTauri.defaultEnglishMode)
        assertFalse(unknownTauri.allowAutoBackspaceReedit)
        assertTrue(unknownTauri.requireConfirmedPairForDoubleDelete)

        val vscodeWithWebViewHint = policy.resolve("code.exe", DesktopHostCategory.CHROMIUM_WEBVIEW)
        assertEquals(DesktopHostCategory.IDE_OR_TERMINAL, vscodeWithWebViewHint.category)
        assertTrue(vscodeWithWebViewHint.defaultEnglishMode)
    }

    @Test
    fun builtInMatrix_classifiesIdeAndTerminalHostsIncludingWildcards() {
        val policy = DesktopAppCompatPolicy.default()
        val ideHosts = listOf(
            "com.microsoft.VSCode",
            "com.apple.Terminal",
            "com.googlecode.iterm2",
            "dev.warp.Warp-Stable",
            "com.jetbrains.intellij",
            "com.jetbrains.pycharm.ce",
            "code.exe",
            "WindowsTerminal.exe",
            "powershell.exe",
            "CMD.EXE",
            "idea64.exe",
            "devenv.exe",
            "C:\\Users\\dev\\AppData\\Local\\Programs\\Microsoft VS Code\\Code.exe"
        )
        for (host in ideHosts) {
            val rule = policy.resolve(host)
            assertEquals("Expected IDE_OR_TERMINAL for $host", DesktopHostCategory.IDE_OR_TERMINAL, rule.category)
            assertTrue("Default EN expected for $host", rule.defaultEnglishMode)
            assertFalse("Auto Backspace reedit disabled for $host", rule.allowAutoBackspaceReedit)
            assertTrue(rule.allowExplicitReeditShortcut)
            assertFalse("Chinese auto-pair disabled for $host", rule.allowAutoPairPunct)
            assertFalse("Auto CJK-Latin spacing exempted for $host", rule.allowAutoSpaceCjkLatin)
            assertFalse("English completion popup disabled for $host", rule.allowEnglishCompletionPopup)
        }
    }

    @Test
    fun tomlOverrides_supportExactWildcardAndFieldLevelOverrides() {
        val toml = """
            # User overrides
            ["com.custom.webview"]
            category = "chromium_webview"
            allow_auto_space_cjk_latin = false

            ["com.acme.*"]
            category = "ide_or_terminal"
            default_english_mode = true

            ["com.acme.notes"]
            category = "native_standard"
            auto_reedit_window_ms = 5000

            [apps."code.exe"]
            allow_auto_pair_punct = true
        """.trimIndent()

        val parsed = DesktopAppCompatPolicy.parseTomlWithDiagnostics(toml)
        assertTrue("Expected no warnings, got: ${parsed.warnings}", parsed.warnings.isEmpty())
        val policy = parsed.policy
        assertEquals(4, policy.overrideCount())

        val webview = policy.resolve("COM.CUSTOM.WEBVIEW")
        assertEquals(DesktopHostCategory.CHROMIUM_WEBVIEW, webview.category)
        assertFalse(webview.allowAutoBackspaceReedit)
        assertFalse(webview.allowAutoSpaceCjkLatin)

        val acmeIde = policy.resolve("com.acme.studio")
        assertEquals(DesktopHostCategory.IDE_OR_TERMINAL, acmeIde.category)
        assertTrue(acmeIde.defaultEnglishMode)

        // Exact rule beats wildcard rule
        val acmeNotes = policy.resolve("com.acme.notes")
        assertEquals(DesktopHostCategory.NATIVE_STANDARD, acmeNotes.category)
        assertFalse(acmeNotes.defaultEnglishMode)
        assertEquals(5_000L, acmeNotes.autoReeditWindowMs)

        // Partial override preserves built-in IDE defaults while flipping single flag
        val codeExe = policy.resolve("code.exe")
        assertEquals(DesktopHostCategory.IDE_OR_TERMINAL, codeExe.category)
        assertTrue(codeExe.defaultEnglishMode)
        assertTrue(codeExe.allowAutoPairPunct)
        assertFalse(codeExe.allowAutoSpaceCjkLatin)
    }

    @Test
    fun malformedToml_degradesSafelyToDefaultsWithoutThrowing() {
        val corruptToml = """
            orphan_key = true
            [unclosed.section
            allow_auto_pair_punct = false
            [[unsupported_array_table]]
            category = "ide"
            ["broken.quote]
            category = "chromium"
            ["valid.app"]
            category = "nonexistent_cat"
            allow_auto_backspace_reedit = maybe
            unclosed_str = "hello
            missing_equals_line
            ["good.override"]
            category = "ide_or_terminal"
        """.trimIndent()

        val result = DesktopAppCompatPolicy.parseTomlWithDiagnostics(corruptToml)
        assertTrue("Expected diagnostic warnings for corrupt TOML", result.warnings.isNotEmpty())
        // Valid section still works
        assertEquals(DesktopHostCategory.IDE_OR_TERMINAL, result.policy.resolve("good.override").category)
        // Corrupt sections safely fall back to built-ins
        assertEquals(DesktopHostCategory.NATIVE_STANDARD, result.policy.resolve("valid.app").category)
        assertEquals(DesktopHostCategory.CHROMIUM_WEBVIEW, result.policy.resolve("chrome.exe").category)
        assertEquals(DesktopHostCategory.IDE_OR_TERMINAL, result.policy.resolve("code.exe").category)

        // Binary NUL content degrades cleanly
        val binaryResult = DesktopAppCompatPolicy.parseTomlWithDiagnostics("\u0000\u0001corrupt")
        assertTrue(binaryResult.warnings.isNotEmpty())
        assertEquals(0, binaryResult.policy.overrideCount())
        assertEquals(DesktopHostCategory.IDE_OR_TERMINAL, binaryResult.policy.resolve("code.exe").category)
    }

    @Test
    fun loadFromFileOrDefault_handlesMissingAndValidFiles() {
        val missing = File(tempFolder.root, "does_not_exist.toml")
        val fallbackPolicy = DesktopAppCompatPolicy.loadFromFileOrDefault(missing)
        assertEquals(0, fallbackPolicy.overrideCount())
        assertEquals(DesktopHostCategory.CHROMIUM_WEBVIEW, fallbackPolicy.resolve("feishu.exe").category)

        val file = File(tempFolder.root, DesktopAppCompatPolicy.DEFAULT_TOML_FILENAME)
        file.writeText(
            """
            ["*.internal.dev"]
            category = "ide_or_terminal"
            """.trimIndent()
        )
        val loaded = DesktopAppCompatPolicy.loadFromFileOrDefault(file)
        assertEquals(DesktopHostCategory.IDE_OR_TERMINAL, loaded.resolve("portal.internal.dev").category)
        assertTrue(loaded.isDefaultEnglishHost("portal.internal.dev"))
    }

    @Test
    fun zcodeExe_resolvesToChromiumWebviewWithChineseDefault() {
        val rule = DesktopAppCompatPolicy.default().resolve("zcode.exe")
        assertEquals(DesktopHostCategory.CHROMIUM_WEBVIEW, rule.category)
        assertFalse(rule.defaultEnglishMode)
        assertFalse(rule.allowAutoBackspaceReedit)
        assertTrue(rule.requireConfirmedPairForDoubleDelete)
    }
}
