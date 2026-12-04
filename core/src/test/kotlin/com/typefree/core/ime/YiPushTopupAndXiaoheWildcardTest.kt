package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.CoordinatorModeBadge
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YiPushTopupAndXiaoheWildcardTest {

    private val yiSchemaYaml = """
        # Rime schema
        schema:
          name: 逸码
          schema_id: yi
          version: "1.0"
          author:
            - 小泥巴
          description: |
            26码元单字顶功输入法
          dependencies:
            - pinyin_simp
            - sucheng
        engine:
          translators:
            - punct_translator
            - table_translator
            - script_translator@pinyin_lookup
            - script_translator@sucheng_lookup
        speller:
          auto_select: true
        translator:
          dictionary: yi
          enable_completion: true
        punctuator:
          import_preset: default
    """.trimIndent()

    /**
     * Simulates `librime` `Speller::AutoSelectPreviousMatch` on variable-length push-topup tables (`yi`).
     */
    private class FakePushTopupRimePort(
        private val dict: Map<String, List<String>>
    ) : RimeCoreSessionPort {
        private var buf: String = ""
        private val opts = mutableMapOf<String, Boolean>()

        private fun hasAnyPrefix(code: String): Boolean =
            dict.keys.any { it == code || it.startsWith(code) }

        override fun sendChar(ch: Char): RimeDecodeFrame {
            val next = buf + ch
            if (buf.isNotEmpty() && !hasAnyPrefix(next)) {
                val prevTop = dict[buf]?.firstOrNull()
                if (prevTop != null) {
                    buf = ch.toString()
                    val cands = matchingCandidates(buf)
                    return RimeDecodeFrame(
                        rawInput = buf,
                        preedit = buf,
                        candidates = cands,
                        autoCommittedText = prevTop
                    )
                }
            }
            buf = next
            val cands = matchingCandidates(buf)
            // Unique terminal entry with zero longer continuations auto-selects natively
            if (cands.size == 1 && dict[buf]?.size == 1 && dict.keys.none { it.length > buf.length && it.startsWith(buf) }) {
                val unique = cands[0].first
                buf = ""
                return RimeDecodeFrame(rawInput = "", preedit = "", candidates = emptyList(), autoCommittedText = unique)
            }
            return RimeDecodeFrame(rawInput = buf, preedit = buf, candidates = cands)
        }

        private fun matchingCandidates(code: String): List<Pair<String, String>> {
            val exact = dict[code].orEmpty().map { it to "" }
            val compl = dict.entries
                .filter { it.key.length > code.length && it.key.startsWith(code) }
                .flatMap { (k, words) -> words.map { w -> w to "~${k.removePrefix(code)}" } }
            return exact + compl
        }

        override fun sendBackspace(): RimeDecodeFrame {
            if (buf.isNotEmpty()) buf = buf.dropLast(1)
            return RimeDecodeFrame(rawInput = buf, preedit = buf, candidates = matchingCandidates(buf))
        }

        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> {
            val cands = matchingCandidates(buf)
            val chosen = cands.getOrNull(index)?.first
            buf = ""
            return chosen to RimeDecodeFrame()
        }

        override fun commitCurrentComposition(): String? {
            val top = matchingCandidates(buf).firstOrNull()?.first
            buf = ""
            return top
        }

        override fun clearComposition() {
            buf = ""
        }

        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame =
            RimeDecodeFrame(rawInput = buf, preedit = buf, candidates = matchingCandidates(buf).take(maxCandidates))

        override fun setOption(option: String, value: Boolean) {
            opts[option] = value
        }

        override fun getOption(option: String): Boolean = opts[option] ?: false
    }

    @Test
    fun `SchemaInspector classifies rime-yi and native table auto_select schemas as PUSH_TOPUP_CODE`() {
        val meta = SchemaInspector.parseSchemaYaml(yiSchemaYaml)
        assertEquals("yi", meta.schemaId)
        assertEquals("逸码", meta.displayName)
        assertTrue("Multiline block description must be parsed", meta.description.contains("顶功"))

        val profile = SchemaInspector.inspect(yiSchemaYaml)
        assertEquals(SchemaArchetype.PUSH_TOPUP_CODE, profile.archetype)
        assertEquals(0, profile.maxCodeLength)
        assertFalse(profile.fifthKeyTopCommit)
        assertFalse(profile.autoCommitUniqueFull)

        // Even if description does NOT mention "顶功", table_translator + auto_select: true without max_code_length / auto_select_pattern must still detect PUSH_TOPUP_CODE
        val genericAutoSelectYaml = """
            schema:
              schema_id: custom_varlen
              name: 变长无顶功字样
              description: 纯码元输入方案
            engine:
              translators:
                - table_translator
            speller:
              auto_select: true
            translator:
              dictionary: custom_varlen
        """.trimIndent()
        val genericProfile = SchemaInspector.inspect(genericAutoSelectYaml)
        assertEquals(SchemaArchetype.PUSH_TOPUP_CODE, genericProfile.archetype)
        assertEquals(0, genericProfile.maxCodeLength)
        assertFalse(genericProfile.fifthKeyTopCommit)
        assertFalse(genericProfile.autoCommitUniqueFull)
    }

    @Test
    fun `yi 2-code push-topup and 5-to-6-code characters type cleanly without 4-code truncation`() {
        val profile = SchemaInspector.inspect(yiSchemaYaml)
        val port = FakePushTopupRimePort(
            mapOf(
                "dk" to listOf("的"),
                "dki" to listOf("右"),
                "dkeie" to listOf("磋"),
                "f" to listOf("一"),
                "fle" to listOf("土"),
                "fleie" to listOf("圣"),
                "fleiei" to listOf("怪"),
                "h" to listOf("心"),
                "hkouuu" to listOf("悦")
            )
        )
        val coord = TypeFreeKeyCoordinator(profile = profile, rimePort = port)

        // 1) 2-code `dk` (`的`) + next char initial `f` -> pushes `的` and keeps `f` composing!
        assertTrue(coord.onCharKey('d') is CoordinatorKeyOutcome.Consumed)
        val afterDk = coord.onCharKey('k') as CoordinatorKeyOutcome.Consumed
        assertEquals("的", afterDk.ui.candidates.first().commitText)

        val pushOnF = coord.onCharKey('f')
        assertTrue("Expected push-commit on 'f', got $pushOnF", pushOnF is CoordinatorKeyOutcome.Commit)
        val commitDk = pushOnF as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("的", fromRimeNative = true), commitDk.action)
        assertEquals("f", commitDk.ui.rawCode)

        // 2) Continue typing `leie` (`fleie` = 5 codes!) -> must NOT truncate or push-commit at 4th/5th key!
        assertTrue(coord.onCharKey('l') is CoordinatorKeyOutcome.Consumed)
        assertTrue(coord.onCharKey('e') is CoordinatorKeyOutcome.Consumed)
        assertTrue(coord.onCharKey('i') is CoordinatorKeyOutcome.Consumed)
        val afterFleie = coord.onCharKey('e') as CoordinatorKeyOutcome.Consumed
        assertEquals("fleie", afterFleie.ui.rawCode)
        assertEquals("圣", afterFleie.ui.candidates.first().commitText)

        // 3) Next char initial `h` pushes `圣` and starts 6-code `hkouuu` -> `悦`!
        val pushOnH = coord.onCharKey('h') as CoordinatorKeyOutcome.Commit
        assertEquals(CommitAction.PlainText("圣", fromRimeNative = true), pushOnH.action)
        assertEquals("h", pushOnH.ui.rawCode)

        assertTrue(coord.onCharKey('k') is CoordinatorKeyOutcome.Consumed)
        assertTrue(coord.onCharKey('o') is CoordinatorKeyOutcome.Consumed)
        assertTrue(coord.onCharKey('u') is CoordinatorKeyOutcome.Consumed)
        assertTrue(coord.onCharKey('u') is CoordinatorKeyOutcome.Consumed)
        val sixCodeRes = coord.onCharKey('u')
        // `hkouuu` has no 7-code continuation in FakePushTopupRimePort, so Rime auto-commits `悦` on 6th key!
        assertTrue(sixCodeRes is CoordinatorKeyOutcome.Commit)
        assertEquals(CommitAction.PlainText("悦", fromRimeNative = true), (sixCodeRes as CoordinatorKeyOutcome.Commit).action)
    }

    @Test
    fun `Backtick wildcard works for Xiaohe Flypy sound-and-shape lookup and is strictly disabled on non-Xiaohe schemas`() {
        val revMap = mapOf(
            "瘠" to listOf("jibo"),
            "机" to listOf("jimu"),
            "丁" to listOf("dkal")
        )
        val xiaoheProfile = com.typefree.core.ime.profile.SchemaProfile.defaultXiaoheFlypy()
        val xiaohePort = FakePushTopupRimePort(mapOf("ji" to listOf("几"), "jibo" to listOf("瘠")))
        val xiaoheCoord = TypeFreeKeyCoordinator(
            profile = xiaoheProfile,
            rimePort = xiaohePort,
            directCommandEngine = DirectCommandEngine(reverseLookupMap = revMap)
        )

        // 1) Idle `\`al` (知形查音) -> `丁〔dkal〕`
        val idleTick = xiaoheCoord.onCharKey('`') as CoordinatorKeyOutcome.Consumed
        assertEquals("`", idleTick.ui.rawCode)
        assertEquals(CoordinatorModeBadge.REVERSE_LOOKUP, idleTick.ui.badge)
        xiaoheCoord.onCharKey('a')
        val afterAl = xiaoheCoord.onCharKey('l') as CoordinatorKeyOutcome.Consumed
        assertEquals("丁", afterAl.ui.candidates.first().commitText)
        assertEquals("dkal", afterAl.ui.candidates.first().codeHint)
        xiaoheCoord.reset()

        // 2) Composing `ji\`` (知音查形) -> `瘠〔jibo〕`, `机〔jimu〕` + Backspace restores `ji`
        xiaoheCoord.onCharKey('j')
        xiaoheCoord.onCharKey('i')
        val afterJiTick = xiaoheCoord.onCharKey('`') as CoordinatorKeyOutcome.Consumed
        assertEquals(CoordinatorModeBadge.REVERSE_LOOKUP, afterJiTick.ui.badge)
        assertTrue(afterJiTick.ui.candidates.any { it.commitText == "瘠" && it.codeHint == "jibo" })
        val backToJi = xiaoheCoord.onBackspace() as CoordinatorKeyOutcome.Consumed
        assertEquals("ji", backToJi.ui.rawCode)
        assertEquals("几", backToJi.ui.candidates.first().commitText)

        // 3) On non-Xiaohe schema (`yi`), backtick commits as punctuation instead of entering wildcard mode!
        val yiProfile = SchemaInspector.inspect(yiSchemaYaml)
        val yiCoord = TypeFreeKeyCoordinator(
            profile = yiProfile,
            rimePort = FakePushTopupRimePort(emptyMap()),
            directCommandEngine = DirectCommandEngine(reverseLookupMap = revMap)
        )
        val yiTick = yiCoord.onCharKey('`')
        assertTrue("Non-Xiaohe schema must NOT enter wildcard composing mode on backtick", yiTick is CoordinatorKeyOutcome.Commit)
    }
}
