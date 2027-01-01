package com.android.bilipai.tv

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvPreferenceOptionsTest {
    @Test fun lastSpeedRequiresAnExplicitPreferenceAndAValidStep() {
        val options = TvPlaybackOptions(speed = 1.5f, lastSpeed = 2f)
        assertEquals(1.5f, options.startSpeed)
        val saved = options.copy(rememberSpeed = true, showRelated = false, showCommentCount = false)
        assertEquals(2f, saved.startSpeed)
        assertEquals(1.5f, saved.copy(lastSpeed = 3.5f).startSpeed)
        assertEquals(1.5f, saved.copy(lastSpeed = null).startSpeed)
        assertEquals(saved, playbackJson.decodeFromString<TvPlaybackOptions>(playbackJson.encodeToString(saved)))
        assertTrue(playbackJson.decodeFromString<TvPlaybackOptions>("{}").showRelated)
    }

    @Test fun searchVisibilityPersistsIndependently() {
        val saved = TvSearchOptions(hot = false, history = false)
        assertEquals(saved, Json.decodeFromString<TvSearchOptions>(Json.encodeToString(saved)))
        assertEquals(TvSearchOptions(true, false, true),
            Json.decodeFromString<TvSearchOptions>("""{"suggestions":false}"""))
    }
}
