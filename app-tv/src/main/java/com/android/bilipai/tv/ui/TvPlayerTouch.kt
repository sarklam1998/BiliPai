package com.android.bilipai.tv.ui

import android.media.AudioManager
import android.provider.Settings
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.purebilibili.core.util.FormatUtils
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** Window brightness is temporary. Only media volume uses a device setting. */
private class PlaybackLevels(private val window: Window?, private val audio: AudioManager?) {
    private val originalBrightness = window?.attributes?.screenBrightness
    private var changedBrightness = false
    private var minimum = 0
    private var maximum = 0
    private var volume = 0

    fun read(axis: TvDrag): Float? = runCatching {
        when (axis) {
            TvDrag.Brightness -> {
                val target = window ?: return null
                target.attributes.screenBrightness.takeIf { it >= 0f }
                    ?: (Settings.System.getInt(target.context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
                        .coerceIn(.01f, 1f)
            }
            TvDrag.Volume -> {
                val manager = audio ?: return null
                if (manager.isVolumeFixed) return null
                minimum = manager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
                maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                if (maximum <= minimum) return null
                volume = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
                volumeFraction()
            }
            else -> null
        }
    }.getOrNull()

    private fun volumeFraction() = (volume - minimum).toFloat() / (maximum - minimum)

    fun apply(axis: TvDrag, level: Float): Float? = runCatching {
        when (axis) {
            TvDrag.Brightness -> {
                val target = window ?: return null
                val clamped = level.coerceIn(.01f, 1f)
                target.attributes = target.attributes.apply { screenBrightness = clamped }
                changedBrightness = true
                clamped
            }
            TvDrag.Volume -> {
                val manager = audio ?: return null
                val next = tvVolumeStep(level, minimum, maximum)
                if (volume != next) {
                    manager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                    volume = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
                }
                volumeFraction()
            }
            else -> null
        }
    }.getOrNull()

    fun restore() {
        val target = window ?: return
        if (changedBrightness && originalBrightness != null) {
            target.attributes = target.attributes.apply { screenBrightness = originalBrightness }
        }
    }
}

private data class LevelFeedback(val axis: TvDrag, val percent: Int?)

/** Sibling underneath the controls. A tap on a control never also toggles the video. */
@Composable
internal fun TvVideoTouchLayer(
    mediaKey: Long, seekable: Boolean, durationMs: Long, position: () -> Long,
    previewMs: Long?, preview: (Long?) -> Unit, commit: (Long) -> Unit,
    tap: () -> Unit, doubleTap: () -> Unit, interact: () -> Unit,
    enabled: Boolean = true,
) {
    val window = LocalActivity.current?.window
    val context = LocalContext.current.applicationContext
    val levels = remember(window, context) { PlaybackLevels(window, context.getSystemService(AudioManager::class.java)) }
    DisposableEffect(levels) { onDispose { levels.restore() } }
    // Dialog windows temporarily hide the gesture surface, but do not end the playback session.
    if (!enabled) return
    val currentTap by rememberUpdatedState(tap)
    val currentDoubleTap by rememberUpdatedState(doubleTap)
    val startPosition by rememberUpdatedState(position)
    val updatePreview by rememberUpdatedState(preview)
    val finishSeek by rememberUpdatedState(commit)
    val activity by rememberUpdatedState(interact)
    var feedback by remember(mediaKey) { mutableStateOf<LevelFeedback?>(null) }
    var draggingLevel by remember(mediaKey) { mutableStateOf(false) }
    LaunchedEffect(draggingLevel, feedback != null) {
        if (!draggingLevel && feedback != null) {
            delay(650)
            feedback = null
        }
    }
    Box(Modifier.fillMaxSize().testTag("tv-video-touch")
        .pointerInput(mediaKey) {
            detectTapGestures(onTap = { currentTap() }, onDoubleTap = { currentDoubleTap() })
        }
        .pointerInput(mediaKey, seekable, durationMs) {
            awaitEachGesture {
                val first = awaitFirstDown(requireUnconsumed = false)
                var axis: TvDrag? = null
                var originMs = 0L
                var target: Long? = null
                var level: Float? = null
                var lastY = first.position.y
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.singleOrNull()
                        if (change == null || change.id != first.id || change.isConsumed) {
                            event.changes.forEach { it.consume() }
                            break
                        }
                        val motion = change.position - first.position
                        if (axis == null) {
                            axis = tvDragAxis(first.position.x / size.width.coerceAtLeast(1),
                                motion.x, motion.y, viewConfiguration.touchSlop)
                            if (axis == null) {
                                if (!change.pressed) break
                                continue
                            }
                            activity()
                            if (axis == TvDrag.Seek) {
                                if (!seekable) axis = TvDrag.Ignore
                                else originMs = startPosition()
                            } else if (axis != TvDrag.Ignore) {
                                draggingLevel = true
                                level = levels.read(axis)
                            }
                        }
                        change.consume()
                        when (axis) {
                            TvDrag.Seek -> {
                                target = tvSwipeSeek(originMs, durationMs, motion.x, size.width)
                                updatePreview(target)
                            }
                            TvDrag.Volume, TvDrag.Brightness -> {
                                level = level?.let { tvDragLevel(it, change.position.y - lastY, size.height) }
                                lastY = change.position.y
                                val result = level?.let { levels.apply(axis, it) }
                                if (result == null) level = null
                                feedback = LevelFeedback(axis, result?.let { (it * 100).roundToInt() })
                            }
                            else -> Unit
                        }
                        if (!change.pressed) {
                            target?.let(finishSeek)
                            activity()
                            break
                        }
                    }
                } finally {
                    if (target != null) updatePreview(null)
                    draggingLevel = false
                }
            }
        }, contentAlignment = Alignment.Center) {
        val info = feedback
        val message = when {
            previewMs != null -> stringResource(R.string.tv_touch_seek, FormatUtils.formatDuration(previewMs))
            info == null -> null
            info.percent == null -> stringResource(if (info.axis == TvDrag.Volume) R.string.tv_touch_volume_fixed else R.string.tv_touch_brightness_fixed)
            else -> stringResource(if (info.axis == TvDrag.Volume) R.string.tv_touch_volume else R.string.tv_touch_brightness, info.percent)
        }
        if (message != null) {
            Text(message, color = Color.White, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.background(Color.Black.copy(alpha = .78f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp).testTag("tv-touch-feedback"))
        }
    }
}

/** The hit area spans the padded track, so its x coordinate has the same origin as the drawn thumb. */
@Composable
internal fun Modifier.tvTrackTouch(
    enabled: Boolean, durationMs: Long, preview: (Long?) -> Unit, commit: (Long) -> Unit,
): Modifier {
    if (!enabled || !LocalTvInteractive.current) return this
    val update by rememberUpdatedState(preview)
    val seek by rememberUpdatedState(commit)
    return pointerInput(durationMs) {
        awaitEachGesture {
            val first = awaitFirstDown()
            first.consume()
            var dragging = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.id != first.id || change.isConsumed) break
                    val delta = change.position - first.position
                    if (!dragging && delta.getDistance() >= viewConfiguration.touchSlop) {
                        if (abs(delta.y) > abs(delta.x)) break
                        dragging = true
                    }
                    val target = tvTrackSeek(durationMs, change.position.x, size.width) ?: break
                    if (!change.pressed) {
                        change.consume()
                        seek(target)
                        break
                    }
                    if (dragging) {
                        change.consume()
                        update(target)
                    }
                }
            } finally {
                if (dragging) update(null)
            }
        }
    }
}
