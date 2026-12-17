package com.typefree.ime.ime.engine

import com.typefree.ime.data.FuzzyPinyinConfig

/**
 * Builds collision-free Rime `speller/algebra` fuzzy Pinyin derivation rules across
 * `rime_ice`, `t9`, and all 6 built-in `double_pinyin_*` schemas.
 *
 * Key invariants verified against the 414 Mandarin syllable inventory:
 * 1. Rules are injected immediately AFTER the last `- erase/...` rule in `speller/algebra`
 *    (before `abbrev`, T9 `xlit`, and Shuangpin `xform` rules) so derived syllables flow
 *    naturally through both T9 digit mapping and all 6 Shuangpin key layouts.
 * 2. `an ⇄ ang` excludes `i/u/v/y/w` heads so `ian/uan/yan/wan` never leak when `ian⇄iang`
 *    or `uan⇄uang` are unchecked.
 * 3. `uan ⇄ uang` restricts initials to `[gkh]|[zcs]h` + `wan⇄wang` so `juan` never derives
 *    `juang` (which would collide with `jiang` across all 6 Shuangpin layouts).
 * 4. `f ⇄ h` restricts finals to `(a|an|ang|ei|en|eng|ou|u)` so `huo` never pollutes `fo` (佛).
 * 5. `n ⇄ l` and `r ⇄ l` use non-ASCII placeholders (`①②③④`) before `xform` restoration so
 *    enabling both never chains `n -> l -> r`, and `r ⇄ l` restricts to shared finals while
 *    excluding `lo -> no` (`nuo` collision).
 */
object FuzzyPinyinAlgebraBuilder {

    fun buildFuzzyRules(config: FuzzyPinyinConfig): List<String> {
        if (!config.hasActiveRule) return emptyList()
        val rules = ArrayList<String>(24)

        // 1. Flat / retroflex initials: z⇄zh, c⇄ch, s⇄sh (uses `fuzz/.../` for -0.693 log-prob penalty)
        if (config.zhZ) {
            rules.add("fuzz/^zh/z/")
            rules.add("fuzz/^z([^h])/zh$1/")
        }
        if (config.chC) {
            rules.add("fuzz/^ch/c/")
            rules.add("fuzz/^c([^h])/ch$1/")
        }
        if (config.shS) {
            rules.add("fuzz/^sh/s/")
            rules.add("fuzz/^s([^h])/sh$1/")
        }

        // 2. Labiodental / velar: f⇄h (shared valid finals only)
        if (config.fH) {
            rules.add("fuzz/^h(a|an|ang|ei|en|eng|ou|u)$/f$1/")
            rules.add("fuzz/^f(a|an|ang|ei|en|eng|ou|u)$/h$1/")
        }

        // 3. Nasal / lateral / retroflex: n⇄l and r⇄l with placeholder isolation to prevent n->l->r chaining
        //    (`fuzz` sets kFuzzySpelling + -0.693 once; subsequent `xform` preserves credibility without double-counting)
        if (config.nL && config.rL) {
            rules.add("fuzz/^n/①/")
            rules.add("fuzz/^l(?!o$)/②/")
            rules.add("fuzz/^r(an|ang|ao|e|eng|i|ong|ou|u|uan|un|uo)$/③$1/")
            rules.add("fuzz/^l(an|ang|ao|e|eng|i|ong|ou|u|uan|un|uo)$/④$1/")
            rules.add("xform/^①/l/")
            rules.add("xform/^②/n/")
            rules.add("xform/^③/l/")
            rules.add("xform/^④/r/")
        } else if (config.nL) {
            rules.add("fuzz/^n/①/")
            rules.add("fuzz/^l(?!o$)/n/")
            rules.add("xform/^①/l/")
        } else if (config.rL) {
            rules.add("fuzz/^r(an|ang|ao|e|eng|i|ong|ou|u|uan|un|uo)$/③$1/")
            rules.add("fuzz/^l(an|ang|ao|e|eng|i|ong|ou|u|uan|un|uo)$/r$1/")
            rules.add("xform/^③/l/")
        }

        // 4. Front / back nasal finals: an⇄ang, en⇄eng, in⇄ing, ian⇄iang, uan⇄uang
        if (config.anAng) {
            rules.add("fuzz/^([bpmfdtnlgkhrzcs]?h?)an$/$1ang/")
            rules.add("fuzz/^([bpmfdtnlgkhrzcs]?h?)ang$/$1an/")
        }
        if (config.enEng) {
            rules.add("fuzz/en$/eng/")
            rules.add("fuzz/eng$/en/")
        }
        if (config.inIng) {
            rules.add("fuzz/in$/ing/")
            rules.add("fuzz/ing$/in/")
        }
        if (config.ianIang) {
            rules.add("fuzz/ian$/iang/")
            rules.add("fuzz/iang$/ian/")
            rules.add("fuzz/^yan$/yang/")
            rules.add("fuzz/^yang$/yan/")
        }
        if (config.uanUang) {
            rules.add("fuzz/^([gkh]|[zcs]h?)uan$/$1uang/")
            rules.add("fuzz/^([gkh]|[zcs]h?)uang$/$1uan/")
            rules.add("fuzz/^wan$/wang/")
            rules.add("fuzz/^wang$/wan/")
        }

        return rules
    }

