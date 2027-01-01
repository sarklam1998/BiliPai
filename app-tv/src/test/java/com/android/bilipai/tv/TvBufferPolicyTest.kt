package com.android.bilipai.tv

import com.android.purebilibili.core.player.PlaybackTracks
import com.android.purebilibili.data.model.response.DashVideo
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvBufferPolicyTest {
    @Test fun `reserve stays ahead of the restart threshold without large back buffers`() {
        for (low in listOf(false, true)) for (mobile in listOf(false, true)) {
            val policy = TvBufferPolicy(low, mobile)
            assertEquals(if (mobile) 1000 else 700, policy.startMs)
            assertEquals(2500, policy.restartMs)
            assertEquals(20_000, policy.minMs)
            assertEquals(if (low) 35_000 else 50_000, policy.maxMs)
            assertEquals((if (low) 28 else 40) * 1024 * 1024, policy.bytes)
            assertTrue(policy.restartMs * 2 < policy.minMs)
            assertTrue(policy.minMs < policy.maxMs)
            assertTrue(policy.backMs <= 3000)
            if (low) {
                assertEquals(0, policy.backMs)
            }
        }
    }

    @Test fun threeShortStallsDespitePlaybackProgressTriggerOneRotation() {
        val window = TvRebufferWindow()
        fun poll(time: Long, waiting: Boolean) = window.sample(time, !waiting, waiting, true)
        assertFalse(poll(0, true))
        for (n in 1L..3L) {
            assertFalse(poll(n * 4000, false))
            assertEquals(n == 3L, poll(n * 4000 + 1500, true))
            assertFalse(poll(n * 4000 + 2000, true))
        }
        assertFalse(poll(16000, false))
        assertFalse(poll(17500, true))
    }

    @Test fun coldStartSeekPauseAndWidelySpacedStallsDoNotRotate() {
        val window = TvRebufferWindow()
        fun stall(t: Long) {
            assertFalse(window.sample(t, true, false, true))
            assertFalse(window.sample(t + 1000, false, true, true))
        }
        stall(0); stall(3000)
        window.reset()
        assertFalse(window.sample(6000, false, true, true))
        stall(9000); stall(12000)
        assertFalse(window.sample(15000, false, false, false))
        stall(18000); stall(21000); stall(50000)
    }

    @Test fun `stagnant loading times out but progress pause or seeking resets the clock`() {
        val watch = TvBufferWatch()
        assertFalse(watch.stalled(0, true, 1200, 1200))
        assertFalse(watch.stalled(9000, true, 1200, 1800))
        assertFalse(watch.stalled(12000, true, 1200, 1800))
        assertTrue(watch.stalled(19000, true, 1200, 1800))
        assertFalse(watch.stalled(20000, false, 1200, 1800))
        assertFalse(watch.stalled(40000, true, 1200, 1800))
        assertFalse(watch.stalled(55000, true, 8000, 8000))
        assertFalse(watch.stalled(64000, true, 8000, 8200))
        assertFalse(watch.stalled(73000, true, 8000, 8350))
        assertTrue(watch.stalled(75000, true, 8000, 8550))
    }

    @Test fun `playback use clean distinct CDN hosts first`() {
        val a = "https://one.bilivideo.com/video"
        val b = "https://two.bilivideo.com/video"
        val video = DashVideo(baseUrl = "https://a.mcdn.bilivideo.cn/video",
            backupUrl = listOf(a, a + "?alt=1", "", b, b))
        val tracks = PlaybackTracks(video, null, false, false)
        assertEquals(listOf(a, b), tracks.videoUrls)
        assertTrue(tracks.audioUrls.isEmpty())
    }
}
