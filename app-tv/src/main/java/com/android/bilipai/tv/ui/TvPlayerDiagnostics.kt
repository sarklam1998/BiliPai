@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.bilipai.tv.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvInsightMode
import com.android.bilipai.tv.TvLoadStage
import com.android.bilipai.tv.TvPlaybackOptions
import com.android.purebilibili.core.player.PlaybackStatus
import com.android.purebilibili.core.player.SharedPlaybackSession
import com.android.purebilibili.core.player.SharedPlaybackState
import com.android.purebilibili.core.player.VideoDecoderDiagnostics
import com.android.purebilibili.core.player.VideoDecoderKind
import com.android.purebilibili.data.model.VideoDecodeFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun insightChoices() = listOf(
    TvInsightMode.OFF to stringResource(R.string.tv_state_off),
    TvInsightMode.SMART to stringResource(R.string.tv_insight_smart),
    TvInsightMode.ALWAYS to stringResource(R.string.tv_insight_always),
)

@Composable
internal fun seekChoices() = TvPlaybackOptions.seekSteps.map { it to stringResource(R.string.tv_seek_seconds, it) }

internal fun loadingLabel(state: SharedPlaybackState, stage: TvLoadStage): Int? = when (state.status) {
    PlaybackStatus.Idle -> R.string.tv_loading_prepare
    PlaybackStatus.Recovering -> R.string.tv_player_recovering
    PlaybackStatus.Loading -> when (stage) {
        TvLoadStage.Detail -> R.string.tv_loading_info
        TvLoadStage.Parallel -> R.string.tv_loading_parallel
        TvLoadStage.Stream -> R.string.tv_loading_stream
        TvLoadStage.Position -> R.string.tv_loading_position
        TvLoadStage.Prepare -> R.string.tv_loading_prepare
    }
    PlaybackStatus.Ready -> when {
        !state.firstFrameRendered -> R.string.tv_loading_frame
        state.buffering -> R.string.tv_loading_buffer
        else -> null
    }
    PlaybackStatus.Ended, PlaybackStatus.Failed -> null
}

internal fun videoEncoding(mime: String?, codecs: String?, trackCodecs: String): String {
    val format = when (mime) {
        "video/avc" -> VideoDecodeFormat.AVC
        "video/hevc" -> VideoDecodeFormat.HEVC
        "video/av01" -> VideoDecodeFormat.AV1
        "video/dolby-vision" -> VideoDecodeFormat.DVH1
        else -> VideoDecodeFormat.fromCodecs(codecs.orEmpty()) ?: VideoDecodeFormat.fromCodecs(trackCodecs)
    }
    return when (format) {
        VideoDecodeFormat.AVC -> "AVC (H.264)"
        VideoDecodeFormat.HEVC -> "HEVC (H.265)"
        else -> format?.description ?: "—"
    }
}

internal fun videoRate(formatBps: Int?, trackBps: Int): String {
    val bps = formatBps?.takeIf { it > 0 } ?: trackBps.takeIf { it > 0 } ?: return "—"
    return "${bps / 1000} kb/s"
}

internal fun bufferTime(bufferedMs: Long, positionMs: Long): String {
    val ms = (bufferedMs - positionMs).coerceAtLeast(0L)
    return "${ms / 1000}.${ms % 1000 / 100} s"
}

/** Only local timings, format names and counters. No URLs, request identifiers or server messages. */
@Composable
internal fun TvPlayerDiagnostics(
    session: SharedPlaybackSession, state: SharedPlaybackState, stage: StateFlow<TvLoadStage>,
    mode: TvInsightMode, controls: Boolean, receiveRate: StateFlow<Long?>, modifier: Modifier = Modifier,
) {
    val step by stage.collectAsStateWithLifecycle()
    val label = loadingLabel(state, step)
    if (state.status == PlaybackStatus.Failed || state.status == PlaybackStatus.Ended) return
    if (label == null && mode == TvInsightMode.OFF) return
    val diagnostics = remember(session) { VideoDecoderDiagnostics.observe(session.player) }
    val decoder by diagnostics.collectAsStateWithLifecycle()
    if (label == null && !mode.visible(controls, decoder.kind == VideoDecoderKind.SOFTWARE, decoder.dropRateWarning.isNotEmpty())) return
    val elapsed by produceState(0L, label != null) {
        value = 0L
        if (label != null) {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                value = SystemClock.elapsedRealtime() - start
                delay(200)
            }
        }
    }
    val lines = mutableListOf<String>()
    if (label != null) lines += stringResource(label) + "  ·  " + elapsed + " ms"
    if (state.status == PlaybackStatus.Ready) {
        val receiveBps by receiveRate.collectAsStateWithLifecycle()
        val format = session.player.videoFormat
        val encoding = videoEncoding(format?.sampleMimeType, format?.codecs, state.videoCodecs)
        val bitrate = videoRate(format?.bitrate, state.videoBitrate)
        val speed = receiveBps?.let { "${it / 1000} kb/s" } ?: "—"
        val buffer = bufferTime(state.bufferedPositionMs, state.positionMs)
        lines += listOfNotNull(
            state.qualities.firstOrNull { it.first == state.actualQuality }?.second,
            format?.takeIf { it.width > 0 && it.height > 0 }?.let { "${it.width}×${it.height}" },
            stringResource(R.string.tv_menu_codec) + "  " + encoding,
        ).joinToString("  ·  ")
        lines += stringResource(R.string.tv_diag_decoder) + "  " +
            decoder.decoderName.ifBlank { "—" } + "  ·  " + decoder.kind.localizedLabel(LocalContext.current)
        lines += stringResource(R.string.tv_diag_bitrate) + "  $bitrate  ·  " +
            stringResource(R.string.tv_diag_receive) + "  $speed"
        lines += stringResource(R.string.tv_menu_buffer) + "  $buffer  ·  " +
            stringResource(R.string.tv_dropped_frames, decoder.droppedFrames)
    }
    Text(lines.joinToString("\n"), modifier.testTag("tv-load-info")
        .background(Color.Black.copy(alpha = .65f)).padding(horizontal = 10.dp, vertical = 6.dp),
        color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp)
}
