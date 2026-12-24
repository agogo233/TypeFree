package com.typefree.core.ai

import java.util.Locale

/**
 * Target panel scope for unified user-customizable AI action capsules and translation slots.
 */
enum class AiPresetScope {
    HELP_WRITE,
    REWRITE;

    companion object {
        fun fromWire(raw: String?): AiPresetScope? {
            if (raw.isNullOrBlank()) return null
            val norm = raw.trim()
            return entries.firstOrNull { it.name.equals(norm, ignoreCase = true) }
        }
    }
}

/**
 * Cross-platform customizable AI action capsule definition shared across Android, macOS, and Windows.
 *
 * When [targetLanguage] is non-null, this capsule acts as a dedicated translation slot targeting
 * that language inside Help-Me-Write or Rewrite panels.
 */
data class AiActionPreset(
    val id: String,
    val scope: AiPresetScope = AiPresetScope.REWRITE,
    val emoji: String = "",
    val title: String,
    val instruction: String,
    val targetLanguage: String? = null,
    val isBuiltIn: Boolean = false,
    val enabled: Boolean = true,
    val sortOrder: Int = 0
) {
    fun sanitized(fallbackOrder: Int = sortOrder): AiActionPreset {
        val cleanId = id.trim().ifEmpty { "custom_${fallbackOrder.coerceAtLeast(0)}" }.take(64)
        val cleanEmoji = emoji.trim().take(8)
        val cleanTarget = targetLanguage?.trim()?.takeIf { it.isNotEmpty() }?.take(48)
        val rawTitle = title.trim().take(32)
        val cleanTitle = when {
            rawTitle.isNotEmpty() -> rawTitle
            cleanTarget != null -> AiActionPresetCatalog.defaultTranslateTitleZh(cleanTarget)
            else -> "自定义动作"
        }
        val rawInstruction = instruction.trim().take(600)
        val cleanInstruction = when {
            rawInstruction.isNotEmpty() -> rawInstruction
            cleanTarget != null -> AiActionPresetCatalog.buildTranslateInstruction(scope, cleanTarget)
            else -> cleanTitle
        }
        return copy(
            id = cleanId,
            emoji = cleanEmoji,
            title = cleanTitle,
            instruction = cleanInstruction,
            targetLanguage = cleanTarget,
            sortOrder = sortOrder
        )
    }

    fun chipLabel(): String {
        val cleanEmoji = emoji.trim()
        val cleanTitle = title.trim()
        if (cleanEmoji.isEmpty()) return cleanTitle
        if (cleanTitle.startsWith(cleanEmoji)) return cleanTitle
        return "$cleanEmoji $cleanTitle"
    }
}

/**
 * Pure catalog, sanitization, cross-device merge, and multi-language translation slot synthesizer
 * for [AiActionPreset].
 */
object AiActionPresetCatalog {

    const val MAX_PRESETS_TOTAL = 96
    const val TRANSLATE_SLOT_ID_PREFIX = "trans_slot_"

    private data class LanguageDisplayMeta(
        val emoji: String,
        val shortZh: String,
        val shortEn: String,
        val shortTw: String,
        val canonicalKey: String
    )

