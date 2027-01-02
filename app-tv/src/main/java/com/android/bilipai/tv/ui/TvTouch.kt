package com.android.bilipai.tv.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.android.bilipai.tv.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * TV Material 1.0 handles D-pad activation and semantics, but has no pointer handler.
 * Do not add a second clickable/focus target. A parent scroller consuming movement
 * cancels the press, and changing progress or data during the tap must not restart it.
 */
@Composable
internal fun Modifier.tvTouch(
    enabled: Boolean = true,
    source: MutableInteractionSource? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    if (!LocalTvInteractive.current || !enabled) return this
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    val hasLongClick = onLongClick != null
    return pointerInput(source, hasLongClick) {
        detectTapGestures(
            onPress = { position ->
                if (source != null) {
                    val press = PressInteraction.Press(position)
                    source.tryEmit(press)
                    var released = false
                    try {
                        released = tryAwaitRelease()
                    } finally {
                        source.tryEmit(if (released) PressInteraction.Release(press) else PressInteraction.Cancel(press))
                    }
                }
            },
            onLongPress = if (hasLongClick) { _ -> longClick?.invoke() } else null,
            onTap = { click() },
        )
    }
}

@Composable
internal fun usingTvTouch() = LocalInputModeManager.current.inputMode == InputMode.Touch

/** Touch-only affordance for screens without a navigation rail. Never part of the D-pad chain. */
@Composable
internal fun TvTouchBack(modifier: Modifier, tint: Color, back: () -> Unit) {
    val label = stringResource(R.string.tv_panel_return)
    Box(modifier.size(48.dp).testTag("tv-touch-back").tvTouch(onClick = back)
        .semantics { onClick(label) { back(); true } }, contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, label, Modifier.size(32.dp), tint = tint)
    }
}
