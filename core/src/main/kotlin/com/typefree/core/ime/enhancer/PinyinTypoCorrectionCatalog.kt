package com.typefree.core.ime.enhancer

/**
 * Canonical 28-rule Full-Pinyin (`rime_ice`) safe syllable typo-correction catalog shared across
 * Android, macOS, Windows, `MacRimeWorkspaceManager`, and cross-device cloud sync.
 *
 * Consists of:
 * - 12 classic `rime_ice` syllable-internal transposition `derive` rules (`GROUP_CLASSIC`).
 * - 16 zero-collision high-frequency `fuzz` rules (`GROUP_SAFE_EXTRA`) verified against all 415
 *   canonical Mandarin syllables for 0 single-syllable, 0 two-syllable, 0 `abbrev+syllable`, and
 *   0 `syllable+abbrev` collisions.
 *
 * Rules are applied strictly to 26-key full-Pinyin (`rime_ice`) and never injected into Shuangpin
 * or codetable schemas.
 */
object PinyinTypoCorrectionCatalog {

    const val GROUP_CLASSIC = "CLASSIC"
    const val GROUP_SAFE_EXTRA = "SAFE_EXTRA"

    data class TypoRule(
        val id: String,
        val label: String,
        val example: String,
        val group: String,
        val rimeAlgebraLine: String
    )

    val SAFE_EXTRA_RULES: List<TypoRule> = listOf(
        TypoRule(
            id = "ng_gn",
            label = "gn → ng",
            example = "bagn→bang",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/([aeiou])ng$/$1gn/"
        ),
        TypoRule(
            id = "ng_mg",
            label = "mg → ng",
            example = "famg→fang",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/([aeiou])ng$/$1mg/"
        ),
        TypoRule(
            id = "iang_inag",
            label = "inag → iang",
            example = "xinag→xiang",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([bpmfdtnljqx])iang$/$1inag/"
        ),
        TypoRule(
            id = "uang_unag",
            label = "unag → uang",
            example = "gunag→guang",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([gkh]|[zcs]h)uang$/$1unag/"
        ),
        TypoRule(
            id = "iang_aing",
            label = "aing → iang",
            example = "laing→liang",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([bpmfdtnljqx])iang$/$1aing/"
        ),
        TypoRule(
            id = "uang_aung",
            label = "aung → uang",
            example = "haung→huang",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([gkh]|[zcs]h)uang$/$1aung/"
        ),
        TypoRule(
            id = "iong_oing",
            label = "oing → iong",
            example = "xoing→xiong",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([jqx])iong$/$1oing/"
        ),
        TypoRule(
            id = "ui_iu",
            label = "iu → ui",
            example = "hiu→hui",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([tgkhzcsr]|[zcs]h)ui$/$1iu/"
        ),
        TypoRule(
            id = "iu_ui",
            label = "ui → iu",
            example = "jui→jiu",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([mnljqx])iu$/$1ui/"
        ),
        TypoRule(
            id = "ua_au",
            label = "au → ua",
            example = "hau→hua",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([gkh]|[zcs]h)ua$/$1au/"
        ),
        TypoRule(
            id = "ue_eu",
            label = "eu → ue",
            example = "xeu→xue",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([nljqxy])ue$/$1eu/"
        ),
        TypoRule(
            id = "ian_ain",
            label = "ain → ian",
            example = "jain→jian",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([jqx])ian$/$1ain/"
        ),
        TypoRule(
            id = "uan_aun",
            label = "aun → uan",
            example = "gaun→guan",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([dtnlgkhrzcsjqxy]|[zcs]h)uan$/$1aun/"
        ),
        TypoRule(
            id = "uai_aui",
            label = "aui → uai",
            example = "kaui→kuai",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([gkh]|[zcs]h)uai$/$1aui/"
        ),
        TypoRule(
            id = "iao_ioa",
            label = "ioa → iao",
            example = "xioa→xiao",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([bpmfdtnljqx])iao$/$1ioa/"
        ),
        TypoRule(
            id = "iao_aio",
            label = "aio → iao",
            example = "jaio→jiao",
            group = GROUP_SAFE_EXTRA,
            rimeAlgebraLine = "fuzz/^([jqx])iao$/$1aio/"
        )
    )

