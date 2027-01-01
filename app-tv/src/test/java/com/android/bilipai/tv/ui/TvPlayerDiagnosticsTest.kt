package com.android.bilipai.tv.ui

import com.android.bilipai.tv.*
import com.android.bilipai.tv.R
import com.android.purebilibili.core.player.PlaybackStatus
import com.android.purebilibili.core.player.SharedPlaybackState
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvPlayerDiagnosticsTest {
    @Test fun loadingAppearsUntilFirstFrameAndReturnsDuringStalls() {
        val loading = SharedPlaybackState(status = PlaybackStatus.Loading)
        assertEquals(TvLoadStage.entries.size, TvLoadStage.entries.map { loadingLabel(loading, it) }.distinct().size)
        val ready = loading.copy(status = PlaybackStatus.Ready)
        val stage = TvLoadStage.Prepare
        assertEquals(R.string.tv_loading_frame, loadingLabel(ready, stage))
        val rendered = ready.copy(firstFrameRendered = true)
        assertNull(loadingLabel(rendered, stage))
        assertEquals(R.string.tv_loading_buffer, loadingLabel(rendered.copy(buffering = true), stage))
        assertEquals(R.string.tv_player_recovering, loadingLabel(ready.copy(status = PlaybackStatus.Recovering), stage))
        for (status in listOf(PlaybackStatus.Ended, PlaybackStatus.Failed)) {
            assertNull(loadingLabel(ready.copy(status = status, buffering = true), stage))
        }
    }

    @Test fun usePlayerFormatBeforeSelectedTrackWithoutShowingUnknownMetadata() {
        assertEquals("AVC (H.264)", videoEncoding("video/avc", null, "hev1.1.6.L120"))
        assertEquals("AV1", videoEncoding(null, "av01.0.08M.08", "avc1"))
        assertEquals("HEVC (H.265)", videoEncoding(null, null, "hvc1.2.4.L153.B0"))
        assertEquals("—", videoEncoding(null, null, "https://invalid.test/private"))
        assertEquals("2100 kb/s", videoRate(2_100_000, 1_000_000))
        assertEquals("1000 kb/s", videoRate(-1, 1_000_000))
        assertEquals("—", videoRate(null, 0))
        assertEquals("0.0 s", bufferTime(700, 1000))
        assertEquals("2.5 s", bufferTime(8500, 6000))
    }

    @Test fun liveTransferRateIncludesWaitingButDoesNotReportAnIdleFullBufferAsStarvation() {
        assertNull(tvReceiveRate(0, 1000, false))
        assertNull(tvReceiveRate(1000, 0, true))
        assertEquals(0L, tvReceiveRate(0, 1000, true))
        assertEquals(2_000_000L, tvReceiveRate(375_000, 1500, true))
        assertEquals(2_000_000L, tvReceiveRate(250_000, 1000, false))
    }

    @Test fun smartModeFollowsControlsSoftwareDecodingAndFrameDrops() {
        for (controls in listOf(true, false)) for (software in listOf(true, false)) for (drops in listOf(true, false)) {
            assertFalse(TvInsightMode.OFF.visible(controls, software, drops))
            assertTrue(TvInsightMode.ALWAYS.visible(controls, software, drops))
            assertEquals(controls || software || drops, TvInsightMode.SMART.visible(controls, software, drops))
        }
    }

    @Test fun removedLegacyOptionDoesNotResetPlaybackPreferences() {
        val old = playbackJson.decodeFromString<TvPlaybackOptions>("""{"showControls":true,"speed":1.75,"autoPlay":false}""")
        assertEquals(TvInsightMode.SMART, old.insight)
        assertFalse(old.autoPlay)
        assertEquals(1.75f, old.speed)
        assertEquals(10_000L, old.seekStepMs(true))
        val user = old.copy(backwardSeconds = 5, forwardSeconds = 30, insight = TvInsightMode.SMART)
        assertEquals(-5000L, user.seekStepMs(false))
        assertEquals(30000L, user.seekStepMs(true))
        assertEquals(10000L, user.copy(forwardSeconds = -3).seekStepMs(true))
        assertEquals(user, playbackJson.decodeFromString<TvPlaybackOptions>(playbackJson.encodeToString(user)))
    }
}
