package com.android.bilipai.tv

import com.android.purebilibili.data.model.response.SponsorBlockMarkerMode
import com.android.purebilibili.data.model.response.SponsorSegment
import com.android.purebilibili.data.model.response.normalizeSponsorSegments
import com.android.purebilibili.data.model.response.resolveSponsorProgressMarkers

/** A timeline belongs to one video part. Skip actions and markers use the same validated intervals. */
internal class TvSponsorTimeline(raw: List<SponsorSegment>, categories: Set<String>, durationMs: Long) {
    private val segments = normalizeSponsorSegments(raw.filter {
        it.isSkipType && it.category in categories && it.UUID.isNotBlank() &&
            it.segment.size == 2 && it.startTime.isFinite() && it.endTime.isFinite() &&
            it.startTime >= 0 && it.endTimeMs <= durationMs + 1000 &&
            it.startTimeMs < durationMs && it.endTimeMs - it.startTimeMs > 500 &&
            !(it.startTimeMs == 0L && it.endTimeMs >= durationMs)
    }).map { segment ->
        if (segment.endTimeMs <= durationMs) segment
        else segment.copy(segment = listOf(segment.startTime, durationMs / 1000f))
    }
    val markers = resolveSponsorProgressMarkers(segments, SponsorBlockMarkerMode.ALL_SKIPPABLE)

    fun candidate(positionMs: Long, consumed: Set<String>): SponsorSegment? =
        segments.firstOrNull { it.UUID !in consumed && positionMs in it.startTimeMs until it.endTimeMs - 500 }

    fun containing(positionMs: Long): Set<String> =
        segments.filter { positionMs in it.startTimeMs until it.endTimeMs }.mapTo(mutableSetOf()) { it.UUID }
}
