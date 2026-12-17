package com.typefree.core.ime.enhancer

import java.util.Locale

data class ParsedBatchPhrase(
    val code: String = "",
    val title: String = "",
    val content: String = "",
    val voiceTriggers: String = ""
)

data class PhraseBatchParseReport(
    val items: List<ParsedBatchPhrase> = emptyList(),
    val skippedLines: Int = 0,
    val warnings: List<String> = emptyList()
)

/**
 * Pure-JVM batch import/export codec for user common phrases (snippets).
 *
 * Supported input formats (can be freely mixed in a single paste/file):
 * 1. Sogou / WeChat / Windows INI format: `yx,1=your@email.com` or `yx=your@email.com`,
 *    including Sogou multi-line phrase blocks (`addr,1=\nLine 1\nLine 2` or `addr,1=Line 1\nLine 2`).
 * 2. TypeFree lossless 3-column / 4-column TSV: `/code\tTitle\tContent[\tVoiceTriggers]`,
 *    escaping newlines as `\n`, tabs as `\t`, and backslashes as `\\`.
 * 3. Rime `custom_phrase.txt` / Duoduo 2-column (or 3-column weighted) TSV:
 *    `Content\tcode[\tweight]` or `code\tContent[\tweight]`.
 * 4. Plain text (one phrase per line, `code = ""`).
 *
 * Security & hygiene:
 * - Automatically strips UTF-8 BOM (`\uFEFF`), ignores blank lines and `#` / `;` comments.
 * - Unescapes literal `\n` into real newlines.
 * - Intercepts and skips desktop command lines containing `$ddcmd(` / `$cmd(` so executable
 *   direct-command rules never leak into plain-text phrases.
 * - Caps a single import batch to [MAX_BATCH_ITEMS] (2000) items.
 */
object PhraseBatchCodec {

    const val MAX_BATCH_ITEMS: Int = 2000
    private const val MAX_WARNINGS: Int = 24

    private val INI_HEADER_REGEX = Regex("""^([a-zA-Z][a-zA-Z0-9_-]{0,15})(?:,\d+)?=(.*)$""")
    private val EXPLICIT_SLASH_CODE_REGEX = Regex("""^/[a-zA-Z0-9_-]{1,15}$""")
    private val PURE_LOWER_CODE_REGEX = Regex("""^[a-z]{1,12}$""")
    private val ALNUM_CODE_REGEX = Regex("""^[a-z][a-z0-9_-]{0,14}$""")
    private val VALID_CODE_TOKEN_REGEX = Regex("""^(?:/[a-zA-Z0-9_-]{1,15}|[a-zA-Z][a-zA-Z0-9_-]{0,15})$""")
    private val PURE_INTEGER_REGEX = Regex("""^\d+$""")

    fun parseBatchText(rawText: String): PhraseBatchParseReport {
        if (rawText.isEmpty()) return PhraseBatchParseReport()

        val cleaned = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        val items = ArrayList<ParsedBatchPhrase>()
        val warnings = ArrayList<String>()
        var skippedLines = 0
        var limitWarningEmitted = false

        var activeIniCode: String? = null
        val activeIniLines = ArrayList<String>()

        fun addWarning(msg: String) {
            if (warnings.size < MAX_WARNINGS) {
                warnings.add(msg)
            }
        }

        fun emitItem(item: ParsedBatchPhrase) {
            val cleanContent = item.content
            if (cleanContent.isBlank()) {
                skippedLines++
                return
            }
            if (items.size >= MAX_BATCH_ITEMS) {
                skippedLines++
                if (!limitWarningEmitted) {
                    limitWarningEmitted = true
                    addWarning("已达到单次最多 $MAX_BATCH_ITEMS 条导入上限，超出部分已忽略")
                }
                return
            }
            items.add(item)
        }

        fun flushActiveIni() {
            val code = activeIniCode ?: return
            activeIniCode = null
            if (activeIniLines.isEmpty()) {
                skippedLines++
                return
            }
            val joined = activeIniLines.joinToString("\n")
            activeIniLines.clear()
            if (joined.isBlank()) {
                skippedLines++
                return
            }
            emitItem(
                ParsedBatchPhrase(
                    code = code,
                    title = "",
                    content = joined,
                    voiceTriggers = ""
                )
            )
        }

        val lines = cleaned.split('\n')
        for (index in lines.indices) {
            val lineNo = index + 1
            val rawLine = lines[index].removePrefix("\uFEFF")
            val trimmed = rawLine.trim()

            // Blank lines and `#` / `;` comments terminate any open Sogou multi-line block
            if (trimmed.isEmpty()) {
                flushActiveIni()
                continue
            }
            if (trimmed.startsWith("#") || trimmed.startsWith(";")) {
                flushActiveIni()
                continue
            }

            // Intercept desktop direct-command syntax (`$ddcmd(` / `$cmd(`)
            if (containsDesktopCommandSyntax(rawLine)) {
                flushActiveIni()
                skippedLines++
                addWarning("第 $lineNo 行包含桌面直通命令（\$ddcmd），已跳过纯文本导入")
                continue
            }

            // Tab-separated formats (TypeFree 3/4-column TSV & Rime/Duoduo 2/3-column TSV)
            if (rawLine.contains('\t')) {
                flushActiveIni()
                val parsed = parseTsvLine(rawLine)
                if (parsed != null) {
                    emitItem(parsed)
                } else {
                    skippedLines++
                }
                continue
            }

            // Sogou / WeChat / Windows INI header (`code,pos=value` or `code=value`)
            val iniMatch = INI_HEADER_REGEX.matchEntire(trimmed)
            if (iniMatch != null) {
                flushActiveIni()
                val normCode = normalizeCode(iniMatch.groupValues[1])
                val valuePart = unescapeLiteralEscapes(iniMatch.groupValues[2])
                activeIniCode = normCode
                activeIniLines.clear()
                if (valuePart.isNotEmpty()) {
                    activeIniLines.add(valuePart)
                }
                continue
            }

            // Continuation line belonging to an active Sogou multi-line INI block
            if (activeIniCode != null) {
                activeIniLines.add(unescapeLiteralEscapes(rawLine.trimEnd()))
                continue
            }

            // Format 4: Plain text, one phrase per line
            val plainContent = unescapeLiteralEscapes(trimmed)
            if (plainContent.isNotBlank()) {
                emitItem(
                    ParsedBatchPhrase(
                        code = "",
                        title = "",
                        content = plainContent,
                        voiceTriggers = ""
                    )
                )
            } else {
                skippedLines++
            }
        }

        flushActiveIni()

        return PhraseBatchParseReport(
            items = items,
            skippedLines = skippedLines,
            warnings = warnings
        )
    }

