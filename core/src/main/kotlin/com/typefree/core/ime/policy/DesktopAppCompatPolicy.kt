package com.typefree.core.ime.policy

import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Coarse host-application categories governing desktop IME safety & ergonomics.
 *
 * Designed for zero-IPC-change rollout: keys solely off `SessionEvent.bundleId`
 * (macOS bundle ID or Windows `hostExeName_`).
 */
enum class DesktopHostCategory {
    /** Native standard text editors (Notepad, Word, Notes, TextEdit, etc.). */
    NATIVE_STANDARD,

    /** Chromium / Electron / WebView / multi-process chat hosts with fragile synthetic editing. */
    CHROMIUM_WEBVIEW,

    /** Code IDEs, terminals, and developer launchers. */
    IDE_OR_TERMINAL;

    companion object {
        fun fromWireToken(token: String?): DesktopHostCategory? {
            return when (token?.trim()?.lowercase(Locale.ROOT)) {
                "chromium_webview", "chromium", "webview" -> CHROMIUM_WEBVIEW
                "ide_or_terminal", "ide", "terminal" -> IDE_OR_TERMINAL
                "native_standard", "native" -> NATIVE_STANDARD
                else -> null
            }
        }
    }
}

/**
 * Resolved per-host compatibility rule applied by the desktop IME coordinator.
 */
data class DesktopAppCompatRule(
    val category: DesktopHostCategory,
    val defaultEnglishMode: Boolean,
    val allowAutoBackspaceReedit: Boolean,
    val allowExplicitReeditShortcut: Boolean,
    val allowAutoPairPunct: Boolean,
    val requireConfirmedPairForDoubleDelete: Boolean,
    val allowAutoSpaceCjkLatin: Boolean,
    val allowEnglishCompletionPopup: Boolean,
    val autoReeditWindowMs: Long = DEFAULT_AUTO_REEDIT_WINDOW_MS,
    val explicitReeditWindowMs: Long = DEFAULT_EXPLICIT_REEDIT_WINDOW_MS
) {
    companion object {
        const val DEFAULT_AUTO_REEDIT_WINDOW_MS: Long = 3_000L
        const val DEFAULT_EXPLICIT_REEDIT_WINDOW_MS: Long = 15_000L

        val NATIVE_STANDARD_DEFAULT = DesktopAppCompatRule(
            category = DesktopHostCategory.NATIVE_STANDARD,
            defaultEnglishMode = false,
            allowAutoBackspaceReedit = true,
            allowExplicitReeditShortcut = true,
            allowAutoPairPunct = true,
            requireConfirmedPairForDoubleDelete = false,
            allowAutoSpaceCjkLatin = true,
            allowEnglishCompletionPopup = true,
            autoReeditWindowMs = DEFAULT_AUTO_REEDIT_WINDOW_MS,
            explicitReeditWindowMs = DEFAULT_EXPLICIT_REEDIT_WINDOW_MS
        )

        val CHROMIUM_WEBVIEW_DEFAULT = DesktopAppCompatRule(
            category = DesktopHostCategory.CHROMIUM_WEBVIEW,
            defaultEnglishMode = false,
            allowAutoBackspaceReedit = false,
            allowExplicitReeditShortcut = true,
            allowAutoPairPunct = true,
            requireConfirmedPairForDoubleDelete = true,
            allowAutoSpaceCjkLatin = true,
            allowEnglishCompletionPopup = true,
            autoReeditWindowMs = DEFAULT_AUTO_REEDIT_WINDOW_MS,
            explicitReeditWindowMs = DEFAULT_EXPLICIT_REEDIT_WINDOW_MS
        )

        val IDE_OR_TERMINAL_DEFAULT = DesktopAppCompatRule(
            category = DesktopHostCategory.IDE_OR_TERMINAL,
            defaultEnglishMode = true,
            allowAutoBackspaceReedit = false,
            allowExplicitReeditShortcut = true,
            allowAutoPairPunct = false,
            requireConfirmedPairForDoubleDelete = true,
            allowAutoSpaceCjkLatin = false,
            allowEnglishCompletionPopup = false,
            autoReeditWindowMs = DEFAULT_AUTO_REEDIT_WINDOW_MS,
            explicitReeditWindowMs = DEFAULT_EXPLICIT_REEDIT_WINDOW_MS
        )

        fun defaultFor(category: DesktopHostCategory): DesktopAppCompatRule = when (category) {
            DesktopHostCategory.NATIVE_STANDARD -> NATIVE_STANDARD_DEFAULT
            DesktopHostCategory.CHROMIUM_WEBVIEW -> CHROMIUM_WEBVIEW_DEFAULT
            DesktopHostCategory.IDE_OR_TERMINAL -> IDE_OR_TERMINAL_DEFAULT
        }
    }
}

