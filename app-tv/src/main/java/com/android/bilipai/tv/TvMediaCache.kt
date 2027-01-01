@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.bilipai.tv

import android.content.Context
import android.net.ConnectivityManager
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.android.purebilibili.core.player.PlaybackHttpDataSourceFactory
import com.android.purebilibili.core.player.PlaybackTrackSelector
import com.android.purebilibili.core.player.orderedPlaybackUrls
import com.android.purebilibili.data.model.response.PlayUrlData
import com.android.purebilibili.data.repository.videoPlaybackAccountScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest

internal const val TV_VIDEO_HEAD_BYTES = 512 * 1024
internal const val TV_AUDIO_HEAD_BYTES = 128 * 1024

internal fun tvHeadTargets(video: String?, audio: String?): List<Pair<String, Int>> {
    fun valid(url: String?) = url != null && (url.startsWith("https://") || url.startsWith("http://"))
    if (!valid(video)) return emptyList()
    return buildList {
        add(requireNotNull(video) to TV_VIDEO_HEAD_BYTES)
        if (audio != video && valid(audio)) add(requireNotNull(audio) to TV_AUDIO_HEAD_BYTES)
    }
}

// A signed URL or a new playback account must not accidentally reuse another representation.
internal fun tvMediaKey(account: String, url: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
    return account + ":" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
}

/** No cache lock waits on the player: a miss, a busy span, or a cache failure can use the network. */
internal object TvMediaCache {
    private val upstream by lazy {
        PlaybackHttpDataSourceFactory.create(mapOf(
            "Referer" to "https://www.bilibili.com",
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36",
        ))
    }

    @Volatile private var cachedFactory: CacheDataSource.Factory? = null
    @Volatile private var disabled = false

    @Synchronized
    private fun open(context: Context): CacheDataSource.Factory? {
        cachedFactory?.let { return it }
        if (disabled) return null
        return try {
            @Suppress("DEPRECATION")
            val cache = SimpleCache(File(context.cacheDir, "tv_media"), LeastRecentlyUsedCacheEvictor(64L * 1024 * 1024))
            CacheDataSource.Factory()
                .setCache(cache)
                .setCacheKeyFactory { spec -> tvMediaKey(videoPlaybackAccountScope(), spec.uri.toString()) }
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .also { cachedFactory = it }
        } catch (_: Exception) {
            disabled = true
            null
        }
    }

    fun factory(context: Context, privacy: Boolean): DataSource.Factory {
        val app = context.applicationContext
        if (privacy) return upstream
        return DataSource.Factory {
            (cachedFactory ?: open(app))?.createDataSource() ?: upstream.createDataSource()
        }
    }

    /** Only the confirmed detail page can warm a head. No background playback, cookie or progress report. */
    suspend fun prefetch(context: Context, data: PlayUrlData, quality: Int, codec: String) {
        try {
            val network = context.getSystemService(ConnectivityManager::class.java)
            if (network?.isActiveNetworkMetered != false) return
            val tracks = PlaybackTrackSelector.select(context, data, quality, codec)
            val video = tracks.videoUrls.firstOrNull() ?: data.durl.orEmpty().minByOrNull { it.order }?.let {
                orderedPlaybackUrls(it.getValidUrl(), it.url, it.backupUrl).firstOrNull()
            }
            val targets = tvHeadTargets(video, tracks.audioUrls.firstOrNull())
            if (targets.isEmpty()) return
            val factory = cachedFactory ?: open(context) ?: return
            withTimeoutOrNull(3_500L) {
                coroutineScope {
                    for ((url, limit) in targets) launch(Dispatchers.IO) {
                        val job = currentCoroutineContext()
                        val source = factory.createDataSource()
                        try {
                            runInterruptible {
                                try {
                                    source.open(DataSpec.Builder().setUri(url).setLength(limit.toLong()).build())
                                    val buffer = ByteArray(32 * 1024)
                                    var remaining = limit
                                    while (remaining > 0) {
                                        job.ensureActive()
                                        val count = source.read(buffer, 0, minOf(buffer.size, remaining))
                                        if (count == C.RESULT_END_OF_INPUT || count <= 0) break
                                        remaining -= count
                                    }
                                } finally {
                                    source.close()
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Misses are harmless. Playback has independent recovery and CDN selection.
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The optional prefetch must not affect detail navigation or the real playback request.
        }
    }
}
