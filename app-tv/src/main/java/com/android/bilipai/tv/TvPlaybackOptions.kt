package com.android.bilipai.tv

import com.android.purebilibili.data.model.VideoDecodeFormat
import kotlinx.serialization.Serializable

@Serializable
data class TvPlaybackOptions(
    val speed: Float = 1f,
    val codec: String = "",
    val seekPreview: Boolean = true,
    val miniProgress: Boolean = false,
    val clock: Boolean = false,
    val autoRelated: Boolean = false,
    val showControls: Boolean = false,
) {
    companion object {
        val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        val codecs = listOf(VideoDecodeFormat.AVC, VideoDecodeFormat.HEVC, VideoDecodeFormat.AV1)
    }
}
