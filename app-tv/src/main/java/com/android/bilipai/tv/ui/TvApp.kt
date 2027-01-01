@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Tab
import com.android.bilipai.tv.R
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.widthIn
import com.android.purebilibili.core.ui.motion.AppMotionEasing
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.android.bilipai.tv.ui.components.TvStateFeedback
import com.android.bilipai.tv.ui.components.TvFilterChip
import com.android.bilipai.tv.ui.components.TvNavigationItem
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.view.KeyEvent
import com.android.bilipai.tv.canAppend
import com.android.bilipai.tv.TV_RECOMMENDED
import com.android.bilipai.tv.TV_POPULAR
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.TvAppViewModel
import com.android.bilipai.tv.TvRoute
import com.android.bilipai.tv.TvScreen
import com.android.bilipai.tv.TvUiState
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.bilipai.tv.ui.components.TvCardWatchProgress
import com.android.bilipai.tv.ui.components.TvSkeletonGrid
import com.android.purebilibili.core.ui.AppSpacingTokens
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.data.model.resolveVideoDisplayProgressState
import com.android.purebilibili.data.model.resolveWatchLaterDisplayProgressState
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.data.repository.SearchOrder
import com.android.purebilibili.data.repository.SearchDuration

@Composable
fun TvApp(viewModel: TvAppViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TvTheme(state.reduceMotion, state.simpleEffects) {
        TvAppContent(state, viewModel)
        TvUpdateHost(state.route.screen)
    }
}

