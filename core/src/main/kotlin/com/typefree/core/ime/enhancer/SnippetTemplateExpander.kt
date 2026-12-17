package com.typefree.core.ime.enhancer

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.spi.SystemClockProvider
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Dynamic text expander for `/` quick snippets, `orq`/`ouj` custom date-time overrides & inline snippet candidates.
 *
 * Supported placeholders:
 * - `{{date}}` -> `2026-12-10`
 * - `{{date:PATTERN}}` / `{{time:PATTERN}}` -> custom `DateTimeFormatter` pattern (e.g. `{{date:yyyy/MM/dd}}`, `{{date:MM.dd E}}`)
 * - `{{date_cn}}` -> `2026年12月10日`
 * - `{{time}}` -> `14:30`
 * - `{{datetime}}` -> `2026-12-10 14:30`
 * - `{{weekday}}` -> `星期四`
 * - `{{lunar}}` -> `丙午年冬月初二`
 * - `{{clipboard}}` -> trimmed clipboard text (empty when incognito)
 * - `$|` -> final caret placement marker after commit
 */
object SnippetTemplateExpander {

    const val CURSOR_MARKER = "$|"
    const val CURSOR_PLACEHOLDER = "{{cursor}}"

    private val ISO_DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val CN_DATE_FMT = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)
    private val HM_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    private val YEAR_FMT = DateTimeFormatter.ofPattern("yyyy", Locale.US)
    private val MONTH_FMT = DateTimeFormatter.ofPattern("MM", Locale.US)
    private val DAY_FMT = DateTimeFormatter.ofPattern("dd", Locale.US)
    private val HOUR_FMT = DateTimeFormatter.ofPattern("HH", Locale.US)
    private val MINUTE_FMT = DateTimeFormatter.ofPattern("mm", Locale.US)
    private val SECOND_FMT = DateTimeFormatter.ofPattern("ss", Locale.US)
    private val CUSTOM_DATE_TIME_REGEX = Regex("""\{\{(?:date|time):([^{}]{1,64})\}\}""")
    private val DYNAMIC_DATE_TIME_MARKER_REGEX = Regex("""\{\{(?:date|time|datetime|weekday|lunar)(?:[:_][^{}]*)?\}\}""")
    private val customFormatterCache = ConcurrentHashMap<String, DateTimeFormatter>()

    fun normalizeLineEndings(raw: String): String =
        if (raw.indexOf('\r') < 0) raw else raw.replace("\r\n", "\n").replace("\r", "\n")

    fun hasDynamicDateTimePlaceholder(template: String): Boolean =
        template.contains("{{") && DYNAMIC_DATE_TIME_MARKER_REGEX.containsMatchIn(template)

    private fun resolveCustomFormatter(pattern: String): DateTimeFormatter? {
        val clean = pattern.trim()
        if (clean.isEmpty() || clean.length > 64) return null
        customFormatterCache[clean]?.let { return it }
        val built = runCatching { DateTimeFormatter.ofPattern(clean, Locale.CHINA) }.getOrNull() ?: return null
        if (customFormatterCache.size < 64) {
            customFormatterCache.putIfAbsent(clean, built)
        }
        return built
    }

    data class ExpandedSnippet(
        val text: String,
        val leftPart: String,
        val rightPart: String,
        val hasCursorMarker: Boolean
    ) {
        fun toCommitAction(): CommitAction {
            return if (hasCursorMarker && rightPart.isNotEmpty()) {
                CommitAction.PairedText(left = leftPart, right = rightPart)
            } else {
                CommitAction.PlainText(text = text, fromRimeNative = false)
            }
        }
    }

    @JvmOverloads
    fun expand(
        template: String,
        nowMillis: Long = SystemClockProvider.nowMs(),
        clipboardText: String = "",
        incognito: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault(),
        lastCommittedText: String = "",
        dateOffsetDays: Int = 0
    ): ExpandedSnippet {
        var expanded = template
        if (expanded.contains("{{")) {
            val baseZdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
            val zdt = if (dateOffsetDays != 0) baseZdt.plusDays(dateOffsetDays.toLong()) else baseZdt
            val wdChar = when (zdt.dayOfWeek.value) {
                1 -> "一"
                2 -> "二"
                3 -> "三"
                4 -> "四"
                5 -> "五"
                6 -> "六"
                else -> "日"
            }
            val safeClip = if (incognito) "" else clipboardText.trim()
            val safeLast = if (incognito) "" else lastCommittedText
            val safeClipOrLast = safeClip.ifEmpty { safeLast }
            if (expanded.contains("{{date:") || expanded.contains("{{time:")) {
                expanded = CUSTOM_DATE_TIME_REGEX.replace(expanded) { match ->
                    val pattern = match.groupValues[1]
                    val fmt = resolveCustomFormatter(pattern)
                    if (fmt != null) {
                        runCatching { zdt.format(fmt) }.getOrElse { match.value }
                    } else {
                        match.value
                    }
                }
            }
            if (expanded.contains("{{date}}")) {
                expanded = expanded.replace("{{date}}", zdt.format(ISO_DATE_FMT))
            }
            if (expanded.contains("{{date_cn}}")) {
                expanded = expanded.replace("{{date_cn}}", zdt.format(CN_DATE_FMT))
            }
            if (expanded.contains("{{date_yyyy}}")) {
                expanded = expanded.replace("{{date_yyyy}}", zdt.format(YEAR_FMT))
            }
            if (expanded.contains("{{date_MM}}")) {
                expanded = expanded.replace("{{date_MM}}", zdt.format(MONTH_FMT))
            }
            if (expanded.contains("{{date_dd}}")) {
                expanded = expanded.replace("{{date_dd}}", zdt.format(DAY_FMT))
            }
            if (expanded.contains("{{time}}")) {
                expanded = expanded.replace("{{time}}", zdt.format(HM_FMT))
            }
            if (expanded.contains("{{time_hh}}")) {
                expanded = expanded.replace("{{time_hh}}", zdt.format(HOUR_FMT))
            }
            if (expanded.contains("{{time_mm}}")) {
                expanded = expanded.replace("{{time_mm}}", zdt.format(MINUTE_FMT))
            }
            if (expanded.contains("{{time_ss}}")) {
                expanded = expanded.replace("{{time_ss}}", zdt.format(SECOND_FMT))
            }
            if (expanded.contains("{{datetime}}")) {
                expanded = expanded.replace("{{datetime}}", zdt.format(DATETIME_FMT))
            }
            if (expanded.contains("{{weekday}}")) {
                expanded = expanded.replace("{{weekday}}", "星期$wdChar")
            }
            if (expanded.contains("{{lunar}}")) {
                expanded = expanded.replace("{{lunar}}", ChineseLunarCalendar.formatGanZhiLunar(zdt.toLocalDate()))
            }
            if (expanded.contains("{{clipboard}}")) {
                expanded = expanded.replace("{{clipboard}}", safeClip)
            }
            if (expanded.contains("{{last}}")) {
                expanded = expanded.replace("{{last}}", safeLast)
            }
            if (expanded.contains("{{clipboard_or_last}}")) {
                expanded = expanded.replace("{{clipboard_or_last}}", safeClipOrLast)
            }
        }

        // Normalize CRLF / lone CR from stored phrases or Windows clipboard before splitting `$|`.
        expanded = normalizeLineEndings(expanded)

        val cursorSplit = findFirstCursorMarker(expanded)
        return if (cursorSplit != null) {
            val (idx, markerLen) = cursorSplit
            val left = expanded.substring(0, idx)
            val right = expanded.substring(idx + markerLen)
                .replace(CURSOR_MARKER, "")
                .replace(CURSOR_PLACEHOLDER, "")
            ExpandedSnippet(
                text = left + right,
                leftPart = left,
                rightPart = right,
                hasCursorMarker = true
            )
        } else {
            ExpandedSnippet(
                text = expanded,
                leftPart = expanded,
                rightPart = "",
                hasCursorMarker = false
            )
        }
    }

    private fun findFirstCursorMarker(text: String): Pair<Int, Int>? {
        val dollarIdx = text.indexOf(CURSOR_MARKER)
        val braceIdx = text.indexOf(CURSOR_PLACEHOLDER)
        return when {
            dollarIdx < 0 && braceIdx < 0 -> null
            dollarIdx >= 0 && (braceIdx < 0 || dollarIdx <= braceIdx) -> dollarIdx to CURSOR_MARKER.length
            else -> braceIdx to CURSOR_PLACEHOLDER.length
        }
    }
}
