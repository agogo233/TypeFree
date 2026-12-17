package com.typefree.core.ime.enhancer

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.EnhancedCandidate
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.spi.SystemClockProvider
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.StandardCharsets
import java.text.BreakIterator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.pow

/**
 * End-to-end UTF-8 4-byte supplementary character (`CJK Ext B~I`, e.g. `𩽾` U+29F7E) utilities:
 * - Standard UTF-8 `ByteArray` codec for JNI boundary safety (never Modified UTF-8).
 * - Code-point & grapheme-cluster aware visible character counting (`codePointCount` + `BreakIterator`).
 */
object Utf8Safety {

    fun toStandardUtf8Bytes(text: String): ByteArray = text.toByteArray(StandardCharsets.UTF_8)

    fun fromStandardUtf8Bytes(bytes: ByteArray): String = String(bytes, StandardCharsets.UTF_8)

    /**
     * Counts visible characters accurately across CJK Extension B~I surrogate pairs (`𩽾` = 1)
     * and ZWJ / skin-tone Emoji sequences (`👨‍👩‍👧` or `👍🏽` = 1).
     */
    fun countVisibleCharacters(text: String): Int {
        if (text.isEmpty()) return 0
        val hasFormatOrMod = text.codePoints().anyMatch { cp ->
            cp == 0x200D || cp == 0xFE0F || cp in 0x1F3FB..0x1F3FF
        }
        if (!hasFormatOrMod) {
            return text.codePointCount(0, text.length)
        }
        val iter = BreakIterator.getCharacterInstance(Locale.CHINA)
        iter.setText(text)
        var count = 0
        var boundary = iter.first()
        while (boundary != BreakIterator.DONE) {
            val next = iter.next()
            if (next != BreakIterator.DONE) count++
            boundary = next
        }
        return count
    }

    fun isSingleCharacter(text: String): Boolean = countVisibleCharacters(text) == 1

    /**
     * Iterates full Unicode code points (preserving 4-byte supplementary CJK characters as intact Strings).
     */
    fun extractHanziCodePoints(text: String, limit: Int = 12): List<String> {
        if (text.isEmpty() || limit <= 0) return emptyList()
        val result = ArrayList<String>(limit)
        var offset = 0
        while (offset < text.length && result.size < limit) {
            val cp = text.codePointAt(offset)
            val charCount = Character.charCount(cp)
            if (isCjkCodePoint(cp)) {
                result.add(text.substring(offset, offset + charCount))
            }
            offset += charCount
        }
        return result
    }

    fun isCjkCodePoint(cp: Int): Boolean {
        return cp in 0x4E00..0x9FFF ||       // CJK Unified Ideographs
            cp in 0x3400..0x4DBF ||          // CJK Extension A
            cp in 0x20000..0x2A6DF ||        // CJK Extension B (includes 𩽾 U+29F7E)
            cp in 0x2A700..0x2B73F ||        // CJK Extension C
            cp in 0x2B740..0x2B81F ||        // CJK Extension D
            cp in 0x2B820..0x2CEAF ||        // CJK Extension E
            cp in 0x2CEB0..0x2EBEF ||        // CJK Extension F
            cp in 0x30000..0x3134F ||        // CJK Extension G
            cp in 0x31350..0x323AF ||        // CJK Extension H
            cp in 0x2EBF0..0x2EE5F           // CJK Extension I
    }
}

/**
 * Passive trailing arithmetic detection result for `:app` prediction bar suggestions.
 */
data class PassiveMathSuggestion(
    val expression: String,
    val formattedResult: String,
    val endsWithEquals: Boolean
)

/**
 * Lua-free direct command engine supporting:
 * 1. `FLYPY_DIRECT` built-ins (`orq`, `ouj`, `ofi`, `oqm`, `ovy`, `ojf`, `oai`, `odz`) strictly
 *    scoped to `flypy` (or schemas explicitly setting `allow_alpha_direct_commands = true`).
 * 2. `SLASH_GLOBAL` zero-conflict universal commands (`/rq`, `/nl`, `/sj`, `/fi`, `/dz`, `/ai`, `/jc`)
 *    available across every schema archetype.
 * 3. User-registered commands persisted via [UserDirectCommandRegistry] across `FLYPY_DIRECT`,
 *    `SLASH_GLOBAL`, and `SCHEMA_BOUND` scopes.
 */
