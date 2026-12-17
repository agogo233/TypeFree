package com.typefree.core.ime.enhancer

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Pure Kotlin helper for:
 * 1. Rich `v` (full pinyin) / `V` (double pinyin) mode:
 *    - Number -> Chinese lowercase / uppercase / RMB financial uppercase / thousand-grouped
 *    - Date (`v2026.12.9` / `v2026-12-09`) -> Gregorian, Chinese numerals, weekday, Lunar calendar
 *    - Active math expressions (`v(125+37)*8`, `v2^10`) via [SafeMathEvaluator]
 * 2. Five-stroke (`u` + `h/s/p/n/z`) lookup for unpronounceable & common characters with pinyin comments.
 */
object VModeAndStrokeHelper {

    private val PURE_NUMBER_REGEX = Regex("^\\d{1,16}(\\.\\d{1,4})?$")
    private val DATE_REGEX = Regex("^(\\d{4})[.\\-/](\\d{1,2})[.\\-/](\\d{1,2})$")
    private val YEAR_MONTH_REGEX = Regex("^(\\d{4})([.\\-/])(\\d{1,2})$")

    private val LOWER_DIGITS = arrayOf("零", "一", "二", "三", "四", "五", "六", "七", "八", "九")
    private val UPPER_DIGITS = arrayOf("零", "壹", "贰", "叁", "肆", "伍", "陆", "柒", "捌", "玖")
    private val LOWER_SMALL_UNITS = arrayOf("", "十", "百", "千")
    private val UPPER_SMALL_UNITS = arrayOf("", "拾", "佰", "仟")
    private val BIG_UNITS = arrayOf("", "万", "亿", "万亿")
    private val YEAR_DIGITS = arrayOf("〇", "一", "二", "三", "四", "五", "六", "七", "八", "九")
    private val CIRCLED_NUMS = arrayOf("⓪", "①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩")

    data class StrokeEntry(
        val stroke: String,
        val charText: String,
        val pinyin: String
    )

    /**
     * Returns true when [rawCode] is an active rich `v` (full pinyin) / `V` (double pinyin)
     * numeric, financial uppercase, date/lunar, or math expression buffer:
     * - `v<digit>...` / `V<digit>...` (e.g. `v1`, `v11`, `v1234.56`, `v10^2`, `v2026.12.9`)
     * - `v=` / `V=` followed by digits, dates, or math expressions (e.g. `v=1234.56`, `v=2026.12.9`)
     * - `v(` / `V(` direct parenthesized math expressions (e.g. `v(125+37)*8`)
     *
     * Letters (`vA..vZ`, `vfh`, `vsx`, `vszq`) remain routed to Rime `symbols_v.yaml` / `symbols_caps_v.yaml`.
     */
    fun isVModeNumericOrExprPrefix(rawCode: String, isDoublePinyin: Boolean): Boolean {
        val prefix = if (isDoublePinyin) 'V' else 'v'
        if (rawCode.length < 2 || rawCode[0] != prefix) return false
        val body = rawCode.substring(1)
        return body[0] in '0'..'9' || body.startsWith("=") || body.startsWith("(")
    }

    /**
     * Returns true when [ch] should be accepted into an active `v` / `V` numeric, date, or math expression buffer.
     */
    fun isVModeAllowedChar(rawCode: String, ch: Char, isDoublePinyin: Boolean): Boolean {
        val prefix = if (isDoublePinyin) 'V' else 'v'
        if (rawCode.isEmpty() || rawCode[0] != prefix) return false
        if (rawCode.length == 1) {
            return ch in '0'..'9' || ch == '=' || ch == '('
        }
        if (!isVModeNumericOrExprPrefix(rawCode, isDoublePinyin)) return false
        return ch in '0'..'9' || ch in ".+-*/%^()"
    }

