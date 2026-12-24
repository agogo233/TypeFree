package com.typefree.core.context

import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.SlashSnippetEntry
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.profile.SchemaInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class Phase4PersonalContextBusTest {

    private class FakePinyinRimePort(
        private val frameMap: Map<String, List<Pair<String, String>>>
    ) : RimeCoreSessionPort {
        private val buf = StringBuilder()
        private val opts = HashMap<String, Boolean>()
        var selectCandidateCalls = 0

        override fun sendChar(ch: Char): RimeDecodeFrame {
            buf.append(ch)
            return currentFrame()
        }

        override fun sendBackspace(): RimeDecodeFrame {
            if (buf.isNotEmpty()) buf.deleteCharAt(buf.length - 1)
            return currentFrame()
        }

        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> {
            selectCandidateCalls++
            val picked = currentFrame().candidates.getOrNull(index)?.first
            buf.clear()
            return picked to currentFrame()
        }

        override fun commitCurrentComposition(): String? {
            val top = currentFrame().candidates.firstOrNull()?.first
            buf.clear()
            return top
        }

        override fun clearComposition() {
            buf.clear()
        }

        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame {
            val raw = buf.toString()
            if (raw.isEmpty()) return RimeDecodeFrame()
            val cands = frameMap[raw].orEmpty().take(maxCandidates)
            return RimeDecodeFrame(rawInput = raw, preedit = raw, candidates = cands)
        }

        override fun setOption(option: String, value: Boolean) {
            opts[option] = value
        }

        override fun getOption(option: String): Boolean = opts[option] ?: false
    }

    @Test
    fun `hard-isolates passwords, API keys, GB11643 ID cards, Luhn bank cards, macros, clipboard vars, and opt-out entries`() {
        val forbiddenSamples = listOf(
            RawPersonalSnippetInput("1", "公司后台密码", content = "Admin#2026!"),
            RawPersonalSnippetInput("2", "普通备注", content = "登录密码: SuperSecret888"),
            RawPersonalSnippetInput("3", "OpenAI配置", content = "sk-proj-AbCdEfGhIjKlMnOpQrStUvWxYz123456"),
            RawPersonalSnippetInput("4", "Gemini配置", content = "AIzaSyA1B2C3D4E5F6G7H8I9J0K1L2M3N4O5P6"),
            RawPersonalSnippetInput("5", "实名资料", content = "11010519491231002X"), // valid GB11643 18-digit ID
            RawPersonalSnippetInput("6", "收款卡", content = "4532015112830366"), // valid Luhn 16-digit card
            RawPersonalSnippetInput("7", "打开计算器", content = "\$ddcmd(calc)"),
            RawPersonalSnippetInput("8", "脚本路径", content = "/Applications/Utilities/Terminal.app"),
            RawPersonalSnippetInput("9", "剪贴板引用", content = "引用：{{clipboard}}"),
            RawPersonalSnippetInput("10", "手动关闭槽位邮箱", content = "private@xuezhao.space", allowAiSlot = false),
            RawPersonalSnippetInput("11", "已禁用邮箱", content = "disabled@xuezhao.space", enabled = false)
        )

        for (item in forbiddenSamples) {
            assertEquals(
                "Expected AI_FORBIDDEN for snippet id=${item.id} (${item.title})",
                PersonalSlotSafety.AI_FORBIDDEN,
                PersonalContextBus.classifySafety(item)
            )
        }

        val safeSamples = listOf(
            RawPersonalSnippetInput("s1", "工作邮箱", content = "work@typefree.space"),
            RawPersonalSnippetInput("s2", "个人邮箱", content = "me@gmail.com"),
            RawPersonalSnippetInput("s3", "公司收件地址", content = "深圳市南山区科技园科苑路15号"),
            RawPersonalSnippetInput("s4", "开票税号", content = "91440300MA5F123456"), // 18-char credit code, NOT ID card
            RawPersonalSnippetInput("s5", "日期落款", content = "—— 张三 {{date}}")
        )

        val fixedZone = ZoneId.of("Asia/Shanghai")
        val fixedMillis = LocalDateTime.of(2026, 5, 18, 14, 30)
            .atZone(fixedZone)
            .toInstant()
            .toEpochMilli()

        val session = PersonalContextBus.buildSession(
            snippets = forbiddenSamples + safeSamples,
            incognito = false,
            preferredDomain = SlotAffinityDomain.WORK,
            nowMillis = fixedMillis,
            zoneId = fixedZone
        )

        assertEquals(5, session.descriptors.size)
        val xml = PersonalContextBus.buildAvailableSlotsXmlBlock(session, isChineseLocale = true)

        // Zero-plaintext guarantee: XML contains symbolic slot tokens ONLY, zero raw values or secrets!
        assertTrue(xml.contains("<available_user_slots>"))
        assertTrue(xml.contains("[我的槽位:工作邮箱]"))
        assertTrue(xml.contains("[我的槽位:个人邮箱]"))
        assertTrue(xml.contains("[我的槽位:公司收件地址]"))
        assertFalse(xml.contains("work@typefree.space"))
        assertFalse(xml.contains("me@gmail.com"))
        assertFalse(xml.contains("深圳市南山区"))
        assertFalse(xml.contains("91440300MA5F123456"))
        assertFalse(xml.contains("Admin#2026!"))
        assertFalse(xml.contains("sk-proj-"))
        assertFalse(xml.contains("11010519491231002X"))
        assertFalse(xml.contains("4532015112830366"))
        assertFalse(xml.contains("private@xuezhao.space"))

        // Relationship domain ordering: WORK preferred -> 工作邮箱 sorted ahead of 个人邮箱
        val workIdx = xml.indexOf("[我的槽位:工作邮箱]")
        val personalIdx = xml.indexOf("[我的槽位:个人邮箱]")
        assertTrue("WORK affinity slot should precede PERSONAL slot in WORK context", workIdx in 0 until personalIdx)

        // Dynamic date template expanded locally in restoration map
        val restored = session.restorePlaceholders("合同请发至 [我的槽位：工作邮箱] 查收\n[我的槽位:日期落款]")
        assertEquals("合同请发至 work@typefree.space 查收\n—— 张三 2026-05-18", restored)

        // Incognito mode returns empty session immediately
        val incogSession = PersonalContextBus.buildSession(safeSamples, incognito = true)
        assertTrue(incogSession.isEmpty)
        assertEquals("", PersonalContextBus.buildAvailableSlotsXmlBlock(incogSession))
    }

    @Test
    fun `detects multi-slot same-category alternatives and swaps locally in 0ms`() {
        val snippets = listOf(
            RawPersonalSnippetInput("e_work", "工作邮箱", content = "deng@corp.com"),
            RawPersonalSnippetInput("e_home", "个人邮箱", content = "deng_personal@qq.com"),
            RawPersonalSnippetInput("addr_only", "公司地址", content = "北京市海淀区中关村大街1号")
        )
        val session = PersonalContextBus.buildSession(snippets)

        val draft = "好的王总，合同请发到我邮箱 deng@corp.com，收到后我马上核对"
        val groups = session.detectAppliedSlotSwitches(draft)
        assertEquals(1, groups.size)
        val emailGroup = groups.single()
        assertEquals(PersonalSlotCategory.EMAIL, emailGroup.category)
        assertEquals("工作邮箱", emailGroup.activeDisplayTitle)
        assertEquals("deng@corp.com", emailGroup.activeExpandedValue)
        assertEquals(1, emailGroup.alternatives.size)
        assertEquals("个人邮箱", emailGroup.alternatives.single().displayTitle)
        assertEquals("deng_personal@qq.com", emailGroup.alternatives.single().expandedValue)

        val swapped = PersonalSlotSession.swapAppliedSlotValue(
            currentText = draft,
            fromValue = emailGroup.activeExpandedValue,
            toValue = emailGroup.alternatives.single().expandedValue
        )
        assertEquals("好的王总，合同请发到我邮箱 deng_personal@qq.com，收到后我马上核对", swapped)

        // Reverse switch detection works bidirectionally
        val reverseGroups = session.detectAppliedSlotSwitches(swapped)
        assertEquals("个人邮箱", reverseGroups.single().activeDisplayTitle)
        assertEquals("工作邮箱", reverseGroups.single().alternatives.single().displayTitle)
    }

    @Test
    fun `single-stage spoken slot mention detector and dictation mention gate avoid false triggers`() {
        val session = PersonalContextBus.buildSession(
            listOf(
                RawPersonalSnippetInput("1", "工作邮箱", content = "dev@typefree.space"),
                RawPersonalSnippetInput("2", "公司收件地址", content = "上海市徐汇区虹漕路88号")
            )
        )

        assertFalse(PersonalContextBus.hasRelevantDictationMention("今天下午三点开会讨论需求", session))
        assertNull(PersonalContextBus.detectSpokenSlotMention("麻烦把邮件发给张经理", session))

        val utterance = "麻烦把电子合同发到我的工作邮箱谢谢"
        assertTrue(PersonalContextBus.hasRelevantDictationMention(utterance, session))
        val match = PersonalContextBus.detectSpokenSlotMention(utterance, session)
        assertNotNull(match)
        assertEquals("我的工作邮箱", match!!.matchedSpan)
        assertEquals("dev@typefree.space", match.expandedValue)
        assertEquals(
            "麻烦把电子合同发到dev@typefree.space谢谢",
            utterance.replaceRange(match.spanStart, match.spanEnd, match.expandedValue)
        )
    }

    @Test
    fun `universal keyboard semantic candidate matching surfaces safe snippets at slot 2-3 without hijacking slot 1 or writing userdb`() {
        val pinyinProfile = SchemaInspector.inspect(
            """
            schema:
              schema_id: rime_ice
              name: 雾凇拼音
            engine:
              translators:
                - script_translator
            """.trimIndent()
        )
        val fakePort = FakePinyinRimePort(
            mapOf(
                "youxiang" to listOf("邮箱" to "", "有想" to "", "幽香" to ""),
                "gongsi" to listOf("公司" to "", "公式" to "")
            )
        )
        val coordinator = TypeFreeKeyCoordinator(profile = pinyinProfile, rimePort = fakePort)
        coordinator.updateSlashSnippets(
            listOf(
                SlashSnippetEntry(code = "", title = "工作邮箱", content = "work@typefree.space"), // even WITHOUT /code!
                SlashSnippetEntry(code = "/gryx", title = "个人邮箱", content = "me@gmail.com"),
                SlashSnippetEntry(code = "/pwd", title = "邮箱密码", content = "SecretPass#99"), // forbidden!
                SlashSnippetEntry(code = "/off", title = "备用邮箱", content = "off@typefree.space", allowAiSlot = false)
            )
        )

        "youxiang".forEach { coordinator.onCharKey(it) }
        val snap = coordinator.snapshotUi()
        assertEquals("邮箱", snap.candidates[0].commitText) // Slot #1 preserved for Spacebar!
        assertEquals("work@typefree.space", snap.candidates[1].commitText)
        assertEquals("📋工作邮箱", snap.candidates[1].codeHint)
        assertEquals("me@gmail.com", snap.candidates[2].commitText)
        assertEquals("📋个人邮箱", snap.candidates[2].codeHint)
        assertFalse(snap.candidates.any { it.commitText.contains("SecretPass") })
        assertFalse(snap.candidates.any { it.commitText.contains("off@typefree.space") })

        // Selecting slot #2 commits directly with 0 Rime selectCandidate userdb write and feedToAutoLearn == false
        val pickRes = coordinator.selectCandidate(1)
        assertTrue(pickRes is CoordinatorKeyOutcome.Commit)
        val commit = pickRes as CoordinatorKeyOutcome.Commit
        assertEquals("work@typefree.space", commit.action.let { (it as com.typefree.core.ime.coordinator.CommitAction.PlainText).text })
        assertFalse(commit.feedToAutoLearn)
        assertEquals(0, fakePort.selectCandidateCalls)

        // Generic word "公司" must NOT false-trigger semantic snippet suggestions
        "gongsi".forEach { coordinator.onCharKey(it) }
        val gongsiSnap = coordinator.snapshotUi()
        assertEquals(listOf("公司", "公式"), gongsiSnap.candidates.map { it.commitText })
    }

    @Test
    fun `excludes SQL code macros, dynamic date templates, starter placeholders, and gates slots by turn relevance`() {
        val mixedSnippets = listOf(
            RawPersonalSnippetInput("sql_1", "业务日期", shortcutCode = "/dt", content = "dt = '\${bizdate}'"),
            RawPersonalSnippetInput("date_md", "", shortcutCode = "/rq", content = "##{{date}}星期四{{lunar}}"),
            RawPersonalSnippetInput("date_ts", "当前时间", shortcutCode = "/sj", content = "{{date:yyyy MM dd}} {{time}}"),
            RawPersonalSnippetInput("starter_yx", "常用邮箱", shortcutCode = "/yx", content = "your.name@example.com"),
            RawPersonalSnippetInput("starter_dz", "收件地址模板", shortcutCode = "/dzh", content = "收件人：{{cursor}}｜电话：138-0000-0000｜地址：请替换为您的常用地址"),
            RawPersonalSnippetInput("starter_lk", "日期落款", shortcutCode = "/lk", content = "—— {{date:yyyy.MM.dd}} {{time}}"),
            RawPersonalSnippetInput("code_wrap", "代码块包裹", shortcutCode = "/dm", content = "```\n{{cursor}}\n```"),
            RawPersonalSnippetInput("random_memo", "常用寒暄", content = "收到，我稍后看下回复你"),
            // Genuine personal profile slots:
            RawPersonalSnippetInput("real_work_mail", "工作邮箱", content = "work@company.com"),
            RawPersonalSnippetInput("real_home_mail", "个人邮箱", content = "me@personal.com"),
            RawPersonalSnippetInput("real_addr", "公司收件地址", content = "深圳市南山区科技园科苑路15号"),
            RawPersonalSnippetInput("real_signoff", "邮件署名", content = "—— 张三 {{date}}")
        )

        val session = PersonalContextBus.buildSession(mixedSnippets, preferredDomain = SlotAffinityDomain.WORK)
        val slotTitles = session.descriptors.map { it.displayTitle }
        assertEquals(listOf("工作邮箱", "公司收件地址", "邮件署名", "个人邮箱"), slotTitles)

        // Unrelated leave request ("帮我请个假 写长一点") MUST inject 0 slots!
        val leaveXml = PersonalContextBus.buildAvailableSlotsXmlBlock(
            session = session,
            isChineseLocale = true,
            turnContextTexts = listOf("帮我请个假 写长一点")
        )
        assertEquals("", leaveXml)

        // Email request injects BOTH work & personal email (preserving 0ms multi-slot swap) without unrelated address/signoff
        val emailXml = PersonalContextBus.buildAvailableSlotsXmlBlock(
            session = session,
            isChineseLocale = true,
            turnContextTexts = listOf("麻烦发个邮箱给我，我把合同发你")
        )
        assertTrue(emailXml.contains("[我的槽位:工作邮箱]"))
        assertTrue(emailXml.contains("[我的槽位:个人邮箱]"))
        assertFalse(emailXml.contains("[我的槽位:公司收件地址]"))
        assertFalse(emailXml.contains("[我的槽位:邮件署名]"))
    }

    @Test
    fun `blocks short sk- test keys and DeepSeek API credential titles and disables semantic candidates on shape-code schemas`() {
        // 1. Short sk-43457347 + "DeepSeek API" title must be strictly AI_FORBIDDEN
        val shortSkSnippet = RawPersonalSnippetInput(
            id = "ds_api",
            title = "DeepSeek API",
            content = "sk-43457347"
        )
        assertEquals(PersonalSlotSafety.AI_FORBIDDEN, PersonalContextBus.classifySafety(shortSkSnippet))
        assertEquals(
            PersonalSlotSafety.AI_FORBIDDEN,
            PersonalContextBus.classifySafety(
                RawPersonalSnippetInput(id = "api_plain", title = "DeepSeek API", content = "99887766aabb")
            )
        )
        assertEquals(
            PersonalSlotSafety.AI_FORBIDDEN,
            PersonalContextBus.classifySafety(
                RawPersonalSnippetInput(id = "token_cn", title = "飞书机器人令牌", content = "cli_a1b2c3d4e5")
            )
        )
        val session = PersonalContextBus.buildSession(listOf(shortSkSnippet))
        assertTrue(session.isEmpty)

        // 2. Shape-code / Yinxing / Push-topup schemas must NOT inject semantic snippet candidates (preserving 4-code unique auto-commit)
        val shapeProfiles = listOf(
            com.typefree.core.ime.profile.SchemaProfile.defaultXiaoheFlypy(),
            SchemaInspector.inspect(
                """
                schema:
                  schema_id: tiger
                  name: 虎码
                speller:
                  max_code_length: 4
                  auto_select: true
                engine:
                  translators:
                    - table_translator
                """.trimIndent()
            )
        )
        for (shapeProfile in shapeProfiles) {
            val fakePort = FakePinyinRimePort(
                mapOf("yxl" to listOf("邮箱" to ""))
            )
            val coordinator = TypeFreeKeyCoordinator(profile = shapeProfile, rimePort = fakePort)
            coordinator.updateSlashSnippets(
                listOf(SlashSnippetEntry(code = "/yx", title = "工作邮箱", content = "work@typefree.space"))
            )
            // Typing 3 codes "yxl" showing "邮箱" must keep ONLY 1 candidate without injecting "work@typefree.space"
            "yxl".forEach { coordinator.onCharKey(it) }
            val snap = coordinator.snapshotUi()
            assertEquals(listOf("邮箱"), snap.candidates.map { it.commitText })
        }
    }
}