class DirectCommandEngine(
    private var reverseLookupMap: Map<String, List<String>> = emptyMap(),
    private val clipboardReader: () -> String = { "" },
    private val fullCodeEnabledStateProvider: () -> Boolean = { true },
    private val asciiPunctStateProvider: () -> Boolean = { false },
    private val simplificationStateProvider: () -> Boolean = { false },
    internal val zoneId: ZoneId = ZoneId.of("Asia/Shanghai"),
    private val activeSchemaIdProvider: () -> String = DEFAULT_SCHEMA_ID_PROVIDER,
    private val singleCharModeStateProvider: () -> Boolean = DEFAULT_SINGLE_CHAR_PROVIDER,
    private val dateProvider: () -> LocalDate = DEFAULT_DATE_PROVIDER,
    val userCommandRegistry: UserDirectCommandRegistry? = null,
    private val allowAlphaDirectProvider: () -> Boolean = DEFAULT_ALLOW_ALPHA_PROVIDER,
    private val lastCommittedTextProvider: () -> String = DEFAULT_LAST_COMMITTED_PROVIDER,
    private val incognitoStateProvider: () -> Boolean = DEFAULT_INCOGNITO_PROVIDER,
    private val userCommandFilter: (UserDirectCommand) -> Boolean = { true }
) {
    internal var boundSchemaIdProvider: (() -> String)? = null
    internal var boundSingleCharModeProvider: (() -> Boolean)? = null
    internal var boundAllowAlphaDirectProvider: (() -> Boolean)? = null
    internal var boundLastCommittedTextProvider: (() -> String)? = null
    internal var boundIncognitoStateProvider: (() -> Boolean)? = null
    internal var boundSupportsWildcardProvider: (() -> Boolean)? = null

    @Volatile
    private var cachedWildcardEntries: List<Pair<String, String>>? = null

    private fun isWildcardSchemaSupported(): Boolean {
        boundSupportsWildcardProvider?.let { return it.invoke() }
        val sid = currentSchemaId().lowercase(Locale.ROOT)
        if (sid == "rime_ice" || sid.startsWith("double_pinyin") || sid == "t9" || sid == "xkjd6" || sid == "yi") {
            return false
        }
        return true
    }

    private fun currentSchemaId(): String =
        if (activeSchemaIdProvider !== DEFAULT_SCHEMA_ID_PROVIDER) activeSchemaIdProvider()
        else boundSchemaIdProvider?.invoke() ?: activeSchemaIdProvider()

    private fun currentSingleCharMode(): Boolean =
        if (singleCharModeStateProvider !== DEFAULT_SINGLE_CHAR_PROVIDER) singleCharModeStateProvider()
        else boundSingleCharModeProvider?.invoke() ?: singleCharModeStateProvider()

    private fun isAlphaDirectAllowed(): Boolean =
        when {
            allowAlphaDirectProvider !== DEFAULT_ALLOW_ALPHA_PROVIDER -> allowAlphaDirectProvider()
            activeSchemaIdProvider !== DEFAULT_SCHEMA_ID_PROVIDER -> activeSchemaIdProvider() == "flypy"
            boundAllowAlphaDirectProvider != null -> boundAllowAlphaDirectProvider!!.invoke()
            else -> currentSchemaId() == "flypy"
        }

    private fun currentLastCommittedText(): String =
        if (lastCommittedTextProvider !== DEFAULT_LAST_COMMITTED_PROVIDER) lastCommittedTextProvider()
        else boundLastCommittedTextProvider?.invoke().orEmpty()

    private fun isIncognito(): Boolean =
        if (incognitoStateProvider !== DEFAULT_INCOGNITO_PROVIDER) incognitoStateProvider()
        else boundIncognitoStateProvider?.invoke() ?: false

    fun updateReverseLookupMap(newMap: Map<String, List<String>>) {
        reverseLookupMap = newMap
        cachedWildcardEntries = null
    }

    fun snapshotReverseLookupMap(): Map<String, List<String>> = reverseLookupMap

    fun hasReverseLookupLoaded(): Boolean = reverseLookupMap.isNotEmpty()

    private fun getOrBuildWildcardEntries(): List<Pair<String, String>> {
        cachedWildcardEntries?.let { return it }
        val built = ArrayList<Pair<String, String>>(reverseLookupMap.size)
        for ((charText, codes) in reverseLookupMap) {
            if (!Utf8Safety.isSingleCharacter(charText)) continue
            for (code in codes) {
                val clean = code.trim().lowercase(Locale.ROOT)
                if (clean.length in 3..4 && clean.all { it in 'a'..'z' }) {
                    built.add(charText to clean)
                }
            }
        }
        cachedWildcardEntries = built
        return built
    }

    /**
     * Fixed-length codetable wildcard reverse lookup (`FIXED_YINXING` / `FIXED_SHAPECODE`, e.g. Xiaohe Flypy,
     * Wubi 86, Tiger) triggered via backtick `` ` ``:
     * - `ji\`` / `oq\`` -> prefix match (`ji..`, `oq..`)
     * - `\`bo` / `\`\`bo` -> suffix / shape match (`..bo`)
     * - `j\`bo` / `o\`i` -> positional 3-to-4-slot wildcard
     * Strictly disabled on `SENTENCE_PINYIN` (where `` ` `` is reserved for auxiliary shape filtering).
     */
    fun evaluateWildcardReverseLookup(
        pattern: String,
        maxResults: Int = 64
    ): List<EnhancedCandidate> {
        if (!isWildcardSchemaSupported()) return emptyList()
        val norm = pattern.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty() || !norm.contains('`') || norm.all { it == '`' }) {
            return emptyList()
        }
        val entries = getOrBuildWildcardEntries()
        if (entries.isEmpty()) return emptyList()

        val matched: Sequence<Pair<String, String>> = when {
            norm.length == 4 -> {
                entries.asSequence().filter { (_, c) ->
                    c.length == 4 &&
                        (norm[0] == '`' || norm[0] == c[0]) &&
                        (norm[1] == '`' || norm[1] == c[1]) &&
                        (norm[2] == '`' || norm[2] == c[2]) &&
                        (norm[3] == '`' || norm[3] == c[3])
                }
            }
            norm.startsWith("`") -> {
                val letters = norm.trimStart('`')
                when {
                    norm.startsWith("``") && letters.length == 1 -> {
                        val lastCh = letters[0]
                        entries.asSequence().filter { (_, c) -> c.length >= 3 && c.last() == lastCh }
                    }
                    letters.length == 2 -> {
                        val suffixExact = entries.asSequence().filter { (_, c) -> c.endsWith(letters) }
                        val midShape = entries.asSequence().filter { (_, c) ->
                            !c.endsWith(letters) && c.length >= 3 && c.substring(1, 3) == letters
                        }
                        suffixExact + midShape
                    }
                    letters.length == 1 -> {
                        val ch = letters[0]
                        val firstShape = entries.asSequence().filter { (_, c) -> c.length >= 3 && c[2] == ch }
                        val secondShape = entries.asSequence().filter { (_, c) -> c.length >= 4 && c[2] != ch && c[3] == ch }
                        firstShape + secondShape
                    }
                    else -> {
                        val regex = compileWildcardRegex(norm)
                        entries.asSequence().filter { (_, c) -> regex.matches(c) }
                    }
                }
            }
            norm.endsWith("`") && norm.dropLastWhile { it == '`' }.all { it in 'a'..'z' } -> {
                val prefix = norm.dropLastWhile { it == '`' }
                entries.asSequence().filter { (_, c) -> c.startsWith(prefix) }
            }
            norm.length == 3 && norm[0] in 'a'..'z' && norm[1] == '`' && norm[2] in 'a'..'z' -> {
                val initCh = norm[0]
                val shape1 = norm[2]
                val primary = entries.asSequence().filter { (_, c) -> c.length >= 3 && c[0] == initCh && c[2] == shape1 }
                val secondary = entries.asSequence().filter { (_, c) ->
                    c.length >= 4 && !(c[0] == initCh && c[2] == shape1) && c[0] == initCh && c[3] == shape1
                }
                primary + secondary
            }
            else -> {
                val regex = compileWildcardRegex(norm)
                entries.asSequence().filter { (_, c) -> regex.matches(c) }
            }
        }

        val seenChars = HashSet<String>()
        val results = ArrayList<EnhancedCandidate>(minOf(maxResults, 32))
        for ((charText, fullCode) in matched) {
            if (seenChars.add(charText)) {
                results.add(
                    EnhancedCandidate(
                        displayText = charText,
                        commitText = charText,
                        codeHint = fullCode,
                        action = CommitAction.PlainText(charText, fromRimeNative = false)
                    )
                )
                if (results.size >= maxResults) break
            }
        }
        return results
    }

    private fun compileWildcardRegex(pattern: String): Regex {
        val sb = StringBuilder("^")
        var idx = 0
        while (idx < pattern.length) {
            val ch = pattern[idx]
            if (ch == '`') {
                while (idx + 1 < pattern.length && pattern[idx + 1] == '`') {
                    idx++
                }
                sb.append("[a-z]*")
            } else if (ch in 'a'..'z') {
                sb.append(ch)
            }
            idx++
        }
        if (!pattern.endsWith('`')) {
            sb.append("[a-z]*")
        }
        sb.append('$')
        return Regex(sb.toString())
    }

    fun isCommandPrefixOrMatch(code: String, enabled: Boolean = true): Boolean {
        if (!enabled || code.isEmpty()) return false
        val alphaAllowed = isAlphaDirectAllowed()
        if (alphaAllowed && code in DIRECT_COMMAND_CODES) return true
        if (currentSchemaId() == "flypy" && isXiaoheRootLookupCode(code)) return true
        val reg = userCommandRegistry ?: return false
        return reg.matchAlphaDirect(code, currentSchemaId(), alphaAllowed).isNotEmpty()
    }

    fun hasUserAlphaDirectPrefix(codePrefix: String, enabled: Boolean = true): Boolean {
        if (codePrefix.isEmpty()) return false
        val reg = userCommandRegistry ?: return false
        val alphaAllowed = enabled && isAlphaDirectAllowed()
        return reg.hasAlphaDirectPrefix(codePrefix, currentSchemaId(), alphaAllowed)
    }

    private fun isXiaoheRootLookupCode(code: String): Boolean {
        if (code == "ob" || code == "ox") return true
        return code.length == 3 && (code.startsWith("ob") || code.startsWith("ox")) && code[2] in 'a'..'z'
    }

    @JvmOverloads
    fun evaluate(
        code: String,
        nowMillis: Long = SystemClockProvider.nowMs(),
        enabled: Boolean = true,
        dateOffsetDays: Int = 0
    ): List<EnhancedCandidate> {
        if (code.isEmpty()) return emptyList()

        val schemaId = currentSchemaId()
        val alphaAllowed = enabled && isAlphaDirectAllowed()
        val results = ArrayList<EnhancedCandidate>()

        if (alphaAllowed) {
            val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
            val baseDate = if (dateProvider !== DEFAULT_DATE_PROVIDER) {
                dateProvider()
            } else {
                zdt.toLocalDate()
            }

            val builtin = when (code) {
                "orq" -> formatDateCandidates(baseDate, dateOffsetDays)

                "ouj" -> formatTimeCandidates(zdt, nowMillis)

                "ofi" -> evaluateClipboardReverseLookup()

                "oqm" -> {
                    if (schemaId != "flypy") emptyList()
                    else {
                        val currentOn = fullCodeEnabledStateProvider()
                        val statusLabel = if (currentOn) "已开启 → 点击关闭" else "已关闭 → 点击开启"
                        listOf(
                            EnhancedCandidate(
                                displayText = "[全码字: ${if (currentOn) "已开启" else "已关闭"}]",
                                commitText = "",
                                codeHint = statusLabel,
                                action = CommitAction.Command(DirectCommandType.TOGGLE_FULL_CODE_DICT)
                            )
                        )
                    }
                }

                "ovy" -> {
                    val ascii = asciiPunctStateProvider()
                    listOf(
                        EnhancedCandidate(
                            displayText = "[中英标点切换]",
                            commitText = "",
                            codeHint = if (ascii) "当前英文标点" else "当前中文标点",
                            action = CommitAction.Command(DirectCommandType.TOGGLE_ASCII_PUNCT)
                        )
                    )
                }

                "ojf" -> {
                    val simp = simplificationStateProvider()
                    listOf(
                        EnhancedCandidate(
                            displayText = "[简繁切换]",
                            commitText = "",
                            codeHint = if (simp) "当前繁体" else "当前简体",
                            action = CommitAction.Command(DirectCommandType.TOGGLE_SIMPLIFICATION)
                        )
                    )
                }

                "oai" -> {
                    listOf(
                        EnhancedCandidate(
                            displayText = "[💡 问 AI]",
                            commitText = "",
                            codeHint = "oai · 随手问 AI",
                            action = CommitAction.Command(DirectCommandType.OPEN_ASK_AI)
                        )
                    )
                }

                "odz" -> {
                    val singleOn = currentSingleCharMode()
                    val label = if (singleOn) "关闭单字模式" else "开启单字模式"
                    listOf(
                        EnhancedCandidate(
                            displayText = label,
                            commitText = "",
                            codeHint = if (singleOn) "当前仅单字" else "当前字词混排",
                            action = CommitAction.Command(DirectCommandType.TOGGLE_SINGLE_CHAR_MODE)
                        )
                    )
                }

                "ojc" -> {
                    listOf(
                        EnhancedCandidate(
                            displayText = "[快捷造词]",
                            commitText = "",
                            codeHint = "ojc · 添加用户词条",
                            action = CommitAction.Command(DirectCommandType.OPEN_QUICK_ADD_WORD)
                        )
                    )
                }

                "oiu" -> {
                    listOf(
                        EnhancedCandidate(
                            displayText = "[删除整行]",
                            commitText = "",
                            codeHint = "oiu · 清空当前行",
                            action = CommitAction.EditorAction(SafeEditorAction.DELETE_LINE)
                        )
                    )
                }

                "ob" -> {
                    if (schemaId != "flypy") emptyList()
                    else listOf(
                        EnhancedCandidate(
                            displayText = "[小鹤部件字根速查 ob+a..z]",
                            commitText = "",
                            codeHint = "继续敲键位字母",
                            action = CommitAction.PlainText("")
                        )
                    )
                }

                "ox" -> {
                    if (schemaId != "flypy") emptyList()
                    else listOf(
                        EnhancedCandidate(
                            displayText = "[小鹤小字字根速查 ox+a..z]",
                            commitText = "",
                            codeHint = "继续敲键位字母",
                            action = CommitAction.PlainText("")
                        )
                    )
                }

                else -> {
                    if (schemaId == "flypy" && code.length == 3 && code[2] in 'a'..'z') {
                        val key = code[2]
                        when {
                            code.startsWith("ob") -> {
                                val roots = XIAOHE_COMPONENT_ROOTS[key].orEmpty()
                                if (roots.isNotEmpty()) {
                                    listOf(
                                        EnhancedCandidate(
                                            displayText = "[部件 ${key.uppercaseChar()}] $roots",
                                            commitText = roots,
                                            codeHint = "小鹤部件 · $code",
                                            action = CommitAction.PlainText(roots, fromRimeNative = false)
                                        )
                                    )
                                } else emptyList()
                            }
                            code.startsWith("ox") -> {
                                val roots = XIAOHE_SMALL_CHAR_ROOTS[key].orEmpty()
                                if (roots.isNotEmpty()) {
                                    listOf(
                                        EnhancedCandidate(
                                            displayText = "[小字 ${key.uppercaseChar()}] $roots",
                                            commitText = roots,
                                            codeHint = "小鹤小字 · $code",
                                            action = CommitAction.PlainText(roots, fromRimeNative = false)
                                        )
                                    )
                                } else emptyList()
                            }
                            else -> emptyList()
                        }
                    } else {
                        emptyList()
                    }
                }
            }
            // Rank user-registered same-code commands ahead of built-ins so custom `orq`/`ouj`
            // templates take position #1 while keeping built-ins as deduplicated fallbacks.
            val reg = userCommandRegistry
            val seenCommits = HashSet<String>(8)
            if (reg != null) {
                val matchedUserCmds = reg.matchAlphaDirect(
                    code = code,
                    schemaId = schemaId,
                    allowAlphaDirectCommands = alphaAllowed
                )
                if (matchedUserCmds.isNotEmpty()) {
                    val clip = runCatching { clipboardReader() }.getOrDefault("")
                    val last = currentLastCommittedText()
                    val incognito = isIncognito()
                    val effectiveOffset = if (code == "orq") dateOffsetDays else 0
                    for (cmd in matchedUserCmds) {
                        if (!userCommandFilter(cmd)) continue
                        reg.buildCandidate(
                            command = cmd,
                            nowMillis = nowMillis,
                            clipboardText = clip,
                            lastCommittedText = last,
                            incognito = incognito,
                            zoneId = zoneId,
                            dateOffsetDays = effectiveOffset
                        )?.let { cand ->
                            results.add(cand)
                            if (cand.commitText.isNotEmpty()) seenCommits.add(cand.commitText)
                        }
                    }
                }
            }
            for (cand in builtin) {
                if (cand.commitText.isEmpty() || seenCommits.add(cand.commitText)) {
                    results.add(cand)
                }
            }
        } else {
            val reg = userCommandRegistry
            if (reg != null) {
                val matchedUserCmds = reg.matchAlphaDirect(
                    code = code,
                    schemaId = schemaId,
                    allowAlphaDirectCommands = alphaAllowed
                )
                if (matchedUserCmds.isNotEmpty()) {
                    val clip = runCatching { clipboardReader() }.getOrDefault("")
                    val last = currentLastCommittedText()
                    val incognito = isIncognito()
                    val effectiveOffset = if (code == "orq") dateOffsetDays else 0
                    for (cmd in matchedUserCmds) {
                        if (!userCommandFilter(cmd)) continue
                        reg.buildCandidate(
                            command = cmd,
                            nowMillis = nowMillis,
                            clipboardText = clip,
                            lastCommittedText = last,
                            incognito = incognito,
                            zoneId = zoneId,
                            dateOffsetDays = effectiveOffset
                        )?.let { results.add(it) }
                    }
                }
            }
        }

        return results
    }

    /**
     * Builds the 5-slot self-discovery guide menu surfaced immediately upon pressing bare `/`
     * (`isSlashSnippetMode && slashBuffer == ""`), ensuring built-in universal capabilities remain
     * discoverable even when the user already has custom snippets or direct commands.
     */
    @JvmOverloads
    fun buildSlashDiscoveryMenu(
        nowMillis: Long = SystemClockProvider.nowMs(),
        dateOffsetDays: Int = 0
    ): List<EnhancedCandidate> {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val baseDate = if (dateProvider !== DEFAULT_DATE_PROVIDER) {
            dateProvider()
        } else {
            zdt.toLocalDate()
        }
        val dateFirst = formatDateCandidates(baseDate, dateOffsetDays).first()
        val timeFirst = formatTimeCandidates(zdt, nowMillis).first()
        val fiFirst = evaluateClipboardReverseLookup().firstOrNull()
        val fiAction = fiFirst?.action ?: CommitAction.PlainText("")
        val fiCommit = fiFirst?.commitText.orEmpty()
        return listOf(
            dateFirst.copy(codeHint = "/rq · 日期与农历"),
            timeFirst.copy(codeHint = "/sj · 时间"),
            EnhancedCandidate(
                displayText = "[💡 随手问 AI]",
                commitText = "",
                codeHint = "/ai",
                action = CommitAction.Command(DirectCommandType.OPEN_ASK_AI)
            ),
            EnhancedCandidate(
                displayText = "[➕ 快捷造词]",
                commitText = "",
                codeHint = "/jc",
                action = CommitAction.Command(DirectCommandType.OPEN_QUICK_ADD_WORD)
            ),
            EnhancedCandidate(
                displayText = "[🔍 剪贴板查码]",
                commitText = fiCommit,
                codeHint = "/fi",
                action = fiAction
            )
        )
    }

    /**
     * Evaluates universal `/` commands (`SLASH_GLOBAL` built-ins: `/rq`, `/nl`, `/sj`, `/fi`,
     * `/dz`, `/ai`, `/jc`) across ALL schemas without colliding with alpha code spaces.
     */
    @JvmOverloads
    fun evaluateSlashGlobalBuiltin(
        query: String,
        nowMillis: Long = SystemClockProvider.nowMs(),
        dateOffsetDays: Int = 0,
        includePrefixHints: Boolean = false
    ): List<EnhancedCandidate> {
        val clean = query.trim().trimStart('/').lowercase(Locale.ROOT)
        if (clean.isEmpty()) {
            return if (includePrefixHints) {
                buildSlashDiscoveryMenu(nowMillis = nowMillis, dateOffsetDays = dateOffsetDays)
            } else {
                emptyList()
            }
        }
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val baseDate = if (dateProvider !== DEFAULT_DATE_PROVIDER) {
            dateProvider()
        } else {
            zdt.toLocalDate()
        }

        when (clean) {
            "rq" -> return formatDateCandidates(baseDate, dateOffsetDays)
            "nl" -> {
                val lunar = ChineseLunarCalendar.formatGanZhiLunar(baseDate)
                val cnDate = baseDate.format(CN_DATE_FMT)
                return listOf(
                    EnhancedCandidate(displayText = lunar, commitText = lunar, codeHint = "/nl · 农历"),
                    EnhancedCandidate(displayText = "$cnDate（$lunar）", commitText = "$cnDate（$lunar）", codeHint = "/nl")
                )
            }
            "sj" -> return formatTimeCandidates(zdt, nowMillis)
            "fi" -> return evaluateClipboardReverseLookup()
            "dz" -> {
                val singleOn = currentSingleCharMode()
                val label = if (singleOn) "关闭单字模式" else "开启单字模式"
                return listOf(
                    EnhancedCandidate(
                        displayText = label,
                        commitText = "",
                        codeHint = if (singleOn) "/dz · 当前仅单字" else "/dz · 当前字词混排",
                        action = CommitAction.Command(DirectCommandType.TOGGLE_SINGLE_CHAR_MODE)
                    )
                )
            }
            "ai" -> {
                return listOf(
                    EnhancedCandidate(
                        displayText = "[💡 问 AI]",
                        commitText = "",
                        codeHint = "/ai · 随手问 AI",
                        action = CommitAction.Command(DirectCommandType.OPEN_ASK_AI)
                    )
                )
            }
            "jc" -> {
                return listOf(
                    EnhancedCandidate(
                        displayText = "[快捷造词]",
                        commitText = "",
                        codeHint = "/jc · 添加用户词条",
                        action = CommitAction.Command(DirectCommandType.OPEN_QUICK_ADD_WORD)
                    )
                )
            }
            "ul" -> {
                return listOf(
                    EnhancedCandidate(
                        displayText = "[⚡ 双检展开]",
                        commitText = "",
                        codeHint = "/ul · 触发上下文双检索",
                        action = CommitAction.Command(DirectCommandType.TRIGGER_DUAL_LOOKUP, "ocul")
                    )
                )
            }
        }

        if (!includePrefixHints) return emptyList()

        val hints = ArrayList<EnhancedCandidate>()
        for (code in SLASH_GLOBAL_BUILTIN_CODES) {
            if (!code.startsWith(clean)) continue
            val first = evaluateSlashGlobalBuiltin(
                query = code,
                nowMillis = nowMillis,
                dateOffsetDays = if (code == "rq") dateOffsetDays else 0,
                includePrefixHints = false
            ).firstOrNull() ?: continue
            hints.add(
                first.copy(
                    codeHint = if (first.codeHint.startsWith("/")) first.codeHint else "/$code"
                )
            )
        }
        return hints
    }

    @JvmOverloads
    fun evaluateSlashUserCommands(
        query: String,
        nowMillis: Long = SystemClockProvider.nowMs(),
        includePrefix: Boolean = true,
        dateOffsetDays: Int = 0
    ): List<EnhancedCandidate> {
        val reg = userCommandRegistry ?: return emptyList()
        val matched = reg.matchSlashCommands(
            query = query,
            schemaId = currentSchemaId(),
            includePrefix = includePrefix
        )
        if (matched.isEmpty()) return emptyList()
        val clip = runCatching { clipboardReader() }.getOrDefault("")
        val last = currentLastCommittedText()
        val incognito = isIncognito()
        return matched.mapNotNull { cmd ->
            if (!userCommandFilter(cmd)) return@mapNotNull null
            reg.buildCandidate(
                command = cmd,
                nowMillis = nowMillis,
                clipboardText = clip,
                lastCommittedText = last,
                incognito = incognito,
                zoneId = zoneId,
                codePrefixHint = "/",
                dateOffsetDays = if (cmd.code == "rq" || cmd.code == "orq") dateOffsetDays else 0
            )
        }
    }

    fun evaluateClipboardReverseLookup(): List<EnhancedCandidate> {
        val clip = clipboardReader().trim()
        val hanziList = Utf8Safety.extractHanziCodePoints(clip, limit = 12)
        return if (hanziList.isEmpty()) {
            listOf(
                EnhancedCandidate(
                    displayText = "[剪贴板无待查汉字]",
                    commitText = "",
                    codeHint = "反查",
                    action = CommitAction.PlainText("")
                )
            )
        } else {
            hanziList.map { ch ->
                val codes = reverseLookupMap[ch].orEmpty()
                val joined = if (codes.isNotEmpty()) codes.joinToString("/") else "未收录"
                val primaryCode = codes.firstOrNull().orEmpty()
                EnhancedCandidate(
                    displayText = "[$ch: $joined]",
                    commitText = primaryCode,
                    codeHint = "点选复制编码",
                    action = if (primaryCode.isNotEmpty()) {
                        CommitAction.CopyToClipboard(
                            text = primaryCode,
                            toastMessage = "✓ 已复制「$ch」编码: $primaryCode"
                        )
                    } else {
                        CommitAction.PlainText("")
                    }
                )
            }
        }
    }

    private fun formatTimeCandidates(zdt: ZonedDateTime, nowMillis: Long): List<EnhancedCandidate> {
        val hm = zdt.format(HM_FMT)
        val hmsCn = zdt.format(HMS_CN_FMT)
        val unixSec = (nowMillis / 1000L).toString()
        return listOf(
            EnhancedCandidate(displayText = hm, commitText = hm),
            EnhancedCandidate(displayText = hmsCn, commitText = hmsCn),
            EnhancedCandidate(displayText = unixSec, commitText = unixSec, codeHint = "时间戳")
        )
    }

    private fun formatDateCandidates(baseDate: LocalDate, dateOffsetDays: Int = 0): List<EnhancedCandidate> {
        val date = baseDate.plusDays(dateOffsetDays.toLong())
        val cnDate = date.format(CN_DATE_FMT)
        val isoDate = date.format(ISO_DATE_FMT)
        val wdChar = when (date.dayOfWeek.value) {
            1 -> "一"
            2 -> "二"
            3 -> "三"
            4 -> "四"
            5 -> "五"
            6 -> "六"
            else -> "日"
        }
        val weekday = "星期$wdChar"
        val lunar = ChineseLunarCalendar.formatGanZhiLunar(date)
        val list = ArrayList<EnhancedCandidate>(6)
        list.add(EnhancedCandidate(displayText = cnDate, commitText = cnDate))
        list.add(EnhancedCandidate(displayText = isoDate, commitText = isoDate))
        list.add(EnhancedCandidate(displayText = weekday, commitText = weekday))
        list.add(EnhancedCandidate(displayText = lunar, commitText = lunar, codeHint = "农历"))
        if (dateOffsetDays == 0) {
            val tomorrow = baseDate.plusDays(1)
            val tomorrowShort = tomorrow.format(MD_DATE_FMT)
            val tomorrowFull = tomorrow.format(CN_DATE_FMT)
            list.add(
                EnhancedCandidate(
                    displayText = "明天（$tomorrowShort）",
                    commitText = tomorrowFull,
                    codeHint = "明天"
                )
            )
            val yesterday = baseDate.minusDays(1)
            val yesterdayShort = yesterday.format(MD_DATE_FMT)
            val yesterdayFull = yesterday.format(CN_DATE_FMT)
            list.add(
                EnhancedCandidate(
                    displayText = "昨天（$yesterdayShort）",
                    commitText = yesterdayFull,
                    codeHint = "昨天"
                )
            )
        }
        return list
    }

    companion object {
        internal val DEFAULT_SCHEMA_ID_PROVIDER: () -> String = { "flypy" }
        internal val DEFAULT_SINGLE_CHAR_PROVIDER: () -> Boolean = { false }
        internal val DEFAULT_DATE_PROVIDER: () -> LocalDate = { LocalDate.now() }
        internal val DEFAULT_ALLOW_ALPHA_PROVIDER: () -> Boolean = { false }
        internal val DEFAULT_LAST_COMMITTED_PROVIDER: () -> String = { "" }
        internal val DEFAULT_INCOGNITO_PROVIDER: () -> Boolean = { false }

        val DIRECT_COMMAND_CODES = setOf(
            "orq", "ouj", "ofi", "oqm", "ovy", "ojf", "oai", "odz", "ojc", "oiu"
        )

        val SLASH_GLOBAL_BUILTIN_CODES = listOf(
            "rq", "nl", "sj", "fi", "dz", "ai", "jc"
        )

        /**
         * Xiaohe Flypy (`flypy`-only) key-to-component root quick reference (`oba..obz`).
         */
        val XIAOHE_COMPONENT_ROOTS: Map<Char, String> = mapOf(
            'a' to "匚 厂 𠂊 虍",
            'b' to "阝(左) 卩 勹 癶 疒",
            'c' to "艹 寸 车 虫 辰 采 彳",
            'd' to "丶 刀 刂 丁 歹 斗 豆 鼎",
            'e' to "彐 彑 衤 阝(右) 儿 耳",
            'f' to "丰 夫 方 缶 父 甫 阝",
            'g' to "广 弓 戈 瓜 鬼 骨 艮",
            'h' to "禾 火 灬 户 虎 虍 黑",
            'i' to "氵 冫 厂 彳 虫",
            'j' to "钅 斤 巾 几 己 见 臼 角",
            'k' to "口 囗 凵",
            'l' to "亻 力 立 龙 鹿 卤 耒",
            'm' to "木 目 马 门 米 皿 矛 毛",
            'n' to "女 鸟 牛 牜 廿 农 乃",
            'o' to "囗 口 广 宀 穴",
            'p' to "丿 攵 攴 片 皮 疋 殳",
            'q' to "犭 欠 气 青 齐 且 七",
            'r' to "人 亻 入 日 曰 肉 ⺼",
            's' to "纟 糸 尸 示 礻 石 矢 舌 鼠 巳",
            't' to "扌 土 士 田 亠 ⺮ 竹",
            'u' to "讠 言 氵 水 山 尸 示 礻 石 手 扌 矢 舌 鼠",
            'v' to "⺮ 竹 舟 爪 爫 隹 止 至 耂 走 足 豸",
            'w' to "王 瓦 韦 文 戊 勿 兀 亡 罒",
            'x' to "忄 心 ⺗ 辛 穴 夕 血 廴 辶 彐 匚",
            'y' to "讠 又 幺 弋 业 羊 ⺶ 羽 月 ⺝ 鱼 雨 衣 衤 酉 页 音",
            'z' to "辶 廴 子 孑 卩 阝 爪 爫 自 走 足 豸"
        )

        /**
         * Xiaohe Flypy (`flypy`-only) key-to-small-character root quick reference (`oxa..oxz`).
         */
        val XIAOHE_SMALL_CHAR_ROOTS: Map<Char, String> = mapOf(
            'a' to "凹 敖",
            'b' to "巴 白 百 办 半 包 北 本 必 边 卜 不",
            'c' to "才 册 叉 产 厂 车 臣 辰 成 承 虫 出 串 川 寸",
            'd' to "大 歹 丹 刀 电 丁 东 冬 斗 豆 盾",
            'e' to "尔 耳 而 儿 二",
            'f' to "乏 反 方 飞 非 丰 夫 弗 甫 父",
            'g' to "干 甘 戈 艮 工 弓 公 广 鬼 龟 果",
            'h' to "亥 禾 黑 户 互 华 化 火",
            'i' to "尺 斥 赤 虫 出 串 川 垂",
            'j' to "几 己 夹 甲 见 巾 斤 井 九 久 臼 巨",
            'k' to "卡 开 亢 考 口",
            'l' to "来 乐 离 里 力 立 良 两 了 龙 鹿 卵",
            'm' to "马 买 矛 毛 么 门 米 免 面 民 皿 母 木 目",
            'n' to "乃 廿 鸟 牛 农 女",
            'o' to "凹 毌 殴",
            'p' to "匕 皮 片 平 乒 乓 甫 攴",
            'q' to "七 齐 气 千 欠 且 丘 求 曲 犬",
            'r' to "冉 人 壬 刃 日 肉 入",
            's' to "册 丧 桑 色 巳 四 肃 素 司 丝 死",
            't' to "太 天 田 土 兔 屯",
            'u' to "山 上 少 舌 申 身 升 生 尸 失 师 十 石 矢 世 事 氏 示 手 守 首 书 束 水 顺",
            'v' to "丈 兆 折 者 正 之 支 只 止 至 制 中 舟 州 朱 竹 主 专 爪 子 自",
            'w' to "瓦 丸 万 亡 王 韦 为 未 卫 文 乌 无 五 午 戊 勿",
            'x' to "夕 西 习 下 乡 小 心 辛 兄 血 熏",
            'y' to "丫 牙 亚 严 央 羊 夭 业 页 一 衣 义 亦 弋 易 乙 已 以 音 尹 永 用 尤 由 酉 又 于 与 予 羽 雨 玉 元 月 云",
            'z' to "匝 乍 占 丈 兆 折 者 正 之 支 只 止 至 中 舟 主 专 爪 子 自 走 足 卒"
        )

        private val CN_DATE_FMT = DateTimeFormatter.ofPattern("yyyy年MM月dd日", Locale.CHINA)
        private val MD_DATE_FMT = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
        private val ISO_DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
        private val HM_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
        private val HMS_CN_FMT = DateTimeFormatter.ofPattern("HH时mm分ss秒", Locale.CHINA)

        /**
         * Loads `flypydz.dict.yaml` or `flypy_dz.tsv` via standard UTF-8 (`Charsets.UTF_8`),
         * preserving all CJK Extension B~I 4-byte characters (e.g. `𩽾` -> `anan`).
         */
        fun loadReverseLookupFromDictLines(lines: Sequence<String>): Map<String, List<String>> {
            val map = LinkedHashMap<String, MutableList<String>>(9600)
            var inYamlHeader = false
            var isRimeDictYaml = false

            for (raw in lines) {
                val trimmed = raw.trim()
                if (trimmed == "---") {
                    inYamlHeader = true
                    isRimeDictYaml = true
                    continue
                }
                if (inYamlHeader) {
                    if (trimmed == "...") inYamlHeader = false
                    continue
                }
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val tab = raw.indexOf('\t')
                if (tab <= 0 || tab >= raw.length - 1) continue
                val col0 = raw.substring(0, tab).trim()
                val col1 = raw.substring(tab + 1).substringBefore('\t').trim()

                val (charText, rawCode) = if (isRimeDictYaml || !col0.all { it in 'a'..'z' || it == '\'' }) {
                    col0 to col1
                } else {
                    col1 to col0
                }
                val cleanCode = rawCode.trimEnd('\'')
                if (charText.isEmpty() || cleanCode.isEmpty() || cleanCode.startsWith("ok")) continue
                val list = map.getOrPut(charText) { ArrayList(2) }
                if (cleanCode !in list) {
                    list.add(cleanCode)
                }
            }
            return map
        }
    }
}

