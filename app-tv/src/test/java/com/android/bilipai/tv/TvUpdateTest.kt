package com.android.bilipai.tv

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvUpdateTest {
    @Test fun `release must offer a newer build of this package and the actual asset`() {
        val name = "BiliPai-TV-arm64-v8a.apk"
        val body = """<!-- tv-build {"appId":"com.android.bilipai.tv","versionCode":5,"versionName":"0.3.0","artifacts":[{"name":"$name"}]} -->"""
        val metadata = requireNotNull(tvReleaseMetadata(body))
        assertTrue(matchingTvRelease(metadata, setOf(name), "com.android.bilipai.tv", 4))
        assertFalse(matchingTvRelease(metadata, setOf(name), "com.android.bilipai.tv", 5))
        assertFalse(matchingTvRelease(metadata, setOf(name), "com.android.bilipai", 4))
        assertFalse(matchingTvRelease(metadata, emptySet(), "com.android.bilipai.tv", 4))
        assertNull(tvReleaseMetadata("<!-- tv-build invalid -->"))
        assertNull(tvReleaseMetadata("release without metadata"))
    }
}
