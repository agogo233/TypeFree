package com.typefree.core.ai

import com.typefree.core.ime.enhancer.CjkLatinSpacer
import java.util.Locale

/**
 * User-controlled, 100% deterministic post-processing typography switches for voice & AI text output.
 * All switches default to `false` so baseline behavior remains unchanged unless explicitly enabled.
 */
data class MicroTypographyConfig(
    val imDropSingleSentencePeriod: Boolean = false,
    val cjkLatinAutoSpace: Boolean = false,
    val preferArabicNumerals: Boolean = false,
    val adaptiveBulletLineBreaks: Boolean = false
) {
    val hasAnyActiveRule: Boolean
        get() = imDropSingleSentencePeriod ||
            cjkLatinAutoSpace ||
            preferArabicNumerals ||
            adaptiveBulletLineBreaks
}

enum class HostTypographyProfile {
    IM_CHAT,
    MARKDOWN_DOC,
    FORMAL_MAIL_OR_DOC,
    GENERIC
}

/**
 * Deterministic, zero-hallucination micro-typography post-processor shared across Android, macOS, and Windows.
 */
object MicroTypographyFormatter {

    private const val MAX_IM_SINGLE_SENTENCE_LEN = 46

    private val IM_KEYWORDS = listOf(
        "com.tencent.mm",
        "xinwechat",
        "weixin",
        "wechat",
        "mobileqq",
        "com.tencent.qq",
        "qq.exe",
        "tim",
        "feishu",
        "lark",
        "wework",
        "wxwork",
        "dingtalk",
        "rimet",
        "aliding",
        "telegram",
        "whatsapp",
        "slack",
        "discord",
        "line.android",
        "orca"
    )

    private val MARKDOWN_KEYWORDS = listOf(
        "obsidian",
        "notion",
        "joplin",
        "typora",
        "logseq",
        "bear",
        "craft",
        "marktext",
        "ulysses",
        "vscode",
        "code.exe",
        "cursor",
        "zed"
    )

    private val FORMAL_MAIL_DOC_KEYWORDS = listOf(
        "mail",
        "gmail",
        "com.google.android.gm",
        "outlook",
        "thunderbird",
        "spark",
        "protonmail",
        "wps",
        "winword",
        "microsoft.word",
        "pages",
        "docs.google"
    )

    // Protected Chinese fixed words starting with number characters that must NEVER be converted to digits.
    private val PROTECTED_CN_NUMBER_WORDS = setOf(
        "一起", "一样", "一下", "一直", "一般", "一定", "一会儿", "一旦", "一律", "一并",
        "一致", "一带", "一面", "一边", "一再", "一向", "一味", "一概", "一贯", "一流",
        "一晃", "一举", "一齐", "一气", "一审", "二审", "三思", "三番五次", "四处", "五花八门",
        "七嘴八舌", "八成", "九牛一毛", "十分", "十足", "十全十美", "百忙", "千篇一律", "万一", "万分"
    )

    // Quantifiers / units where preceding spoken Chinese numerals naturally convert to Arabic numerals.
    private val QUANTIFIER_SUFFIX_REGEX = Regex(
        """(?<![一二两三四五六七八九十百千万零第])([一二两三四五六七八九十百千零]{1,6})(个|位|条|项|点|份|篇|页|行|字|次|遍|轮|天|日|周|星期|礼拜|个月|年|小时|钟头|分钟|秒|块|元|万|千|百|折|倍|成|层|楼|号|间|套|台|部|辆|张|封|家|人|名)"""
    )

    private val PERCENT_CN_REGEX = Regex(
        """百分之([一二三四五六七八九十百零]{1,5}(?:点[一二三四五六七八九零]+)?)"""
    )

    // Inline multi-point markers such as "1、... 2、..." or "1. ... 2. ..." on a single paragraph.
    private val INLINE_NUMERIC_BULLET_REGEX = Regex(
        """([。；;！!？?]\s*|\s{2,})(?=(?:[1-9]\s*[、.)）]))"""
    )

    private val INLINE_CN_ORDINAL_BULLET_REGEX = Regex(
        """([，,。；;]\s*)(?=(?:第[二三四五六七八九十]+[，,、：:]|[二三四五六七八九十]+是))"""
    )

