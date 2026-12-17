package com.typefree.core.ime

import com.typefree.core.ime.coordinator.CommitAction
import com.typefree.core.ime.coordinator.ImeTypingSessionEngine
import com.typefree.core.ime.enhancer.CjkLatinSpacer
import com.typefree.core.ime.enhancer.DoubleTapPunctFlipTracker
import com.typefree.core.ime.policy.DesktopAppCompatPolicy
import com.typefree.core.ime.policy.DesktopAppCompatRule

/**
 * Virtual desktop host editor personas modeled after real-world macOS / Windows hosts
 * classified by [DesktopAppCompatPolicy].
 */
enum class VirtualHostPersona(val hostId: String) {
    /** Native editor (TextEdit / Notepad / Notes): synchronous context & no auto-pair conflict. */
    STANDARD_NATIVE("com.apple.TextEdit"),

    /**
     * Async Chromium / Electron / WebView host (WeChat / Feishu / Chrome):
     * - Reports `null` cursor context within 50ms of a pending focus switch.
     * - Can inject a stray native asynchronous Backspace right when preedit clears.
     */
    ASYNC_CHROMIUM_ELECTRON("com.tencent.xinWeChat"),

    /**
     * Code IDE host (VS Code / JetBrains):
     * - Natively auto-pairs `(` -> `()` with caret centered.
     * - Intercepts passthrough `Tab` keys for indentation / completion.
     */
    AUTO_PAIR_IDE("com.microsoft.VSCode")
}

/**
 * Key input event sent into [SimulatedHostImeDriver].
 */
data class SimKeyInput(
    val key: String,
    val ctrl: Boolean = false
)

/**
 * Output action produced by [SimulatedHostImeDriver] (mirrors real desktop `KeyEventResp` semantics).
 */
data class SimImeAction(
    val handled: Boolean,
    val commitText: String? = null,
    val moveCursorLeft: Int = 0,
    val deleteBackwardCount: Int = 0,
    val deleteForwardCount: Int = 0,
    val preedit: String? = null
)

/**
 * Controllable test clock for deterministic timing assertions (e.g. `DoubleTapPunctFlipTracker`, reedit window).
 */
class VirtualFakeClock(private var nowMs: Long = 10_000L) {
    fun now(): Long = nowMs
    fun advance(deltaMs: Long) {
        nowMs += deltaMs
    }
}

/**
 * Pure-Kotlin UTF-16 `CharArray` virtual host editor state machine with caret/selection tracking,
 * surrogate-pair & ZWJ/modifier-sequence grapheme-safe deletion, and realistic persona quirks.
 */