    /**
     * Evaluates rich `v` / `V` mode candidates (`text` to `comment`), or null if [rawCode] is not a rich `v`/`V` expression.
     */
    fun evaluateVMode(rawCode: String, isDoublePinyin: Boolean): List<Pair<String, String>>? {
        if (!isVModeNumericOrExprPrefix(rawCode, isDoublePinyin)) return null
        val body = rawCode.substring(1).removePrefix("=")
        if (body.isEmpty()) {
            val p = if (isDoublePinyin) "V=" else "v="
            return listOf(
                "${p}1234.56" to "数字/金额大写",
                "${p}(125+37)*8" to "实时计算器",
                "${p}2026.12.9" to "公历/农历转换"
            )
        }

        // 1. Date conversion (`v2026.12.9`, `v2026-12-09`, `v2026/12/9`)
        DATE_REGEX.matchEntire(body)?.let { m ->
            val y = m.groupValues[1].toIntOrNull()
            val mo = m.groupValues[2].toIntOrNull()
            val d = m.groupValues[3].toIntOrNull()
            if (y != null && mo != null && d != null && y in 1900..2100) {
                val parsed = runCatching { LocalDate.of(y, mo, d) }.getOrNull()
                if (parsed != null) {
                    val wdChar = when (parsed.dayOfWeek.value) {
                        1 -> "一"
                        2 -> "二"
                        3 -> "三"
                        4 -> "四"
                        5 -> "五"
                        6 -> "六"
                        else -> "日"
                    }
                    val cnYear = y.toString().map { YEAR_DIGITS[it - '0'] }.joinToString("")
                    val cnMonth = formatTwoDigitCn(mo)
                    val cnDay = formatTwoDigitCn(d)
                    val lunar = ChineseLunarCalendar.formatGanZhiLunar(parsed)
                    return listOf(
                        "${y}年${mo}月${d}日" to "公历",
                        "${cnYear}年${cnMonth}月${cnDay}日" to "中文日期",
                        "星期$wdChar" to "星期",
                        lunar to "农历"
                    )
                }
            }
        }

        // 1.5. Year-Month conversion (`v2026.12`, `'2026.12`, `v2026-12`, `v2026/5`)
        // When separator is `.`, preserves original decimal & RMB uppercase candidates alongside year-month!
        YEAR_MONTH_REGEX.matchEntire(body)?.let { m ->
            val y = m.groupValues[1].toIntOrNull()
            val sep = m.groupValues[2]
            val mo = m.groupValues[3].toIntOrNull()
            if (y != null && mo != null && y in 1900..2100 && mo in 1..12) {
                val cnYear = y.toString().map { YEAR_DIGITS[it - '0'] }.joinToString("")
                val cnMonth = formatTwoDigitCn(mo)
                val out = ArrayList<Pair<String, String>>(7)
                out.add("${y}年${mo}月" to "年月")
                out.add("${cnYear}年${cnMonth}月" to "中文年月")
                if (sep == "." && PURE_NUMBER_REGEX.matches(body)) {
                    toChineseNumber(body, uppercase = false)?.let { out.add(it to "小写数字 · a") }
                    toChineseNumber(body, uppercase = true)?.let { out.add(it to "大写数字 · b") }
                    toRmbUppercase(body)?.let { out.add(it to "金额大写 · c") }
                    formatThousandGrouped(body)?.let { grouped ->
                        if (grouped != body) out.add(grouped to "千分位 · d")
                    }
                } else {
                    SafeMathEvaluator.evaluateFormatted(body)?.let { calcResult ->
                        out.add(calcResult to "计算结果")
                    }
                }
                return out
            }
        }

        // 2. Pure number -> Chinese lowercase, Chinese uppercase, RMB financial uppercase, thousand-grouped (+ circled numeral for 0..10)
        if (PURE_NUMBER_REGEX.matches(body)) {
            val out = ArrayList<Pair<String, String>>(5)
            toChineseNumber(body, uppercase = false)?.let { out.add(it to "小写数字 · a") }
            toChineseNumber(body, uppercase = true)?.let { out.add(it to "大写数字 · b") }
            toRmbUppercase(body)?.let { out.add(it to "金额大写 · c") }
            formatThousandGrouped(body)?.let { grouped ->
                if (grouped != body) out.add(grouped to "千分位 · d")
            }
            val intVal = body.toIntOrNull()
            if (intVal != null && intVal in 0..10 && !body.startsWith("0") || body == "0") {
                val circledIdx = body.toIntOrNull()
                if (circledIdx != null && circledIdx in CIRCLED_NUMS.indices) {
                    out.add(CIRCLED_NUMS[circledIdx] to "圆圈序号 · vszq")
                }
            }
            return out.ifEmpty { null }
        }

        // 3. Active math expression (`v(125+37)*8`, `v2^10`, `v100/4`)
        val result = SafeMathEvaluator.evaluateFormatted(body)
        if (result != null) {
            val prettyExpr = body.replace('*', '×').replace('/', '÷')
            val out = ArrayList<Pair<String, String>>(3)
            out.add(result to "计算结果")
            out.add("$prettyExpr=$result" to "完整算式")
            if (!result.startsWith("-") && PURE_NUMBER_REGEX.matches(result)) {
                toRmbUppercase(result)?.let { out.add(it to "金额大写") }
            }
            return out
        }

        // Incomplete expression still being typed (e.g. `v12+`, `v(12+3`): keep composing cleanly
        return listOf(body to "继续输入算式")
    }

