package com.android.bilipai.tv.ui

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvSponsorOptions
import com.android.bilipai.tv.TvSponsorTimeline
import com.android.purebilibili.core.player.SharedPlaybackSession
import com.android.purebilibili.core.player.SharedPlaybackState
import com.android.purebilibili.data.model.response.SponsorProgressMarker
import com.android.purebilibili.data.model.response.SponsorSegment
import com.android.purebilibili.data.repository.SponsorBlockRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal class TvSponsorPlayback(
    val markers: List<SponsorProgressMarker>,
    val prompt: SponsorSegment?,
    val notice: String?,
    val skip: () -> Unit,
    val dismiss: () -> Unit,
    val onUserSeek: (Long) -> Unit,
)

@Composable
internal fun rememberTvSponsor(
    options: TvSponsorOptions?, state: SharedPlaybackState, session: SharedPlaybackSession,
    requestedCid: Long, blocked: Boolean,
): TvSponsorPlayback {
    val bvid = state.info?.bvid.orEmpty()
    val cid = state.info?.cid ?: 0L
    val categories = options?.categories.orEmpty()
    val active = categories.isNotEmpty() && bvid.isNotBlank() && cid > 0 && (requestedCid <= 0 || requestedCid == cid)
    var raw by remember(bvid, cid, active, categories) { mutableStateOf(emptyList<SponsorSegment>()) }
    var consumed by remember(bvid, cid) { mutableStateOf(emptySet<String>()) }
    var notice by remember(bvid, cid) { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.tv_sponsor_failed)
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(bvid, cid, active, categories, state.firstFrameRendered) {
        if (!active || !state.firstFrameRendered || raw.isNotEmpty()) return@LaunchedEffect
        try {
            raw = SponsorBlockRepository.loadSegments(bvid, cid, categories.toList())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notice = failed
        }
    }
    LaunchedEffect(notice) {
        if (notice != null) { delay(2400); notice = null }
    }
    val timeline = remember(raw, categories, state.durationMs) {
        TvSponsorTimeline(raw, categories, state.durationMs)
    }
    val candidate = if (!blocked && active && state.canSeek && state.playing && !state.buffering)
        timeline.candidate(state.positionMs, consumed) else null

    fun skip() {
        val segment = candidate ?: return
        // A key-up or a delayed effect may arrive after a seek, pause or part change.
        val player = session.player
        if (!player.isPlaying || !player.isCurrentMediaItemSeekable || session.state.value.info?.cid != cid ||
            timeline.candidate(player.currentPosition, consumed)?.UUID != segment.UUID) return
        consumed = consumed + segment.UUID
        session.seekTo(segment.endTimeMs)
        session.tick()
        notice = context.getString(R.string.tv_sponsor_skipped, segment.categoryName)
    }

    LaunchedEffect(candidate, options?.automatic, state.positionMs) {
        if (candidate != null && options?.automatic == true) skip()
    }
    return TvSponsorPlayback(
        timeline.markers, candidate?.takeIf { options?.automatic == false }, notice,
        ::skip, { candidate?.let { consumed = consumed + it.UUID } },
        { target -> consumed = consumed + timeline.containing(target) },
    )
}

internal fun DrawScope.drawSponsorMarkers(markers: List<SponsorProgressMarker>, durationMs: Long, height: Float) {
    if (durationMs <= 0 || size.width <= 0) return
    for (marker in markers) {
        val left = size.width * marker.startTimeMs / durationMs
        val right = size.width * marker.endTimeMs / durationMs
        drawRect(sponsorColor(marker.category), Offset(left, (size.height - height) / 2),
            Size((right - left).coerceAtLeast(2f).coerceAtMost(size.width - left), height))
    }
}
