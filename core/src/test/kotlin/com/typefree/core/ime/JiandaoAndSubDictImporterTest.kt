package com.typefree.core.ime

import com.typefree.core.ime.importer.CustomUserPhraseFileEditor
import com.typefree.core.ime.importer.ImportMode
import com.typefree.core.ime.importer.SchemaPackageImporter
import com.typefree.core.ime.importer.SubDictToggleManager
import com.typefree.core.ime.profile.SchemaArchetype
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

class JiandaoAndSubDictImporterTest {

    private fun resolvePresetFile(fileName: String): File {
        val candidates = listOf(
            File("assets/preset_schemas/$fileName"),
            File("../assets/preset_schemas/$fileName"),
            File("app/src/main/assets/preset_schemas/$fileName"),
            File("../app/src/main/assets/preset_schemas/$fileName")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing preset schema zip: $fileName (searched ${candidates.map { it.absolutePath }})")
    }

    @Test
    fun `importing xkjd6 keeps rime lua scripts and lua hooks while stripping desktop configs`() {
        val xkjd6Schema = """
            schema:
              schema_id: xkjd6
              name: 星空键道6
            engine:
              processors:
                - ascii_composer
                - lua_processor@topup_processor
                - speller
              segmentors:
                - lua_segmentor@custom_seg
                - abc_segmentor
              translators:
                - table_translator
                - lua_translator@number_translator
              filters:
                - uniquifier
                - lua_filter@keytao_filter
            speller:
              alphabet: "abcdefghijklmnopqrstuvwxyz"
            translator:
              dictionary: xkjd6
              enable_sentence: false
              enable_user_dict: false
            topup:
              topup_with: "aeiovu"
              min_length: 4
              max_length: 6
        """.trimIndent()

        val xkjd6Dict = """
            ---
            name: xkjd6
            version: "6.0"
            sort: by_weight
            use_preset_vocabulary: false
            ...
            是	e	10
            星	xgoi	10
            星空	xgoiky	10
        """.trimIndent()

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos, StandardCharsets.UTF_8).use { zos ->
                fun put(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(StandardCharsets.UTF_8))
                    zos.closeEntry()
                }
                put("rime/xkjd6.schema.yaml", xkjd6Schema)
                put("rime/xkjd6.dict.yaml", xkjd6Dict)
                put("rime/rime.lua", "topup_processor = require(\"topup_processor\")\n")
                put("rime/lua/topup_processor.lua", "return { init = function() end, func = function() return 2 end }\n")
                put("rime/squirrel.yaml", "style: {}\n")
                put("rime/weasel.custom.yaml", "patch: {}\n")
                put("rime/xkjd6.trime.yaml", "name: xkjd6\n")
            }
            baos.toByteArray()
        }

        val tempRoot = Files.createTempDirectory("test_xkjd6_").toFile()
        try {
            val importer = SchemaPackageImporter(
                stagingParentDir = File(tempRoot, "staging"),
                targetSchemasRootDir = File(tempRoot, "schemas")
            )
            val result = importer.importZip(ByteArrayInputStream(zipBytes))

            assertEquals("xkjd6", result.schemaId)
            assertEquals(ImportMode.PLAIN_DICT_COMPILE, result.importMode)
            assertEquals(SchemaArchetype.PUSH_TOPUP_CODE, result.profile.archetype)
            assertFalse(result.profile.reverseSplitEnabled)
            assertFalse(result.profile.fifthKeyTopCommit)
            assertTrue(result.profile.lockNaturalOrder)
            assertTrue(result.sanitizedLuaTranslators.isEmpty())

            assertTrue(File(result.installedDir, "rime.lua").isFile)
            assertTrue(File(result.installedDir, "lua/topup_processor.lua").isFile)
            assertFalse(File(result.installedDir, "squirrel.yaml").exists())
            assertFalse(File(result.installedDir, "weasel.custom.yaml").exists())
            assertFalse(File(result.installedDir, "xkjd6.trime.yaml").exists())
            assertTrue("squirrel.yaml" in result.strippedDesktopFiles)
            assertTrue("weasel.custom.yaml" in result.strippedDesktopFiles)
            assertTrue("xkjd6.trime.yaml" in result.strippedDesktopFiles)
            assertFalse("rime.lua" in result.strippedDesktopFiles)

            val installedSchema = File(result.installedDir, "xkjd6.schema.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(installedSchema.contains("- lua_processor@topup_processor"))
            assertTrue(installedSchema.contains("- lua_segmentor@custom_seg"))
            assertTrue(installedSchema.contains("- lua_translator@number_translator"))
            assertTrue(installedSchema.contains("- lua_filter@keytao_filter"))
            assertFalse(installedSchema.contains("[TypeFree DirectCommand]"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `bundled preset zips xkjd6_preset and wubi86_preset import cleanly with valid metadata`() {
        val xkjd6Zip = resolvePresetFile("xkjd6_preset.zip")
        val wubi86Zip = resolvePresetFile("wubi86_preset.zip")
        assertTrue(
            "Combined preset zips must stay compact (< 4 MB)",
            xkjd6Zip.length() + wubi86Zip.length() < 4L * 1024L * 1024L
        )

        val tempRoot = Files.createTempDirectory("test_presets_").toFile()
        try {
            val importer = SchemaPackageImporter(
                stagingParentDir = File(tempRoot, "staging"),
                targetSchemasRootDir = File(tempRoot, "schemas")
            )

            val xkjdResult = xkjd6Zip.inputStream().use { importer.importZip(it) }
            assertEquals("xkjd6", xkjdResult.schemaId)
            assertEquals(SchemaArchetype.PUSH_TOPUP_CODE, xkjdResult.profile.archetype)
            assertTrue(File(xkjdResult.installedDir, "rime.lua").isFile)
            assertTrue(File(xkjdResult.installedDir, "lua/topup_processor.lua").isFile)
            assertTrue(File(xkjdResult.installedDir, "LICENSE").isFile)
            val xkjdSchemaText = File(xkjdResult.installedDir, "xkjd6.schema.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(xkjdSchemaText.contains("- lua_processor@topup_processor"))
            val xkjdDictText = File(xkjdResult.installedDir, "xkjd6.dict.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(xkjdDictText.contains("name: xkjd6"))
            assertTrue(xkjdDictText.contains("use_preset_vocabulary: false"))

            val wubiResult = wubi86Zip.inputStream().use { importer.importZip(it) }
            assertEquals("wubi86", wubiResult.schemaId)
            assertEquals(SchemaArchetype.FIXED_SHAPECODE, wubiResult.profile.archetype)
            assertEquals(4, wubiResult.profile.maxCodeLength)
            assertTrue(wubiResult.profile.fifthKeyTopCommit)
            assertFalse(wubiResult.profile.reverseSplitEnabled)
            val wubiDictText = File(wubiResult.installedDir, "wubi86.dict.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(wubiDictText.contains("五\tgg"))
            assertTrue(wubiDictText.contains("王\tgggg"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `importing flypy still strips rime lua and comments out lua hooks`() {
        val flypySchema = """
            schema:
              schema_id: flypy
              name: 小鹤音形
            engine:
              processors:
                - ascii_composer
                - lua_processor@legacy_proc
                - speller
              translators:
                - lua_translator@date_translator
                - table_translator
              filters:
                - lua_filter@legacy_filter
            speller:
              alphabet: "abcdefghijklmnopqrstuvwxyz;'"
              max_code_length: 4
            translator:
              dictionary: flypy
              enable_sentence: false
              enable_user_dict: false
        """.trimIndent()

        val flypyDict = buildString {
            appendLine("---")
            appendLine("name: flypy")
            appendLine("...")
            appendLine("啊\ta")
            for (c1 in 'a'..'j') {
                for (c2 in 'a'..'z') {
                    appendLine("词$c1$c2\t$c1$c2")
                }
            }
        }

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos, StandardCharsets.UTF_8).use { zos ->
                fun put(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(StandardCharsets.UTF_8))
                    zos.closeEntry()
                }
                put("flypy.schema.yaml", flypySchema)
                put("flypy.dict.yaml", flypyDict)
                put("rime.lua", "-- legacy xiaohe rime.lua\n")
            }
            baos.toByteArray()
        }

        val tempRoot = Files.createTempDirectory("test_flypy_strip_").toFile()
        try {
            val importer = SchemaPackageImporter(
                stagingParentDir = File(tempRoot, "staging"),
                targetSchemasRootDir = File(tempRoot, "schemas")
            )
            val result = importer.importZip(ByteArrayInputStream(zipBytes))
            assertEquals(SchemaArchetype.FIXED_YINXING, result.profile.archetype)
            assertFalse(File(result.installedDir, "rime.lua").exists())
            assertTrue("rime.lua" in result.strippedDesktopFiles)
            assertEquals(3, result.sanitizedLuaTranslators.size)

            val installedSchema = File(result.installedDir, "flypy.schema.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(installedSchema.contains("# [TypeFree DirectCommand] - lua_processor@legacy_proc"))
            assertTrue(installedSchema.contains("# [TypeFree DirectCommand] - lua_translator@date_translator"))
            assertTrue(installedSchema.contains("# [TypeFree DirectCommand] - lua_filter@legacy_filter"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `SubDictToggleManager imports tsv and dict yaml, toggles state, and builds reverse lookup`() {
        val tempDir = Files.createTempDirectory("test_subdict_ext_").toFile()
        try {
            File(tempDir, "flypy_full.dict.yaml").writeText("---\nname: flypy_full\n...\n王\twhua\n", StandardCharsets.UTF_8)
            val reloaded = mutableListOf<String>()
            val tempUserDir = Files.createTempDirectory("test_subdict_user_").toFile()
            val mgr = SubDictToggleManager(tempDir, tempUserDir) { reloaded.add(it) }

            val initial = mgr.listAvailableSubDicts("flypy")
            assertEquals(1, initial.size)
            assertEquals("flypy_full", initial[0].name)
            assertTrue(initial[0].isBuiltIn)
            assertTrue(initial[0].enabled)

            // 1) Import code\tword TSV with unsafe path chars
            val tsvContent = """
                # medical lexicon
                yxqx	心肌梗死
                nzzf	脑卒中
            """.trimIndent()
            val medDesc = mgr.importExtDict(
                sourceFileName = "../../medical terms!.tsv",
                contentStream = ByteArrayInputStream(tsvContent.toByteArray(StandardCharsets.UTF_8)),
                schemaId = "flypy"
            )
            assertEquals("ext/medical_terms", medDesc.name)
            assertEquals("ext/medical_terms.dict.yaml", medDesc.relativePath)
            assertTrue(medDesc.enabled)
            assertFalse(medDesc.isBuiltIn)

            val medText = File(tempDir, "ext/medical_terms.dict.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(medText.contains("name: ext/medical_terms"))
            assertTrue(medText.contains("心肌梗死\tyxqx"))
            assertTrue(medText.contains("脑卒中\tnzzf"))

            // 2) Import word\tcode .dict.yaml and normalize name header
            val yamlDict = """
                ---
                name: old_legal_name
                version: "1.0"
                ...
                民法典	mfdn
                行政诉讼	xzss	100
            """.trimIndent()
            val legalDesc = mgr.importExtDict(
                sourceFileName = "legal.dict.yaml",
                contentStream = ByteArrayInputStream(yamlDict.toByteArray(StandardCharsets.UTF_8)),
                schemaId = "flypy"
            )
            assertEquals("ext/legal", legalDesc.name)
            val legalText = File(tempDir, "ext/legal.dict.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(legalText.contains("name: ext/legal"))
            assertFalse(legalText.contains("old_legal_name"))

            // Both enabled in reverse lookup
            val lookup1 = mgr.loadEnabledExtReverseLookup("flypy")
            assertEquals(listOf("yxqx"), lookup1["心肌梗死"])
            assertEquals(listOf("mfdn"), lookup1["民法典"])

            // Disable ext/medical_terms and verify persistence + reverse lookup filtering
            mgr.setSubDictEnabled("flypy", "ext/medical_terms", false)
            assertTrue(reloaded.isNotEmpty())

            val mgrReloaded = SubDictToggleManager(tempDir)
            val listed = mgrReloaded.listAvailableSubDicts("flypy")
            val medReloaded = listed.firstOrNull { it.name == "ext/medical_terms" }
            val legalReloaded = listed.firstOrNull { it.name == "ext/legal" }
            assertNotNull(medReloaded)
            assertNotNull(legalReloaded)
            assertFalse(medReloaded!!.enabled)
            assertTrue(legalReloaded!!.enabled)

            val lookup2 = mgrReloaded.loadEnabledExtReverseLookup("flypy")
            assertFalse("心肌梗死" in lookup2)
            assertEquals(listOf("mfdn"), lookup2["民法典"])

            // Verify Rime native stabledb .txt + userDir .custom.yaml sync + ok* zero-initial support + legacy patch upgrade
            val okDictYaml = """
                ---
                name: ext/ai_terms
                version: "1.0"
                ...
                思维链	swlm
                提示词	tuci
                奥特曼	oktm
            """.trimIndent()
            mgr.importExtDict(
                sourceFileName = "ai_terms.dict.yaml",
                contentStream = ByteArrayInputStream(okDictYaml.toByteArray(StandardCharsets.UTF_8)),
                schemaId = "flypy"
            )
            val sharedStableTxt = File(tempDir, "ext/ai_terms.txt").readText(StandardCharsets.UTF_8)
            val userStableTxt = File(tempUserDir, "ext/ai_terms.txt").readText(StandardCharsets.UTF_8)
            assertTrue(sharedStableTxt.contains("#@/db_type\tstabledb"))
            assertTrue(sharedStableTxt.contains("思维链\tswlm"))
            assertEquals(sharedStableTxt, userStableTxt)

            val userCustomYaml = File(tempUserDir, "flypy.custom.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(userCustomYaml.contains("\"ext_dict_1/dictionary\": \"\""))
            assertTrue(userCustomYaml.contains("\"ext_dict_1/user_dict\": ext/ai_terms"))
            assertTrue(userCustomYaml.contains("\"ext_dict_1/db_class\": stabledb"))

            val codeToWords = mgr.loadEnabledExtCodeToWords("flypy")
            assertEquals(listOf("思维链"), codeToWords["swlm"])
            assertEquals(listOf("提示词"), codeToWords["tuci"])
            assertEquals(listOf("奥特曼"), codeToWords["oktm"])

            // Simulate legacy v4.0.1 patch on disk without .txt and verify self-healing upgrade
            File(tempDir, "ext/ai_terms.txt").delete()
            File(tempUserDir, "ext/ai_terms.txt").delete()
            File(tempDir, "flypy.custom.yaml").writeText(
                """
                patch:
                  "engine/translators/+":
                    - table_translator@ext_dict_0
                  "ext_dict_0/dictionary": ext/ai_terms
                  "ext_dict_0/enable_user_dict": false
                """.trimIndent(),
                StandardCharsets.UTF_8
            )
            val upgradeMgr = SubDictToggleManager(tempDir, tempUserDir)
            upgradeMgr.syncPreparedFilesForSchema("flypy")
            val upgradedYaml = File(tempUserDir, "flypy.custom.yaml").readText(StandardCharsets.UTF_8)
            assertTrue(upgradedYaml.contains("\"ext_dict_0/user_dict\": ext/ai_terms"))
            assertTrue(File(tempDir, "ext/ai_terms.txt").isFile)
            assertTrue(File(tempUserDir, "ext/ai_terms.txt").isFile)
            tempUserDir.deleteRecursively()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `CustomUserPhraseFileEditor lists, adds, deduplicates, validates, and removes phrases preserving headers`() {
        val tempDir = Files.createTempDirectory("test_user_phrase_").toFile()
        try {
            val topFile = File(tempDir, "xkjd6_top.txt")
            topFile.writeText(
                """
                # Rime table
                # coding: utf-8
                #@/db_name	xkjd6_top
                #@/db_type	stabledb
                # custom comment header
                置顶词	zdc
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )

            val editor = CustomUserPhraseFileEditor(tempDir, "xkjd6")
            val initialTop = editor.listPhrases(isTopPinned = true)
            assertEquals(1, initialTop.size)
            assertEquals(CustomUserPhraseFileEditor.UserPhraseEntry("置顶词", "zdc", true), initialTop[0])
            assertTrue(editor.listPhrases(isTopPinned = false).isEmpty())

            // Add + deduplicate
            editor.addPhrase("测试词", "cuc", isTopPinned = true)
            editor.addPhrase("测试词", "cuc", isTopPinned = true)
            assertEquals(2, editor.listPhrases(isTopPinned = true).size)

            editor.addPhrase("自造词", "zzc", isTopPinned = false)
            assertEquals(1, editor.listPhrases(isTopPinned = false).size)
            assertTrue(File(tempDir, "xkjd6_user.txt").isFile)

            // Reject blank / invalid control chars
            var rejectedBlank = false
            try {
                editor.addPhrase("  ", "abc", isTopPinned = false)
            } catch (_: IllegalArgumentException) {
                rejectedBlank = true
            }
            assertTrue(rejectedBlank)

            var rejectedTab = false
            try {
                editor.addPhrase("bad\tword", "abc", isTopPinned = false)
            } catch (_: IllegalArgumentException) {
                rejectedTab = true
            }
            assertTrue(rejectedTab)

            var rejectedNewline = false
            try {
                editor.addPhrase("good", "a\nb", isTopPinned = false)
            } catch (_: IllegalArgumentException) {
                rejectedNewline = true
            }
            assertTrue(rejectedNewline)

            // Remove & verify header preservation
            assertTrue(editor.removePhrase("置顶词", "zdc", isTopPinned = true))
            assertFalse(editor.removePhrase("不存在", "none", isTopPinned = true))
            val remaining = editor.listPhrases(isTopPinned = true)
            assertEquals(1, remaining.size)
            assertEquals("测试词", remaining[0].word)

            val topContent = topFile.readText(StandardCharsets.UTF_8)
            assertTrue(topContent.contains("# custom comment header"))
            assertTrue(topContent.contains("#@/db_name\txkjd6_top"))
            assertFalse(topContent.contains("置顶词\tzdc"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `SubDictToggleManager normalizes Pinyin word-only txt, concatenated pinyin, and Xiaohe sample yaml`() {
        val plainTxt = """
            # 纯词表与混合格式
            思维链
            大语言模型	200
            提示词 tishici 80
            西安	xi'an	100
        """.trimIndent()
        val (stem, normalizedTxt) = SubDictToggleManager.normalizeDictOrTsvToRimeYaml(
            sourceFileName = "ai_terms.txt",
            contentStream = ByteArrayInputStream(plainTxt.toByteArray(StandardCharsets.UTF_8)),
            targetDictNamePrefix = "cn_dicts/user_"
        )
        assertEquals("ai_terms", stem)
        assertTrue(normalizedTxt.contains("name: cn_dicts/user_ai_terms"))
        assertTrue(normalizedTxt.contains("思维链\n"))
        assertTrue(normalizedTxt.contains("大语言模型\t\t200"))
        assertTrue(normalizedTxt.contains("提示词\tti shi ci\t80"))
        assertTrue(normalizedTxt.contains("西安\txi an\t100"))

        val xiaoheStyleYaml = """
            ---
            name: xiaohe_sample
            version: "1.0"
            ...
            思维链	si wei lian	100
            智能体	vntt	90
        """.trimIndent()
        val (_, normalizedYaml) = SubDictToggleManager.normalizeDictOrTsvToRimeYaml(
            sourceFileName = "xiaohe_sample.dict.yaml",
            contentStream = ByteArrayInputStream(xiaoheStyleYaml.toByteArray(StandardCharsets.UTF_8)),
            targetDictNamePrefix = "cn_dicts/user_"
        )
        assertTrue(normalizedYaml.contains("name: cn_dicts/user_xiaohe_sample"))
        assertTrue(normalizedYaml.contains("思维链\tsi wei lian\t100"))
        // Non-pinyin 4-letter Flypy code `vntt` on a pure CJK phrase falls back to auto-encode (`智能体\t\t90`)
        assertTrue(normalizedYaml.contains("智能体\t\t90"))
    }

    @Test
    fun `SubDictToggleManager previews and removes ext sub-dictionaries cleanly`() {
        val tempDir = Files.createTempDirectory("test_subdict_preview_").toFile()
        val tempUserDir = Files.createTempDirectory("test_subdict_preview_user_").toFile()
        try {
            val mgr = SubDictToggleManager(tempDir, tempUserDir)
            val extContent = """
                ---
                name: xiaohe_ext_test
                version: "1.0"
                ...
                思维链	swlm	100
                提示词	tuci	100
                奥特曼	oktm
            """.trimIndent()
            val desc = mgr.importExtDict(
                sourceFileName = "xiaohe_ext_test.dict.yaml",
                contentStream = ByteArrayInputStream(extContent.toByteArray(StandardCharsets.UTF_8)),
                schemaId = "flypy"
            )
            assertEquals(3, desc.entryCount)

            val allPage = mgr.previewSubDict("ext/xiaohe_ext_test")
            assertEquals(3, allPage.totalCount)
            assertEquals(3, allPage.matchedCount)
            assertEquals("思维链", allPage.entries[0].word)
            assertEquals("swlm", allPage.entries[0].code)
            assertEquals("100", allPage.entries[0].weight)

            val filtered = mgr.previewSubDict("ext/xiaohe_ext_test", query = "tuci")
            assertEquals(3, filtered.totalCount)
            assertEquals(1, filtered.matchedCount)
            assertEquals("提示词", filtered.entries.single().word)

            assertTrue(mgr.removeExtDict("flypy", "ext/xiaohe_ext_test"))
            assertFalse(File(tempDir, "ext/xiaohe_ext_test.dict.yaml").exists())
            assertFalse(File(tempDir, "ext/xiaohe_ext_test.txt").exists())
            assertFalse(File(tempUserDir, "ext/xiaohe_ext_test.txt").exists())
            assertTrue(mgr.listAvailableSubDicts("flypy").none { it.name == "ext/xiaohe_ext_test" })
        } finally {
            tempDir.deleteRecursively()
            tempUserDir.deleteRecursively()
        }
    }
}
