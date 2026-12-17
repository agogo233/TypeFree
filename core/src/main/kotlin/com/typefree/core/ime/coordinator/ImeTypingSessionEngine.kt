package com.typefree.core.ime.coordinator

/**
 * Snapshot of the most recent commit eligible for backspace-reedit back into the composing buffer.
 */
data class LastCommitReeditEntry(
    val rawCode: String,
    val committedText: String,
    val timestampMs: Long,
    val schemaId: String
)

/**
 * Pure in-memory tracker for immediately-inserted auto-paired brackets/quotes so pressing
 * Backspace while the caret sits between the pair deletes both delimiters atomically.
 */
class AutoPairBracketTracker {
    var pendingLeft: Char? = null
        private set
    var pendingRight: Char? = null
        private set

    fun record(left: Char?, right: Char?) {
        pendingLeft = left
        pendingRight = right
    }

    fun clear() {
        pendingLeft = null
        pendingRight = null
    }

    /**
     * Consumes and clears the pending auto-pair state, returning `true` when the caret
     * context indicates Backspace should delete both the left and right pair characters.
     */
    fun consumeForBackspace(cursorBeforeText: String?): Boolean {
        val left = pendingLeft
        clear()
        if (left == null) return false
        return cursorBeforeText == null || cursorBeforeText.endsWith(left)
    }
}

/**
 * Pure in-memory IME typing session state container extracted from platform engine coordinators
 * so backspace-reedit history and auto-pair bracket tracking can be shared across desktop/mobile
 * engines without OS or JNI coupling.
 */
class ImeTypingSessionEngine {
    val autoPairTracker: AutoPairBracketTracker = AutoPairBracketTracker()

    var lastReeditEntry: LastCommitReeditEntry? = null
        private set

    fun recordCommitForReedit(
        rawCode: String,
        committedText: String,
        timestampMs: Long,
        schemaId: String
    ) {
        if (rawCode.isEmpty() || committedText.isEmpty()) {
            lastReeditEntry = null
            return
        }
        lastReeditEntry = LastCommitReeditEntry(
            rawCode = rawCode,
            committedText = committedText,
            timestampMs = timestampMs,
            schemaId = schemaId
        )
    }

    fun clearReedit() {
        lastReeditEntry = null
    }

    /**
     * Checks whether [lastReeditEntry] is eligible for reedit under [activeSchemaId],
     * [nowMillis], [maxAgeMs], and [cursorBeforeText]; if eligible, consumes and returns it.
     */
    fun consumeEligibleReedit(
        activeSchemaId: String,
        cursorBeforeText: String?,
        nowMillis: Long,
        maxAgeMs: Long
    ): LastCommitReeditEntry? {
        val entry = lastReeditEntry ?: return null
        if (nowMillis - entry.timestampMs > maxAgeMs) {
            lastReeditEntry = null
            return null
        }
        if (entry.schemaId != activeSchemaId) {
            lastReeditEntry = null
            return null
        }
        if (!cursorBeforeText.isNullOrEmpty() && !cursorBeforeText.endsWith(entry.committedText)) {
            lastReeditEntry = null
            return null
        }
        lastReeditEntry = null
        return entry
    }

    fun reset() {
        lastReeditEntry = null
        autoPairTracker.clear()
    }
}
