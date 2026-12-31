package com.android.purebilibili.data.model.response

fun normalizeSponsorSegments(
    segments: List<SponsorSegment>
): List<SponsorSegment> {
    return segments.asSequence()
        .filter { segment ->
            segment.startTimeMs >= 0L && (
                segment.endTimeMs > segment.startTimeMs ||
                    (segment.actionType == SponsorActionType.POI && segment.endTimeMs == segment.startTimeMs) ||
                    (segment.actionType == SponsorActionType.FULL &&
                        segment.startTimeMs == 0L && segment.endTimeMs == 0L)
                )
        }
        .sortedWith(compareByDescending<SponsorSegment> { it.locked }.thenByDescending { it.votes })
        .distinctBy { (it.category to it.actionType) to (it.startTimeMs to it.endTimeMs) }
        .distinctBy { it.UUID }
        .sortedWith(compareBy<SponsorSegment> { it.startTimeMs }.thenBy { it.endTimeMs })
        .toList()
}

fun resolveSponsorProgressMarkers(
    segments: List<SponsorSegment>,
    markerMode: SponsorBlockMarkerMode,
    categoryColors: Map<String, String> = emptyMap(),
    includeWholeVideo: Boolean = false,
): List<SponsorProgressMarker> {
    if (markerMode == SponsorBlockMarkerMode.OFF) return emptyList()
    return segments.asSequence()
        .filter { segment ->
            when (markerMode) {
                SponsorBlockMarkerMode.OFF -> false
                SponsorBlockMarkerMode.SPONSOR_ONLY -> segment.category == com.android.purebilibili.data.model.response.SponsorCategory.SPONSOR
                SponsorBlockMarkerMode.ALL_SKIPPABLE -> true
            }
        }
        .filter { includeWholeVideo || it.actionType != SponsorActionType.FULL }
        .map { segment ->
            SponsorProgressMarker(
                segmentId = segment.UUID,
                category = segment.category,
                startTimeMs = segment.startTimeMs,
                endTimeMs = segment.endTimeMs,
                colorHex = categoryColors[segment.category],
                source = segment.source,
                note = segment.note,
                actionType = segment.actionType,
                remoteServerBaseUrl = segment.remoteServerBaseUrl,
            )
        }
        .toList()
}
