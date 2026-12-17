package com.typefree.core.ime.enhancer

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.DirectCommandType
import com.typefree.core.ime.coordinator.EditorActionSequence
import com.typefree.core.ime.coordinator.EnhancedCandidate
import com.typefree.core.ime.coordinator.SafeEditorAction
import com.typefree.core.ime.coordinator.SafeSystemTool
import com.typefree.core.spi.SystemClockProvider
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.ZoneId
import java.util.Locale

/**
 * Three-track scope for direct commands:
 * - [FLYPY_DIRECT]: alpha direct commands active ONLY on `flypy` or schemas explicitly opting in via
 *   `allow_alpha_direct_commands = true` in `typefree.toml`.
 * - [SLASH_GLOBAL]: zero-conflict `/` track available across all schemas (full/double pinyin, Wubi, Tiger, Flypy).
 * - [SCHEMA_BOUND]: bound to one specific `schemaId` (`boundSchemaId`).
 */
enum class CommandScope {
    FLYPY_DIRECT,
    SLASH_GLOBAL,
    SCHEMA_BOUND
}

/**
 * Safe action categories persisted in `<userDataDir>/direct_commands.yaml`.
 */
enum class DirectCommandActionType {
    TEXT_TEMPLATE,
    OPEN_URL,
    OPEN_LOCAL_PATH,
    OPEN_SYSTEM_TOOL,
    LAUNCH_APP,
    IME_TOGGLE,
    EDITOR_ACTION
}

data class UserDirectCommand(
    val code: String,
    val label: String,
    val scope: CommandScope = CommandScope.SLASH_GLOBAL,
    val actionType: DirectCommandActionType,
    val payload: String = "",
    val boundSchemaId: String? = null,
    val systemTool: SafeSystemTool? = null,
    val editorAction: SafeEditorAction? = null,
    val imeToggle: DirectCommandType? = null,
    val enabled: Boolean = true,
    val id: String = ""
)

data class HostActionExecutionResult(
    val executed: Boolean,
    val commandArgs: List<String> = emptyList(),
    val message: String = ""
)

/**
 * Pure `:core-oss` callback SPI implemented by headless desktop host executors (`HeadlessSafeActionExecutor`).
 * Never touches `java.awt.Desktop` or shell invocations.
 */
interface SafeHostActionExecutor {
    fun openUrl(url: String): HostActionExecutionResult
    fun openLocalPath(path: String): HostActionExecutionResult
    fun openSystemTool(tool: SafeSystemTool): HostActionExecutionResult
    fun launchApp(path: String): HostActionExecutionResult =
        HostActionExecutionResult(executed = false, message = "launch_app_unhandled")
    fun triggerEditorAction(action: SafeEditorAction): HostActionExecutionResult =
        HostActionExecutionResult(executed = false, message = "editor_action_unhandled")

    fun triggerEditorActionSequence(sequence: EditorActionSequence): HostActionExecutionResult {
        val singlePreset = sequence.matchKnownPreset()
        if (singlePreset != null && !singlePreset.isCompositePreset) {
            return triggerEditorAction(singlePreset)
        }
        return HostActionExecutionResult(executed = false, message = "editor_action_sequence_unhandled")
    }
}

/**
 * Centralized allowlist and injection guard shared by `DdcmdCompatibilityParser`,
 * `UserDirectCommandRegistry`, and `HeadlessSafeActionExecutor`.
 */
object DirectCommandSafety {

    val ALLOWED_LOCAL_FILE_EXTENSIONS: Set<String> = setOf(
        ".txt", ".yaml", ".yml", ".md", ".json", ".csv", ".toml"
    )

    val FORBIDDEN_EXECUTABLE_EXTENSIONS: Set<String> = setOf(
        ".exe", ".bat", ".cmd", ".ps1", ".sh", ".command", ".app",
        ".vbs", ".jse", ".wsf", ".wsh", ".msi", ".com", ".scr",
        ".pkg", ".dmg", ".jar"
    )

    val ALLOWED_APP_EXTENSIONS: Set<String> = setOf(
        ".exe", ".app"
    )

