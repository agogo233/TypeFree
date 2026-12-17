package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.CoordinatorModeBadge
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.coordinator.SafeSystemTool
import com.typefree.core.ime.coordinator.SlashSnippetEntry
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.CommandScope
import com.typefree.core.ime.enhancer.DirectCommandActionType
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.enhancer.SnippetTemplateExpander
import com.typefree.core.ime.enhancer.StarterPresetCatalog
import com.typefree.core.ime.enhancer.UserDirectCommand
import com.typefree.core.ime.enhancer.UserDirectCommandRegistry
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class SlashDiscoveryAndStarterPresetsTest {

    private class NoOpRimePort : RimeCoreSessionPort {
        override fun sendChar(ch: Char): RimeDecodeFrame = RimeDecodeFrame()
        override fun sendBackspace(): RimeDecodeFrame = RimeDecodeFrame()
        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> = null to RimeDecodeFrame()
        override fun commitCurrentComposition(): String? = null
        override fun clearComposition() {}
        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame = RimeDecodeFrame()
        override fun setOption(option: String, value: Boolean) {}
        override fun getOption(option: String): Boolean = false
    }

    @Test
    fun `bare slash keeps 5 built-in discovery entries first even when user snippets and direct commands exist`() {
        val fixedMillis = Instant.parse("2026-12-12T06:30:00Z").toEpochMilli() // 14:30 Asia/Shanghai
        val fixedDate = LocalDate.of(2026, 12, 12)
        val registry = UserDirectCommandRegistry().apply {
            upsert(
                UserDirectCommand(
                    id = "custom_ss",
                    code = "ss",
                    label = "Google 搜索",
                    scope = CommandScope.SLASH_GLOBAL,
                    actionType = DirectCommandActionType.OPEN_URL,
                    payload = "https://www.google.com/search?q={{clipboard}}"
                ),
                persist = false
            )
        }
        val engine = DirectCommandEngine(
            reverseLookupMap = mapOf("烁" to listOf("oqiy")),
            clipboardReader = { "烁" },
            zoneId = ZoneId.of("Asia/Shanghai"),
            dateProvider = { fixedDate },
            userCommandRegistry = registry
        )
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultSentencePinyin("rime_ice", "雾凇全拼"),
            rimePort = NoOpRimePort(),
            directCommandEngine = engine
        )
        coord.updateSlashSnippets(
            listOf(
                SlashSnippetEntry("/yx", "常用邮箱", "dev@typefree.app"),
                SlashSnippetEntry("/lk", "日期落款", "—— {{date:yyyy.MM.dd}}")
            )
        )

        val out = coord.onCharKey('/', fixedMillis) as CoordinatorKeyOutcome.Consumed
        assertEquals(CoordinatorModeBadge.SLASH_SNIPPET, out.ui.badge)
        assertEquals("/", out.ui.rawCode)
        val cands = out.ui.candidates
        assertTrue("Expected at least 8 candidates (5 discovery + 2 snippets + 1 user cmd), got ${cands.size}", cands.size == 8)

        // Slot 0: today's date with "/rq · 日期与农历"
        assertEquals("2026年12月12日", cands[0].displayText)
        assertEquals("2026年12月12日", cands[0].commitText)
        assertEquals("/rq · 日期与农历", cands[0].codeHint)

        // Slot 1: current time with "/sj · 时间"
        assertEquals("14:30", cands[1].displayText)
        assertEquals("14:30", cands[1].commitText)
        assertEquals("/sj · 时间", cands[1].codeHint)

        // Slot 2: Ask AI
        assertEquals("[💡 随手问 AI]", cands[2].displayText)
        assertEquals("/ai", cands[2].codeHint)
        assertEquals(CommitAction.Command(DirectCommandType.OPEN_ASK_AI), cands[2].action)

        // Slot 3: Quick Add Word
        assertEquals("[➕ 快捷造词]", cands[3].displayText)
        assertEquals("/jc", cands[3].codeHint)
        assertEquals(CommitAction.Command(DirectCommandType.OPEN_QUICK_ADD_WORD), cands[3].action)

        // Slot 4: Clipboard Reverse Lookup
        assertEquals("[🔍 剪贴板查码]", cands[4].displayText)
        assertEquals("/fi", cands[4].codeHint)
        assertEquals(
            CommitAction.CopyToClipboard("oqiy", "✓ 已复制「烁」编码: oqiy"),
            cands[4].action
        )

        // Slots 5..7: user snippets & user direct commands follow cleanly
        assertEquals("dev@typefree.app", cands[5].commitText)
        assertEquals("—— 2026.12.12", cands[6].commitText)
        assertEquals("Google 搜索", cands[7].displayText)

        // Selecting slot 2 triggers OPEN_ASK_AI and exits slash mode
        val pickAi = coord.selectCandidate(2, fixedMillis) as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.Command(DirectCommandType.OPEN_ASK_AI), pickAi.action)
        assertFalse(coord.isComposing)

        // Typing letters after `/` filters accurately with user exact match prioritized
        coord.onCharKey('/', fixedMillis)
        coord.onCharKey('y', fixedMillis)
        val afterYx = coord.onCharKey('x', fixedMillis) as CoordinatorKeyOutcome.Consumed
        assertEquals(listOf("dev@typefree.app"), afterYx.ui.candidates.map { it.commitText })
        coord.reset()

        // Built-in prefix hint still surfaces when user has no matching prefix (e.g. `/r` -> `/rq`)
        coord.onCharKey('/', fixedMillis)
        val afterR = coord.onCharKey('r', fixedMillis) as CoordinatorKeyOutcome.Consumed
        assertEquals("2026年12月12日", afterR.ui.candidates.first().commitText)
        assertEquals("/rq", afterR.ui.candidates.first().codeHint)
    }

    @Test
    fun `bare slash works with zero user snippets and preserves slash commit on space`() {
        val fixedMillis = Instant.parse("2026-12-12T06:30:00Z").toEpochMilli()
        val fixedDate = LocalDate.of(2026, 12, 12)
        val engine = DirectCommandEngine(
            zoneId = ZoneId.of("Asia/Shanghai"),
            dateProvider = { fixedDate }
        )
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultXiaoheFlypy(),
            rimePort = NoOpRimePort(),
            directCommandEngine = engine
        )

        val out = coord.onCharKey('/', fixedMillis) as CoordinatorKeyOutcome.Consumed
        assertEquals(5, out.ui.candidates.size)
        assertEquals("/rq · 日期与农历", out.ui.candidates[0].codeHint)
        assertEquals("/sj · 时间", out.ui.candidates[1].codeHint)
        assertEquals("[💡 随手问 AI]", out.ui.candidates[2].displayText)
        assertEquals("[➕ 快捷造词]", out.ui.candidates[3].displayText)
        assertEquals("[🔍 剪贴板查码]", out.ui.candidates[4].displayText)

        val spaceCommit = coord.onSpace(fixedMillis) as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("/", fromRimeNative = false), spaceCommit.action)
    }

    @Test
    fun `starter preset catalog filters desktop-only pack for mobile and expands all templates cleanly`() {
        val mobilePacks = StarterPresetCatalog.allPacks(includeDesktopOnly = false)
        assertEquals(
            listOf(StarterPresetCatalog.PACK_DAILY_OFFICE, StarterPresetCatalog.PACK_MARKDOWN_CODE),
            mobilePacks.map { it.id }
        )
        assertTrue(mobilePacks.all { !it.desktopOnly && it.desktopDirectCommands.isEmpty() })
        assertNull(StarterPresetCatalog.findPack(StarterPresetCatalog.PACK_DESKTOP_POWER, includeDesktopOnly = false))

        val desktopPacks = StarterPresetCatalog.allPacks(includeDesktopOnly = true)
        assertEquals(
            listOf(
                StarterPresetCatalog.PACK_DAILY_OFFICE,
                StarterPresetCatalog.PACK_MARKDOWN_CODE,
                StarterPresetCatalog.PACK_DESKTOP_POWER
            ),
            desktopPacks.map { it.id }
        )
        val powerPack = StarterPresetCatalog.findPack(StarterPresetCatalog.PACK_DESKTOP_POWER, includeDesktopOnly = true)
        assertNotNull(powerPack)
        assertTrue(powerPack!!.desktopOnly)
        assertEquals(listOf("/ss", "/gh", "/jsq"), powerPack.previewCodes)
        assertEquals(3, powerPack.itemCount)

        // All desktop direct commands pass safety validation
        for (cmd in powerPack.desktopDirectCommands) {
            val validated = UserDirectCommandRegistry.normalizeAndValidate(cmd)
            assertNotNull("Starter command ${cmd.code} must pass validation", validated)
        }
        assertTrue(powerPack.desktopDirectCommands.any { it.code == "jsq" && it.systemTool == SafeSystemTool.CALCULATOR })

        // Expand office & markdown templates and verify dynamic variables + cursor placement
        val fixedMillis = Instant.parse("2026-12-12T06:30:00Z").toEpochMilli()
        val zone = ZoneId.of("Asia/Shanghai")
        val office = StarterPresetCatalog.findPack(StarterPresetCatalog.PACK_DAILY_OFFICE)!!
        assertEquals(listOf("/yx", "/dzh", "/lk", "/hy"), office.previewCodes)
        val lk = office.phrases.first { it.code == "/lk" }
        val lkExpanded = SnippetTemplateExpander.expand(lk.content, nowMillis = fixedMillis, zoneId = zone)
        assertEquals("—— 2026.12.12 14:30", lkExpanded.text)

        val hy = office.phrases.first { it.code == "/hy" }
        val hyExpanded = SnippetTemplateExpander.expand(hy.content, nowMillis = fixedMillis, zoneId = zone)
        assertTrue(hyExpanded.hasCursorMarker)
        assertTrue(hyExpanded.leftPart.contains("2026-12-12"))
        assertTrue(hyExpanded.leftPart.contains("14:30"))
        assertTrue(hyExpanded.toCommitAction() is CommitAction.PairedText)

        val md = StarterPresetCatalog.findPack(StarterPresetCatalog.PACK_MARKDOWN_CODE)!!
        assertEquals(listOf("/dm", "/lj", "/yh"), md.previewCodes)
        val lj = md.phrases.first { it.code == "/lj" }
        val ljExpanded = SnippetTemplateExpander.expand(
            lj.content,
            nowMillis = fixedMillis,
            clipboardText = "https://typefree.app",
            zoneId = zone
        )
        assertEquals(CommitAction.PairedText("[", "](https://typefree.app)"), ljExpanded.toCommitAction())

        val dm = md.phrases.first { it.code == "/dm" }
        val dmExpanded = SnippetTemplateExpander.expand(dm.content, nowMillis = fixedMillis, zoneId = zone)
        assertEquals(CommitAction.PairedText("```\n", "\n```"), dmExpanded.toCommitAction())
    }

    @Test
    fun `desktop-only direct command action helper classifies safely for mobile sync filtering`() {
        val desktopOnlyCmds = listOf(
            UserDirectCommand(code = "dir", label = "目录", actionType = DirectCommandActionType.OPEN_LOCAL_PATH, payload = "~/Downloads"),
            UserDirectCommand(code = "jsq", label = "计算器", actionType = DirectCommandActionType.OPEN_SYSTEM_TOOL, systemTool = SafeSystemTool.CALCULATOR),
            UserDirectCommand(code = "app", label = "应用", actionType = DirectCommandActionType.LAUNCH_APP, payload = "/Applications/Notes.app"),
            UserDirectCommand(code = "del", label = "删行", actionType = DirectCommandActionType.EDITOR_ACTION, editorAction = SafeEditorAction.DELETE_LINE)
        )
        val mobileSafeCmds = listOf(
            UserDirectCommand(code = "hi", label = "问候", actionType = DirectCommandActionType.TEXT_TEMPLATE, payload = "你好"),
            UserDirectCommand(code = "ss", label = "搜索", actionType = DirectCommandActionType.OPEN_URL, payload = "https://www.google.com/search?q={{clipboard}}"),
            UserDirectCommand(code = "dz", label = "单字", actionType = DirectCommandActionType.IME_TOGGLE, imeToggle = DirectCommandType.TOGGLE_SINGLE_CHAR_MODE)
        )

        for (cmd in desktopOnlyCmds) {
            assertTrue("${cmd.actionType} must be desktop-only", StarterPresetCatalog.isDesktopOnlyCommand(cmd))
        }
        for (cmd in mobileSafeCmds) {
            assertFalse("${cmd.actionType} must be mobile-safe", StarterPresetCatalog.isDesktopOnlyCommand(cmd))
        }
        assertEquals(
            mobileSafeCmds.map { it.code },
            StarterPresetCatalog.filterMobileSafeCommands(desktopOnlyCmds + mobileSafeCmds).map { it.code }
        )
    }
}