    val CLASSIC_RULES: List<TypoRule> = listOf(
        TypoRule(
            id = "zh_hz",
            label = "hz/hc/hs → zh/ch/sh",
            example = "hzi→zhi",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([zcs])h(a|e|i|u|ai|ei|an|en|ou|uo|ua|un|ui|uan|uai|uang|ang|eng|ong)$/h$1$2/"
        ),
        TypoRule(
            id = "zh_zah",
            label = "zah/sih → zha/shi",
            example = "sih→shi",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([zcs])h([aeiu])$/$1$2h/"
        ),
        TypoRule(
            id = "ai_ia",
            label = "ia → ai",
            example = "hia→hai",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/^([wghk])ai$/$1ia/"
        ),
        TypoRule(
            id = "ei_ie",
            label = "ie → ei",
            example = "gie→gei",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([wfghkz])ei$/$1ie/"
        ),
        TypoRule(
            id = "ie_ei",
            label = "ei → ie",
            example = "jei→jie",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([jqx])ie$/$1ei/"
        ),
        TypoRule(
            id = "ao_oa",
            label = "oa → ao",
            example = "hoa→hao",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([rtypsdghklzcbnm])ao$/$1oa/"
        ),
        TypoRule(
            id = "ou_uo",
            label = "uo → ou",
            example = "yuo→you",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([ypfm])ou$/$1uo/"
        ),
        TypoRule(
            id = "ang_nag",
            label = "nag → ang",
            example = "wnag→wang",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([wrtypsdfghklzcbnm])ang$/$1nag/"
        ),
        TypoRule(
            id = "eng_neg",
            label = "neg → eng",
            example = "dneg→deng",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([wrtypsdfghklzcbnm])eng$/$1neg/"
        ),
        TypoRule(
            id = "ing_nig",
            label = "nig → ing",
            example = "xnig→xing",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([qtypdjlxbnm])ing$/$1nig/"
        ),
        TypoRule(
            id = "ong_nog",
            label = "nog → ong",
            example = "dnog→dong",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([rtysdghklzcn])ong$/$1nog/"
        ),
        TypoRule(
            id = "iong_inog",
            label = "inog → iong",
            example = "xinog→xiong",
            group = GROUP_CLASSIC,
            rimeAlgebraLine = "derive/([jqx])iong$/$1inog/"
        )
    )

    /** Canonical ordered 28-rule list matching `rime_ice.schema.yaml` order (16 safe extra + 12 classic). */
    val ALL_RULES: List<TypoRule> = SAFE_EXTRA_RULES + CLASSIC_RULES

    val ALL_RULE_IDS: List<String> = ALL_RULES.map { it.id }

    val SAFE_EXTRA_ALGEBRA_LINES: List<String> = SAFE_EXTRA_RULES.map { it.rimeAlgebraLine }

    val CLASSIC_ALGEBRA_LINES: List<String> = CLASSIC_RULES.map { it.rimeAlgebraLine }

    val ALL_ALGEBRA_LINES: Set<String> = ALL_RULES.mapTo(HashSet()) { it.rimeAlgebraLine }

    private val RULE_BY_ID: Map<String, TypoRule> = ALL_RULES.associateBy { it.id }

    fun normalizeRuleIds(ids: Collection<String>): List<String> {
        if (ids.isEmpty()) return emptyList()
        val requested = ids.map { it.trim().lowercase() }.toHashSet()
        return ALL_RULES.mapNotNull { rule -> if (rule.id in requested) rule.id else null }
    }

    /**
     * Resolves the effective list of enabled rule IDs from master switch + explicitly disabled IDs.
     * When [enabled] is `false`, returns an empty list regardless of [disabledIds].
     */
    fun resolveEnabledIds(
        enabled: Boolean,
        disabledIds: Collection<String> = emptyList()
    ): List<String> {
        if (!enabled) return emptyList()
        val disabledSet = normalizeRuleIds(disabledIds).toHashSet()
        if (disabledSet.isEmpty()) return ALL_RULE_IDS
        return ALL_RULE_IDS.filter { it !in disabledSet }
    }