    val FORBIDDEN_APP_INTERPRETERS: Set<String> = setOf(
        "cmd", "cmd.exe",
        "powershell", "powershell.exe",
        "pwsh", "pwsh.exe",
        "wscript", "wscript.exe",
        "cscript", "cscript.exe",
        "mshta", "mshta.exe",
        "rundll32", "rundll32.exe",
        "regsvr32", "regsvr32.exe",
        "msiexec", "msiexec.exe",
        "conhost", "conhost.exe",
        "sh", "bash", "zsh", "fish", "csh", "tcsh", "ksh", "dash", "osascript"
    )

    fun validateAppTargetReason(
        rawPath: String,
        checkFilesystemExists: Boolean = false,
        homeDir: String = System.getProperty("user.home").orEmpty()
    ): String? {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return "程序路径为空"
        if (containsShellMeta(trimmed)) return "程序路径包含禁止的 Shell 元字符"
        if (trimmed.contains("://")) return "程序路径不允许包含协议头"
        if (trimmed.startsWith("\\\\") || trimmed.startsWith("//")) return "禁止启动网络共享(UNC)路径程序"
        val colonIdx = trimmed.indexOf(':')
        if (colonIdx > 1) return "非法盘符或协议格式"

        val expanded = expandUserHome(trimmed, homeDir)
        val normalized = expanded.trimEnd('/', '\\')
        val hasPathStructure = trimmed.startsWith("~") ||
            trimmed.contains('/') ||
            trimmed.contains('\\') ||
            (trimmed.length >= 2 && trimmed[1] == ':' && trimmed[0].isLetter())
        if (!hasPathStructure) return "必须填写程序完整路径"

        val leaf = normalized.substringAfterLast('/').substringAfterLast('\\').trim().trimEnd('.')
        if (leaf.isEmpty()) return "无法识别程序文件名"
        val lowerLeaf = leaf.lowercase(Locale.ROOT)
        if (lowerLeaf in FORBIDDEN_APP_INTERPRETERS) {
            return "禁止启动系统命令行或脚本解释器 ($leaf)"
        }
        val dot = lowerLeaf.lastIndexOf('.')
        val ext = if (dot > 0 && dot < lowerLeaf.length - 1) lowerLeaf.substring(dot) else ""
        if (ext !in ALLOWED_APP_EXTENSIONS) {
            return "仅支持本地桌面程序 (.exe 或 .app)"
        }

        if (checkFilesystemExists) {
            val target = File(normalized)
            if (ext == ".app") {
                if (!target.exists() || !target.isDirectory) {
                    return "找不到指定的 .app 应用程序"
                }
            } else {
                if (!target.exists() || !target.isFile) {
                    return "找不到指定的 .exe 程序文件"
                }
            }
        }
        return null
    }

    fun isSafeAppTarget(
        rawPath: String,
        checkFilesystemExists: Boolean = false,
        homeDir: String = System.getProperty("user.home").orEmpty()
    ): Boolean = validateAppTargetReason(rawPath, checkFilesystemExists, homeDir) == null

    fun containsShellMeta(raw: String): Boolean {
        if (raw.isEmpty()) return false
        for (i in raw.indices) {
            val ch = raw[i]
            if (ch == ';' || ch == '&' || ch == '|' || ch == '`' || ch == '\r' || ch == '\n' || ch == '\u0000') {
                return true
            }
            if (ch == '$' && i + 1 < raw.length && raw[i + 1] == '(') {
                return true
            }
        }
        return false
    }

    fun containsUrlShellInjection(raw: String): Boolean {
        if (raw.isEmpty()) return false
        for (i in raw.indices) {
            val ch = raw[i]
            if (ch.isWhitespace() || ch == ';' || ch == '|' || ch == '`' || ch == '\r' || ch == '\n' || ch == '\u0000') {
                return true
            }
            if (ch == '$' && i + 1 < raw.length && raw[i + 1] == '(') {
                return true
            }
            if (ch == '&' && i + 1 < raw.length && raw[i + 1] == '&') {
                return true
            }
        }
        return false
    }

    fun containsForbiddenExecutableExtension(rawPath: String): Boolean {
        val segments = rawPath.split('/', '\\')
        for (seg in segments) {
            val clean = seg.trim().trimEnd('.').lowercase(Locale.ROOT)
            if (clean.isEmpty()) continue
            for (ext in FORBIDDEN_EXECUTABLE_EXTENSIONS) {
                if (clean.endsWith(ext)) {
                    return true
                }
            }
        }
        return false
    }

