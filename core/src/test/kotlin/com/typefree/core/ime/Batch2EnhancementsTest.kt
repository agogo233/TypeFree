package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.SlashSnippetEntry
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.FuzzyPinyinCatalog
import com.typefree.core.ime.enhancer.SnippetTemplateExpander
import com.typefree.core.ime.enhancer.VModeAndStrokeHelper
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class Batch2EnhancementsTest {

    @Test
    fun `VModeAndStrokeHelper converts numbers, RMB uppercase, dates, math expressions, and five-stroke lookup`() {
        // 1. Pure numbers & financial RMB uppercase
        assertEquals("一千二百三十四点五六", VModeAndStrokeHelper.toChineseNumber("1234.56", uppercase = false))
        assertEquals("壹仟贰佰叁拾肆点伍陆", VModeAndStrokeHelper.toChineseNumber("1234.56", uppercase = true))
        assertEquals("壹仟贰佰叁拾肆元伍角陆分", VModeAndStrokeHelper.toRmbUppercase("1234.56"))
        assertEquals("壹万零捌拾陆元整", VModeAndStrokeHelper.toRmbUppercase("10086"))
        assertEquals("零元整", VModeAndStrokeHelper.toRmbUppercase("0"))
        assertEquals("伍角整", VModeAndStrokeHelper.toRmbUppercase("0.5"))

        val numCands = VModeAndStrokeHelper.evaluateVMode("v=1234.56", isDoublePinyin = false)
        assertNotNull(numCands)
        assertTrue(numCands!!.any { it.first == "壹仟贰佰叁拾肆元伍角陆分" && it.second.startsWith("金额大写") })
        assertTrue(numCands.any { it.first == "1,234.56" && it.second.startsWith("千分位") })

        // 2. Date & Lunar conversion (`v=2026.12.9` & Double Pinyin `V=2026-12-09`)
        val dateCands = VModeAndStrokeHelper.evaluateVMode("v=2026.12.9", isDoublePinyin = false)
        assertNotNull(dateCands)
        assertTrue(dateCands!!.any { it.first == "2026年12月9日" })
        assertTrue(dateCands.any { it.first == "二〇二六年十二月九日" })
        assertTrue(dateCands.any { it.second == "农历" && it.first.contains("丙午年") })

        val dpDateCands = VModeAndStrokeHelper.evaluateVMode("V=2026-12-09", isDoublePinyin = true)
        assertNotNull(dpDateCands)
        assertEquals(dateCands.first().first, dpDateCands!!.first().first)

        // 3. Active math expressions (`v=(125+37)*8` & `v(125+37)*8` & `v2^10`)
        val mathCands = VModeAndStrokeHelper.evaluateVMode("v=(125+37)*8", isDoublePinyin = false)
        assertNotNull(mathCands)
        assertEquals("1296", mathCands!!.first().first)
        assertTrue(mathCands.any { it.first == "(125+37)×8=1296" })
        assertTrue(mathCands.any { it.first == "壹仟贰佰玖拾陆元整" })

        val directParen = VModeAndStrokeHelper.evaluateVMode("v(125+37)*8", isDoublePinyin = false)
        assertEquals("1296", directParen?.firstOrNull()?.first)

        val powerExpr = VModeAndStrokeHelper.evaluateVMode("v2^10", isDoublePinyin = false)
        assertEquals("1024", powerExpr?.firstOrNull()?.first)

        // 4. Unified rich V mode (4.0.6-kb.2): `v1`, `v10`, `v11` all stay in numeric/expr mode with circled numerals for 0..10
        assertTrue(VModeAndStrokeHelper.isVModeNumericOrExprPrefix("v1", isDoublePinyin = false))
        assertTrue(VModeAndStrokeHelper.isVModeNumericOrExprPrefix("v10", isDoublePinyin = false))
        assertTrue(VModeAndStrokeHelper.isVModeNumericOrExprPrefix("v11", isDoublePinyin = false))
        val v1Cands = VModeAndStrokeHelper.evaluateVMode("v1", isDoublePinyin = false)
        assertNotNull(v1Cands)
        assertTrue(v1Cands!!.any { it.first == "一" })
        assertTrue(v1Cands.any { it.first == "①" })
        val v11Cands = VModeAndStrokeHelper.evaluateVMode("v11", isDoublePinyin = false)
        assertNotNull(v11Cands)
        assertEquals("十一", v11Cands!!.first().first)

        // 5. Five-stroke lookup (`h/s/p/n/z`) with pinyin pronunciation comments
        assertTrue(VModeAndStrokeHelper.isStrokeSequence("hspnz"))
        assertFalse(VModeAndStrokeHelper.isStrokeSequence("huohuo"))
        val hh = VModeAndStrokeHelper.lookupStrokeCandidates("hh")
        assertTrue("Expected 二 for stroke 'hh'", hh.any { it.first == "二" && it.second.contains("èr") })
        val hs = VModeAndStrokeHelper.lookupStrokeCandidates("hs")
        assertTrue(
            "Stroke prefix 'hs' should return >24 entries without 24-item truncation, got ${hs.size}",
            hs.size > 24 && hs.any { it.first == "壵" }
        )
        val chu = VModeAndStrokeHelper.lookupStrokeCandidates("hszhhszhhszh")
        assertTrue("Expected 矗 for stroke", chu.any { it.first == "矗" && it.second.contains("chù") })
    }

    @Test
    fun `FuzzyPinyinCatalog normalizes ids and resolves accurate Rime derive lines`() {
        val norm = FuzzyPinyinCatalog.normalizeIds(listOf("IN_ING", "z_zh", "unknown_rule", "z_zh"))
        assertEquals(listOf("z_zh", "in_ing"), norm)
        val derives = FuzzyPinyinCatalog.resolveDeriveLines(norm)
        assertTrue(derives.contains("derive/^zh/z/"))
        assertTrue(derives.contains("derive/^z([^h])/zh$1/"))
        assertTrue(derives.contains("derive/in$/ing/"))
        assertTrue(derives.contains("derive/ing$/in/"))
    }

    @Test
    fun `SnippetTemplateExpander expands dynamic placeholders, redacts clipboard in incognito, and computes cursor offset`() {
        val zone = ZoneId.of("Asia/Shanghai")
        val fixedMs = LocalDateTime.of(2026, 12, 10, 9, 45).atZone(zone).toInstant().toEpochMilli()

        val expanded = SnippetTemplateExpander.expand(
            template = "[{{date}} {{time}} {{weekday}} {{lunar}}] 参考：{{clipboard}} -> 结论：$|",
            nowMillis = fixedMs,
            clipboardText = "  TypeFree  ",
            incognito = false,
            zoneId = zone
        )
        assertTrue(expanded.text.contains("2026-12-10 09:45 星期四"))
        assertTrue(expanded.text.contains("丙午年"))
        assertTrue(expanded.text.contains("参考：TypeFree"))
        assertTrue(expanded.hasCursorMarker)
        assertEquals("", expanded.rightPart)

        // Cursor marker inside text produces PairedText for exact left-shift
        val paired = SnippetTemplateExpander.expand(
            template = "【{{date_cn}}】请查收：$|，谢谢！",
            nowMillis = fixedMs,
            clipboardText = "secret",
            incognito = true,
            zoneId = zone
        )
        assertEquals("【2026年12月10日】请查收：，谢谢！", paired.text)
        val action = paired.toCommitAction()
        assertTrue(action is CommitAction.PairedText)
        assertEquals("【2026年12月10日】请查收：", (action as CommitAction.PairedText).left)
        assertEquals("，谢谢！", action.right)

        // Clipboard must be redacted under incognito mode
        val incog = SnippetTemplateExpander.expand(
            template = "clip={{clipboard}}",
            nowMillis = fixedMs,
            clipboardText = "my-secret-password",
            incognito = true,
            zoneId = zone
        )
        assertEquals("clip=", incog.text)
    }

    @Test
    fun `SnippetTemplateExpander normalizes CRLF and lone CR across templates, clipboard, and cursor splits`() {
        val zone = ZoneId.of("Asia/Shanghai")
        val fixedMs = LocalDateTime.of(2026, 12, 10, 9, 45).atZone(zone).toInstant().toEpochMilli()

        val multiLine = SnippetTemplateExpander.expand(
            template = "北京市朝阳区\r\n国贸大厦8楼\r联系人：张三",
            nowMillis = fixedMs,
            zoneId = zone
        )
        assertEquals("北京市朝阳区\n国贸大厦8楼\n联系人：张三", multiLine.text)
        assertFalse(multiLine.text.contains('\r'))

        val withClipboardAndCursor = SnippetTemplateExpander.expand(
            template = "收件信息：\r\n{{clipboard}}\r\n备注：$|（请电话联系）\r\n谢谢",
            nowMillis = fixedMs,
            clipboardText = "张三\r\n13800000000\r朝阳区",
            incognito = false,
            zoneId = zone
        )
        assertFalse(withClipboardAndCursor.text.contains('\r'))
        assertFalse(withClipboardAndCursor.leftPart.contains('\r'))
        assertFalse(withClipboardAndCursor.rightPart.contains('\r'))
        assertEquals("收件信息：\n张三\n13800000000\n朝阳区\n备注：", withClipboardAndCursor.leftPart)
        assertEquals("（请电话联系）\n谢谢", withClipboardAndCursor.rightPart)
        assertEquals("收件信息：\n张三\n13800000000\n朝阳区\n备注：（请电话联系）\n谢谢", withClipboardAndCursor.text)
    }

    @Test
    fun `TypeFreeKeyCoordinator supports inline dynamic snippet mixing and nl lunar date`() {
        val fakePort = object : RimeCoreSessionPort {
            private var buf = ""
            override fun sendChar(ch: Char): RimeDecodeFrame {
                buf += ch
                val cands = when (buf) {
                    "yx" -> listOf("游戏" to "")
                    "nl" -> listOf("哪里" to "")
                    else -> emptyList()
                }
                return RimeDecodeFrame(rawInput = buf, preedit = buf, candidates = cands)
            }
            override fun sendBackspace(): RimeDecodeFrame {
                buf = buf.dropLast(1)
                return RimeDecodeFrame(rawInput = buf, preedit = buf)
            }
            override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> = null to RimeDecodeFrame()
            override fun commitCurrentComposition(): String? = null
            override fun clearComposition() { buf = "" }
            override fun currentFrame(maxCandidates: Int): RimeDecodeFrame =
                RimeDecodeFrame(rawInput = buf, preedit = buf, candidates = if (buf == "yx") listOf("游戏" to "") else if (buf == "nl") listOf("哪里" to "") else emptyList())
            override fun setOption(option: String, value: Boolean) {}
            override fun getOption(option: String): Boolean = false
        }

        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultSentencePinyin(),
            rimePort = fakePort,
            applyInitialIsolationOptions = false
        )
        coord.setInlineSnippetCandidatesEnabled(true)
        coord.updateSlashSnippets(
            listOf(SlashSnippetEntry(code = "yx", title = "常用邮箱", content = "dev@typefree.app$|"))
        )

        val fixedMs = LocalDateTime.of(2026, 12, 10, 10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        coord.onCharKey('y', fixedMs)
        val yxOut = coord.onCharKey('x', fixedMs) as CoordinatorKeyOutcome.Consumed
        assertTrue(
            "Inline snippet 'yx' should appear alongside normal Rime candidates",
            yxOut.ui.candidates.any { it.commitText == "dev@typefree.app" && it.codeHint == "短语" }
        )

        coord.reset()
        coord.onCharKey('n', fixedMs)
        val nlOut = coord.onCharKey('l', fixedMs) as CoordinatorKeyOutcome.Consumed
        assertTrue(
            "Typing 'nl' should surface lunar calendar candidate",
            nlOut.ui.candidates.any { it.codeHint == "农历" && it.commitText.contains("丙午年") }
        )
    }
}
