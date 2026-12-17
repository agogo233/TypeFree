package com.typefree.ime.ime.engine

/**
 * Pure Kotlin helper for T9 9-key Chinese Pinyin:
 * - Maps `a-z` to ITU E.161 digits `2-9`.
 * - Indexes all ~412 standard Mandarin Pinyin syllables for accurate left-rail syllable filtering.
 * - Formats Rime T9 preedit + candidate spelling hints into clean human-readable Pinyin.
 */
object T9PinyinHelper {

    /** Digits accepted as T9 composing keys (`2`..`9`). */
    fun isT9Digit(ch: Char): Boolean = ch in '2'..'9'

    fun charToT9Digit(ch: Char): Char? = when (ch.lowercaseChar()) {
        'a', 'b', 'c' -> '2'
        'd', 'e', 'f' -> '3'
        'g', 'h', 'i' -> '4'
        'j', 'k', 'l' -> '5'
        'm', 'n', 'o' -> '6'
        'p', 'q', 'r', 's' -> '7'
        't', 'u', 'v' -> '8'
        'w', 'x', 'y', 'z' -> '9'
        else -> null
    }

    fun syllableToDigits(syllable: String): String {
        val sb = StringBuilder(syllable.length)
        for (ch in syllable) {
            val d = charToT9Digit(ch) ?: return ""
            sb.append(d)
        }
        return sb.toString()
    }

    /** Valid single-key Pinyin initials / zero-initial vowels for each T9 digit (omits impossible initials `i`, `u`, `v`). */
    private val SINGLE_KEY_INITIALS: Map<Char, List<String>> = mapOf(
        '2' to listOf("b", "c", "a"),
        '3' to listOf("d", "f", "e"),
        '4' to listOf("g", "h"),
        '5' to listOf("j", "k", "l"),
        '6' to listOf("m", "n", "o"),
        '7' to listOf("s", "q", "p", "r"),
        '8' to listOf("t"),
        '9' to listOf("w", "z", "y", "x")
    )

    /** High-frequency Mandarin syllables prioritized earlier inside the left T9 syllable rail. */
    private val HIGH_FREQ_RANK: Map<String, Int> = listOf(
        "de", "shi", "bu", "wo", "ni", "yi", "le", "zai", "you", "ta", "zhe", "ge", "men", "hao",
        "ren", "zhong", "guo", "wei", "shang", "lai", "shuo", "dao", "yao", "hui", "jiu", "ke", "yi",
        "he", "dou", "ye", "hen", "dao", "qu", "kan", "neng", "xiang", "mei", "hai", "zhi", "na",
        "da", "xiao", "duo", "shao", "dui", "xia", "tian", "jin", "ming", "nian", "yue", "ri", "shi",
        "fen", "dian", "xian", "gong", "zuo", "xue", "xi", "jia", "peng", "you", "shen", "me", "zen",
        "ma", "ba", "ne", "a", "o", "e", "en", "ai", "gei", "ba", "bei", "rang", "cong", "xiang",
        "gen", "bi", "yin", "suo", "dan", "ru", "guo", "huo", "er", "bing", "qie", "ran", "hou",
        "zhi", "qian", "li", "wai", "nei", "dong", "xi", "nan", "bei", "gao", "di", "chang", "duan",
        "xin", "lao", "kuai", "man", "kai", "guan", "fa", "song", "shou", "xie", "du", "ting", "wen",
        "da", "hua", "zi", "ci", "ju", "pin", "yin", "jian", "pan", "shu", "ru", "dian", "nao", "ji",
        "wang", "luo", "ruan", "ying", "che", "lu", "fang", "qian", "shui", "huo", "feng", "yu",
        "qing", "gan", "xin", "si", "yi", "xiang", "jue", "de", "zhi", "dao", "ming", "bai", "qing",
        "chu", "wen", "ti", "ban", "fa", "jie", "jue", "kai", "shi", "wan", "cheng", "ji", "hua",
        "zhun", "bei", "que", "ding", "xuan", "ze", "gai", "bian", "zeng", "jia", "shan", "chu",
        "xiu", "gai", "cha", "zhao", "ce", "shi", "yan", "zheng", "da", "bao", "an", "zhuang",
        "mi", "gao", "gan", "han", "nan", "nv", "lv", "qu", "xu", "ju", "yu", "xue", "jue", "que"
    ).distinct().withIndex().associate { (idx, syl) -> syl to idx }