    fun toChineseNumber(numStr: String, uppercase: Boolean): String? {
        if (!PURE_NUMBER_REGEX.matches(numStr)) return null
        val parts = numStr.split('.')
        val intRaw = parts[0].trimStart('0').ifEmpty { "0" }
        if (intRaw.length > 16) return null
        val digits = if (uppercase) UPPER_DIGITS else LOWER_DIGITS
        val smallUnits = if (uppercase) UPPER_SMALL_UNITS else LOWER_SMALL_UNITS
        val intCn = convertIntegerToChinese(intRaw, digits, smallUnits, omitLeadingOneBeforeTen = !uppercase)
        if (parts.size == 1) return intCn
        val frac = parts[1]
        val fracCn = frac.map { digits[it - '0'] }.joinToString("")
        val dotWord = if (uppercase) "点" else "点"
        return "$intCn$dotWord$fracCn"
    }

    fun toRmbUppercase(numStr: String): String? {
        if (!PURE_NUMBER_REGEX.matches(numStr)) return null
        val bd = runCatching { BigDecimal(numStr).setScale(2, RoundingMode.HALF_UP) }.getOrNull() ?: return null
        val plain = bd.toPlainString()
        val parts = plain.split('.')
        val intRaw = parts[0].trimStart('0').ifEmpty { "0" }
        if (intRaw.length > 16) return null
        val frac = parts.getOrElse(1) { "00" }.padEnd(2, '0')
        val jiao = frac[0] - '0'
        val fen = frac[1] - '0'

        if (intRaw == "0" && jiao == 0 && fen == 0) {
            return "零元整"
        }

        val sb = StringBuilder()
        if (intRaw != "0") {
            sb.append(convertIntegerToChinese(intRaw, UPPER_DIGITS, UPPER_SMALL_UNITS, omitLeadingOneBeforeTen = false))
            sb.append("元")
        }
        if (jiao == 0 && fen == 0) {
            sb.append("整")
        } else {
            if (jiao > 0) {
                sb.append(UPPER_DIGITS[jiao]).append("角")
            } else if (intRaw != "0") {
                sb.append("零")
            }
            if (fen > 0) {
                sb.append(UPPER_DIGITS[fen]).append("分")
            } else {
                sb.append("整")
            }
        }
        return sb.toString()
    }

