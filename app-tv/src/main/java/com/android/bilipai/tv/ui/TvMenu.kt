@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import android.view.KeyEvent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.*
import com.android.bilipai.tv.R

internal enum class PlayerDialog { Settings, Quality, Speed, Episodes, Danmaku, Actions }

internal enum class TvMenuDepth {
    Categories, Options, Values;

    fun move(left: Boolean): TvMenuDepth = entries[(ordinal + if (left) 1 else -1).coerceIn(0, entries.lastIndex)]
}

internal enum class TvMenuCategory(val title: Int, val icon: ImageVector) {
    Picture(R.string.tv_menu_picture, Icons.Outlined.Tv),
    Danmaku(R.string.tv_setting_dm, Icons.AutoMirrored.Outlined.Comment),
    Subtitles(R.string.tv_menu_subtitles, Icons.Outlined.Subtitles),
    Other(R.string.tv_category_other, Icons.Outlined.MoreHoriz),
}

internal data class TvMenuEntry(
    val title: Int, val labels: List<String>, val selected: Int, val stepper: Boolean = false,
    val checked: Set<Int>? = null, val apply: (Int) -> Unit,
) {
    fun step(up: Boolean) = (selected + if (up) 1 else -1).coerceIn(0, labels.lastIndex)
}

/** Category, option and value are focus levels of a single menu, not stacked modal windows. */
@Composable
internal fun TvPlayerMenu(
    shortcut: PlayerDialog,
    close: () -> Unit,
    content: @Composable (TvMenuCategory) -> List<TvMenuEntry>,
) {
    var depth by remember {
        mutableStateOf(when (shortcut) {
            PlayerDialog.Settings -> TvMenuDepth.Categories
            PlayerDialog.Danmaku -> TvMenuDepth.Options
            else -> TvMenuDepth.Values
        })
    }
    var category by remember {
        mutableStateOf(if (shortcut == PlayerDialog.Danmaku) TvMenuCategory.Danmaku else TvMenuCategory.Picture)
    }
    val entries = content(category).filter { it.labels.isNotEmpty() }
    var itemId by remember { mutableIntStateOf(if (shortcut == PlayerDialog.Quality) R.string.tv_dialog_quality else entries.first().title) }
    val item = entries.firstOrNull { it.title == itemId } ?: entries.first()
    val focus = remember { FocusRequester() }
    val compact = depth != TvMenuDepth.Categories
    val navWidth by animateDpAsState(if (compact) 66.dp else 200.dp,
        if (LocalTvReduceMotion.current) snap() else spring(), label = "menu width")
    fun target(active: Boolean) = if (active) Modifier.focusRequester(focus) else Modifier
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        Box(Modifier.fillMaxSize().onPreviewKeyEvent {
            val key = it.nativeKeyEvent
            val down = key.action == KeyEvent.ACTION_DOWN
            when (key.keyCode) {
                KeyEvent.KEYCODE_MENU -> if (!down) close()
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (down && key.repeatCount == 0) depth = depth.move(key.keyCode == KeyEvent.KEYCODE_DPAD_LEFT)
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!item.stepper || depth != TvMenuDepth.Values) return@onPreviewKeyEvent false
                    if (down) item.apply(item.step(key.keyCode == KeyEvent.KEYCODE_DPAD_UP))
                }
                else -> return@onPreviewKeyEvent false
            }
            true
        }, contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.matchParentSize().tvTouch(onClick = close))
            Row(Modifier.fillMaxHeight().background(Color.Black.copy(alpha = .5f)).testTag("tv-player-menu"),
                verticalAlignment = Alignment.CenterVertically) {
                if (compact) key(item.title) {
                    val active = depth == TvMenuDepth.Values
                    if (item.stepper) {
                        Column(Modifier.width(216.dp).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            StepArrow(true) { depth = TvMenuDepth.Values; item.apply(item.step(true)) }
                            MenuRow(item.labels[item.selected], true, target(active), active) { depth = TvMenuDepth.Values }
                            StepArrow(false) { depth = TvMenuDepth.Values; item.apply(item.step(false)) }
                        }
                    } else {
                        Column(Modifier.width(216.dp).verticalScroll(rememberScrollState()).padding(vertical = 120.dp, horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item.labels.forEachIndexed { index, label ->
                                MenuRow(label, item.checked?.contains(index) ?: (index == item.selected),
                                    target(active && index == item.selected), active) { item.apply(index) }
                            }
                        }
                    }
                }
                key(category) {
                    Column(Modifier.width(216.dp).verticalScroll(rememberScrollState()).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        entries.forEach { entry ->
                            val active = depth == TvMenuDepth.Options
                            MenuRow(stringResource(entry.title), entry == item,
                                target(active && entry == item).onFocusChanged {
                                    if (it.isFocused) itemId = entry.title
                                }, active) {
                                itemId = entry.title
                                depth = TvMenuDepth.Values
                            }
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).width(navWidth),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvMenuCategory.entries.forEach { section ->
                        val selected = category == section
                        fun select() {
                            if (category != section) {
                                category = section
                                itemId = 0
                            }
                        }
                        MenuRow(stringResource(section.title), selected,
                            target(!compact && selected).onFocusChanged { if (it.isFocused) select() },
                            !compact, section.icon.takeIf { compact }) {
                            select()
                            depth = TvMenuDepth.Options
                        }
                    }
                }
            }
        }
        LaunchedEffect(depth, category, item.title.takeIf { depth == TvMenuDepth.Values }) {
            focus.requestFocus()
        }
    }
}

