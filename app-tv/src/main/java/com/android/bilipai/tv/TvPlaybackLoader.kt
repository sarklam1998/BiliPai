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
import com.android.purebilibili.data.repository.ContentRequestException
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import retrofit2.HttpException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val STREAM_TTL_MS = 60_000L
internal const val TV_HISTORY_GRACE_MS = 250L

internal enum class TvLoadStage { Detail, Parallel, Stream, Position, Prepare }

internal data class TvPlaybackAccount(val scope: String, val generation: Long)

private data class DetailKey(val account: TvPlaybackAccount, val bvid: String, val aid: Long, val cid: Long)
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

private suspend fun <T : Any> boundedRequest(timeoutMs: Long, block: suspend () -> T): T {
    return withTimeoutOrNull(timeoutMs) { block() } ?: throw SocketTimeoutException()
}

private fun Throwable.isTransientDetailError() = when (this) {
    is IOException -> this !is javax.net.ssl.SSLPeerUnverifiedException
    is HttpException -> code() in 500..599 || code() == 408
    is ContentRequestException -> code in setOf(-500, -502, -503, -504)
    else -> false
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
    private val trackFilter: (PlayUrlData, String?) -> PlayUrlData = { data, _ -> data },
) {
    private val requests = CoroutineScope(scope.coroutineContext + io)
    // Share the retry budget between the focused card and the foreground request.
    // The only persistent detail cache is the account-scoped one in core-data.
    private val details = OnDemandRequestCache<DetailKey, Result<ViewInfo>>(1, 0L, requests)
    private val streams = OnDemandRequestCache<StreamKey, Result<PlayUrlData>>(
        6, STREAM_TTL_MS, requests, canCache = { it.getOrNull()?.let { data -> cacheableTvStreams(data, nowMs()) } == true },
    )
    // Only bridge the short detail -> play transition. Never keep a consumed resume position.
    private val positions = OnDemandRequestCache<Part, Result<Long?>>(4, 12_000L, requests, canCache = { it.isSuccess })

    fun clear() {
        streams.clearCompleted()
        positions.clearCompleted()
    }

    suspend fun invalidateDetail(bvid: String, aid: Long, cid: Long) = withContext(io) {
        details.invalidate(DetailKey(account(), bvid, aid, cid))
        SharedContentRepository.invalidateDetail(bvid, aid)
    }

    suspend fun resolveDetail(bvid: String, aid: Long, cid: Long, force: Boolean = false): Result<ViewInfo> = withContext(io) {
        if (force) invalidateDetail(bvid, aid, cid)
        val key = DetailKey(account(), bvid, aid, cid)
        details.getOrLoad(key) {
            suspend fun read(timeout: Long) = attempt {
                val info = boundedRequest(timeout) { detail(bvid, aid, cid).getOrThrow() }
                check(key.account == account()) { "Playback account changed" }
                info
            }
            val first = read(3_500L)
            if (first.exceptionOrNull()?.isTransientDetailError() == true) {
                delay(150)
                currentCoroutineContext().ensureActive()
                if (account() == key.account) read(5_000L) else first
            } else first
        }
    }

    private suspend fun fetch(key: StreamKey): PlayUrlData = streams.getOrLoad(key) {
        attempt {
            val data = boundedRequest(6_000L) {
                stream(key.part.bvid, key.part.cid, key.quality, key.language)
            }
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

    suspend fun load(request: SharedPlaybackRequest, refresh: Boolean, stage: (TvLoadStage) -> Unit = {}): Result<LoadedPlayback> = withContext(io) {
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
                stage(if (early == null) TvLoadStage.Detail else TvLoadStage.Parallel)
                val info = resolveDetail(request.bvid, request.aid, request.cid).getOrThrow()
                val part = Part(owner, info.bvid, info.cid)
                if (part != guessed) early?.cancel()
                if (refresh) streams.invalidate(key(part))
                val progress = if (request.startPositionMs == null) async { position(part) } else null
                try {
                    stage(TvLoadStage.Stream)
                    val data = attempt {
                        if (part == guessed && early != null) early.await().getOrThrow() else fetch(key(part))
                    }.getOrElse { throw PlaybackLoadException(info, it) }
                    // Probe on the load dispatcher and overlap it with progress lookup. Do not mutate
                    // the cached catalogue: a later manual codec selection needs all representations.
                    val filtered = trackFilter(data, request.videoCodec)
                    if (progress != null && !progress.isCompleted) stage(TvLoadStage.Position)
                    val serverMs = progress?.let { withTimeoutOrNull(TV_HISTORY_GRACE_MS) { it.await() } }
                    check(owner == account()) { "Playback account changed" }
                    stage(TvLoadStage.Prepare)
                    LoadedPlayback(info, filtered, serverMs)
                } finally {
                    progress?.cancel()
                    positions.invalidate(part)
                }
            }
        }
    }
}
