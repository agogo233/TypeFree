package com.typefree.ime.ui.search

import com.typefree.ime.data.AppSettings
import com.typefree.ime.data.HapticPreset
import com.typefree.ime.data.InputScheme
import com.typefree.ime.i18n.AppLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsSearchCatalogTest {

    @Test
    fun `catalog has unique anchors and ids within target size and complete trilingual copy`() {
        val entries = SettingsSearchCatalog.entries
        assertTrue(
            "Expected 50..65 curated entries, got ${entries.size}",
            entries.size in 50..65
        )

        val uniqueIds = entries.map { it.id }.toSet()
        assertEquals("Duplicate entry IDs found", entries.size, uniqueIds.size)

        val uniqueAnchors = entries.map { it.target.anchorId }.toSet()
        assertEquals("Duplicate SettingAnchorId found", entries.size, uniqueAnchors.size)
        assertEquals(
            "Every SettingAnchorId enum constant must have a catalog entry",
            SettingAnchorId.entries.toSet(),
            uniqueAnchors
        )

        val inlineToggleCount = entries.count { it.inlineToggle != null }
        assertTrue(
            "Expected 15..20 high-frequency inline toggles, got $inlineToggleCount",
            inlineToggleCount in 15..20
        )

        entries.forEach { entry ->
            assertTrue("Blank titleZh on ${entry.id}", entry.titleZh.isNotBlank())
            assertTrue("Blank titleEn on ${entry.id}", entry.titleEn.isNotBlank())
            assertTrue("Blank titleTw on ${entry.id}", entry.titleTw.isNotBlank())
            assertTrue("Blank subtitleZh on ${entry.id}", entry.subtitleZh.isNotBlank())
            assertTrue("Blank subtitleEn on ${entry.id}", entry.subtitleEn.isNotBlank())
            assertTrue("Blank subtitleTw on ${entry.id}", entry.subtitleTw.isNotBlank())
            assertTrue("Blank breadcrumbZh on ${entry.id}", entry.breadcrumbZh.isNotBlank())
            assertTrue("Blank breadcrumbEn on ${entry.id}", entry.breadcrumbEn.isNotBlank())
            assertTrue("Blank breadcrumbTw on ${entry.id}", entry.breadcrumbTw.isNotBlank())
            assertTrue("Empty keywords on ${entry.id}", entry.keywords.isNotEmpty())
            assertTrue(
                "Blank keyword token on ${entry.id}",
                entry.keywords.all { it.isNotBlank() }
            )
        }

        val chips = SettingsSearchCatalog.quickAccessChips
        assertTrue("Expected 6..8 quick access chips, got ${chips.size}", chips.size in 6..8)
        chips.forEach { chip ->
            assertNotNull("Quick chip ${chip.anchorId} missing catalog entry", SettingsSearchCatalog.findByAnchor(chip.anchorId))
            assertTrue(chip.labelZh.isNotBlank() && chip.labelEn.isNotBlank() && chip.labelTw.isNotBlank())
        }
    }

    @Test
    fun `synonyms and pinyin initials accurately recall expected settings`() {
        fun topAnchor(query: String, scheme: InputScheme = InputScheme.RIME_PINYIN): SettingAnchorId? =
            SettingsSearchCatalog.search(query, activeScheme = scheme).firstOrNull()?.entry?.target?.anchorId

        fun recalledAnchors(query: String, scheme: InputScheme = InputScheme.RIME_PINYIN): Set<SettingAnchorId> =
            SettingsSearchCatalog.search(query, activeScheme = scheme).map { it.entry.target.anchorId }.toSet()

        // Core initials
        assertEquals(SettingAnchorId.KB_FUZZY_PINYIN, topAnchor("mhy"))
        assertEquals(SettingAnchorId.KB_INLINE_PREEDIT, topAnchor("nkbm"))
        assertEquals(SettingAnchorId.KB_PINYIN_TYPO_CORRECTION, topAnchor("jc"))
        assertEquals(SettingAnchorId.VOICE_SURROUNDING_CONTEXT, topAnchor("yj"))
        assertEquals(SettingAnchorId.CLIPBOARD_HISTORY_RULES, topAnchor("jtb"))
        assertEquals(SettingAnchorId.CLIPBOARD_COMMON_PHRASES, topAnchor("cyy"))
        assertEquals(SettingAnchorId.GENERAL_INCOGNITO_MODE, topAnchor("wh"))
        assertEquals(SettingAnchorId.KB_QUICK_SYMBOLS, topAnchor("kf"))

        assertTrue(SettingAnchorId.KB_GESTURE_26KEY in recalledAnchors("sj"))
        assertTrue(SettingAnchorId.KB_DICT_CONTEXT_TRIGGERS in recalledAnchors("sj"))
        assertTrue(SettingAnchorId.OFFLINE_ROUTING_MODE in recalledAnchors("lx"))
        assertTrue(SettingAnchorId.KB_PREDICTION in recalledAnchors("lx"))
        assertTrue(SettingAnchorId.GENERAL_HAPTICS_AND_SOUND in recalledAnchors("zd"))
        assertTrue(SettingAnchorId.GENERAL_ABOUT_DIAGNOSTICS in recalledAnchors("zd"))

        // Synonyms & symbols
        assertTrue(SettingAnchorId.AI_TONE_STYLES in recalledAnchors("qq"))
        assertEquals(SettingAnchorId.KB_QUICK_SYMBOLS, topAnchor(";"))
        assertEquals(SettingAnchorId.KB_QUICK_SYMBOLS, topAnchor("；"))
        assertTrue(SettingAnchorId.KB_XIAOHE_DIRECT_COMMANDS in recalledAnchors("/"))
        assertTrue(SettingAnchorId.CLIPBOARD_COMMON_PHRASES in recalledAnchors("/"))
        assertEquals(SettingAnchorId.KB_DICT_CONTEXT_TRIGGERS, topAnchor("双检"))
        assertEquals(SettingAnchorId.VOICE_SURROUNDING_CONTEXT, topAnchor("语境"))
        assertEquals(SettingAnchorId.KB_DICT_GRAMMAR_MODEL, topAnchor("万象"))
        assertEquals(SettingAnchorId.GENERAL_ABOUT_DIAGNOSTICS, topAnchor("日志"))

        // Multi-token & English queries
        assertEquals(SettingAnchorId.KB_INLINE_PREEDIT, topAnchor("inline preedit"))
        assertEquals(SettingAnchorId.KB_FUZZY_PINYIN, topAnchor("fuzzy pinyin"))
        assertEquals(SettingAnchorId.OFFLINE_ROUTING_MODE, topAnchor("offline lock"))
    }

    @Test
    fun `scheme scope evaluation distinguishes full pinyin versus xiaohe codetable`() {
        assertTrue(SettingSchemeScope.PINYIN_ONLY.isMatchedBy(InputScheme.RIME_PINYIN))
        assertTrue(SettingSchemeScope.PINYIN_ONLY.isMatchedBy(InputScheme.RIME_T9_PINYIN))
        assertTrue(SettingSchemeScope.PINYIN_ONLY.isMatchedBy(InputScheme.RIME_DOUBLE_PINYIN_FLYPY))
        assertFalse(SettingSchemeScope.PINYIN_ONLY.isMatchedBy(InputScheme.FLYPY_TABLE))
        assertFalse(SettingSchemeScope.PINYIN_ONLY.isMatchedBy(InputScheme.RIME_CUSTOM))

        assertTrue(SettingSchemeScope.CODETABLE_ONLY.isMatchedBy(InputScheme.FLYPY_TABLE))
        assertTrue(SettingSchemeScope.CODETABLE_ONLY.isMatchedBy(InputScheme.RIME_CUSTOM))
        assertFalse(SettingSchemeScope.CODETABLE_ONLY.isMatchedBy(InputScheme.RIME_PINYIN))
        assertFalse(SettingSchemeScope.CODETABLE_ONLY.isMatchedBy(InputScheme.RIME_T9_PINYIN))
        assertFalse(SettingSchemeScope.CODETABLE_ONLY.isMatchedBy(InputScheme.RIME_DOUBLE_PINYIN_FLYPY))

        InputScheme.entries.forEach { scheme ->
            assertTrue(SettingSchemeScope.ALL.isMatchedBy(scheme))
        }

        assertNull(SettingSchemeScope.ALL.mismatchBadgeLabel(AppLang.ZH_CN))
        assertEquals("仅拼音方案生效", SettingSchemeScope.PINYIN_ONLY.mismatchBadgeLabel(AppLang.ZH_CN))
        assertEquals("仅码表方案生效", SettingSchemeScope.CODETABLE_ONLY.mismatchBadgeLabel(AppLang.ZH_CN))
        assertEquals("Pinyin schemes only", SettingSchemeScope.PINYIN_ONLY.mismatchBadgeLabel(AppLang.EN))
        assertEquals("Codetable schemes only", SettingSchemeScope.CODETABLE_ONLY.mismatchBadgeLabel(AppLang.EN))
    }

    @Test
    fun `all inline toggles cleanly round-trip real AppSettings fields`() {
        val base = AppSettings()
        val toggleEntries = SettingsSearchCatalog.entries.filter { it.inlineToggle != null }
        assertTrue(toggleEntries.size in 15..20)

        toggleEntries.forEach { entry ->
            val toggle = entry.inlineToggle!!
            val before = toggle.read(base)
            val flipped = toggle.write(base, !before)
            assertEquals("Toggle write->read failed for ${entry.id}", !before, toggle.read(flipped))

            val restored = toggle.write(flipped, before)
            assertEquals("Toggle restore failed for ${entry.id}", before, toggle.read(restored))
        }

        // Verify haptic inline toggle keeps hapticPreset synchronized with GeneralSettingsScreen behavior
        val hapticToggle = SettingsSearchCatalog.findByAnchor(SettingAnchorId.GENERAL_HAPTICS_AND_SOUND)!!.inlineToggle!!
        val hapticOff = hapticToggle.write(base, false)
        assertFalse(hapticOff.hapticFeedback)
        assertEquals(HapticPreset.OFF, hapticOff.hapticPreset)
        val hapticOn = hapticToggle.write(hapticOff, true)
        assertTrue(hapticOn.hapticFeedback)
        assertEquals(HapticPreset.SYSTEM, hapticOn.hapticPreset)

        // Verify fuzzy pinyin toggle updates nested FuzzyPinyinConfig without clobbering pair flags
        val fuzzyToggle = SettingsSearchCatalog.findByAnchor(SettingAnchorId.KB_FUZZY_PINYIN)!!.inlineToggle!!
        val fuzzyOn = fuzzyToggle.write(base, true)
        assertTrue(fuzzyOn.fuzzyPinyinConfig.enabled)
        assertEquals(base.fuzzyPinyinConfig.zhZ, fuzzyOn.fuzzyPinyinConfig.zhZ)
    }

    @Test
    fun `feature stripping excludes commercial entries and filters Accessibility search entries cleanly`() {
        val ids = SettingsSearchCatalog.entries.map { it.id }.toSet()
        assertFalse("kb_theme_bazaar" in ids)
        assertFalse("general_lan_synergy" in ids)
        assertFalse("general_lan_borrow_compute" in ids)
        assertFalse("general_webdav_sync" in ids)
        assertFalse(
            SettingsSearchCatalog.search("悬浮球", includeAccessibility = false)
                .any { it.entry.target.anchorId == SettingAnchorId.HOME_FLOATING_BUBBLE }
        )
    }

    @Test
    fun `source guard verifies every anchor and expand section id is mounted in UI screens`() {
        val root = resolveRepoRoot()
        val screensDir = File(root, "app/src/main/java/com/typefree/ime/ui/screens")
        assertTrue("Expected ui/screens directory at ${screensDir.absolutePath}", screensDir.isDirectory)

        val combinedUiSource = screensDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .joinToString("\n") { it.readText() }

        SettingAnchorId.entries.forEach { anchorId ->
            assertTrue(
                "SettingAnchorId.${anchorId.name} is not mounted in any UI screen",
                combinedUiSource.contains("SettingAnchorId.${anchorId.name}")
            )
        }

        val usedExpandSectionNames = mapOf(
            SettingsExpandSectionIds.KB_FUZZY_MATRIX to "KB_FUZZY_MATRIX",
            SettingsExpandSectionIds.KB_ADVANCED_TUNING to "KB_ADVANCED_TUNING",
            SettingsExpandSectionIds.KB_GESTURE_26 to "KB_GESTURE_26",
            SettingsExpandSectionIds.KB_GESTURE_T9 to "KB_GESTURE_T9",
            SettingsExpandSectionIds.KB_GESTURE_QUICK_SYMBOLS to "KB_GESTURE_QUICK_SYMBOLS",
            SettingsExpandSectionIds.KB_CODETABLE_PRESETS to "KB_CODETABLE_PRESETS",
            SettingsExpandSectionIds.KB_CODETABLE_USER_PHRASES to "KB_CODETABLE_USER_PHRASES",
            SettingsExpandSectionIds.KB_CODETABLE_SUBDICTS to "KB_CODETABLE_SUBDICTS",
            SettingsExpandSectionIds.KB_CODETABLE_SHADOW to "KB_CODETABLE_SHADOW",
            SettingsExpandSectionIds.KB_CODETABLE_CONTEXT_TRIGGERS to "KB_CODETABLE_CONTEXT_TRIGGERS",
            SettingsExpandSectionIds.VOICE_HOTWORDS to "VOICE_HOTWORDS",
            SettingsExpandSectionIds.API_ADVANCED_DRAWER to "API_ADVANCED_DRAWER",
            SettingsExpandSectionIds.GENERAL_HAPTIC_TUNING to "GENERAL_HAPTIC_TUNING",
            SettingsExpandSectionIds.GENERAL_LANGUAGE to "GENERAL_LANGUAGE",
            SettingsExpandSectionIds.GENERAL_STATS_PRIVACY to "GENERAL_STATS_PRIVACY",
            SettingsExpandSectionIds.GENERAL_DIAGNOSTICS to "GENERAL_DIAGNOSTICS",
            SettingsExpandSectionIds.CLIPBOARD_TAB_PHRASES to "CLIPBOARD_TAB_PHRASES",
            SettingsExpandSectionIds.CLIPBOARD_TAB_RULES to "CLIPBOARD_TAB_RULES"
        )
        SettingsSearchCatalog.entries.mapNotNull { it.target.expandSectionId }.distinct().forEach { expandId ->
            val constName = usedExpandSectionNames[expandId]
            assertNotNull("Unmapped expandSectionId $expandId", constName)
            assertTrue(
                "SettingsExpandSectionIds.$constName is not handled in any UI screen",
                combinedUiSource.contains("SettingsExpandSectionIds.$constName")
            )
        }
    }

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(4) {
            if (File(dir, "app/build.gradle.kts").isFile) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(System.getProperty("user.dir") ?: ".").absoluteFile
    }
}