    fun isSafeHttpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        if (containsUrlShellInjection(trimmed)) return false
        val lower = trimmed.lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val probeUrl = trimmed.replace(TEMPLATE_PLACEHOLDER_REGEX, "placeholder")
        val uri = runCatching { URI(probeUrl) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        if (uri.host.isNullOrBlank()) return false
        return true
    }

    fun expandUrlTemplate(
        urlTemplate: String,
        clipboardText: String = "",
        lastCommittedText: String = "",
        incognito: Boolean = false
    ): String? {
        if (!isSafeHttpUrl(urlTemplate)) return null
        val safeClip = if (incognito) "" else clipboardText.trim()
        val safeLast = if (incognito) "" else lastCommittedText
        val clipOrLast = safeClip.ifEmpty { safeLast }

        fun encode(v: String): String = URLEncoder.encode(v, StandardCharsets.UTF_8.name())

        var expanded = urlTemplate.trim()
        if (expanded.contains("{{clipboard_or_last}}")) {
            expanded = expanded.replace("{{clipboard_or_last}}", encode(clipOrLast))
        }
        if (expanded.contains("{{clipboard}}")) {
            expanded = expanded.replace("{{clipboard}}", encode(safeClip))
        }
        if (expanded.contains("{{last}}")) {
            expanded = expanded.replace("{{last}}", encode(safeLast))
        }
        return if (isSafeHttpUrl(expanded)) expanded else null
    }

    /**
     * Validates a local path for [DirectCommandActionType.OPEN_LOCAL_PATH].
     * Returns null if valid, or a non-null rejection reason string if unsafe.
     */
    fun validateLocalPathReason(
        rawPath: String,
        checkFilesystemDirectory: Boolean = false,
        homeDir: String = System.getProperty("user.home").orEmpty()
    ): String? {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return "空路径"
        if (containsShellMeta(trimmed)) return "包含禁止的 Shell 元字符"
        if (containsForbiddenExecutableExtension(trimmed)) return "禁止执行可执行文件后缀"

        val colonIdx = trimmed.indexOf(':')
        if (colonIdx > 1 || trimmed.contains("://")) {
            return "不允许非本地路径协议"
        }

        val expanded = expandUserHome(trimmed, homeDir)
        val endsWithSep = expanded.endsWith('/') || expanded.endsWith('\\')
        val normalized = expanded.trimEnd('/', '\\')
        val leaf = normalized.substringAfterLast('/').substringAfterLast('\\')
        val lastDot = leaf.lastIndexOf('.')
        val hasExtension = !endsWithSep && lastDot > 0 && lastDot < leaf.length - 1

        if (hasExtension) {
            val ext = leaf.substring(lastDot).lowercase(Locale.ROOT)
            if (ext !in ALLOWED_LOCAL_FILE_EXTENSIONS) {
                return "文件后缀不在白名单中 ($ext)"
            }
            return null
        }

        val hasPathStructure = endsWithSep ||
            trimmed.startsWith("~") ||
            trimmed.contains('/') ||
            trimmed.contains('\\') ||
            (trimmed.length >= 2 && trimmed[1] == ':' && trimmed[0].isLetter())
        if (!hasPathStructure) {
            return "拒绝裸命令或非目录路径"
        }

        if (checkFilesystemDirectory) {
            val targetFile = File(expanded)
            if (!targetFile.isDirectory) {
                return "目标不是允许打开的现有目录或白名单文本文件"
            }
        }
        return null
    }

    fun isSafeLocalPath(
        rawPath: String,
        checkFilesystemDirectory: Boolean = false,
        homeDir: String = System.getProperty("user.home").orEmpty()
    ): Boolean = validateLocalPathReason(rawPath, checkFilesystemDirectory, homeDir) == null

    fun expandUserHome(rawPath: String, homeDir: String = System.getProperty("user.home").orEmpty()): String {
        val trimmed = rawPath.trim()
        if (homeDir.isEmpty()) return trimmed
        return when {
            trimmed == "~" -> homeDir
            trimmed.startsWith("~/") || trimmed.startsWith("~\\") -> homeDir + trimmed.substring(1)
            else -> trimmed
        }
    }

    private val TEMPLATE_PLACEHOLDER_REGEX = Regex("\\{\\{[a-zA-Z0-9_]+\\}\\}")
}

/**
 * UTF-8 YAML registry for user-defined direct commands persisted to `<userDataDir>/direct_commands.yaml`.
 */