    private fun convertIntegerToChinese(
        intRaw: String,
        digits: Array<String>,
        smallUnits: Array<String>,
        omitLeadingOneBeforeTen: Boolean
    ): String {
        if (intRaw == "0") return digits[0]
        val groups = ArrayList<String>()
        var idx = intRaw.length
        while (idx > 0) {
            val start = (idx - 4).coerceAtLeast(0)
            groups.add(intRaw.substring(start, idx))
            idx = start
        }
        val sb = StringBuilder()
        var needZero = false
        for (g in groups.size - 1 downTo 0) {
            val groupStr = groups[g]
            val groupVal = groupStr.toInt()
            if (groupVal == 0) {
                if (sb.isNotEmpty()) needZero = true
                continue
            }
            if (needZero || (sb.isNotEmpty() && groupStr.length == 4 && groupStr[0] == '0')) {
                sb.append(digits[0])
                needZero = false
            }
            val groupCn = convertFourDigitGroup(
                groupStr = groupStr,
                digits = digits,
                smallUnits = smallUnits,
                omitLeadingOne = omitLeadingOneBeforeTen && sb.isEmpty()
            )
            sb.append(groupCn)
            sb.append(BIG_UNITS[g])
        }
        return sb.toString()
    }

    private fun convertFourDigitGroup(
        groupStr: String,
        digits: Array<String>,
        smallUnits: Array<String>,
        omitLeadingOne: Boolean
    ): String {
        val sb = StringBuilder()
        var zeroPending = false
        val len = groupStr.length
        for (i in 0 until len) {
            val d = groupStr[i] - '0'
            val unitIdx = len - 1 - i
            if (d == 0) {
                if (sb.isNotEmpty()) zeroPending = true
            } else {
                if (zeroPending) {
                    sb.append(digits[0])
                    zeroPending = false
                }
                if (!(omitLeadingOne && d == 1 && unitIdx == 1 && sb.isEmpty())) {
                    sb.append(digits[d])
                }
                sb.append(smallUnits[unitIdx])
            }
        }
        return sb.toString()
    }

    private fun formatTwoDigitCn(n: Int): String {
        return when {
            n < 10 -> LOWER_DIGITS[n]
            n == 10 -> "十"
            n < 20 -> "十${LOWER_DIGITS[n - 10]}"
            n % 10 == 0 -> "${LOWER_DIGITS[n / 10]}十"
            else -> "${LOWER_DIGITS[n / 10]}十${LOWER_DIGITS[n % 10]}"
        }
    }

    private fun formatThousandGrouped(numStr: String): String? {
        val parts = numStr.split('.')
        val intRaw = parts[0]
        if (intRaw.length <= 3) return null
        val sb = StringBuilder()
        val first = intRaw.length % 3
        if (first > 0) {
            sb.append(intRaw.substring(0, first))
        }
        var i = first
        while (i < intRaw.length) {
            if (sb.isNotEmpty()) sb.append(',')
            sb.append(intRaw.substring(i, i + 3))
            i += 3
        }
        if (parts.size > 1) {
            sb.append('.').append(parts[1])
        }
        return sb.toString()
    }

    /**
     * Five-stroke lookup (`h` 横, `s` 竖, `p` 撇, `n` 捺/点, `z` 折) for `u` mode.
     * Matches exact stroke sequences first, then shortest prefix matches.
     */
    fun isStrokeSequence(seq: String): Boolean {
        return seq.length >= 2 && seq.all { it == 'h' || it == 's' || it == 'p' || it == 'n' || it == 'z' }
    }

    const val DEFAULT_STROKE_MAX_RESULTS: Int = 200

    fun lookupStrokeCandidates(
        strokeSeq: String,
        maxResults: Int = DEFAULT_STROKE_MAX_RESULTS
    ): List<Pair<String, String>> {
        if (!isStrokeSequence(strokeSeq)) return emptyList()
        val exact = ArrayList<StrokeEntry>()
        val prefix = ArrayList<StrokeEntry>()
        for (entry in BUILTIN_STROKE_TABLE) {
            if (entry.stroke == strokeSeq) {
                exact.add(entry)
            } else if (entry.stroke.startsWith(strokeSeq)) {
                prefix.add(entry)
            }
        }
        prefix.sortBy { it.stroke.length }
        val seen = HashSet<String>()
        val out = ArrayList<Pair<String, String>>(minOf(maxResults, exact.size + prefix.size))
        for (entry in exact) {
            if (seen.add(entry.charText)) {
                out.add(entry.charText to "${entry.pinyin} · 笔画")
                if (out.size >= maxResults) return out
            }
        }
        for (entry in prefix) {
            if (seen.add(entry.charText)) {
                out.add(entry.charText to "${entry.pinyin} · 笔画")
                if (out.size >= maxResults) return out
            }
        }
        return out
    }

