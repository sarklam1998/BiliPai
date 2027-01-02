package com.android.bilipai.tv.ui.components

import androidx.compose.ui.res.stringResource
import com.android.bilipai.tv.R
import com.android.bilipai.tv.ui.drawSponsorMarkers
import com.android.purebilibili.data.model.response.SponsorProgressMarker
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import com.android.bilipai.tv.ui.isTvConfirmKey
import com.android.bilipai.tv.ui.tvTrackTouch
import com.android.bilipai.tv.ui.usingTvTouch
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.ui.TvMediaColors
import com.android.bilipai.tv.ui.TvUiTokens
import com.android.purebilibili.core.player.resolveProgressFraction
import com.android.purebilibili.core.ui.drawMediaProgressTrack
import com.android.purebilibili.core.util.FormatUtils

/**
 * 播放进度轨：深色半透明面板 + 品牌色进度轨，聚焦时以品牌色描边表达（与卡片焦点语言一致），
 * 不使用按钮聚焦底色。行为契约与旧实现一致：中心键开始预览、语义进度只反映实际位置、
 * 不可跳转时语义 disabled 且不构造假进度。
 */
@Composable
internal fun TvPlaybackProgress(
    positionMsProvider: () -> Long,
    bufferedPositionMsProvider: () -> Long,
    durationMs: Long,
    previewPositionMs: Long?,
    markers: List<SponsorProgressMarker> = emptyList(),
    canSeek: Boolean,
    onStartPreview: () -> Unit,
    modifier: Modifier = Modifier,
    onTouchPreview: (Long?) -> Unit = {},
    onTouchSeek: ((Long) -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val interactive = canSeek && durationMs > 0
    val touch = usingTvTouch() && onTouchSeek != null
    val trackHeight = if (focused || previewPositionMs != null) TvUiTokens.focusedProgressTrackHeight
        else TvUiTokens.progressTrackHeight
    val panelShape = TvUiTokens.shape(com.android.purebilibili.core.ui.ContainerLevel.Card)
    val actualTime = FormatUtils.formatDuration(positionMsProvider())
    val targetTime = previewPositionMs?.let { FormatUtils.formatDuration(it.coerceIn(0, durationMs.coerceAtLeast(0))) }
    val seekStateDescription = when {
        targetTime != null -> stringResource(R.string.tv_seek_semantics_preview_format, targetTime)
        interactive -> stringResource(R.string.tv_seek_semantics_position_format, actualTime)
        else -> stringResource(R.string.tv_seek_semantics_disabled)
    }
    Column(
        modifier = modifier
            .clip(panelShape)
            .background(if (focused) TvMediaColors.Panel else Color.Transparent, panelShape)
            .border(
                TvUiTokens.focusBorderWidth,
                if (focused && interactive) colors.primary else Color.Transparent,
                panelShape,
            )
            .padding(horizontal = TvUiTokens.cardPadding, vertical = 6.dp)
            .tvTrackTouch(interactive && onTouchSeek != null, durationMs, onTouchPreview) { onTouchSeek?.invoke(it) }
            .onFocusChanged { focused = it.isFocused }
            .focusProperties { canFocus = interactive }
            .onPreviewKeyEvent { event ->
                if (!interactive || previewPositionMs != null || !isTvConfirmKey(event.nativeKeyEvent.keyCode)) {
                    return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) onStartPreview()
                true
            }
            .focusable()
            .semantics {
                if (!interactive) disabled()
                if (durationMs > 0) progressBarRangeInfo = ProgressBarRangeInfo(
                    resolveProgressFraction(positionMsProvider(), durationMs), 0f..1f,
                )
                stateDescription = seekStateDescription
            }
            .testTag("tv-seek"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                if (durationMs > 0) stringResource(R.string.tv_seek_position_with_duration_format, actualTime, FormatUtils.formatDuration(durationMs))
                else stringResource(R.string.tv_seek_position_unknown_duration_format, actualTime),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White, maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    targetTime != null && touch -> stringResource(R.string.tv_touch_seek, targetTime)
                    targetTime != null -> stringResource(R.string.tv_seek_hint_preview_format, targetTime)
                    interactive && touch -> stringResource(R.string.tv_touch_hint)
                    interactive -> stringResource(R.string.tv_seek_hint_adjust)
                    durationMs <= 0 -> stringResource(R.string.tv_seek_hint_unknown_duration)
                    else -> stringResource(R.string.tv_seek_hint_unsupported)
                },
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (targetTime != null) colors.primary else Color.White.copy(alpha = .82f),
            )
        }
        if (durationMs > 0) {
            Spacer(Modifier.fillMaxWidth().height(28.dp).drawBehind {
                val actualFraction = resolveProgressFraction(positionMsProvider(), durationMs)
                drawMediaProgressTrack(
                    progressFraction = actualFraction,
                    bufferedFraction = resolveProgressFraction(bufferedPositionMsProvider(), durationMs),
                    trackHeightPx = trackHeight.toPx(),
                    activeColor = colors.primary,
                    bufferedColor = colors.onSurface.copy(alpha = 0.4f),
                    inactiveColor = colors.onSurface.copy(alpha = 0.22f),
                )
                drawSponsorMarkers(markers, durationMs, trackHeight.toPx())
                val radius = TvUiTokens.progressThumbSize.toPx() / 2f
                val fraction = previewPositionMs?.let { resolveProgressFraction(it, durationMs) } ?: actualFraction
                val x = (size.width * fraction).coerceIn(radius, (size.width - radius).coerceAtLeast(radius))
                if (previewPositionMs != null) {
                    val actualX = size.width * actualFraction
                    drawLine(colors.onSurface, Offset(actualX, size.height / 2f - radius),
                        Offset(actualX, size.height / 2f + radius), TvUiTokens.focusBorderWidth.toPx())
                    drawCircle(colors.primary, radius + TvUiTokens.focusBorderWidth.toPx(), Offset(x, size.height / 2f))
                }
                drawCircle(Color.White, radius, Offset(x, size.height / 2f))
            })
        }
    }
}