    fun resolveHostProfile(targetPackageOrBundleId: String): HostTypographyProfile {
        val clean = targetPackageOrBundleId.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return HostTypographyProfile.GENERIC
        return when {
            FORMAL_MAIL_DOC_KEYWORDS.any { clean.contains(it) } -> HostTypographyProfile.FORMAL_MAIL_OR_DOC
            MARKDOWN_KEYWORDS.any { clean.contains(it) } -> HostTypographyProfile.MARKDOWN_DOC
            IM_KEYWORDS.any { clean.contains(it) } -> HostTypographyProfile.IM_CHAT
            else -> HostTypographyProfile.GENERIC
        }
    }

    fun format(
        text: String,
        config: MicroTypographyConfig,
        targetPackageOrBundleId: String = "",
        surroundingBeforeChar: Char? = null
    ): String {
        if (text.isEmpty() || !config.hasAnyActiveRule) return text
        val profile = resolveHostProfile(targetPackageOrBundleId)
        var out = text

        if (config.preferArabicNumerals) {
            out = applyArabicNumeralPreference(out)
        }

        if (config.adaptiveBulletLineBreaks) {
            out = applyAdaptiveBulletLineBreaks(out, profile)
        }

        if (config.cjkLatinAutoSpace) {
            out = applyCjkLatinSpacingMultiline(out, surroundingBeforeChar)
        }

        if (config.imDropSingleSentencePeriod && profile == HostTypographyProfile.IM_CHAT) {
            out = dropImSingleSentenceTrailingPeriod(out)
        }

        return out
    }

    internal fun dropImSingleSentenceTrailingPeriod(text: String): String {
        val trimmedEnd = text.trimEnd()
        if (trimmedEnd.isEmpty() || trimmedEnd.contains('\n')) return text
        if (!trimmedEnd.endsWith("。")) return text
        val body = trimmedEnd.dropLast(1)
        if (body.isEmpty() || body.length > MAX_IM_SINGLE_SENTENCE_LEN) return text
        // Only drop when there is no internal sentence boundary (single short IM sentence).
        val hasInternalSentenceBreak = body.any { ch ->
            ch == '。' || ch == '！' || ch == '!' || ch == '？' || ch == '?' || ch == '；' || ch == ';'
        }
        if (hasInternalSentenceBreak) return text
        return body
    }

    internal fun applyCjkLatinSpacingMultiline(text: String, surroundingBeforeChar: Char?): String {
        if (text.isEmpty()) return text
        // Skip fenced code blocks untouched
        if (text.contains("```")) {
            val segments = text.split("```")
            val sb = StringBuilder(text.length + 16)
            segments.forEachIndexed { idx, seg ->
                if (idx > 0) sb.append("```")
                if (idx % 2 == 1) {
                    sb.append(seg)
                } else {
                    val prev = if (idx == 0) surroundingBeforeChar else null
                    sb.append(spacePlainMultiline(seg, prev))
                }
            }
            return sb.toString()
        }
        return spacePlainMultiline(text, surroundingBeforeChar)
    }

    private fun spacePlainMultiline(text: String, surroundingBeforeChar: Char?): String {
        val lines = text.split('\n')
        return lines.mapIndexed { idx, line ->
            val prev = if (idx == 0) surroundingBeforeChar else null
            CjkLatinSpacer.applyAutoSpacing(prev, line)
        }.joinToString("\n")
    }

    internal fun applyAdaptiveBulletLineBreaks(text: String, profile: HostTypographyProfile): String {
        if (text.contains('\n') || text.length < 24) return text

        // Case 1: Inline numbered points ("... 1、xxx；2、yyy；3、zzz" or "1. xxx 2. yyy")
        val hasPoint1 = Regex("""(?:^|[：:\s])1\s*[、.)）]""").containsMatchIn(text)
        val hasPoint2 = Regex("""[。；;!！?？\s]2\s*[、.)）]""").containsMatchIn(text)
        if (hasPoint1 && hasPoint2) {
            var formatted = text.replaceFirst(Regex("""([：:])\s*(?=1\s*[、.)）])"""), "$1\n")
            formatted = formatted.replace(INLINE_NUMERIC_BULLET_REGEX) { mr ->
                val punct = mr.groupValues[1].trim()
                val kept = if (punct == "。" || punct == "；" || punct == ";") "" else punct
                "$kept\n"
            }
            if (profile == HostTypographyProfile.MARKDOWN_DOC) {
                formatted = formatted.lines().joinToString("\n") { line ->
                    line.replaceFirst(Regex("""^(\d+)\s*[、)）]\s*"""), "$1. ")
                }
            }
            return formatted
        }

        // Case 2: Inline Chinese ordinal points ("第一，xxx；第二，yyy")
        val hasOrd1 = text.contains("第一，") || text.contains("第一、") || text.contains("一是")
        val hasOrd2 = text.contains("第二，") || text.contains("第二、") || text.contains("二是")
        if (hasOrd1 && hasOrd2) {
            var formatted = text
                .replaceFirst(Regex("""([：:])\s*(?=(?:第一[，,、：:]|一是))"""), "$1\n")
                .replace(INLINE_CN_ORDINAL_BULLET_REGEX, "\n")
            if (profile == HostTypographyProfile.MARKDOWN_DOC) {
                formatted = formatted.lines().mapIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (idx > 0 || trimmed.startsWith("第一") || trimmed.startsWith("一是")) {
                        if (Regex("""^(?:第[一二三四五六七八九十]+[，,、：:]|[一二三四五六七八九十]+是)""").containsMatchIn(trimmed)) {
                            "- $trimmed"
                        } else {
                            line
                        }
                    } else {
                        line
                    }
                }.joinToString("\n")
            }
            return formatted
        }

