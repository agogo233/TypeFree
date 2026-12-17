package com.typefree.ime.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.coordinator.SafeSystemTool
import com.typefree.core.ime.enhancer.CommandScope
import com.typefree.core.ime.enhancer.DirectCommandActionType
import com.typefree.core.ime.enhancer.UserDirectCommand
import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.core.ime.profile.SchemaProfile
import com.typefree.ime.commit.AndroidCommitExecutor
import com.typefree.ime.commit.EditorBatchConnection
import com.typefree.ime.data.AppRepository
import com.typefree.ime.data.InMemoryKeyValueStore
import com.typefree.ime.data.InputScheme
import com.typefree.ime.data.JvmAesGcmCipher
import com.typefree.ime.data.SecretVault
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.ime.engine.AndroidDirectCommandImporter
import com.typefree.ime.ime.engine.AndroidDirectCommandPolicy
import com.typefree.ime.ime.engine.CodetableEnhancedInputEngine
import com.typefree.ime.ime.engine.EngineResult
import com.typefree.ime.ime.engine.KeyInput
import com.typefree.ime.ime.engine.RimeDataManager
import com.typefree.ime.ime.engine.RimeInputEngine
import com.typefree.rime.RimeBridge
import com.typefree.rime.RimeCandidate
import com.typefree.rime.RimeContextSnapshot
import com.typefree.rime.RimeSessionClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AndroidDirectCommandsAlignmentTest {

    private class FakeRimeClient : RimeSessionClient {
        override var activeSchemaId: String = "rime_ice"
        override var pageSize: Int = 24
        override val isNativeLoaded: Boolean = false
        override var isDeployed: Boolean = true
        override var wordCount: Int = 1000
        private val rawBuf = StringBuilder()
        private val options = HashMap<String, Boolean>()

        override fun initialize(sharedDir: String, userDir: String): Boolean = true
        override fun deploy(schemaId: String): Boolean {
            if (schemaId.isNotBlank()) activeSchemaId = schemaId
            return true
        }
        override fun selectSchema(schemaId: String): Boolean {
            activeSchemaId = schemaId
            rawBuf.clear()
            return true
        }
        override fun processKey(keyCode: Int, mask: Int): Boolean {
            if (keyCode == RimeBridge.XK_BackSpace) {
                if (rawBuf.isNotEmpty()) rawBuf.deleteCharAt(rawBuf.length - 1)
                return true
            }
            val ch = keyCode.toChar()
            if (ch in 'a'..'z' || ch == '\'') {
                rawBuf.append(ch)
                return true
            }
            return false
        }
        override fun processKeyText(keys: String): RimeContextSnapshot {
            rawBuf.clear()
            keys.forEach { processKey(it.code, 0) }
            return getContext(pageSize)
        }
        override fun getContext(maxCandidates: Int): RimeContextSnapshot {
            val raw = rawBuf.toString()
            if (raw.isEmpty()) return RimeContextSnapshot()
            val words = when (raw) {
                "ni" -> listOf("你")
                "nihao" -> listOf("你好")
                else -> emptyList()
            }
            return RimeContextSnapshot(
                preedit = raw,
                rawInput = raw,
                candidates = words.map { RimeCandidate(it) }
            )
        }
        override fun selectCandidate(index: Int): String? {
            rawBuf.clear()
            return null
        }
        override fun commitComposition(): String? {
            val out = rawBuf.toString()
            rawBuf.clear()
            return out.ifEmpty { null }
        }
        override fun getCommit(): String? = null
        override fun clearComposition() { rawBuf.clear() }
        override fun probeCandidatesForCode(code: String, maxCount: Int): List<String> = emptyList()
        override fun setOption(option: String, value: Boolean) { options[option] = value }
        override fun getOption(option: String): Boolean = options[option] ?: false
        override fun syncUserData(): Boolean = true
        override fun getVersion(): String = "1.17.0-test"
    }

    private class MockBatchConnection : EditorBatchConnection {
        val buffer = StringBuilder()
        var selectionStart = 0
        var selectionEnd = 0
        val contextMenuIds = ArrayList<Int>()
        override fun beginBatchEdit(): Boolean = true
        override fun endBatchEdit(): Boolean = true
        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            buffer.append(text)
            selectionStart = buffer.length
            selectionEnd = buffer.length
            return true
        }
        override fun getExtractedSelectionStart(): Int = selectionStart
        override fun setSelection(start: Int, end: Int): Boolean {
            selectionStart = start
            selectionEnd = end
            return true
        }
        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean = true
        override fun sendDpadLeftKeyEvent() {
            if (selectionStart > 0) selectionStart--
            selectionEnd = selectionStart
        }
        override fun performContextMenuAction(id: Int): Boolean {
            contextMenuIds.add(id)
            return true
        }
    }

    private fun newIsolatedRepo(): AppRepository {
        return AppRepository(
            appContext = null,
            publicStore = InMemoryKeyValueStore(),
            secretVault = SecretVault(InMemoryKeyValueStore(), JvmAesGcmCipher())
        )
    }

    @Test
    fun `codetable slash jc and alpha ojc invoke quick add word callback without placeholder toast`() {
        val tempDir = Files.createTempDirectory("tf_jc_ojc_").toFile()
        try {
            val shared = File(tempDir, "shared").apply { mkdirs() }
            val user = File(tempDir, "user").apply { mkdirs() }
            val toasts = ArrayList<String>()
            var quickAddCount = 0

            val engine = CodetableEnhancedInputEngine(
                rimeClient = FakeRimeClient(),
                initialProfile = SchemaProfile.defaultXiaoheFlypy(),
                schemaDir = shared,
                userDir = user,
                onToast = { toasts.add(it) },
                onOpenQuickAddWord = { quickAddCount++ }
            )

            // 1. `/jc` + Space
            for (ch in "/jc") engine.onKey(KeyInput.CharKey(ch))
            assertTrue(engine.state.value.candidates.isNotEmpty())
            engine.onKey(KeyInput.Space)
            assertEquals("Expected /jc to trigger onOpenQuickAddWord", 1, quickAddCount)

            // 2. `ojc` + Space (Xiaohe alpha direct command)
            for (ch in "ojc") engine.onKey(KeyInput.CharKey(ch))
            assertTrue(engine.state.value.candidates.isNotEmpty())
            engine.onKey(KeyInput.Space)
            assertEquals("Expected ojc to trigger onOpenQuickAddWord", 2, quickAddCount)

            assertTrue(
                "Must never emit legacy placeholder toast; got: $toasts",
                toasts.none { it.contains("请在词库管理中添加自定义词条") }
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `mobile permission policy filters desktop-only actions while executing safe url and editor actions`() {
        val tempDir = Files.createTempDirectory("tf_mobile_policy_").toFile()
        try {
            val shared = File(tempDir, "shared").apply { mkdirs() }
            val user = File(tempDir, "user").apply { mkdirs() }
            val reg = UserDirectCommandRegistry(shared)

            val mobileTemplate = UserDirectCommand(
                code = "jysi",
                label = "『静夜思』",
                scope = CommandScope.SLASH_GLOBAL,
                actionType = DirectCommandActionType.TEXT_TEMPLATE,
                payload = "\u3000\u3000\u3000静夜思\n床前明月光"
            )
            val mobileUrl = UserDirectCommand(
                code = "gg",
                label = "Google搜索",
                scope = CommandScope.SLASH_GLOBAL,
                actionType = DirectCommandActionType.OPEN_URL,
                payload = "https://www.google.com/search?q={{clipboard}}"
            )
            val mobileEditor = UserDirectCommand(
                code = "sa",
                label = "全选",
                scope = CommandScope.SLASH_GLOBAL,
                actionType = DirectCommandActionType.EDITOR_ACTION,
                editorAction = SafeEditorAction.MOD_A
            )
            val mobileToggle = UserDirectCommand(
                code = "fj",
                label = "繁简切换",
                scope = CommandScope.SLASH_GLOBAL,
                actionType = DirectCommandActionType.IME_TOGGLE,
                imeToggle = DirectCommandType.TOGGLE_SIMPLIFICATION
            )
            val desktopTool = UserDirectCommand(
                code = "jsq",
                label = "计算器",
                scope = CommandScope.SLASH_GLOBAL,
                actionType = DirectCommandActionType.OPEN_SYSTEM_TOOL,
                systemTool = SafeSystemTool.CALCULATOR
            )
            val desktopApp = UserDirectCommand(
                code = "term",
                label = "终端",
                scope = CommandScope.SLASH_GLOBAL,
                actionType = DirectCommandActionType.LAUNCH_APP,
                payload = "/Applications/Terminal.app"
            )
            val desktopPath = UserDirectCommand(
                code = "cfg",
                label = "配置笔记",
                scope = CommandScope.SLASH_GLOBAL,
                actionType = DirectCommandActionType.OPEN_LOCAL_PATH,
                payload = "~/notes.md"
            )

            assertTrue(AndroidDirectCommandPolicy.isMobileExecutable(mobileTemplate))
            assertTrue(AndroidDirectCommandPolicy.isMobileExecutable(mobileUrl))
            assertTrue(AndroidDirectCommandPolicy.isMobileExecutable(mobileEditor))
            assertTrue(AndroidDirectCommandPolicy.isMobileExecutable(mobileToggle))
            assertTrue(AndroidDirectCommandPolicy.isDesktopOnly(desktopTool))
            assertTrue(AndroidDirectCommandPolicy.isDesktopOnly(desktopApp))
            assertTrue(AndroidDirectCommandPolicy.isDesktopOnly(desktopPath))

            listOf(mobileTemplate, mobileUrl, mobileEditor, mobileToggle, desktopTool, desktopApp, desktopPath)
                .forEach { assertTrue(reg.upsert(it, persist = false)) }
            reg.persistToDisk()

            val openedUrls = ArrayList<String>()
            val mockConn = MockBatchConnection()
            val executor = AndroidCommitExecutor(
                connectionProvider = { mockConn },
                onOpenUrl = { openedUrls.add(it) }
            )
            var currentClip = "TypeFree"
            var incognito = false
            val codetable = CodetableEnhancedInputEngine(
                rimeClient = FakeRimeClient(),
                initialProfile = SchemaProfile.defaultXiaoheFlypy(),
                schemaDir = shared,
                userDir = user,
                clipboardReader = { currentClip },
                commitExecutor = executor,
                isIncognitoPredicate = { incognito },
                userDirectCommandRegistryOverride = reg
            )

            // Desktop-only commands must not appear in mobile candidates
            for (code in listOf("/jsq", "/term", "/cfg")) {
                for (ch in code) codetable.onKey(KeyInput.CharKey(ch))
                assertTrue(
                    "Desktop-only command $code must be hidden on mobile; got: ${codetable.state.value.candidates}",
                    codetable.state.value.candidates.isEmpty()
                )
                codetable.clear()
            }

            // OPEN_URL executes via onOpenUrl and redacts clipboard in incognito mode
            for (ch in "/gg") codetable.onKey(KeyInput.CharKey(ch))
            assertEquals("Google搜索", codetable.state.value.candidates.firstOrNull()?.displayText)
            codetable.onKey(KeyInput.Space)
            assertEquals(listOf("https://www.google.com/search?q=TypeFree"), openedUrls)

            incognito = true
            for (ch in "/gg") codetable.onKey(KeyInput.CharKey(ch))
            codetable.onKey(KeyInput.Space)
            assertEquals("https://www.google.com/search?q=", openedUrls.last())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `rime pinyin and t9 engines trigger slash user direct commands and hide desktop-only rules`() {
        val tempDir = Files.createTempDirectory("tf_rime_slash_dc_").toFile()
        try {
            val reg = UserDirectCommandRegistry(tempDir)
            reg.upsert(
                UserDirectCommand(
                    code = "jysi",
                    label = "『静夜思』",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.TEXT_TEMPLATE,
                    payload = "\u3000\u3000\u3000静夜思\n床前明月光"
                ),
                persist = false
            )
            reg.upsert(
                UserDirectCommand(
                    code = "gg",
                    label = "Google",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.OPEN_URL,
                    payload = "https://www.google.com"
                ),
                persist = false
            )
            reg.upsert(
                UserDirectCommand(
                    code = "sa",
                    label = "全选",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.EDITOR_ACTION,
                    editorAction = SafeEditorAction.MOD_A
                ),
                persist = false
            )
            reg.upsert(
                UserDirectCommand(
                    code = "jsq",
                    label = "计算器",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.OPEN_SYSTEM_TOOL,
                    systemTool = SafeSystemTool.CALCULATOR
                ),
                persist = false
            )
            reg.persistToDisk()

            val rime = RimeInputEngine(
                rimeBridge = FakeRimeClient(),
                initialScheme = InputScheme.RIME_PINYIN,
                userDirectCommandRegistry = reg
            )

            // 1. Pinyin `/jysi` commits multiline poem
            for (ch in "/jysi") rime.onKey(KeyInput.CharKey(ch))
            assertEquals("『静夜思』", rime.state.value.candidates.firstOrNull()?.displayText)
            val commit = rime.onKey(KeyInput.Space) as EngineResult.Commit
            assertEquals("\u3000\u3000\u3000静夜思\n床前明月光", commit.text)

            // 2. Pinyin `/gg` returns ExecuteCommitAction(OpenUrl)
            for (ch in "/gg") rime.onKey(KeyInput.CharKey(ch))
            val urlRes = rime.onKey(KeyInput.Space) as EngineResult.ExecuteCommitAction
            assertEquals(CommitAction.OpenUrl("https://www.google.com"), urlRes.action)

            // 3. Flush on `/gg` returns raw code `/gg`, never commits label
            for (ch in "/gg") rime.onKey(KeyInput.CharKey(ch))
            assertEquals("/gg", rime.flush())

            // 4. Pinyin `/sa` returns ExecuteCommitAction(EditorAction(MOD_A))
            for (ch in "/sa") rime.onKey(KeyInput.CharKey(ch))
            val edRes = rime.onKey(KeyInput.Space) as EngineResult.ExecuteCommitAction
            assertEquals(CommitAction.EditorAction(SafeEditorAction.MOD_A), edRes.action)

            // 5. Desktop-only `/jsq` is absent
            for (ch in "/jsq") rime.onKey(KeyInput.CharKey(ch))
            assertTrue(rime.state.value.candidates.isEmpty())
            rime.clear()

            // 6. T9 digit `/5974` matches `/jysi`
            rime.setInputScheme(InputScheme.RIME_T9_PINYIN)
            for (ch in "/5974") rime.onKey(KeyInput.CharKey(ch))
            assertEquals("『静夜思』", rime.state.value.candidates.firstOrNull()?.displayText)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `mixed batch import auto-routes cmd rules to direct commands skips desktop-only and imports phrases`() {
        val tempDir = Files.createTempDirectory("tf_mixed_import_").toFile()
        try {
            val reg = UserDirectCommandRegistry(tempDir)
            val mixedRaw = listOf(
                "\$cmd(\u3000\u3000\u3000静夜思\\r\\n床前明月光,『静夜思』)\t/jysi",
                "\$ddcmd(run(https://github.com),GitHub)\t/gh",
                "\$ddcmd(run(calc.exe),计算器)\t/jsq",
                "/yx\t邮箱\ttest@example.com"
            ).joinToString("\n")

            val preview = AndroidDirectCommandImporter.previewMixedBatch(mixedRaw)
            assertEquals(1, preview.phraseCount)
            assertEquals(2, preview.mobileDirectCount)
            assertEquals(1, preview.desktopOnlyDirectCount)
            assertEquals(0, preview.skippedLines)

            val report = AndroidDirectCommandImporter.importMixedBatch(
                existingSnippets = emptyList(),
                registry = reg,
                rawText = mixedRaw
            )
            assertEquals(1, report.snippetResult.addedCount)
            assertEquals(2, report.directResult.importedCount)
            assertEquals(1, report.directResult.skippedDesktopOnlyCount)
            assertEquals(listOf("/jysi", "/gh"), report.directResult.importedCodes)

            val summary = report.formatSummary(AppLang.ZH_CN)
            assertTrue("Summary should mention phrases: $summary", summary.contains("1 条常用语"))
            assertTrue("Summary should mention direct commands: $summary", summary.contains("2 条直通车"))
            assertTrue("Summary should mention skipped desktop-only: $summary", summary.contains("跳过 1 条仅桌面命令"))

            // Reload from disk to verify persistence
            val reloaded = UserDirectCommandRegistry(tempDir).allCommands()
            assertEquals(2, reloaded.size)
            assertEquals(setOf("jysi", "gh"), reloaded.map { it.code }.toSet())

            // RimeDataManager single-entry phrase input also rejects desktop-only $ddcmd cleanly
            val dm = RimeDataManager(tempDir, File(tempDir, "user").apply { mkdirs() }, FakeRimeClient())
            val rejected = dm.tryUpsertDirectCommandFromPhraseInput(
                rawWord = "\$ddcmd(run(calc.exe),计算器)",
                rawCode = "jsq",
                schemaId = "flypy"
            )
            assertTrue(rejected is com.typefree.core.ime.enhancer.DdcmdParseResult.Rejected)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `android cloud sync merges direct_commands yaml and preserves desktop-only rules losslessly`() = runBlocking {
        val phoneShared = Files.createTempDirectory("tf_sync_dc_phone_").toFile()
        try {
            val nowMs = 1_760_000_000_000L
            // Local Android rule
            val localReg = UserDirectCommandRegistry(phoneShared)
            localReg.upsert(
                UserDirectCommand(
                    id = "phone-jysi",
                    code = "jysi",
                    label = "『静夜思』",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.TEXT_TEMPLATE,
                    payload = "床前明月光"
                ),
                persist = true
            )

            // Remote desktop YAML containing both mobile-usable and desktop-only commands
            val desktopYaml = UserDirectCommandRegistry.serializeYaml(
                listOf(
                    UserDirectCommand(
                        id = "mac-gh",
                        code = "gh",
                        label = "GitHub",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_URL,
                        payload = "https://github.com"
                    ),
                    UserDirectCommand(
                        id = "mac-calc",
                        code = "jsq",
                        label = "计算器",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_SYSTEM_TOOL,
                        systemTool = SafeSystemTool.CALCULATOR
                    ),
                    UserDirectCommand(
                        id = "mac-notes",
                        code = "cfg",
                        label = "桌面笔记",
                        scope = CommandScope.SLASH_GLOBAL,
                        actionType = DirectCommandActionType.OPEN_LOCAL_PATH,
                        payload = "~/notes.md"
                    )
                )
            )

            val desktopCommands = UserDirectCommandRegistry.parseYaml(desktopYaml)
            desktopCommands.forEach { localReg.upsert(it, persist = true) }

            // 1. Disk direct_commands.yaml on Android preserves ALL 4 rules (mobile + desktop-only)
            val syncedOnDisk = UserDirectCommandRegistry(phoneShared).allCommands()
            assertEquals(setOf("jysi", "gh", "jsq", "cfg"), syncedOnDisk.map { it.code }.toSet())

            // 2. Runtime RimeInputEngine on Android only exposes mobile-safe subset (`/jysi`, `/gh`)
            val runtimeReg = UserDirectCommandRegistry(phoneShared)
            val rime = RimeInputEngine(
                rimeBridge = FakeRimeClient(),
                initialScheme = InputScheme.RIME_PINYIN,
                userDirectCommandRegistry = runtimeReg
            )
            for (ch in "/gh") rime.onKey(KeyInput.CharKey(ch))
            assertEquals("GitHub", rime.state.value.candidates.firstOrNull()?.displayText)
            rime.clear()

            for (ch in "/jsq") rime.onKey(KeyInput.CharKey(ch))
            assertFalse("Desktop-only /jsq must stay hidden on Android", rime.state.value.candidates.isNotEmpty())
        } finally {
            phoneShared.deleteRecursively()
        }
    }
}