@Composable
private fun TvAppContent(state: TvUiState, viewModel: TvAppViewModel) {
    LaunchedEffect(state.notice, state.feedbackId) {
        val message = state.notice ?: return@LaunchedEffect
        kotlinx.coroutines.delay(4500)
        viewModel.clearNotice(message)
    }
    val routeStateHolder = rememberSaveableStateHolder()
    LaunchedEffect(viewModel) { viewModel.start() }
    if (state.route.screen == TvScreen.Player) {
        // 播放器进入：官方推荐的内容过渡（淡入 + 轻微放大），返回详情为立即切换。
        val reduce = LocalTvReduceMotion.current
        val enter = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            enter,
            enter = fadeIn(tween(if (reduce) 0 else TvMotion.pageMs, easing = AppMotionEasing.Continuity)) +
                scaleIn(
                    initialScale = 0.98f,
                    animationSpec = tween(if (reduce) 0 else TvMotion.pageMs, easing = AppMotionEasing.Continuity),
                    transformOrigin = TransformOrigin.Center,
                ),
        ) {
            Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                key(state.route.key) { TvPlayerRoute(state.route, state.quality, state.autoContinue, state.danmakuEnabled,
                    loader = viewModel.playbackLoader, toggleAutoContinue = viewModel::toggleAutoContinue, privacyMode = state.privacyMode, enteredMs = viewModel.playerEntryMs,
                    nextRelated = viewModel::nextRelated, onPlayRelated = viewModel::playRelated,
                    sponsorOptions = state.plugins.activeSponsor,
                    blockedDanmaku = if (state.plugins.danmakuFilter) state.filters.danmaku else "", playback = state.playback, onPlayback = viewModel::updatePlayback, onToggleDanmaku = viewModel::toggleDanmaku,
                    danmakuSettings = state.danmakuSettings, onUpdateDanmakuSettings = viewModel::updateDanmakuSettings,
                    onCheckpoint = viewModel::checkpointPlayback, onBack = viewModel::finishPlayback, onLogin = { viewModel.requestLogin("player", it) }) }
            }
        }
        return
    }
    val focusReturn = remember(state.route.key) { TvFocusReturnTarget() }
    val navigationFocus = remember { FocusRequester() }
    val contentFocus = remember(state.route.key) { FocusRequester() }
    var railHasFocus by remember { mutableStateOf(false) }
    val ambientUrl = state.catalog.items.firstOrNull()?.pic
    // 动态取色：设置开启时跟随系统壁纸，壁纸不可用则提取当前氛围封面；关闭回品牌色。
    val ambientContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(state.dynamicColor, ambientUrl) {
        if (state.dynamicColor) TvAmbientColorStore.refresh(ambientContext, ambientUrl)
        else TvAmbientColorStore.clear()
    }

    fun backFromContent() {
        if (state.route.screen == TvScreen.Detail) routeStateHolder.removeState(state.route.key)
        viewModel.back()
    }
    BackHandler(enabled = state.route.screen == TvScreen.Home && state.catalog.homeTab != TV_RECOMMENDED) {
        viewModel.selectHomeTab(TV_RECOMMENDED)
    }
    BackHandler(enabled = state.route.screen != TvScreen.Home && state.route.screen != TvScreen.Player) { backFromContent() }
    // 侧栏持有焦点时返回先回到内容（分层返回；后注册的 BackHandler 优先）
    fun returnToContent() {
        if (focusReturn.requester?.requestFocus() != true) contentFocus.requestFocus()
    }
    BackHandler(enabled = railHasFocus) { returnToContent() }

    val hazeState = remember { HazeState() }
    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }
        .onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            when (key.keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    if (key.action == KeyEvent.ACTION_UP) {
                        if (railHasFocus) returnToContent() else navigationFocus.requestFocus()
                    }
                    true
                }
                KeyEvent.KEYCODE_SEARCH -> {
                    if (key.action == KeyEvent.ACTION_UP) viewModel.navigate(TvRoute(TvScreen.Search))
                    true
                }
                else -> false
            }
        }) {
        CompositionLocalProvider(LocalTvHazeState provides hazeState) {
            // 氛围背景按屏幕取源：首页跟随焦点，详情页用当前视频封面（BV 式），其余页面无背景。
            val backdropUrl = when (state.route.screen) {
                TvScreen.Home -> ambientUrl ?: state.catalog.items.firstOrNull()?.pic
                TvScreen.Detail -> state.detail?.pic
                else -> null
            }
            // 毛玻璃采样层：氛围背景与页面内容都参与背面模糊。
            Box(Modifier.fillMaxSize().hazeSource(hazeState)) {
                TvAmbientBackdrop(backdropUrl)
            }
            Box(Modifier.fillMaxSize().hazeSource(hazeState)) {
            Crossfade(targetState = state.route.key,
                animationSpec = tween(if (LocalTvReduceMotion.current) 0 else TvMotion.pageMs, easing = AppMotionEasing.Continuity),
                label = "tv-page") { routeKey ->
                // Crossfade retains the outgoing composition only for the duration of its exit.
                val snapshot = remember(routeKey) { arrayOfNulls<TvUiState>(1) }
                val pageState = if (routeKey == state.route.key) {
                    androidx.compose.runtime.SideEffect { snapshot[0] = state }
                    state
                } else snapshot[0] ?: return@Crossfade
                val pageBackdropUrl = when (pageState.route.screen) {
                    TvScreen.Home -> ambientUrl ?: pageState.catalog.items.firstOrNull()?.pic
                    TvScreen.Detail -> pageState.detail?.pic
                    else -> null
                }
                CompositionLocalProvider(LocalTvInteractive provides (routeKey == state.route.key), LocalTvReturnTarget provides focusReturn, LocalTvBackdropUrl provides pageBackdropUrl) {
                when (pageState.route.screen) {
                    TvScreen.Detail -> routeStateHolder.SaveableStateProvider(routeKey) {
                        TvDetailContent(pageState, contentFocus, { viewModel.play(it) }, viewModel::addWatchLater, viewModel::refresh,
                            onStartOver = { viewModel.play(it, fromStart = true) },
                            onBack = { backFromContent() }, onRestoredAction = viewModel::consumeRestoredAction, onLike = viewModel::toggleLike, onFavorite = viewModel::chooseFavorites,
                            onSpace = { pageState.detail?.owner?.let { viewModel.openSpace(it.mid, it.name) } },
                            onCoin = { count, alsoLike -> viewModel.coin(count, alsoLike) },
                            onComments = viewModel::openComments,
                            onOpenVideo = viewModel::openVideo,
                            onPlayEpisode = { bvid, aid, cid, label -> viewModel.playEpisode(bvid, aid, cid, label) },
                            modifier = Modifier.fillMaxSize().padding(TvUiTokens.pagePadding))
                    }
                    TvScreen.Login -> TvLoginContent(pageState, contentFocus, viewModel::refreshQr, viewModel::signOut)
                    TvScreen.Comments -> TvCommentsContent(pageState, contentFocus, viewModel,
                        modifier = Modifier.fillMaxSize().padding(TvUiTokens.pagePadding))
                    TvScreen.Settings -> {
                        val activityContext = androidx.compose.ui.platform.LocalContext.current
                        TvSettingsContent(pageState, contentFocus, viewModel::updateQuality,
                            viewModel::toggleAutoContinue, viewModel::toggleDanmaku, viewModel::togglePrivacy, viewModel::clearSearchHistory,
                            viewModel::toggleReduceMotion, viewModel::toggleSimpleEffects,
                            onFilters = viewModel::updateFilters, onPlugin = viewModel::togglePlugin, onSponsor = viewModel::editSponsor,
                            onClearImages = viewModel::clearImages, onClearLocal = viewModel::clearLocalProgress,
                            onPlayback = viewModel::updatePlayback, onRegions = viewModel::updateRegions,
                            onDensity = viewModel::updateGridDensity, onDynamicColor = viewModel::toggleDynamicColor,
                            onLanguage = { tag ->
                                viewModel.updateAppLanguage(tag)
                                com.android.bilipai.tv.TvLocaleHelper.applyAppLanguage(activityContext, tag)
                            })
                    }
                    TvScreen.Home -> TvHomeContent(pageState, navigationFocus, contentFocus, viewModel)
                    else -> TvCatalogContent(pageState, contentFocus, navigationFocus, viewModel)
                }
                }
            }
            }
            val notice = state.notice
            TvVisibility(notice != null, Modifier.align(Alignment.TopEnd).padding(32.dp).widthIn(max = 360.dp)) {
                Text(notice ?: "", style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.tvGlass(TvUiTokens.shape(ContainerLevel.Card)).padding(16.dp))
            }
            state.favoriteFolders?.let { TvFavoriteDialog(it, state.actionBusy, state.favoriteSaved, viewModel::saveFavorites,
                onDismiss = viewModel::dismissFavorites) }
            TvSideRail(
                visible = railHasFocus,
                pinned = state.route.screen == TvScreen.Home,
                account = state.account?.uname,
                selectedScreen = state.rootScreen,
                contentFocus = focusReturn.requester ?: contentFocus,
                navigationFocus = navigationFocus,
                onRailFocusChanged = { railHasFocus = it },
                onNavigate = { screen ->
                    if (state.route.screen == TvScreen.Detail) routeStateHolder.removeState(state.route.key)
                    if (screen == state.route.screen) returnToContent()
                    else viewModel.navigate(TvRoute(screen), root = true)
                },
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }
}

@Composable
private fun TvHomeContent(
    state: TvUiState, navigationFocus: FocusRequester, contentFocus: FocusRequester, model: TvAppViewModel,
) {
    val catalog = state.catalog
    val tab = catalog.homeTab
    val interactive = LocalTvInteractive.current
    val gridFocus = remember { FocusRequester() }
    val resume = remember { FocusRequester() }
    val continueItems = state.continuing.takeIf { tab == TV_RECOMMENDED }.orEmpty()
    val restore = remember { catalog.focusedId }
    var resumeSelected by remember { mutableStateOf(restore?.startsWith("continue:") == true && continueItems.isNotEmpty()) }
    // Only restore a card when returning from details. A tab change keeps the tabs in focus.
    var restoring by remember { mutableStateOf(restore != null && !resumeSelected && catalog.items.isNotEmpty()) }
    LaunchedEffect(interactive, tab) {
        if (interactive && !restoring) {
            if (resumeSelected && tab == TV_RECOMMENDED && continueItems.isNotEmpty()) resume.requestFocus() else contentFocus.requestFocus()
        }
    }
    Column(Modifier.fillMaxSize().padding(start = compactRailWidth, top = 6.dp)) {
        TvHomeTabs(state.regions, tab, navigationFocus, contentFocus) {
            restoring = false
            resumeSelected = false
            model.selectHomeTab(it)
        }
        if (tab == TV_POPULAR) TvPopularFilters(state, model)
        TvContinueRow(continueItems, catalog.focusedId, resume, navigationFocus, model::playItem,
            { model.focusItem(it, state.route.key) })
        if (catalog.error != null && catalog.items.isNotEmpty()) {
            TvAppButton(model::refresh) { Text(stringResource(R.string.tv_action_retry)) }
        }
        when {
            catalog.items.isNotEmpty() -> key(tab, catalog.popularFilter, catalog.resetVersion) {
                TvVideoGrid(catalog, gridFocus, navigationFocus, model::openVideo,
                    { id -> restoring = false; model.focusItem(id, state.route.key) },
                    { index, offset -> model.saveScroll(index, offset, state.route.key) }, Modifier.weight(1f),
                    canLoadMore = catalog.page > 0 && catalog.canAppend, onLoadMore = model::loadMore,
                    showCoverProgress = true, densityScale = state.gridDensity, onDensityChange = model::updateGridDensity,
                    requestInitialFocus = restoring, home = true)
            }
            catalog.loading -> TvSkeletonGrid(Modifier.weight(1f), state.gridDensity, home = true)
            else -> TvStateFeedback(catalog.error ?: stringResource(R.string.tv_empty_content),
                stringResource(R.string.tv_action_refresh), model::refresh, gridFocus,
                Modifier.weight(1f), requestInitialFocus = false)
        }
    }
}

@Composable
private fun TvPopularFilters(state: TvUiState, model: TvAppViewModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("popular" to R.string.tv_popular_comprehensive, "ranking" to R.string.tv_popular_ranking,
            "weekly" to R.string.tv_popular_weekly, "precious" to R.string.tv_popular_precious)
            .forEach { (value, label) ->
                TvFilterChip(state.catalog.popularFilter == value, { model.updatePopularFilter(value) }) {
                    Text(stringResource(label))
                }
            }
    }
}