    fun defaultPresets(): List<AiActionPreset> = listOf(
        // --- REWRITE built-in presets ---
        AiActionPreset(
            id = "smart_polish",
            scope = AiPresetScope.REWRITE,
            emoji = "✨",
            title = "智能润色",
            instruction = "保持原意，将这段文字润色得更加自然得体、通顺清晰，修正错别字与语病",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 10
        ),
        AiActionPreset(
            id = "make_formal",
            scope = AiPresetScope.REWRITE,
            emoji = "💼",
            title = "改正式语气",
            instruction = "将这段文字改写为专业、干练、得体的职场书面沟通语气",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 20
        ),
        AiActionPreset(
            id = "soften_tone",
            scope = AiPresetScope.REWRITE,
            emoji = "😊",
            title = "温和委婉",
            instruction = "用温和、委婉、顾及对方感受的高情商语气改写，避免生硬冲突",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 30
        ),
        AiActionPreset(
            id = "make_concise",
            scope = AiPresetScope.REWRITE,
            emoji = "✂️",
            title = "精简短句",
            instruction = "精简冗余字词，保留核心意思，改写得更干练短平快",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 40
        ),
        AiActionPreset(
            id = "bullet_summary",
            scope = AiPresetScope.REWRITE,
            emoji = "📌",
            title = "提炼要点",
            instruction = "提炼这段文字的核心信息，整理为简明清晰的分点要点列表",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 50
        ),
        AiActionPreset(
            id = "fix_typos",
            scope = AiPresetScope.REWRITE,
            emoji = "🔧",
            title = "纠错正字",
            instruction = "仅修正错别字、标点与明显语病，严格保留原有语气与措辞",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 60
        ),

        // --- HELP_WRITE built-in presets (starter + user-toggleable templates) ---
        AiActionPreset(
            id = "hw_xhs_style",
            scope = AiPresetScope.HELP_WRITE,
            emoji = "📕",
            title = "小红书口吻",
            instruction = "根据要点改写或起草真诚有网感、分段清晰、重点突出的小红书分享文案，自然不硬广",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 110
        ),
        AiActionPreset(
            id = "hw_git_commit",
            scope = AiPresetScope.HELP_WRITE,
            emoji = "💻",
            title = "Git Commit",
            instruction = "将核心改动提炼为符合 Conventional Commits 规范的精炼提交标题与要点（不输出多余解释）",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 120
        ),
        AiActionPreset(
            id = "hw_polite_decline",
            scope = AiPresetScope.HELP_WRITE,
            emoji = "🙏",
            title = "委婉谢绝",
            instruction = "根据事由起草一段真诚得体、顾全对方体面但立场清晰的谢绝回复",
            isBuiltIn = true,
            enabled = true,
            sortOrder = 130
        )
    )

    private val builtInIds: Set<String> = defaultPresets().map { it.id }.toSet()

    /**
     * Normalizes persisted presets, preserving all user-created custom presets and user overrides
     * (title/instruction/enabled/sortOrder) on built-in presets while ensuring missing built-in
     * entries are backfilled during upgrades.
     */
    fun sanitizeList(raw: List<AiActionPreset>?): List<AiActionPreset> {
        val defaults = defaultPresets()
        if (raw.isNullOrEmpty()) return defaults

        val byId = LinkedHashMap<String, AiActionPreset>()
        raw.forEachIndexed { index, item ->
            @Suppress("SENSELESS_COMPARISON")
            if (item == null || item.id.isNullOrBlank()) return@forEachIndexed
            val clean = item.sanitized(fallbackOrder = (index + 1) * 10)
            val isKnownBuiltIn = clean.id in builtInIds
            byId[clean.id] = if (isKnownBuiltIn && !clean.isBuiltIn) {
                clean.copy(isBuiltIn = true)
            } else {
                clean
            }
        }

        for (def in defaults) {
            if (!byId.containsKey(def.id)) {
                byId[def.id] = def
            }
        }

        return byId.values
            .sortedWith(compareBy<AiActionPreset> { it.scope.ordinal }.thenBy { it.sortOrder })
            .take(MAX_PRESETS_TOTAL)
    }

    /**
     * Deterministic union merge across devices:
     * - Primary wins on shared IDs (carrying latest user edits, enabled flag, and sortOrder).
     * - Custom presets present only on secondary are preserved without data loss.
     */
    fun mergePresets(
        primary: List<AiActionPreset>?,
        secondary: List<AiActionPreset>?
    ): List<AiActionPreset> {
        val cleanPrimary = sanitizeList(primary)
        if (secondary.isNullOrEmpty()) return cleanPrimary
        val cleanSecondary = sanitizeList(secondary)

        val merged = LinkedHashMap<String, AiActionPreset>()
        cleanPrimary.forEach { merged[it.id] = it }
        cleanSecondary.forEach { sec ->
            if (!merged.containsKey(sec.id)) {
                merged[sec.id] = sec
            }
        }
        return sanitizeList(merged.values.toList())
    }

    /**
     * Returns enabled presets for [scope], sorted by [AiActionPreset.sortOrder], and optionally
     * appends dynamic quick-translate capsules synthesized from [translationTargets].
     */
    fun resolveEnabledPresets(
        presets: List<AiActionPreset>?,
        scope: AiPresetScope,
        translationTargets: List<String> = emptyList(),
        includeTranslationSlots: Boolean = (scope == AiPresetScope.REWRITE || scope == AiPresetScope.HELP_WRITE)
    ): List<AiActionPreset> {
        val base = sanitizeList(presets)
            .filter { it.scope == scope && it.enabled }
            .sortedBy { it.sortOrder }
        if (!includeTranslationSlots) return base
        val synth = synthesizeTranslationSlots(
            scope = scope,
            translationTargets = translationTargets,
            existingEnabledInScope = base
        )
        return base + synth
    }

