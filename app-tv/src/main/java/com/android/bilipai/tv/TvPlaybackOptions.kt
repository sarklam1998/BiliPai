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
    val autoPlay: Boolean = true,
    val showControls: Boolean = false,
    val dmTypes: Int = 7,
    val dmWeight: Int = 0,
    val dmSpacing: Int = 1,
    val subtitleSize: Int = 20,
    val subtitleOpacity: Int = 60,
    val subtitleBottom: Int = 40,
    val aspect: Int = 0,
) {
    companion object {
        val speeds = (1..12).map { it / 4f }
        val codecs = listOf(VideoDecodeFormat.AVC, VideoDecodeFormat.HEVC, VideoDecodeFormat.AV1)
    }
}
