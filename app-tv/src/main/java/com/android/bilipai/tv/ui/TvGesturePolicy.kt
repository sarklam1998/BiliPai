package com.android.bilipai.tv.ui

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal enum class TvDrag { Seek, Brightness, Volume, Ignore }

/** Decide once after touch slop. A diagonal or central vertical drag should not adjust the TV. */
internal fun tvDragAxis(startFraction: Float, dx: Float, dy: Float, slop: Float): TvDrag? {
    if (maxOf(abs(dx), abs(dy)) < slop) return null
    return when {
        abs(dx) > abs(dy) * 1.2f -> TvDrag.Seek
        abs(dy) <= abs(dx) * 1.2f -> TvDrag.Ignore
        startFraction < .4f -> TvDrag.Brightness
        startFraction > .6f -> TvDrag.Volume
        else -> TvDrag.Ignore
    }
}

/** Short clips can be traversed in one swipe. Long videos retain fine control near the playhead. */
internal fun tvSwipeSeek(startMs: Long, durationMs: Long, dx: Float, width: Int): Long? {
    if (durationMs <= 0L || width <= 0 || !dx.isFinite()) return null
    val span = (durationMs / 10).coerceIn(60_000L, 300_000L).coerceAtMost(durationMs)
    val delta = (dx.toDouble() / width).coerceIn(-1.0, 1.0) * span
    return tvSeekTarget(startMs.coerceIn(0, durationMs), delta.roundToLong(), durationMs)
}

internal fun tvTrackSeek(durationMs: Long, x: Float, width: Int): Long? {
    if (durationMs <= 0L || width <= 0 || !x.isFinite()) return null
    return ((x.toDouble() / width).coerceIn(0.0, 1.0) * durationMs).roundToLong()
}

internal fun tvDragLevel(level: Float, dy: Float, height: Int): Float {
    if (height <= 0 || !dy.isFinite()) return level
    return (level - dy / (height * .75f)).coerceIn(0f, 1f)
}

internal fun tvVolumeStep(fraction: Float, min: Int, max: Int): Int =
    min + (fraction.coerceIn(0f, 1f) * (max - min).coerceAtLeast(0)).roundToInt()