    /**
     * Synthesizes quick-translate capsules from the user's configured [translationTargets] list
     * (supporting all 16+ preset languages and arbitrary user-defined target languages),
     * skipping any language already covered by an active preset's [AiActionPreset.targetLanguage].
     */
    fun synthesizeTranslationSlots(
        scope: AiPresetScope,
        translationTargets: List<String>,
        existingEnabledInScope: List<AiActionPreset> = emptyList()
    ): List<AiActionPreset> {
        val effectiveTargets = translationTargets
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOf("English (US)", "简体中文") }

        val coveredKeys = existingEnabledInScope
            .mapNotNull { it.targetLanguage?.let(::canonicalLanguageKey) }
            .toMutableSet()

        val slots = ArrayList<AiActionPreset>(effectiveTargets.size)
        effectiveTargets.forEachIndexed { idx, rawLang ->
            val meta = resolveLanguageMeta(rawLang)
            if (!coveredKeys.add(meta.canonicalKey)) return@forEachIndexed
            slots.add(
                AiActionPreset(
                    id = "$TRANSLATE_SLOT_ID_PREFIX${meta.canonicalKey}",
                    scope = scope,
                    emoji = meta.emoji,
                    title = "译${meta.shortZh}",
                    instruction = buildTranslateInstruction(scope, rawLang),
                    targetLanguage = rawLang,
                    isBuiltIn = true,
                    enabled = true,
                    sortOrder = 1000 + idx * 10
                )
            )
        }
        return slots
    }

    fun localizedChipLabel(preset: AiActionPreset, langCode: String = "zh-CN"): String {
        val isEn = langCode.startsWith("en", ignoreCase = true)
        val isTw = langCode.contains("TW", ignoreCase = true) ||
            langCode.contains("HK", ignoreCase = true) ||
            langCode.contains("Hant", ignoreCase = true)

        if (preset.id.startsWith(TRANSLATE_SLOT_ID_PREFIX) && !preset.targetLanguage.isNullOrBlank()) {
            val meta = resolveLanguageMeta(preset.targetLanguage)
            return when {
                isEn -> "${meta.emoji} To ${meta.shortEn}"
                isTw -> "${meta.emoji} 譯${meta.shortTw}"
                else -> "${meta.emoji} 译${meta.shortZh}"
            }
        }

        if (!preset.isBuiltIn) {
            return preset.chipLabel()
        }

        // Respect custom user renames on built-in presets
        val defaultEntry = defaultPresets().firstOrNull { it.id == preset.id }
        if (defaultEntry != null && (preset.title != defaultEntry.title || preset.emoji != defaultEntry.emoji)) {
            return preset.chipLabel()
        }

        return when (preset.id) {
            "smart_polish" -> when {
                isEn -> "✨ Polish"
                isTw -> "✨ 智慧潤飾"
                else -> preset.chipLabel()
            }
            "make_formal" -> when {
                isEn -> "💼 Formal"
                isTw -> "💼 改正式"
                else -> preset.chipLabel()
            }
            "soften_tone" -> when {
                isEn -> "😊 Soften"
                isTw -> "😊 溫和委婉"
                else -> preset.chipLabel()
            }
            "make_concise" -> when {
                isEn -> "✂️ Concise"
                isTw -> "✂️ 精簡短句"
                else -> preset.chipLabel()
            }
            "bullet_summary" -> when {
                isEn -> "📌 Bullet Points"
                isTw -> "📌 提煉要點"
                else -> preset.chipLabel()
            }
            "fix_typos" -> when {
                isEn -> "🔧 Fix Typos"
                isTw -> "🔧 糾錯正字"
                else -> preset.chipLabel()
            }
            "hw_xhs_style" -> when {
                isEn -> "📕 Social Note"
                isTw -> "📕 小紅書口吻"
                else -> preset.chipLabel()
            }
            "hw_git_commit" -> "💻 Git Commit"
            "hw_polite_decline" -> when {
                isEn -> "🙏 Polite Decline"
                isTw -> "🙏 委婉謝絕"
                else -> preset.chipLabel()
            }
            else -> preset.chipLabel()
        }
    }

    fun defaultTranslateTitleZh(targetLanguage: String): String {
        val meta = resolveLanguageMeta(targetLanguage)
        return "译${meta.shortZh}"
    }

    fun buildTranslateInstruction(scope: AiPresetScope, targetLanguage: String): String {
        val cleanLang = targetLanguage.trim().ifEmpty { "English" }
        return when (scope) {
            AiPresetScope.HELP_WRITE ->
                "将内容准确、地道、自然地翻译或直接用 $cleanLang 撰写成稿（仅输出 $cleanLang 正文，不要附加解释）"
            AiPresetScope.REWRITE ->
                "将这段文字准确、自然、地道地翻译为 $cleanLang（仅输出译文正文，保留原有语气与排版）"
        }
    }

    private fun canonicalLanguageKey(rawLanguage: String): String {
        return resolveLanguageMeta(rawLanguage).canonicalKey
    }

    private fun resolveLanguageMeta(rawLanguage: String): LanguageDisplayMeta {
        val clean = rawLanguage.trim()
        val lower = clean.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("english") || lower == "en" || clean.contains("英语") || clean.contains("英文") ->
                LanguageDisplayMeta("🌐", "英文", "English", "英文", "en")
            clean.contains("简体") || lower == "zh-cn" || lower == "chinese" || clean == "中文" ->
                LanguageDisplayMeta("🇨🇳", "中文", "Chinese", "簡中", "zh_cn")
            clean.contains("繁體") || clean.contains("繁体") || lower == "zh-tw" || lower == "zh-hk" ->
                LanguageDisplayMeta("🇭🇰", "繁中", "Trad. Chinese", "繁中", "zh_tw")
            clean.contains("粤") || lower.contains("cantonese") ->
                LanguageDisplayMeta("🗣️", "粤语", "Cantonese", "粵語", "yue")
            clean.contains("日本") || clean.contains("日语") || clean.contains("日文") || lower.contains("japanese") ->
                LanguageDisplayMeta("🇯🇵", "日语", "Japanese", "日文", "ja")
            clean.contains("한국") || clean.contains("韩") || lower.contains("korean") ->
                LanguageDisplayMeta("🇰🇷", "韩语", "Korean", "韓文", "ko")
            lower.contains("español") || lower.contains("spanish") || clean.contains("西班牙") || clean.contains("西语") ->
                LanguageDisplayMeta("🇪🇸", "西语", "Spanish", "西文", "es")
            lower.contains("français") || lower.contains("french") || clean.contains("法语") || clean.contains("法文") ->
                LanguageDisplayMeta("🇫🇷", "法语", "French", "法文", "fr")
            lower.contains("deutsch") || lower.contains("german") || clean.contains("德语") || clean.contains("德文") ->
                LanguageDisplayMeta("🇩🇪", "德语", "German", "德文", "de")
            lower.contains("русск") || lower.contains("russian") || clean.contains("俄语") || clean.contains("俄文") ->
                LanguageDisplayMeta("🇷🇺", "俄语", "Russian", "俄文", "ru")
            lower.contains("portugu") || clean.contains("葡语") || clean.contains("葡萄牙") ->
                LanguageDisplayMeta("🇵🇹", "葡语", "Portuguese", "葡文", "pt")
            lower.contains("italian") || clean.contains("意大利") || clean.contains("意语") ->
                LanguageDisplayMeta("🇮🇹", "意语", "Italian", "義文", "it")
            clean.contains("العربية") || lower.contains("arabic") || clean.contains("阿拉伯") ->
                LanguageDisplayMeta("🇸🇦", "阿语", "Arabic", "阿文", "ar")
            clean.contains("ไทย") || lower.contains("thai") || clean.contains("泰语") ->
                LanguageDisplayMeta("🇹🇭", "泰语", "Thai", "泰文", "th")
            lower.contains("việt") || lower.contains("vietnam") || clean.contains("越南") || clean.contains("越语") ->
                LanguageDisplayMeta("🇻🇳", "越语", "Vietnamese", "越文", "vi")
            lower.contains("indonesia") || clean.contains("印尼") ->
                LanguageDisplayMeta("🇮🇩", "印尼语", "Indonesian", "印尼文", "id")
            clean.contains("हिन्दी") || lower.contains("hindi") || clean.contains("印地") ->
                LanguageDisplayMeta("🇮🇳", "印地语", "Hindi", "印地文", "hi")
            else -> {
                val slug = lower.replace(Regex("""[^a-z0-9\u4e00-\u9fff]+"""), "_").trim('_').ifEmpty { "lang" }
                val compact = clean.take(10)
                LanguageDisplayMeta("🌐", compact, compact, compact, slug)
            }
        }
    }
}
