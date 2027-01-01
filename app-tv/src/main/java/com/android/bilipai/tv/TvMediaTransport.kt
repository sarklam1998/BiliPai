@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.bilipai.tv

import androidx.media3.datasource.DataSource
import com.android.purebilibili.core.network.NetworkModule
import com.android.purebilibili.core.player.PlaybackHttpDataSourceFactory
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

private val requestRange = Regex("""bytes=(\d+)-(\d*)""", RegexOption.IGNORE_CASE)
private val responseRange = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

internal fun validTvRange(range: String?, status: Int, contentRange: String?, length: Long): Boolean {
    if (range == null) return status == 200 || status == 206
    val request = requestRange.matchEntire(range) ?: return false
    val start = request.groupValues[1].toLongOrNull() ?: return false
    val end = request.groupValues[2].toLongOrNull()
    // A whole-file reply at a later offset would force the player to discard the entire prefix.
    if (status == 200) return start == 0L && (end == null || length < 0 || length > end)
    if (status != 206) return false
    val actual = responseRange.matchEntire(contentRange.orEmpty()) ?: return false
    val first = actual.groupValues[1].toLongOrNull() ?: return false
    val last = actual.groupValues[2].toLongOrNull() ?: return false
    val size = actual.groupValues[3].toLongOrNull()
    return first == start && last >= first && (size == null || last < size) &&
        (end == null || end == last) && (length < 0 || length == last - first + 1)
}

/**
 * One set of signed alternatives per audio/video representation or progressive part.
 * Only retry a GET before handing bytes to Media3. Body read retries use Media3's new byte offset.
 */
internal class TvCdnInterceptor(groups: List<List<String>>) : Interceptor {
    private class Track(val urls: List<HttpUrl>) {
        @Volatile var working: HttpUrl? = null
    }
    private val tracks = buildMap {
        for (group in groups) {
            val track = Track(group.mapNotNull { it.toHttpUrlOrNull() }.distinct())
            for (url in track.urls) put(url, track)
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val track = tracks[request.url]
        if (request.method != "GET" || track == null) return chain.proceed(request)
        val choices = (listOfNotNull(track.working, request.url) + track.urls).distinct()
        var failure: IOException? = null
        for (url in choices) {
            if (chain.call().isCanceled() || Thread.currentThread().isInterrupted) throw IOException("Cancelled")
            val response = try {
                chain.proceed(request.newBuilder().url(url).build())
            } catch (e: IOException) {
                failure = e
                continue
            }
            // Preserve the end-of-file handling in OkHttpDataSource for an open-ended progressive seek.
            if (response.code == 416 && url == choices.last()) return response
            if (validTvRange(request.header("Range"), response.code, response.header("Content-Range"), response.body.contentLength())) {
                track.working = url
                return response
            }
            if (!response.isSuccessful && url == choices.last()) return response
            response.close()
            failure = IOException("Invalid media range (HTTP ${response.code})")
        }
        throw failure ?: IOException("No media source")
    }
}

internal fun tvMediaTransport(groups: List<List<String>>): DataSource.Factory {
    val client by lazy {
        NetworkModule.playbackOkHttpClient.newBuilder()
            .cache(null)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            // Switch the signed URL before shared network interceptors add host-specific headers.
            .apply { interceptors().add(0, TvCdnInterceptor(groups)) }
            .build()
    }
    return DataSource.Factory {
        PlaybackHttpDataSourceFactory.create(
            mapOf("Referer" to "https://www.bilibili.com/",
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"),
            okHttpOverride = client,
        ).createDataSource()
    }
}
