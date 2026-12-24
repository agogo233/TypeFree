package com.typefree.ime.phase3

import com.typefree.core.ai.AiActionPreset
import com.typefree.core.ai.AiPresetScope
import com.typefree.ime.data.AppSettings
import com.typefree.ime.i18n.AppLang
import com.typefree.ime.ime.AiInlineInputEditor
import com.typefree.ime.ime.AiInlineInputTarget
import com.typefree.ime.ime.ImeLogic
import com.typefree.ime.ime.ImeUiState
import com.typefree.ime.ime.VoiceSubPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Phase3InlineTypingAndPresetsTest {

    private fun resolveProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main").exists()) cwd else cwd.parentFile ?: cwd
    }

    @Test
    fun aiInlineInputEditor_supportsCursorInsert_pairedSymbols_backspace_andWordReplace() {
        var buf = ""
        var cur = 0

        val step1 = AiInlineInputEditor.insertText(buf, cur, "帮我翻成")
        buf = step1.first
        cur = step1.second
        assertEquals("帮我翻成", buf)
        assertEquals(4, cur)

        // Paired quotes place cursor inside quotes via cursorLeftOffset = 1
        val step2 = AiInlineInputEditor.insertText(buf, cur, "“”", cursorLeftOffset = 1)
        buf = step2.first
        cur = step2.second
        assertEquals("帮我翻成“”", buf)
        assertEquals(5, cur)

        val step3 = AiInlineInputEditor.insertText(buf, cur, "jaapnese")
        buf = step3.first
        cur = step3.second
        assertEquals("帮我翻成“jaapnese”", buf)
        assertEquals(13, cur)

        // English suggestion replaces trailing typed word before cursor cleanly
        val step4 = AiInlineInputEditor.replaceBeforeCursor(
            buffer = buf,
            cursor = cur,
            deleteBeforeLength = 8,
            insertText = "Japanese"
        )
        buf = step4.first
        cur = step4.second
        assertEquals("帮我翻成“Japanese”", buf)
        assertEquals(13, cur)

        // Move cursor to end and backspace closing quote
        cur = AiInlineInputEditor.moveCursor(buf, cur, deltaChars = 5)
        assertEquals(14, cur)
        val step5 = AiInlineInputEditor.deleteBeforeCursor(buf, cur)
        assertEquals("帮我翻成“Japanese", step5.first)
        assertEquals(13, step5.second)
    }

    @Test
    fun imeUiState_inlineTypingMode_resolvesActionLabels_andPreservesSelectedText() {
        val base = ImeUiState(
            voiceSubPanel = VoiceSubPanel.SPEAK_TO_EDIT,
            rawSelectedText = "原本选中的待改写宿主正文",
            aiInlineInputTarget = AiInlineInputTarget.SPEAK_TO_EDIT,
            aiInlineInputBuffer = "改成更委婉的日文邮件",
            aiInlineInputCursor = 10
        )
        assertTrue(base.isAiInlineInputActive)
        assertEquals("原本选中的待改写宿主正文", base.effectiveSelectedText)

        val enterInfo = base.resolveEnterActionInfo(isChineseLocale = true)
        assertEquals("改写", enterInfo.label)
        assertNull(enterInfo.performEditorActionId)

        val hmwState = base.copy(
            voiceSubPanel = VoiceSubPanel.HELP_ME_WRITE,
            aiInlineInputTarget = AiInlineInputTarget.HELP_WRITE,
            aiInlineInputBuffer = "帮我写一段请假说明"
        )
        assertEquals("生成", hmwState.resolveEnterActionInfo(isChineseLocale = true).label)
    }

    @Test
    fun quickEditChips_includeUserCustomPresets_andMultilingualTranslationTargets() {
        val customPreset = AiActionPreset(
            id = "custom_rw_legal",
            scope = AiPresetScope.REWRITE,
            title = "法务严谨腔",
            emoji = "⚖️",
            instruction = "改写为严谨无歧义的法务合同条款表述",
            sortOrder = 0
        )
        val settings = AppSettings(
            aiActionPresets = listOf(customPreset) + AppSettings().safeAiActionPresets(),
            translationTargets = listOf(
                "English (US)",
                "日本語 (Japanese)",
                "Français (French)"
            )
        )
        val chips = ImeLogic.resolveQuickEditChips(settings, AppLang.ZH_CN)
        assertTrue(chips.any { it.label.contains("法务严谨腔") })
        assertTrue(chips.any { it.label.contains("译日语") })
        assertTrue(chips.any { it.label.contains("译法语") })
    }

    @Test
    fun ossRepo_containsNoCoreProOrDesktopSharedDirectories() {
        val root = resolveProjectRoot()
        assertFalse("Public OSS repo must not contain core-pro", File(root, "core-pro").exists())
        assertFalse("Public OSS repo must not contain desktop-shared", File(root, "desktop-shared").exists())
    }

    @Test
    fun aiInlineBufferBatchConnection_routesCodetableCommitsIntoInlinePromptBufferWithoutTouchingSelection() {
        val stateFlow = kotlinx.coroutines.flow.MutableStateFlow(
            ImeUiState(
                voiceSubPanel = VoiceSubPanel.SPEAK_TO_EDIT,
                rawSelectedText = "原本选中的待改写宿主正文",
                aiInlineInputTarget = AiInlineInputTarget.SPEAK_TO_EDIT,
                aiInlineInputBuffer = "",
                aiInlineInputCursor = 0
            )
        )
        val inlineConn = com.typefree.ime.commit.AiInlineBufferBatchConnection(stateFlow = stateFlow)
        val executor = com.typefree.ime.commit.AndroidCommitExecutor(connectionProvider = { inlineConn })
        val profile = com.typefree.core.ime.profile.SchemaProfile.defaultXiaoheFlypy()

        // Xiaohe 4-code auto-commit / Space commit routes into aiInlineInputBuffer
        executor.execute(com.typefree.core.ime.coordinator.CommitAction.PlainText("改成更委婉"), profile)
        assertEquals("改成更委婉", stateFlow.value.aiInlineInputBuffer)
        assertEquals(5, stateFlow.value.aiInlineInputCursor)
        assertEquals("原本选中的待改写宿主正文", stateFlow.value.rawSelectedText)

        // Paired quotes (;o -> “|”) center cursor inside aiInlineInputBuffer
        executor.execute(com.typefree.core.ime.coordinator.CommitAction.PairedText("“", "”"), profile)
        assertEquals("改成更委婉“”", stateFlow.value.aiInlineInputBuffer)
        assertEquals(6, stateFlow.value.aiInlineInputCursor)

        executor.execute(com.typefree.core.ime.coordinator.CommitAction.PlainText("日语"), profile)
        assertEquals("改成更委婉“日语”", stateFlow.value.aiInlineInputBuffer)
        assertEquals(8, stateFlow.value.aiInlineInputCursor)

        // ;i (UndoLastCommit) removes "日语" cleanly inside aiInlineInputBuffer
        executor.execute(com.typefree.core.ime.coordinator.CommitAction.UndoLastCommit, profile)
        assertEquals("改成更委婉“”", stateFlow.value.aiInlineInputBuffer)
        assertEquals(6, stateFlow.value.aiInlineInputCursor)
        assertEquals("原本选中的待改写宿主正文", stateFlow.value.effectiveSelectedText)
    }
}