@Composable
private fun StepArrow(up: Boolean, step: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(48.dp).testTag(if (up) "tv-step-up" else "tv-step-down")
        .tvTouch(onClick = step), contentAlignment = Alignment.Center) {
        Text(if (up) "▲" else "▼", color = Color.White)
    }
}

@Composable
private fun MenuRow(
    label: String, selected: Boolean, modifier: Modifier, active: Boolean,
    icon: ImageVector? = null, choose: () -> Unit,
) {
    DenseListItem(selected = selected, onClick = choose, modifier = modifier.fillMaxWidth()
        .tvTouch(onClick = choose).focusProperties { canFocus = active }, headlineContent = {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, label, Modifier.size(32.dp))
            else Text(label, style = MaterialTheme.typography.titleLarge, maxLines = 1,
                textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
        }
    })
}

internal fun <T> menuChoice(title: Int, items: List<Pair<T, String>>, value: T, choose: (T) -> Unit) =
    TvMenuEntry(title, items.map { it.second }, items.indexOfFirst { it.first == value }.coerceAtLeast(0)) {
        choose(items[it].first)
    }

internal fun menuSteps(
    title: Int, range: IntRange, current: Int, label: (Int) -> String = { it.toString() }, set: (Int) -> Unit,
) = TvMenuEntry(title, range.map(label), current.coerceIn(range) - range.first, stepper = true) {
    set(it + range.first)
}

@Composable
internal fun danmakuMenu(
    onOff: List<String>, enabled: Boolean, toggle: () -> Unit,
    options: com.android.bilipai.tv.TvPlaybackOptions, change: (com.android.bilipai.tv.TvPlaybackOptions) -> Unit,
    dm: TvDanmakuSettings, update: (TvDanmakuSettings) -> Unit,
): List<TvMenuEntry> {
    val types = listOf(R.string.tv_menu_scroll, R.string.tv_menu_top, R.string.tv_menu_bottom).map { stringResource(it) }
    val density = listOf(R.string.tv_menu_sparse, R.string.tv_menu_normal, R.string.tv_menu_dense).map { stringResource(it) }
    fun percent(value: Float) = kotlin.math.round(value * 100).toInt()
    return listOf(
        TvMenuEntry(R.string.tv_menu_toggle, onOff, if (enabled) 0 else 1) { if (enabled != (it == 0)) toggle() },
        TvMenuEntry(R.string.tv_menu_type, types, 0,
            checked = types.indices.filter { (options.dmTypes and (1 shl it)) != 0 }.toSet()) {
            change(options.copy(dmTypes = options.dmTypes xor (1 shl it)))
        },
        menuSteps(R.string.tv_menu_scroll_speed, 2..18, kotlin.math.round(dm.speedScale * 10).toInt(),
            { "${it / 10f}x" }) { update(dm.copy(speedScale = it / 10f)) },
        TvMenuEntry(R.string.tv_menu_density, density, options.dmSpacing) { change(options.copy(dmSpacing = it)) },
        menuSteps(R.string.tv_menu_size, 50..400, percent(dm.textSizeDp / TV_DANMAKU_BASE_TEXT_SIZE_DP),
            { "$it%" }) { update(dm.copy(textSizeDp = TV_DANMAKU_BASE_TEXT_SIZE_DP * it / 100)) },
        menuSteps(R.string.tv_menu_opacity, 0..100, percent(dm.opacity),
            { "$it%" }) { update(dm.copy(opacity = it / 100f)) },
        menuSteps(R.string.tv_menu_area, 0..100, percent(dm.displayArea),
            { "$it%" }) { update(dm.copy(displayArea = it / 100f)) },
        menuSteps(R.string.tv_menu_filter, 0..10, options.dmWeight) { change(options.copy(dmWeight = it)) },
    )
}
