package com.typefree.core.ime.enhancer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PinyinTypoCorrectionCatalogTest {

    private fun resolveRepoRoot(): File {
        var dir = File(".").canonicalFile
        repeat(6) {
            val isMonorepo = File(dir, "assets/rime/rime_ice.schema.yaml").isFile &&
                File(dir, "core-oss").isDirectory
            val isOssRepo = File(dir, "app/src/main/assets/rime/rime_ice.schema.yaml").isFile &&
                (File(dir, "core").isDirectory || File(dir, "core-oss").isDirectory)
            if (isMonorepo || isOssRepo) {
                return dir
            }
            dir = dir.parentFile ?: return@repeat
        }
        error("Unable to locate repository root from ${File(".").canonicalPath}")
    }

    @Test
    fun `catalog contains exactly 28 unique verified rules matching desktop and android schemas`() {
        assertEquals(16, PinyinTypoCorrectionCatalog.SAFE_EXTRA_RULES.size)
        assertEquals(12, PinyinTypoCorrectionCatalog.CLASSIC_RULES.size)
        assertEquals(28, PinyinTypoCorrectionCatalog.ALL_RULES.size)
        assertEquals(28, PinyinTypoCorrectionCatalog.ALL_RULE_IDS.distinct().size)
        assertEquals(28, PinyinTypoCorrectionCatalog.ALL_ALGEBRA_LINES.size)

        val root = resolveRepoRoot()
        val desktopSchemaFile = File(root, "assets/rime/rime_ice.schema.yaml")
        val androidSchemaFile = File(root, "app/src/main/assets/rime/rime_ice.schema.yaml")
        assertTrue(
            "Expected desktop or android rime_ice.schema.yaml under ${root.path}",
            desktopSchemaFile.isFile || androidSchemaFile.isFile
        )
        val desktopSchema = if (desktopSchemaFile.isFile) desktopSchemaFile.readText() else null
        val androidSchema = if (androidSchemaFile.isFile) androidSchemaFile.readText() else null
        for (rule in PinyinTypoCorrectionCatalog.ALL_RULES) {
            if (desktopSchema != null) {
                assertTrue(
                    "Desktop rime_ice.schema.yaml missing rule ${rule.id}: ${rule.rimeAlgebraLine}",
                    desktopSchema.contains(rule.rimeAlgebraLine)
                )
            }
            if (androidSchema != null) {
                assertTrue(
                    "Android rime_ice.schema.yaml missing rule ${rule.id}: ${rule.rimeAlgebraLine}",
                    androidSchema.contains(rule.rimeAlgebraLine)
                )
            }
        }
    }

    @Test
    fun `applyToFullPinyinBaseAlgebra supports master off, selective disable, and legacy 12-rule upgrade`() {
        val basePrefix = listOf(
            "erase/^hm$/",
            "erase/^m$/",
            "abbrev/^([a-z]).+$/$1/",
            "derive/^([nl])ve$/$1ue/",
            "derive/^([jqxy])u/$1v/",
            "derive/^([nl])ue$/$1ve/",
            "derive/^([jqxy])v/$1u/"
        )
        val modern28Base = basePrefix + PinyinTypoCorrectionCatalog.ALL_RULES.map { it.rimeAlgebraLine }
        val legacy12Base = basePrefix + PinyinTypoCorrectionCatalog.CLASSIC_ALGEBRA_LINES

        // 1. All 28 enabled on modern schema -> no override needed
        assertFalse(
            PinyinTypoCorrectionCatalog.needsFullPinyinAlgebraOverride(modern28Base, enabled = true)
        )

        // 2. All 28 enabled on legacy 12-rule schema -> auto-injects 16 safe extra fuzz rules
        assertTrue(
            PinyinTypoCorrectionCatalog.needsFullPinyinAlgebraOverride(legacy12Base, enabled = true)
        )
        val upgraded = PinyinTypoCorrectionCatalog.applyToFullPinyinBaseAlgebra(legacy12Base, enabled = true)
        assertEquals(modern28Base, upgraded)

        // 3. Master OFF -> strips all 28 rules, keeps erase/abbrev/v<->u
        assertTrue(
            PinyinTypoCorrectionCatalog.needsFullPinyinAlgebraOverride(modern28Base, enabled = false)
        )
        val stripped = PinyinTypoCorrectionCatalog.applyToFullPinyinBaseAlgebra(modern28Base, enabled = false)
        assertEquals(basePrefix, stripped)

        // 4. Selective disable removes only specified rules
        val disabled = listOf("ng_gn", "ui_iu", "zh_hz")
        assertTrue(
            PinyinTypoCorrectionCatalog.needsFullPinyinAlgebraOverride(modern28Base, enabled = true, disabledIds = disabled)
        )
        val selective = PinyinTypoCorrectionCatalog.applyToFullPinyinBaseAlgebra(
            modern28Base,
            enabled = true,
            disabledIds = disabled
        )
        assertEquals(modern28Base.size - 3, selective.size)
        assertFalse(selective.contains("fuzz/([aeiou])ng$/$1gn/"))
        assertFalse(selective.contains("fuzz/^([tgkhzcsr]|[zcs]h)ui$/$1iu/"))
        assertFalse(selective.contains("derive/([zcs])h(a|e|i|u|ai|ei|an|en|ou|uo|ua|un|ui|uan|uai|uang|ang|eng|ong)$/h$1$2/"))
        assertTrue(selective.contains("fuzz/([aeiou])ng$/$1mg/"))
        assertTrue(selective.contains("derive/^([jqxy])v/$1u/"))
    }

    @Test
    fun `persisted state conversion round-trips cleanly and mirrors macOS and Windows UI catalogs`() {
        val (enAll, disAll) = PinyinTypoCorrectionCatalog.toPersistedStateFromEnabledIds(PinyinTypoCorrectionCatalog.ALL_RULE_IDS)
        assertTrue(enAll)
        assertTrue(disAll.isEmpty())

        val (enNone, disNone) = PinyinTypoCorrectionCatalog.toPersistedStateFromEnabledIds(emptyList())
        assertFalse(enNone)
        assertTrue(disNone.isEmpty())
        assertTrue(PinyinTypoCorrectionCatalog.resolveEnabledIds(enNone, disNone).isEmpty())

        val subset = PinyinTypoCorrectionCatalog.ALL_RULE_IDS.filterNot { it in setOf("ng_gn", "iao_aio") }
        val (enSub, disSub) = PinyinTypoCorrectionCatalog.toPersistedStateFromEnabledIds(subset)
        assertTrue(enSub)
        assertEquals(listOf("ng_gn", "iao_aio"), disSub)
        assertEquals(subset, PinyinTypoCorrectionCatalog.resolveEnabledIds(enSub, disSub))

        val root = resolveRepoRoot()
        val macUiFile = File(root, "macos/companion-swiftui/Sources/KeyboardTabView.swift")
        val winUiFile = File(root, "windows/TypeFree.Windows.App/Views/Settings/KeyboardTabView.xaml.cs")
        if (macUiFile.isFile) {
            val macSrc = macUiFile.readText()
            for (id in PinyinTypoCorrectionCatalog.ALL_RULE_IDS) {
                assertTrue("macOS KeyboardTabView.swift missing typo rule id '$id'", macSrc.contains("id: \"$id\""))
            }
        }
        if (winUiFile.isFile) {
            val winSrc = winUiFile.readText()
            for (id in PinyinTypoCorrectionCatalog.ALL_RULE_IDS) {
                assertTrue("Windows KeyboardTabView.xaml.cs missing typo rule id '$id'", winSrc.contains("(\"$id\","))
            }
        }
    }
}
