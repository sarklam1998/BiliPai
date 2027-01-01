package com.android.bilipai.tv

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvMediaCacheTest {
    @Test fun `entry head byte budget is limited to one selected video and audio`() {
        val video = "https://one.bilivideo.com/video"
        val audio = "https://one.bilivideo.com/audio"
        assertEquals(listOf(video to 524288, audio to 131072), tvHeadTargets(video, audio))
        assertEquals(listOf(video to 524288), tvHeadTargets(video, video))
        assertEquals(listOf(video to 524288), tvHeadTargets(video, "file:///audio"))
        assertTrue(tvHeadTargets(null, audio).isEmpty())
        assertTrue(tvHeadTargets("content://invalid", audio).isEmpty())
    }

    @Test fun `cache isolates signed URLs and playback accounts`() {
        val url = "https://domain.test/stream?signature=one"
        val key = tvMediaKey("a", url)
        assertEquals(key, tvMediaKey("a", url))
        assertNotEquals(key, tvMediaKey("b", url))
        assertNotEquals(key, tvMediaKey("a", url + "&quality=32"))
        assertFalse(key.contains("signature"))
    }
}
