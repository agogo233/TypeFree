package com.typefree.core.ime

import com.typefree.core.ime.enhancer.ParsedBatchPhrase
import com.typefree.core.ime.enhancer.PhraseBatchCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhraseBatchCodecTest {

    @Test
    fun `parses Sogou WeChat and Windows INI phrases including multiline blocks and literal newlines`() {
        val raw = "\uFEFF" + """
            ; 搜狗自定义短语导出
            # 注释行应忽略
            yx,1=your@email.com
            DH=13800138000
            addr,1=
            北京市朝阳区
            国贸大厦 8 楼

            sig,2=第一行\n第二行
            multi,1=首行内容
            次行续写
            第三行续写
        """.trimIndent()

        val report = PhraseBatchCodec.parseBatchText(raw)
        assertEquals(0, report.skippedLines)
        assertEquals(5, report.items.size)

        assertEquals(ParsedBatchPhrase(code = "yx", content = "your@email.com"), report.items[0])
        assertEquals(ParsedBatchPhrase(code = "dh", content = "13800138000"), report.items[1])
        assertEquals(ParsedBatchPhrase(code = "addr", content = "北京市朝阳区\n国贸大厦 8 楼"), report.items[2])
        assertEquals(ParsedBatchPhrase(code = "sig", content = "第一行\n第二行"), report.items[3])
        assertEquals(ParsedBatchPhrase(code = "multi", content = "首行内容\n次行续写\n第三行续写"), report.items[4])
    }

    @Test
    fun `exports and re-imports TypeFree 3-column and 4-column TSV losslessly`() {
        val original = listOf(
            ParsedBatchPhrase(code = "yx", title = "工作邮箱", content = "alice@typefree.dev", voiceTriggers = "发邮箱,邮箱地址"),
            ParsedBatchPhrase(code = "/dz", title = "收件地址", content = "上海市浦东新区\n张江高科\t88号\\A座", voiceTriggers = ""),
            ParsedBatchPhrase(code = "qq", title = "客服QQ", content = "123456789", voiceTriggers = ""),
            ParsedBatchPhrase(code = "", title = "无短码备注", content = "请查收附件，谢谢！", voiceTriggers = "发附件")
        )

        val exported = PhraseBatchCodec.exportBatchText(original)
        assertTrue(exported.contains("/yx\t工作邮箱\talice@typefree.dev\t发邮箱,邮箱地址"))
        assertTrue(exported.contains("/dz\t收件地址\t上海市浦东新区\\n张江高科\\t88号\\\\A座"))
        assertTrue(exported.contains("/qq\t客服QQ\t123456789"))
        assertTrue(exported.contains("\t无短码备注\t请查收附件，谢谢！\t发附件"))

        val roundTripped = PhraseBatchCodec.parseBatchText(exported)
        assertEquals(0, roundTripped.skippedLines)
        assertEquals(4, roundTripped.items.size)
        assertEquals("yx", roundTripped.items[0].code)
        assertEquals("工作邮箱", roundTripped.items[0].title)
        assertEquals("alice@typefree.dev", roundTripped.items[0].content)
        assertEquals("发邮箱,邮箱地址", roundTripped.items[0].voiceTriggers)

        assertEquals("dz", roundTripped.items[1].code)
        assertEquals("上海市浦东新区\n张江高科\t88号\\A座", roundTripped.items[1].content)

        assertEquals("qq", roundTripped.items[2].code)
        assertEquals("客服QQ", roundTripped.items[2].title)
        assertEquals("123456789", roundTripped.items[2].content)

        assertEquals("", roundTripped.items[3].code)
        assertEquals("无短码备注", roundTripped.items[3].title)
        assertEquals("请查收附件，谢谢！", roundTripped.items[3].content)
        assertEquals("发附件", roundTripped.items[3].voiceTriggers)
    }

    @Test
    fun `parses Rime custom_phrase and Duoduo TSV formats with smart code column detection`() {
        val raw = """
            # Rime custom_phrase.txt
            北京市朝阳区	dz	100
            yx	me@example.com
            TypeFree 输入法	tf
            /gh	https://github.com/typefree
            hello	hl
            13900001111	sj	50
        """.trimIndent()

        val report = PhraseBatchCodec.parseBatchText(raw)
        assertEquals(0, report.skippedLines)
        assertEquals(6, report.items.size)

        assertEquals("dz", report.items[0].code)
        assertEquals("北京市朝阳区", report.items[0].content)

        assertEquals("yx", report.items[1].code)
        assertEquals("me@example.com", report.items[1].content)

        assertEquals("tf", report.items[2].code)
        assertEquals("TypeFree 输入法", report.items[2].content)

        assertEquals("gh", report.items[3].code)
        assertEquals("https://github.com/typefree", report.items[3].content)

        // Both columns pure lowercase -> Rime convention: col 1 = content, col 2 = code
        assertEquals("hl", report.items[4].code)
        assertEquals("hello", report.items[4].content)

        assertEquals("sj", report.items[5].code)
        assertEquals("13900001111", report.items[5].content)
    }

    @Test
    fun `parses mixed formats, plain text lines, intercepts ddcmd commands, and enforces 2000 limit`() {
        val mixed = """
            yx,1=a@b.com
            短语内容	bm
            这是一条纯文本常用语
            https://example.com/search?q=typefree&page=1
            ${'$'}ddcmd(run(calc.exe),计算器)	jsq
            bad,1=${'$'}ddcmd(run(notepad.exe),记事本)
            ${'$'}cmd(run(https://a.com),直通)	zt
        """.trimIndent()

        val report = PhraseBatchCodec.parseBatchText(mixed)
        assertEquals(4, report.items.size)
        assertEquals(3, report.skippedLines)
        assertTrue(report.warnings.size >= 3)

        assertEquals("yx", report.items[0].code)
        assertEquals("a@b.com", report.items[0].content)
        assertEquals("bm", report.items[1].code)
        assertEquals("短语内容", report.items[1].content)
        assertEquals("", report.items[2].code)
        assertEquals("这是一条纯文本常用语", report.items[2].content)
        assertEquals("", report.items[3].code)
        assertEquals("https://example.com/search?q=typefree&page=1", report.items[3].content)

        // Cap at MAX_BATCH_ITEMS (2000)
        val hugeInput = (1..2050).joinToString("\n") { "常用语条目 $it" }
        val capped = PhraseBatchCodec.parseBatchText(hugeInput)
        assertEquals(PhraseBatchCodec.MAX_BATCH_ITEMS, capped.items.size)
        assertEquals(50, capped.skippedLines)
        assertTrue(capped.warnings.any { it.contains("2000") })
    }
}