    /** Complete Mandarin standard Pinyin syllable inventory (including `lv`/`nv`/`lve`/`nve`). */
    internal val ALL_PINYIN_SYLLABLES: List<String> = listOf(
        "a", "ai", "an", "ang", "ao",
        "ba", "bai", "ban", "bang", "bao", "bei", "ben", "beng", "bi", "bian", "biao", "bie", "bin", "bing", "bo", "bu",
        "ca", "cai", "can", "cang", "cao", "ce", "cen", "ceng", "cha", "chai", "chan", "chang", "chao", "che", "chen", "cheng", "chi", "chong", "chou", "chu", "chua", "chuai", "chuan", "chuang", "chui", "chun", "chuo", "ci", "cong", "cou", "cu", "cuan", "cui", "cun", "cuo",
        "da", "dai", "dan", "dang", "dao", "de", "dei", "den", "deng", "di", "dia", "dian", "diao", "die", "ding", "diu", "dong", "dou", "du", "duan", "dui", "dun", "duo",
        "e", "ei", "en", "eng", "er",
        "fa", "fan", "fang", "fei", "fen", "feng", "fiao", "fo", "fou", "fu",
        "ga", "gai", "gan", "gang", "gao", "ge", "gei", "gen", "geng", "gong", "gou", "gu", "gua", "guai", "guan", "guang", "gui", "gun", "guo",
        "ha", "hai", "han", "hang", "hao", "he", "hei", "hen", "heng", "hong", "hou", "hu", "hua", "huai", "huan", "huang", "hui", "hun", "huo",
        "ji", "jia", "jian", "jiang", "jiao", "jie", "jin", "jing", "jiong", "jiu", "ju", "juan", "jue", "jun",
        "ka", "kai", "kan", "kang", "kao", "ke", "kei", "ken", "keng", "kong", "kou", "ku", "kua", "kuai", "kuan", "kuang", "kui", "kun", "kuo",
        "la", "lai", "lan", "lang", "lao", "le", "lei", "leng", "li", "lia", "lian", "liang", "liao", "lie", "lin", "ling", "liu", "lo", "long", "lou", "lu", "luan", "lue", "lun", "luo", "lv", "lve",
        "ma", "mai", "man", "mang", "mao", "me", "mei", "men", "meng", "mi", "mian", "miao", "mie", "min", "ming", "miu", "mo", "mou", "mu",
        "na", "nai", "nan", "nang", "nao", "ne", "nei", "nen", "neng", "ni", "nian", "niang", "niao", "nie", "nin", "ning", "niu", "nong", "nou", "nu", "nuan", "nue", "nun", "nuo", "nv", "nve",
        "o", "ou",
        "pa", "pai", "pan", "pang", "pao", "pei", "pen", "peng", "pi", "pian", "piao", "pie", "pin", "ping", "po", "pou", "pu",
        "qi", "qia", "qian", "qiang", "qiao", "qie", "qin", "qing", "qiong", "qiu", "qu", "quan", "que", "qun",
        "ran", "rang", "rao", "re", "ren", "reng", "ri", "rong", "rou", "ru", "rua", "ruan", "rui", "run", "ruo",
        "sa", "sai", "san", "sang", "sao", "se", "sen", "seng", "sha", "shai", "shan", "shang", "shao", "she", "shei", "shen", "sheng", "shi", "shou", "shu", "shua", "shuai", "shuan", "shuang", "shui", "shun", "shuo", "si", "song", "sou", "su", "suan", "sui", "sun", "suo",
        "ta", "tai", "tan", "tang", "tao", "te", "tei", "teng", "ti", "tian", "tiao", "tie", "ting", "tong", "tou", "tu", "tuan", "tui", "tun", "tuo",
        "wa", "wai", "wan", "wang", "wei", "wen", "weng", "wo", "wu",
        "xi", "xia", "xian", "xiang", "xiao", "xie", "xin", "xing", "xiong", "xiu", "xu", "xuan", "xue", "xun",
        "ya", "yan", "yang", "yao", "ye", "yi", "yin", "ying", "yo", "yong", "you", "yu", "yuan", "yue", "yun",
        "za", "zai", "zan", "zang", "zao", "ze", "zei", "zen", "zeng", "zha", "zhai", "zhan", "zhang", "zhao", "zhe", "zhei", "zhen", "zheng", "zhi", "zhong", "zhou", "zhu", "zhua", "zhuai", "zhuan", "zhuang", "zhui", "zhun", "zhuo", "zi", "zong", "zou", "zu", "zuan", "zui", "zun", "zuo"
    )

