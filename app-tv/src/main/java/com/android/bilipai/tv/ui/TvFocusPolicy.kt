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

internal enum class HomeEntry { Hero, Continue, Grid }

internal fun homeEntry(focusedId: String?, hasContinue: Boolean, hasHero: Boolean, hasGrid: Boolean): HomeEntry =
    when {
        hasHero && focusedId?.startsWith("hero:") == true -> HomeEntry.Hero
        hasContinue && (focusedId == null || focusedId.startsWith("continue:")) -> HomeEntry.Continue
        hasGrid && focusedId != null && !focusedId.startsWith("continue:") -> HomeEntry.Grid
        hasHero -> HomeEntry.Hero
        else -> HomeEntry.Continue
    }

/** Keep cards legible across 720p, 1080p and low-density TV windows. */
internal fun tvGridColumns(availableDp: Float, gapDp: Float, fontScale: Float, density: Float): Int {
    val minWidth = 218f * fontScale.coerceAtLeast(1f) * density
    val limit = when {
        density >= 1.3f -> 3
        density >= 1f -> 4
        density >= 0.85f -> 5
        else -> 6
    }
    return ((availableDp + gapDp) / (minWidth + gapDp)).toInt().coerceIn(1, limit)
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
