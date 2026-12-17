package com.typefree.core.ime

import com.typefree.core.ime.coordinator.AutoPairBracketTracker
import com.typefree.core.ime.coordinator.ImeTypingSessionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeTypingSessionEngineTest {

    @Test
    fun autoPairBracketTrackerConsumesOnlyWhenContextMatches() {
        val tracker = AutoPairBracketTracker()
        assertFalse(tracker.consumeForBackspace(null))

        tracker.record('(', ')')
        assertEquals('(', tracker.pendingLeft)
        assertEquals(')', tracker.pendingRight)
        assertTrue(tracker.consumeForBackspace("hello("))
        assertNull(tracker.pendingLeft)
        assertNull(tracker.pendingRight)

        tracker.record('「', '」')
        assertFalse(tracker.consumeForBackspace("hello"))
        assertNull(tracker.pendingLeft)
    }

    @Test
    fun typingSessionEngineValidatesReeditWindowSchemaAndCursorSuffix() {
        val engine = ImeTypingSessionEngine()
        engine.recordCommitForReedit(
            rawCode = "nihao",
            committedText = "你好",
            timestampMs = 1_000L,
            schemaId = "rime_ice"
        )
        assertNotNull(engine.lastReeditEntry)

        // Schema mismatch clears and returns null
        assertNull(
            engine.consumeEligibleReedit(
                activeSchemaId = "flypy",
                cursorBeforeText = "你好",
                nowMillis = 1_500L,
                maxAgeMs = 5_000L
            )
        )
        assertNull(engine.lastReeditEntry)

        // Valid window & matching suffix succeeds and consumes once
        engine.recordCommitForReedit("nihao", "你好", 2_000L, "rime_ice")
        val reedit = engine.consumeEligibleReedit(
            activeSchemaId = "rime_ice",
            cursorBeforeText = "世界你好",
            nowMillis = 3_000L,
            maxAgeMs = 5_000L
        )
        assertNotNull(reedit)
        assertEquals("nihao", reedit?.rawCode)
        assertEquals("你好", reedit?.committedText)
        assertNull(engine.lastReeditEntry)

        // Expired entry returns null
        engine.recordCommitForReedit("shijie", "世界", 1_000L, "rime_ice")
        assertNull(
            engine.consumeEligibleReedit(
                activeSchemaId = "rime_ice",
                cursorBeforeText = "世界",
                nowMillis = 9_000L,
                maxAgeMs = 5_000L
            )
        )
    }
}