/**
 * Built-in zero-dependency recursive-descent arithmetic evaluator supporting `+ - * / % ^ ()`.
 */
object SafeMathEvaluator {

    @JvmStatic
    fun detectTrailingExpression(surroundingText: String): PassiveMathSuggestion? {
        if (surroundingText.isEmpty()) return null
        val tail = if (surroundingText.length > 96) surroundingText.takeLast(96) else surroundingText
        if (tail.last().isWhitespace()) return null

        val endsWithEquals = tail.endsWith('=') || tail.endsWith('＝')
        val exprEnd = if (endsWithEquals) tail.length - 1 else tail.length
        if (exprEnd <= 0) return null

        var i = exprEnd - 1
        var rightNonSpace: Char? = null
        while (i >= 0 && isMathExpressionChar(tail[i])) {
            val ch = tail[i]
            if (ch == ' ') {
                var leftIdx = i - 1
                while (leftIdx >= 0 && tail[leftIdx] == ' ') leftIdx--
                val leftNonSpace = if (leftIdx >= 0) tail[leftIdx] else null
                if (leftNonSpace != null && rightNonSpace != null &&
                    isOperandEndChar(leftNonSpace) && isOperandStartChar(rightNonSpace)
                ) {
                    // Break boundary between two whitespace-separated operands (e.g. `1000 1*1` -> `1*1`)
                    break
                }
            } else {
                rightNonSpace = ch
            }
            i--
        }
        val rawSlice = tail.substring(i + 1, exprEnd).trim()
        if (rawSlice.isEmpty() || rawSlice.length > 96) return null
        if (!hasArithmeticOperator(rawSlice)) return null

        val formatted = evaluateFormatted(rawSlice) ?: return null
        return PassiveMathSuggestion(
            expression = rawSlice,
            formattedResult = formatted,
            endsWithEquals = endsWithEquals
        )
    }