    private val DIGITS_TO_SYLLABLES: Map<String, List<String>> by lazy {
        ALL_PINYIN_SYLLABLES
            .groupBy { syllableToDigits(it) }
            .mapValues { (_, list) ->
                list.sortedWith(
                    compareBy<String> { HIGH_FREQ_RANK[it] ?: Int.MAX_VALUE }
                        .thenBy { it }
                )
            }
    }

    private val VALID_INITIAL_DIGITS: Set<Char> by lazy {
        SINGLE_KEY_INITIALS.keys
    }

    /**
     * Returns ordered Pinyin syllables matching a leading prefix of [unlockedDigits] for the left T9 rail.
     *
     * Priority:
     * 1. [preferredLeadingSyllable] (if it matches a valid leading prefix of [unlockedDigits]) so the
     *    top left-rail item matches Rime's primary candidate.
     * 2. Full valid Pinyin syllables from longest prefix (up to 6 digits) down to 2 digits, preferring
     *    splits whose remainder (if any) starts cleanly.
     * 3. Single-letter Pinyin initials / standalone vowels (`a`, `e`, `o`) for the first digit so
     *    abbreviated-pinyin users can also filter by initial.
     */
    fun matchLeadingSyllables(
        unlockedDigits: String,
        preferredLeadingSyllable: String? = null,
        maxResults: Int = 18
    ): List<String> {
        val clean = unlockedDigits.filter { it in '2'..'9' }
        if (clean.isEmpty()) return emptyList()

        val result = LinkedHashSet<String>()

        val preferred = preferredLeadingSyllable?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (preferred != null && preferred.length <= clean.length) {
            val prefDigits = syllableToDigits(preferred)
            if (prefDigits.isNotEmpty() && clean.startsWith(prefDigits)) {
                result.add(preferred)
            }
        }

        val maxLen = minOf(6, clean.length)
        // Collect full multi-char syllables from longest to shortest, prioritizing those that match exact length or leave a valid next digit
        val exactFull = ArrayList<String>()
        val prefixFull = ArrayList<String>()
        for (len in maxLen downTo 2) {
            val sub = clean.substring(0, len)
            val matches = DIGITS_TO_SYLLABLES[sub] ?: continue
            val isExactEnd = (len == clean.length)
            val hasValidRemainder = !isExactEnd && clean[len] in VALID_INITIAL_DIGITS
            for (syl in matches) {
                if (isExactEnd) {
                    exactFull.add(syl)
                } else if (hasValidRemainder) {
                    prefixFull.add(syl)
                }
            }
        }

        for (syl in exactFull) {
            result.add(syl)
            if (result.size >= maxResults) return result.toList()
        }
        for (syl in prefixFull) {
            result.add(syl)
            if (result.size >= maxResults) return result.toList()
        }

        // Fallback single-letter syllables / initials for the first digit
        val firstDigit = clean[0]
        val singles = SINGLE_KEY_INITIALS[firstDigit].orEmpty()
        for (s in singles) {
            result.add(s)
            if (result.size >= maxResults) break
        }
        return result.toList()
    }

