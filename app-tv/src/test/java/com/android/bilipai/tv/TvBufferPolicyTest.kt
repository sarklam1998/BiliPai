package com.android.bilipai.tv

import com.android.purebilibili.core.player.PlaybackTracks
import com.android.purebilibili.data.model.response.DashVideo
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvBufferPolicyTest {
    @Test fun `normal and low memory TVs share wifi start thresholds`() {
        val normal = TvBufferPolicy(false, false)
        val low = TvBufferPolicy(true, false)
        for (p in listOf(normal, low)) {
            assertEquals(700, p.startMs)
            assertEquals(1400, p.restartMs)
            assertEquals(10_000, p.minMs)
            assertEquals(6_000_000L, p.earlyLimitUs(1f))
            assertEquals(12_000_000L, p.earlyLimitUs(2f))
        }
        assertEquals(35_000, normal.maxMs)
        assertEquals(25_000, low.maxMs)
        assertEquals(28 * 1024 * 1024, normal.bytes)
        assertEquals(16 * 1024 * 1024, low.bytes)
        assertEquals(15_000, normal.backMs)
        assertEquals(5_000, low.backMs)
    }

    @Test fun `cellular profile respects rebuffer budget at all supported speeds`() {
        val p = TvBufferPolicy(false, true)
        assertEquals(1000, p.startMs)
        assertEquals(2200, p.restartMs)
        assertEquals(4_000_000L, p.earlyLimitUs(Float.NaN))
        for (speed in TvPlaybackOptions.speeds) {
            assertTrue(p.earlyLimitUs(speed) >= p.restartMs * speed * 1000 + 250_000)
        }
    }

    @Test fun `prefetch and playback use clean distinct CDN hosts first`() {
        val a = "https://one.bilivideo.com/video"
        val b = "https://two.bilivideo.com/video"
        val video = DashVideo(baseUrl = "https://a.mcdn.bilivideo.cn/video",
            backupUrl = listOf(a, a + "?alt=1", "", b, b))
        val tracks = PlaybackTracks(video, null, false, false)
        assertEquals(listOf(a, b), tracks.videoUrls)
        assertTrue(tracks.audioUrls.isEmpty())
    }
}
