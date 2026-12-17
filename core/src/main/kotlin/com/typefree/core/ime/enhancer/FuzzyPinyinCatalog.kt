package com.typefree.core.ime.enhancer

/**
 * Canonical Fuzzy Pinyin (模糊音) rule catalog shared across `MacRimeWorkspaceManager`,
 * `MacImeRuntimeController`, macOS SwiftUI, and Windows WPF.
 */
object FuzzyPinyinCatalog {

    data class FuzzyRule(
        val id: String,
        val label: String,
        val group: String, // "INITIAL" | "FINAL"
        val rimeDeriveLines: List<String>
    )

    val ALL_RULES: List<FuzzyRule> = listOf(
        // Initials (声母模糊)
        FuzzyRule(
            id = "z_zh",
            label = "z = zh",
            group = "INITIAL",
            rimeDeriveLines = listOf(
                "derive/^zh/z/",
                "derive/^z([^h])/zh$1/"
            )
        ),
        FuzzyRule(
            id = "c_ch",
            label = "c = ch",
            group = "INITIAL",
            rimeDeriveLines = listOf(
                "derive/^ch/c/",
                "derive/^c([^h])/ch$1/"
            )
        ),
        FuzzyRule(
            id = "s_sh",
            label = "s = sh",
            group = "INITIAL",
            rimeDeriveLines = listOf(
                "derive/^sh/s/",
                "derive/^s([^h])/sh$1/"
            )
        ),
        FuzzyRule(
            id = "l_n",
            label = "l = n",
            group = "INITIAL",
            rimeDeriveLines = listOf(
                "derive/^l/n/",
                "derive/^n/l/"
            )
        ),
        FuzzyRule(
            id = "f_h",
            label = "f = h",
            group = "INITIAL",
            rimeDeriveLines = listOf(
                "derive/^f/h/",
                "derive/^h/f/"
            )
        ),
        FuzzyRule(
            id = "r_l",
            label = "r = l",
            group = "INITIAL",
            rimeDeriveLines = listOf(
                "derive/^r/l/",
                "derive/^l/r/"
            )
        ),
        FuzzyRule(
            id = "k_g",
            label = "k = g",
            group = "INITIAL",
            rimeDeriveLines = listOf(
                "derive/^k/g/",
                "derive/^g/k/"
            )
        ),
        // Finals (韵母模糊)
        FuzzyRule(
            id = "an_ang",
            label = "an = ang",
            group = "FINAL",
            rimeDeriveLines = listOf(
                "derive/([^iu])an$/$1ang/",
                "derive/([^iu])ang$/$1an/",
                "derive/^an$/ang/",
                "derive/^ang$/an/"
            )
        ),
        FuzzyRule(
            id = "en_eng",
            label = "en = eng",
            group = "FINAL",
            rimeDeriveLines = listOf(
                "derive/en$/eng/",
                "derive/eng$/en/"
            )
        ),
        FuzzyRule(
            id = "in_ing",
            label = "in = ing",
            group = "FINAL",
            rimeDeriveLines = listOf(
                "derive/in$/ing/",
                "derive/ing$/in/"
            )
        ),
        FuzzyRule(
            id = "ian_iang",
            label = "ian = iang",
            group = "FINAL",
            rimeDeriveLines = listOf(
                "derive/ian$/iang/",
                "derive/iang$/ian/"
            )
        ),
        FuzzyRule(
            id = "uan_uang",
            label = "uan = uang",
            group = "FINAL",
            rimeDeriveLines = listOf(
                "derive/uan$/uang/",
                "derive/uang$/uan/"
            )
        )
    )

    private val RULE_BY_ID: Map<String, FuzzyRule> = ALL_RULES.associateBy { it.id }

    fun normalizeIds(ids: Collection<String>): List<String> {
        if (ids.isEmpty()) return emptyList()
        val requested = ids.map { it.trim().lowercase() }.toHashSet()
        return ALL_RULES.mapNotNull { rule -> if (rule.id in requested) rule.id else null }
    }

    fun resolveDeriveLines(enabledIds: Collection<String>): List<String> {
        val norm = normalizeIds(enabledIds)
        if (norm.isEmpty()) return emptyList()
        val out = ArrayList<String>(norm.size * 2)
        for (id in norm) {
            RULE_BY_ID[id]?.let { out.addAll(it.rimeDeriveLines) }
        }
        return out
    }
}