    /**
     * Splits Rime's `preedit` (e.g. `"今天8426 74"` or `"ni'426 62"`) into:
     * - `committedHanPrefix`: already selected CJK/non-ASCII prefix inside Rime's active composition
     * - `activeCodeSegment`: remaining ASCII encoding segment (`"8426 74"` / `"ni'426 62"`)
     */
    fun splitRimePreedit(rimePreedit: String): Pair<String, String> {
        if (rimePreedit.isEmpty()) return "" to ""
        var splitIdx = 0
        while (splitIdx < rimePreedit.length) {
            val ch = rimePreedit[splitIdx]
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '2'..'9' || ch == '\'') {
                break
            }
            splitIdx++
        }
        val prefix = rimePreedit.substring(0, splitIdx).trim()
        val tail = rimePreedit.substring(splitIdx).trim()
        return prefix to tail
    }

    /**
     * Formats Rime T9 preedit into readable Pinyin (e.g. `"ni hao"`, `"今天 tian qi"`),
     * combining [pendingCommittedPrefix], any in-composition selected Chinese prefix from [rimePreedit],
     * and the top candidate's spelling hint ([topCandidateComment]).
     */
    fun formatT9Preedit(
        rimePreedit: String,
        topCandidateComment: String,
        pendingCommittedPrefix: String = ""
    ): String {
        val (inCompPrefix, tailCode) = splitRimePreedit(rimePreedit)
        val combinedPrefix = (pendingCommittedPrefix + inCompPrefix).trim()
        val cleanComment = topCandidateComment.trim()

        val tailDisplay = when {
            tailCode.isEmpty() -> ""
            tailCode.none { it in '2'..'9' } -> {
                // Already pure locked pinyin letters (e.g. "ni'hao")
                tailCode
            }
            cleanComment.isNotEmpty() -> {
                // Rime spelling_hints returns canonical pinyin for the matched portion; accurately consume
                // exact, fuzzy-shortened/lengthened, or abbreviated T9 digits so unmatched trailing digits stay aligned.
                val commentSyllables = cleanComment.split(' ').filter { it.isNotBlank() }
                val rawTailCompact = tailCode.replace(" ", "").replace("'", "")
                val consumedLen = consumeMatchedT9TailLength(rawTailCompact, commentSyllables)
                if (consumedLen in 1 until rawTailCompact.length) {
                    val unmatchedTail = rawTailCompact.substring(consumedLen)
                    if (unmatchedTail.all { it in '2'..'9' || it in 'a'..'z' }) {
                        "$cleanComment $unmatchedTail"
                    } else {
                        cleanComment
                    }
                } else {
                    cleanComment
                }
            }
            else -> decodeT9DigitsFallback(tailCode)
        }

        return when {
            combinedPrefix.isNotEmpty() && tailDisplay.isNotEmpty() -> "$combinedPrefix $tailDisplay"
            combinedPrefix.isNotEmpty() -> combinedPrefix
            else -> tailDisplay
        }
    }

    /**
     * Pure-Kotlin fallback decoder used if Rime ever omits `cand->comment` on very long T9
     * compositions: segments spaces/apostrophes and greedily maps `2..9` runs to valid Mandarin
     * Pinyin syllables (or single-key initials) so raw digit strings like `944 98 926...` are
     * never exposed in the preedit bubble.
     */
    internal fun decodeT9DigitsFallback(tailCode: String): String {
        val rawTokens = tailCode.split(' ', '\'').filter { it.isNotBlank() }
        if (rawTokens.isEmpty()) return tailCode
        val decoded = ArrayList<String>(rawTokens.size)
        for (token in rawTokens) {
            if (token.none { it in '2'..'9' }) {
                decoded.add(token)
                continue
            }
            // Split mixed letter/digit sub-runs inside a single token (e.g. "zhi98" -> ["zhi", "98"])
            var cursor = 0
            while (cursor < token.length) {
                val isDigitRun = token[cursor] in '2'..'9'
                var end = cursor + 1
                while (end < token.length && (token[end] in '2'..'9') == isDigitRun) {
                    end++
                }
                val chunk = token.substring(cursor, end)
                if (!isDigitRun) {
                    decoded.add(chunk)
                } else {
                    decodeDigitRunGreedy(chunk, decoded)
                }
                cursor = end
            }
        }
        return decoded.joinToString(" ").ifEmpty { tailCode }
    }

    private fun decodeDigitRunGreedy(digits: String, out: MutableList<String>) {
        if (digits.isEmpty()) return
        val exact = DIGITS_TO_SYLLABLES[digits]?.firstOrNull()
        if (exact != null) {
            out.add(exact)
            return
        }
        var pos = 0
        while (pos < digits.length) {
            val remaining = digits.length - pos
            val maxLen = minOf(6, remaining)
            var matchedSyl: String? = null
            var matchedLen = 0
            // Prefer the longest valid syllable whose remainder (if any) starts with a valid initial digit
            for (len in maxLen downTo 2) {
                val sub = digits.substring(pos, pos + len)
                val syl = DIGITS_TO_SYLLABLES[sub]?.firstOrNull() ?: continue
                val nextPos = pos + len
                if (nextPos == digits.length || digits[nextPos] in VALID_INITIAL_DIGITS) {
                    matchedSyl = syl
                    matchedLen = len
                    break
                }
            }
            if (matchedSyl == null) {
                for (len in maxLen downTo 2) {
                    val sub = digits.substring(pos, pos + len)
                    val syl = DIGITS_TO_SYLLABLES[sub]?.firstOrNull()
                    if (syl != null) {
                        matchedSyl = syl
                        matchedLen = len
                        break
                    }
                }
            }
            if (matchedSyl != null) {
                out.add(matchedSyl)
                pos += matchedLen
            } else {
                val single = SINGLE_KEY_INITIALS[digits[pos]]?.firstOrNull() ?: digits[pos].toString()
                out.add(single)
                pos++
            }
        }
    }

    internal fun consumeMatchedT9TailLength(
        rawTailCompact: String,
        commentSyllables: List<String>
    ): Int {
        if (rawTailCompact.isEmpty() || commentSyllables.isEmpty()) return 0
        var pos = 0
        for ((idx, rawSyl) in commentSyllables.withIndex()) {
            if (pos >= rawTailCompact.length) break
            val syl = rawSyl.lowercase()
            val minRemainingForRest = commentSyllables.size - idx - 1
            val maxAllowedLen = (rawTailCompact.length - pos - minRemainingForRest).coerceAtLeast(1)
            val candidates = buildPossibleT9Representations(syl)
            val matched = candidates.firstOrNull { cand ->
                cand.length <= maxAllowedLen && rawTailCompact.startsWith(cand, startIndex = pos)
            } ?: candidates.firstOrNull { cand ->
                rawTailCompact.startsWith(cand, startIndex = pos)
            }
            if (matched != null) {
                pos += matched.length
            } else {
                // Fallback if a custom dictionary entry has non-standard comment
                pos = (pos + syl.length).coerceAtMost(rawTailCompact.length)
            }
        }
        return pos
    }

    private fun buildPossibleT9Representations(syl: String): List<String> {
        val out = LinkedHashSet<String>()
        // 1. Locked lowercase syllable (e.g. left-rail selected "ni")
        out.add(syl)
        // 2. Exact canonical T9 digits
        val exactDigits = syllableToDigits(syl)
        if (exactDigits.isNotEmpty()) out.add(exactDigits)

        // 3. Fuzzy initial & final variants (covers zh⇄z, ch⇄c, sh⇄s, n⇄l, f⇄h, r⇄l, an⇄ang, en⇄eng, in⇄ing, ian⇄iang, uan⇄uang)
        val initialVariants = LinkedHashSet<String>().apply {
            add(syl)
            when {
                syl.startsWith("zh") -> add("z" + syl.substring(2))
                syl.startsWith("ch") -> add("c" + syl.substring(2))
                syl.startsWith("sh") -> add("s" + syl.substring(2))
                syl.startsWith("z") -> add("zh" + syl.substring(1))
                syl.startsWith("c") -> add("ch" + syl.substring(1))
                syl.startsWith("s") -> add("sh" + syl.substring(1))
            }
            when {
                syl.startsWith("n") -> add("l" + syl.substring(1))
                syl.startsWith("l") -> {
                    add("n" + syl.substring(1))
                    add("r" + syl.substring(1))
                }
                syl.startsWith("r") && syl != "er" -> add("l" + syl.substring(1))
                syl.startsWith("f") -> add("h" + syl.substring(1))
                syl.startsWith("h") -> add("f" + syl.substring(1))
            }
        }
        val allFuzzyForms = LinkedHashSet<String>()
        for (iv in initialVariants) {
            allFuzzyForms.add(iv)
            if (iv.endsWith("ang") || iv.endsWith("eng") || iv.endsWith("ing")) {
                allFuzzyForms.add(iv.dropLast(1))
            } else if (iv.endsWith("an") || iv.endsWith("en") || iv.endsWith("in")) {
                allFuzzyForms.add(iv + "g")
            }
        }
        allFuzzyForms
            .map { syllableToDigits(it) }
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }
            .forEach { out.add(it) }

        // 4. Abbreviated initials (2-digit zh/ch/sh, then 1-digit initial)
        if (syl.startsWith("zh") || syl.startsWith("ch") || syl.startsWith("sh")) {
            val retroDigits = syllableToDigits(syl.substring(0, 2))
            if (retroDigits.isNotEmpty()) out.add(retroDigits)
        }
        charToT9Digit(syl.first())?.let { out.add(it.toString()) }
        return out.toList()
    }
}
