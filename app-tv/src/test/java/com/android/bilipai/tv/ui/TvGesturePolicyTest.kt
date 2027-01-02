package com.android.bilipai.tv.ui

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvGesturePolicyTest {
    @Test fun tapsAndSmallMotionDoNotSelectAnAxis() {
        assertNull(tvDragAxis(.1f, 4f, 3f, 8f))
        assertEquals(TvDrag.Ignore, tvDragAxis(.1f, 29f, 30f, 8f))
        assertEquals(TvDrag.Ignore, tvDragAxis(.5f, 0f, 30f, 8f))
    }

    @Test fun gestureFollowsStartingZoneNotEndOfDrag() {
        assertEquals(TvDrag.Seek, tvDragAxis(.8f, -40f, 15f, 8f))
        assertEquals(TvDrag.Brightness, tvDragAxis(.1f, 8f, -40f, 8f))
        assertEquals(TvDrag.Volume, tvDragAxis(.9f, -8f, 40f, 8f))
    }

    @Test fun relativeSeekUsesMediaTimeAndStaysInBounds() {
        assertEquals(15_000L, tvSwipeSeek(5_000, 20_000, 500f, 1000))
        assertEquals(0L, tvSwipeSeek(5_000, 20_000, -500f, 1000))
        assertEquals(20_000L, tvSwipeSeek(19_000, 20_000, 500f, 1000))
        assertEquals(160_000L, tvSwipeSeek(100_000, 1_200_000, 500f, 1000))
        assertEquals(400_000L, tvSwipeSeek(100_000, 8_000_000, 1000f, 1000))
        assertNull(tvSwipeSeek(0, 0, 0f, 100))
        assertNull(tvSwipeSeek(0, 100, 10f, 0))
    }

    @Test fun absoluteSeekClampsOutsideTheTrackAndRejectsInvalidLayouts() {
        assertEquals(0L, tvTrackSeek(120_000, -45f, 800))
        assertEquals(30_000L, tvTrackSeek(120_000, 200f, 800))
        assertEquals(120_000L, tvTrackSeek(120_000, 900f, 800))
        assertNull(tvTrackSeek(0, 50f, 80))
        assertNull(tvTrackSeek(100, Float.NaN, 80))
        assertNull(tvTrackSeek(100, 10f, 0))
    }

    @Test fun levelFollowsVerticalMotionAndRespectsFixedVolume() {
        assertEquals(.75f, tvDragLevel(.5f, -75f, 400))
        assertEquals(0f, tvDragLevel(.5f, 500f, 400))
        assertEquals(1f, tvDragLevel(.5f, -500f, 400))
        assertEquals(.5f, tvDragLevel(.5f, -50f, 0))
        assertEquals(3, tvVolumeStep(-1f, 3, 13))
        assertEquals(8, tvVolumeStep(.5f, 3, 13))
        assertEquals(13, tvVolumeStep(2f, 3, 13))
        assertEquals(5, tvVolumeStep(.5f, 5, 5))
    }
}
