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

    @Test fun menuOpensLeftAndMovesBackRightWithoutWrapping() {
        val root = TvMenuDepth.Categories
        val options = root.move(left = true)
        assertEquals(TvMenuDepth.Options, options)
        assertEquals(root, root.move(left = false))
        assertEquals(root, options.move(left = false))
        val values = options.move(left = true)
        assertEquals(TvMenuDepth.Values, values)
        assertEquals(values, values.move(left = true))
        assertEquals(options, values.move(left = false))
    }

    @Test fun remoteStepperUsesActualRangeAndClampsBothEnds() {
        var selected = 0
        fun value(speed: Int) = menuSteps(1, 1..12, speed) { selected = it }
        for ((speed, up, expected) in listOf(Triple(4, true, 5), Triple(1, false, 1), Triple(12, true, 12))) {
            val menu = value(speed)
            menu.apply(menu.step(up))
            assertEquals(expected, selected)
        }
    }

    @Test fun fourColumnLayoutRespectsRailPaddingTextScaleAndDensity() {
        val available = 960f - 72f - 32f
        fun home(width: Float = available, density: Float = 1f, font: Float = 1f) =
            tvGridColumns(width, 13f, font, density, home = true)
        assertEquals(4, home())
        assertEquals(4, home(1280f - 72f - 32f))
        assertEquals(3, home(font = 1.4f))
        assertEquals(listOf(2, 3, 4, 5, 6), GRID_DENSITY_STEPS.map { home(density = it) })
    }

    @Test fun personalAndSearchGridsShareTheSameDefaultAndNarrowFallback() {
        assertEquals(4, tvGridColumns(848f, 13f, 1f, 1f))
        assertEquals(4, tvGridColumns(1232f, 24f, 1f, 1f))
        assertEquals(2, tvGridColumns(460f, 13f, 1f, 1f))
        assertEquals(3, tvGridColumns(856f, 13f, 1.4f, 1f))
        assertEquals(1, tvGridColumns(120f, 13f, 1f, 1f))
        assertEquals(listOf(2, 3, 4, 5, 6), GRID_DENSITY_STEPS.map { tvGridColumns(1940f, 13f, 1f, it) })
    }

    @Test fun `detail returns to the same episode or recommendation only while it exists`() {
        fun target(id: String, expanded: Boolean = false) =
            tvDetailTarget(id, expanded, listOf("play", "later"), listOf("like", "expand"),
                listOf("part:20", "part:10"), listOf("related:BV1", "related:aid:23"))
        assertEquals("part:10", target("part:10"))
        assertEquals("related:aid:23", target("related:aid:23"))
        assertEquals("like", target("like"))
        assertEquals("play", target("restart"))
        assertEquals("play", target("related:BV2"))
        assertEquals("description", target("expand", expanded = true))
        assertEquals("expand", target("description"))
    }

    @Test fun `panel opens at the current value even when many episodes have identical labels`() {
        val episodes = (1L..250L).map { it to "episode" }
        assertEquals(199, tvPanelIndex(episodes, 200L))
        assertEquals(0, tvPanelIndex(episodes, 520L))
        assertEquals(0, tvPanelIndex(episodes, null))
        assertNull(tvPanelIndex(emptyList(), 1L))
        assertEquals(1, tvPanelIndex(listOf(1f to "1x", 1.25f to "1.25x"), 1.25f))
    }

    @Test fun `track and player agree on remote keyboard and controller confirmation`() {
        for (key in listOf(23, 66, 160, 96)) assertTrue(isTvConfirmKey(key))
        for (key in listOf(4, 19, 20, 21, 22, 82)) assertFalse(isTvConfirmKey(key))
    }
}
