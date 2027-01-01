package com.android.bilipai.tv

import com.android.purebilibili.core.player.LoadedPlayback
import com.android.purebilibili.core.player.PlaybackLoadException
import com.android.purebilibili.core.player.SharedPlaybackRepository
import com.android.purebilibili.core.player.SharedPlaybackRequest
import com.android.purebilibili.core.store.TokenManager
import com.android.purebilibili.data.model.response.PlayUrlData
import com.android.purebilibili.data.model.response.ViewInfo
import com.android.purebilibili.data.repository.HistoryRepository
import com.android.purebilibili.data.repository.OnDemandRequestCache
import com.android.purebilibili.data.repository.SharedContentRepository
import com.android.purebilibili.data.repository.videoPlaybackAccountScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val STREAM_TTL_MS = 60_000L
internal const val TV_HISTORY_GRACE_MS = 250L

internal data class TvPlaybackAccount(val scope: String, val generation: Long)

private data class Part(val account: TvPlaybackAccount, val bvid: String, val cid: Long)
private data class StreamKey(val part: Part, val quality: Int, val language: String?)

private val deadline = Regex("[?&]deadline=(\\d+)(?:&|$)")
internal fun cacheableTvStreams(data: PlayUrlData, nowMs: Long): Boolean {
    val dash = data.dash
    val urls = buildList {
        dash?.video.orEmpty().forEach { add(it.baseUrl); addAll(it.backupUrl.orEmpty()) }
        (dash?.audio.orEmpty() + dash?.dolby?.audio.orEmpty() + listOfNotNull(dash?.flac?.audio)).forEach {
            add(it.baseUrl); addAll(it.backupUrl.orEmpty())
        }
        data.durl.orEmpty().forEach { add(it.url); addAll(it.backupUrl.orEmpty()) }
    }
    // Don't retain a signed URL whose remaining lifetime cannot cover this entry's TTL.
    return urls.any(String::isNotBlank) && urls.none { url ->
        val seconds = deadline.find(url)?.groupValues?.get(1)?.toLongOrNull()
        seconds != null && seconds <= (nowMs + STREAM_TTL_MS + 30_000L) / 1000L
    }
}

private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}

/** One owner per TV navigation stack. A prefetch never creates a player or reports progress. */
internal class TvPlaybackLoader(
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val account: () -> TvPlaybackAccount = {
        TokenManager.awaitRestore()
        TvPlaybackAccount(videoPlaybackAccountScope(), TokenManager.accountIdentity.value.generation)
    },
    private val cachedCid: (String, Long) -> Long = SharedContentRepository::cachedDetailCid,
    private val detail: suspend (String, Long, Long) -> Result<ViewInfo> = SharedContentRepository::detail,
    private val stream: suspend (String, Long, Int, String?) -> PlayUrlData = SharedPlaybackRepository::loadCatalogStreams,
    private val history: suspend (String, Long) -> Long? = { bvid, cid ->
        HistoryRepository.getPlaybackHistory(bvid, cid).getOrThrow().resumePositionMs(cid)
    },
    nowMs: () -> Long = System::currentTimeMillis,
) {
    private val requests = CoroutineScope(scope.coroutineContext + io)
    private val streams = OnDemandRequestCache<StreamKey, Result<PlayUrlData>>(
        6, STREAM_TTL_MS, requests, canCache = { it.getOrNull()?.let { data -> cacheableTvStreams(data, nowMs()) } == true },
    )
    // Only bridge the short detail -> play transition. Never keep a consumed resume position.
    private val positions = OnDemandRequestCache<Part, Result<Long?>>(4, 12_000L, requests, canCache = { it.isSuccess })

    fun clear() {
        streams.clearCompleted()
        positions.clearCompleted()
    }

    private suspend fun fetch(key: StreamKey): PlayUrlData = streams.getOrLoad(key) {
        attempt {
            val data = stream(key.part.bvid, key.part.cid, key.quality, key.language)
            check(key.part.account == account()) { "Playback account changed" }
            data
        }
    }.getOrThrow()

    private suspend fun position(part: Part) = positions.getOrLoad(part) {
        attempt { history(part.bvid, part.cid) }
    }.getOrNull()

    suspend fun prefetch(bvid: String, cid: Long, quality: Int): PlayUrlData? = withContext(io) {
        if (!bvid.startsWith("BV", ignoreCase = true) || cid <= 0L) return@withContext null
        val part = Part(account(), bvid, cid)
        attempt { fetch(StreamKey(part, quality, null)) }.getOrNull()
    }

    suspend fun prefetchHistory(info: ViewInfo) = withContext(io) {
        position(Part(account(), info.bvid, info.cid))
    }

    suspend fun load(request: SharedPlaybackRequest, refresh: Boolean): Result<LoadedPlayback> = withContext(io) {
        attempt {
            coroutineScope {
                val owner = account()
                val knownCid = request.cid.takeIf { it > 0 } ?: cachedCid(request.bvid, request.aid)
                val guessed = Part(owner, request.bvid, knownCid)
                fun key(part: Part) = StreamKey(part, request.quality, request.audioLanguage)
                // Speculative errors belong to the guessed part only. Always confirm via the shared detail cache.
                val early = if (!refresh && request.bvid.startsWith("BV", true) && knownCid > 0) {
                    async { attempt { fetch(key(guessed)) } }
                } else null
                val info = detail(request.bvid, request.aid, request.cid).getOrThrow()
                val part = Part(owner, info.bvid, info.cid)
                if (part != guessed) early?.cancel()
                if (refresh) streams.invalidate(key(part))
                val progress = if (request.startPositionMs == null) async { position(part) } else null
                try {
                    val data = attempt {
                        if (part == guessed && early != null) early.await().getOrThrow() else fetch(key(part))
                    }.getOrElse { throw PlaybackLoadException(info, it) }
                    val serverMs = progress?.let { withTimeoutOrNull(TV_HISTORY_GRACE_MS) { it.await() } }
                    check(owner == account()) { "Playback account changed" }
                    LoadedPlayback(info, data, serverMs)
                } finally {
                    progress?.cancel()
                    positions.invalidate(part)
                }
            }
        }
    }
}