class VirtualHostEditorSimulator(
    val persona: VirtualHostPersona,
    initialText: String = ""
) {
    private var buf: CharArray = CharArray(maxOf(64, initialText.length * 2))
    private var len: Int = 0

    var selectionStart: Int = 0
        private set
    var selectionEnd: Int = 0
        private set

    /** Active marked text (IME preedit) currently displayed by the host. */
    var preedit: String = ""
        private set

    /** Remaining ms until an imminent focus change; <= 50ms causes Chromium to report null context. */
    var focusSwitchCountdownMs: Long? = null

    /** Armed for [VirtualHostPersona.ASYNC_CHROMIUM_ELECTRON] to emit a stray native Backspace on preedit clear. */
    var strayAsyncBackspaceOnPreeditClear: Boolean = false

    /** Number of stray async backspaces injected by the host. */
    var strayBackspaceInjectedCount: Int = 0
        private set

    /** Number of `Tab` keypresses intercepted by the host (e.g. IDE indentation). */
    var tabInterceptedCount: Int = 0
        private set

    init {
        if (initialText.isNotEmpty()) {
            insertText(initialText)
        }
    }

    val caret: Int
        get() = selectionStart

    fun text(): String = String(buf, 0, len)

    fun setCaret(utf16Offset: Int) {
        val clamped = utf16Offset.coerceIn(0, len)
        selectionStart = clamped
        selectionEnd = clamped
    }

    fun setSelection(start: Int, end: Int) {
        val s = start.coerceIn(0, len)
        val e = end.coerceIn(0, len)
        selectionStart = minOf(s, e)
        selectionEnd = maxOf(s, e)
    }

    /**
     * Text immediately preceding the caret as reported by the host's AX / TSF bridge.
     * For [VirtualHostPersona.ASYNC_CHROMIUM_ELECTRON], returns `null` during the 50ms pre-focus-switch window.
     */
    fun cursorBeforeText(): String? {
        if (persona == VirtualHostPersona.ASYNC_CHROMIUM_ELECTRON) {
            val countdown = focusSwitchCountdownMs
            if (countdown != null && countdown <= 50L) {
                return null
            }
        }
        return String(buf, 0, selectionStart)
    }

    fun setPreedit(newPreedit: String?) {
        val hadPreedit = preedit.isNotEmpty()
        preedit = newPreedit.orEmpty()
        if (hadPreedit && preedit.isEmpty() &&
            persona == VirtualHostPersona.ASYNC_CHROMIUM_ELECTRON &&
            strayAsyncBackspaceOnPreeditClear
        ) {
            strayAsyncBackspaceOnPreeditClear = false
            strayBackspaceInjectedCount++
            // Host delivers an asynchronous native Backspace at preedit teardown
            deleteBackwardGraphemes(1)
        }
    }

    fun insertText(text: String) {
        if (text.isEmpty()) return
        deleteSelectionIfAny()
        ensureCapacity(len + text.length)
        val tailLen = len - selectionStart
        if (tailLen > 0) {
            System.arraycopy(buf, selectionStart, buf, selectionStart + text.length, tailLen)
        }
        text.toCharArray(buf, selectionStart, 0, text.length)
        len += text.length
        selectionStart += text.length
        selectionEnd = selectionStart
    }

    fun moveCursorLeftGraphemes(count: Int) {
        if (count <= 0) return
        selectionEnd = selectionStart
        repeat(count) {
            if (selectionStart > 0) {
                selectionStart = previousGraphemeBoundary(buf, selectionStart)
            }
        }
        selectionEnd = selectionStart
    }

    fun deleteBackwardGraphemes(count: Int) {
        if (count <= 0) return
        var remaining = count
        if (selectionStart != selectionEnd) {
            deleteSelectionIfAny()
            remaining--
        }
        repeat(remaining) {
            if (selectionStart > 0) {
                val prev = previousGraphemeBoundary(buf, selectionStart)
                removeRange(prev, selectionStart)
                selectionStart = prev
                selectionEnd = prev
            }
        }
    }

    fun deleteForwardGraphemes(count: Int) {
        if (count <= 0) return
        var remaining = count
        if (selectionStart != selectionEnd) {
            deleteSelectionIfAny()
            remaining--
        }
        repeat(remaining) {
            if (selectionStart < len) {
                val next = nextGraphemeBoundary(buf, len, selectionStart)
                removeRange(selectionStart, next)
            }
        }
    }

    /**
     * Applies an IME action output to this host buffer, preserving real desktop host ordering:
     * preedit clear -> synthetic backward/forward deletes -> commit text -> cursor left -> new preedit.
     */
    fun applyImeAction(action: SimImeAction) {
        if (action.deleteBackwardCount > 0 || action.deleteForwardCount > 0 || !action.commitText.isNullOrEmpty()) {
            // Committing or editing clears active marked text first
            if (preedit.isNotEmpty() && action.preedit.isNullOrEmpty()) {
                setPreedit("")
            }
        }
        if (action.deleteBackwardCount > 0) {
            deleteBackwardGraphemes(action.deleteBackwardCount)
        }
        if (action.deleteForwardCount > 0) {
            deleteForwardGraphemes(action.deleteForwardCount)
        }
        val commit = action.commitText
        if (!commit.isNullOrEmpty()) {
            insertText(commit)
        }
        if (action.moveCursorLeft > 0) {
            moveCursorLeftGraphemes(action.moveCursorLeft)
        }
        setPreedit(action.preedit)
    }

    /**
     * Processes a key that the IME did NOT handle (passed through to the native host).
     */
    fun handlePassthroughKey(input: SimKeyInput) {
        when (input.key) {
            "Backspace" -> deleteBackwardGraphemes(1)
            "Tab" -> {
                if (persona == VirtualHostPersona.AUTO_PAIR_IDE) {
                    tabInterceptedCount++
                } else {
                    insertText("\t")
                }
            }
            "(" -> {
                if (persona == VirtualHostPersona.AUTO_PAIR_IDE) {
                    // IDE natively auto-pairs `(` into `()` with caret centered
                    insertText("()")
                    moveCursorLeftGraphemes(1)
                } else {
                    insertText("(")
                }
            }
            else -> {
                if (!input.ctrl && input.key.length == 1) {
                    insertText(input.key)
                }
            }
        }
    }

    /** Counts Unicode replacement characters (`U+FFFD`) anywhere in the UTF-16 buffer. */
    fun replacementCharCount(): Int {
        var count = 0
        for (i in 0 until len) {
            if (buf[i] == '\uFFFD') count++
        }
        return count
    }

    /** Returns true if any high/low UTF-16 surrogate in the buffer is unpaired (corrupted encoding). */
    fun hasUnpairedSurrogate(): Boolean {
        var i = 0
        while (i < len) {
            val ch = buf[i]
            if (Character.isHighSurrogate(ch)) {
                if (i + 1 >= len || !Character.isLowSurrogate(buf[i + 1])) return true
                i += 2
            } else if (Character.isLowSurrogate(ch)) {
                return true
            } else {
                i++
            }
        }
        return false
    }

    private fun deleteSelectionIfAny() {
        if (selectionStart == selectionEnd) return
        removeRange(selectionStart, selectionEnd)
        selectionEnd = selectionStart
    }

    private fun removeRange(start: Int, end: Int) {
        if (end <= start) return
        val tailLen = len - end
        if (tailLen > 0) {
            System.arraycopy(buf, end, buf, start, tailLen)
        }
        len -= (end - start)
    }

    private fun ensureCapacity(required: Int) {
        if (required <= buf.size) return
        var newCap = buf.size
        while (newCap < required) newCap *= 2
        buf = buf.copyOf(newCap)
    }

    companion object {
        private const val ZWJ = 0x200D

        private fun isSkinToneModifier(cp: Int): Boolean = cp in 0x1F3FB..0x1F3FF
        private fun isVariationSelector(cp: Int): Boolean = cp == 0xFE0E || cp == 0xFE0F
        private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF
        private fun isCombiningMark(cp: Int): Boolean {
            val type = Character.getType(cp)
            return type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt()
        }

        private fun codePointBefore(arr: CharArray, offset: Int): Pair<Int, Int> {
            val c1 = arr[offset - 1]
            if (Character.isLowSurrogate(c1) && offset >= 2 && Character.isHighSurrogate(arr[offset - 2])) {
                return Character.toCodePoint(arr[offset - 2], c1) to (offset - 2)
            }
            return c1.code to (offset - 1)
        }

        private fun codePointAt(arr: CharArray, limit: Int, offset: Int): Pair<Int, Int> {
            val c1 = arr[offset]
            if (Character.isHighSurrogate(c1) && offset + 1 < limit && Character.isLowSurrogate(arr[offset + 1])) {
                return Character.toCodePoint(c1, arr[offset + 1]) to (offset + 2)
            }
            return c1.code to (offset + 1)
        }

        /**
         * Finds the UTF-16 start offset of the grapheme cluster immediately before [offset].
         * Handles UTF-16 surrogate pairs (Ext-B Hanzi), Fitzpatrick skin tone modifiers,
         * variation selectors, combining marks, and ZWJ emoji sequences atomically.
         */
        fun previousGraphemeBoundary(arr: CharArray, offset: Int): Int {
            if (offset <= 0) return 0
            var idx = offset
            var (cp, nextIdx) = codePointBefore(arr, idx)
            idx = nextIdx

            // Consume trailing modifiers/variation selectors/combining marks and ZWJ chains backwards
            while (idx > 0) {
                val extendBackward = isSkinToneModifier(cp) || isVariationSelector(cp) || isCombiningMark(cp)
                if (extendBackward) {
                    val (prevCp, prevIdx) = codePointBefore(arr, idx)
                    cp = prevCp
                    idx = prevIdx
                    continue
                }
                val (peekCp, peekIdx) = codePointBefore(arr, idx)
                if (peekCp == ZWJ && peekIdx > 0) {
                    // Join across ZWJ to the preceding base emoji/cluster
                    val (joinedCp, joinedIdx) = codePointBefore(arr, peekIdx)
                    cp = joinedCp
                    idx = joinedIdx
                    continue
                }
                if (isRegionalIndicator(cp) && isRegionalIndicator(peekCp)) {
                    idx = peekIdx
                }
                break
            }
            return idx
        }

        /**
         * Finds the UTF-16 end offset of the grapheme cluster starting at [offset].
         */
        fun nextGraphemeBoundary(arr: CharArray, limit: Int, offset: Int): Int {
            if (offset >= limit) return limit
            var (cp, idx) = codePointAt(arr, limit, offset)

            while (idx < limit) {
                val (nextCp, nextIdx) = codePointAt(arr, limit, idx)
                if (isSkinToneModifier(nextCp) || isVariationSelector(nextCp) || isCombiningMark(nextCp)) {
                    cp = nextCp
                    idx = nextIdx
                    continue
                }
                if (nextCp == ZWJ && nextIdx < limit) {
                    val (joinedCp, joinedIdx) = codePointAt(arr, limit, nextIdx)
                    cp = joinedCp
                    idx = joinedIdx
                    continue
                }
                if (isRegionalIndicator(cp) && isRegionalIndicator(nextCp)) {
                    cp = nextCp
                    idx = nextIdx
                }
                break
            }
            return idx
        }
    }
}

