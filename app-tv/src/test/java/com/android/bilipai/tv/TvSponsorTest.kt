package com.android.bilipai.tv

import com.android.purebilibili.data.model.response.SponsorSegment
import com.android.purebilibili.data.repository.SponsorBlockSegmentLoader
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvSponsorTest {
    private val ad = SponsorSegment(listOf(1f, 6f), "a", "sponsor")
    private val intro = SponsorSegment(listOf(7f, 12f), "b", "intro")

    @Test fun `prompt is opt in and an empty selection makes no queries`() {
        assertNull(TvPluginState().activeSponsor)
        val enabled = TvPluginState(mapOf(SPONSOR to true))
        assertFalse(enabled.activeSponsor!!.automatic)
        assertNull(enabled.copy(sponsor = enabled.sponsor.toggle("sponsor")).activeSponsor)
        val automatic = enabled.sponsor.toggle("intro").copy(automatic = true)
        assertEquals(automatic, Json.decodeFromString<TvSponsorOptions>(Json.encodeToString(automatic)))
    }

    @Test fun `markers and skips ignore non-skips invalid times wrong categories and duplicates`() {
        val timeline = TvSponsorTimeline(listOf(ad, ad.copy(UUID = "dup"), intro,
            ad.copy(UUID = "c", actionType = "mute"), ad.copy(UUID = "d", segment = listOf(0f,20f)),
            ad.copy(UUID = "e", segment = listOf(-1f,3f)), ad.copy(UUID = "f", segment = listOf(Float.NaN,6f)),
            ad.copy(UUID = "g", segment = listOf(4f,70f))), setOf("sponsor"), 20_000)
        assertEquals(listOf("a"), timeline.markers.map { it.segmentId })
        assertNull(timeline.candidate(999, emptySet()))
        assertEquals(6000L, timeline.candidate(1000, emptySet())?.endTimeMs)
        assertNull(timeline.candidate(5700, emptySet()))
        assertNull(timeline.candidate(2500, setOf("a")))
        assertNull(timeline.candidate(7200, emptySet()))
    }

    @Test fun `manual seeking suppresses intersecting intervals but not the next one`() {
        val timeline = TvSponsorTimeline(listOf(ad, ad.copy(UUID = "c", segment = listOf(2f,5f)), intro),
            setOf("sponsor","intro"), 20_000)
        val ignored = timeline.containing(3000)
        assertEquals(setOf("a", "c"), ignored)
        assertNull(timeline.candidate(3200, ignored))
        assertEquals("b", timeline.candidate(8000, ignored)?.UUID)
    }

    @Test fun `shared loader retries backup caches response and isolates parts and categories`() = runTest {
        val servers = mutableListOf<String>()
        val loader = SponsorBlockSegmentLoader("https://main.test/api", "https://backup.test/api",
            Json { ignoreUnknownKeys = true }, { 0L }) { req ->
            servers.add(req.url.host)
            val bad = req.url.host == "main.test"
            val json = """[{"videoID":"BV1","segments":[
                {"segment":[1,6],"cid":"12","UUID":"a","category":"sponsor"},
                {"segment":[7,12],"cid":13,"UUID":"b","category":"intro"}]}]"""
            Response.Builder().protocol(Protocol.HTTP_1_1).request(req).code(if (bad) 503 else 200)
                .message("test").body(json.toResponseBody()).build()
        }
        fun server() = "https://main.test/api"
        assertEquals(listOf("a"),loader.load("BV1",12,listOf("sponsor","intro"),server()).map { it.UUID })
        assertTrue(loader.load("BV1",13,listOf("sponsor"),server()).isEmpty())
        assertEquals(listOf("b"),loader.load("BV1",13,listOf("intro"),server()).map { it.UUID })
        assertEquals(listOf("main.test","backup.test"),servers)
    }
}
