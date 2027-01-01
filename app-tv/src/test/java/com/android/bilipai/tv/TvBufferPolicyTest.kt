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
            assertEquals(if (mobile) 2200 else 1400, policy.restartMs)
            assertTrue(policy.restartMs * 2 < policy.minMs)
            assertTrue(policy.minMs < policy.maxMs)
            assertTrue(policy.backMs <= 3000)
            if (low) {
                assertEquals(0, policy.backMs)
                assertEquals(16 * 1024 * 1024, policy.bytes)
            }
        }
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
