package com.android.bilipai.tv.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.bilipai.tv.ui.components.TvNavigationItem

internal fun playerPanelParent(panel: PlayerDialog?, fromSettings: Boolean): PlayerDialog? = when (panel) {
    PlayerDialog.DanmakuSize, PlayerDialog.DanmakuOpacity, PlayerDialog.DanmakuSpeed,
    PlayerDialog.DanmakuArea -> PlayerDialog.Danmaku
    PlayerDialog.Danmaku, PlayerDialog.Audio, PlayerDialog.Language, PlayerDialog.Subtitles ->
        if (fromSettings) PlayerDialog.Settings else null
    else -> null
}

/** Keep the video visible. The owner decides whether a choice closes the panel or opens a submenu. */
@Composable
internal fun <T> TvPlayerPanel(
    title: String,
    options: List<Pair<T, String>>,
    onDismiss: () -> Unit,
    onChoose: (T) -> Unit,
    selectedValue: T? = null,
    initialValue: T? = selectedValue,
) {
    val entry = tvPanelIndex(options, initialValue)
    val requester = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = entry ?: 0)
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            if (key.keyCode != KeyEvent.KEYCODE_DPAD_LEFT) return@onPreviewKeyEvent false
            if (key.action == KeyEvent.ACTION_UP) onDismiss()
            true
        }, contentAlignment = Alignment.CenterEnd) {
            val width = (maxWidth * .40f).coerceIn(334.dp, 496.dp).coerceAtMost(maxWidth)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                0f to Color.Transparent, .55f to Color.Black.copy(alpha = .18f), 1f to TvMediaColors.Deep)))
            Column(Modifier.width(width).fillMaxHeight().background(TvMediaColors.Deep.copy(alpha = .96f))
                .safeDrawingPadding().padding(horizontal = 18.dp, vertical = 16.dp).testTag("tv-player-panel"),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (options.isNotEmpty()) Text(options.size.toString(), style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary)
                }
                LazyColumn(state = list, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(options) { index, (value, label) ->
                        val selected = selectedValue != null && value == selectedValue
                        TvNavigationItem(selected, { onChoose(value) },
                            Modifier.fillMaxWidth().heightIn(min = 50.dp)
                                .then(if (index == entry) Modifier.focusRequester(requester) else Modifier)
                                .testTag("tv-player-option:$index")) {
                            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (selected) Icon(Icons.Filled.Check, null, Modifier.padding(start = 8.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                TvAppButton(onDismiss, Modifier.fillMaxWidth().then(if (entry == null) Modifier.focusRequester(requester) else Modifier)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null)
                    Text(stringResource(R.string.tv_panel_return))
                }
            }
        }
        LaunchedEffect(requester, entry) {
            if (entry != null) list.reveal(entry)
            requester.requestFocus()
        }
    }
}
