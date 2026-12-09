package com.typefree.ime.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.typefree.ime.localai.ProcessUtil
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLException

/**
 * Diagnostic ring-buffer entry containing strictly non-PII operational metadata
 * (lifecycle transitions, target package names, booleans, node counts, durations in ms,
 * window inset coordinates, and sanitized exception types).
 */
data class ImeDiagnosticEvent(
    val timestampMs: Long,
    val category: String,
    val event: String,
    val detail: String = ""
)

/**
 * Thread-safe dual-slot fixed-capacity ring-buffer diagnostic logger:
 * - High-frequency window/insets categories (`IME_LIFECYCLE`, `IME_INSETS`, `AUTOFILL`) live in
 *   their own [MAX_LIFECYCLE_EVENTS]-entry slot so rapid focus/inset callbacks never evict
 *   critical troubleshooting events.
 * - Core troubleshooting categories (voice, audio, ASR/LLM fallback, `:local_ai`, commit,
 *   bubble, accessibility, Rime, crash) live in a dedicated
 *   [MAX_CORE_EVENTS]-entry slot.
 *
 * Strict Zero-PII Guarantee:
 * - Runtime events stay purely in memory (only uncaught crashes atomically overwrite a single
 *   sanitized `filesDir/diagnostics/last_crash.txt` capped at 24 KB).
 * - Never accepts user input text, candidate words, clipboard content, or chat messages.
 * - Applies defense-in-depth scrubbing ([sanitizeDetail], [sanitizeThrowable], [redactSecretsOnly])
 *   to strip credentials, tokens, `http(s)/ws(s)` query strings, emails, quoted strings,
 *   6+ digit numbers (OTP/phone/ID), and CJK user text.
 */
object ImeDiagnosticLogger {

    const val MAX_LIFECYCLE_EVENTS: Int = 80
    const val MAX_CORE_EVENTS: Int = 200
    const val MAX_EVENTS: Int = MAX_LIFECYCLE_EVENTS + MAX_CORE_EVENTS
    private const val MAX_CATEGORY_LEN: Int = 28
    private const val MAX_EVENT_LEN: Int = 48
    private const val MAX_DETAIL_LEN: Int = 180
    private const val MAX_CRASH_BYTES: Int = 24 * 1024
    private const val CRASH_DIR_NAME: String = "diagnostics"
    private const val CRASH_FILE_NAME: String = "last_crash.txt"
    private const val APP_PACKAGE_PREFIX: String = "com.typefree."

    private val LIFECYCLE_CATEGORIES: Set<String> = setOf(
        "IME_LIFECYCLE",
        "IME_INSETS",
        "AUTOFILL"
    )

    private data class SequencedEvent(
        val seq: Long,
        val event: ImeDiagnosticEvent
    )

    private val lock = Any()
    private val lifecycleBuffer = arrayOfNulls<SequencedEvent>(MAX_LIFECYCLE_EVENTS)
    private var lifecycleHead: Int = 0
    private var lifecycleSize: Int = 0
    private val coreBuffer = arrayOfNulls<SequencedEvent>(MAX_CORE_EVENTS)
    private var coreHead: Int = 0
    private var coreSize: Int = 0
    private var seqCounter: Long = 0L
    private val runtimeState = LinkedHashMap<String, String>()

    private val sessionSeq = AtomicInteger(ThreadLocalRandom.current().nextInt(0x10000))
    private val crashHandlerInstalled = AtomicBoolean(false)

