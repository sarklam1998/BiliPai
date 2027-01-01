@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.purebilibili.core.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import androidx.media3.common.MimeTypes
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import com.android.purebilibili.core.network.cdn.CdnUrlClassifier
import com.android.purebilibili.data.model.response.DashAudio
import com.android.purebilibili.data.model.response.DashVideo
import com.android.purebilibili.data.model.response.PlayUrlData
import com.android.purebilibili.data.model.response.getBestAudio
import com.android.purebilibili.data.model.response.getBestVideo

/** Keep the network-core primary and clean, distinct-host backups in the same order for every source. */
fun orderedPlaybackUrls(preferred: String, original: String, backup: List<String>?): List<String> =
    CdnUrlClassifier.collectOrderedDashBaseUrls(preferred, original, backup)

data class PlaybackTracks(
    val video: DashVideo?,
    val audio: DashAudio?,
    val dolbyVisionSupported: Boolean,
    val dolbyAudioSupported: Boolean,
) {
    val videoUrls = video?.let { orderedPlaybackUrls(it.getValidUrl(), it.baseUrl, it.backupUrl) }.orEmpty()
    val audioUrls = audio?.let { orderedPlaybackUrls(it.getValidUrl(), it.baseUrl, it.backupUrl) }.orEmpty()
}

/** Shared by prefetch and playback. Only codec capabilities are stable across screens, not the HDMI display. */
object PlaybackTrackSelector {
    private data class Capabilities(val all: Set<String>, val hardware: Set<String>)

    private val decoders by lazy {
        runCatching {
            val all = mutableSetOf<String>()
            val hardware = mutableSetOf<String>()
            for (codec in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
                if (codec.isEncoder) continue
                val types = codec.supportedTypes
                all.addAll(types)
                val accelerated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) codec.isHardwareAccelerated
                else {
                    val name = codec.name.lowercase()
                    !name.startsWith("omx.google.") && !name.startsWith("c2.android.") && !name.startsWith("omx.ffmpeg.")
                }
                if (accelerated) hardware.addAll(types)
            }
            Capabilities(all, hardware)
        }.getOrDefault(Capabilities(setOf(MimeTypes.VIDEO_H264), emptySet()))
    }

    private val dolbyAudio by lazy {
        MimeTypes.AUDIO_E_AC3 in decoders.all || MimeTypes.AUDIO_E_AC3_JOC in decoders.all ||
            runCatching { FfmpegLibrary.supportsFormat(MimeTypes.AUDIO_E_AC3) }.getOrDefault(false)
    }

    fun warmUp() { decoders.all }

    fun select(
        context: Context, data: PlayUrlData, quality: Int, preferredCodec: String,
        audioQuality: Int = -1, preferHardware: Boolean = true, decoderFallback: Boolean = false,
    ): PlaybackTracks {
        val dash = data.dash ?: return PlaybackTracks(null, null, false, false)
        val dolbyVision = MimeTypes.VIDEO_DOLBY_VISION in decoders.all &&
            context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
                ?.hdrCapabilities?.supportedHdrTypes?.contains(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION) == true
        val supported = dash.copy(video = dash.video.filter { track ->
            val mime = MimeTypes.getMediaMimeType(track.codecs) ?: track.mimeType.ifBlank { MimeTypes.VIDEO_H264 }
            (mime != MimeTypes.VIDEO_DOLBY_VISION || dolbyVision) && mime in decoders.all &&
                (!decoderFallback || mime == MimeTypes.VIDEO_H264)
        })
        val codecs = if (preferHardware) decoders.hardware else decoders.all
        val video = supported.getBestVideo(
            quality, preferCodec = preferredCodec, secondPreferCodec = if (preferredCodec == "avc1") "hev1" else "avc1",
            isHevcSupported = MimeTypes.VIDEO_H265 in codecs, isAv1Supported = MimeTypes.VIDEO_AV1 in codecs,
            isDolbyVisionSupported = dolbyVision,
        )
        val audio = dash.getBestAudio(preferQuality = audioQuality, isDolbyAudioSupported = dolbyAudio)
        return PlaybackTracks(video, audio, dolbyVision, dolbyAudio)
    }
}
