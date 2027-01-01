package com.android.bilipai.tv.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TvDanmakuWindowTest {
    @Test fun initialPlaybackAndLongSeeksOnlyLoadTheCurrentFile() {
        assertEquals(emptyList<Int>(), tvDanmakuWindow(0, 0))
        assertEquals(listOf(1), tvDanmakuWindow(0, 7_200_000))
        assertEquals(listOf(15), tvDanmakuWindow(5_100_000, 7_200_000))
    }

    @Test fun boundaryLoadsCurrentFirstAndNeverFetchesPastTheEnd() {
        assertEquals(listOf(1, 2), tvDanmakuWindow(345_000, 720_000))
        assertEquals(listOf(2, 1), tvDanmakuWindow(360_000, 720_000))
        assertEquals(listOf(2), tvDanmakuWindow(371_000, 720_000))
        assertEquals(listOf(2), tvDanmakuWindow(720_000, 720_000))
    }
}