    private val whitespaceRegex = Regex("[\\r\\n\\t]+")
    private val multiSpaceRegex = Regex(" {2,}")
    private val urlQueryRegex = Regex("(?i)((?:https?|wss?)://[^\\s?#]+)\\?[^\\s]*")
    private val secretTokenRegex = Regex(
        "(?i)(bearer\\s+[A-Za-z0-9._~+/=-]+|sk-[A-Za-z0-9_-]{6,}|AIza[A-Za-z0-9_-]{8,}|(?:\\bapi[_-]?key|\\bkey|\\btoken|\\bsecret|\\bpassword|\\bauthorization)\\s*[:=]\\s*[^\\s,;]+)"
    )
    private val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val quotedLiteralRegex = Regex("(\"[^\"]*\"|'[^']*'|「[^」]*」|“[^”]*”)")
    private val longDigitsRegex = Regex("\\b\\d{6,}\\b")
    private val cjkCharsRegex = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}]+")
    private val unsafeKeyCharsRegex = Regex("[^A-Za-z0-9_.:/-]")
    private val httpStatusRegex = Regex("(?i)(?:http\\s+|\\(|status\\s*[:=]\\s*|code\\s*[:=]\\s*|错误\\s*\\()([45]\\d\\d)\\b")

    fun record(category: String, event: String, detail: String = "") {
        recordAt(
            timestampMs = System.currentTimeMillis(),
            category = category,
            event = event,
            detail = detail
        )
    }

    internal fun recordAt(
        timestampMs: Long,
        category: String,
        event: String,
        detail: String = ""
    ) {
        val safeCategory = sanitizeKeyToken(category, MAX_CATEGORY_LEN).ifEmpty { "UNKNOWN" }
        val safeEvent = sanitizeKeyToken(event, MAX_EVENT_LEN).ifEmpty { "unknown" }
        val safeDetail = sanitizeDetail(detail, MAX_DETAIL_LEN)
        val entry = ImeDiagnosticEvent(
            timestampMs = timestampMs,
            category = safeCategory,
            event = safeEvent,
            detail = safeDetail
        )
        synchronized(lock) {
            val seqEntry = SequencedEvent(seq = ++seqCounter, event = entry)
            if (safeCategory in LIFECYCLE_CATEGORIES) {
                lifecycleBuffer[lifecycleHead] = seqEntry
                lifecycleHead = (lifecycleHead + 1) % MAX_LIFECYCLE_EVENTS
                if (lifecycleSize < MAX_LIFECYCLE_EVENTS) {
                    lifecycleSize += 1
                }
            } else {
                coreBuffer[coreHead] = seqEntry
                coreHead = (coreHead + 1) % MAX_CORE_EVENTS
                if (coreSize < MAX_CORE_EVENTS) {
                    coreSize += 1
                }
            }
        }
    }

    fun snapshotEvents(): List<ImeDiagnosticEvent> {
        synchronized(lock) {
            val total = lifecycleSize + coreSize
            if (total == 0) return emptyList()
            val merged = ArrayList<SequencedEvent>(total)
            appendRingLocked(lifecycleBuffer, lifecycleHead, lifecycleSize, merged)
            appendRingLocked(coreBuffer, coreHead, coreSize, merged)
            merged.sortWith(compareBy<SequencedEvent> { it.event.timestampMs }.thenBy { it.seq })
            return merged.map { it.event }
        }
    }

    private fun appendRingLocked(
        ring: Array<SequencedEvent?>,
        head: Int,
        count: Int,
        out: MutableList<SequencedEvent>
    ) {
        if (count == 0) return
        val start = if (count < ring.size) 0 else head
        for (i in 0 until count) {
            val idx = (start + i) % ring.size
            ring[idx]?.let { out.add(it) }
        }
    }

    fun size(): Int = synchronized(lock) { lifecycleSize + coreSize }

    fun lifecycleSize(): Int = synchronized(lock) { lifecycleSize }

    fun coreSize(): Int = synchronized(lock) { coreSize }

    fun updateRuntimeState(entries: Map<String, String>) {
        if (entries.isEmpty()) return
        synchronized(lock) {
            for ((rawKey, rawVal) in entries) {
                val key = sanitizeKeyToken(rawKey, maxLen = 40)
                if (key.isNotEmpty()) {
                    runtimeState[key] = sanitizeDetail(rawVal, maxLen = 96)
                }
            }
        }
    }

    fun updateRuntimeStateEntry(key: String, value: String) {
        val safeKey = sanitizeKeyToken(key, maxLen = 40)
        if (safeKey.isEmpty()) return
        val safeVal = sanitizeDetail(value, maxLen = 96)
        synchronized(lock) {
            if (runtimeState[safeKey] != safeVal) {
                runtimeState[safeKey] = safeVal
            }
        }
    }

    fun snapshotRuntimeState(): Map<String, String> = synchronized(lock) {
        LinkedHashMap(runtimeState)
    }

    fun clear() {
        synchronized(lock) {
            lifecycleBuffer.fill(null)
            lifecycleHead = 0
            lifecycleSize = 0
            coreBuffer.fill(null)
            coreHead = 0
            coreSize = 0
            seqCounter = 0L
            runtimeState.clear()
        }
    }

    /**
     * Generates a thread-safe 4-hex-digit short session ID (`#a3f2`) used to correlate
     * user-visible error banners with structured `VOICE_RESULT` / `AUDIO_SUMMARY` events.
     */
    fun nextShortSessionId(): String {
        val next = sessionSeq.addAndGet(0x9E37) and 0xFFFF
        return String.format(Locale.US, "#%04x", next)
    }

    /**
     * Maps an endpoint URL to a coarse privacy-safe bucket so private reverse-proxy hostnames
     * are never exposed in exported diagnostics.
     */
    fun maskEndpointHost(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "default"
        val withoutScheme = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed.substring(8)
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed.substring(7)
            trimmed.startsWith("wss://", ignoreCase = true) -> trimmed.substring(6)
            trimmed.startsWith("ws://", ignoreCase = true) -> trimmed.substring(5)
            else -> trimmed
        }
        val authority = withoutScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
            .trim()
        if (authority.isEmpty()) return "default"
        val host = if (authority.startsWith("[")) {
            authority.substringAfter('[').substringBefore(']')
        } else {
            authority.substringBefore(':')
        }.trim().lowercase(Locale.US)
        if (host.isEmpty()) return "default"

        if (isLanOrLocalHost(host)) return "lan"

        return when {
            matchesHostDomain(host, "googleapis.com") -> "googleapis"
            matchesHostDomain(host, "deepseek.com") -> "deepseek"
            matchesHostDomain(host, "siliconflow.cn") ||
                matchesHostDomain(host, "siliconflow.com") -> "siliconflow"
            matchesHostDomain(host, "aliyuncs.com") -> "dashscope"
            matchesHostDomain(host, "bytedance.com") ||
                matchesHostDomain(host, "volces.com") ||
                matchesHostDomain(host, "volcengine.com") -> "bytedance"
            matchesHostDomain(host, "openai.com") -> "openai"
            matchesHostDomain(host, "groq.com") -> "groq"
            else -> "custom_proxy"
        }
    }

    private fun matchesHostDomain(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    private fun isLanOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "::1" || host == "0.0.0.0") return true
        if (host.endsWith(".local") || host.endsWith(".lan")) return true
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")) return true
        if (host.startsWith("172.")) {
            val secondOctet = host.removePrefix("172.").substringBefore('.').toIntOrNull()
            if (secondOctet != null && secondOctet in 16..31) return true
        }
        return false
    }

    /**
     * Redacts secret tokens and `http(s)/ws(s)` URL query strings while keeping CJK text and
     * newlines readable (used for API connectivity error copy).
     */
    fun redactSecretsOnly(raw: String, maxLen: Int = 600): String {
        if (raw.isBlank()) return ""
        var cleaned = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
        cleaned = urlQueryRegex.replace(cleaned, "$1?[REDACTED_QUERY]")
        cleaned = secretTokenRegex.replace(cleaned, "[REDACTED_SECRET]")
        return if (cleaned.length <= maxLen) {
            cleaned
        } else {
            cleaned.substring(0, maxLen)
        }
    }

    /**
     * Classifies a voice/network/local-AI failure into a stable ASCII error code suitable for
     * both user-facing error banners (`E:HTTP_401 #a3f2`) and Zero-PII diagnostic events.
     */
    fun classifyVoiceErrorCode(error: Throwable?, fallbackCode: String = "E:UNKNOWN"): String {
        if (error == null) return fallbackCode
        val chain = collectThrowableChain(error)
        val combinedText = chain.joinToString(" | ") { t ->
            "${t::class.java.simpleName} ${t.message.orEmpty()}"
        }
        val lower = combinedText.lowercase(Locale.US)

        // 1. Offline / secure field policy blocks
        if (lower.contains("纯离线锁") || lower.contains("offline_only") ||
            lower.contains("secure_field") || lower.contains("安全输入域")
        ) {
            return "E:OFFLINE_LOCK"
        }

        // 2. Missing API key / token
        val mentionsCredential = lower.contains("api key") || lower.contains("access token") || lower.contains("密钥")
        val mentionsMissing = lower.contains("填写") || lower.contains("未配置") || lower.contains("尚未配置") ||
            lower.contains("blank") || lower.contains("missing") || lower.contains("empty")
        if (mentionsCredential && mentionsMissing) {
            return "E:NO_KEY"
        }

        // 3. Explicit HTTP 401/403/429/5XX status codes take priority over generic IO/WS errors
        val statusCode = httpStatusRegex.findAll(combinedText)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .firstOrNull { it in 400..599 }
        when {
            statusCode == 401 -> return "E:HTTP_401"
            statusCode == 403 -> return "E:HTTP_403"
            statusCode == 429 -> return "E:HTTP_429"
            statusCode != null && statusCode in 500..599 -> return "E:HTTP_5XX"
        }

        // 4. Local AI / IPC failures
        if (lower.contains("离线推理") || lower.contains("local_ai") || lower.contains("本机语音模型") ||
            lower.contains("sherpa") || lower.contains("llama") ||
            chain.any { it::class.java.simpleName == "DeadObjectException" || it::class.java.simpleName == "RemoteException" }
        ) {
            return "E:LOCAL_AI_ERR"
        }

        // 5. WebSocket timeout & handshake failures
        if (lower.contains("收尾超时") || lower.contains("尾包等待超时") || lower.contains("ws_timeout") ||
            ((lower.contains("live") || lower.contains("流式") || lower.contains("websocket")) &&
                (lower.contains("超时") || lower.contains("timeout")))
        ) {
            return "E:WS_TIMEOUT"
        }
        if (lower.contains("expected http 101") || lower.contains("http 200") ||
            lower.contains("流式连接失败") || lower.contains("连接已关闭") ||
            ((lower.contains("websocket") || lower.contains("wss")) &&
                (lower.contains("handshake") || lower.contains("upgrade")))
        ) {
            return "E:WS_HANDSHAKE"
        }

        // 6. General network / TLS / IO errors
        if (chain.any {
                it is UnknownHostException ||
                    it is ConnectException ||
                    it is SocketTimeoutException ||
                    it is SSLException ||
                    it is IOException
            } || lower.contains("timeout") || lower.contains("超时") || lower.contains("网络")
        ) {
            return "E:NET_IO"
        }

        return fallbackCode
    }

    private fun collectThrowableChain(root: Throwable): List<Throwable> {
        val out = ArrayList<Throwable>(6)
        val queue = ArrayDeque<Throwable>()
        val seen = HashSet<Throwable>()
        queue.addLast(root)
        while (queue.isNotEmpty() && out.size < 8) {
            val curr = queue.removeFirst()
            if (!seen.add(curr)) continue
            out.add(curr)
            curr.cause?.let { if (it !in seen) queue.addLast(it) }
            for (sup in curr.suppressed) {
                if (sup !in seen) queue.addLast(sup)
            }
        }
        return out
    }

    /**
     * Idempotently registers a default [Thread.UncaughtExceptionHandler] that atomically overwrites
     * a single sanitized `filesDir/diagnostics/last_crash.txt` (<= 24 KB) and always delegates to
     * the previous handler in `finally`.
     */
    fun installCrashSnapshotHandler(context: Context) {
        if (!crashHandlerInstalled.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        val processLabel = if (ProcessUtil.isLocalAiProcess(appContext)) "local_ai" else "main"
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val targetFile = resolveCrashFile(appContext)
                writeCrashSnapshotToFile(
                    file = targetFile,
                    threadName = thread.name,
                    throwable = throwable,
                    processLabel = processLabel
                )
            } catch (_: Throwable) {
                // Never mask or throw from inside crash persistence
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun resolveCrashFile(context: Context): File =
        File(File(context.filesDir, CRASH_DIR_NAME), CRASH_FILE_NAME)

    internal fun writeCrashSnapshotToFile(
        file: File,
        threadName: String,
        throwable: Throwable,
        nowMs: Long = System.currentTimeMillis(),
        processLabel: String = "main"
    ) {
        val safeProc = sanitizeKeyToken(processLabel, maxLen = 24).ifEmpty { "main" }
        val safeThread = sanitizeDetail(threadName, maxLen = 48).ifEmpty { "unknown" }
        val safeErr = sanitizeThrowable(throwable)
        val appFrames = throwable.stackTrace
            .filter { it.className.startsWith(APP_PACKAGE_PREFIX) }
            .take(12)
        val chosenFrames = if (appFrames.isNotEmpty()) {
            appFrames
        } else {
            throwable.stackTrace.take(6).toList()
        }
        val tailEvents = snapshotEvents().takeLast(30)

        val content = buildString(2048) {
            append("crashAt: ").appendLine(formatIsoUtc(nowMs))
            append("process: ").appendLine(safeProc)
            append("thread: ").appendLine(safeThread)
            append("exception: ").appendLine(safeErr)
            if (chosenFrames.isNotEmpty()) {
                appendLine("stack:")
                for (frame in chosenFrames) {
                    val fileName = frame.fileName?.let { sanitizeKeyToken(it, 48) } ?: "Unknown"
                    append("  at ")
                        .append(sanitizeKeyToken(frame.className, 96))
                        .append('.')
                        .append(sanitizeKeyToken(frame.methodName, 48))
                        .append('(')
                        .append(fileName)
                        .append(':')
                        .append(frame.lineNumber)
                        .appendLine(')')
                }
            }
            if (tailEvents.isNotEmpty()) {
                appendLine("tailEvents:")
                for (ev in tailEvents) {
                    append("  ")
                        .append(formatIsoUtc(ev.timestampMs))
                        .append(" | ")
                        .append(ev.category)
                        .append(" | ")
                        .append(ev.event)
                    if (ev.detail.isNotEmpty()) {
                        append(" | ").append(ev.detail)
                    }
                    appendLine()
                }
            }
        }

        val cappedBytes = content.toByteArray(Charsets.UTF_8).let { bytes ->
            if (bytes.size <= MAX_CRASH_BYTES) bytes else bytes.copyOf(MAX_CRASH_BYTES)
        }
        file.parentFile?.mkdirs()
        val tmpFile = File(file.parentFile, "${file.name}.tmp")
        tmpFile.writeBytes(cappedBytes)
        if (!tmpFile.renameTo(file)) {
            file.writeBytes(cappedBytes)
            runCatching { tmpFile.delete() }
        }
    }

    fun readLastCrashSummary(context: Context?): String {
        if (context == null) return ""
        return runCatching {
            readCrashSummaryFromFile(resolveCrashFile(context.applicationContext ?: context))
        }.getOrDefault("")
    }

    internal fun readCrashSummaryFromFile(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        return runCatching {
            val bytes = file.readBytes()
            val capped = if (bytes.size <= MAX_CRASH_BYTES) bytes else bytes.copyOf(MAX_CRASH_BYTES)
            String(capped, Charsets.UTF_8).trim()
        }.getOrDefault("")
    }

    /**
     * Collects recent process exit reasons (LMK / native crash / ANR / Java crash) on Android 11+
     * (`API 30+`) for both main and `:local_ai` processes. Zero runtime cost until exported.
     */
    fun collectProcessExitSummary(context: Context?): List<String> {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return emptyList()
            val pkg = context.packageName
            val infos = am.getHistoricalProcessExitReasons(pkg, 0, 6)
            infos.map { info -> formatExitInfo(info, pkg) }
        }.getOrDefault(emptyList())
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun formatExitInfo(info: ApplicationExitInfo, pkgName: String): String {
        val rawProc = info.processName.orEmpty()
        val shortProc = when {
            rawProc == pkgName -> "main"
            rawProc.startsWith("$pkgName:") -> rawProc.removePrefix("$pkgName:")
            rawProc.isBlank() -> "unknown"
            else -> sanitizeKeyToken(rawProc.substringAfterLast(':'), 24)
        }
        val reasonName = when (info.reason) {
            ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
            ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
            ApplicationExitInfo.REASON_CRASH -> "CRASH"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
            ApplicationExitInfo.REASON_ANR -> "ANR"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAIL"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERM_CHANGE"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESS_RES"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQ"
            ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOP"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEP_DIED"
            ApplicationExitInfo.REASON_OTHER -> "OTHER"
            ApplicationExitInfo.REASON_FREEZER -> "FREEZER"
            else -> "CODE_${info.reason}"
        }
        val pssMb = (info.pss / 1024L).coerceAtLeast(0L)
        val rssMb = (info.rss / 1024L).coerceAtLeast(0L)
        return "proc=$shortProc reason=$reasonName status=${info.status} pssMb=$pssMb rssMb=$rssMb time=${formatIsoUtc(info.timestamp)}"
    }

    fun exportSnapshot(
        appVersion: String,
        deviceSummary: String,
        extraState: Map<String, String> = emptyMap(),
        processExits: List<String> = emptyList(),
        lastCrashSummary: String = ""
    ): String {
        val nowMs = System.currentTimeMillis()
        val events = snapshotEvents()
        val (lcCount, coreCount) = synchronized(lock) { lifecycleSize to coreSize }
        val safeVersion = sanitizeDetail(appVersion, maxLen = 64).ifEmpty { "unknown" }
        val safeDevice = sanitizeDetail(deviceSummary, maxLen = 96).ifEmpty { "unknown" }

        return buildString(512 + events.size * 96 + lastCrashSummary.length.coerceAtMost(4096)) {
            appendLine("=== TypeFree IME Diagnostic Snapshot (Zero-PII Memory Ring Buffer) ===")
            append("generatedAt: ").appendLine(formatIsoUtc(nowMs))
            append("appVersion: ").appendLine(safeVersion)
            append("device: ").appendLine(safeDevice)
            append("eventsCount: ").append(events.size).append('/').append(MAX_EVENTS)
                .append(" (core=").append(coreCount).append('/').append(MAX_CORE_EVENTS)
                .append(", lifecycle=").append(lcCount).append('/').append(MAX_LIFECYCLE_EVENTS)
                .appendLine(')')
            if (extraState.isNotEmpty()) {
                appendLine("[state]")
                for ((rawKey, rawVal) in extraState) {
                    val key = sanitizeKeyToken(rawKey, maxLen = 40)
                    if (key.isNotEmpty()) {
                        val value = sanitizeDetail(rawVal, maxLen = 96)
                        append(key).append('=').appendLine(value)
                    }
                }
            }
            if (processExits.isNotEmpty()) {
                appendLine("[process_exits]")
                for (exitLine in processExits.take(6)) {
                    val safeLine = sanitizeDetail(exitLine, maxLen = 180)
                    if (safeLine.isNotEmpty()) {
                        appendLine(safeLine)
                    }
                }
            }
            if (lastCrashSummary.isNotBlank()) {
                appendLine("[last_crash]")
                val lines = lastCrashSummary.replace("\r\n", "\n").lineSequence().take(60)
                for (line in lines) {
                    val safeLine = redactSecretsOnly(line, maxLen = 180)
                    if (safeLine.isNotEmpty()) {
                        appendLine(safeLine)
                    }
                }
            }
            appendLine("[events]")
            if (events.isEmpty()) {
                appendLine("(empty)")
            } else {
                for (ev in events) {
                    append(formatIsoUtc(ev.timestampMs))
                    append(" | ")
                    append(ev.category)
                    append(" | ")
                    append(ev.event)
                    if (ev.detail.isNotEmpty()) {
                        append(" | ")
                        append(ev.detail)
                    }
                    appendLine()
                }
            }
        }
    }

    fun sanitizeThrowable(throwable: Throwable): String {
        val clsName = throwable::class.java.simpleName.ifBlank {
            throwable::class.java.name.substringAfterLast('.')
        }.ifBlank { "Throwable" }
        val rawMsg = throwable.message?.trim().orEmpty()
        if (rawMsg.isEmpty()) return clsName
        val scrubbed = sanitizeDetail(
            raw = cjkCharsRegex.replace(rawMsg, "[CJK]"),
            maxLen = 96
        )
        return if (scrubbed.isEmpty()) clsName else "$clsName($scrubbed)"
    }

    fun sanitizeDetail(raw: String, maxLen: Int = MAX_DETAIL_LEN): String {
        if (raw.isBlank()) return ""
        var cleaned = whitespaceRegex.replace(raw, " ").trim()
        cleaned = urlQueryRegex.replace(cleaned, "$1?[REDACTED_QUERY]")
        cleaned = secretTokenRegex.replace(cleaned, "[REDACTED_SECRET]")
        cleaned = emailRegex.replace(cleaned, "[REDACTED_EMAIL]")
        cleaned = quotedLiteralRegex.replace(cleaned, "[REDACTED_TEXT]")
        cleaned = longDigitsRegex.replace(cleaned, "[REDACTED_NUM]")
        cleaned = cjkCharsRegex.replace(cleaned, "[REDACTED_CJK]")
        cleaned = multiSpaceRegex.replace(cleaned, " ").trim()
        return if (cleaned.length <= maxLen) {
            cleaned
        } else {
            cleaned.substring(0, maxLen)
        }
    }

    private fun sanitizeKeyToken(raw: String, maxLen: Int): String {
        if (raw.isBlank()) return ""
        val cleaned = unsafeKeyCharsRegex.replace(raw.trim(), "_")
        return if (cleaned.length <= maxLen) cleaned else cleaned.substring(0, maxLen)
    }

    private fun formatIsoUtc(epochMs: Long): String {
        return runCatching { Instant.ofEpochMilli(epochMs).toString() }
            .getOrDefault(epochMs.toString())
    }
}
