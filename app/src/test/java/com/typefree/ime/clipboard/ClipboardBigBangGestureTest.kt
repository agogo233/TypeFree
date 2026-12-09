package com.typefree.ime.clipboard

import androidx.compose.ui.geometry.Rect
import com.typefree.ime.ime.applyBigBangDragRangeSelection
import com.typefree.ime.ime.resolveBigBangTokenAtPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardBigBangGestureTest {

    // Two-row layout:
    // Row 0 (y: 0..32): token 0 [0..60], gap 10px, token 1 [70..140], gap 10px, token 2 [150..210]
    // Row 1 (y: 42..74): token 3 [0..80], gap 10px, token 4 [90..150] (shorter row)
    private val sampleBounds: Map<Int, Rect> = mapOf(
        0 to Rect(0f, 0f, 60f, 32f),
        1 to Rect(70f, 0f, 140f, 32f),
        2 to Rect(150f, 0f, 210f, 32f),
        3 to Rect(0f, 42f, 80f, 74f),
        4 to Rect(90f, 42f, 150f, 74f)
    )

    @Test
    fun `resolveBigBangTokenAtPoint handles exact hit and cross-row hit`() {
        assertEquals(0, resolveBigBangTokenAtPoint(30f, 16f, sampleBounds, gapSlopPx = 4f))
        assertEquals(1, resolveBigBangTokenAtPoint(100f, 10f, sampleBounds, gapSlopPx = 4f))
        assertEquals(2, resolveBigBangTokenAtPoint(205f, 30f, sampleBounds, gapSlopPx = 4f))
        // Cross-row hits on row 1
        assertEquals(3, resolveBigBangTokenAtPoint(40f, 58f, sampleBounds, gapSlopPx = 4f))
        assertEquals(4, resolveBigBangTokenAtPoint(120f, 58f, sampleBounds, gapSlopPx = 4f))
    }

    @Test
    fun `resolveBigBangTokenAtPoint snaps across horizontal gaps on same row`() {
        // Gap between token 0 (right=60) and token 1 (left=70) is 10px; use smaller gapSlopPx=2f
        // to exercise same-row horizontal snap fallback explicitly.
        assertEquals(0, resolveBigBangTokenAtPoint(63f, 16f, sampleBounds, gapSlopPx = 2f))
        assertEquals(1, resolveBigBangTokenAtPoint(67f, 16f, sampleBounds, gapSlopPx = 2f))
        // Gap between token 3 (right=80) and token 4 (left=90) on row 1
        assertEquals(3, resolveBigBangTokenAtPoint(83f, 58f, sampleBounds, gapSlopPx = 2f))
        assertEquals(4, resolveBigBangTokenAtPoint(87f, 58f, sampleBounds, gapSlopPx = 2f))
    }

    @Test
    fun `resolveBigBangTokenAtPoint returns null when out of bounds or empty`() {
        assertNull(resolveBigBangTokenAtPoint(30f, 16f, emptyMap(), gapSlopPx = 4f))
        // Above row 0 / below row 1
        assertNull(resolveBigBangTokenAtPoint(30f, -12f, sampleBounds, gapSlopPx = 4f))
        assertNull(resolveBigBangTokenAtPoint(30f, 95f, sampleBounds, gapSlopPx = 4f))
        // Left of row start / right past row end (including empty trailing area on short row 1)
        assertNull(resolveBigBangTokenAtPoint(-15f, 16f, sampleBounds, gapSlopPx = 4f))
        assertNull(resolveBigBangTokenAtPoint(230f, 16f, sampleBounds, gapSlopPx = 4f))
        assertNull(resolveBigBangTokenAtPoint(190f, 58f, sampleBounds, gapSlopPx = 4f))
    }

    @Test
    fun `applyBigBangDragRangeSelection supports forward backward and live retraction`() {
        val baseline = setOf(0, 7)

        // Forward drag from 2 to 5 preserves outside baseline {0, 7}
        val forward = applyBigBangDragRangeSelection(
            baseline = baseline,
            anchorIndex = 2,
            currentIndex = 5,
            selectMode = true
        )
        assertEquals(setOf(0, 2, 3, 4, 5, 7), forward)

        // Retract finger back to 3 -> tokens 4 and 5 roll back cleanly
        val retracted = applyBigBangDragRangeSelection(
            baseline = baseline,
            anchorIndex = 2,
            currentIndex = 3,
            selectMode = true
        )
        assertEquals(setOf(0, 2, 3, 7), retracted)

        // Backward drag from 5 to 2 produces identical range without altering {0, 7}
        val backward = applyBigBangDragRangeSelection(
            baseline = baseline,
            anchorIndex = 5,
            currentIndex = 2,
            selectMode = true
        )
        assertEquals(setOf(0, 2, 3, 4, 5, 7), backward)
    }

    @Test
    fun `applyBigBangDragRangeSelection erases when anchored on selected token and preserves outside baseline`() {
        val baseline = setOf(0, 2, 3, 4, 5, 8)

        // Press on already-selected token 2 -> selectMode = false; drag across 2..4
        val erased = applyBigBangDragRangeSelection(
            baseline = baseline,
            anchorIndex = 2,
            currentIndex = 4,
            selectMode = false
        )
        assertEquals(setOf(0, 5, 8), erased)

        // Retract finger from 4 back to 3 -> token 4 is restored because it was in baseline
        val retractErase = applyBigBangDragRangeSelection(
            baseline = baseline,
            anchorIndex = 2,
            currentIndex = 3,
            selectMode = false
        )
        assertEquals(setOf(0, 4, 5, 8), retractErase)

        // Reverse erase from 5 back to 3 leaves 0, 2, 8 intact
        val reverseErase = applyBigBangDragRangeSelection(
            baseline = baseline,
            anchorIndex = 5,
            currentIndex = 3,
            selectMode = false
        )
        assertEquals(setOf(0, 2, 8), reverseErase)
    }
}