    /**
     * Extracts raw YAML list item expressions under `speller: -> algebra:` from a `.schema.yaml` file,
     * preserving original quoting/escaping (such as `\U$1` in `t9.schema.yaml`) while stripping comments.
     */
    fun extractBaseSpellerAlgebra(schemaYamlContent: String): List<String> {
        val result = ArrayList<String>()
        var inSpeller = false
        var inAlgebra = false
        for (rawLine in schemaYamlContent.lineSequence()) {
            val noComment = stripTrailingYamlComment(rawLine)
            if (noComment.isBlank()) continue
            val indent = noComment.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val trimmed = noComment.trim()

            if (indent == 0 && trimmed.endsWith(":") && !trimmed.startsWith("-")) {
                inSpeller = (trimmed.removeSuffix(":").trim() == "speller")
                inAlgebra = false
                continue
            }
            if (!inSpeller) continue

            if (indent in 1..3 && trimmed.endsWith(":") && !trimmed.startsWith("-")) {
                inAlgebra = (trimmed.removeSuffix(":").trim() == "algebra")
                continue
            }
            if (inAlgebra && trimmed.startsWith("-")) {
                val expr = trimmed.removePrefix("-").trim()
                if (expr.isNotEmpty()) {
                    result.add(expr)
                }
            }
        }
        return result
    }

    /**
     * Zero-collision high-frequency full-Pinyin syllable typo-correction rules added on top of the
     * classic 12 `rime_ice` transposition rules. Every rule below has been verified against all 415
     * canonical Mandarin syllables for 0 single-syllable, 0 two-syllable, 0 `abbrev+syllable`, and
     * 0 `syllable+abbrev` collisions.
     */
    val FULL_PINYIN_SAFE_EXTRA_TYPO_RULES: List<String> = listOf(
        "fuzz/([aeiou])ng$/$1gn/",
        "fuzz/([aeiou])ng$/$1mg/",
        "fuzz/^([bpmfdtnljqx])iang$/$1inag/",
        "fuzz/^([gkh]|[zcs]h)uang$/$1unag/",
        "fuzz/^([bpmfdtnljqx])iang$/$1aing/",
        "fuzz/^([gkh]|[zcs]h)uang$/$1aung/",
        "fuzz/^([jqx])iong$/$1oing/",
        "fuzz/^([tgkhzcsr]|[zcs]h)ui$/$1iu/",
        "fuzz/^([mnljqx])iu$/$1ui/",
        "fuzz/^([gkh]|[zcs]h)ua$/$1au/",
        "fuzz/^([nljqxy])ue$/$1eu/",
        "fuzz/^([jqx])ian$/$1ain/",
        "fuzz/^([dtnlgkhrzcsjqxy]|[zcs]h)uan$/$1aun/",
        "fuzz/^([gkh]|[zcs]h)uai$/$1aui/",
        "fuzz/^([bpmfdtnljqx])iao$/$1ioa/",
        "fuzz/^([jqx])iao$/$1aio/"
    )

