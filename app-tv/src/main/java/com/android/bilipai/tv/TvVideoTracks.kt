@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.bilipai.tv

import android.content.Context
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import com.android.purebilibili.data.model.VideoDecodeFormat
import com.android.purebilibili.data.model.response.DashVideo
import com.android.purebilibili.data.model.response.PlayUrlData

internal enum class TvTrackSupport { HARDWARE, SOFTWARE, UNSUPPORTED, UNKNOWN }

internal fun frameRateValue(value: String): Float? {
    val parts = value.trim().split('/', limit = 2)
    val rate = parts[0].toFloatOrNull() ?: return null
    val divisor = if (parts.size == 1) 1f else parts[1].toFloatOrNull() ?: return null
    if (divisor <= 0f || rate <= 0f) return null
    return (rate / divisor).takeIf { it.isFinite() && it > 0 }
}

/** Select viable formats per quality before core-player ranks codecs and bandwidth. */
internal fun tvPlayableTracks(
    tracks: List<DashVideo>, codec: String?, support: (DashVideo) -> TvTrackSupport,
): List<DashVideo> {
    val requested = VideoDecodeFormat.fromCodecs(codec.orEmpty())
    val viable = tracks.mapNotNull { track ->
        if (track.getValidUrl().isBlank()) return@mapNotNull null
        val kind = support(track)
        if (kind == TvTrackSupport.UNSUPPORTED) return@mapNotNull null
        val av1 = track.decodeFormat == VideoDecodeFormat.AV1 || track.mimeType == MimeTypes.VIDEO_AV1 || track.codecid == 13
        if (av1 && requested != VideoDecodeFormat.AV1 && kind != TvTrackSupport.HARDWARE) {
            return@mapNotNull null
        }
        track to kind
    }
    val hardware = viable.filter { it.second == TvTrackSupport.HARDWARE }.mapTo(mutableSetOf()) { it.first.id }
    return viable.filter { (track, kind) ->
        track.id !in hardware || kind == TvTrackSupport.HARDWARE ||
            (requested != null && track.decodeFormat == requested)
    }.map { it.first }
}

/** The platform MIME list alone says nothing about the profile, bit depth, size or frame rate. */
internal class TvVideoTracks(context: Context) {
    private val app = context.applicationContext
    private data class Key(val codecs: String, val width: Int, val height: Int, val fps: Float?)
    private val cache = android.util.LruCache<Key, TvTrackSupport>(192)

    fun filter(data: PlayUrlData, codec: String?): PlayUrlData {
        val dash = data.dash ?: return data
        val tracks = tvPlayableTracks(dash.video, codec, ::support)
        return data.copy(dash = dash.copy(video = tracks))
    }

    private fun support(track: DashVideo): TvTrackSupport {
        val key = Key(track.codecs.trim(), track.width, track.height, frameRateValue(track.frameRate))
        cache.get(key)?.let { return it }
        val mime = MimeTypes.getVideoMediaMimeType(key.codecs) ?: return TvTrackSupport.UNKNOWN
        val format = Format.Builder().setCodecs(key.codecs).setSampleMimeType(mime)
            .setWidth(key.width.takeIf { it > 0 } ?: Format.NO_VALUE)
            .setHeight(key.height.takeIf { it > 0 } ?: Format.NO_VALUE)
            .setFrameRate(key.fps ?: Format.NO_VALUE.toFloat()).build()
        val result = try {
            val decoders = MediaCodecUtil.getDecoderInfosSoftMatch(MediaCodecSelector.DEFAULT, format, false, false)
                .filter { it.isFormatSupported(app, format) }
            when {
                decoders.isEmpty() -> TvTrackSupport.UNSUPPORTED
                decoders.any { it.hardwareAccelerated && !it.softwareOnly } -> TvTrackSupport.HARDWARE
                decoders.all { it.softwareOnly } -> TvTrackSupport.SOFTWARE
                else -> TvTrackSupport.UNKNOWN
            }
        } catch (_: MediaCodecUtil.DecoderQueryException) {
            return TvTrackSupport.UNKNOWN
        } catch (_: RuntimeException) {
            // A vendor codec may throw on a capability query. Let Media3 try AVC/HEVC.
            return TvTrackSupport.UNKNOWN
        }
        cache.put(key, result)
        return result
    }
}
