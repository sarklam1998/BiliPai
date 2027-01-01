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

/** Only local timings and decoder counters. No request identifiers, URLs or server messages. */
@Composable
internal fun TvPlayerDiagnostics(
    session: SharedPlaybackSession, state: SharedPlaybackState, stage: StateFlow<TvLoadStage>,
    mode: TvInsightMode, controls: Boolean, modifier: Modifier = Modifier,
) {
    val step by stage.collectAsStateWithLifecycle()
    val label = loadingLabel(state, step)
    if (state.status == PlaybackStatus.Failed || state.status == PlaybackStatus.Ended) return
    if (label == null && mode == TvInsightMode.OFF) return
    val diagnostics = remember(session) { VideoDecoderDiagnostics.observe(session.player) }
    val decoder by diagnostics.collectAsStateWithLifecycle()
    if (label == null && !mode.visible(controls, decoder.kind == VideoDecoderKind.SOFTWARE, decoder.dropRateWarning.isNotEmpty())) return
    val elapsed by produceState(0L, label != null) {
        if (label != null) {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                value = SystemClock.elapsedRealtime() - start
                delay(200)
            }
        }
    }
    val format = session.player.videoFormat
    val buffer = (state.bufferedPositionMs - state.positionMs).coerceAtLeast(0)
    val lines = mutableListOf<String>()
    if (label != null) lines += stringResource(label) + "  ·  " + elapsed + " ms"
    val quality = state.qualities.firstOrNull { it.first == state.actualQuality }?.second
    val video = listOfNotNull(
        quality, format?.takeIf { it.width > 0 && it.height > 0 }?.let { "${it.width}×${it.height}" },
        format?.codecs?.takeIf { it.isNotBlank() }, format?.bitrate?.takeIf { it > 0 }?.let { "${it / 1000} kb/s" },
    )
    if (video.isNotEmpty()) lines += video.joinToString("  ·  ")
    if (state.status == PlaybackStatus.Ready) {
        lines += listOfNotNull(
            decoder.kind.takeUnless { it == VideoDecoderKind.UNKNOWN }?.localizedLabel(LocalContext.current),
            stringResource(R.string.tv_menu_buffer) + "  $buffer ms",
            stringResource(R.string.tv_dropped_frames, decoder.droppedFrames),
        ).joinToString("  ·  ")
    }
    Text(lines.joinToString("\n"), modifier.testTag("tv-load-info")
        .background(Color.Black.copy(alpha = .65f)).padding(horizontal = 10.dp, vertical = 6.dp),
        color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp)
}
