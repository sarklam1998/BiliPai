package com.android.bilipai.tv

import com.android.purebilibili.core.player.PlaybackLoadException
import com.android.purebilibili.core.player.SharedPlaybackRequest
import com.android.purebilibili.data.model.response.Durl
import com.android.purebilibili.data.model.response.PlayUrlData
import com.android.purebilibili.data.model.response.ViewInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TvPlaybackLoaderTest {
    private val request = SharedPlaybackRequest("BV1", cid = 7)
    private val info = ViewInfo(bvid = "BV1", cid = 7)
    private val media = PlayUrlData(quality = 64, durl = listOf(Durl(url = "https://example.test/video")))
    private var owner = TvPlaybackAccount("a", 1)
    private val calls = mutableListOf<Long>()
    private var reads = 0

    private fun TestScope.loader(
        confirmed: ViewInfo = info, cached: Long = 0,
        details: suspend () -> Result<ViewInfo> = { delay(100); Result.success(confirmed) },
        streams: suspend (Long) -> PlayUrlData = { delay(400); media },
        progress: suspend () -> Long? = { delay(200); 25_000L },
        filter: (PlayUrlData, String?) -> PlayUrlData = { data, _ -> data },
    ) = TvPlaybackLoader(this, StandardTestDispatcher(testScheduler), { owner },
        { _, _ -> cached }, { _, _, _ -> details() },
        { _, cid, _, _ -> calls.add(cid); streams(cid) },
        { _, _ -> reads++; progress() }, { 0L }, filter)

    @Test fun automaticTrackFilteringDoesNotPoisonTheCatalogueOnManualSwitch() = runTest {
        val loader = loader(filter = { data, codec -> if (codec == null) data.copy(quality = 32) else data })
        assertEquals(32, loader.load(request, false).getOrThrow().streams.quality)
        assertEquals(64, loader.load(request.copy(videoCodec = "av01"), false).getOrThrow().streams.quality)
        assertEquals(1, calls.size)
    }

    @Test fun diagnosticsFollowTheRealRequestAndResumePath() = runTest {
        val stages = mutableListOf<TvLoadStage>()
        loader(progress = { delay(350); null }).load(request, false) { stages.add(it) }.getOrThrow()
        assertEquals(listOf(TvLoadStage.Parallel, TvLoadStage.Stream, TvLoadStage.Position, TvLoadStage.Prepare), stages)
        stages.clear()
        loader().load(request.copy(cid = 0, startPositionMs = 5_000), false) { stages.add(it) }.getOrThrow()
        assertEquals(listOf(TvLoadStage.Detail, TvLoadStage.Stream, TvLoadStage.Prepare), stages)
    }

    @Test fun `known part overlaps detail streams and resume instead of adding three delays`() = runTest {
        val loaded = loader().load(request, false).getOrThrow()
        assertEquals(400L, currentTime)
        assertEquals(25_000L, loaded.serverPositionMs)
        assertEquals(listOf(7L), calls)
    }

    @Test fun `no part waits for detail while cached part takes the parallel path`() = runTest {
        loader().load(request.copy(cid = 0), false).getOrThrow()
        assertEquals(500L, currentTime)
        loader(cached = 7).load(request.copy(cid = 0), false).getOrThrow()
        assertEquals(900L, currentTime)
    }

    @Test fun `wrong part and its error cannot supersede confirmed playback`() = runTest {
        val loader = loader(info.copy(cid = 8), streams = { if (it == 7L) error("wrong part") else media })
        val data = loader.load(request, false).getOrThrow()
        assertEquals(8L, data.info.cid)
        assertEquals(listOf(7L, 8L), calls)
        assertEquals(1, reads)
    }

    @Test fun `failed detail cancels speculative network work`() = runTest {
        var stopped = false
        val loader = loader(details = { delay(100); Result.failure(IllegalArgumentException()) },
            streams = { try { awaitCancellation() } finally { stopped = true } })
        assertTrue(loader.load(request, false).isFailure)
        assertEquals(0, reads)
        assertTrue(stopped)
    }

    @Test fun `history timeout does not hold structured scope open or override an explicit seek`() = runTest {
        val loader = loader(progress = { awaitCancellation() })
        assertNull(loader.load(request, false).getOrThrow().serverPositionMs)
        assertEquals(400L + TV_HISTORY_GRACE_MS, currentTime)
        loader.load(request.copy(startPositionMs = 0), false).getOrThrow()
        assertEquals(1, reads)
        assertEquals(500L + TV_HISTORY_GRACE_MS, currentTime)
    }

    @Test fun `detail warmup joins flight and history is consumed once`() = runTest {
        val loader = loader()
        val warm = async { loader.prefetch(info.bvid, info.cid, 64) }
        val history = async { loader.prefetchHistory(info) }
        delay(300)
        loader.load(request, false).getOrThrow()
        warm.await(); history.await()
        assertEquals(400L, currentTime)
        assertEquals(1, reads)
        loader.load(request, false).getOrThrow()
        assertEquals(2, reads)
        assertEquals(1, calls.size)
    }

    @Test fun `retry account generation language and quality do not reuse the wrong URL`() = runTest {
        val loader = loader()
        loader.load(request, false).getOrThrow()
        loader.load(request, false).getOrThrow()
        loader.load(request, true).getOrThrow()
        loader.load(request.copy(audioLanguage = "jp"), false).getOrThrow()
        loader.load(request.copy(quality = 32), false).getOrThrow()
        owner = owner.copy(generation = 2)
        loader.load(request, false).getOrThrow()
        owner = owner.copy(scope = "b")
        loader.load(request, false).getOrThrow()
        assertEquals(6, calls.size)
    }

    @Test fun `stream failures are not cached and preserve detail for recovery`() = runTest {
        val loader = loader(streams = { if (calls.size == 1) error("offline") else media })
        val failure = loader.load(request, false).exceptionOrNull() as PlaybackLoadException
        assertEquals(info, failure.info)
        loader.load(request, false).getOrThrow()
        assertEquals(2, calls.size)
    }

    @Test fun `a change of account during a load invalidates the result`() = runTest {
        val loader = loader(streams = { owner = owner.copy(generation = 2); media })
        assertTrue(loader.load(request, false).isFailure)
        loader.load(request, false).getOrThrow()
        assertEquals(2, calls.size)
    }

    @Test fun `do not cache a signed stream about to expire`() {
        fun url(deadline: Long) = media.copy(durl = listOf(Durl(url = "https://example.test/v?x=1&deadline=$deadline")))
        assertFalse(cacheableTvStreams(url(180), 100_000))
        assertTrue(cacheableTvStreams(url(200), 100_000))
        assertFalse(cacheableTvStreams(PlayUrlData(), 100_000))
    }

    @Test fun `focused card and direct play share a single transient retry`() = runTest {
        var attempts = 0
        val loader = loader(details = {
            delay(100)
            if (++attempts == 1) Result.failure(java.io.EOFException()) else Result.success(info)
        })
        val focus = async { loader.resolveDetail("BV1", 0, 7) }
        delay(50)
        val loaded = loader.load(request, false).getOrThrow()
        assertEquals(loaded.info, focus.await().getOrThrow())
        assertEquals(2, attempts)
        assertEquals(listOf(7L), calls)
    }

    @Test fun `detail timeout ends in a visible error and next load works in place`() = runTest {
        var attempts = 0
        val loader = loader(details = {
            if (++attempts <= 2) awaitCancellation()
            Result.success(info)
        })
        val error = loader.resolveDetail("BV1", 0, 7).exceptionOrNull()
        assertTrue(error is java.net.SocketTimeoutException)
        assertEquals(2, attempts)
        assertTrue(currentTime < 9000L)
        assertEquals(info, loader.resolveDetail("BV1", 0, 7).getOrThrow())
    }

    @Test fun `leaving a card cancels the last waiter without retrying`() = runTest {
        var attempts = 0
        var stopped = false
        val loader = loader(details = {
            attempts++
            try { awaitCancellation() } finally { stopped = true }
        })
        val focus = async { loader.resolveDetail("BV1", 0, 7) }
        delay(50)
        focus.cancel()
        testScheduler.advanceUntilIdle()
        assertTrue(stopped)
        assertEquals(1, attempts)
    }

    @Test fun `non-network detail errors are returned immediately`() = runTest {
        var attempts = 0
        val failure = IllegalStateException("restricted")
        val loader = loader(details = { attempts++; Result.failure(failure) })
        val result = loader.resolveDetail("BV1", 0, 7).exceptionOrNull()
        assertTrue(result is IllegalStateException)
        assertEquals(failure.message, result?.message)
        assertEquals(1, attempts)
        assertEquals(0L, currentTime)
    }

    @Test fun `stalled stream is bounded and remains retryable`() = runTest {
        val loader = loader(streams = { if (calls.size == 1) awaitCancellation() else media })
        val error = loader.load(request, false).exceptionOrNull()
        assertTrue(error is PlaybackLoadException && error.cause is java.net.SocketTimeoutException)
        assertEquals(6000L, currentTime)
        assertEquals(media, loader.load(request, true).getOrThrow().streams)
    }

    @Test fun `foreground stage trace follows actual detail and stream path`() = runTest {
        val stages = mutableListOf<TvLoadStage>()
        loader(progress = { delay(800); null }).load(request, false) { stages += it }.getOrThrow()
        assertEquals(listOf(TvLoadStage.Parallel, TvLoadStage.Stream, TvLoadStage.Position, TvLoadStage.Prepare), stages)
        stages.clear()
        loader().load(request.copy(cid = 0, startPositionMs = 0), false) { stages += it }.getOrThrow()
        assertEquals(listOf(TvLoadStage.Detail, TvLoadStage.Stream, TvLoadStage.Prepare), stages)
    }
}