data class DesktopAppCompatOverride(
    val pattern: String,
    val rule: DesktopAppCompatRule
)

data class DesktopAppCompatParseResult(
    val policy: DesktopAppCompatPolicy,
    val warnings: List<String>
)

/**
 * Host compatibility policy engine for macOS and Windows desktop IME frontends.
 *
 * Precedence (highest to lowest):
 * 1. User overrides loaded from optional `<userDataDir>/app_compat.toml` (exact match before wildcard;
 *    longer literal match wins; later declaration breaks ties).
 * 2. Built-in `IDE_OR_TERMINAL` rules (evaluated before `CHROMIUM_WEBVIEW` so Electron IDEs like
 *    VS Code / Cursor resolve as IDE).
 * 3. Built-in `CHROMIUM_WEBVIEW` rules.
 * 4. Default `NATIVE_STANDARD` rule.
 */
class DesktopAppCompatPolicy private constructor(
    private val userExactOverrides: Map<String, DesktopAppCompatRule>,
    private val userWildcardOverrides: List<CompiledPatternRule>
) {
    private data class CompiledPatternRule(
        val normalizedPattern: String,
        val literalScore: Int,
        val order: Int,
        val regex: Regex,
        val rule: DesktopAppCompatRule
    )

    fun resolve(
        rawHostId: String?,
        runtimeCategoryHint: DesktopHostCategory? = null
    ): DesktopAppCompatRule {
        val norm = normalizeHostId(rawHostId)
        if (norm.isEmpty()) {
            return if (runtimeCategoryHint == DesktopHostCategory.CHROMIUM_WEBVIEW) {
                DesktopAppCompatRule.CHROMIUM_WEBVIEW_DEFAULT
            } else {
                DesktopAppCompatRule.NATIVE_STANDARD_DEFAULT
            }
        }

        userExactOverrides[norm]?.let { return it }

        var bestUserWildcard: CompiledPatternRule? = null
        for (candidate in userWildcardOverrides) {
            if (candidate.regex.matches(norm)) {
                if (bestUserWildcard == null ||
                    candidate.literalScore > bestUserWildcard.literalScore ||
                    (candidate.literalScore == bestUserWildcard.literalScore && candidate.order > bestUserWildcard.order)
                ) {
                    bestUserWildcard = candidate
                }
            }
        }
        if (bestUserWildcard != null) return bestUserWildcard.rule

        return resolveBuiltIn(norm, runtimeCategoryHint)
    }

    fun isDefaultEnglishHost(
        rawHostId: String?,
        runtimeCategoryHint: DesktopHostCategory? = null
    ): Boolean = resolve(rawHostId, runtimeCategoryHint).defaultEnglishMode

    fun overrideCount(): Int = userExactOverrides.size + userWildcardOverrides.size

    companion object {
        const val DEFAULT_TOML_FILENAME = "app_compat.toml"
        private const val MAX_AUTO_REEDIT_WINDOW_MS = 60_000L
        private const val MAX_EXPLICIT_REEDIT_WINDOW_MS = 120_000L

        private val BUILTIN_IDE_TERMINAL_EXACT: Set<String> = setOf(
            // macOS terminals, IDEs, launchers
            "com.apple.terminal",
            "com.googlecode.iterm2",
            "dev.warp.warp-stable",
            "com.mitchellh.ghostty",
            "net.kovidgoyal.kitty",
            "org.alacritty",
            "com.github.wez.wezterm",
            "co.zeit.hyper",
            "com.microsoft.vscode",
            "com.microsoft.vscodeinsiders",
            "com.vscodium",
            "com.todesktop.230313mzl4w4u92",
            "com.apple.dt.xcode",
            "com.sublimetext.3",
            "com.sublimetext.4",
            "com.raycast.macos",
            "com.runningwithcrayons.alfred",
            "com.apple.spotlight",
            "com.postmanlabs.mac",
            "org.jkiss.dbeaver.core.product",
            "dev.zed.zed",
            "com.exafunction.windsurf",
            // Windows terminals, IDEs, dev tools (`hostExeName_`)
            "windowsterminal.exe",
            "wt.exe",
            "cmd.exe",
            "powershell.exe",
            "pwsh.exe",
            "mintty.exe",
            "git-bash.exe",
            "alacritty.exe",
            "wezterm-gui.exe",
            "kitty.exe",
            "putty.exe",
            "xshell.exe",
            "mobaxterm.exe",
            "code.exe",
            "code - insiders.exe",
            "cursor.exe",
            "windsurf.exe",
            "devenv.exe",
            "sublime_text.exe",
            "idea64.exe",
            "pycharm64.exe",
            "webstorm64.exe",
            "clion64.exe",
            "goland64.exe",
            "rider64.exe",
            "phpstorm64.exe",
            "studio64.exe",
            "datagrip64.exe",
            "dbeaver.exe",
            "postman.exe",
            "zed.exe"
        )

        private val BUILTIN_IDE_TERMINAL_PREFIXES: List<String> = listOf(
            "com.jetbrains.",
            "com.sublimetext."
        )

        private val BUILTIN_CHROMIUM_WEBVIEW_EXACT: Set<String> = setOf(
            // macOS browsers, Electron & WebView hosts
            "com.google.chrome",
            "com.google.chrome.beta",
            "com.google.chrome.canary",
            "com.google.chrome.dev",
            "com.microsoft.edgemac",
            "com.microsoft.edgemac.beta",
            "com.microsoft.edgemac.canary",
            "org.mozilla.firefox",
            "org.chromium.chromium",
            "com.brave.browser",
            "company.thebrowser.browser",
            "com.vivaldi.vivaldi",
            "com.operasoftware.opera",
            "com.alibaba.dingtalkmac",
            "com.bytedance.feishu",
            "com.bytedance.doubao",
            "com.larksuite.lark",
            "com.tencent.xinwechat",
            "com.tencent.qq",
            "com.tencent.yuanbao",
            "com.moonshot.kimi",
            "com.tinyspeck.slackmacgap",
            "com.hnc.discord",
            "notion.id",
            "md.obsidian",
            "net.cozic.joplin-desktop",
            "abnerworks.typora",
            "org.b3log.siyuan",
            "com.electron.logseq",
            "com.github.marktext.marktext",
            "com.figma.desktop",
            "com.openai.codex",
            "com.openai.chat",
            "com.anthropic.claudefordesktop",
            // Windows browsers, Electron & WebView hosts (`hostExeName_`)
            "chrome.exe",
            "msedge.exe",
            "firefox.exe",
            "brave.exe",
            "vivaldi.exe",
            "opera.exe",
            "arc.exe",
            "dingtalk.exe",
            "feishu.exe",
            "doubao.exe",
            "yuanbao.exe",
            "kimi.exe",
            "chatgpt.exe",
            "claude.exe",
            "lark.exe",
            "qq.exe",
            "qqnt.exe",
            "tim.exe",
            "wechat.exe",
            "weixin.exe",
            "wxwork.exe",
            "slack.exe",
            "discord.exe",
            "notion.exe",
            "obsidian.exe",
            "joplin.exe",
            "typora.exe",
            "marktext.exe",
            "logseq.exe",
            "siyuan.exe",
            "figma.exe",
            "teams.exe",
            "ms-teams.exe",
            "msedgewebview2.exe",
            "electron.exe",
            "codex.exe",
            "zcode.exe"
        )

        private val BUILTIN_CHROMIUM_WEBVIEW_PREFIXES: List<String> = listOf(
            "com.electron.",
            "org.electron."
        )

        private val DEFAULT_INSTANCE = DesktopAppCompatPolicy(
            userExactOverrides = emptyMap(),
            userWildcardOverrides = emptyList()
        )

        fun default(): DesktopAppCompatPolicy = DEFAULT_INSTANCE

        /**
         * Normalizes a macOS bundle ID or Windows process name/path into a canonical lowercase token.
         */
        fun normalizeHostId(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return ""
            val leaf = if (trimmed.contains('\\') || trimmed.contains('/')) {
                trimmed.substringAfterLast('\\').substringAfterLast('/')
            } else {
                trimmed
            }
            return leaf.trim().lowercase(Locale.ROOT)
        }

        fun resolveBuiltIn(
            normalizedHostId: String,
            runtimeCategoryHint: DesktopHostCategory? = null
        ): DesktopAppCompatRule {
            if (normalizedHostId.isEmpty()) {
                return if (runtimeCategoryHint == DesktopHostCategory.CHROMIUM_WEBVIEW) {
                    DesktopAppCompatRule.CHROMIUM_WEBVIEW_DEFAULT
                } else {
                    DesktopAppCompatRule.NATIVE_STANDARD_DEFAULT
                }
            }
            if (normalizedHostId in BUILTIN_IDE_TERMINAL_EXACT ||
                BUILTIN_IDE_TERMINAL_PREFIXES.any { normalizedHostId.startsWith(it) }
            ) {
                return DesktopAppCompatRule.IDE_OR_TERMINAL_DEFAULT
            }
            if (normalizedHostId in BUILTIN_CHROMIUM_WEBVIEW_EXACT ||
                BUILTIN_CHROMIUM_WEBVIEW_PREFIXES.any { normalizedHostId.startsWith(it) }
            ) {
                return DesktopAppCompatRule.CHROMIUM_WEBVIEW_DEFAULT
            }
            if (runtimeCategoryHint == DesktopHostCategory.CHROMIUM_WEBVIEW) {
                return DesktopAppCompatRule.CHROMIUM_WEBVIEW_DEFAULT
            }
            return DesktopAppCompatRule.NATIVE_STANDARD_DEFAULT
        }

        fun withOverrides(overrides: List<DesktopAppCompatOverride>): DesktopAppCompatPolicy {
            if (overrides.isEmpty()) return DEFAULT_INSTANCE
            val exact = LinkedHashMap<String, DesktopAppCompatRule>()
            val wildcards = ArrayList<CompiledPatternRule>()
            overrides.forEachIndexed { idx, ov ->
                val normPattern = normalizePattern(ov.pattern)
                if (normPattern.isEmpty()) return@forEachIndexed
                if (normPattern.contains('*')) {
                    wildcards.add(
                        CompiledPatternRule(
                            normalizedPattern = normPattern,
                            literalScore = normPattern.count { it != '*' },
                            order = idx,
                            regex = compileGlobToRegex(normPattern),
                            rule = ov.rule
                        )
                    )
                } else {
                    exact[normPattern] = ov.rule
                }
            }
            return DesktopAppCompatPolicy(exact, wildcards)
        }

        /**
         * Parses optional `app_compat.toml` text into a [DesktopAppCompatPolicy].
         * Malformed lines, unknown keys, invalid types, or corrupt TOML never throw;
         * unparseable sections are safely skipped and defaults are preserved.
         */
        fun fromTomlOrDefault(tomlContent: String?): DesktopAppCompatPolicy {
            return parseTomlWithDiagnostics(tomlContent).policy
        }

        /**
         * Loads `<file>` if it exists and is readable; otherwise returns [default].
         * Any I/O or syntax error safely degrades to [default].
         */
        fun loadFromFileOrDefault(file: File?): DesktopAppCompatPolicy {
            if (file == null || !file.isFile) return DEFAULT_INSTANCE
            val text = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull()
                ?: return DEFAULT_INSTANCE
            return fromTomlOrDefault(text)
        }

        /**
         * Parses `app_compat.toml` with non-fatal diagnostic warnings for observability & tests.
         */
        fun parseTomlWithDiagnostics(tomlContent: String?): DesktopAppCompatParseResult {
            if (tomlContent.isNullOrBlank()) {
                return DesktopAppCompatParseResult(DEFAULT_INSTANCE, emptyList())
            }
            if (tomlContent.indexOf('\u0000') >= 0) {
                return DesktopAppCompatParseResult(
                    DEFAULT_INSTANCE,
                    listOf("Binary NUL byte detected in app_compat.toml; falling back to defaults")
                )
            }

            val warnings = ArrayList<String>()
            val sections = LinkedHashMap<String, MutableMap<String, String>>()
            var currentPattern: String? = null
            var inInvalidSection = false

            tomlContent.lineSequence().forEachIndexed { zeroIdx, rawLine ->
                val lineNo = zeroIdx + 1
                val stripped = stripInlineCommentSafe(rawLine)
                if (stripped == null) {
                    warnings.add("Line $lineNo: unclosed string literal ignored")
                    return@forEachIndexed
                }
                val clean = stripped.trim()
                if (clean.isEmpty()) return@forEachIndexed

                if (clean.startsWith("[")) {
                    val parsedHeader = parseSectionHeader(clean)
                    if (parsedHeader == null) {
                        warnings.add("Line $lineNo: malformed section header '$clean'")
                        currentPattern = null
                        inInvalidSection = true
                    } else {
                        currentPattern = parsedHeader
                        inInvalidSection = false
                        sections.getOrPut(parsedHeader) { LinkedHashMap() }
                    }
                    return@forEachIndexed
                }

                if (inInvalidSection || currentPattern == null) {
                    warnings.add("Line $lineNo: key/value outside valid section ignored")
                    return@forEachIndexed
                }

                val eqIdx = clean.indexOf('=')
                if (eqIdx <= 0) {
                    warnings.add("Line $lineNo: expected key = value syntax")
                    return@forEachIndexed
                }
                val key = clean.substring(0, eqIdx).trim().lowercase(Locale.ROOT)
                val rawValue = clean.substring(eqIdx + 1).trim()
                if (key.isEmpty() || rawValue.isEmpty()) {
                    warnings.add("Line $lineNo: empty key or value ignored")
                    return@forEachIndexed
                }
                sections[currentPattern]!![key] = rawValue
            }

            if (sections.isEmpty()) {
                return DesktopAppCompatParseResult(DEFAULT_INSTANCE, warnings)
            }

            val overrides = ArrayList<DesktopAppCompatOverride>(sections.size)
            for ((pattern, props) in sections) {
                if (props.isEmpty()) continue
                val baseCategoryRaw = props["category"] ?: props["preset"] ?: props["profile"]
                var rule = if (baseCategoryRaw != null) {
                    val cat = parseCategory(unquote(baseCategoryRaw))
                    if (cat == null) {
                        warnings.add("Section [$pattern]: unknown category '$baseCategoryRaw'")
                        resolveBaseRuleForPattern(pattern)
                    } else {
                        DesktopAppCompatRule.defaultFor(cat)
                    }
                } else {
                    resolveBaseRuleForPattern(pattern)
                }

                var appliedAnyField = baseCategoryRaw != null && parseCategory(unquote(baseCategoryRaw)) != null
                for ((k, rawVal) in props) {
                    if (k == "category" || k == "preset" || k == "profile") continue
                    val valStr = unquote(rawVal)
                    when (k) {
                        "default_english_mode" -> {
                            val b = parseStrictBoolean(valStr)
                            if (b != null) {
                                rule = rule.copy(defaultEnglishMode = b)
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid boolean for $k='$rawVal'")
                            }
                        }
                        "allow_auto_backspace_reedit" -> {
                            val b = parseStrictBoolean(valStr)
                            if (b != null) {
                                rule = rule.copy(allowAutoBackspaceReedit = b)
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid boolean for $k='$rawVal'")
                            }
                        }
                        "allow_explicit_reedit_shortcut" -> {
                            val b = parseStrictBoolean(valStr)
                            if (b != null) {
                                rule = rule.copy(allowExplicitReeditShortcut = b)
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid boolean for $k='$rawVal'")
                            }
                        }
                        "allow_auto_pair_punct" -> {
                            val b = parseStrictBoolean(valStr)
                            if (b != null) {
                                rule = rule.copy(allowAutoPairPunct = b)
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid boolean for $k='$rawVal'")
                            }
                        }
                        "require_confirmed_pair_for_double_delete" -> {
                            val b = parseStrictBoolean(valStr)
                            if (b != null) {
                                rule = rule.copy(requireConfirmedPairForDoubleDelete = b)
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid boolean for $k='$rawVal'")
                            }
                        }
                        "allow_auto_space_cjk_latin" -> {
                            val b = parseStrictBoolean(valStr)
                            if (b != null) {
                                rule = rule.copy(allowAutoSpaceCjkLatin = b)
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid boolean for $k='$rawVal'")
                            }
                        }
                        "allow_english_completion_popup" -> {
                            val b = parseStrictBoolean(valStr)
                            if (b != null) {
                                rule = rule.copy(allowEnglishCompletionPopup = b)
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid boolean for $k='$rawVal'")
                            }
                        }
                        "auto_reedit_window_ms" -> {
                            val ms = valStr.toLongOrNull()
                            if (ms != null && ms >= 0L) {
                                rule = rule.copy(autoReeditWindowMs = ms.coerceAtMost(MAX_AUTO_REEDIT_WINDOW_MS))
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid duration for $k='$rawVal'")
                            }
                        }
                        "explicit_reedit_window_ms" -> {
                            val ms = valStr.toLongOrNull()
                            if (ms != null && ms >= 0L) {
                                rule = rule.copy(explicitReeditWindowMs = ms.coerceAtMost(MAX_EXPLICIT_REEDIT_WINDOW_MS))
                                appliedAnyField = true
                            } else {
                                warnings.add("Section [$pattern]: invalid duration for $k='$rawVal'")
                            }
                        }
                        else -> warnings.add("Section [$pattern]: unknown key '$k' ignored")
                    }
                }
                if (appliedAnyField) {
                    overrides.add(DesktopAppCompatOverride(pattern = pattern, rule = rule))
                }
            }

            return DesktopAppCompatParseResult(withOverrides(overrides), warnings)
        }

        private fun resolveBaseRuleForPattern(normalizedPattern: String): DesktopAppCompatRule {
            return if (normalizedPattern.contains('*')) {
                val sample = normalizedPattern.replace("*", "sample")
                resolveBuiltIn(sample)
            } else {
                resolveBuiltIn(normalizedPattern)
            }
        }

        private fun parseSectionHeader(cleanLine: String): String? {
            if (!cleanLine.startsWith("[") || !cleanLine.endsWith("]") || cleanLine.startsWith("[[")) {
                return null
            }
            val inner = cleanLine.substring(1, cleanLine.length - 1).trim()
            if (inner.isEmpty() || inner.contains('[') || inner.contains(']')) return null

            // Support optional namespace prefix: [apps."com.foo.bar"], [rules."code.exe"], [hosts."*.web"]
            val strippedPrefix = when {
                inner.startsWith("apps.", ignoreCase = true) -> inner.substring(5).trim()
                inner.startsWith("rules.", ignoreCase = true) -> inner.substring(6).trim()
                inner.startsWith("hosts.", ignoreCase = true) -> inner.substring(6).trim()
                else -> inner
            }
            if (strippedPrefix.isEmpty()) return null

            val unquoted = if (strippedPrefix.startsWith('"') || strippedPrefix.startsWith('\'')) {
                val quote = strippedPrefix.first()
                if (strippedPrefix.length < 2 || !strippedPrefix.endsWith(quote)) return null
                strippedPrefix.substring(1, strippedPrefix.length - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
            } else {
                if (strippedPrefix.contains('"') || strippedPrefix.contains('\'')) return null
                strippedPrefix
            }

            return normalizePattern(unquoted).ifEmpty { null }
        }

        private fun normalizePattern(raw: String): String {
            val trimmed = raw.trim().lowercase(Locale.ROOT)
            if (trimmed.isEmpty()) return ""
            // Reject degenerate whitespace-only or path traversal patterns
            return trimmed
        }

        private fun compileGlobToRegex(glob: String): Regex {
            val sb = StringBuilder(glob.length + 16)
            sb.append('^')
            for (ch in glob) {
                when (ch) {
                    '*' -> sb.append(".*")
                    '.', '+', '?', '^', '$', '(', ')', '[', ']', '{', '}', '|', '\\' -> {
                        sb.append('\\').append(ch)
                    }
                    else -> sb.append(ch)
                }
            }
            sb.append('$')
            return Regex(sb.toString())
        }

        private fun parseCategory(raw: String): DesktopHostCategory? = when (raw.trim().lowercase(Locale.ROOT)) {
            "native", "native_standard", "standard" -> DesktopHostCategory.NATIVE_STANDARD
            "chromium", "chromium_webview", "electron", "webview", "browser" -> DesktopHostCategory.CHROMIUM_WEBVIEW
            "ide", "terminal", "ide_or_terminal", "ide_terminal", "dev" -> DesktopHostCategory.IDE_OR_TERMINAL
            else -> null
        }

        private fun parseStrictBoolean(raw: String): Boolean? = when (raw.trim().lowercase(Locale.ROOT)) {
            "true" -> true
            "false" -> false
            else -> null
        }

        /**
         * Strips `# ...` inline comments outside quotes; returns `null` if a string literal is unclosed.
         */
        private fun stripInlineCommentSafe(line: String): String? {
            var inQuotes = false
            var quoteChar = '"'
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                if ((ch == '"' || ch == '\'') && (i == 0 || line[i - 1] != '\\')) {
                    if (!inQuotes) {
                        inQuotes = true
                        quoteChar = ch
                    } else if (ch == quoteChar) {
                        inQuotes = false
                    }
                } else if (ch == '#' && !inQuotes) {
                    return line.substring(0, i)
                }
                i++
            }
            return if (inQuotes) null else line
        }

        private fun unquote(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.length >= 2 &&
                ((trimmed.startsWith('"') && trimmed.endsWith('"')) ||
                    (trimmed.startsWith('\'') && trimmed.endsWith('\'')))
            ) {
                return trimmed.substring(1, trimmed.length - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
            }
            return trimmed
        }
    }
}
