package com.typefree.ime.context

import com.google.gson.Gson
import com.typefree.core.context.PersonalContextBus
import com.typefree.core.context.SlotAffinityDomain
import com.typefree.ime.data.DefaultPresets
import com.typefree.ime.data.SnippetEntry
import com.typefree.ime.ime.engine.CandidateMerger
import com.typefree.ime.ime.flypy.FlypyCandidate
import com.typefree.ime.network.PromptBuilder
import com.typefree.ime.privacy.LocalPiiRedactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4AndroidSlotPipelineTest {

    @Test
    fun `legacy Gson SnippetEntry without allowAiSlot field defaults to isAiSlotAllowed true`() {
        val legacyJson = """{"id":"legacy_1","title":"工作邮箱","voiceTriggers":"发邮箱","flypyCode":"/yx","content":"dev@typefree.space","enabled":true}"""
        val parsed = Gson().fromJson(legacyJson, SnippetEntry::class.java)
        assertTrue("Legacy snippet missing allowAiSlot must default to allowed via Unsafe deserialization", parsed.isAiSlotAllowed)
        assertTrue(parsed.toRawPersonalSnippetInput().allowAiSlot)
    }

    @Test
    fun `PromptBuilder keeps systemPrompt 100 percent static and injects zero-plaintext available_user_slots in userPrompt`() {
        val snippets = listOf(
            SnippetEntry(id = "1", title = "工作邮箱", voiceTriggers = "", content = "ceo@company.com"),
            SnippetEntry(id = "2", title = "个人邮箱", voiceTriggers = "", content = "personal@qq.com"),
            SnippetEntry(id = "3", title = "公司WiFi密码", voiceTriggers = "", content = "WifiPass2026!")
        )
        val slotSession = PersonalContextBus.buildSession(
            snippets = snippets.map { it.toRawPersonalSnippetInput() },
            preferredDomain = SlotAffinityDomain.WORK
        )
        val style = DefaultPresets.defaultStyles().first()

        val (hmwSys1, _) = PromptBuilder.buildHelpMeWritePrompts(
            voiceInstruction = "把我的工作邮箱发给客户",
            style = style,
            targetAppName = "飞书",
            dictionary = emptyList(),
            surroundingBeforeCursor = ""
        )
        val (hmwSys2, hmwUsr2) = PromptBuilder.buildHelpMeWritePrompts(
            voiceInstruction = "把我的工作邮箱发给客户",
            style = style,
            targetAppName = "飞书",
            dictionary = emptyList(),
            surroundingBeforeCursor = "",
            personalSlotSession = slotSession
        )
        assertEquals(hmwSys1, hmwSys2)
        assertTrue(hmwUsr2.contains("[我的槽位:工作邮箱]"))
        assertFalse(hmwUsr2.contains("ceo@company.com"))

        // Ordinary dictation without slot mention does NOT inject <available_user_slots>
        val (_, dictOrdinaryUsr) = PromptBuilder.buildDictationPrompts(
            rawSpeech = "今天下午四点同步项目进度",
            style = style,
            targetAppName = "微信",
            dictionary = emptyList(),
            surroundingBeforeCursor = "",
            personalSlotSession = slotSession
        )
        assertFalse(dictOrdinaryUsr.contains("<available_user_slots>"))

        // Dictation mentioning self slot DOES inject zero-plaintext <available_user_slots>
        val (_, dictMentionUsr) = PromptBuilder.buildDictationPrompts(
            rawSpeech = "请把附件发到我的工作邮箱",
            style = style,
            targetAppName = "微信",
            dictionary = emptyList(),
            surroundingBeforeCursor = "",
            personalSlotSession = slotSession
        )
        assertTrue(dictMentionUsr.contains("<available_user_slots>"))
        assertFalse(dictMentionUsr.contains("ceo@company.com"))
    }

    @Test
    fun `LocalPiiRedactor restores both screen-redacted PII and personal slot tokens`() {
        val redaction = LocalPiiRedactor.redactText("对方手机号 13812345678")
        val phonePlaceholder = redaction.placeholderToOriginal.keys.single()
        val slotSession = PersonalContextBus.buildSession(
            listOf(SnippetEntry(id = "1", title = "工作邮箱", content = "work@typefree.space").toRawPersonalSnippetInput())
        )
        val raw = "好的，合同直接发我邮箱 [我的槽位:工作邮箱] 即可，收到后我打你电话 $phonePlaceholder 确认"
        val restored = redaction.restoreAllSafePlaceholders(raw, slotSession)
        assertTrue(restored.contains("work@typefree.space"))
        assertTrue(restored.contains("13812345678"))
    }

    @Test
    fun `CandidateMerger places semantic snippet match at slot 2 while keeping slot 1 intact`() {
        val snippets = CandidateMerger.normalizeSnippets(
            listOf(
                SnippetEntry(id = "1", title = "工作邮箱", flypyCode = "", content = "work@typefree.space"),
                SnippetEntry(id = "2", title = "后台密码", flypyCode = "", content = "Pass#12345")
            )
        )
        val merged = CandidateMerger.mergeCandidates(
            rawCode = "yx",
            engineCandidates = listOf(FlypyCandidate("邮箱"), FlypyCandidate("游戏"), FlypyCandidate("有效")),
            normalizedSnippets = snippets,
            incognito = false
        )
        assertEquals("邮箱", merged[0].text)
        assertEquals("work@typefree.space", merged[1].text)
        assertEquals("📋工作邮箱", merged[1].codeHint)
        assertEquals("游戏", merged[2].text)
        assertFalse(merged.any { it.text.contains("Pass#12345") })
    }

    @Test
    fun `HelpMeWrite leave request injects zero slots and excludes SQL and dynamic date macros`() {
        val snippets = listOf(
            SnippetEntry(id = "sql", title = "日期", flypyCode = "/dt", content = "dt = '\${bizdate}'"),
            SnippetEntry(id = "lunar", title = "", flypyCode = "/rq", content = "##{{date}}星期四{{lunar}}"),
            SnippetEntry(id = "ts", title = "时间戳", flypyCode = "/sj", content = "{{date}} {{time}}"),
            SnippetEntry(id = "mail1", title = "工作邮箱", content = "ceo@company.com"),
            SnippetEntry(id = "mail2", title = "个人邮箱", content = "me@qq.com"),
            SnippetEntry(id = "sign", title = "邮件署名", content = "—— 张三 {{date}}")
        )
        val slotSession = PersonalContextBus.buildSession(snippets.map { it.toRawPersonalSnippetInput() })
        val style = DefaultPresets.defaultStyles().first()

        val (_, leaveUserPrompt) = PromptBuilder.buildHelpMeWritePrompts(
            voiceInstruction = "帮我请个假 写长一点",
            style = style,
            targetAppName = "笔记",
            dictionary = emptyList(),
            surroundingBeforeCursor = "",
            personalSlotSession = slotSession
        )
        assertFalse("Unrelated leave request must not inject <available_user_slots>", leaveUserPrompt.contains("<available_user_slots>"))
        assertFalse(leaveUserPrompt.contains("常用落款署名"))
        assertFalse(leaveUserPrompt.contains("日期"))
    }
}
