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

    @Test fun smartModeFollowsControlsSoftwareDecodingAndFrameDrops() {
        for (controls in listOf(true, false)) for (software in listOf(true, false)) for (drops in listOf(true, false)) {
            assertFalse(TvInsightMode.OFF.visible(controls, software, drops))
            assertTrue(TvInsightMode.ALWAYS.visible(controls, software, drops))
            assertEquals(controls || software || drops, TvInsightMode.SMART.visible(controls, software, drops))
        }
    }

    @Test fun removedLegacyOptionDoesNotResetPlaybackPreferences() {
        val old = playbackJson.decodeFromString<TvPlaybackOptions>("""{"showControls":true,"speed":1.75,"autoPlay":false}""")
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
