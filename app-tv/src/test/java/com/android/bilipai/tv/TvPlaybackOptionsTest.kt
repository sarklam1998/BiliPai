package com.android.bilipai.tv

import com.android.purebilibili.core.player.resolvePlaybackResumePosition
import com.android.purebilibili.data.model.response.VideoshotData
import com.android.purebilibili.data.model.response.VideoItem
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvPlaybackOptionsTest {
    @Test fun `default and custom player preferences survive restart`() {
        assertEquals(TvPlaybackOptions(), Json.decodeFromString<TvPlaybackOptions>("{}"))
        val options = TvPlaybackOptions(speed = 1.75f, codec = "av01", miniProgress = true, clock = true)
        assertEquals(options, Json.decodeFromString<TvPlaybackOptions>(Json.encodeToString(options)))
    }

    @Test fun `legacy installs play directly and opting out survives restart`() {
        val options = Json.decodeFromString<TvPlaybackOptions>("""{"speed":1.5,"autoRelated":false}""")
        val item = VideoItem(bvid = "BV1", aid = 10, title = "TV")
        val state = TvUiState(playback = options)
        val route = state.videoRoute(item)
        assertEquals(TvScreen.Player, route.screen)
        assertEquals(0L, route.cid)
        assertEquals(1.5f, route.speed)
        assertEquals("TV", route.label)
        val disabled = Json.decodeFromString<TvPlaybackOptions>(Json.encodeToString(options.copy(autoPlay = false)))
        assertEquals(TvScreen.Detail, state.copy(playback = disabled, autoContinue = true).videoRoute(item).screen)
    }

    @Test fun `direct play and detail restore the same part without matching unrelated empty bvids`() {
        val item = VideoItem(aid = 10, cid = 22)
        for (autoPlay in listOf(true, false)) {
            val state = TvUiState(continuing = listOf(item.copy(aid = 4, cid = 5), item.copy(cid = 7)),
                playback = TvPlaybackOptions(autoPlay = autoPlay))
            assertEquals(7L, state.videoRoute(item).cid)
            assertEquals(22L, state.videoRoute(item.copy(aid = 8)).cid)
            assertEquals(22L, state.videoRoute(item.copy(bvid = "BV9")).cid)
        }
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
