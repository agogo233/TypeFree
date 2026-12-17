package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.CoordinatorKeyOutcome
import com.typefree.core.ime.coordinator.CoordinatorModeBadge
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.RimeCoreSessionPort
import com.typefree.core.ime.coordinator.RimeDecodeFrame
import com.typefree.core.ime.coordinator.TypeFreeKeyCoordinator
import com.typefree.core.ime.enhancer.DirectCommandEngine
import com.typefree.core.ime.importer.SchemaPackageImporter
import com.typefree.core.ime.profile.SchemaArchetype
import com.typefree.core.ime.profile.SchemaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PowerTypingSweetenersTest {

    private class MapRimePort(
        private val table: Map<String, List<Pair<String, String>>> = emptyMap(),
        var asciiPunct: Boolean = false
    ) : RimeCoreSessionPort {
        private val buf = StringBuilder()

        override fun sendChar(ch: Char): RimeDecodeFrame {
            buf.append(ch)
            return currentFrame()
        }

        override fun sendBackspace(): RimeDecodeFrame {
            if (buf.isNotEmpty()) buf.deleteCharAt(buf.length - 1)
            return currentFrame()
        }

        override fun selectCandidate(index: Int): Pair<String?, RimeDecodeFrame> {
            val out = table[buf.toString()]?.getOrNull(index)?.first
            buf.clear()
            return out to RimeDecodeFrame()
        }

        override fun commitCurrentComposition(): String? = buf.toString().also { buf.clear() }.ifEmpty { null }
        override fun clearComposition() { buf.clear() }
        override fun currentFrame(maxCandidates: Int): RimeDecodeFrame {
            val raw = buf.toString()
            return RimeDecodeFrame(raw, raw, table[raw].orEmpty())
        }
        override fun setOption(option: String, value: Boolean) {
            if (option == "ascii_punct") asciiPunct = value
        }
        override fun getOption(option: String): Boolean = if (option == "ascii_punct") asciiPunct else false
    }

    @Test
    fun `01_wubi86_and_tiger_support_backtick_wildcard_when_reverse_lookup_loaded_while_sentence_pinyin_blocks_it`() {
        val wubiRevMap = mapOf(
            "烁" to listOf("oqiy", "oqi"),
            "炼" to listOf("oan"),
            "焊" to listOf("ojfh")
        )
        val wubiProfile = SchemaProfile(
            schemaId = "wubi86",
            displayName = "五笔86",
            archetype = SchemaArchetype.FIXED_SHAPECODE,
            maxCodeLength = 4,
            directCommandsEnabled = false
        )
        val port = MapRimePort(mapOf("oq" to listOf("火" to "")))
        val wubiCoord = TypeFreeKeyCoordinator(
            profile = wubiProfile,
            rimePort = port,
            directCommandEngine = DirectCommandEngine(reverseLookupMap = wubiRevMap)
        )

        // Prefix wildcard `oq\`` -> finds `烁` (oqiy)
        wubiCoord.onCharKey('o')
        wubiCoord.onCharKey('q')
        val afterTick = wubiCoord.onCharKey('`') as CoordinatorKeyOutcome.Consumed
        assertEquals(CoordinatorModeBadge.REVERSE_LOOKUP, afterTick.ui.badge)
        assertTrue(afterTick.ui.candidates.any { it.commitText == "烁" && it.codeHint == "oqiy" })

        // Backspace restores `oq` cleanly
        val back = wubiCoord.onBackspace() as CoordinatorKeyOutcome.Consumed
        assertEquals("oq", back.ui.rawCode)
        assertEquals("火", back.ui.candidates.first().commitText)
        wubiCoord.reset()

        // Positional wildcard `o\`iy` -> finds `烁`
        for (c in "o`iy") wubiCoord.onCharKey(c)
        assertEquals("烁", wubiCoord.snapshotUi().candidates.first().commitText)
        wubiCoord.reset()

        // Suffix wildcard `\`an` -> finds 3-code single char `炼` without IndexOutOfBounds
        for (c in "`an") wubiCoord.onCharKey(c)
        assertTrue(wubiCoord.snapshotUi().candidates.any { it.commitText == "炼" && it.codeHint == "oan" })

        // SENTENCE_PINYIN must NEVER enter codetable backtick wildcard even if reverseLookupMap is loaded!
        val pinyinCoord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultSentencePinyin("rime_ice"),
            rimePort = MapRimePort(mapOf("ji" to listOf("机" to ""))),
            directCommandEngine = DirectCommandEngine(reverseLookupMap = wubiRevMap)
        )
        val pinyinTick = pinyinCoord.onCharKey('`')
        assertTrue("SENTENCE_PINYIN must NOT enter codetable backtick wildcard", pinyinTick is CoordinatorKeyOutcome.Commit)
    }

    @Test
    fun `02_schema_importer_auto_generates_single_char_reverse_lookup_for_wubi_without_reverse_dict`() {
        val wubiSchemaYaml = """
            schema:
              schema_id: wubi86
              name: 五笔86
            engine:
              translators:
                - table_translator
            speller:
              alphabet: "abcdefghijklmnopqrstuvwxy"
              max_code_length: 4
            translator:
              dictionary: wubi86
              enable_sentence: false
              enable_user_dict: false
        """.trimIndent()
        val wubiDictYaml = """
            ---
            name: wubi86
            version: "1.0"
            sort: original
            ...
            一	g
            王	gg
            烁	oqi
            烁	oqiy
            炼	oan
            我们	qtr
            工	aaaa
            工	a
        """.trimIndent()

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos, StandardCharsets.UTF_8).use { zos ->
                zos.putNextEntry(ZipEntry("wubi86.schema.yaml"))
                zos.write(wubiSchemaYaml.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("wubi86.dict.yaml"))
                zos.write(wubiDictYaml.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val tmpRoot = Files.createTempDirectory("wubi_auto_rev_").toFile()
        try {
            val importer = SchemaPackageImporter(
                stagingParentDir = File(tmpRoot, "staging"),
                targetSchemasRootDir = File(tmpRoot, "schemas")
            )
            val result = importer.importZip(ByteArrayInputStream(zipBytes))
            assertEquals(SchemaArchetype.FIXED_SHAPECODE, result.profile.archetype)
            assertEquals("wubi86_reverse_auto", result.profile.reverseLookupDict)
            assertNotNull(result.generatedReverseLookupFile)
            assertTrue(result.generatedReverseLookupFile!!.isFile)
            assertEquals(3, result.autoGeneratedReverseLookupCount) // 烁(oqiy), 炼(oan), 工(aaaa); excludes multi-char 我们 & 1-2 code 一/王

            val loadedMap = result.generatedReverseLookupFile!!.bufferedReader(StandardCharsets.UTF_8).useLines { seq ->
                DirectCommandEngine.loadReverseLookupFromDictLines(seq)
            }
            assertEquals(listOf("oqiy"), loadedMap["烁"])
            assertEquals(listOf("oan"), loadedMap["炼"])
            assertEquals(listOf("aaaa"), loadedMap["工"])
            assertFalse("Multi-char phrase must not appear in single-char reverse lookup", loadedMap.containsKey("我们"))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun `03_xiaohe_ob_and_ox_root_lookup_covers_26_keys_and_is_strictly_flypy_only`() {
        assertEquals(26, DirectCommandEngine.XIAOHE_COMPONENT_ROOTS.size)
        assertEquals(26, DirectCommandEngine.XIAOHE_SMALL_CHAR_ROOTS.size)

        var currentSchema = "flypy"
        val engine = DirectCommandEngine(activeSchemaIdProvider = { currentSchema })

        // obc & oxc on flypy
        val obc = engine.evaluate("obc")
        assertEquals(1, obc.size)
        assertTrue(obc[0].displayText.startsWith("[部件 C]"))
        assertTrue(obc[0].commitText.contains("艹"))

        val oxc = engine.evaluate("oxc")
        assertEquals(1, oxc.size)
        assertTrue(oxc[0].displayText.startsWith("[小字 C]"))
        assertTrue(oxc[0].commitText.contains("车"))

        // Every oba..obz and oxa..oxz returns valid candidate on flypy
        for (k in 'a'..'z') {
            assertTrue("ob$k missing", engine.evaluate("ob$k").isNotEmpty())
            assertTrue("ox$k missing", engine.evaluate("ox$k").isNotEmpty())
        }

        // ojc triggers OPEN_QUICK_ADD_WORD on flypy
        val ojc = engine.evaluate("ojc")
        assertEquals(CommitAction.Command(DirectCommandType.OPEN_QUICK_ADD_WORD), ojc.single().action)

        // Strictly disabled on non-flypy schemas
        for (nonFlypy in listOf("wubi86", "rime_ice", "double_pinyin_mspy")) {
            currentSchema = nonFlypy
            assertTrue("$nonFlypy must not fire obc", engine.evaluate("obc").isEmpty())
            assertTrue("$nonFlypy must not fire oxc", engine.evaluate("oxc").isEmpty())
            assertTrue("$nonFlypy must not fire ojc", engine.evaluate("ojc").isEmpty())
        }
    }

    @Test
    fun `04_smart_half_width_punct_after_english_word_handles_allowed_set_vs_chinese_punct_and_resets`() {
        val port = MapRimePort()
        val coord = TypeFreeKeyCoordinator(
            profile = SchemaProfile.defaultSentencePinyin("rime_ice"),
            rimePort = port
        )
        assertTrue(coord.smartAsciiPunctAfterEnglishEnabled)

        // After committing ASCII word (`github`), `. / _ : @` emit half-width ASCII
        val halfWidthCases = listOf('.', '/', '_', ':', '@')
        for (punct in halfWidthCases) {
            coord.recordCommittedPreview("github")
            assertTrue(coord.lastCommitWasAsciiIdentifier)
            val out = coord.onCharKey(punct) as CoordinatorKeyOutcome.Commit
            assertEquals("Expected half-width '$punct' after ASCII word", punct.toString(), (out.action as CommitAction.PlainText).text)
            assertFalse("Slash must NOT enter SlashSnippetMode immediately after ASCII word", coord.isComposing)
            assertFalse(coord.lastCommitWasAsciiIdentifier)
        }

        // `, ? !` MUST remain Chinese full-width punctuation even right after ASCII word!
        val chineseCases = listOf(',' to "，", '?' to "？", '!' to "！")
        for ((punct, expected) in chineseCases) {
            coord.recordCommittedPreview("TypeFree")
            val out = coord.onCharKey(punct) as CoordinatorKeyOutcome.Commit
            assertEquals("Expected Chinese '$expected' for '$punct'", expected, (out.action as CommitAction.PlainText).text)
        }

        // Focus change resets state -> `.` becomes Chinese `。`
        coord.recordCommittedPreview("github")
        coord.onFocusChanged()
        assertFalse(coord.lastCommitWasAsciiIdentifier)
        assertEquals("。", ((coord.onCharKey('.') as CoordinatorKeyOutcome.Commit).action as CommitAction.PlainText).text)

        // Arrow key resets state
        coord.recordCommittedPreview("github")
        coord.onMoveCursor(left = true)
        assertFalse(coord.lastCommitWasAsciiIdentifier)
        assertEquals("。", ((coord.onCharKey('.') as CoordinatorKeyOutcome.Commit).action as CommitAction.PlainText).text)

        // Idle Enter resets state
        coord.recordCommittedPreview("github")
        coord.onEnter()
        assertFalse(coord.lastCommitWasAsciiIdentifier)
        assertEquals("。", ((coord.onCharKey('.') as CoordinatorKeyOutcome.Commit).action as CommitAction.PlainText).text)

        // Idle Backspace resets state
        coord.recordCommittedPreview("github")
        coord.onBackspace()
        assertFalse(coord.lastCommitWasAsciiIdentifier)
        assertEquals("。", ((coord.onCharKey('.') as CoordinatorKeyOutcome.Commit).action as CommitAction.PlainText).text)

        // Chinese word commit clears ASCII identifier state -> `/` enters SlashSnippetMode as usual
        coord.recordCommittedPreview("你好")
        assertFalse(coord.lastCommitWasAsciiIdentifier)
        val slashAfterZh = coord.onCharKey('/')
        assertTrue(slashAfterZh is CoordinatorKeyOutcome.Consumed)
        assertEquals("/", (slashAfterZh as CoordinatorKeyOutcome.Consumed).ui.rawCode)
    }
}
