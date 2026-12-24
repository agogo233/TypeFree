package com.typefree.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3PresetsAndMicroTypographyTest {

    @Test
    fun aiActionPresetCatalog_mergesUserCustomizations_andSynthesizesMultilingualTranslationSlots() {
        val defaults = AiActionPresetCatalog.defaultPresets()
        assertTrue(defaults.any { it.scope == AiPresetScope.HELP_WRITE })
        assertTrue(defaults.any { it.scope == AiPresetScope.REWRITE })

        val customHelp = AiActionPreset(
            id = "custom_weekly_okrs",
            scope = AiPresetScope.HELP_WRITE,
            title = "OKR复盘",
            emoji = "🎯",
            instruction = "按目标、关键结果达成率与下周阻塞项三段输出精简周报",
            sortOrder = 0
        )
        val disabledBuiltinRewrite = defaults.first { it.id == "smart_polish" }.copy(enabled = false)
        val merged = AiActionPresetCatalog.mergePresets(
            primary = listOf(customHelp, disabledBuiltinRewrite),
            secondary = defaults
        )
        assertTrue(merged.any { it.id == "custom_weekly_okrs" })
        assertFalse(merged.first { it.id == "smart_polish" }.enabled)

        // Dynamic translation slots from 16+ canonical & custom target languages
        val targets = listOf(
            "English (US)",
            "简体中文 (Simplified Chinese)",
            "日本語 (Japanese)",
            "한국어 (Korean)",
            "粤语 (Cantonese)"
        )
        val rewriteResolved = AiActionPresetCatalog.resolveEnabledPresets(
            presets = merged,
            scope = AiPresetScope.REWRITE,
            translationTargets = targets,
            includeTranslationSlots = true
        )
        assertFalse("Disabled builtin preset must stay hidden", rewriteResolved.any { it.id == "smart_polish" })
        val labels = rewriteResolved.map { it.chipLabel() }
        assertTrue(labels.any { it.contains("译英文") })
        assertTrue(labels.any { it.contains("译中文") })
        assertTrue(labels.any { it.contains("译日语") })
        assertTrue(labels.any { it.contains("译韩语") })
        assertTrue(labels.any { it.contains("译粤语") })
    }

    @Test
    fun microTypographyFormatter_allRulesDefaultOff_andDeterministicHostAwareFormatting() {
        val defaultCfg = MicroTypographyConfig()
        assertFalse(defaultCfg.hasAnyActiveRule)
        val rawSample = "我用TypeFree写了三个方案。"
        assertEquals(rawSample, MicroTypographyFormatter.format(rawSample, defaultCfg, "com.tencent.mm"))

        // 1. IM single-sentence trailing period drop vs multi-sentence / formal email preservation
        val periodCfg = MicroTypographyConfig(imDropSingleSentencePeriod = true)
        assertEquals(
            "收到，下午三点群里同步",
            MicroTypographyFormatter.format("收到，下午三点群里同步。", periodCfg, "com.tencent.mm")
        )
        assertEquals(
            "收到，下午三点群里同步",
            MicroTypographyFormatter.format("收到，下午三点群里同步。", periodCfg, "WeChat.exe")
        )
        assertEquals(
            "今天先对齐排期。明天发正式方案。",
            MicroTypographyFormatter.format("今天先对齐排期。明天发正式方案。", periodCfg, "com.tencent.mm")
        )
        assertEquals(
            "烦请查收附件合同。",
            MicroTypographyFormatter.format("烦请查收附件合同。", periodCfg, "com.apple.mail")
        )

        // 2. CJK-Latin auto spacing (protecting URLs & fenced code)
        val spaceCfg = MicroTypographyConfig(cjkLatinAutoSpace = true)
        assertEquals(
            "使用 TypeFree 在 macOS 15 上提升 3 倍效率",
            MicroTypographyFormatter.format("使用TypeFree在macOS 15上提升3倍效率", spaceCfg, "com.electron.lark")
        )
        val withCodeAndUrl = "详情见 https://typefree.xuezhao.space/docs 或运行 `git status` 检查"
        assertEquals(
            withCodeAndUrl,
            MicroTypographyFormatter.format(withCodeAndUrl, spaceCfg, "md.obsidian")
        )

        // 3. Spoken Chinese numbers -> Arabic numerals with idiom protection
        val numCfg = MicroTypographyConfig(preferArabicNumerals = true)
        assertEquals(
            "这版转化率提升了25%，共覆盖3500个样本",
            MicroTypographyFormatter.format("这版转化率提升了百分之二十五，共覆盖三千五百个样本", numCfg, "com.tencent.mm")
        )
        assertEquals(
            "不要搞得乱七八糟，再三确认不要三心二意，必须一模一样",
            MicroTypographyFormatter.format("不要搞得乱七八糟，再三确认不要三心二意，必须一模一样", numCfg, "com.tencent.mm")
        )

        // 4. Adaptive bullet line breaks (IM multi-line ordinal points vs Markdown `- ` / `1. ` list)
        val bulletCfg = MicroTypographyConfig(adaptiveBulletLineBreaks = true)
        val spokenPoints = "第一，确认接口字段，第二，补齐单测回归，第三，今晚完成联调。"
        val imFormatted = MicroTypographyFormatter.format(spokenPoints, bulletCfg, "com.tencent.mm")
        assertEquals("第一，确认接口字段\n第二，补齐单测回归\n第三，今晚完成联调。", imFormatted)

        val mdFormatted = MicroTypographyFormatter.format(spokenPoints, bulletCfg, "md.obsidian")
        assertEquals("- 第一，确认接口字段\n- 第二，补齐单测回归\n- 第三，今晚完成联调。", mdFormatted)

        val numberedPoints = "今日结论：1、确认接口字段；2、补齐单测回归；3、今晚完成联调。"
        val mdNumbered = MicroTypographyFormatter.format(numberedPoints, bulletCfg, "md.obsidian")
        assertEquals("今日结论：\n1. 确认接口字段\n2. 补齐单测回归\n3. 今晚完成联调。", mdNumbered)
    }
}
