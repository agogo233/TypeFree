package com.typefree.core.ime

import com.typefree.core.ime.importer.RimeStagingCompiler
import com.typefree.core.ime.importer.SchemaPackageImporter
import com.typefree.core.ime.profile.SchemaArchetype
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.ZipFile

class DictConverterSkillContractTest {

    private fun resolveRepoRoot(): File {
        val candidates = listOf(File(".."), File("."))
        val found = candidates.firstOrNull {
            File(it, "bazaar-sample-repo/DICT_SPEC.md").isFile &&
                File(it, "bazaar-sample-repo/tools/tf_dict.py").isFile
        }
        Assume.assumeNotNull(
            "Skipping bazaar-sample-repo contract check in standalone OSS mirror without bazaar-sample-repo/",
            found
        )
        return found!!
    }

    private fun runPython(vararg args: String): Pair<Int, String> {
        val proc = ProcessBuilder("python3", *args)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
        return proc.waitFor() to output
    }

    @Test
    fun `DICT_SPEC matches TypeFreeTomlParser enums and keys and dual copies stay identical`() {
        val root = resolveRepoRoot()
        val dictSpec = File(root, "bazaar-sample-repo/DICT_SPEC.md").readText(StandardCharsets.UTF_8)

        for (archetype in SchemaArchetype.entries) {
            assertTrue(
                "DICT_SPEC.md must document exact SchemaArchetype.${archetype.name}",
                dictSpec.contains(archetype.name)
            )
        }
        val requiredTomlKeys = listOf(
            "schema_id",
            "display_name",
            "archetype",
            "max_code_length",
            "fifth_key_top_commit",
            "auto_commit_unique_full",
            "reverse_split_enabled"
        )
        for (key in requiredTomlKeys) {
            assertTrue("DICT_SPEC.md must document real TypeFreeTomlParser key `$key`", dictSpec.contains(key))
        }

        val forbiddenStaleTokens = listOf(
            "`PINYIN_SENTENCE`",
            "`PUSH_TOPUP`",
            "`FREE_CODETABLE`",
            "`max_code_len`",
            "`auto_select_unique`"
        )
        for (bad in forbiddenStaleTokens) {
            assertFalse("DICT_SPEC.md must not contain stale/invalid token $bad", dictSpec.contains(bad))
        }

        val bazaarCli = File(root, "bazaar-sample-repo/tools/tf_dict.py").readText(StandardCharsets.UTF_8)
        val kitCli = File(root, "tools/theme-kit/tf_dict.py").readText(StandardCharsets.UTF_8)
        assertEquals("tools/theme-kit/tf_dict.py must stay identical to bazaar-sample-repo/tools/tf_dict.py", bazaarCli, kitCli)

        val bazaarSkill = File(root, "bazaar-sample-repo/skills/typefree-dict-converter/SKILL.md").readText(StandardCharsets.UTF_8)
        val rootSkill = File(root, "skills/typefree-dict-converter/SKILL.md").readText(StandardCharsets.UTF_8)
        assertEquals("skills/typefree-dict-converter/SKILL.md must stay identical to bazaar-sample-repo copy", bazaarSkill, rootSkill)
        assertTrue("SKILL.md must guide typefree.toml verification for Rime schema packs", bazaarSkill.contains("typefree.toml"))
        assertTrue("SKILL.md must mention symbols.yaml compatibility check", bazaarSkill.contains("symbols.yaml"))
    }

