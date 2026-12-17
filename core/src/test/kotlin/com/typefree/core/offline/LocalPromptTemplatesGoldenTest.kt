package com.typefree.core.offline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPromptTemplatesGoldenTest {

    @Test
    fun frozenConstantsMatchContract() {
        assertEquals(1, LocalPromptTemplates.PROMPT_TEMPLATE_VERSION)
        assertEquals(12, LocalPromptTemplates.COMPLETION_MAX_TOKENS)
        assertEquals(90, LocalPromptTemplates.COMPLETION_CONTEXT_MAX_CHARS)
        assertEquals(12, LocalPromptTemplates.MAX_LOCAL_DICT_TERMS)
    }

    @Test
    fun dictatePromptGoldenSnapshotAndTop12DictionaryCap() {
        val rawTerms = (1..16).map { "词条$it" } + listOf("词条1", "   ", "")
        val pair = LocalPromptTemplates.buildDictatePrompt(
            rawTranscript = "  嗯那个周三三点不对改成四点半开会  ",
            dictionaryTerms = rawTerms,
            toneHint = "专业简洁"
        )

        val expectedSystem = "TypeFree端侧引擎 | 任务:dictate | 仅输出净写正文，禁回答与前缀。"

        val expectedUser =
            "<scene_and_tone>\n目标应用：通用\n风格：专业简洁\n</scene_and_tone>\n" +
                "<personal_dictionary>\n" +
                (1..12).joinToString("\n") { "词条$it" } +
                "\n</personal_dictionary>\n" +
                "<raw_speech_transcript>\n嗯那个周三三点不对改成四点半开会\n</raw_speech_transcript>\n\n请直接输出整理后的最终上屏文本（仅输出正文）："

        assertEquals(1, pair.templateVersion)
        assertEquals(256, pair.maxTokens)
        assertEquals(expectedSystem, pair.systemPrompt)
        assertEquals(expectedUser, pair.userPrompt)
        assertFalse(pair.userPrompt.contains("词条13"))
    }

    @Test
    fun sentenceCompletionPromptGoldenSnapshotClipsTailTo90CharsAndNoDictionary() {
        val prefix = "甲".repeat(40)
        val tail = "乙".repeat(85) + "今天下班后"
        assertEquals(130, (prefix + tail).length)

        val pair = LocalPromptTemplates.buildSentenceCompletionPrompt(
            cursorBeforeContext = prefix + tail,
            toneHint = "微信口语"
        )

        val expectedSystem = "TypeFree端侧引擎 | 任务:sentence_completion | 仅输出2-20字续写，禁复读前文与引号。"

        val expectedUser =
            "<scene_and_tone>\n目标应用：通用\n风格：微信口语\n</scene_and_tone>\n" +
                "<cursor_before_context>\n$tail\n</cursor_before_context>\n\n" +
                "请直接输出自然续写的后半句（最多 20 字，不重复前文，不加引号）："

        assertEquals(1, pair.templateVersion)
        assertEquals(LocalPromptTemplates.COMPLETION_MAX_TOKENS, pair.maxTokens)
        assertEquals(expectedSystem, pair.systemPrompt)
        assertEquals(expectedUser, pair.userPrompt)
        assertEquals(90, tail.length)
        assertFalse(pair.userPrompt.contains("甲"))
        assertFalse(pair.userPrompt.contains("<personal_dictionary>"))
    }

    @Test
    fun speakToEditPromptGoldenSnapshot() {
        val pair = LocalPromptTemplates.buildSpeakToEditPrompt(
            selectedText = "明天的会议改到下午三点",
            voiceInstruction = "帮我改成更礼貌一点的英文",
            dictionaryTerms = listOf("TypeFree", "Q3"),
            toneHint = "商务邮件"
        )

        val expectedSystem = "TypeFree端侧引擎 | 任务:speak_to_edit | 仅输出替换正文，禁解释前缀。"

        val expectedUser =
            "<scene_and_tone>\n风格：商务邮件\n</scene_and_tone>\n" +
                "<personal_dictionary>\nTypeFree\nQ3\n</personal_dictionary>\n" +
                "<selected_text>\n明天的会议改到下午三点\n</selected_text>\n\n" +
                "<voice_instruction>\n帮我改成更礼貌一点的英文\n</voice_instruction>\n\n请直接输出替换后的文本结果："

        assertEquals(1, pair.templateVersion)
        assertEquals(384, pair.maxTokens)
        assertEquals(expectedSystem, pair.systemPrompt)
        assertEquals(expectedUser, pair.userPrompt)
    }

    @Test
    fun translatePromptGoldenSnapshot() {
        val pair = LocalPromptTemplates.buildTranslatePrompt(
            rawTranscript = "请问这个接口支持流式返回吗",
            targetLanguage = "English",
            dictionaryTerms = listOf("TypeFree")
        )

        val expectedSystem = "TypeFree端侧引擎 | 任务:translate | 仅输出目标语译文，禁回答与解释。"

        val expectedUser =
            "<target_language>English</target_language>\n" +
                "<scene_and_tone>\n风格：自然地道 — 母语级自然表达，符合对话语境。\n</scene_and_tone>\n" +
                "<personal_dictionary>\nTypeFree\n</personal_dictionary>\n" +
                "<raw_speech_transcript>\n请问这个接口支持流式返回吗\n</raw_speech_transcript>\n\n请直接输出【English】译文："

        assertEquals(1, pair.templateVersion)
        assertEquals(256, pair.maxTokens)
        assertEquals(expectedSystem, pair.systemPrompt)
        assertEquals(expectedUser, pair.userPrompt)
    }

    @Test
    fun helpMeWritePromptGoldenSnapshot() {
        val pair = LocalPromptTemplates.buildHelpMeWritePrompt(
            writingRequest = "礼貌拒绝周末加班，说下周一上午十点前交付",
            editorDraft = "不好意思周末有事",
            chatContext = "[对方] 周末能顺手把这个需求发了吗？",
            dictionaryTerms = listOf("TypeFree"),
            toneHint = "温和坚定"
        )

        val expectedSystem = "TypeFree端侧引擎 | 任务:help_me_write | 仅输出可直接发送的成稿正文，禁寒暄。"

        val expectedUser =
            "<scene_and_tone>\n目标应用：通用\n风格：温和坚定\n</scene_and_tone>\n" +
                "<personal_dictionary>\nTypeFree\n</personal_dictionary>\n" +
                "<editor_draft>\n不好意思周末有事\n</editor_draft>\n" +
                "<chat_context>\n[对方] 周末能顺手把这个需求发了吗？\n</chat_context>\n" +
                "<writing_request>\n礼貌拒绝周末加班，说下周一上午十点前交付\n</writing_request>\n\n请直接输出可直接发送的成稿正文："

        assertEquals(1, pair.templateVersion)
        assertEquals(384, pair.maxTokens)
        assertEquals(expectedSystem, pair.systemPrompt)
        assertEquals(expectedUser, pair.userPrompt)
    }

    @Test
    fun v2TemplatesEnforceFrozenTemperaturesCanonicalAppNamesBulletDictAndLineClipping() {
        assertEquals("微信", LocalPromptTemplates.normalizeCanonicalAppName("WeChat"))
        assertEquals("飞书", LocalPromptTemplates.normalizeCanonicalAppName("Lark"))
        assertEquals("浏览器", LocalPromptTemplates.normalizeCanonicalAppName("Chrome 搜索框"))
        assertEquals("通用", LocalPromptTemplates.normalizeCanonicalAppName("某小众未知App"))

        val longSummary = "甲".repeat(55)
        val tone = LocalPromptTemplates.formatToneHint("职场干练", longSummary)
        assertEquals("职场干练 — " + "甲".repeat(40), tone)

        val dicV2 = LocalPromptTemplates.buildDictatePrompt(
            rawTranscript = "切到卡夫卡队列",
            dictionaryTerms = listOf("Kafka (常见误识别: 卡夫卡)", "- TypeFree"),
            toneHint = tone,
            appName = "Feishu",
            templateVersion = LocalPromptTemplates.PROMPT_TEMPLATE_VERSION_V2
        )
        assertEquals(2, dicV2.templateVersion)
        assertEquals(0.0f, dicV2.temperature, 0.0001f)
        assertTrue(dicV2.userPrompt.contains("目标应用：飞书\n"))
        assertTrue(dicV2.userPrompt.contains("<personal_dictionary>\n- Kafka (常见误识别: 卡夫卡)\n- TypeFree\n</personal_dictionary>"))

        val trfV2 = LocalPromptTemplates.buildTextTransformPrompt(
            rawOrSelectedText = "明天开会时间推迟一下",
            styleName = "礼貌正式",
            styleSummary = "平视得体不卑微",
            dictionaryTerms = emptyList(),
            appName = "DingTalk",
            templateVersion = LocalPromptTemplates.PROMPT_TEMPLATE_VERSION_V2
        )
        assertEquals(0.0f, trfV2.temperature, 0.0001f)
        assertTrue(trfV2.systemPrompt.contains("任务:speak_to_edit"))
        assertTrue(trfV2.userPrompt.contains("目标应用：钉钉"))
        assertTrue(trfV2.userPrompt.contains("按「礼貌正式」风格润色改写正文（平视得体不卑微），保持原意与事实不变"))

        val cmpV2 = LocalPromptTemplates.buildSentenceCompletionPrompt(
            cursorBeforeContext = "我已经在路上了，大概还有",
            toneHint = "自然口语",
            appName = "WeChat",
            templateVersion = LocalPromptTemplates.PROMPT_TEMPLATE_VERSION_V2
        )
        assertEquals(0.0f, cmpV2.temperature, 0.0001f)
        assertTrue(cmpV2.userPrompt.contains("目标应用：微信"))

        val longChat = (1..30).joinToString("\n") { idx ->
            "$idx. [群友A(今天也要暴富)]: 这是一条用于测试按行边界逆向截断的群聊历史消息内容编号$idx。"
        }
        val helpV2 = LocalPromptTemplates.buildHelpMeWritePrompt(
            writingRequest = "礼貌说明周六不加班，周一上午交付",
            chatContext = longChat,
            toneHint = tone,
            appName = "Feishu",
            templateVersion = LocalPromptTemplates.PROMPT_TEMPLATE_VERSION_V2
        )
        assertEquals(2, helpV2.templateVersion)
        assertEquals(0.45f, helpV2.temperature, 0.0001f)
        assertTrue(helpV2.userPrompt.contains("目标应用：飞书\n"))
        // Verify line-boundary clipping did not slice mid-header
        val chatBody = helpV2.userPrompt.substringAfter("<chat_context>\n").substringBefore("\n</chat_context>")
        assertTrue(chatBody.first().isDigit())
    }
}
