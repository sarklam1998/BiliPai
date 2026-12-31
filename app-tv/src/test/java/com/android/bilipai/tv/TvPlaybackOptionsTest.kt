package com.android.bilipai.tv

import com.android.purebilibili.core.player.resolvePlaybackResumePosition
import com.android.purebilibili.data.model.response.VideoshotData
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvPlaybackOptionsTest {
    @Test fun `default and custom player preferences survive restart`() {
        assertEquals(TvPlaybackOptions(), Json.decodeFromString<TvPlaybackOptions>("{}"))
        val options = TvPlaybackOptions(speed = 1.75f, codec = "av01", miniProgress = true, clock = true)
        assertEquals(options, Json.decodeFromString<TvPlaybackOptions>(Json.encodeToString(options)))
    }

    @Test fun `start over overrides remote progress while normal play resumes`() {
        assertEquals(0L, resolvePlaybackResumePosition(0L, 5000L, 7500L, 60000L))
        assertEquals(7500L, resolvePlaybackResumePosition(null, 5000L, 7500L, 60000L))
    }

    @Test fun `seek preview crosses sheets and tolerates absent thumbnails`() {
        val data = VideoshotData(image = listOf("a", "b"), img_x_len = 2, img_y_len = 2,
            index = listOf(0L, 10L, 20L, 30L, 40L))
        assertEquals(Triple("a", 160, 90), data.getPreviewInfo(39000L, 50000L))
        assertEquals(Triple("b", 0, 0), data.getPreviewInfo(40000L, 50000L))
        assertNull(VideoshotData().getPreviewInfo(0L, 50000L))
    }
}