    @Test
    fun `tf_dict lint rejects invalid typefree toml keys and archetypes`() {
        val root = resolveRepoRoot()
        val dictCli = File(root, "bazaar-sample-repo/tools/tf_dict.py")
        val tmpDir = Files.createTempDirectory("tf_dict_bad_toml_").toFile()
        try {
            val badToml = File(tmpDir, "typefree.toml")
            badToml.writeText(
                """
                schema_id = "yi"
                archetype = "PUSH_TOPUP"
                max_code_len = 0
                auto_select_unique = false
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )
            val (code, out) = runPython(dictCli.absolutePath, "lint", "--json", badToml.absolutePath)
            assertTrue("tf_dict lint must fail on invalid archetype/keys, output:\n$out", code != 0)
            assertTrue("Expected archetype error in lint output:\n$out", out.contains("PUSH_TOPUP_CODE"))
            assertTrue("Expected max_code_length suggestion in lint output:\n$out", out.contains("max_code_length"))
            assertTrue("Expected auto_commit_unique_full suggestion in lint output:\n$out", out.contains("auto_commit_unique_full"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `tf_dict pack-schema and lint round-trip yi-style topup schema into SchemaPackageImporter`() {
        val root = resolveRepoRoot()
        val dictCli = File(root, "bazaar-sample-repo/tools/tf_dict.py")
        val tmpDir = Files.createTempDirectory("tf_dict_yi_roundtrip_").toFile()
        try {
            val srcDir = File(tmpDir, "rime-yi").apply { mkdirs() }
            File(srcDir, "default.yaml").writeText("schema_list:\n  - schema: yi\n", StandardCharsets.UTF_8)
            File(srcDir, "weasel.yaml").writeText("style:\n  color_scheme: aqua\n", StandardCharsets.UTF_8)
            File(srcDir, "yi.trime.yaml").writeText("name: yi\n", StandardCharsets.UTF_8)
            File(srcDir, "opencc").apply { mkdirs() }.let { opencc ->
                File(opencc, "yi_spelling.json").writeText("{\"name\":\"yi spelling\"}\n", StandardCharsets.UTF_8)
                File(opencc, "yi_spelling.txt").writeText("的\tdk\n", StandardCharsets.UTF_8)
            }
            File(srcDir, "yi.schema.yaml").writeText(
                """
                schema:
                  schema_id: yi
                  name: 逸码
                  version: "1.0"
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

                speller:
                  auto_select: true

                translator:
                  dictionary: yi
                  enable_completion: true

                punctuator:
                  import_preset: symbols
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )
            File(srcDir, "yi.dict.yaml").writeText(
                """
                ---
                name: yi
                version: "1.0.0"
                use_preset_vocabulary: true
                columns:
                  - text
                  - code
                ...
                的	dk
                待	flei
                圣	fleie
                悦	hkouuu
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )
            File(srcDir, "typefree.toml").writeText(
                """
                schema_id = "yi"
                display_name = "逸码"
                archetype = "PUSH_TOPUP_CODE"
                max_code_length = 0
                fifth_key_top_commit = false
                auto_commit_unique_full = false
                reverse_split_enabled = false
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )

            val outZip = File(tmpDir, "yi.zip")
            val (packCode, packOut) = runPython(
                dictCli.absolutePath, "pack-schema", srcDir.absolutePath, "--out", outZip.absolutePath
            )
            assertEquals("tf_dict pack-schema failed:\n$packOut", 0, packCode)
            assertTrue("Packed zip must exist", outZip.isFile)

            ZipFile(outZip).use { zf ->
                val entries = zf.entries().asSequence().map { it.name }.toSet()
                assertFalse("default.yaml must be stripped", "default.yaml" in entries)
                assertFalse("weasel.yaml must be stripped", "weasel.yaml" in entries)
                assertFalse("yi.trime.yaml must be stripped", "yi.trime.yaml" in entries)
                assertTrue("opencc/yi_spelling.json must be preserved", "opencc/yi_spelling.json" in entries)
                assertTrue("typefree.toml must be preserved", "typefree.toml" in entries)

                val packedSchema = zf.getInputStream(zf.getEntry("yi.schema.yaml")).bufferedReader(StandardCharsets.UTF_8).readText()
                assertTrue(
                    "Missing symbols.yaml must cause pack-schema to heal import_preset: symbols -> default:\n$packedSchema",
                    packedSchema.contains("import_preset: default")
                )
                val packedDict = zf.getInputStream(zf.getEntry("yi.dict.yaml")).bufferedReader(StandardCharsets.UTF_8).readText()
                assertTrue(
                    "Missing essay.txt must cause pack-schema to heal use_preset_vocabulary -> false:\n$packedDict",
                    packedDict.contains("use_preset_vocabulary: false")
                )
            }

            val (lintCode, lintOut) = runPython(dictCli.absolutePath, "lint", "--json", outZip.absolutePath)
            assertEquals("tf_dict lint must pass packed yi.zip:\n$lintOut", 0, lintCode)
            assertTrue("lint should warn about missing dependency pinyin_simp:\n$lintOut", lintOut.contains("pinyin_simp"))
            assertTrue("lint should warn about missing dependency sucheng:\n$lintOut", lintOut.contains("sucheng"))

            // End-to-end import into Kotlin SchemaPackageImporter
            val stagingDir = File(tmpDir, "staging").apply { mkdirs() }
            val schemasRoot = File(tmpDir, "schemas").apply { mkdirs() }
            val importer = SchemaPackageImporter(
                stagingParentDir = stagingDir,
                targetSchemasRootDir = schemasRoot,
                stagingCompiler = RimeStagingCompiler { _, _ -> true }
            )
            val result = outZip.inputStream().use { importer.importZip(it) }
            assertEquals("yi", result.schemaId)
            assertEquals("逸码", result.displayName)
            assertEquals(SchemaArchetype.PUSH_TOPUP_CODE, result.profile.archetype)
            assertEquals(0, result.profile.maxCodeLength)
            assertFalse(result.profile.fifthKeyTopCommit)
            assertFalse(result.profile.autoCommitUniqueFull)
            assertFalse(result.profile.reverseSplitEnabled)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `tf_dict lint flags missing symbols yaml as error and warns on over 4-code schema without typefree toml`() {
        val root = resolveRepoRoot()
        val dictCli = File(root, "bazaar-sample-repo/tools/tf_dict.py")
        val tmpDir = Files.createTempDirectory("tf_dict_raw_zip_lint_").toFile()
        try {
            val rawZip = File(tmpDir, "raw_longcode.zip")
            java.util.zip.ZipOutputStream(rawZip.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("longcode.schema.yaml"))
                zos.write(
                    """
                    schema:
                      schema_id: longcode
                      name: 长码方案
                    engine:
                      translators:
                        - table_translator
                    speller:
                      auto_select: true
                    translator:
                      dictionary: longcode
                    punctuator:
                      import_preset: symbols
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("longcode.dict.yaml"))
                zos.write(
                    "---\nname: longcode\nversion: \"1.0\"\n...\n悦\thkouuu\n".toByteArray(StandardCharsets.UTF_8)
                )
                zos.closeEntry()
            }

            val (lintCode, lintOut) = runPython(dictCli.absolutePath, "lint", "--json", rawZip.absolutePath)
            assertTrue("Raw zip with missing symbols.yaml must fail lint:\n$lintOut", lintCode != 0)
            assertTrue("Expected symbols.yaml error in lint output:\n$lintOut", lintOut.contains("symbols.yaml"))
            assertTrue("Expected typefree.toml warning for >4-code/topup schema:\n$lintOut", lintOut.contains("typefree.toml"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