    /**
     * Exports phrases in TypeFree lossless 3/4-column TSV format (`/code\ttitle\tcontent[\tvoiceTriggers]`).
     * Re-importing the output via [parseBatchText] restores code, title, multiline content, and voiceTriggers.
     */
    fun exportBatchText(items: List<ParsedBatchPhrase>): String {
        if (items.isEmpty()) return ""
        val sb = StringBuilder(items.size * 48)
        for (item in items) {
            if (item.content.isBlank()) continue
            val normCode = normalizeCode(item.code)
            val codeCol = if (normCode.isNotEmpty()) "/$normCode" else ""
            val titleCol = escapeTsvField(item.title.trim())
            val contentCol = escapeTsvField(item.content)
            val triggersCol = escapeTsvField(item.voiceTriggers.trim())
            sb.append(codeCol).append('\t')
                .append(titleCol).append('\t')
                .append(contentCol)
            if (triggersCol.isNotEmpty()) {
                sb.append('\t').append(triggersCol)
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    internal fun normalizeCode(rawCode: String): String {
        val stripped = rawCode.trim().trimStart('/', ';', '；').lowercase(Locale.ROOT)
        if (stripped.isEmpty()) return ""
        val sb = StringBuilder(stripped.length.coerceAtMost(16))
        for (ch in stripped) {
            if (ch in 'a'..'z' || ch in '0'..'9' || ch == '_' || ch == '-') {
                sb.append(ch)
                if (sb.length >= 16) break
            }
        }
        return sb.toString()
    }

    private fun containsDesktopCommandSyntax(line: String): Boolean {
        return line.contains("\$ddcmd(", ignoreCase = true) ||
            line.contains("\$cmd(", ignoreCase = true)
    }

    private fun parseTsvLine(rawLine: String): ParsedBatchPhrase? {
        val cols = rawLine.split('\t')
        if (cols.size < 2) return null

        // 4+ columns: TypeFree 4-column TSV (`/code\ttitle\tcontent\tvoiceTriggers`)
        if (cols.size >= 4) {
            val c0 = cols[0].trim()
            val c1 = cols[1]
            val c2 = cols[2]
            val c3 = cols[3]
            if ((c0.isEmpty() || VALID_CODE_TOKEN_REGEX.matches(c0)) && c2.isNotBlank()) {
                return ParsedBatchPhrase(
                    code = normalizeCode(c0),
                    title = unescapeLiteralEscapes(c1).trim(),
                    content = unescapeLiteralEscapes(c2),
                    voiceTriggers = unescapeLiteralEscapes(c3).trim()
                )
            }
        }

        // 3 columns: disambiguate TypeFree 3-col TSV vs Rime 3-col weighted TSV (`content\tcode\tweight`)
        if (cols.size >= 3) {
            val c0 = cols[0]
            val c1 = cols[1]
            val c2 = cols[2]
            val c0Trim = c0.trim()
            val c1Trim = c1.trim()
            val c2Trim = c2.trim()

            // Trailing empty 3rd column (e.g. `短语\tbm\t`) -> treat as 2-column Rime/Duoduo TSV
            if (c2Trim.isEmpty()) {
                return parseTwoColumnTsv(c0, c1)
            }

            // Explicit TypeFree prefix (`/code\ttitle\tcontent`) or empty code column (`\ttitle\tcontent`)
            if (c0Trim.isEmpty() || EXPLICIT_SLASH_CODE_REGEX.matches(c0Trim)) {
                return ParsedBatchPhrase(
                    code = normalizeCode(c0Trim),
                    title = unescapeLiteralEscapes(c1).trim(),
                    content = unescapeLiteralEscapes(c2),
                    voiceTriggers = ""
                )
            }

            // Rime `custom_phrase.txt` 3-column weighted format (`content\tcode\t100` or `code\tcontent\t100`)
            if (PURE_INTEGER_REGEX.matches(c2Trim)) {
                val c0IsCode = isLikelyShortCode(c0Trim)
                val c1IsCode = isLikelyShortCode(c1Trim)
                if (c0IsCode || c1IsCode) {
                    return parseTwoColumnTsv(c0, c1)
                }
            }

            // TypeFree 3-column TSV with bare code (`code\ttitle\tcontent`)
            if (VALID_CODE_TOKEN_REGEX.matches(c0Trim)) {
                return ParsedBatchPhrase(
                    code = normalizeCode(c0Trim),
                    title = unescapeLiteralEscapes(c1).trim(),
                    content = unescapeLiteralEscapes(c2),
                    voiceTriggers = ""
                )
            }

            // Fallback: preserve full content rather than dropping non-standard tab-containing text
            val fallback = unescapeLiteralEscapes(rawLine.trim())
            return if (fallback.isNotBlank()) {
                ParsedBatchPhrase(code = "", title = "", content = fallback, voiceTriggers = "")
            } else {
                null
            }
        }

        return parseTwoColumnTsv(cols[0], cols[1])
    }

    private fun parseTwoColumnTsv(rawA: String, rawB: String): ParsedBatchPhrase? {
        val aTrim = rawA.trim()
        val bTrim = rawB.trim()
        if (aTrim.isEmpty() && bTrim.isEmpty()) return null
        if (aTrim.isEmpty()) {
            return ParsedBatchPhrase(code = "", title = "", content = unescapeLiteralEscapes(rawB))
        }
        if (bTrim.isEmpty()) {
            return ParsedBatchPhrase(code = "", title = "", content = unescapeLiteralEscapes(rawA))
        }

        val aSlash = EXPLICIT_SLASH_CODE_REGEX.matches(aTrim)
        val bSlash = EXPLICIT_SLASH_CODE_REGEX.matches(bTrim)
        if (aSlash && !bSlash) {
            return ParsedBatchPhrase(code = normalizeCode(aTrim), content = unescapeLiteralEscapes(rawB))
        }
        if (bSlash && !aSlash) {
            return ParsedBatchPhrase(code = normalizeCode(bTrim), content = unescapeLiteralEscapes(rawA))
        }

        val aPureLower = PURE_LOWER_CODE_REGEX.matches(aTrim)
        val bPureLower = PURE_LOWER_CODE_REGEX.matches(bTrim)
        if (aPureLower && bPureLower) {
            // Rime convention when both columns are pure lowercase ASCII: col 1 = content, col 2 = code
            return ParsedBatchPhrase(code = bTrim, content = unescapeLiteralEscapes(rawA))
        }
        if (aPureLower && !bPureLower) {
            return ParsedBatchPhrase(code = aTrim, content = unescapeLiteralEscapes(rawB))
        }
        if (bPureLower && !aPureLower) {
            return ParsedBatchPhrase(code = bTrim, content = unescapeLiteralEscapes(rawA))
        }

        val aAlnum = ALNUM_CODE_REGEX.matches(aTrim)
        val bAlnum = ALNUM_CODE_REGEX.matches(bTrim)
        if (aAlnum && !bAlnum) {
            return ParsedBatchPhrase(code = aTrim, content = unescapeLiteralEscapes(rawB))
        }
        if (bAlnum && !aAlnum) {
            return ParsedBatchPhrase(code = bTrim, content = unescapeLiteralEscapes(rawA))
        }
        if (aAlnum && bAlnum) {
            // Both are alnum code-like: follow Rime convention (col 1 = content, col 2 = code)
            return ParsedBatchPhrase(code = bTrim, content = unescapeLiteralEscapes(rawA))
        }

        // Neither column looks like a short code: treat col 1 as title and col 2 as content
        return ParsedBatchPhrase(
            code = "",
            title = unescapeLiteralEscapes(aTrim),
            content = unescapeLiteralEscapes(rawB)
        )
    }

    private fun isLikelyShortCode(token: String): Boolean {
        return EXPLICIT_SLASH_CODE_REGEX.matches(token) ||
            PURE_LOWER_CODE_REGEX.matches(token) ||
            ALNUM_CODE_REGEX.matches(token)
    }

    private fun escapeTsvField(raw: String): String {
        if (raw.isEmpty()) return ""
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n")
        val sb = StringBuilder(normalized.length + 8)
        for (ch in normalized) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescapeLiteralEscapes(raw: String): String {
        if (!raw.contains('\\')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    '\\' -> {
                        sb.append('\\')
                        i += 2
                        continue
                    }
                    'n' -> {
                        sb.append('\n')
                        i += 2
                        continue
                    }
                    't' -> {
                        sb.append('\t')
                        i += 2
                        continue
                    }
                    'r' -> {
                        i += 2
                        continue
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }
}
