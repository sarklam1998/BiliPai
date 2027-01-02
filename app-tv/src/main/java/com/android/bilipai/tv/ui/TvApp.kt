@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import com.android.bilipai.tv.R
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.widthIn
import com.android.purebilibili.core.ui.motion.AppMotionEasing
import com.android.bilipai.tv.ui.components.TvStateFeedback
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
import com.android.bilipai.tv.tvRoute
import com.android.bilipai.tv.canAppend
import com.android.bilipai.tv.TV_RECOMMENDED
import com.android.bilipai.tv.TV_POPULAR
import com.android.bilipai.tv.TV_CONTINUE
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.android.purebilibili.core.util.FormatUtils
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import com.android.purebilibili.data.repository.SearchUpOrder
import com.android.purebilibili.data.repository.SearchUserType
import com.android.purebilibili.data.repository.SearchOrderSort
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
        Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
            key(state.route.key) { TvPlayerRoute(state.route, state.quality, state.autoContinue, state.danmakuEnabled,
                loader = viewModel.playbackLoader, toggleAutoContinue = viewModel::toggleAutoContinue, privacyMode = state.privacyMode, enteredMs = viewModel.playerEntryMs,
                nextRelated = viewModel::nextRelated, onPlayRelated = viewModel::playRelated,
                sponsorOptions = state.plugins.activeSponsor,
                blockedDanmaku = if (state.plugins.danmakuFilter) state.filters.danmaku else "", playback = state.playback, onPlayback = viewModel::updatePlayback, onToggleDanmaku = viewModel::toggleDanmaku,
                danmakuSettings = state.danmakuSettings, onUpdateDanmakuSettings = viewModel::updateDanmakuSettings,
                liked = state.liked, prepareActions = viewModel::preparePlayerActions, onAction = viewModel::playerAction,
                onDetail = viewModel::showPlaybackDetail, onCheckpoint = viewModel::checkpointPlayback, onBack = viewModel::finishPlayback, onLogin = { viewModel.requestLogin("player", it) }) }
            ActionFeedback(state, viewModel)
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
        TvAmbientBackdrop(when (state.route.screen) {
            TvScreen.Detail, TvScreen.Comments -> state.detail?.pic
            else -> null
        })
        val pinned = state.route.screen in listOf(TvScreen.Home, TvScreen.Search) ||
            homeSections.any { it.first == state.route.screen }
        val touchBack = !pinned && usingTvTouch()
        Crossfade(targetState = state.route.key,
            modifier = Modifier.padding(start = if (touchBack) 48.dp else 0.dp),
            animationSpec = tween(if (LocalTvReduceMotion.current) 0 else TvMotion.pageMs, easing = AppMotionEasing.Continuity),
            label = "tv-page") { routeKey ->
            // Crossfade retains the outgoing composition only for the duration of its exit.
            val snapshot = remember(routeKey) { arrayOfNulls<TvUiState>(1) }
            val pageState = if (routeKey == state.route.key) {
                androidx.compose.runtime.SideEffect { snapshot[0] = state }
                state
            } else snapshot[0] ?: return@Crossfade
            CompositionLocalProvider(LocalTvInteractive provides (routeKey == state.route.key), LocalTvReturnTarget provides focusReturn) {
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
                            modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 16.dp))
                    }
                    TvScreen.Login -> TvLoginContent(pageState, contentFocus, viewModel::refreshQr, viewModel::signOut)
                    TvScreen.Comments -> TvCommentsContent(pageState, contentFocus, viewModel,
                        modifier = Modifier.fillMaxSize())
                    TvScreen.Settings -> {
                        val activityContext = androidx.compose.ui.platform.LocalContext.current
                        TvSettingsContent(pageState, contentFocus, viewModel::updateQuality,
                            viewModel::toggleAutoContinue, viewModel::toggleDanmaku, viewModel::togglePrivacy, viewModel::clearSearchHistory,
                            viewModel::toggleReduceMotion, viewModel::toggleSimpleEffects,
                            onFilters = viewModel::updateFilters, onPlugin = viewModel::togglePlugin, onSponsor = viewModel::editSponsor,
                            onClearImages = viewModel::clearImages, onClearLocal = viewModel::clearLocalProgress,
                            onSearchOptions = viewModel::updateSearchOptions,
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
        if (touchBack && !railHasFocus) {
            TvTouchBack(Modifier.align(Alignment.TopStart).padding(top = 16.dp),
                MaterialTheme.colorScheme.onSurface, ::backFromContent)
        }
        ActionFeedback(state, viewModel)
        TvSideRail(
            visible = railHasFocus,
            pinned = pinned,
            selectedScreen = if (state.route.screen == TvScreen.Home && state.catalog.homeTab > 0) TvScreen.Region else state.rootScreen,
            avatar = state.account?.face,
            contentFocus = focusReturn.requester ?: contentFocus,
            navigationFocus = navigationFocus,
            onRailFocusChanged = { railHasFocus = it },
            onNavigate = { screen ->
                if (state.route.screen == TvScreen.Detail) routeStateHolder.removeState(state.route.key)
                when {
                    screen == TvScreen.Region -> if (state.route.screen == TvScreen.Home && state.catalog.homeTab > 0) returnToContent()
                        else viewModel.selectHomeTab(state.regions.first())
                    screen == TvScreen.Home && (state.route.screen != TvScreen.Home || state.catalog.homeTab != TV_RECOMMENDED) ->
                        viewModel.selectHomeTab(TV_RECOMMENDED)
                    screen == state.route.screen -> returnToContent()
                    else -> viewModel.navigate(TvRoute(screen), root = true)
                }
            },
            modifier = Modifier.align(Alignment.CenterStart),
        )
    }
}