    /**
     * Converts a user-selected enabled rule list into `(enabled, disabledIds)` for persistence.
     * - Empty [enabledIds] -> `(false, emptyList())` (cleanly represents master-off while preserving
     *   re-enabling all 28 rules if the user later flips the master toggle back on).
     * - Non-empty [enabledIds] -> `(true, ALL_RULE_IDS - normalizedEnabled)`.
     */
    fun toPersistedStateFromEnabledIds(enabledIds: Collection<String>): Pair<Boolean, List<String>> {
        val enabledSet = normalizeRuleIds(enabledIds).toHashSet()
        if (enabledSet.isEmpty()) {
            return false to emptyList()
        }
        val disabled = ALL_RULE_IDS.filter { it !in enabledSet }
        return true to disabled
    }

    fun resolveActiveAlgebraLines(
        enabled: Boolean,
        disabledIds: Collection<String> = emptyList()
    ): List<String> {
        val enabledIds = resolveEnabledIds(enabled, disabledIds)
        if (enabledIds.isEmpty()) return emptyList()
        return enabledIds.mapNotNull { RULE_BY_ID[it]?.rimeAlgebraLine }
    }

    /**
     * Applies [enabled] + [disabledIds] onto a `rime_ice` base `speller/algebra` list:
     * 1. Removes all 28 known typo-correction rules while keeping `erase`, `abbrev`, `v⇄u`, and
     *    any user-defined custom rules intact.
     * 2. Re-injects only the enabled subset (up to 28 rules) right after the `v⇄u` anchor so even
     *    upgrading workspaces whose on-disk `rime_ice.schema.yaml` only contained the classic 12
     *    rules automatically receive all enabled safe extra `fuzz` rules.
     */
    fun applyToFullPinyinBaseAlgebra(
        baseAlgebra: List<String>,
        enabled: Boolean,
        disabledIds: Collection<String> = emptyList()
    ): List<String> {
        if (baseAlgebra.isEmpty()) return baseAlgebra
        val stripped = baseAlgebra.filter { line ->
            normalizeAlgebraLine(line) !in ALL_ALGEBRA_LINES
        }
        val activeLines = resolveActiveAlgebraLines(enabled, disabledIds)
        if (activeLines.isEmpty()) {
            return stripped
        }
        val vuAnchorIdx = stripped.indexOfLast { line ->
            val norm = normalizeAlgebraLine(line)
            norm == "derive/^([jqxy])v/\$1u/" ||
                norm == "derive/^([nl])ue$/\$1ve/" ||
                norm == "derive/^([jqxy])u/\$1v/" ||
                norm == "derive/^([nl])ve$/\$1ue/"
        }
        val insertPos = if (vuAnchorIdx >= 0) vuAnchorIdx + 1 else stripped.size
        val result = ArrayList<String>(stripped.size + activeLines.size)
        result.addAll(stripped.subList(0, insertPos))
        result.addAll(activeLines)
        result.addAll(stripped.subList(insertPos, stripped.size))
        return result
    }

    /**
     * Returns `true` when applying [enabled] + [disabledIds] changes the effective `rime_ice`
     * `speller/algebra` compared to [baseAlgebra] (e.g., rules disabled OR on-disk schema lacks
     * the 16 safe extra `fuzz` rules).
     */
    fun needsFullPinyinAlgebraOverride(
        baseAlgebra: List<String>,
        enabled: Boolean,
        disabledIds: Collection<String> = emptyList()
    ): Boolean {
        if (baseAlgebra.isEmpty()) return false
        val target = applyToFullPinyinBaseAlgebra(baseAlgebra, enabled, disabledIds)
        if (target.size != baseAlgebra.size) return true
        for (i in baseAlgebra.indices) {
            if (normalizeAlgebraLine(baseAlgebra[i]) != normalizeAlgebraLine(target[i])) {
                return true
            }
        }
        return false
    }

    private fun normalizeAlgebraLine(line: String): String =
        line.trim().trim('"', '\'')
}