        return text
    }

    internal fun applyArabicNumeralPreference(text: String): String {
        var out = PERCENT_CN_REGEX.replace(text) { mr ->
            val rawNum = mr.groupValues[1]
            val parts = rawNum.split('点', limit = 2)
            val intVal = parseSimpleChineseInteger(parts[0]) ?: return@replace mr.value
            if (parts.size == 2) {
                val fracDigits = parts[1].mapNotNull(::cnDigitValue).joinToString("")
                if (fracDigits.isEmpty()) "$intVal%" else "$intVal.$fracDigits%"
            } else {
                "$intVal%"
            }
        }

        val afterPercent = out
        out = QUANTIFIER_SUFFIX_REGEX.replace(afterPercent) { mr ->
            val fullMatch = mr.value
            if (PROTECTED_CN_NUMBER_WORDS.any { fullMatch.startsWith(it) }) {
                return@replace fullMatch
            }
            val cnNum = mr.groupValues[1]
            val unit = mr.groupValues[2]
            // Guard against idioms / fixed expressions like "一般", "一定", "十分", "万分"
            val startIdx = mr.range.first
            val windowEnd = (mr.range.last + 3).coerceAtMost(afterPercent.length)
            val lookahead = afterPercent.substring(startIdx, windowEnd)
            if (PROTECTED_CN_NUMBER_WORDS.any { lookahead.startsWith(it) }) {
                return@replace fullMatch
            }
            // Do not turn single "一" + "点" ("一点小事" / "快一点") into "1点" unless followed by time ("一点半"/"一点钟"/"一点整")
            if (cnNum == "一" && unit == "点") {
                val afterIdx = mr.range.last + 1
                val nextCh = afterPercent.getOrNull(afterIdx)
                if (nextCh != '半' && nextCh != '钟' && nextCh != '整' && nextCh !in listOf('十', '一', '二', '三', '四', '五')) {
                    return@replace fullMatch
                }
            }
            val parsed = parseSimpleChineseInteger(cnNum) ?: return@replace fullMatch
            "$parsed$unit"
        }
        return out
    }

    private fun cnDigitValue(ch: Char): Int? = when (ch) {
        '零', '〇' -> 0
        '一' -> 1
        '二', '两' -> 2
        '三' -> 3
        '四' -> 4
        '五' -> 5
        '六' -> 6
        '七' -> 7
        '八' -> 8
        '九' -> 9
        else -> null
    }

    internal fun parseSimpleChineseInteger(cn: String): Long? {
        if (cn.isEmpty()) return null
        if (cn.all { cnDigitValue(it) != null } && cn.length >= 2) {
            // Year/digit sequence like "二零二六" -> 2026
            var acc = 0L
            for (ch in cn) {
                acc = acc * 10 + (cnDigitValue(ch) ?: return null)
            }
            return acc
        }
        var total = 0L
        var current = 0L
        var hasAny = false
        for (ch in cn) {
            val digit = cnDigitValue(ch)
            if (digit != null) {
                current = digit.toLong()
                hasAny = true
            } else {
                val mult = when (ch) {
                    '十' -> 10L
                    '百' -> 100L
                    '千' -> 1000L
                    '万' -> 10000L
                    else -> return null
                }
                hasAny = true
                if (mult == 10000L) {
                    total = (total + (if (current == 0L) 1L else current)) * 10000L
                    current = 0L
                } else {
                    val base = if (current == 0L && ch == '十') 1L else current
                    if (base == 0L) return null
                    total += base * mult
                    current = 0L
                }
            }
        }
        return if (hasAny) total + current else null
    }
}