@Composable
private fun TvHomeContent(
    state: TvUiState, navigationFocus: FocusRequester, contentFocus: FocusRequester, model: TvAppViewModel,
) {
    val tab = state.catalog.homeTab
    val catalog = if (tab == TV_CONTINUE) state.catalog.copy(items = state.continuing, hasMore = false) else state.catalog
    val interactive = LocalTvInteractive.current
    val gridFocus = remember { FocusRequester() }
    var restoring by remember { mutableStateOf(catalog.focusedId != null && catalog.items.isNotEmpty()) }
    LaunchedEffect(interactive, tab) {
        if (interactive && !restoring) contentFocus.requestFocus()
    }
    Column(Modifier.fillMaxSize().padding(start = compactRailWidth)) {
        TvHomeTabs(state.regions, tab, navigationFocus, contentFocus,
            open = { model.navigate(TvRoute(it), root = true) }) {
            restoring = false
            model.selectHomeTab(it)
        }
        if (tab == TV_POPULAR) TvPopularFilters(state, model)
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
    var choosePeriod by remember { mutableStateOf(false) }
    val period = state.catalog.weeklyNumber
    val periods = state.catalog.periods
    if (choosePeriod && periods.isNotEmpty()) {
        TvChoiceDialog(stringResource(R.string.tv_popular_weekly),
            periods.map { it.number to (stringResource(R.string.tv_weekly_number, it.number) + "  " + it.subject) },
            onDismiss = { choosePeriod = false }, onChoose = { choosePeriod = false; model.selectPeriod(it) },
            selectedValue = period)
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
        listOf("popular" to R.string.tv_popular_comprehensive, "ranking" to R.string.tv_popular_ranking,
            "weekly" to R.string.tv_popular_weekly, "precious" to R.string.tv_popular_precious)
            .forEach { (value, label) ->
                TvTextTab(stringResource(label), state.catalog.popularFilter == value) {
                    model.updatePopularFilter(value)
                }
            }
        if (state.catalog.popularFilter == "weekly" && period != null) {
            TvTextTab(stringResource(R.string.tv_weekly_number, period), false) { choosePeriod = true }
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
        Box(Modifier.fillMaxSize().padding(start = compactRailWidth)) {
            TvSearchInput(state, contentFocus, {
                model.search(it)
                enteringQuery = false
            }, onSuggest = model::querySuggest, navigationFocus = navigationFocus,
                onDelete = model::deleteSearchHistory, onClear = model::clearSearchHistory)
        }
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
            if (state.route.screen == TvScreen.WatchLater || state.route.editableFolder) { add("copy" to copyLabel); add("move" to moveLabel) }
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
        "userOrder" -> TvChoiceDialog(stringResource(R.string.tv_dialog_sort),
            SearchUpOrder.entries.map { it to it.displayName }, { searchFilterDialog = null },
            { model.updateUserFilter(order = it) }, state.catalog.userOrder)
        "userSort" -> TvChoiceDialog(stringResource(R.string.tv_dialog_sort),
            SearchOrderSort.entries.map { it to it.displayName }, { searchFilterDialog = null },
            { model.updateUserFilter(sort = it) }, state.catalog.userSort)
        "userType" -> TvChoiceDialog(stringResource(R.string.tv_menu_type),
            SearchUserType.entries.map { it to it.displayName }, { searchFilterDialog = null },
            { model.updateUserFilter(type = it) }, state.catalog.userType)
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
    val homeSection = homeSections.any { it.first == state.route.screen }
    val topEntry = contentFocus
    val screen = state.route.screen
    Column(Modifier.fillMaxSize().padding(start = if (search || homeSection) compactRailWidth else 0.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (homeSection) {
            TvHomeTabs(state.regions, TV_RECOMMENDED, navigationFocus, topEntry,
                screen = screen, open = {
                    if (it == screen) model.refresh() else model.navigate(TvRoute(it), root = true)
                }, select = model::selectHomeTab)
            LaunchedEffect(interactive) {
                if (interactive && state.catalog.focusedId == null) topEntry.requestFocus()
            }
        } else if (screen != TvScreen.Space) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), verticalAlignment = Alignment.Bottom) {
                val title = when (screen) {
                    TvScreen.Followings -> stringResource(R.string.tv_screen_followings)
                    TvScreen.Popular -> stringResource(R.string.tv_screen_popular)
                    TvScreen.Search -> state.query
                    else -> state.route.label
                }
                TvPageTitle(title, Modifier.weight(1f), horizontal = 0.dp)
                Text(stringResource(R.string.tv_loaded_count_format, state.catalog.items.size + state.catalog.users.size),
                    Modifier.padding(end = 12.dp, bottom = 12.dp), style = MaterialTheme.typography.labelMedium)
                if (!search) TvAppButton(model::refresh) { Text(stringResource(R.string.tv_action_refresh)) }
            }
        }
        if (screen == TvScreen.Following) Row(Modifier.padding(horizontal = 20.dp)) {
            TvTextTab(stringResource(R.string.tv_screen_followings), false) { model.navigate(TvRoute(TvScreen.Followings)) }
        }
        state.catalog.space?.let { profile ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvAvatar(profile.face, Modifier.size(44.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.name.ifBlank { state.route.label }, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Text(profile.sign.ifBlank { stringResource(R.string.tv_space_bio_empty) }, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                }
                TvAppButton(model::toggleFollow, Modifier.focusRequester(followFocus), isLoading = state.actionBusy) {
                    Text(stringResource(if (profile.isFollowed) R.string.tv_action_followed_unfollow else R.string.tv_action_follow))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                listOf("pubdate" to R.string.tv_space_new, "click" to R.string.tv_space_views,
                    "stow" to R.string.tv_space_favorites).forEach { (value, title) ->
                    TvTextTab(stringResource(title), state.catalog.spaceOrder == value) { model.selectSpaceOrder(value) }
                }
            }
        }
        if (screen == TvScreen.Folders) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                TvTextTab(stringResource(R.string.tv_screen_folders), !state.catalog.subscribedFolders) {
                    model.switchFolders(false)
                }
                TvTextTab(stringResource(R.string.tv_subscribed_folders), state.catalog.subscribedFolders) {
                    model.switchFolders(true)
                }
            }
        }
        if (personal && !state.route.collection) {
            TvListToolbar(state.catalog, model::filterList, model::toggleManagement,
                switchOrder = model::switchWatchOrder, onClear = { clearConfirm = true }, history = state.route.screen == TvScreen.History,
                watchLater = state.route.screen == TvScreen.WatchLater, favorites = state.route.screen == TvScreen.Favorites,
                canManage = !state.route.subscribed, historyFilter = state.catalog.historyFilter, onHistoryFilter = model::updateHistoryFilter,
                favoriteOrder = state.catalog.favoriteOrder, onFavoriteOrder = model::updateFavoriteOrder)
        }
        if (state.route.screen == TvScreen.Popular) TvPopularFilters(state, model)
        if (state.route.screen == TvScreen.Search) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val users = state.catalog.searchUsers
                listOf(R.string.tv_filter_video, R.string.tv_search_user).forEachIndexed { index, label ->
                    val selected = users == (index == 1)
                    TvTextTab(stringResource(label), selected,
                        if (selected) Modifier.focusRequester(contentFocus) else Modifier) {
                        model.switchSearchType(index == 1)
                    }
                }
                if (users) {
                    TvAppButton({ searchFilterDialog = "userOrder" }) { Text(state.catalog.userOrder.displayName) }
                    if (state.catalog.userOrder != SearchUpOrder.DEFAULT) {
                        TvAppButton({ searchFilterDialog = "userSort" }) { Text(state.catalog.userSort.displayName) }
                    }
                    TvAppButton({ searchFilterDialog = "userType" }) { Text(state.catalog.userType.displayName) }
                } else {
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
            if (search || homeSection) {
                LaunchedEffect(interactive) { if (interactive && search) contentFocus.requestFocus() }
                TvSkeletonGrid(Modifier.weight(1f), state.gridDensity)
            } else TvStateFeedback(stringResource(R.string.tv_loading), stringResource(R.string.tv_action_back_recommended),
                { model.navigate(TvRoute(), root = true) }, contentFocus, Modifier.weight(1f))
        }
        when {
            state.route.screen == TvScreen.Folders && state.catalog.folders.isNotEmpty() -> {
                TvFolderGrid(state.catalog, navigationFocus, model::loadMore,
                    onOpen = { folder -> model.navigate(folder.tvRoute()) },
                    onFocused = { model.focusItem(it, state.route.key) }, modifier = Modifier.weight(1f))
            }
            (search || state.route.screen == TvScreen.Followings) && state.catalog.users.isNotEmpty() -> {
                TvFollowingList(state.catalog, if (search) remember { FocusRequester() } else contentFocus, navigationFocus,
                    { user -> model.openSpace(user.mid, user.uname) }, { model.focusItem(it, state.route.key) }, model::loadMore, Modifier.weight(1f))
            }
            state.catalog.items.isNotEmpty() -> key(state.catalog.resetVersion) { TvVideoGrid(state.catalog, if (search || homeSection) remember { FocusRequester() } else contentFocus, navigationFocus,
                { if (state.catalog.managing) managedItem = it else model.openVideo(it) }, { id -> model.focusItem(id, state.route.key) },
                { index, offset -> model.saveScroll(index, offset, state.route.key) }, Modifier.weight(1f),
                canLoadMore = state.catalog.page > 0 && state.catalog.canAppend, onLoadMore = model::loadMore,
                densityScale = state.gridDensity, onDensityChange = model::updateGridDensity,
                requestInitialFocus = state.resumeAction != "follow" && (!homeSection || state.catalog.focusedId != null),
                supportingContent = watchProgressContent) }
            !state.catalog.loading && state.catalog.error == null && state.route.screen != TvScreen.Search -> {
                TvStateFeedback(stringResource(if (state.catalog.hasMore) R.string.tv_empty_current_page else R.string.tv_empty_content),
                    stringResource(if (state.catalog.hasMore) R.string.tv_action_load_next_page else R.string.tv_action_refresh), if (state.catalog.hasMore) model::loadMore else model::refresh,
                    if (homeSection) remember { FocusRequester() } else contentFocus, Modifier.weight(1f), requestInitialFocus = !homeSection && state.resumeAction != "follow")
            }
            state.route.screen == TvScreen.Search && !state.catalog.loading && state.catalog.error == null && state.catalog.page > 0 -> TvStateFeedback(
                stringResource(if (state.catalog.searchUsers) R.string.tv_search_empty_user else R.string.tv_search_no_results),
                stringResource(R.string.tv_action_search_again),
                { enteringQuery = true }, remember { FocusRequester() }, Modifier.weight(1f))
            state.catalog.error != null && state.catalog.items.isEmpty() -> TvStateFeedback(state.catalog.error, stringResource(R.string.tv_action_reload), model::refresh,
                if (search || homeSection) remember { FocusRequester() } else contentFocus, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun FocusButton(label: String, onClick: () -> Unit, requester: FocusRequester, modifier: Modifier = Modifier) {
    val interactive = LocalTvInteractive.current
    LaunchedEffect(requester, interactive) { if (interactive) requester.requestFocus() }
    TvAppButton(onClick, modifier.focusRequester(requester)) { Text(label) }
}


@Composable
private fun androidx.compose.foundation.layout.BoxScope.ActionFeedback(state: TvUiState, viewModel: TvAppViewModel) {
    val notice = state.notice
    TvVisibility(notice != null, Modifier.align(Alignment.TopEnd).padding(32.dp).widthIn(max = 360.dp)) {
        Text(notice ?: "", style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.tvPanel(TvUiTokens.shape(ContainerLevel.Card)).padding(16.dp))
    }
    state.favoriteFolders?.let { TvFavoriteDialog(it, state.actionBusy, state.favoriteSaved, viewModel::saveFavorites,
        onDismiss = viewModel::dismissFavorites) }
}
