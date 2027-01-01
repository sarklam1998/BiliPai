package com.android.bilipai.tv

import kotlinx.serialization.json.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvUpdateTest {
    private val hash = "a".repeat(64)
    private fun entry(
        version: String = "0.2.0-beta.4", code: Long = 6, name: String = TvAbi.Arm64.apkName,
        appId: String = TV_APP_ID, tag: String = "tv-v$version", draft: Boolean = false,
        size: Long = 2048, sha: String = hash, prerelease: Boolean = false,
    ) = buildJsonObject {
        put("body", """Notes
<!-- tv-build {"appId":"$appId","versionCode":$code,"versionName":"$version","artifacts":[{"name":"$name","sha256":"$hash"}]} -->""")
        put("draft", draft)
        put("prerelease", prerelease)
        put("tag_name", tag)
        putJsonArray("assets") {
            addJsonObject {
                put("name", name)
                put("size", size)
                put("digest", "sha256:$sha")
                put("browser_download_url", "https://untrusted.example/test.apk")
            }
        }
    }

    private fun check(vararg entries: JsonObject) =
        latestTvRelease(JsonArray(entries.toList()).toString(), "0.2.0-beta.3", 5, TvAbi.Arm64, includeBeta = true)

    @Test fun `default channel skips both legacy and marked betas even on a beta install`() {
        val betas = listOf(entry(), entry("0.2.0-BETA.5", 7, prerelease = true))
        assertNull(latestTvRelease(JsonArray(betas).toString(), "0.2.0-beta.3", 5, TvAbi.Arm64))
        val feed = JsonArray(betas + entry("0.2.0", 8)).toString()
        assertEquals("0.2.0", latestTvRelease(feed, "0.2.0-beta.3", 5, TvAbi.Arm64)?.version)
        assertEquals("0.2.0", latestTvRelease(feed, "0.2.0-beta.3", 5, TvAbi.Arm64, includeBeta = true)?.version)
    }

    @Test fun `beta preference changes the winner in a mixed feed without allowing same version updates`() {
        val feed = JsonArray(listOf(entry("0.2.1-Beta.1", 10, prerelease = true), entry("0.2.0", 8))).toString()
        assertEquals(8L, latestTvRelease(feed, "0.2.0-beta.5", 7, TvAbi.Arm64)?.code)
        assertEquals(10L, latestTvRelease(feed, "0.2.0-beta.5", 7, TvAbi.Arm64, includeBeta = true)?.code)
        assertNull(latestTvRelease(feed, "0.2.1-beta.1", 10, TvAbi.Arm64, includeBeta = true))
        val current = JsonArray(listOf(entry("0.2.0-beta.5", 7, prerelease = true))).toString()
        assertNull(latestTvRelease(current, "0.2.0-beta.5", 7, TvAbi.Arm64, includeBeta = true))
        assertEquals(7L, latestTvRelease(current, "0.2.0-beta.4", 6, TvAbi.Arm64, includeBeta = true)?.code)
    }

    @Test fun `neither channel accepts drafts or non beta preview builds`() {
        val feed = JsonArray(listOf(entry("0.3.0", 9, prerelease = true),
            entry("0.3.0-alpha.1", 10), entry("0.3.0-rc.1", 11), entry("0.3.0-beta.2", 12, draft = true)))
        assertNull(latestTvRelease(feed.toString(), "0.2.0", 8, TvAbi.Arm64))
        assertNull(latestTvRelease(feed.toString(), "0.2.0", 8, TvAbi.Arm64, includeBeta = true))
    }

    @Test fun `beta numbers compare numerically and stable outranks beta`() {
        val beta10 = requireNotNull(check(entry("0.2.0-beta.10", 12)))
        assertTrue(beta10.newerThan("0.2.0-beta.9", 11))
        assertFalse(beta10.newerThan("0.2.0-rc.1", 6))
        assertFalse(beta10.newerThan("0.2.0", 6))
        assertTrue(beta10.copy(version = "0.2.0").newerThan("0.2.0-beta.10", 11))
        assertTrue(beta10.copy(version = "0.3.0-beta.1").newerThan("0.2.0", 10))
        assertNull(check(entry("0.2.0-beta.2", 7), entry("0.2.0-beta.3", 7), entry("0.2.0", 5)))
    }

    @Test fun `only a published valid TV build with the expected asset is eligible`() {
        assertNull(check(entry(appId = "com.android.bilipai"), entry(name = "phone.apk"), entry(draft = true)))
        assertNull(check(entry(tag = "../bad"), entry(version = "0.2.0-beta.??"), entry(size = TV_MAX_APK + 1)))
        assertNull(check(entry(sha = "b".repeat(64)), JsonObject(emptyMap())))
        assertNull(tvReleaseMetadata("<!-- tv-build invalid -->"))
        assertNull(tvReleaseMetadata("unrelated release"))
        assertEquals(8L, check(entry(code = 8), entry(code = 6))?.code)
        assertNull(check())
    }

    @Test fun `both requests stay on the selected source and pinned repository`() {
        assertEquals(TvUpdateSource.Direct, TvUpdateSource.saved(null))
        assertEquals(TvUpdateSource.Direct, TvUpdateSource.saved("untrusted.example"))
        val release = requireNotNull(check(entry()))
        for (source in TvUpdateSource.entries) {
            val prefix = if (source == TvUpdateSource.Direct) "" else "https://${source.host}/"
            assertEquals(prefix + "https://api.github.com/repos/$TV_REPO/releases?per_page=20", source.releasesUrl)
            assertEquals(prefix + "https://github.com/$TV_REPO/releases/download/tv-v0.2.0-beta.4/BiliPai-TV-arm64-v8a.apk",
                source.downloadUrl(release))
            assertThrows(IllegalArgumentException::class.java) { source.downloadUrl(release.copy(tag = "../../test")) }
        }
    }
}