@Composable
private fun TvCatalogContent(state: TvUiState, contentFocus: FocusRequester, navigationFocus: FocusRequester, model: TvAppViewModel) {
    val interactive = LocalTvInteractive.current
    val followFocus = remember { FocusRequester() }
    LaunchedEffect(state.resumeAction, state.catalog.space?.mid, interactive) {
        if (state.resumeAction == "follow" && state.catalog.space != null && interactive) { followFocus.requestFocus(); model.consumeRestoredAction() }
    }
    var managedItem by remember(state.route.key) { mutableStateOf<VideoItem?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var hadMenu by remember { mutableStateOf(false) }
    val search = state.route.screen == TvScreen.Search
    var enteringQuery by remember { mutableStateOf(state.query.isBlank()) }
    BackHandler(enabled = interactive && search && !enteringQuery) { enteringQuery = true }
    if (search && enteringQuery) {
        TvSearchInput(state, contentFocus, {
            model.search(it)
            enteringQuery = false
        }, onSuggest = model::querySuggest, navigationFocus = navigationFocus,
            onDelete = model::deleteSearchHistory, onClear = model::clearSearchHistory)
        return
    }
    var searchFilterDialog by remember(state.route.key) { mutableStateOf<String?>(null) }
    LaunchedEffect(managedItem != null || clearConfirm, interactive) {
        if (managedItem != null || clearConfirm) hadMenu = true
        else if (hadMenu && interactive) { contentFocus.requestFocus(); hadMenu = false }
    }
    val personal = state.route.screen in setOf(TvScreen.History, TvScreen.WatchLater, TvScreen.Favorites)
    BackHandler(enabled = interactive && state.catalog.managing && managedItem == null) { model.toggleManagement() }
    managedItem?.let { item ->
        // 稍后再看管理模式额外提供移入收藏夹（复制保留条目，移动后从列表移除），与手机端同语义。
        val openLabel = stringResource(R.string.tv_action_open_video)
        val copyLabel = stringResource(R.string.tv_action_copy_to_favorites)
        val moveLabel = stringResource(R.string.tv_action_move_to_favorites)
        val removeLabel = stringResource(R.string.tv_action_remove_from_list)
        val options = buildList {
            add("open" to openLabel)
            if (state.route.screen == TvScreen.WatchLater) { add("copy" to copyLabel); add("move" to moveLabel) }
            add("remove" to removeLabel)
        }
        TvChoiceDialog(item.title, options,
            onDismiss = { managedItem = null }, onChoose = { when (it) {
                "open" -> model.openVideo(item)
                "remove" -> model.removeItem(item)
                "copy" -> model.requestMoveToFavorite(item, copy = true)
                "move" -> model.requestMoveToFavorite(item, copy = false)
            } })
    }
    state.moveTargets?.let { folders ->
        TvChoiceDialog(stringResource(if (state.moveCopy) R.string.tv_action_copy_to_favorites else R.string.tv_action_move_to_favorites),
            folders.map { it.id to it.title },
            onDismiss = model::dismissMoveTargets,
            onChoose = { model.chooseMoveTarget(it) },
            selectedValue = null)
    }
    if (clearConfirm) TvChoiceDialog(stringResource(R.string.tv_clear_history_confirm_title), listOf(true to stringResource(R.string.tv_action_confirm_clear)),
        onDismiss = { clearConfirm = false }, onChoose = { model.clearHistory() })
    // 搜索筛选：数据层 SearchRepository 参数现成，这里只做遥控器选择；变更后重置分页。
    when (searchFilterDialog) {
        "order" -> TvChoiceDialog(stringResource(R.string.tv_dialog_sort), SearchOrder.entries.map { it to it.tvLocalizedLabel() },
            onDismiss = { searchFilterDialog = null },
            onChoose = { searchFilterDialog = null; model.updateSearchFilter(order = it) },
            selectedValue = state.catalog.searchOrder)
        "duration" -> TvChoiceDialog(stringResource(R.string.tv_dialog_duration), SearchDuration.entries.map { it to it.tvLocalizedLabel() },
            onDismiss = { searchFilterDialog = null },
            onChoose = { searchFilterDialog = null; model.updateSearchFilter(duration = it) },
            selectedValue = state.catalog.searchDuration)
    }
    val watchProgressContent: (@Composable (VideoItem) -> Unit)? = when (state.route.screen) {
        TvScreen.History, TvScreen.WatchLater -> { video ->
            TvCardWatchProgress(
                state = if (state.route.screen == TvScreen.History) resolveVideoDisplayProgressState(
                    serverProgressSec = video.progress,
                    durationSec = video.duration,
                    viewAt = video.view_at,
                ) else resolveWatchLaterDisplayProgressState(video),
                durationSec = video.duration,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppSpacingTokens.Small, start = TvUiTokens.cardPadding, end = TvUiTokens.cardPadding),
            )
        }
        else -> null
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = if (search) 0.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (search) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 26.dp), verticalAlignment = Alignment.Bottom) {
                TvPageTitle(state.query, Modifier.weight(1f), horizontal = 0.dp)
                Text(stringResource(R.string.tv_loaded_count_format, state.catalog.items.size + state.catalog.users.size), Modifier.padding(bottom = 12.dp))
            }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when (state.route.screen) {
                TvScreen.Home -> stringResource(R.string.tv_recommended_for_you)
                TvScreen.Popular -> stringResource(R.string.tv_screen_popular)
                TvScreen.Region -> stringResource(
                    R.string.tv_screen_region_format,
                    stringResource(regionLabels[state.catalog.regionTid] ?: R.string.tv_region_games),
                )
                TvScreen.Following -> stringResource(R.string.tv_screen_following)
                TvScreen.Followings -> stringResource(R.string.tv_screen_followings)
                TvScreen.Space -> state.catalog.space?.name ?: state.route.label.ifBlank { stringResource(R.string.tv_screen_space_fallback) }
                TvScreen.Search -> state.query
                TvScreen.History -> stringResource(R.string.tv_screen_history)
                TvScreen.Folders -> stringResource(R.string.tv_screen_folders)
                TvScreen.Favorites -> state.route.label
                TvScreen.WatchLater -> stringResource(R.string.tv_screen_watch_later)
                else -> "BiliPai"
            }, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            // BV 式页头计数：让用户对列表体量与加载进度有预期。
            if (state.catalog.items.isNotEmpty()) {
                Text(
                    stringResource(R.string.tv_loaded_count_format, state.catalog.items.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = AppSpacingTokens.Medium, bottom = AppSpacingTokens.ExtraSmall),
                )
            }
            TvAppButton(onClick = model::refresh, enabled = state.route.screen != TvScreen.Search || state.query.isNotBlank(), modifier = Modifier) { Text(stringResource(R.string.tv_action_refresh)) }
        }
        if (state.route.screen == TvScreen.Following) TvAppButton({ model.navigate(TvRoute(TvScreen.Followings)) }) { Text(stringResource(R.string.tv_screen_followings)) }
        state.catalog.space?.let { profile ->
            Text(profile.sign.ifBlank { stringResource(R.string.tv_space_bio_empty) }, maxLines = 2, style = MaterialTheme.typography.bodyLarge)
            TvAppButton(model::toggleFollow, Modifier.focusRequester(followFocus), isLoading = state.actionBusy) { Text(stringResource(if (profile.isFollowed) R.string.tv_action_followed_unfollow else R.string.tv_action_follow)) }
        }
        if (personal) {
            TvListToolbar(state.catalog, model::filterList, model::toggleManagement,
                onClear = { clearConfirm = true }, history = state.route.screen == TvScreen.History,
                watchLater = state.route.screen == TvScreen.WatchLater, favorites = state.route.screen == TvScreen.Favorites,
                historyFilter = state.catalog.historyFilter, onHistoryFilter = model::updateHistoryFilter,
                favoriteOrder = state.catalog.favoriteOrder, onFavoriteOrder = model::updateFavoriteOrder)
        }
        if (state.route.screen == TvScreen.Popular) TvPopularFilters(state, model)
        if (state.route.screen == TvScreen.Search) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val users = state.catalog.searchUsers
                androidx.tv.material3.TabRow(selectedTabIndex = if (users) 1 else 0) {
                    listOf(R.string.tv_filter_video, R.string.tv_search_user).forEachIndexed { index, label ->
                        val selected = users == (index == 1)
                        Tab(selected = selected,
                            modifier = (if (selected) Modifier.focusRequester(contentFocus) else Modifier).tvReturnFocus(),
                            onFocus = {}, onClick = { model.switchSearchType(index == 1) }) {
                            Text(stringResource(label), Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                if (!users) {
                    TvAppButton({ searchFilterDialog = "order" }) { Text(state.catalog.searchOrder.tvLocalizedLabel()) }
                    TvAppButton({ searchFilterDialog = "duration" }) { Text(state.catalog.searchDuration.tvLocalizedLabel()) }
                }
                TvAppButton({ enteringQuery = true }) { Text(stringResource(R.string.tv_action_search_again)) }
            }
        }
        state.catalog.error?.let { message ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(message, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                TvAppButton(onClick = { model.requestLogin() }) { Text(stringResource(R.string.tv_action_qr_login)) }
                TvAppButton(onClick = model::refresh) { Text(stringResource(R.string.tv_action_retry)) }
            }
        }
        if (state.catalog.loading && state.catalog.items.isEmpty() && state.catalog.users.isEmpty() && state.catalog.folders.isEmpty()) {
            if (search) {
                LaunchedEffect(interactive) { if (interactive) contentFocus.requestFocus() }
                TvSkeletonGrid(Modifier.weight(1f), state.gridDensity)
            } else TvStateFeedback(stringResource(R.string.tv_loading), stringResource(R.string.tv_action_back_recommended),
                { model.navigate(TvRoute(), root = true) }, contentFocus, Modifier.weight(1f))
        }
        when {
            state.route.screen == TvScreen.Folders && state.catalog.folders.isNotEmpty() -> {
                val first = remember { FocusRequester() }
                val restoreIndex = remember(state.catalog.folders) {
                    resolveTvFocusIndex(state.catalog.folders.map { "folder:${it.id}" }, state.catalog.focusedId, 0)
                }
                LaunchedEffect(first, interactive) { if (interactive) first.requestFocus() }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val columns = (maxWidth.value / 224f).toInt().coerceIn(1, 5)
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        state.catalog.folders.chunked(columns).forEachIndexed { row, folders ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                repeat(columns) { col ->
                                    val folder = folders.getOrNull(col)
                                    val index = row * columns + col
                                    if (folder == null) Box(Modifier.weight(1f))
                                    else TvAppButton({ model.navigate(TvRoute(TvScreen.Favorites, folderId = folder.id, label = folder.title)) },
                                        Modifier.weight(1f).height(90.dp)
                                            .then(if (index == restoreIndex) Modifier.focusRequester(first).focusRequester(contentFocus) else Modifier)
                                            .focusProperties { if (col == 0) left = navigationFocus }
                                            .onFocusChanged { if (it.isFocused) model.focusItem("folder:${folder.id}", state.route.key) }) {
                                        Text(stringResource(R.string.tv_folder_count_format, folder.title, folder.media_count),
                                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            (search || state.route.screen == TvScreen.Followings) && state.catalog.users.isNotEmpty() -> {
                TvFollowingList(state.catalog, if (search) remember { FocusRequester() } else contentFocus, navigationFocus,
                    { user -> model.openSpace(user.mid, user.uname) }, { model.focusItem(it, state.route.key) }, model::loadMore, Modifier.weight(1f))
            }
            state.catalog.items.isNotEmpty() -> key(state.catalog.resetVersion) { TvVideoGrid(state.catalog, if (state.route.screen == TvScreen.Search) remember { FocusRequester() } else contentFocus, navigationFocus,
                { if (state.catalog.managing) managedItem = it else model.openVideo(it) }, { id -> model.focusItem(id, state.route.key) },
                { index, offset -> model.saveScroll(index, offset, state.route.key) }, Modifier.weight(1f),
                canLoadMore = state.catalog.page > 0 && state.catalog.canAppend, onLoadMore = model::loadMore,
                densityScale = state.gridDensity, onDensityChange = model::updateGridDensity,
                requestInitialFocus = state.resumeAction != "follow",
                supportingContent = if (state.route.screen == TvScreen.Following) { video ->
                    Text(java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(video.pubdate * 1000)),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                } else watchProgressContent) }
            !state.catalog.loading && state.catalog.error == null && state.route.screen != TvScreen.Search -> {
                TvStateFeedback(stringResource(if (state.catalog.hasMore) R.string.tv_empty_current_page else R.string.tv_empty_content),
                    stringResource(if (state.catalog.hasMore) R.string.tv_action_load_next_page else R.string.tv_action_refresh), if (state.catalog.hasMore) model::loadMore else model::refresh,
                    contentFocus, Modifier.weight(1f), requestInitialFocus = state.resumeAction != "follow")
            }
            state.route.screen == TvScreen.Search && !state.catalog.loading && state.catalog.error == null && state.catalog.page > 0 -> TvStateFeedback(
                stringResource(if (state.catalog.searchUsers) R.string.tv_search_empty_user else R.string.tv_search_no_results),
                stringResource(R.string.tv_action_search_again),
                { enteringQuery = true }, remember { FocusRequester() }, Modifier.weight(1f))
            state.catalog.error != null && state.catalog.items.isEmpty() -> TvStateFeedback(state.catalog.error, stringResource(R.string.tv_action_reload), model::refresh,
                if (search) remember { FocusRequester() } else contentFocus, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun FocusButton(label: String, onClick: () -> Unit, requester: FocusRequester, modifier: Modifier = Modifier) {
    val interactive = LocalTvInteractive.current
    LaunchedEffect(requester, interactive) { if (interactive) requester.requestFocus() }
    TvAppButton(onClick, modifier.focusRequester(requester)) { Text(label) }
}