    private fun isOperandEndChar(ch: Char): Boolean {
        return ch in '0'..'9' || ch == '.' || ch == ')' || ch == '）'
    }

    private fun isOperandStartChar(ch: Char): Boolean {
        return ch in '0'..'9' || ch == '.' || ch == '(' || ch == '（'
    }

    private fun isMathExpressionChar(ch: Char): Boolean {
        return ch in '0'..'9' || ch in ".+-*/%^×÷()（） "
    }

    private fun hasArithmeticOperator(expr: String): Boolean {
        var lastNonSpace: Char? = null
        for (ch in expr) {
            if (ch == ' ') continue
            if (ch == '*' || ch == '/' || ch == '%' || ch == '^' || ch == '×' || ch == '÷') {
                return true
            }
            if ((ch == '+' || ch == '-') &&
                lastNonSpace != null &&
                (lastNonSpace.isDigit() || lastNonSpace == ')' || lastNonSpace == '）')
            ) {
                return true
            }
            lastNonSpace = ch
        }
        return false
    }

    fun evaluateFormatted(expression: String): String? {
        if (expression.isBlank() || expression.length > 96) return null
        // Require at least one operator or parens so bare numbers don't clutter unless desired
        val normalized = expression
            .replace('×', '*')
            .replace('÷', '/')
            .replace('（', '(')
            .replace('）', ')')
            .replace(" ", "")
        if (normalized.none { it.isDigit() }) return null
        if (normalized.any { it !in "0123456789.+-*/%^()" }) return null

        val value = runCatching { Parser(normalized).parseFull() }.getOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null

        val bd = BigDecimal.valueOf(value).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros()
        return bd.toPlainString()
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun parseFull(): Double {
            val res = parseAddSub()
            if (pos != s.length) throw IllegalArgumentException("Unexpected token at $pos")
            return res
        }

        private fun parseAddSub(): Double {
            var left = parseMulDiv()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> {
                        pos++
                        left += parseMulDiv()
                    }
                    '-' -> {
                        pos++
                        left -= parseMulDiv()
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseMulDiv(): Double {
            var left = parsePower()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> {
                        pos++
                        left *= parsePower()
                    }
                    '/' -> {
                        pos++
                        val right = parsePower()
                        if (right == 0.0) throw ArithmeticException("Div by zero")
                        left /= right
                    }
                    '%' -> {
                        pos++
                        val right = parsePower()
                        if (right == 0.0) throw ArithmeticException("Mod by zero")
                        left %= right
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            if (pos < s.length && s[pos] == '^') {
                pos++
                val exp = parsePower() // right-associative
                return base.pow(exp)
            }
            return base
        }

        private fun parseUnary(): Double {
            if (pos < s.length && s[pos] == '+') {
                pos++
                return parseUnary()
            }
            if (pos < s.length && s[pos] == '-') {
                pos++
                return -parseUnary()
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Double {
            if (pos >= s.length) throw IllegalArgumentException("Unexpected end")
            if (s[pos] == '(') {
                pos++
                val inner = parseAddSub()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Missing ')'")
                pos++
                return inner
            }
            val start = pos
            var dotSeen = false
            while (pos < s.length && (s[pos].isDigit() || (!dotSeen && s[pos] == '.'))) {
                if (s[pos] == '.') dotSeen = true
                pos++
            }
            if (start == pos) throw IllegalArgumentException("Expected number")
            return s.substring(start, pos).toDouble()
        }
    }
}

/**
 * Pure Kotlin Chinese Lunar Calendar (1900–2100 astronomical table) producing GanZhi year,
 * lunar month, and lunar day (e.g. `2026-11-17 -> 丙午年十月初九`).
 */
object ChineseLunarCalendar {

    private val TIAN_GAN = arrayOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
    private val DI_ZHI = arrayOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
    private val LUNAR_MONTHS = arrayOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
    private val LUNAR_DAY_TENS = arrayOf("初", "十", "廿", "三")
    private val CN_DIGITS = arrayOf("十", "一", "二", "三", "四", "五", "六", "七", "八", "九")

    // Standard 1900–2100 lunar bitmask table (base date: 1900-01-31 = 庚子年正月初一)
    private val LUNAR_INFO = intArrayOf(
        0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
        0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
        0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
        0x06566, 0x0d4a0, 0x0ea50, 0x06e95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
        0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
        0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
        0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0,
        0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
        0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570,
        0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x05ac0, 0x0ab60, 0x096d5, 0x092e0,
        0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
        0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
        0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
        0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
        0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
        0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
        0x092e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
        0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
        0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d160,
        0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a2d0, 0x0d150, 0x0f252,
        0x0d520
    )

    private val BASE_DATE = LocalDate.of(1900, 1, 31)

    fun formatGanZhiLunar(date: LocalDate): String {
        var offset = ChronoUnit.DAYS.between(BASE_DATE, date).toInt()
        if (offset < 0) return "${date.year}年"

        var year = 1900
        while (year <= 2100 && offset > 0) {
            val daysInYear = yearDays(year)
            if (offset < daysInYear) break
            offset -= daysInYear
            year++
        }
        if (year > 2100) return "${date.year}年"

        val leap = leapMonth(year)
        var isLeap = false
        var month = 1
        while (month <= 12 && offset > 0) {
            val daysInM = if (leap > 0 && month == leap + 1 && !isLeap) {
                isLeap = true
                month--
                leapDays(year)
            } else {
                monthDays(year, month)
            }
            if (offset < daysInM) break
            offset -= daysInM
            if (isLeap && month == leap) isLeap = false
            month++
        }
        if (offset == 0 && leap > 0 && month == leap + 1) {
            if (isLeap) {
                isLeap = false
            } else {
                isLeap = true
                month--
            }
        }
        val day = offset + 1
        val gan = TIAN_GAN[(year - 4) % 10]
        val zhi = DI_ZHI[(year - 4) % 12]
        val leapPrefix = if (isLeap) "闰" else ""
        val monthLabel = LUNAR_MONTHS[(month - 1).coerceIn(0, 11)] + "月"
        val dayLabel = formatDay(day)
        return "${gan}${zhi}年${leapPrefix}${monthLabel}${dayLabel}"
    }

    private fun yearDays(y: Int): Int {
        val info = LUNAR_INFO[y - 1900]
        var sum = 348
        var i = 0x8000
        while (i > 0x8) {
            if ((info and i) != 0) sum += 1
            i = i shr 1
        }
        return sum + leapDays(y)
    }

    private fun leapMonth(y: Int): Int = LUNAR_INFO[y - 1900] and 0xf

    private fun leapDays(y: Int): Int {
        if (leapMonth(y) == 0) return 0
        return if ((LUNAR_INFO[y - 1900] and 0x10000) != 0) 30 else 29
    }

    private fun monthDays(y: Int, m: Int): Int {
        return if ((LUNAR_INFO[y - 1900] and (0x10000 shr m)) != 0) 30 else 29
    }

    private fun formatDay(d: Int): String {
        return when (d) {
            10 -> "初十"
            20 -> "二十"
            30 -> "三十"
            else -> LUNAR_DAY_TENS[d / 10] + CN_DIGITS[d % 10]
        }
    }
}
