package com.android.bilipai.tv

import com.android.purebilibili.data.model.VideoDecodeFormat
import kotlinx.serialization.Serializable

@Serializable
data class TvPlaybackOptions(
    val speed: Float = 1f,
    val rememberSpeed: Boolean = false,
    val lastSpeed: Float? = null,
    val showRelated: Boolean = true,
    val showCommentCount: Boolean = true,
    val showActions: Boolean = true,
    val expandDescription: Boolean = false,
    val commentLocation: Boolean = true,
    val detailedTime: Boolean = false,
    val codec: String = "",
    val seekPreview: Boolean = true,
    val miniProgress: Boolean = false,
    val clock: Boolean = false,
    val autoRelated: Boolean = false,
    val autoPlay: Boolean = true,
    val insight: TvInsightMode = TvInsightMode.SMART,
    val forwardSeconds: Int = 10,
    val backwardSeconds: Int = 10,
    val dmTypes: Int = 7,
    val dmWeight: Int = 0,
    val dmSpacing: Int = 1,
    val subtitleSize: Int = 20,
    val subtitleOpacity: Int = 60,
    val subtitleBottom: Int = 40,
    val aspect: Int = 0,
) {
    val startSpeed: Float get() = if (rememberSpeed) lastSpeed?.takeIf { it in speeds } ?: speed else speed

    fun seekStepMs(forward: Boolean): Long {
        val seconds = if (forward) forwardSeconds else backwardSeconds
        return (seconds.takeIf { it in seekSteps } ?: 10) * (if (forward) 1000L else -1000L)
    }

    companion object {
        val seekSteps = listOf(5, 10, 15, 30, 60)
        val speeds = (1..12).map { it / 4f }
        val codecs = listOf(VideoDecodeFormat.AVC, VideoDecodeFormat.HEVC, VideoDecodeFormat.AV1)
    }
}

@Serializable
enum class TvInsightMode {
    OFF, SMART, ALWAYS;

    fun visible(controls: Boolean, software: Boolean, drops: Boolean) =
        this == ALWAYS || (this == SMART && (controls || software || drops))
}

internal val playbackJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
