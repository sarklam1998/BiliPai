package com.android.bilipai.tv.ui

/** Focus is restored by identity; if removed, choose the nearest surviving visible item. */
fun resolveTvFocusIndex(ids: List<String>, focusedId: String?, previousIndex: Int): Int? {
    if (ids.isEmpty()) return null
    val exact = focusedId?.let { ids.indexOf(it) } ?: -1
    return if (exact >= 0) exact else previousIndex.coerceIn(0, ids.lastIndex)
}

fun tvSeekTarget(currentMs: Long, deltaMs: Long, durationMs: Long): Long? {
    if (durationMs <= 0) return null
    return (currentMs.coerceAtLeast(0) + deltaMs).coerceIn(0, durationMs)
}

enum class TvPlayerBackAction { CloseDialog, CancelSeek, HideControls, LeavePlayer }
fun resolveTvPlayerBack(dialogOpen: Boolean, seeking: Boolean, controlsVisible: Boolean) = when {
    dialogOpen -> TvPlayerBackAction.CloseDialog
    seeking -> TvPlayerBackAction.CancelSeek
    controlsVisible -> TvPlayerBackAction.HideControls
    else -> TvPlayerBackAction.LeavePlayer
}

/** Fit a full grid in a TV window while allowing larger text and the five density steps. */
internal fun tvGridColumns(
    availableDp: Float, gapDp: Float, fontScale: Float, density: Float, home: Boolean = false,
): Int {
    // Standard TV grid: four columns. Compact modes remain available on smaller sets.
    val preferred = when {
        density >= 1.3f -> 2
        density >= 1.15f -> 3
        density >= 1f -> 4
        density >= .85f -> 5
        else -> 6
    }
    val minimum = (if (home) 174f else 182f) * density * fontScale.coerceAtLeast(1f)
    return ((availableDp + gapDp) / (minimum + gapDp)).toInt().coerceIn(1, preferred)
}

/** Fallback when an episode/recommendation has gone away or a resume action is no longer available. */
internal fun tvDetailTarget(
    requested: String, expanded: Boolean, primary: List<String>, secondary: List<String>,
    parts: List<String>, recommendations: List<String>,
): String = when (requested) {
    "description", "expand" -> if (expanded) "description" else "expand"
    in primary, in secondary, in parts, in recommendations -> requested
    else -> "play"
}

internal fun <T> tvPanelIndex(options: List<Pair<T, String>>, current: T?): Int? =
    if (options.isEmpty()) null else options.indexOfFirst { it.first == current }.coerceAtLeast(0)

internal fun isTvConfirmKey(code: Int): Boolean = when (code) {
    android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
    android.view.KeyEvent.KEYCODE_NUMPAD_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_A -> true
    else -> false
}