    // Curated five-stroke table (h=横 s=竖 p=撇 n=捺/点 z=折) covering foundational radicals,
    // high-frequency glyphs, and commonly unpronounceable / rare CJK characters.
    private val BUILTIN_STROKE_TABLE: List<StrokeEntry> = listOf(
        // Core basic & 2-5 stroke glyphs
        StrokeEntry("hh", "二", "èr"),
        StrokeEntry("hhh", "三", "sān"),
        StrokeEntry("hs", "十", "shí"),
        StrokeEntry("hsh", "干", "gān"),
        StrokeEntry("hshh", "王", "wáng"),
        StrokeEntry("hshhn", "玉", "yù"),
        StrokeEntry("hhsh", "土", "tǔ"),
        StrokeEntry("hsh", "士", "shì"),
        StrokeEntry("hshs", "廿", "niàn"),
        StrokeEntry("hshsh", "卅", "sà"),
        StrokeEntry("hpn", "大", "dà"),
        StrokeEntry("hhpn", "天", "tiān"),
        StrokeEntry("hpnn", "太", "tài"),
        StrokeEntry("hhpn", "夫", "fū"),
        StrokeEntry("hspn", "木", "mù"),
        StrokeEntry("hspnh", "本", "běn"),
        StrokeEntry("hhspn", "未", "wèi"),
        StrokeEntry("hhspn", "末", "mò"),
        StrokeEntry("hspns", "林", "lín"),
        StrokeEntry("hspnhspnhspn", "森", "sēn"),
        StrokeEntry("hszz", "丁", "dīng"),
        StrokeEntry("hzz", "厂", "chǎng"),
        StrokeEntry("hsz", "七", "qī"),
        StrokeEntry("hzh", "工", "gōng"),
        StrokeEntry("hpn", "丈", "zhàng"),
        StrokeEntry("hpzn", "万", "wàn"),
        StrokeEntry("hsp", "才", "cái"),
        StrokeEntry("hzhp", "牙", "yá"),
        StrokeEntry("hpnh", "戊", "wù"),
        StrokeEntry("hpnhn", "戌", "xū"),
        StrokeEntry("hpnz", "戎", "róng"),
        StrokeEntry("hspn", "寸", "cùn"),
        StrokeEntry("hzhh", "亚", "yà"),
        StrokeEntry("hzp", "飞", "fēi"),
        StrokeEntry("hznh", "马", "mǎ"),
        StrokeEntry("hzhnh", "与", "yǔ"),
        StrokeEntry("hszh", "直", "zhí"),
        StrokeEntry("hszhhszhhszh", "矗", "chù"),
        StrokeEntry("hspnhspnhspn", "森", "sēn"),
        StrokeEntry("hshhhshhhshh", "垚", "yáo"),
        StrokeEntry("hshhhzh", "喆", "zhé"),
        StrokeEntry("hzhpnn", "彧", "yù"),
        StrokeEntry("hsnzh", "尴", "gān"),
        StrokeEntry("hsnzp", "尬", "gà"),
        StrokeEntry("hshzh", "耄", "mào"),
        StrokeEntry("hshzh", "耋", "dié"),
        StrokeEntry("hszhh", "惠", "huì"),
        StrokeEntry("hsnh", "怼", "duì"),
        StrokeEntry("hszh", "挼", "ruó"),
        StrokeEntry("hpnz", "尨", "máng"),
        StrokeEntry("hshn", "卉", "huì"),
        StrokeEntry("hshs", "壵", "zhuàng"),
        // Vertical-start (`s...`)
        StrokeEntry("sh", "上", "shàng"),
        StrokeEntry("shh", "止", "zhǐ"),
        StrokeEntry("shs", "卜", "bǔ"),
        StrokeEntry("szh", "口", "kǒu"),
        StrokeEntry("szhs", "中", "zhōng"),
        StrokeEntry("szhh", "日", "rì"),
        StrokeEntry("szhhh", "目", "mù"),
        StrokeEntry("szhsh", "田", "tián"),
        StrokeEntry("szhs", "申", "shēn"),
        StrokeEntry("szhsh", "甲", "jiǎ"),
        StrokeEntry("szhhsh", "由", "yóu"),
        StrokeEntry("szhz", "四", "sì"),
        StrokeEntry("szpz", "囧", "jiǒng"),
        StrokeEntry("szpnh", "囧", "jiǒng"),
        StrokeEntry("shzhs", "凹", "āo"),
        StrokeEntry("shzhz", "凸", "tū"),
        StrokeEntry("szz", "山", "shān"),
        StrokeEntry("szzsz", "出", "chū"),
        StrokeEntry("spn", "小", "xiǎo"),
        StrokeEntry("spnp", "少", "shǎo"),
        StrokeEntry("szpn", "水", "shuǐ"),
        StrokeEntry("szpnszpnszpn", "淼", "miǎo"),
        StrokeEntry("szhhn", "忐", "tǎn"),
        StrokeEntry("szhnh", "忑", "tè"),
        StrokeEntry("szhzh", "品", "pǐn"),
        StrokeEntry("szhhh", "晶", "jīng"),
        StrokeEntry("szzh", "岂", "qǐ"),
        StrokeEntry("szhp", "叱", "chì"),
        StrokeEntry("snhp", "朤", "lǎng"),
        StrokeEntry("szpzh", "饕", "tāo"),
        StrokeEntry("szzpn", "餮", "tiè"),
        StrokeEntry("spzh", "䲜", "yè"),
        StrokeEntry("shsz", "卡", "kǎ"),
        StrokeEntry("sznz", "北", "běi"),
        // Left-falling-start (`p...`)
        StrokeEntry("pn", "人", "rén"),
        StrokeEntry("pn", "八", "bā"),
        StrokeEntry("pn", "入", "rù"),
        StrokeEntry("pns", "个", "gè"),
        StrokeEntry("pnpn", "从", "cóng"),
        StrokeEntry("pnpnpn", "众", "zhòng"),
        StrokeEntry("pnh", "千", "qiān"),
        StrokeEntry("phsh", "壬", "rén"),
        StrokeEntry("pnhhsh", "金", "jīn"),
        StrokeEntry("pnhhshpnhhsh", "鑫", "xīn"),
        StrokeEntry("phspn", "禾", "hé"),
        StrokeEntry("phhsp", "手", "shǒu"),
        StrokeEntry("phhs", "牛", "niú"),
        StrokeEntry("phhsphhsphhs", "犇", "bēn"),
        StrokeEntry("phszh", "白", "bái"),
        StrokeEntry("phszhh", "自", "zì"),
        StrokeEntry("pzh", "月", "yuè"),
        StrokeEntry("pzhh", "用", "yòng"),
        StrokeEntry("pzpn", "风", "fēng"),
        StrokeEntry("pz", "九", "jiǔ"),
        StrokeEntry("pz", "几", "jǐ"),
        StrokeEntry("ps", "川", "chuān"),
        StrokeEntry("psp", "彳", "chì"),
        StrokeEntry("phhs", "亍", "chù"),
        StrokeEntry("phzh", "毛", "máo"),
        StrokeEntry("phzhphzhphzh", "毳", "cuì"),
        StrokeEntry("pnhh", "生", "shēng"),
        StrokeEntry("pzpn", "凡", "fán"),
        StrokeEntry("pszhh", "鬼", "guǐ"),
        StrokeEntry("pszhhs", "魑", "chī"),
        StrokeEntry("pszhhu", "魅", "mèi"),
        StrokeEntry("pszhhm", "魅", "mèi"),
        StrokeEntry("pszhhz", "魍", "wǎng"),
        StrokeEntry("pszhhl", "魉", "liǎng"),
        StrokeEntry("pzhp", "骉", "biāo"),
        StrokeEntry("pnhp", "猋", "biāo"),
        StrokeEntry("pshn", "歘", "xū"),
        StrokeEntry("phzp", "刍", "chú"),
        StrokeEntry("pznh", "殳", "shū"),
        // Dot/right-falling-start (`n...`)
        StrokeEntry("nh", "主", "zhǔ"),
        StrokeEntry("nhpn", "文", "wén"),
        StrokeEntry("nhpz", "方", "fāng"),
        StrokeEntry("nhzh", "六", "liù"),
        StrokeEntry("nhsz", "门", "mén"),
        StrokeEntry("nppn", "火", "huǒ"),
        StrokeEntry("nppnnppn", "炎", "yán"),
        StrokeEntry("nppnnppnnppn", "焱", "yàn"),
        StrokeEntry("nznn", "心", "xīn"),
        StrokeEntry("nzpn", "必", "bì"),
        StrokeEntry("nn", "冫", "bīng"),
        StrokeEntry("nnh", "氵", "shuǐ"),
        StrokeEntry("nhsp", "广", "guǎng"),
        StrokeEntry("nhsz", "庄", "zhuāng"),
        StrokeEntry("nhph", "立", "lì"),
        StrokeEntry("nhpzh", "龙", "lóng"),
        StrokeEntry("nhpzhnhpzh", "龘", "dá"),
        StrokeEntry("nhszh", "言", "yán"),
        StrokeEntry("nhpnh", "鹿", "lù"),
        StrokeEntry("nhpnhnhpnh", "麤", "cū"),
        StrokeEntry("nhzhp", "翀", "chōng"),
        StrokeEntry("nzhn", "永", "yǒng"),
        StrokeEntry("nhzp", "衣", "yī"),
        StrokeEntry("nhzn", "之", "zhī"),
        StrokeEntry("nhsn", "头", "tóu"),
        // Turning-start (`z...`)
        StrokeEntry("zp", "力", "lì"),
        StrokeEntry("zp", "刀", "dāo"),
        StrokeEntry("zpn", "又", "yòu"),
        StrokeEntry("zpnzpn", "双", "shuāng"),
        StrokeEntry("zpnzpnzpn", "叒", "ruò"),
        StrokeEntry("zph", "女", "nǚ"),
        StrokeEntry("zphzphzph", "姦", "jiān"),
        StrokeEntry("zphsz", "嬲", "niǎo"),
        StrokeEntry("zphzph", "嫐", "nǎo"),
        StrokeEntry("zh", "子", "zǐ"),
        StrokeEntry("zh", "了", "le"),
        StrokeEntry("zhz", "己", "jǐ"),
        StrokeEntry("zhz", "已", "yǐ"),
        StrokeEntry("zhz", "巳", "sì"),
        StrokeEntry("zzh", "也", "yě"),
        StrokeEntry("zzs", "弓", "gōng"),
        StrokeEntry("zzn", "么", "me"),
        StrokeEntry("zhp", "飞", "fēi"),
        StrokeEntry("zhpn", "癸", "guǐ"),
        StrokeEntry("zzp", "孱", "chán"),
        StrokeEntry("zzh", "羼", "chàn"),
        StrokeEntry("zhh", "习", "xí"),
        StrokeEntry("zhhzhh", "羽", "yǔ"),
        StrokeEntry("zsz", "马", "mǎ"),
        StrokeEntry("zszh", "驭", "yù"),
        StrokeEntry("zszzszzsz", "骉", "biāo"),
        StrokeEntry("znh", "民", "mín"),
        StrokeEntry("zhzh", "丑", "chǒu"),
        StrokeEntry("zzhh", "书", "shū"),
        StrokeEntry("zphn", "买", "mǎi")
    )
}
