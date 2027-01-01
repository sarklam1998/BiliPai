@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import com.android.bilipai.tv.TV_RECOMMENDED
import com.android.bilipai.tv.TV_POPULAR
import com.android.bilipai.tv.TV_CONTINUE
import com.android.bilipai.tv.TvScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.purebilibili.core.theme.DarkSurfaceElevated
import com.android.purebilibili.core.ui.ContainerLevel

// Use the legacy category ids expected by VideoCatalogRepository.getRegionVideos.
internal val regionLabels = linkedMapOf(
    4 to R.string.tv_region_games, 36 to R.string.tv_region_knowledge,
    188 to R.string.tv_region_tech, 1 to R.string.tv_region_animation,
    3 to R.string.tv_region_music, 211 to R.string.tv_region_food,
    160 to R.string.tv_region_life, 181 to R.string.tv_region_film,
    5 to R.string.tv_region_fun, 217 to R.string.tv_region_animals,
    234 to R.string.tv_region_sport, 129 to R.string.tv_region_dance,
    119 to R.string.tv_region_remix, 155 to R.string.tv_region_style,
    202 to R.string.tv_region_news, 223 to R.string.tv_region_cars,
)

internal fun normalizedRegions(ids: List<Int>): List<Int> =
    ids.distinct().filter { it in regionLabels }.ifEmpty { regionLabels.keys.toList() }

@Composable
internal fun TvRegionManager(ids: List<Int>, update: (List<Int>) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    TvDialogFrame(onDismiss) { dismiss ->
        Column(Modifier.width(500.dp).heightIn(max = 480.dp)
            .tvPanel(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated)
            .verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.tv_region_manage), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvAppButton(dismiss, Modifier.focusRequester(first)) { Text(stringResource(R.string.tv_action_close)) }
                TvAppButton({ update(regionLabels.keys.toList()) }) { Text(stringResource(R.string.tv_region_reset)) }
            }
            val interactive = LocalTvInteractive.current
            LaunchedEffect(interactive) { if (interactive) first.requestFocus() }
            (ids + (regionLabels.keys - ids.toSet())).forEach { id ->
                key(id) {
                    val enabled = id in ids
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(regionLabels.getValue(id)), Modifier.weight(1f))
                        TvAppButton({ update(if (enabled) ids - id else ids + id) },
                            enabled = !enabled || ids.size > 1) {
                            Text(stringResource(if (enabled) R.string.tv_region_hide else R.string.tv_region_show))
                        }
                        TvAppButton({ update(listOf(id) + (ids - id)) }) {
                            Text(stringResource(R.string.tv_region_first))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvTextTab(
    label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val fill = when {
        focused -> colors.onSurface
        selected -> colors.onSurface.copy(alpha = .7f)
        else -> Color.Transparent
    }
    Box(modifier.tvReturnFocus().onFocusChanged { focused = it.isFocused }
        .selectable(selected, enabled = LocalTvInteractive.current, role = Role.Tab,
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
        .heightIn(min = 32.dp).background(fill, CircleShape).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (focused || selected) colors.surface else colors.onSurface,
            style = MaterialTheme.typography.bodyLarge, maxLines = 1,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
internal fun TvHomeTabs(
    regions: List<Int>, selected: Int, navigation: FocusRequester, entry: FocusRequester,
    screen: TvScreen = TvScreen.Home, open: (TvScreen) -> Unit = {}, select: (Int) -> Unit,
) {
    val region = selected > 0
    val tabs = if (region) regions.map { it to regionLabels.getValue(it) } else
        listOf(TV_RECOMMENDED to R.string.tv_nav_home, TV_POPULAR to R.string.tv_screen_popular)
    Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp, start = 12.dp, end = 12.dp)) {
        Row(Modifier.align(Alignment.Center).padding(horizontal = 48.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            tabs.forEachIndexed { index, (id, label) ->
                key(id) {
                    val active = screen == TvScreen.Home && selected == id
                    TvTextTab(stringResource(label), active, Modifier.testTag("tv-home-tab:$id")
                        .then(if (active) Modifier.focusRequester(entry) else Modifier)
                        .focusProperties { if (index == 0) left = navigation }) { select(id) }
                }
            }
            if (!region) {
                homeSections.forEach { (page, title) ->
                    TvTextTab(stringResource(title), screen == page,
                        if (screen == page) Modifier.focusRequester(entry) else Modifier) { open(page) }
                }
                val active = screen == TvScreen.Home && selected == TV_CONTINUE
                TvTextTab(stringResource(R.string.tv_continue_watching), active,
                    if (active) Modifier.focusRequester(entry) else Modifier) { select(TV_CONTINUE) }
            }
        }
        androidx.compose.ui.viewinterop.AndroidView(modifier = Modifier.align(Alignment.TopEnd), factory = { ctx ->
            android.widget.TextClock(ctx).apply {
                format12Hour = "hh:mm"
                format24Hour = "HH:mm"
                textSize = 13f
                setTextColor(android.graphics.Color.WHITE)
                isFocusable = false
            }
        })
    }
}