class UserDirectCommandRegistry @JvmOverloads constructor(
    private val userDataDir: File? = null,
    private val legacyFallbackDir: File? = null
) {
    private val commands = ArrayList<UserDirectCommand>()
    private var lastLoadedFilePath: String? = null
    private var lastLoadedModifiedMs: Long = -1L
    private var lastLoadedLength: Long = -1L
    private var lastStatCheckMs: Long = 0L

    val file: File?
        get() = userDataDir?.let { File(it, FILE_NAME) }

    val legacyFile: File?
        get() = legacyFallbackDir
            ?.takeIf { userDataDir == null || it.absolutePath != userDataDir.absolutePath }
            ?.let { File(it, FILE_NAME) }

    private fun resolveReadableFile(): File? {
        val primary = file
        if (primary != null && primary.exists() && primary.isFile) return primary
        val legacy = legacyFile
        if (legacy != null && legacy.exists() && legacy.isFile) return legacy
        return primary
    }

    init {
        if (userDataDir != null || legacyFallbackDir != null) {
            loadFromDisk()
        }
    }

    @Synchronized
    fun reloadIfModified(minIntervalMs: Long = 1_000L): Boolean {
        val f = resolveReadableFile() ?: return false
        val now = SystemClockProvider.nowMs()
        if (minIntervalMs > 0L && lastStatCheckMs > 0L && (now - lastStatCheckMs) < minIntervalMs) {
            return false
        }
        lastStatCheckMs = now
        val exists = f.exists() && f.isFile
        val path = if (exists) f.absolutePath else null
        val mtime = if (exists) f.lastModified() else -1L
        val len = if (exists) f.length() else -1L
        if (path == lastLoadedFilePath && mtime == lastLoadedModifiedMs && len == lastLoadedLength) {
            return false
        }
        loadFromDisk()
        return true
    }

    @Synchronized
    fun allCommands(): List<UserDirectCommand> {
        reloadIfModified()
        return commands.toList()
    }

    @Synchronized
    fun replaceAll(newCommands: List<UserDirectCommand>, persist: Boolean = true): List<UserDirectCommand> {
        val accepted = ArrayList<UserDirectCommand>(newCommands.size)
        for (cmd in newCommands) {
            normalizeAndValidate(cmd)?.let { accepted.add(it) }
        }
        commands.clear()
        commands.addAll(accepted)
        if (persist) {
            persistToDisk()
        }
        return accepted
    }

    @Synchronized
    fun findById(id: String): UserDirectCommand? {
        reloadIfModified()
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return null
        return commands.firstOrNull { it.id == cleanId }
    }

    @Synchronized
    fun upsert(command: UserDirectCommand, persist: Boolean = true): Boolean {
        val normalized = normalizeAndValidate(command) ?: return false
        val existingIdx = commands.indexOfFirst { it.id == normalized.id }
        if (existingIdx >= 0) {
            commands[existingIdx] = normalized
        } else {
            commands.add(normalized)
        }
        if (persist) {
            persistToDisk()
        }
        return true
    }

    @Synchronized
    fun removeById(id: String, persist: Boolean = true): Boolean {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return false
        val removed = commands.removeAll { it.id == cleanId }
        if (removed && persist) {
            persistToDisk()
        }
        return removed
    }

    @Synchronized
    fun remove(code: String, scope: CommandScope, boundSchemaId: String? = null, persist: Boolean = true): Boolean {
        val cleanCode = normalizeCode(code)
        val removed = commands.removeAll {
            it.code == cleanCode && it.scope == scope && it.boundSchemaId == boundSchemaId
        }
        if (removed && persist) {
            persistToDisk()
        }
        return removed
    }

    @Synchronized
    fun clear(persist: Boolean = true) {
        commands.clear()
        if (persist) {
            persistToDisk()
        }
    }

    @Synchronized
    fun matchAlphaDirect(
        code: String,
        schemaId: String,
        allowAlphaDirectCommands: Boolean
    ): List<UserDirectCommand> {
        reloadIfModified()
        val cleanCode = normalizeCode(code)
        if (cleanCode.isEmpty()) return emptyList()
        return commands.filter { cmd ->
            if (!cmd.enabled || cmd.code != cleanCode) return@filter false
            when (cmd.scope) {
                CommandScope.FLYPY_DIRECT -> schemaId == "flypy" || allowAlphaDirectCommands
                CommandScope.SCHEMA_BOUND -> cmd.boundSchemaId == schemaId
                CommandScope.SLASH_GLOBAL -> false
            }
        }
    }

    @Synchronized
    fun hasAlphaDirectPrefix(
        codePrefix: String,
        schemaId: String,
        allowAlphaDirectCommands: Boolean
    ): Boolean {
        reloadIfModified()
        val cleanPrefix = normalizeCode(codePrefix)
        if (cleanPrefix.isEmpty()) return false
        return commands.any { cmd ->
            if (!cmd.enabled || !cmd.code.startsWith(cleanPrefix)) return@any false
            when (cmd.scope) {
                CommandScope.FLYPY_DIRECT -> schemaId == "flypy" || allowAlphaDirectCommands
                CommandScope.SCHEMA_BOUND -> cmd.boundSchemaId == schemaId
                CommandScope.SLASH_GLOBAL -> false
            }
        }
    }

    @Synchronized
    fun matchSlashCommands(
        query: String,
        schemaId: String,
        includePrefix: Boolean = true
    ): List<UserDirectCommand> {
        reloadIfModified()
        val clean = normalizeCode(query)
        val eligible = commands.filter { cmd ->
            cmd.enabled && when (cmd.scope) {
                CommandScope.SLASH_GLOBAL -> true
                CommandScope.SCHEMA_BOUND -> cmd.boundSchemaId == schemaId
                CommandScope.FLYPY_DIRECT -> false
            }
        }
        if (clean.isEmpty()) return eligible
        val exact = eligible.filter { it.code == clean }
        if (!includePrefix) return exact
        val prefix = eligible.filter { it.code != clean && it.code.startsWith(clean) }
        return exact + prefix
    }

    @Synchronized
    fun loadFromDisk(): List<UserDirectCommand> {
        val f = resolveReadableFile() ?: return commands.toList()
        if (!f.exists() || !f.isFile) {
            commands.clear()
            lastLoadedFilePath = null
            lastLoadedModifiedMs = -1L
            lastLoadedLength = -1L
            return emptyList()
        }
        val text = runCatching { f.readText(StandardCharsets.UTF_8) }.getOrNull().orEmpty()
        val parsed = parseYaml(text)
        commands.clear()
        for (cmd in parsed) {
            normalizeAndValidate(cmd)?.let { commands.add(it) }
        }
        lastLoadedFilePath = f.absolutePath
        lastLoadedModifiedMs = f.lastModified()
        lastLoadedLength = f.length()
        return commands.toList()
    }

    @Synchronized
    fun persistToDisk() {
        val f = file ?: return
        val content = serializeYaml(commands)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "$FILE_NAME.tmp.${System.nanoTime()}")
        tmp.writeText(content, StandardCharsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                f.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            try {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                if (f.exists()) f.delete()
                if (!tmp.renameTo(f)) {
                    f.writeText(content, StandardCharsets.UTF_8)
                    tmp.delete()
                }
            }
        }
        lastLoadedFilePath = f.absolutePath
        lastLoadedModifiedMs = f.lastModified()
        lastLoadedLength = f.length()
        lastStatCheckMs = SystemClockProvider.nowMs()
    }

    @JvmOverloads
    fun buildCandidate(
        command: UserDirectCommand,
        nowMillis: Long = SystemClockProvider.nowMs(),
        clipboardText: String = "",
        lastCommittedText: String = "",
        incognito: Boolean = false,
        zoneId: ZoneId = ZoneId.of("Asia/Shanghai"),
        codePrefixHint: String = "",
        dateOffsetDays: Int = 0
    ): EnhancedCandidate? {
        val displayHint = buildString {
            if (codePrefixHint.isNotEmpty()) append(codePrefixHint)
            append(command.code)
        }
        return when (command.actionType) {
            DirectCommandActionType.TEXT_TEMPLATE -> {
                val expanded = SnippetTemplateExpander.expand(
                    template = command.payload,
                    nowMillis = nowMillis,
                    clipboardText = clipboardText,
                    incognito = incognito,
                    zoneId = zoneId,
                    lastCommittedText = lastCommittedText,
                    dateOffsetDays = dateOffsetDays
                )
                val singleLine = expanded.text.replace(Regex("\\s+"), " ").trim()
                val isLiveDateTime = command.code in LIVE_DATE_TIME_CODES &&
                    SnippetTemplateExpander.hasDynamicDateTimePlaceholder(command.payload)
                val title = if (isLiveDateTime && singleLine.isNotEmpty()) {
                    if (singleLine.length > 28) singleLine.take(28) + "…" else singleLine
                } else {
                    command.label.ifBlank {
                        if (singleLine.length > 28) singleLine.take(28) + "…" else singleLine
                    }
                }
                val hint = if (isLiveDateTime) {
                    command.label.ifBlank { displayHint }
                } else {
                    displayHint
                }
                EnhancedCandidate(
                    displayText = title,
                    commitText = expanded.text,
                    codeHint = hint,
                    action = expanded.toCommitAction()
                )
            }

            DirectCommandActionType.OPEN_URL -> {
                val finalUrl = DirectCommandSafety.expandUrlTemplate(
                    urlTemplate = command.payload,
                    clipboardText = clipboardText,
                    lastCommittedText = lastCommittedText,
                    incognito = incognito
                ) ?: return null
                EnhancedCandidate(
                    displayText = command.label.ifBlank { finalUrl },
                    commitText = "",
                    codeHint = "网址 · $displayHint",
                    action = CommitAction.OpenUrl(finalUrl)
                )
            }

            DirectCommandActionType.OPEN_LOCAL_PATH -> {
                if (!DirectCommandSafety.isSafeLocalPath(command.payload)) return null
                EnhancedCandidate(
                    displayText = command.label.ifBlank { command.payload },
                    commitText = "",
                    codeHint = "路径 · $displayHint",
                    action = CommitAction.OpenLocalPath(command.payload)
                )
            }

            DirectCommandActionType.OPEN_SYSTEM_TOOL -> {
                val tool = command.systemTool ?: return null
                EnhancedCandidate(
                    displayText = command.label.ifBlank {
                        when (tool) {
                            SafeSystemTool.CALCULATOR -> "计算器"
                            SafeSystemTool.TEXT_EDITOR -> "文本编辑器"
                        }
                    },
                    commitText = "",
                    codeHint = "工具 · $displayHint",
                    action = CommitAction.OpenSystemTool(tool)
                )
            }

            DirectCommandActionType.LAUNCH_APP -> {
                if (!DirectCommandSafety.isSafeAppTarget(command.payload)) return null
                val fallbackName = command.payload.trimEnd('/', '\\')
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .removeSuffix(".exe")
                    .removeSuffix(".EXE")
                    .removeSuffix(".app")
                    .removeSuffix(".APP")
                EnhancedCandidate(
                    displayText = command.label.ifBlank { fallbackName.ifBlank { command.payload } },
                    commitText = "",
                    codeHint = "程序 · $displayHint",
                    action = CommitAction.LaunchApp(command.payload)
                )
            }

            DirectCommandActionType.IME_TOGGLE -> {
                val toggle = command.imeToggle ?: return null
                EnhancedCandidate(
                    displayText = command.label.ifBlank { toggle.name },
                    commitText = "",
                    codeHint = "开关 · $displayHint",
                    action = CommitAction.Command(toggle, command.payload)
                )
            }

            DirectCommandActionType.EDITOR_ACTION -> {
                val customSeq = if (command.payload.isNotBlank()) {
                    EditorActionSequence.parseOrNull(command.payload)
                } else {
                    null
                }
                if (customSeq != null) {
                    val expandedSeq = customSeq.expandTextTemplates { rawText ->
                        SnippetTemplateExpander.expand(
                            template = rawText,
                            nowMillis = nowMillis,
                            clipboardText = clipboardText,
                            incognito = incognito,
                            zoneId = zoneId,
                            lastCommittedText = lastCommittedText,
                            dateOffsetDays = dateOffsetDays
                        ).text
                    }
                    EnhancedCandidate(
                        displayText = command.label.ifBlank { expandedSeq.formatCompactLabel() },
                        commitText = "",
                        codeHint = "按键 · $displayHint",
                        action = CommitAction.EditorSequence(expandedSeq)
                    )
                } else {
                    val ed = command.editorAction ?: return null
                    EnhancedCandidate(
                        displayText = command.label.ifBlank { editorActionDisplayLabel(ed) },
                        commitText = "",
                        codeHint = "按键 · $displayHint",
                        action = CommitAction.EditorAction(ed)
                    )
                }
            }
        }
    }

    companion object {
        const val FILE_NAME = "direct_commands.yaml"

        fun normalizeCode(raw: String): String =
            raw.trim().trimStart('/', ';', '；').lowercase(Locale.ROOT)

        fun normalizeAndValidate(cmd: UserDirectCommand): UserDirectCommand? {
            val cleanCode = normalizeCode(cmd.code)
            if (cleanCode.isEmpty() || !cleanCode.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' }) {
                return null
            }
            if (cmd.scope == CommandScope.SCHEMA_BOUND && cmd.boundSchemaId.isNullOrBlank()) {
                return null
            }
            when (cmd.actionType) {
                DirectCommandActionType.OPEN_URL -> {
                    if (!DirectCommandSafety.isSafeHttpUrl(cmd.payload)) return null
                }
                DirectCommandActionType.OPEN_LOCAL_PATH -> {
                    if (!DirectCommandSafety.isSafeLocalPath(cmd.payload)) return null
                }
                DirectCommandActionType.OPEN_SYSTEM_TOOL -> {
                    if (cmd.systemTool == null) return null
                }
                DirectCommandActionType.LAUNCH_APP -> {
                    if (!DirectCommandSafety.isSafeAppTarget(cmd.payload)) return null
                }
                DirectCommandActionType.IME_TOGGLE -> {
                    if (cmd.imeToggle == null) return null
                }
                DirectCommandActionType.EDITOR_ACTION -> {
                    val hasPayloadSeq = cmd.payload.isNotBlank()
                    if (hasPayloadSeq) {
                        if (EditorActionSequence.parseOrNull(cmd.payload) == null) return null
                    } else if (cmd.editorAction == null) {
                        return null
                    }
                }
                DirectCommandActionType.TEXT_TEMPLATE -> {
                    if (cmd.payload.isEmpty()) return null
                }
            }
            val normalizedPayload = if (cmd.actionType == DirectCommandActionType.EDITOR_ACTION && cmd.payload.isNotBlank()) {
                EditorActionSequence.parseOrNull(cmd.payload)?.toCanonicalDsl() ?: cmd.payload.trim()
            } else {
                cmd.payload
            }
            val cleanBound = cmd.boundSchemaId?.trim()?.ifEmpty { null }
            val resolvedId = cmd.id.trim().ifEmpty {
                computeStableFallbackId(
                    code = cleanCode,
                    scope = cmd.scope,
                    boundSchemaId = cleanBound,
                    actionType = cmd.actionType,
                    payload = normalizedPayload,
                    systemTool = cmd.systemTool,
                    editorAction = cmd.editorAction,
                    imeToggle = cmd.imeToggle
                )
            }
            return cmd.copy(
                code = cleanCode,
                label = cmd.label.trim(),
                payload = normalizedPayload,
                boundSchemaId = cleanBound,
                id = resolvedId
            )
        }

        fun editorActionDisplayLabel(action: SafeEditorAction): String =
            EditorActionSequence.presetDisplayLabel(action)

        private fun computeStableFallbackId(
            code: String,
            scope: CommandScope,
            boundSchemaId: String?,
            actionType: DirectCommandActionType,
            payload: String,
            systemTool: SafeSystemTool?,
            editorAction: SafeEditorAction?,
            imeToggle: DirectCommandType?
        ): String {
            val raw = listOf(
                scope.name,
                boundSchemaId.orEmpty(),
                code,
                actionType.name,
                payload,
                systemTool?.name.orEmpty(),
                editorAction?.name.orEmpty(),
                imeToggle?.name.orEmpty()
            ).joinToString("|")
            return "dc_${Integer.toHexString(raw.hashCode())}_${code}"
        }

        fun serializeYaml(commands: List<UserDirectCommand>): String = buildString {
            appendLine("# TypeFree Direct Commands Registry (UTF-8)")
            appendLine("version: 1")
            if (commands.isEmpty()) {
                appendLine("commands: []")
            } else {
                appendLine("commands:")
                for (cmd in commands) {
                    appendLine("  - code: \"${escapeYaml(cmd.code)}\"")
                    if (cmd.id.isNotBlank()) {
                        appendLine("    id: \"${escapeYaml(cmd.id)}\"")
                    }
                    appendLine("    label: \"${escapeYaml(cmd.label)}\"")
                    appendLine("    scope: \"${cmd.scope.name}\"")
                    appendLine("    action_type: \"${cmd.actionType.name}\"")
                    if (cmd.payload.isNotEmpty()) {
                        appendLine("    payload: \"${escapeYaml(cmd.payload)}\"")
                    }
                    if (!cmd.boundSchemaId.isNullOrBlank()) {
                        appendLine("    bound_schema_id: \"${escapeYaml(cmd.boundSchemaId)}\"")
                    }
                    if (cmd.systemTool != null) {
                        appendLine("    system_tool: \"${cmd.systemTool.name}\"")
                    }
                    if (cmd.editorAction != null) {
                        appendLine("    editor_action: \"${cmd.editorAction.name}\"")
                    }
                    if (cmd.imeToggle != null) {
                        appendLine("    ime_toggle: \"${cmd.imeToggle.name}\"")
                    }
                    appendLine("    enabled: ${cmd.enabled}")
                }
            }
        }

        fun parseYaml(yamlContent: String): List<UserDirectCommand> {
            val result = ArrayList<UserDirectCommand>()
            var inCommands = false
            var currentMap: MutableMap<String, String>? = null

            fun flushCurrent() {
                val map = currentMap ?: return
                currentMap = null
                val code = map["code"].orEmpty()
                val actionType = map["action_type"]?.let { raw ->
                    DirectCommandActionType.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                } ?: return
                val scope = map["scope"]?.let { raw ->
                    CommandScope.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                } ?: CommandScope.SLASH_GLOBAL
                val systemTool = map["system_tool"]?.let { raw ->
                    SafeSystemTool.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                }
                val editorAction = map["editor_action"]?.let { raw ->
                    SafeEditorAction.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                }
                val imeToggle = map["ime_toggle"]?.let { raw ->
                    DirectCommandType.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                }
                val enabled = map["enabled"]?.toBooleanStrictOrNull() ?: true
                val candidate = UserDirectCommand(
                    code = code,
                    label = map["label"].orEmpty(),
                    scope = scope,
                    actionType = actionType,
                    payload = map["payload"].orEmpty(),
                    boundSchemaId = map["bound_schema_id"]?.ifBlank { null },
                    systemTool = systemTool,
                    editorAction = editorAction,
                    imeToggle = imeToggle,
                    enabled = enabled,
                    id = map["id"].orEmpty()
                )
                normalizeAndValidate(candidate)?.let { result.add(it) }
            }

            for (rawLine in yamlContent.lineSequence()) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val indent = rawLine.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                if (indent == 0) {
                    flushCurrent()
                    inCommands = (trimmed == "commands:")
                    continue
                }
                if (!inCommands) continue
                if (trimmed.startsWith("- ")) {
                    flushCurrent()
                    currentMap = LinkedHashMap()
                    parseKeyValueInto(trimmed.removePrefix("- ").trim(), currentMap!!)
                } else if (currentMap != null) {
                    parseKeyValueInto(trimmed, currentMap!!)
                }
            }
            flushCurrent()
            return result
        }

        private val LIVE_DATE_TIME_CODES: Set<String> = setOf("orq", "rq", "ouj", "sj", "nl")

        private fun parseKeyValueInto(line: String, out: MutableMap<String, String>) {
            val colon = line.indexOf(':')
            if (colon <= 0) return
            val key = line.substring(0, colon).trim()
            val value = unquoteYaml(line.substring(colon + 1).trim())
            if (key.isNotEmpty()) {
                out[key] = value
            }
        }

        private fun escapeYaml(value: String): String {
            val sb = StringBuilder(value.length + 4)
            for (ch in value) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun unquoteYaml(raw: String): String {
            val t = raw.trim()
            if (t.length >= 2 && t.startsWith('"') && t.endsWith('"')) {
                val inner = t.substring(1, t.length - 1)
                val sb = StringBuilder(inner.length)
                var i = 0
                while (i < inner.length) {
                    val ch = inner[i]
                    if (ch == '\\' && i + 1 < inner.length) {
                        when (val nxt = inner[i + 1]) {
                            '\\' -> sb.append('\\')
                            '"' -> sb.append('"')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            else -> sb.append(nxt)
                        }
                        i += 2
                    } else {
                        sb.append(ch)
                        i++
                    }
                }
                return sb.toString()
            }
            if (t.length >= 2 && t.startsWith('\'') && t.endsWith('\'')) {
                return t.substring(1, t.length - 1).replace("''", "'")
            }
            return t
        }
    }
}