/**
 * Pure `:core-oss` harness wiring real [DesktopAppCompatPolicy], [ImeTypingSessionEngine]
 * (with [com.typefree.core.ime.coordinator.AutoPairBracketTracker]), [DoubleTapPunctFlipTracker],
 * and [CjkLatinSpacer] directly to [VirtualHostEditorSimulator].
 */
class SimulatedHostImeDriver(
    val host: VirtualHostEditorSimulator,
    val policy: DesktopAppCompatPolicy = DesktopAppCompatPolicy.default(),
    val clock: VirtualFakeClock = VirtualFakeClock(),
    val schemaId: String = "rime_ice",
    var doubleTapPunctFlipEnabled: Boolean = false,
    var asciiPunct: Boolean = false,
    var ignoreCompatPolicyForAutoPair: Boolean = false
) {
    val sessionEngine = ImeTypingSessionEngine()
    val doubleTapTracker = DoubleTapPunctFlipTracker()
    val compatRule: DesktopAppCompatRule
        get() = policy.resolve(host.persona.hostId)

    /** Begins composing in the simulated host (sets host marked text). */
    fun setComposing(preedit: String) {
        sessionEngine.autoPairTracker.clear()
        doubleTapTracker.reset()
        host.setPreedit(preedit)
    }

    /** Commits composed text (applying real [CjkLatinSpacer] when allowed by [compatRule]) and records reedit entry. */
    fun commitComposed(rawCode: String, text: String) {
        val beforeChar = host.cursorBeforeText()?.lastOrNull()
        val finalCommit = if (compatRule.allowAutoSpaceCjkLatin) {
            CjkLatinSpacer.applyAutoSpacing(beforeChar, text)
        } else {
            text
        }
        host.applyImeAction(SimImeAction(handled = true, commitText = finalCommit, preedit = ""))
        sessionEngine.recordCommitForReedit(
            rawCode = rawCode,
            committedText = finalCommit,
            timestampMs = clock.now(),
            schemaId = schemaId
        )
        sessionEngine.autoPairTracker.clear()
        doubleTapTracker.reset()
    }

    /** Sends an idle key event through real policy + trackers and applies result to [host]. */
    fun sendIdleKey(input: SimKeyInput): SimImeAction {
        val rule = compatRule
        val beforeText = host.cursorBeforeText()

        // 1. Tab passthrough on idle
        if (input.key == "Tab") {
            host.handlePassthroughKey(input)
            return SimImeAction(handled = false)
        }

        // 2. Backspace & explicit Ctrl+Backspace reedit / auto-pair double-delete
        if (input.key == "Backspace") {
            doubleTapTracker.reset()

            // Auto-pair bracket atomic double-delete
            if (!input.ctrl) {
                val canTrustNullContext = !rule.requireConfirmedPairForDoubleDelete
                val left = sessionEngine.autoPairTracker.pendingLeft
                val confirmedByContext = left != null && (
                    (beforeText != null && beforeText.endsWith(left)) ||
                        (beforeText == null && canTrustNullContext)
                    )
                if (confirmedByContext) {
                    val consumed = sessionEngine.autoPairTracker.consumeForBackspace(beforeText)
                    if (consumed) {
                        val action = SimImeAction(handled = true, deleteBackwardCount = 1, deleteForwardCount = 1)
                        host.applyImeAction(action)
                        return action
                    }
                } else {
                    // Explicitly clear pending pair without deleting right bracket when unconfirmed or non-empty inside
                    sessionEngine.autoPairTracker.consumeForBackspace(beforeText ?: "\u0000")
                }
            }

            // Backspace reedit (single Backspace guarded by allowAutoBackspaceReedit; Ctrl+Backspace guarded by allowExplicitReeditShortcut)
            val reeditAllowed = if (input.ctrl) rule.allowExplicitReeditShortcut else rule.allowAutoBackspaceReedit
            val windowMs = if (input.ctrl) rule.explicitReeditWindowMs else rule.autoReeditWindowMs
            if (reeditAllowed) {
                val entry = sessionEngine.consumeEligibleReedit(
                    activeSchemaId = schemaId,
                    cursorBeforeText = beforeText,
                    nowMillis = clock.now(),
                    maxAgeMs = windowMs
                )
                if (entry != null) {
                    val action = SimImeAction(
                        handled = true,
                        deleteBackwardCount = entry.committedText.codePointCount(0, entry.committedText.length),
                        preedit = entry.rawCode
                    )
                    host.applyImeAction(action)
                    return action
                }
            }

            // Passthrough single native backspace
            sessionEngine.clearReedit()
            host.handlePassthroughKey(input)
            return SimImeAction(handled = false)
        }

        // 3. Auto-paired Chinese bracket `[` -> `【】` (or ASCII `(` if policy allows)
        if (!input.ctrl && input.key == "[") {
            doubleTapTracker.reset()
            sessionEngine.clearReedit()
            val paired = CommitAction.PairedText(left = "【", right = "】")
            val action = if (rule.allowAutoPairPunct || ignoreCompatPolicyForAutoPair) {
                sessionEngine.autoPairTracker.record('【', '】')
                SimImeAction(
                    handled = true,
                    commitText = paired.left + paired.right,
                    moveCursorLeft = paired.right.codePointCount(0, paired.right.length)
                )
            } else {
                SimImeAction(handled = true, commitText = paired.left)
            }
            host.applyImeAction(action)
            return action
        }

        if (!input.ctrl && input.key == "(") {
            doubleTapTracker.reset()
            sessionEngine.clearReedit()
            return if (ignoreCompatPolicyForAutoPair) {
                // Deliberate misconfiguration path proving IDE double-pairing bug `(())`
                sessionEngine.autoPairTracker.record('(', ')')
                // First host sees `(` if passthrough or IME inserts `()` on top of IDE pair
                host.handlePassthroughKey(SimKeyInput("("))
                val extra = SimImeAction(handled = true, commitText = "()", moveCursorLeft = 1)
                host.applyImeAction(extra)
                extra
            } else if (!rule.allowAutoPairPunct) {
                // Respect IDE_OR_TERMINAL policy: do not auto-pair; let host natively insert `()`
                host.handlePassthroughKey(input)
                SimImeAction(handled = false)
            } else {
                sessionEngine.autoPairTracker.record('(', ')')
                val action = SimImeAction(handled = true, commitText = "()", moveCursorLeft = 1)
                host.applyImeAction(action)
                action
            }
        }

        // 4. Chinese punctuation & opt-in DoubleTapPunctFlipTracker
        if (!input.ctrl && input.key.length == 1) {
            val ch = input.key[0]
            val cnPunct = CN_PUNCT_MAP[ch]
            if (cnPunct != null) {
                sessionEngine.autoPairTracker.clear()
                sessionEngine.clearReedit()
                val flip = doubleTapTracker.onIdlePunctuationKey(
                    ch = ch,
                    nowMillis = clock.now(),
                    enabled = doubleTapPunctFlipEnabled,
                    asciiPunct = asciiPunct,
                    compatRule = rule
                )
                val action = if (flip != null) {
                    SimImeAction(
                        handled = true,
                        deleteBackwardCount = flip.deleteBackwardCount,
                        commitText = flip.commitText
                    )
                } else {
                    SimImeAction(
                        handled = true,
                        commitText = if (asciiPunct) ch.toString() else cnPunct
                    )
                }
                host.applyImeAction(action)
                return action
            }
        }

        // 5. Generic direct text commit
        sessionEngine.autoPairTracker.clear()
        doubleTapTracker.reset()
        sessionEngine.clearReedit()
        val action = SimImeAction(handled = true, commitText = input.key)
        host.applyImeAction(action)
        return action
    }

    companion object {
        private val CN_PUNCT_MAP: Map<Char, String> = mapOf(
            '.' to "。",
            ',' to "，",
            ':' to "：",
            ';' to "；",
            '?' to "？",
            '!' to "！",
            '\\' to "、"
        )
    }
}