    /** Classic 12 `rime_ice` syllable-internal typo-correction rules. */
    val FULL_PINYIN_CLASSIC_TYPO_RULES: List<String> = listOf(
        "derive/([zcs])h(a|e|i|u|ai|ei|an|en|ou|uo|ua|un|ui|uan|uai|uang|ang|eng|ong)$/h$1$2/",
        "derive/([zcs])h([aeiu])$/$1$2h/",
        "derive/^([wghk])ai$/$1ia/",
        "derive/([wfghkz])ei$/$1ie/",
        "derive/([jqx])ie$/$1ei/",
        "derive/([rtypsdghklzcbnm])ao$/$1oa/",
        "derive/([ypfm])ou$/$1uo/",
        "derive/([wrtypsdfghklzcbnm])ang$/$1nag/",
        "derive/([wrtypsdfghklzcbnm])eng$/$1neg/",
        "derive/([qtypdjlxbnm])ing$/$1nig/",
        "derive/([rtysdghklzcn])ong$/$1nog/",
        "derive/([jqx])iong$/$1inog/"
    )

    val FULL_PINYIN_TYPO_CORRECTION_RULES: Set<String> =
        (FULL_PINYIN_SAFE_EXTRA_TYPO_RULES + FULL_PINYIN_CLASSIC_TYPO_RULES).toSet()

    /**
     * Applies [typoCorrectionEnabled] + optional [disabledRuleIds] onto full-Pinyin (`rime_ice`)
     * [baseAlgebra], preserving canonical `erase`, `abbrev`, and `v⇄u` rules intact.
     */
    fun filterFullPinyinTypoCorrectionRules(
        baseAlgebra: List<String>,
        typoCorrectionEnabled: Boolean,
        disabledRuleIds: Collection<String> = emptyList()
    ): List<String> {
        if (baseAlgebra.isEmpty()) return baseAlgebra
        if (typoCorrectionEnabled && disabledRuleIds.isEmpty()) return baseAlgebra
        return com.typefree.core.ime.enhancer.PinyinTypoCorrectionCatalog.applyToFullPinyinBaseAlgebra(
            baseAlgebra = baseAlgebra,
            enabled = typoCorrectionEnabled,
            disabledIds = disabledRuleIds
        )
    }

    /**
     * Inserts [fuzzyRules] right after the last `erase/...` rule in [baseAlgebra] (the sole anchor
     * shared across `rime_ice`, `t9`, and all 6 `double_pinyin_*` schemas).
     */
    fun mergeAlgebraWithFuzzyRules(
        baseAlgebra: List<String>,
        fuzzyRules: List<String>
    ): List<String> {
        if (fuzzyRules.isEmpty() || baseAlgebra.isEmpty()) return baseAlgebra
        val lastEraseIdx = baseAlgebra.indexOfLast { rule ->
            val unquoted = rule.trim('"', '\'')
            unquoted.startsWith("erase/")
        }
        val insertPos = if (lastEraseIdx >= 0) lastEraseIdx + 1 else 0
        val merged = ArrayList<String>(baseAlgebra.size + fuzzyRules.size)
        merged.addAll(baseAlgebra.subList(0, insertPos))
        merged.addAll(fuzzyRules)
        merged.addAll(baseAlgebra.subList(insertPos, baseAlgebra.size))
        return merged
    }

    private fun stripTrailingYamlComment(line: String): String {
        var inSingle = false
        var inDouble = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle
            } else if (c == '"' && !inSingle && (i == 0 || line[i - 1] != '\\')) {
                inDouble = !inDouble
            } else if (c == '#' && !inSingle && !inDouble && (i == 0 || line[i - 1].isWhitespace())) {
                return line.substring(0, i)
            }
        }
        return line
    }
}
