@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import com.android.bilipai.tv.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.layout.Box
import com.android.purebilibili.core.ui.motion.AppMotionEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import android.view.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.bilipai.tv.ui.components.TvNavigationItem
import com.android.purebilibili.core.ui.AppSpacingTokens
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.core.theme.DarkSurfaceElevated
import com.android.bilipai.tv.QrPhase
import com.android.bilipai.tv.TvUiState
import com.android.bilipai.tv.TvPlaybackOptions
import com.android.purebilibili.data.model.VideoQuality

@Composable
internal fun TvLoginContent(state: TvUiState, requester: FocusRequester, onRefresh: () -> Unit, onSignOut: () -> Unit) {
    val interactive = LocalTvInteractive.current
    val loggedIn = state.account != null || state.qr.phase == QrPhase.Success
    LaunchedEffect(requester, loggedIn, interactive) { if (interactive) requester.requestFocus() }
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (loggedIn) {
                state.account?.let { TvAvatar(it.face, Modifier.size(96.dp)) }
                Text(stringResource(R.string.tv_login_signed_in_format, state.account?.uname
                    ?: stringResource(R.string.tv_login_reading_account)), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.tv_login_sync_hint))
                state.accountError?.let { Text(it) }
                TvAppButton(onSignOut, Modifier.focusRequester(requester)) { Text(stringResource(R.string.tv_action_sign_out)) }
            } else {
                Box(Modifier.size(250.dp).background(Color.White, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                    state.qr.bitmap?.let { Image(it.asImageBitmap(), stringResource(R.string.tv_qr_content_desc), Modifier.size(240.dp)) }
                }
                Text(stringResource(R.string.tv_qr_scan_instruction), Modifier.padding(top = 12.dp), fontSize = 26.sp)
                Text(when (state.qr.phase) {
                    QrPhase.Loading -> stringResource(R.string.tv_qr_phase_loading)
                    QrPhase.Waiting -> stringResource(R.string.tv_qr_phase_waiting)
                    QrPhase.Scanned -> stringResource(R.string.tv_qr_phase_scanned)
                    QrPhase.Expired -> stringResource(R.string.tv_qr_phase_expired)
                    QrPhase.Failed -> state.qr.error ?: stringResource(R.string.tv_qr_phase_failed)
                    QrPhase.Success -> stringResource(R.string.tv_qr_phase_success)
                }, style = MaterialTheme.typography.titleMedium)
                TvAppButton(onRefresh, Modifier.focusRequester(requester), isLoading = state.qr.phase == QrPhase.Loading) {
                    Text(stringResource(R.string.tv_action_refresh_qr))
                }
                Text(stringResource(R.string.tv_qr_cancel_hint), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private enum class SettingSection(val title: Int) {
    Playback(R.string.tv_category_player),
    Visual(R.string.tv_category_ui),
    Network(R.string.tv_category_network),
    Plugins(R.string.tv_plugins),
    Other(R.string.tv_category_other),
    Storage(R.string.tv_category_storage),
    Info(R.string.tv_category_info),
    About(R.string.tv_category_about),
}

@Composable
private fun TvSettingsPanes(entry: FocusRequester, content: @Composable (SettingSection) -> Unit) {
    var selected by rememberSaveable { mutableStateOf(SettingSection.Playback) }
    var editing by remember { mutableStateOf(false) }
    val categories = remember { SettingSection.entries.associateWith { FocusRequester() } }
    val options = remember { FocusRequester() }
    val interactive = LocalTvInteractive.current
    fun back() { categories.getValue(selected).requestFocus() }
    BackHandler(enabled = interactive && editing) { back() }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(3f).fillMaxHeight()) {
            TvPageTitle(stringResource(R.string.tv_settings_title))
            Column(Modifier.focusGroup().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingSection.entries.forEach { section ->
                    val active = selected == section
                    androidx.tv.material3.ListItem(selected = active, enabled = interactive,
                        onClick = { options.requestFocus() },
                        modifier = Modifier.fillMaxWidth().testTag("tv-settings-category:$section")
                            .tvTouch {
                                selected = section
                                categories.getValue(section).requestFocus()
                            }
                            .focusRequester(categories.getValue(section))
                            .then(if (active) Modifier.focusRequester(entry) else Modifier)
                            .focusProperties { right = options }.tvReturnFocus()
                            .onFocusChanged { if (it.isFocused) selected = section },
                        headlineContent = {
                            Text(stringResource(section.title), Modifier.padding(horizontal = 16.dp),
                                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        })
                }
            }
        }
        key(selected) {
            Column(Modifier.weight(7f).fillMaxHeight().padding(top = 48.dp)
                .onFocusChanged { editing = it.hasFocus }
                .onPreviewKeyEvent {
                    if (it.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_DPAD_LEFT) return@onPreviewKeyEvent false
                    if (it.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) back()
                    true
                }.focusRequester(options).focusGroup().testTag("tv-settings-options")
                .verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) { content(selected) }
        }
    }
}

@Composable
internal fun TvSettingsContent(state: TvUiState, requester: FocusRequester, onQuality: (Int) -> Unit,
    onAutoContinue: () -> Unit, onDanmaku: () -> Unit, onPrivacy: () -> Unit, onClearSearchHistory: () -> Unit, onReduceMotion: () -> Unit = {}, onSimpleEffects: () -> Unit = {}, onDensity: (Float) -> Unit = {}, onDynamicColor: () -> Unit = {}, onLanguage: (String) -> Unit = {},
    onFilters: (com.android.bilipai.tv.TvContentFilters) -> Unit,
    onPlugin: (String) -> Unit, onSponsor: (String?) -> Unit,
    onClearImages: () -> Unit, onClearLocal: () -> Unit,
    onSearchOptions: (com.android.bilipai.tv.TvSearchOptions) -> Unit,
    onPlayback: (TvPlaybackOptions) -> Unit, onRegions: (List<Int>) -> Unit) {
    var filterEditor by remember { mutableStateOf<Int?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var manageRegions by remember { mutableStateOf(false) }
    var playbackDialog by remember { mutableStateOf<Int?>(null) }
    var chooseQuality by remember { mutableStateOf(false) }
    var densityDialog by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf(false) }
    val interactive = LocalTvInteractive.current
    val currentLanguageLabel = when (state.appLanguage) {
        "zh-CN" -> stringResource(R.string.tv_settings_language_zh_cn)
        "zh-TW" -> stringResource(R.string.tv_settings_language_zh_tw)
        "en" -> stringResource(R.string.tv_settings_language_en)
        else -> stringResource(R.string.tv_settings_language_system)
    }
    val returnTarget = LocalTvReturnTarget.current
    val dialogOpen = chooseQuality || densityDialog || languageDialog || feedback ||
        confirmClear || manageRegions || playbackDialog != null || filterEditor != null
    LaunchedEffect(requester, interactive, dialogOpen) {
        if (interactive && !dialogOpen) (returnTarget?.requester ?: requester).requestFocus()
    }
    TvSettingsPanes(requester) { section ->
        when (section) {
            SettingSection.Playback -> {
                val options = state.playback
                val codecs = listOf("" to stringResource(R.string.tv_quality_auto)) +
                    TvPlaybackOptions.codecs.map { it.codecs to it.description }
                TvSetting(R.string.tv_auto_play, hint = R.string.tv_auto_play_hint, checked = options.autoPlay) {
                    onPlayback(options.copy(autoPlay = !options.autoPlay))
                }
                TvSetting(R.string.tv_settings_default_quality_label, hint = R.string.tv_settings_quality_hint,
                    value = VideoQuality.fromCode(state.quality)?.tvLocalizedLabel() ?: state.quality.toString()) { chooseQuality = true }
                TvSetting(R.string.tv_codec, hint = R.string.tv_setting_codec_hint, value = codecs.toMap()[options.codec]) {
                    playbackDialog = R.string.tv_codec
                }
                TvSetting(R.string.tv_default_speed, hint = R.string.tv_setting_default_speed_hint, value = "${options.speed}x") {
                    playbackDialog = R.string.tv_default_speed
                }
                TvSetting(R.string.tv_remember_speed, checked = options.rememberSpeed) {
                    onPlayback(options.copy(rememberSpeed = !options.rememberSpeed))
                }
                when (playbackDialog) {
                    R.string.tv_default_speed -> TvSettingChoice(stringResource(R.string.tv_default_speed),
                        TvPlaybackOptions.speeds.map { it to "${it}x" }, { playbackDialog = null },
                        { onPlayback(options.copy(speed = it)) }, options.speed)
                    R.string.tv_codec -> TvSettingChoice(stringResource(R.string.tv_codec), codecs,
                        { playbackDialog = null }, { onPlayback(options.copy(codec = it)) }, options.codec)
                }
                TvSetting(R.string.tv_setting_auto, hint = R.string.tv_setting_auto_hint, checked = state.autoContinue, onClick = onAutoContinue)
                TvSetting(R.string.tv_auto_related, checked = options.autoRelated) { onPlayback(options.copy(autoRelated = !options.autoRelated)) }
                TvSetting(R.string.tv_setting_dm, hint = R.string.tv_setting_dm_hint, checked = state.danmakuEnabled, onClick = onDanmaku)
                TvSetting(R.string.tv_seek_preview, checked = options.seekPreview) { onPlayback(options.copy(seekPreview = !options.seekPreview)) }
                TvSetting(R.string.tv_mini_progress, checked = options.miniProgress) { onPlayback(options.copy(miniProgress = !options.miniProgress)) }
                TvSetting(R.string.tv_player_interact_setting, checked = options.showActions) {
                    onPlayback(options.copy(showActions = !options.showActions))
                }
                TvSetting(R.string.tv_clock, checked = options.clock) { onPlayback(options.copy(clock = !options.clock)) }
                val insight = insightChoices()
                TvSetting(R.string.tv_menu_debug, hint = R.string.tv_insight_hint, value = insight.toMap()[options.insight]) {
                    playbackDialog = R.string.tv_menu_debug
                }
                if (playbackDialog == R.string.tv_menu_debug) TvSettingChoice(stringResource(R.string.tv_menu_debug), insight,
                    { playbackDialog = null }, { onPlayback(options.copy(insight = it)) }, options.insight)
                for (forward in listOf(true, false)) {
                    val title = if (forward) R.string.tv_seek_forward else R.string.tv_seek_back
                    val step = if (forward) options.forwardSeconds else options.backwardSeconds
                    TvSetting(title, value = stringResource(R.string.tv_seek_seconds, step)) { playbackDialog = title }
                    if (playbackDialog == title) TvSettingChoice(stringResource(title), seekChoices(), { playbackDialog = null },
                        { onPlayback(if (forward) options.copy(forwardSeconds = it) else options.copy(backwardSeconds = it)) }, step)
                }
            }
            SettingSection.Visual -> {
                TvSetting(R.string.tv_settings_language_label, value = currentLanguageLabel) { languageDialog = true }
                val options = state.playback
                TvSetting(R.string.tv_expand_description, checked = options.expandDescription) {
                    onPlayback(options.copy(expandDescription = !options.expandDescription))
                }
                TvSetting(R.string.tv_show_related, checked = options.showRelated) {
                    onPlayback(options.copy(showRelated = !options.showRelated))
                }
                TvSetting(R.string.tv_show_comment_count, checked = options.showCommentCount) {
                    onPlayback(options.copy(showCommentCount = !options.showCommentCount))
                }
                TvSetting(R.string.tv_comment_ip, checked = options.commentLocation) {
                    onPlayback(options.copy(commentLocation = !options.commentLocation))
                }
                TvSetting(R.string.tv_comment_time, checked = options.detailedTime) {
                    onPlayback(options.copy(detailedTime = !options.detailedTime))
                }
                TvSetting(R.string.tv_region_manage) { manageRegions = true }
                if (manageRegions) TvRegionManager(state.regions, onRegions) { manageRegions = false }
                TvSetting(R.string.tv_settings_grid_density_label, value = gridDensityLabel(state.gridDensity)) { densityDialog = true }
                TvSetting(R.string.tv_setting_motion, checked = state.reduceMotion, onClick = onReduceMotion)
                TvSetting(R.string.tv_setting_blur, hint = R.string.tv_settings_visual_hint, checked = !state.simpleEffects, onClick = onSimpleEffects)
                TvSetting(R.string.tv_setting_colors, hint = R.string.tv_settings_dynamic_color_follow, checked = state.dynamicColor, onClick = onDynamicColor)
            }
            SettingSection.Network -> {
                TvUpdateSourceSetting()
                TvLanSettings(state.filters, onFilters)
            }
            SettingSection.Other -> {
                TvSetting(R.string.tv_setting_history, checked = state.privacyMode, onClick = onPrivacy)
                val search = state.searchOptions
                TvSetting(R.string.tv_search_hot_toggle, checked = search.hot) { onSearchOptions(search.copy(hot = !search.hot)) }
                TvSetting(R.string.tv_search_suggest_toggle, checked = search.suggestions) {
                    onSearchOptions(search.copy(suggestions = !search.suggestions))
                }
                TvSetting(R.string.tv_search_history_toggle, checked = search.history) {
                    onSearchOptions(search.copy(history = !search.history))
                }
            }
            SettingSection.Plugins -> {
                TvPluginCenter(state.plugins, onPlugin, onSponsor)
                val filters = state.filters
                val fields = mapOf(R.string.tv_filter_titles to filters.titles,
                    R.string.tv_filter_creators to filters.creators, R.string.tv_filter_mids to filters.mids,
                    R.string.tv_filter_danmaku to filters.danmaku)
                fields.forEach { (id, value) -> TvSetting(id, value = value) { filterEditor = id } }
                filterEditor?.let { id ->
                    TvTextEditor(stringResource(id), fields.getValue(id), { value ->
                        onFilters(when (id) {
                            R.string.tv_filter_titles -> filters.copy(titles = value)
                            R.string.tv_filter_creators -> filters.copy(creators = value)
                            R.string.tv_filter_mids -> filters.copy(mids = value)
                            else -> filters.copy(danmaku = value)
                        })
                    }, { filterEditor = null })
                }
            }
            SettingSection.Storage -> {
                TvSetting(R.string.tv_clear_images, hint = R.string.tv_setting_images_hint, onClick = onClearImages)
                TvSetting(R.string.tv_clear_local, hint = R.string.tv_setting_local_hint) { confirmClear = true }
                if (confirmClear) TvChoiceDialog(stringResource(R.string.tv_clear_local_confirm),
                    listOf(false to stringResource(R.string.tv_action_cancel), true to stringResource(R.string.tv_action_confirm_clear)),
                    { confirmClear = false }, { if (it) onClearLocal() })
                TvSetting(R.string.tv_action_clear_search_history, hint = R.string.tv_setting_search_hint, onClick = onClearSearchHistory)
            }
            SettingSection.Info -> {
                val context = androidx.compose.ui.platform.LocalContext.current
                val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                Text(stringResource(R.string.tv_setting_device), style = MaterialTheme.typography.titleLarge)
                Text("${android.os.Build.MANUFACTURER}  ${android.os.Build.MODEL}")
                Text("Android ${android.os.Build.VERSION.RELEASE}  ·  API ${android.os.Build.VERSION.SDK_INT}")
                Text(android.os.Build.SUPPORTED_ABIS.joinToString())
                Text(stringResource(R.string.tv_setting_version), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.tv_settings_version_format, version))
            }
            SettingSection.About -> {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Image(androidx.compose.ui.res.painterResource(R.drawable.tv_icon), null, Modifier.size(64.dp))
                    Text("BiliPai TV", Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                }
                TvUpdateSettings()
                TvSetting(R.string.tv_action_feedback) { feedback = true }
            }
        }
    }
    if (feedback) TvDialogFrame({ feedback = false }) { dismiss ->
        val focus = remember { FocusRequester() }
        Column(Modifier.tvPanel(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated).padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TvLinkQr(com.android.bilipai.tv.TvUpdateRepository.feedbackUrl, stringResource(R.string.tv_qr_feedback_hint))
            FocusButton(stringResource(R.string.tv_action_close), dismiss, focus)
        }
    }
    if (chooseQuality) TvSettingChoice(stringResource(R.string.tv_settings_default_quality_label), VideoQuality.entries.map { it.code to it.tvLocalizedLabel() },
        onDismiss = { chooseQuality = false }, onChoose = onQuality, selectedValue = state.quality)
    if (densityDialog) TvSettingChoice(stringResource(R.string.tv_settings_grid_density_label), GRID_DENSITY_STEPS.map { it to gridDensityLabel(it) },
        onDismiss = { densityDialog = false }, onChoose = { densityDialog = false; onDensity(it) },
        selectedValue = state.gridDensity)
    if (languageDialog) TvSettingChoice(
        stringResource(R.string.tv_settings_language_label),
        listOf(
            "" to stringResource(R.string.tv_settings_language_system),
            "zh-CN" to stringResource(R.string.tv_settings_language_zh_cn),
            "zh-TW" to stringResource(R.string.tv_settings_language_zh_tw),
            "en" to stringResource(R.string.tv_settings_language_en),
        ),
        onDismiss = { languageDialog = false },
        onChoose = { languageDialog = false; onLanguage(it) },
        selectedValue = state.appLanguage,
    )
}

@Composable
internal fun <T> TvChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    onDismiss: () -> Unit,
    onChoose: (T) -> Unit,
    selectedValue: T? = null,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = options.indexOfFirst { it.first == selectedValue }.coerceAtLeast(0)
    TvDialogFrame(onDismiss) { dismiss ->
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
        val interactive = LocalTvInteractive.current
        val requester = remember { FocusRequester() }
        // Only the initially selected item should claim focus, never again as the user scrolls through it.
        var focusPending by remember { mutableStateOf(true) }
        Column(modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 440.dp)
            .tvPanel(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated)
            .padding(TvUiTokens.pagePadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            LazyColumn(Modifier.weight(1f, fill = false), state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(options.size) { index ->
                    val (value, label) = options[index]
                    val initial = index == selectedIndex && focusPending
                    TvNavigationItem(selected = value == selectedValue, onClick = { onChoose(value); dismiss() },
                        modifier = Modifier.fillMaxWidth()
                            .then(if (initial) Modifier.focusRequester(requester) else Modifier)) {
                        Text((if (value == selectedValue) stringResource(R.string.tv_current_prefix) else "") + label,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (initial) LaunchedEffect(interactive) {
                        if (interactive) focusPending = !requester.requestFocus()
                    }
                }
            }
            TvAppButton(onClick = dismiss,
                modifier = if (options.isEmpty()) Modifier.focusRequester(requester) else Modifier) { Text(stringResource(R.string.tv_action_cancel)) }
            LaunchedEffect(interactive, options.isEmpty()) {
                if (interactive && options.isEmpty()) requester.requestFocus()
            }
        }
    }
}

/** Retain the surface for its exit; disable input at the start of closing. */
@Composable
internal fun TvDialogFrame(onDismiss: () -> Unit, content: @Composable (dismiss: () -> Unit) -> Unit) {
    val parentInteractive = LocalTvInteractive.current
    val transition = remember { MutableTransitionState(false).apply { targetState = true } }
    LaunchedEffect(parentInteractive) { if (!parentInteractive) transition.targetState = false }
    val reduce = LocalTvReduceMotion.current
    val latestDismiss by rememberUpdatedState(onDismiss)
    val dismiss = { transition.targetState = false; Unit }
    Dialog(onDismissRequest = dismiss) {
        AnimatedVisibility(transition,
            enter = fadeIn(tween(if (reduce) 0 else TvMotion.enterMs, easing = AppMotionEasing.Continuity)) +
                scaleIn(
                    initialScale = 0.96f,
                    animationSpec = tween(if (reduce) 0 else TvMotion.enterMs, easing = AppMotionEasing.Continuity),
                    transformOrigin = TransformOrigin.Center,
                ),
            exit = fadeOut(tween(if (reduce) 0 else TvMotion.exitMs, easing = AppMotionEasing.Continuity)) +
                scaleOut(
                    targetScale = 0.96f,
                    animationSpec = tween(if (reduce) 0 else TvMotion.exitMs, easing = AppMotionEasing.Continuity),
                    transformOrigin = TransformOrigin.Center,
                )) {
            CompositionLocalProvider(LocalTvInteractive provides (parentInteractive && transition.targetState), LocalTvReturnTarget provides null) {
                Box(if (transition.targetState) Modifier else Modifier.focusProperties { canFocus = false }.onPreviewKeyEvent { true }) { content(dismiss) }
            }
        }
    }
    LaunchedEffect(transition.isIdle, transition.currentState, transition.targetState) {
        if (transition.isIdle && !transition.currentState && !transition.targetState) latestDismiss()
    }
}


@Composable
internal fun TvTextEditor(
    title: String, initial: String, save: (String) -> Unit, close: () -> Unit,
    comment: Boolean = false,
) {
    var invalid by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(initial) }
    val input = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    TvDialogFrame(close) { dismiss ->
        val interactive = LocalTvInteractive.current
        Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .tvPanel(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated)
            .padding(TvUiTokens.pagePadding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (!comment) Text(stringResource(R.string.tv_filter_hint))
            if (invalid) Text(stringResource(R.string.tv_empty_message), color = MaterialTheme.colorScheme.error)
            BasicTextField(draft, { draft = it.take(500); invalid = false }, singleLine = !comment,
                maxLines = if (comment) 4 else 1, readOnly = !interactive,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); saveFocus.requestFocus() }),
                modifier = Modifier.fillMaxWidth().focusRequester(input)
                    .onPreviewKeyEvent {
                        when (it.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_CENTER -> {
                                if (it.nativeKeyEvent.action == KeyEvent.ACTION_UP) keyboard?.show()
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                if (it.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                    keyboard?.hide()
                                    saveFocus.requestFocus()
                                }
                                true
                            }
                            else -> false
                        }
                    }
                    .tvPanel(TvUiTokens.shape(ContainerLevel.Card)).padding(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                if (!comment) TvAppButton({ draft = ""; input.requestFocus() }) { Text(stringResource(R.string.tv_action_clear_search)) }
                TvAppButton(dismiss) { Text(stringResource(R.string.tv_action_cancel)) }
                TvAppButton({
                    if (comment && draft.isBlank()) {
                        invalid = true
                        input.requestFocus()
                    } else {
                        save(draft.trim())
                        dismiss()
                    }
                }, Modifier.focusRequester(saveFocus)) {
                    Text(stringResource(if (comment) R.string.tv_confirm_send else R.string.tv_action_save))
                }
            }
            LaunchedEffect(interactive) { if (interactive) input.requestFocus() }
        }
    }
}
