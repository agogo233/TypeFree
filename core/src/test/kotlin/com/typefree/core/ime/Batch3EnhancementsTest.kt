package com.typefree.core.ime

import com.typefree.core.ime.enhancer.CjkLatinSpacer
import com.typefree.core.ime.enhancer.SymbolPickerCatalog
import com.typefree.core.ime.enhancer.XiaoheAuxCodeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class Batch3EnhancementsTest {

    private fun resolveAssetsRimeDirOrNull(): File? {
        val candidates = listOf(
            File("assets/rime"),
            File("../assets/rime"),
            File("../../assets/rime")
        )
        return candidates.firstOrNull { it.isDirectory }
    }

    @Test
    fun `CjkLatinSpacer inserts space at CJK-Latin boundaries while preserving URLs and punctuation`() {
        assertEquals(" TypeFree", CjkLatinSpacer.applyAutoSpacing('用', "TypeFree"))
        assertEquals(" 键盘", CjkLatinSpacer.applyAutoSpacing('e', "键盘"))
        assertEquals("使用 TypeFree 测试 123 个词", CjkLatinSpacer.applyAutoSpacing(null, "使用TypeFree测试123个词"))
        // Punctuation boundary must NOT receive an extra space
        assertEquals("TypeFree", CjkLatinSpacer.applyAutoSpacing('（', "TypeFree"))
        assertEquals("你好", CjkLatinSpacer.applyAutoSpacing(' ', "你好"))
        // URLs & emails stay untouched
        assertEquals("https://github.com/测试", CjkLatinSpacer.applyAutoSpacing('见', "https://github.com/测试"))
        assertEquals("dev@typefree.app", CjkLatinSpacer.applyAutoSpacing('发', "dev@typefree.app"))
    }

    @Test
    fun `XiaoheAuxCodeFilter loads real flypydz dict and filters single chars and phrases accurately`() {
        val rimeDir = resolveAssetsRimeDirOrNull()
        val flypyFile = rimeDir?.let { File(it, "flypydz.dict.yaml") }?.takeIf { it.isFile }
        val radicalFile = rimeDir?.let { File(it, "radical_pinyin.dict.yaml") }?.takeIf { it.isFile }

        val tempDir = if (flypyFile == null || radicalFile == null) {
            Files.createTempDirectory("tf_batch3_aux_").toFile()
        } else {
            null
        }
        try {
            val effectiveFlypyFile = flypyFile ?: File(tempDir!!, "sample_dz.dict.yaml").apply {
                writeText(
                    """
                    ---
                    name: sample_dz
                    version: "1.0"
                    ...
                    好	hknz
                    你	nirx
                    号	hkko
                    耗	hklm
                    豪	hkgs
                    """.trimIndent(),
                    StandardCharsets.UTF_8
                )
            }
            val filter = XiaoheAuxCodeFilter.loadFromFlypyDictFile(effectiveFlypyFile)
            if (flypyFile != null) {
                assertTrue("Expected > 4000 chars loaded from flypydz.dict.yaml, got ${filter.charCount}", filter.charCount > 4000)
            } else {
                assertEquals(5, filter.charCount)
            }

            // Check deterministic single-char shape lookup
            val sampleChar = "好"
            val shapes = filter.shapeCodesForChar(sampleChar)
            assertTrue("Expected shape codes for '$sampleChar'", shapes.isNotEmpty())
            val firstShape = shapes.first()
            assertTrue(filter.matches(sampleChar, firstShape.substring(0, 1)))
            assertTrue(filter.matches(sampleChar, firstShape))

            val filtered = filter.filterCandidates(listOf("号", "好", "耗", "豪"), firstShape) { it }
            assertTrue("Expected '$sampleChar' in filtered list for shape '$firstShape'", sampleChar in filtered)

            // Multi-char phrase filtering via first char's 1st shape + last char's 1st shape
            val niShapes = filter.shapeCodesForChar("你")
            assertTrue(niShapes.isNotEmpty())
            val phraseAux = "${niShapes.first()[0]}${firstShape[0]}"
            assertTrue(filter.matches("你好", phraseAux))

            // Open-source radical_pinyin fallback verification
            val effectiveRadicalFile = radicalFile ?: File(tempDir!!, "radical_pinyin.dict.yaml").apply {
                writeText(
                    """
                    ---
                    name: radical_pinyin
                    version: "1.0"
                    ...
                    好	nv'zi
                    时	ri'cun
                    """.trimIndent(),
                    StandardCharsets.UTF_8
                )
            }
            val radicalFilter = XiaoheAuxCodeFilter.loadFromRadicalPinyinFile(effectiveRadicalFile)
            if (radicalFile != null) {
                assertTrue("Expected > 5000 chars loaded from radical_pinyin.dict.yaml, got ${radicalFilter.charCount}", radicalFilter.charCount > 5000)
            } else {
                assertEquals(2, radicalFilter.charCount)
            }
            assertTrue("Expected '好' (nv'zi) to match 'nz'", radicalFilter.matches("好", "nz"))
            assertTrue("Expected '时' (ri'cun) to match 'rc'", radicalFilter.matches("时", "rc"))
        } finally {
            tempDir?.deleteRecursively()
        }
    }

    @Test
    fun `SymbolPickerCatalog loads bundled opencc emoji and symbols_v with multi-category search`() {
        val rimeDir = resolveAssetsRimeDirOrNull()
        val hasFullBundled = rimeDir != null && File(rimeDir, "opencc/emoji.txt").isFile
        val tempDir = if (!hasFullBundled) {
            Files.createTempDirectory("tf_batch3_sym_").toFile().apply {
                File(this, "opencc").mkdirs()
                File(this, "opencc/emoji.txt").writeText("开心\t😀 😄\n", StandardCharsets.UTF_8)
                File(this, "symbols_v.yaml").writeText(
                    """
                    punctuator:
                      symbols:
                        '/jt': ['→', '←']
                        '/sx': ['√', '∑']
                        '/ywz': ['(╯°□°)╯︵ ┻━┻']
                    """.trimIndent(),
                    StandardCharsets.UTF_8
                )
            }
        } else {
            null
        }
        try {
            val catalog = SymbolPickerCatalog(sharedDir = if (hasFullBundled) rimeDir else tempDir)
            if (hasFullBundled) {
                assertTrue("Expected rich catalog (> 500 items), got ${catalog.totalCount}", catalog.totalCount > 500)
            } else {
                assertTrue("Expected non-empty catalog from fixture", catalog.totalCount > 0)
            }

            val emojiHits = catalog.search(SymbolPickerCatalog.CATEGORY_EMOJI, "开心")
            assertTrue("Expected smiling emoji for '开心'", emojiHits.any { it.glyph == "😀" || it.glyph == "😄" })

            val kaomojiHits = catalog.search(SymbolPickerCatalog.CATEGORY_KAOMOJI, "掀桌")
            assertTrue("Expected tableflip kaomoji", kaomojiHits.any { it.glyph.contains("┻━┻") })

            val symbolHits = catalog.search(SymbolPickerCatalog.CATEGORY_SYMBOLS, "箭头")
            assertTrue("Expected arrow symbols", symbolHits.any { it.glyph == "→" })

            val mathHits = catalog.search(SymbolPickerCatalog.CATEGORY_MATH, "根号")
            assertTrue("Expected sqrt symbol", mathHits.any { it.glyph == "√" })

            val recents = catalog.search(SymbolPickerCatalog.CATEGORY_RECENT, "", recentGlyphs = listOf("🚀", "✓"))
            assertEquals(listOf("🚀", "✓"), recents.map { it.glyph })
            assertFalse(catalog.search(SymbolPickerCatalog.CATEGORY_ALL, "nonexistent_xyz_999").any())
        } finally {
            tempDir?.deleteRecursively()
        }
    }
}
