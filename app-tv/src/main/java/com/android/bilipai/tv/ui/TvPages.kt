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
import androidx.compose.foundation.layout.BoxWithConstraints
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
internal fun TvSearchInput(state: TvUiState, requester: FocusRequester, onSearch: (String) -> Unit,
    onSuggest: (String) -> Unit = {}, navigationFocus: FocusRequester? = null) {
    val interactive = LocalTvInteractive.current
    var draft by rememberSaveable { mutableStateOf(state.query) }
    val submitFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun submit() { if (interactive && draft.isNotBlank()) { keyboard?.hide(); onSearch(draft) } }
    LaunchedEffect(requester, interactive) {
        if (interactive && state.catalog.items.isEmpty()) requester.requestFocus()
    }
    // 实时联想（SearchRepository.getSuggest）：输入防抖 300ms；清空输入回落到历史/热词。
    LaunchedEffect(draft) { kotlinx.coroutines.delay(300); onSuggest(draft) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BasicTextField(value = draft, onValueChange = { draft = it }, singleLine = true,
                readOnly = !interactive, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                modifier = Modifier.weight(1f).focusRequester(requester).focusProperties { canFocus = interactive }.testTag("tv-search-input")
                    .tvGlass(TvUiTokens.shape(ContainerLevel.Card), sampleBackdrop = false).padding(18.dp)
                    .onPreviewKeyEvent { event ->
                        when (event.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                if (draft.isNotEmpty() || navigationFocus == null) return@onPreviewKeyEvent false
                                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                    keyboard?.hide()
                                    navigationFocus.requestFocus()
                                }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_CENTER -> {
                                if (event.nativeKeyEvent.action == KeyEvent.ACTION_UP) keyboard?.show()
                                true
                            }
                            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                if (event.nativeKeyEvent.action == KeyEvent.ACTION_UP) submit()
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                if (draft.isBlank()) {
                                    keyboard?.hide()
                                    return@onPreviewKeyEvent false
                                }
                                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                    keyboard?.hide()
                                    submitFocus.requestFocus()
                                }
                                true
                            }
                            else -> false
                        }
                    },
                decorationBox = { field ->
                    if (draft.isEmpty()) Text(stringResource(R.string.tv_search_placeholder), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    field()
                })
            TvAppButton(onClick = { submit() }, enabled = draft.isNotBlank(), modifier = Modifier.focusRequester(submitFocus)) { Text(stringResource(R.string.tv_screen_search)) }
            if (draft.isNotEmpty()) {
                TvAppButton(onClick = { draft = ""; requester.requestFocus() }) {
                    Text(stringResource(R.string.tv_action_clear_search))
                }
            }
        }
        val suggestions = (if (draft.isNotBlank()) state.suggest
            else state.searchHistory.take(3) + state.trending.take(3)).distinct().take(5)
        if (suggestions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                suggestions.forEach { word ->
                    TvAppButton(onClick = { draft = word; submit() }, modifier = Modifier.weight(1f)) {
                        Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvLoginContent(state: TvUiState, requester: FocusRequester, onRefresh: () -> Unit, onSignOut: () -> Unit) {
    val interactive = LocalTvInteractive.current
    val loggedIn = state.account != null || state.qr.phase == QrPhase.Success
    LaunchedEffect(requester, loggedIn, interactive) { if (interactive) requester.requestFocus() }
    BoxWithConstraints(Modifier.fillMaxSize().padding(TvUiTokens.pagePadding)) {
        val wide = maxWidth >= 640.dp && LocalDensity.current.fontScale <= 1.3f
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.tv_login_title), style = MaterialTheme.typography.headlineLarge)
            if (loggedIn) {
                Text(stringResource(R.string.tv_login_signed_in_format, state.account?.uname ?: stringResource(R.string.tv_login_reading_account)), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.tv_login_sync_hint))
                state.accountError?.let { Text(it) }
                TvAppButton(onSignOut, Modifier.focusRequester(requester)) { Text(stringResource(R.string.tv_action_sign_out)) }
            } else {
                val qr: @Composable () -> Unit = {
                    // 二维码外层玻璃卡：白底二维码保持可扫，边缘与圆角由面板提供。
                    Box(Modifier.tvGlass(TvUiTokens.shape(ContainerLevel.Card), sampleBackdrop = false).padding(16.dp)) {
                        Box(Modifier.size(250.dp).background(Color.White, TvUiTokens.shape(ContainerLevel.MediaCover))) {
                            state.qr.bitmap?.let { Image(it.asImageBitmap(), stringResource(R.string.tv_qr_content_desc), Modifier.fillMaxSize().padding(8.dp)) }
                        }
                    }
                }
                val instructions: @Composable () -> Unit = {
                    Column(
                        Modifier.tvGlass(TvUiTokens.shape(ContainerLevel.Card), sampleBackdrop = false).padding(TvUiTokens.pagePadding),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Text(stringResource(R.string.tv_qr_scan_instruction), style = MaterialTheme.typography.bodyLarge)
                        Text(when (state.qr.phase) {
                            QrPhase.Loading -> stringResource(R.string.tv_qr_phase_loading)
                            QrPhase.Waiting -> stringResource(R.string.tv_qr_phase_waiting)
                            QrPhase.Scanned -> stringResource(R.string.tv_qr_phase_scanned)
                            QrPhase.Expired -> stringResource(R.string.tv_qr_phase_expired)
                            QrPhase.Failed -> state.qr.error ?: stringResource(R.string.tv_qr_phase_failed)
                            QrPhase.Success -> stringResource(R.string.tv_qr_phase_success)
                        }, modifier = Modifier.heightIn(min = 64.dp))
                        TvAppButton(onRefresh, Modifier.focusRequester(requester), isLoading = state.qr.phase == QrPhase.Loading) { Text(stringResource(R.string.tv_action_refresh_qr)) }
                        Text(stringResource(R.string.tv_qr_cancel_hint), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) { qr(); Box(Modifier.weight(1f)) { instructions() } }
                else { qr(); instructions() }
            }
        }
    }
}

private enum class SettingSection(@androidx.annotation.StringRes val title: Int) {
    Playback(R.string.tv_settings_panel_playback),
    Visual(R.string.tv_settings_panel_visual),
    Plugins(R.string.tv_plugins),
    Filters(R.string.tv_filter_settings),
    Privacy(R.string.tv_settings_panel_privacy),
    About(R.string.tv_settings_panel_about),
}

@Composable
private fun TvSettingsPanes(
    entry: FocusRequester,
    content: @Composable (SettingSection) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(SettingSection.Playback) }
    var editing by remember { mutableStateOf(false) }
    val category = remember { FocusRequester() }
    val options = remember { FocusRequester() }
    val interactive = LocalTvInteractive.current
    BackHandler(enabled = interactive && editing) { category.requestFocus() }
    Row(Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(.30f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.tv_settings_title), style = MaterialTheme.typography.headlineMedium)
            Column(Modifier.verticalScroll(rememberScrollState()).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingSection.entries.forEach { section ->
                    val active = selected == section
                    TvNavigationItem(active, { options.requestFocus() }, Modifier.fillMaxWidth()
                        .testTag("tv-settings-category:$section")
                        .then(if (active) Modifier.focusRequester(entry).focusRequester(category) else Modifier)
                        .focusProperties { right = options }
                        .onFocusChanged { if (it.isFocused) selected = section }) {
                        Text(stringResource(section.title), Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (active) Text("›", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
        Column(Modifier.weight(.70f).fillMaxHeight()
            .tvGlass(TvUiTokens.shape(ContainerLevel.Card), sampleBackdrop = false)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .onFocusChanged { editing = it.hasFocus }.focusGroup()
            .onPreviewKeyEvent {
                if (it.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_DPAD_LEFT) false
                else {
                    if (it.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) category.requestFocus()
                    true
                }
            }) {
            Text(stringResource(selected.title), style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp))
            key(selected) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(8.dp)
                    .focusRequester(options).testTag("tv-settings-options"),
                    verticalArrangement = Arrangement.spacedBy(9.dp)) { content(selected) }
            }
        }
    }
}

@Composable
internal fun TvSettingsContent(state: TvUiState, requester: FocusRequester, onQuality: (Int) -> Unit,
    onAutoContinue: () -> Unit, onDanmaku: () -> Unit, onPrivacy: () -> Unit, onClearSearchHistory: () -> Unit, onReduceMotion: () -> Unit = {}, onSimpleEffects: () -> Unit = {}, onDensity: (Float) -> Unit = {}, onDynamicColor: () -> Unit = {}, onLanguage: (String) -> Unit = {},
    onFilters: (com.android.bilipai.tv.TvContentFilters) -> Unit,
    onPlugin: (String) -> Unit, onSponsor: (String?) -> Unit,
    onClearImages: () -> Unit, onClearLocal: () -> Unit,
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
    val rowModifier = Modifier.fillMaxWidth()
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
                TvAppButton(onClick = { chooseQuality = true }, modifier = rowModifier) {
                    Text(stringResource(R.string.tv_settings_default_quality_format, VideoQuality.fromCode(state.quality)?.tvLocalizedLabel() ?: state.quality.toString()))
                }
                val options = state.playback
                val speedTitle = stringResource(R.string.tv_default_speed)
                val codecTitle = stringResource(R.string.tv_codec)
                val codecs = listOf("" to stringResource(R.string.tv_quality_auto)) +
                    TvPlaybackOptions.codecs.map { it.codecs to it.description }
                TvAppButton({ playbackDialog = R.string.tv_default_speed }, rowModifier) {
                    Text("$speedTitle  ${options.speed}x")
                }
                TvAppButton({ playbackDialog = R.string.tv_codec }, rowModifier) {
                    Text("$codecTitle  ${codecs.toMap()[options.codec].orEmpty()}")
                }
                if (playbackDialog == R.string.tv_default_speed) {
                    TvChoiceDialog(speedTitle, TvPlaybackOptions.speeds.map { it to "${it}x" },
                        { playbackDialog = null }, { onPlayback(options.copy(speed = it)) }, options.speed)
                }
                if (playbackDialog == R.string.tv_codec) {
                    TvChoiceDialog(codecTitle, codecs, { playbackDialog = null },
                        { onPlayback(options.copy(codec = it)) }, options.codec)
                }
                PlaybackToggle(R.string.tv_auto_related, options.autoRelated) { onPlayback(options.copy(autoRelated = it)) }
                PlaybackToggle(R.string.tv_seek_preview, options.seekPreview) { onPlayback(options.copy(seekPreview = it)) }
                PlaybackToggle(R.string.tv_mini_progress, options.miniProgress) { onPlayback(options.copy(miniProgress = it)) }
                PlaybackToggle(R.string.tv_clock, options.clock) { onPlayback(options.copy(clock = it)) }
                PlaybackToggle(R.string.tv_show_controls, options.showControls) { onPlayback(options.copy(showControls = it)) }
                TvNavigationItem(selected = state.autoContinue, onClick = onAutoContinue, modifier = rowModifier) { Text(stringResource(R.string.tv_settings_auto_continue_format, stringResource(if (state.autoContinue) R.string.tv_state_on else R.string.tv_state_off))) }
                TvNavigationItem(selected = state.danmakuEnabled, onClick = onDanmaku, modifier = rowModifier) { Text(stringResource(R.string.tv_settings_danmaku_format, stringResource(if (state.danmakuEnabled) R.string.tv_state_on else R.string.tv_state_off))) }
                Text(stringResource(R.string.tv_settings_quality_hint), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary)
            }
            SettingSection.Visual -> {
                TvAppButton({ manageRegions = true }, rowModifier) { Text(stringResource(R.string.tv_region_manage)) }
                if (manageRegions) TvRegionManager(state.regions, onRegions) { manageRegions = false }
                TvNavigationItem(state.reduceMotion, onReduceMotion, rowModifier) { Text(stringResource(R.string.tv_settings_reduce_motion_format, stringResource(if (state.reduceMotion) R.string.tv_state_on else R.string.tv_state_off))) }
                // 全局模糊总开关：关闭后氛围背景与所有玻璃面板回退官方 MD3 纯色表面。
                TvNavigationItem(state.simpleEffects, onSimpleEffects, rowModifier) { Text(stringResource(R.string.tv_settings_blur_format, stringResource(if (state.simpleEffects) R.string.tv_state_off else R.string.tv_state_on))) }
                TvNavigationItem(state.dynamicColor, onDynamicColor, rowModifier) { Text(stringResource(R.string.tv_settings_dynamic_color_format, stringResource(if (state.dynamicColor) R.string.tv_settings_dynamic_color_follow else R.string.tv_state_off))) }
                TvAppButton(onClick = { densityDialog = true }, modifier = rowModifier) { Text(stringResource(R.string.tv_settings_grid_density_format, gridDensityLabel(state.gridDensity))) }
                TvAppButton(onClick = { languageDialog = true }, modifier = rowModifier) { Text(stringResource(R.string.tv_settings_language_format, currentLanguageLabel)) }
                Text(stringResource(R.string.tv_settings_visual_hint), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary)
            }
            SettingSection.Plugins -> {
                TvPluginCenter(state.plugins, onPlugin, onSponsor)
            }
            SettingSection.Filters -> {
                val filters = state.filters
                TvLanSettings(filters, onFilters)
                val fields = mapOf(R.string.tv_filter_titles to filters.titles,
                    R.string.tv_filter_creators to filters.creators, R.string.tv_filter_mids to filters.mids,
                    R.string.tv_filter_danmaku to filters.danmaku)
                fields.forEach { (id, value) ->
                    TvAppButton({ filterEditor = id }, rowModifier) {
                        Text(stringResource(id) + if (value.isBlank()) "" else " · $value",
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                filterEditor?.let { id ->
                    TvFilterEditor(stringResource(id), fields.getValue(id), { value ->
                        onFilters(when (id) {
                            R.string.tv_filter_titles -> filters.copy(titles = value)
                            R.string.tv_filter_creators -> filters.copy(creators = value)
                            R.string.tv_filter_mids -> filters.copy(mids = value)
                            else -> filters.copy(danmaku = value)
                        })
                    }, { filterEditor = null })
                }
            }
            SettingSection.Privacy -> {
                TvNavigationItem(selected = state.privacyMode, onClick = onPrivacy, modifier = rowModifier) { Text(stringResource(R.string.tv_settings_privacy_mode_format, stringResource(if (state.privacyMode) R.string.tv_state_on else R.string.tv_state_off))) }
                TvAppButton(onClearImages, rowModifier) { Text(stringResource(R.string.tv_clear_images)) }
                TvAppButton({ confirmClear = true }, rowModifier) { Text(stringResource(R.string.tv_clear_local)) }
                if (confirmClear) TvChoiceDialog(stringResource(R.string.tv_clear_local_confirm),
                    listOf(false to stringResource(R.string.tv_action_cancel), true to stringResource(R.string.tv_action_confirm_clear)),
                    { confirmClear = false }, { if (it) onClearLocal() })
                TvAppButton(onClick = onClearSearchHistory, modifier = rowModifier) { Text(stringResource(R.string.tv_action_clear_search_history)) }
            }
            SettingSection.About -> {
                val context = androidx.compose.ui.platform.LocalContext.current
                val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                Text(stringResource(R.string.tv_settings_version_format, version), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TvUpdateSettings()
                TvAppButton({ feedback = true }, rowModifier) { Text(stringResource(R.string.tv_action_feedback)) }
            }
        }
    }
    if (feedback) TvDialogFrame({ feedback = false }) { dismiss ->
        val focus = remember { FocusRequester() }
        Column(Modifier.tvGlass(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated, sampleBackdrop = false).padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TvLinkQr(com.android.bilipai.tv.TvUpdateRepository.feedbackUrl, stringResource(R.string.tv_qr_feedback_hint))
            FocusButton(stringResource(R.string.tv_action_close), dismiss, focus)
        }
    }
    if (chooseQuality) TvChoiceDialog(stringResource(R.string.tv_settings_default_quality_label), VideoQuality.entries.map { it.code to it.tvLocalizedLabel() },
        onDismiss = { chooseQuality = false }, onChoose = onQuality, selectedValue = state.quality)
    if (densityDialog) TvChoiceDialog(stringResource(R.string.tv_settings_grid_density_label), GRID_DENSITY_STEPS.map { it to gridDensityLabel(it) },
        onDismiss = { densityDialog = false }, onChoose = { densityDialog = false; onDensity(it) },
        selectedValue = state.gridDensity)
    if (languageDialog) TvChoiceDialog(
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
    val requester = remember { FocusRequester() }
    val selectedIndex = options.indexOfFirst { it.first == selectedValue }.coerceAtLeast(0)
    TvDialogFrame(onDismiss) { dismiss ->
        Column(modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 440.dp)
            .tvGlass(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated, sampleBackdrop = false)
            .verticalScroll(rememberScrollState()).padding(TvUiTokens.pagePadding),
            verticalArrangement = Arrangement.spacedBy(AppSpacingTokens.Large)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            options.forEachIndexed { index, (value, label) ->
                TvNavigationItem(selected = value == selectedValue, onClick = { onChoose(value); dismiss() },
                    modifier = Modifier.fillMaxWidth()
                        .then(if (index == selectedIndex) Modifier.focusRequester(requester) else Modifier)) {
                    Text((if (value == selectedValue) stringResource(R.string.tv_current_prefix) else "") + label)
                }
            }
            TvAppButton(onClick = dismiss,
                modifier = if (options.isEmpty()) Modifier.focusRequester(requester) else Modifier) { Text(stringResource(R.string.tv_action_cancel)) }
        }
        val interactive = LocalTvInteractive.current
        LaunchedEffect(requester, interactive) { if (interactive) requester.requestFocus() }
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
private fun PlaybackToggle(@androidx.annotation.StringRes label: Int, value: Boolean, change: (Boolean) -> Unit) {
    TvNavigationItem(value, { change(!value) }, Modifier.fillMaxWidth()) {
        Text(stringResource(label), Modifier.weight(1f))
        Text(stringResource(if (value) R.string.tv_state_on else R.string.tv_state_off))
    }
}

@Composable
private fun TvFilterEditor(title: String, initial: String, save: (String) -> Unit, close: () -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    val input = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    TvDialogFrame(close) { dismiss ->
        val interactive = LocalTvInteractive.current
        Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .tvGlass(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated, sampleBackdrop = false)
            .padding(TvUiTokens.pagePadding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.tv_filter_hint))
            BasicTextField(draft, { draft = it.take(500) }, singleLine = true, readOnly = !interactive,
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
                    .tvGlass(TvUiTokens.shape(ContainerLevel.Card), sampleBackdrop = false).padding(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvAppButton({ save(draft.trim()); dismiss() }, Modifier.focusRequester(saveFocus)) {
                    Text(stringResource(R.string.tv_action_save))
                }
                TvAppButton({ draft = ""; input.requestFocus() }) { Text(stringResource(R.string.tv_action_clear_search)) }
                TvAppButton(dismiss) { Text(stringResource(R.string.tv_action_cancel)) }
            }
            LaunchedEffect(interactive) { if (interactive) input.requestFocus() }
        }
    }
}
