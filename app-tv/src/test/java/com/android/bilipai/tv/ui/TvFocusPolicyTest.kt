package com.android.bilipai.tv.ui

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvFocusPolicyTest {
    @Test fun `return targets the same video after reordering`() {
        assertEquals(2, resolveTvFocusIndex(listOf("c", "a", "b"), "b", 0))
    }
    @Test fun `removing the focused last card selects its nearest survivor`() {
        assertEquals(1, resolveTvFocusIndex(listOf("a", "b"), "c", 2))
        assertNull(resolveTvFocusIndex(emptyList(), "c", 2))
    }
    @Test fun `seeking clamps to content bounds and waits for known duration`() {
        assertEquals(0L, tvSeekTarget(4_000, -10_000, 120_000))
        assertEquals(120_000L, tvSeekTarget(115_000, 10_000, 120_000))
        assertNull(tvSeekTarget(0, 10_000, 0))
    }
    @Test fun `back closes each playback layer before leaving`() {
        assertEquals(TvPlayerBackAction.CloseDialog, resolveTvPlayerBack(true, true, true))
        assertEquals(TvPlayerBackAction.CancelSeek, resolveTvPlayerBack(false, true, true))
        assertEquals(TvPlayerBackAction.HideControls, resolveTvPlayerBack(false, false, true))
        assertEquals(TvPlayerBackAction.LeavePlayer, resolveTvPlayerBack(false, false, false))
    }

    @Test fun `living room grid prioritizes card size and adapts to window and text scale`() {
        assertEquals(3, tvGridColumns(844f, 22f, 1f, 1f))
        assertEquals(4, tvGridColumns(1164f, 22f, 1f, 1f))
        assertEquals(2, tvGridColumns(460f, 22f, 1f, 1f))
        assertEquals(2, tvGridColumns(844f, 22f, 1.4f, 1f))
        assertEquals(1, tvGridColumns(180f, 22f, 1f, 1f))
    }

    @Test fun `grid density preference respects the maximum column count`() {
        assertEquals(3, tvGridColumns(1940f, 22f, 1f, 1.3f))
        assertEquals(4, tvGridColumns(1940f, 22f, 1f, 1f))
        assertEquals(5, tvGridColumns(1940f, 22f, 1f, .85f))
        assertEquals(6, tvGridColumns(1940f, 22f, 1f, .75f))
    }
}
