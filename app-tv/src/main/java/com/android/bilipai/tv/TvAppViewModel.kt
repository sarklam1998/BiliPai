package com.android.bilipai.tv

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.android.purebilibili.core.store.TokenManager
import com.android.purebilibili.core.player.SharedPlaybackState
import com.android.purebilibili.core.player.resolvePlaybackResumePosition
import com.android.purebilibili.data.model.resolveVideoDisplayProgressState
import com.android.purebilibili.data.model.response.FavFolder
import com.android.purebilibili.data.model.response.HistoryCursor
import com.android.purebilibili.data.model.response.NavData
import com.android.purebilibili.data.model.response.ReplyItem
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.data.model.response.ViewInfo
import com.android.purebilibili.data.repository.CommentRepository
import com.android.purebilibili.data.repository.CommentGrpcRepository
import com.android.purebilibili.data.repository.SubReplySortMode
import com.android.purebilibili.data.repository.isSortedSubReplyPageEnd
import com.android.purebilibili.data.repository.resolveCommentPageResolution
import com.android.purebilibili.data.repository.resolveSubReplyLoadedTotalCount
import com.android.purebilibili.data.repository.resolveSubReplyPageEnd
import com.android.purebilibili.data.repository.resolveSubReplyRemoteTotalCount
import com.android.purebilibili.data.repository.UserContentRepository
import com.android.purebilibili.data.repository.UserActionRepository
import com.android.purebilibili.data.repository.VideoCatalogRepository
import com.android.purebilibili.data.model.response.CreatorCardStats
import com.android.purebilibili.data.model.response.toVideoItem
import com.android.purebilibili.data.repository.ContentRequestException
import com.android.purebilibili.data.repository.asVideoItem
import com.android.purebilibili.core.player.RecentPlaybackStore
import com.android.purebilibili.data.model.response.FollowingUser
import com.android.purebilibili.data.model.response.SpaceUserInfo
import com.android.purebilibili.data.repository.FavoriteRepository
import com.android.purebilibili.data.repository.HistoryRepository
import com.android.purebilibili.data.repository.QrLoginRepository
import com.android.purebilibili.data.repository.SearchRepository
import com.android.purebilibili.data.repository.SearchOrder
import com.android.purebilibili.data.repository.SearchUpOrder
import com.android.purebilibili.data.repository.SearchOrderSort
import com.android.purebilibili.data.repository.SearchUserType
import com.android.purebilibili.data.repository.SearchDuration
import com.android.purebilibili.data.repository.SessionRepository
import com.android.purebilibili.data.repository.SharedContentRepository
import com.android.purebilibili.data.repository.WatchLaterRepository
import com.android.bilipai.tv.ui.TvDanmakuSettings
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal enum class TvInteraction { Comments, Like, Coin, CoinWithLike, Favorite, Later }

internal fun TvRoute.withPlayerPosition(snapshot: SharedPlaybackState): TvRoute {
    val info = snapshot.info ?: return this
    return copy(cid = info.cid, startPositionMs = snapshot.positionMs, paused = !snapshot.playing, speed = snapshot.speed)
}

@Serializable
enum class TvScreen { Home, Popular, Region, Following, Followings, Space, Search, History, Folders, Favorites, WatchLater, Settings, Login, Detail, Player, Comments }

@Serializable
data class TvRoute(
    val screen: TvScreen = TvScreen.Home, val bvid: String = "", val aid: Long = 0,
    val cid: Long = 0, val folderId: Long = 0, val label: String = "",
    val subscribed: Boolean = false, val collection: Boolean = false,
    val mid: Long = 0, val startPositionMs: Long? = null, val paused: Boolean = false, val speed: Float = 1f,
) {
    val key: String get() = "$screen:$bvid:$aid:$cid:$folderId:$mid" + when {
        collection -> ":collection"
        subscribed -> ":subscribed"
        else -> ""
    }

    val editableFolder: Boolean get() = screen == TvScreen.Favorites && !subscribed && !collection && folderId > 0
}

internal fun FavFolder.tvFolderKey() = "folder:$id:$type"

internal fun FavFolder.tvRoute() = TvRoute(TvScreen.Favorites, folderId = id, label = title,
    subscribed = source == com.android.purebilibili.data.model.response.FavFolderSource.SUBSCRIBED, collection = type == 21)

internal const val TV_RECOMMENDED = 0
internal const val TV_POPULAR = -1
internal const val TV_CONTINUE = -2

// A positive tab is a region id. Never push a screen for a home tab.
internal fun homeFeed(tab: Int) = when (tab) {
    TV_RECOMMENDED, TV_CONTINUE -> TvScreen.Home
    TV_POPULAR -> TvScreen.Popular
    else -> TvScreen.Region
}

data class TvCatalogState(
    val homeTab: Int = TV_RECOMMENDED,
    val items: List<VideoItem> = emptyList(), val folders: List<FavFolder> = emptyList(),
    val loading: Boolean = false, val error: String? = null, val page: Int = 0, val hasMore: Boolean = true,
    val focusedId: String? = null, val focusedIndex: Int = 0, val resetVersion: Long = 0, val firstVisibleIndex: Int = 0, val firstVisibleOffset: Int = 0,
    val historyCursor: HistoryCursor? = null,
    val offset: String = "", val users: List<FollowingUser> = emptyList(), val space: SpaceUserInfo? = null,
    val keyword: String = "", val viewed: Int = 0, val managing: Boolean = false,
    val searchUsers: Boolean = false,
    val userOrder: SearchUpOrder = SearchUpOrder.DEFAULT,
    val userSort: SearchOrderSort = SearchOrderSort.DESC,
    val userType: SearchUserType = SearchUserType.ALL,
    val subscribedFolders: Boolean = false,
    val searchOrder: SearchOrder = SearchOrder.TOTALRANK, val searchDuration: SearchDuration = SearchDuration.ALL,
    // 历史类型筛选（all/video/pgc/live/article，与移动端 HistoryContentFilter 同值）；收藏夹内排序（mtime/view/pubtime）
    val historyFilter: String = "all", val favoriteOrder: String = "mtime",
    // 热门子分类（popular/ranking/weekly/precious，与移动端 PopularSubCategory 同语义）；分区 tid
    val popularFilter: String = "popular", val regionTid: Int = 4,
    val weeklyNumber: Int? = null,
    val periods: List<com.android.purebilibili.data.model.response.PopularSeriesPeriod> = emptyList(),
    val spaceOrder: String = "pubdate", val oldestFirst: Boolean = false,
)

internal val TvScreen.isCatalog: Boolean
    get() = when (this) {
        TvScreen.Home, TvScreen.Popular, TvScreen.Region, TvScreen.Following, TvScreen.Followings,
        TvScreen.Space, TvScreen.Search, TvScreen.History, TvScreen.Folders, TvScreen.Favorites,
        TvScreen.WatchLater -> true
        TvScreen.Settings, TvScreen.Login, TvScreen.Detail, TvScreen.Player, TvScreen.Comments -> false
    }

// Keep pagination failures local to the affected page.
/** Retain the two fixed tabs and the last three regions without growing with every channel visited. */
internal fun switchHomeCatalog(
    catalogs: MutableMap<String, TvCatalogState>, current: TvCatalogState, tab: Int, defaultRegion: Int,
): TvCatalogState {
    fun key(id: Int) = "Home:tab:$id"
    val restored = catalogs.remove(key(tab))
    catalogs[key(current.homeTab)] = current.copy(loading = false)
    val regions = catalogs.keys.filter { it.startsWith("Home:tab:") && catalogs.getValue(it).homeTab > 0 }
    regions.dropLast(3).forEach { catalogs.remove(it) }
    return restored ?: TvCatalogState(homeTab = tab, regionTid = tab.takeIf { it > 0 } ?: defaultRegion)
}

internal val TvCatalogState.canAppend: Boolean
    get() = hasMore && !loading && error == null

enum class QrPhase { Loading, Waiting, Scanned, Expired, Success, Failed }
data class TvQrState(val phase: QrPhase = QrPhase.Loading, val bitmap: Bitmap? = null, val error: String? = null)

/** TV 评论和互动：主评论分页、排序切换与楼中楼面板状态，按详情路由键缓存。 */
data class TvCommentsState(
    val loading: Boolean = false,
    val error: String? = null,
    val items: List<ReplyItem> = emptyList(),
    val count: Int = 0,
    val page: Int = 0,
    val hasMore: Boolean = true,
    val nextOffset: String = "",
    val sortMode: Int = CommentGrpcRepository.MODE_HOT,
    val focusedRpid: Long? = null,
    val sub: TvSubRepliesState? = null,
)

data class TvSubRepliesState(
    val root: ReplyItem,
    val items: List<ReplyItem> = emptyList(),
    val totalCount: Int = 0,
    val loading: Boolean = false,
    val error: String? = null,
    val page: Int = 1,
    val isEnd: Boolean = false,
    val nextOffset: String? = null,
)

data class TvUiState(
    val route: TvRoute = TvRoute(), val rootScreen: TvScreen = TvScreen.Home, val catalog: TvCatalogState = TvCatalogState(),
    val detail: ViewInfo? = null, val detailLoading: Boolean = false, val detailError: String? = null,
    val detailResumePositionMs: Long = 0,
    val account: NavData? = null, val accountError: String? = null, val qr: TvQrState = TvQrState(),
    val query: String = "", val searchHistory: List<String> = emptyList(), val trending: List<String> = emptyList(),
    val suggest: List<String> = emptyList(),
    val searchOptions: TvSearchOptions = TvSearchOptions(),
    val regions: List<Int> = com.android.bilipai.tv.ui.regionLabels.keys.toList(),
    val plugins: TvPluginState = TvPluginState(),
    val filters: TvContentFilters = TvContentFilters(),
    val playback: TvPlaybackOptions = TvPlaybackOptions(),
    val quality: Int = 64, val autoContinue: Boolean = false, val privacyMode: Boolean = false,
    val danmakuEnabled: Boolean = true,
    val notice: String? = null,
    val continuing: List<VideoItem> = emptyList(), val reduceMotion: Boolean = false, val simpleEffects: Boolean = false,
    val dynamicColor: Boolean = false,
    val liked: Boolean? = null, val following: Boolean? = null, val actionBusy: Boolean = false,
    val favoriteFolders: List<FavFolder>? = null, val favoriteLoading: Boolean = false, val favoriteSaved: Boolean = false, val favoriteError: String? = null,
    val moveTargets: List<FavFolder>? = null, val moveCopy: Boolean = false, val moveAids: Set<Long> = emptySet(),
    val related: List<VideoItem> = emptyList(), val relatedLoading: Boolean = false, val creator: CreatorCardStats? = null,
    val feedbackId: Int = 0, val resumeAction: String? = null,
    val danmakuSettings: TvDanmakuSettings = TvDanmakuSettings(),
    val gridDensity: Float = 1f,
    val appLanguage: String = "",
    val comments: TvCommentsState = TvCommentsState(),
)

internal fun TvUiState.filterVideos(videos: List<VideoItem>) =
    if (plugins.videoFilter) filters.filterFeed(videos) else videos

fun VideoItem.tvId(): String = bvid.takeIf { it.isNotBlank() } ?: "aid:${aid.takeIf { it > 0 } ?: id}"

internal fun TvUiState.videoRoute(video: VideoItem): TvRoute {
    val aid = video.aid.takeIf { it > 0 } ?: video.id
    val recent = continuing.firstOrNull {
        if (video.bvid.isNotBlank()) it.bvid == video.bvid else aid > 0 && it.aid == aid
    }
    val cid = recent?.cid?.takeIf { it > 0L } ?: video.cid
    return if (playback.autoPlay) TvRoute(TvScreen.Player, video.bvid, aid, cid = cid,
        label = video.title, speed = playback.startSpeed)
    else TvRoute(TvScreen.Detail, video.bvid, aid, cid = cid)
}

class TvAppViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    private val preferences = TvPreferences(application)
    private val recent = RecentPlaybackStore(application)
    internal val playbackLoader = TvPlaybackLoader(viewModelScope, trackFilter = TvVideoTracks(application)::filter)
    internal var playerEntryMs = 0L
        private set
    private var focusWarmup: Job? = null
    private var focusedVideo: String? = null
    private var warmup: Job? = null
    private var warmPart: Pair<String, Long>? = null
    private val stack = runCatching {
        Json.decodeFromString<List<TvRoute>>(savedState.get<String>("routes") ?: "[]")
    }.getOrDefault(emptyList()).ifEmpty { listOf(TvRoute()) }.toMutableList()
    private val catalogs = mutableMapOf<String, TvCatalogState>()
    private val details = mutableMapOf<String, ViewInfo>()
    private val commentsStates = mutableMapOf<String, TvCommentsState>()
    private val mutableState = MutableStateFlow(TvUiState(route = stack.last(), rootScreen = stack.first().screen,
        query = savedState["query"] ?: "", searchHistory = preferences.searchHistory, searchOptions = preferences.searchOptions,
        regions = preferences.regions, catalog = TvCatalogState(regionTid = preferences.regions.first()),
        filters = preferences.filters, playback = preferences.playback, quality = preferences.quality, autoContinue = preferences.autoContinue, privacyMode = preferences.privacyMode,
        danmakuEnabled = preferences.danmakuEnabled, reduceMotion = preferences.reduceMotion, simpleEffects = preferences.simpleEffects,
        dynamicColor = preferences.dynamicColor,
        danmakuSettings = TvDanmakuSettings(
            displayArea = preferences.danmakuArea, textSizeDp = preferences.danmakuTextSize,
            opacity = preferences.danmakuOpacity, speedScale = preferences.danmakuSpeed,
        ), gridDensity = preferences.gridDensity, appLanguage = preferences.appLanguage))
    val state = mutableState.asStateFlow()
    private var contentJob: Job? = null
    private var qrJob: Job? = null
    private var accountJob: Job? = null
    private var catalogOwner: Long? = TokenManager.midCache
    private var accountRevision = 0L
    private var started = false
    private fun str(@androidx.annotation.StringRes id: Int, vararg args: Any): String =
        TvLocaleHelper.wrapContext(getApplication()).getString(id, *args)

    private var revision = 0L
    private var continueJob: Job? = null
    private var actionJob: Job? = null
    private var commentsJob: Job? = null
    private var subRevision = 0L
    private var pendingAction: String? = savedState["pendingAction"]
    private var pendingOwner: Long? = savedState["pendingOwner"]


    private val plugins = TvPlugins(getApplication(), { feedback(str(R.string.tv_plugin_error)) }) { snapshot ->
        if (snapshot.videoFilter != state.value.plugins.videoFilter) {
            invalidateHomeTabs()
        }
        mutableState.update { it.copy(plugins = snapshot) }
    }

    fun togglePlugin(id: String) { viewModelScope.launch { plugins.toggle(id) } }
    fun editSponsor(category: String?) { viewModelScope.launch { plugins.editSponsor(category) } }

    fun start() {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.Default) { com.android.purebilibili.core.player.PlaybackTrackSelector.warmUp() }
        viewModelScope.launch {
            val loadPlugins = launch { plugins.load() }
            withContext(Dispatchers.IO) { TokenManager.awaitRestore() }
            // Warm the shared WBI keys and the playback account in parallel with the home feed.
            launch(Dispatchers.IO) {
                com.android.purebilibili.core.network.WbiKeyManager.getWbiKeys()
            }
            launch(Dispatchers.IO) {
                kotlinx.coroutines.withTimeoutOrNull(1_000L) {
                    com.android.purebilibili.core.network.BuvidManager.ensureBuvid3(
                        com.android.purebilibili.core.network.NetworkModule.playbackAccount()
                    )
                }
            }
            loadPlugins.join()
            catalogOwner = TokenManager.midCache
            refreshAccount()
            loadRoute()
            refreshContinueWatching()
            // 长按 OK 缩放列数是隐藏手势，首次使用给一次性提示。
            if (!preferences.gridZoomHintShown) {
                preferences.gridZoomHintShown = true
                feedback(str(R.string.tv_hint_long_press_grid_columns))
            }
        }
    }

    fun navigate(route: TvRoute, root: Boolean = false) {
        if (route == mutableState.value.route) return
        contentJob?.cancel(); qrJob?.cancel(); commentsJob?.cancel(); revision++
        catalogs[mutableState.value.route.key] = mutableState.value.catalog.copy(loading = false)
        if (mutableState.value.route.screen == TvScreen.Comments) commentsStates[mutableState.value.route.key] = mutableState.value.comments.copy(loading = false, sub = null)
        if (root) { stack.clear(); stack.add(route) } else stack.add(route)
        savedState["routes"] = Json.encodeToString(stack.toList())
        mutableState.update { it.copy(route = route, rootScreen = stack.first().screen, catalog = catalogs[route.key] ?: TvCatalogState(regionTid = it.regions.first()),
            detail = details[route.key], detailLoading = false, detailError = null, detailResumePositionMs = 0, notice = null, favoriteFolders = null, favoriteLoading = false, favoriteError = null, moveTargets = null, moveAids = emptySet(), related = emptyList(), relatedLoading = false, creator = null, liked = null, following = null, resumeAction = null,
            comments = commentsStates[route.key] ?: TvCommentsState()) }
        loadRoute()
    }

    /** Root sections return to recommendations; only Home lets the system leave. */
    fun back(): Boolean {
        if (mutableState.value.catalog.managing) { toggleManagement(); return true }
        if (mutableState.value.route.screen == TvScreen.Login) {
            pendingAction = null; pendingOwner = null; savedState["pendingAction"] = null; savedState["pendingOwner"] = null
        }
        if (stack.size <= 1) {
            if (stack.last().screen == TvScreen.Home) return false
            navigate(TvRoute(), root = true)
            return true
        }
        contentJob?.cancel(); qrJob?.cancel(); commentsJob?.cancel(); revision++
        catalogs[mutableState.value.route.key] = mutableState.value.catalog.copy(loading = false)
        if (mutableState.value.route.screen == TvScreen.Comments) commentsStates[mutableState.value.route.key] = mutableState.value.comments.copy(loading = false, sub = null)
        stack.removeAt(stack.lastIndex)
        val route = stack.last()
        savedState["routes"] = Json.encodeToString(stack.toList())
        mutableState.update { it.copy(route = route, rootScreen = stack.first().screen, catalog = catalogs[route.key] ?: TvCatalogState(regionTid = it.regions.first()),
            detail = details[route.key], detailLoading = false, detailError = null, detailResumePositionMs = 0, notice = null, favoriteFolders = null, favoriteLoading = false, favoriteError = null, moveTargets = null, moveAids = emptySet(), related = emptyList(), relatedLoading = false, creator = null, liked = null, following = null, resumeAction = null,
            comments = commentsStates[route.key] ?: TvCommentsState()) }
        loadRoute()
        if (route.screen == TvScreen.Home) refreshContinueWatching()
        return true
    }

    fun openVideo(video: VideoItem) = navigate(state.value.videoRoute(video))

    /** Replace direct playback with its details so Back goes straight to the originating list. */
    fun showPlaybackDetail(snapshot: SharedPlaybackState) {
        val route = state.value.route
        if (route.screen != TvScreen.Player) return
        checkpointPlayback(snapshot)
        val info = snapshot.info
        val bvid = info?.bvid ?: route.bvid
        val aid = info?.aid ?: route.aid
        val previous = stack.getOrNull(stack.lastIndex - 1)
        if (previous?.screen == TvScreen.Detail && (if (bvid.isNotBlank()) previous.bvid == bvid
            else aid > 0 && previous.aid == aid)) {
            back()
            return
        }
        val detail = TvRoute(TvScreen.Detail, bvid, aid, cid = info?.cid ?: route.cid)
        if (info != null) details[detail.key] = info
        stack.removeAt(stack.lastIndex)
        navigate(detail)
    }

    private val relatedQueueHistory = linkedSetOf<String>()

    suspend fun nextRelated(bvid: String): VideoItem? {
        val videos = VideoCatalogRepository.getRelatedVideos(bvid).map { it.toVideoItem() }
        return state.value.filterVideos(videos).firstOrNull {
            it.bvid.isNotBlank() && it.bvid != bvid && it.bvid !in relatedQueueHistory && it.cid > 0
        }
    }

    fun playRelated(snapshot: SharedPlaybackState, video: VideoItem) {
        if (stack.last().screen != TvScreen.Player || video.cid <= 0L) return
        checkpointPlayback(snapshot)
        snapshot.info?.let { relatedQueueHistory.add(it.bvid) }
        if (relatedQueueHistory.size > 100) relatedQueueHistory.remove(relatedQueueHistory.first())
        // Keep Back pointing to the original detail or feed, even after a long queue.
        stack.removeAt(stack.lastIndex)
        navigate(TvRoute(TvScreen.Player, video.bvid, video.aid, cid = video.cid,
            label = video.title, speed = snapshot.speed))
    }

    fun play(cid: Long, fromStart: Boolean = false) {
        val info = mutableState.value.detail ?: return
        navigate(TvRoute(TvScreen.Player, info.bvid, info.aid, cid = cid, label = info.title,
            startPositionMs = if (fromStart) 0L else null, speed = state.value.playback.startSpeed))
    }

    /** 合集分集直达播放：分集未经详情页，直接携带 bvid/aid/cid 进播放器。 */
    fun playEpisode(bvid: String, aid: Long, cid: Long, label: String = "") {
        if (cid <= 0L || (bvid.isBlank() && aid <= 0L)) return
        navigate(TvRoute(TvScreen.Player, bvid, aid, cid = cid, label = label, speed = state.value.playback.startSpeed))
    }

    /** 详情页评论入口：按当前视频打开评论面板。 */
    fun openComments() {
        val info = mutableState.value.detail ?: return
        val route = TvRoute(TvScreen.Comments, bvid = info.bvid, aid = info.aid, label = info.title)
        details[route.key] = info
        navigate(route)
    }

    fun canComposeComment(): Boolean {
        if (state.value.actionBusy || state.value.route.screen != TvScreen.Comments) return false
        if (!TokenManager.sessDataCache.isNullOrBlank()) return true
        requestLogin("comments")
        return false
    }

    fun toggleCommentLike(reply: ReplyItem) {
        val route = state.value.route
        if (route.screen != TvScreen.Comments || reply.rpid <= 0 || route.aid <= 0) return
        val liked = reply.action != 1
        action("comments", { CommentRepository.likeComment(route.aid, reply.rpid, liked) }) {
            mutableState.update { it.copy(comments = it.comments.withLike(reply.rpid, liked)) }
        }
    }

    internal fun postComment(message: String, target: TvReplyTarget) {
        val route = state.value.route
        if (message.isBlank() || route.screen != TvScreen.Comments || route.aid <= 0) return
        var sent: ReplyItem? = null
        action("comments", {
            CommentRepository.addComment(route.aid, message.trim(), root = target.root, parent = target.parent)
                .onSuccess { sent = it }
        }) {
            val item = sent
            if (item != null && item.rpid > 0) {
                mutableState.update { it.copy(comments = it.comments.withReply(target, item)) }
            } else {
                val thread = state.value.comments.sub
                if (thread != null && thread.root.rpid == target.root) openSubReplies(thread.root)
                else if (thread == null) refreshComments()
            }
            feedback(str(R.string.tv_comment_sent))
        }
    }

    fun refreshComments() = loadCommentsList(reset = true)

    /** 排序切换（热门/最新）：重置分页与列表，保持路由键内的焦点记录失效。 */
    fun switchCommentSort(mode: Int) {
        val current = mutableState.value.comments
        if (current.sortMode == mode && current.items.isNotEmpty()) return
        mutableState.update { it.copy(comments = current.copy(
            sortMode = mode, items = emptyList(), page = 0, hasMore = true, nextOffset = "",
            loading = false, error = null, focusedRpid = null, sub = null)) }
        loadCommentsList(reset = true)
    }

    fun loadMoreComments() {
        val current = mutableState.value.comments
        if (current.loading || current.sub != null) return
        if (current.items.isEmpty() || !current.hasMore) return
        loadCommentsList(reset = false)
    }

    fun focusComment(rpid: Long) = mutableState.update { it.copy(comments = it.comments.copy(focusedRpid = rpid)) }

    private fun loadCommentsList(reset: Boolean) {
        val route = mutableState.value.route
        if (route.screen != TvScreen.Comments || route.aid <= 0) return
        contentJob?.cancel()
        val ticket = ++revision
        val previous = mutableState.value.comments
        val page = if (reset) 1 else previous.page + 1
        val sortMode = previous.sortMode
        mutableState.update { it.copy(comments = it.comments.copy(loading = true, error = null)) }
        contentJob = viewModelScope.launch {
            try {
                val data = CommentRepository.getCommentsForSubject(
                    oid = route.aid, type = 1, page = page, ps = 20, mode = sortMode,
                    paginationOffset = if (reset) null else previous.nextOffset.ifBlank { null },
                    fallbackOnMissingLocation = state.value.playback.commentLocation,
                ).getOrThrow()
                if (ticket != revision) return@launch
                val topLevel = data.replies.orEmpty()
                // 首页合并置顶与热评（与手机评论面板同一合并顺序），后续页只追加普通评论。
                val current = mutableState.value.comments
                val previousItems = if (reset || page == 1) emptyList() else current.items
                val merged = (previousItems + topLevel).distinctBy { it.rpid }
                val resolution = resolveCommentPageResolution(
                    data = data, pageToLoad = page,
                    previousRepliesSize = previousItems.size,
                    combinedRepliesSize = merged.size, newRepliesSize = topLevel.size,
                    fallbackCount = previous.count,
                )
                val nextOffset = data.grpcNextOffset.takeIf { it.isNotBlank() } ?: ""
                val state = TvCommentsState(
                    loading = false, error = null, items = merged, count = resolution.totalCount,
                    page = page, hasMore = !resolution.isEnd, nextOffset = nextOffset,
                    sortMode = sortMode, focusedRpid = if (reset) null else current.focusedRpid, sub = current.sub,
                )
                commentsStates[route.key] = state
                mutableState.update { it.copy(comments = state) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (ticket != revision) return@launch
                if (isAuthenticationFailure(error)) { requestLogin("comments"); return@launch }
                mutableState.update { it.copy(comments = it.comments.copy(loading = false, error = error.message ?: str(R.string.tv_error_comments_load))) }
            }
        }
    }

    fun openSubReplies(root: ReplyItem) {
        val route = mutableState.value.route
        if (route.screen != TvScreen.Comments) return
        subRevision++
        val ticket = subRevision
        mutableState.update { it.copy(comments = it.comments.copy(
            sub = TvSubRepliesState(root = root, loading = true, totalCount = root.rcount.takeIf { it > 0 } ?: root.count)) ) }
        commentsJob = viewModelScope.launch {
            try {
                val data = CommentRepository.getSortedSubCommentsForSubject(
                    oid = route.aid, type = 1, rootId = root.rpid, mode = SubReplySortMode.TIME.apiMode,
                ).getOrThrow()
                if (ticket != subRevision) return@launch
                val items = data.replies.orEmpty().distinctBy { it.rpid }
                val totalCount = resolveSubReplyLoadedTotalCount(
                    rootReply = root, loadedReplyCount = items.size,
                    remoteReplyCount = resolveSubReplyRemoteTotalCount(data, root),
                    previousTotalCount = root.rcount.takeIf { it > 0 } ?: root.count,
                )
                mutableState.update { it.copy(comments = it.comments.copy(sub = TvSubRepliesState(
                    root = root, items = items, totalCount = totalCount, loading = false,
                    isEnd = isSortedSubReplyPageEnd(data.cursor.isEnd, data.grpcNextOffset),
                    nextOffset = data.grpcNextOffset.takeIf { it.isNotBlank() },
                ))) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (ticket != subRevision) return@launch
                // 楼中楼遇到登录失效：收起面板回到评论列表，走统一扫码恢复，回来后可重开。
                if (isAuthenticationFailure(error)) { closeSubReplies(); requestLogin("comments"); return@launch }
                mutableState.update { it.copy(comments = it.comments.copy(sub = it.comments.sub?.copy(
                    loading = false, error = error.message ?: str(R.string.tv_error_replies_load)))) }
            }
        }
    }

    fun loadMoreSubReplies() {
        val sub = mutableState.value.comments.sub ?: return
        val route = mutableState.value.route
        if (sub.loading || sub.isEnd || route.screen != TvScreen.Comments) return
        subRevision++
        val ticket = subRevision
        val page = sub.page + 1
        mutableState.update { it.copy(comments = it.comments.copy(sub = sub.copy(loading = true, error = null))) }
        commentsJob = viewModelScope.launch {
            try {
                val data = CommentRepository.getSubCommentsForSubject(
                    oid = route.aid, type = 1, rootId = sub.root.rpid, page = page, ps = 20,
                    paginationOffset = sub.nextOffset,
                ).getOrThrow()
                if (ticket != subRevision) return@launch
                val fetched = data.replies.orEmpty()
                val latest = mutableState.value.comments.sub ?: return@launch
                val items = (latest.items + fetched).distinctBy { it.rpid }
                val isEnd = resolveSubReplyPageEnd(
                    cursorIsEnd = data.cursor.isEnd, fetchedReplyCount = fetched.size,
                    loadedReplyCount = items.size, remoteReplyCount = sub.totalCount,
                    requestedPage = page, pageSize = 20, restPage = data.page,
                )
                mutableState.update { it.copy(comments = it.comments.copy(sub = latest.copy(
                    items = items, page = page, isEnd = isEnd, loading = false,
                    nextOffset = data.grpcNextOffset.takeIf { it.isNotBlank() } ?: sub.nextOffset,
                ))) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (ticket != subRevision) return@launch
                // 楼中楼分页遇到登录失效：收起面板走统一扫码恢复。
                if (isAuthenticationFailure(error)) { closeSubReplies(); requestLogin("comments"); return@launch }
                mutableState.update { it.copy(comments = it.comments.copy(sub = it.comments.sub?.copy(
                    loading = false, error = error.message ?: str(R.string.tv_error_replies_load)))) }
            }
        }
    }

    fun closeSubReplies() {
        subRevision++
        commentsJob?.cancel()
        mutableState.update { it.copy(comments = it.comments.copy(sub = null)) }
    }

    fun checkpointPlayback(snapshot: SharedPlaybackState) {
        val info = snapshot.info ?: return
        recent.save(TokenManager.midCache, info, snapshot.positionMs, snapshot.durationMs)
        preferences.rememberPart(info.bvid, info.aid, info.cid)
        mutableState.update { it.copy(continuing = recent.items(TokenManager.midCache)) }
        details.entries.forEach { entry ->
            if (entry.value.bvid == info.bvid) entry.setValue(entry.value.copy(cid = info.cid))
        }
        // Preserve the originating personal list and focus anchor while updating its watched position.
        catalogs.entries.forEach { entry ->
            if (entry.key.startsWith("History:") || entry.key.startsWith("WatchLater:")) entry.setValue(entry.value.copy(items = entry.value.items.map { item ->
                if (item.bvid == info.bvid) item.copy(
                    cid = info.cid,
                    progress = (snapshot.positionMs / 1000).toInt(),
                    duration = if (snapshot.durationMs > 0) (snapshot.durationMs / 1000).toInt() else item.duration,
                ) else item
            }))
        }
        if (state.value.privacyMode) return
        viewModelScope.launch {
            if (!TokenManager.sessDataCache.isNullOrBlank()) HistoryRepository.reportPlayback(
                info.bvid, info.cid, snapshot.positionMs / 1000, snapshot.realPlayedMs / 1000,
                snapshot.startTsSec, info.aid)
        }
    }

    // These actions share the detail screen's account checks, feedback and repositories.
    // Resolve the existing like only on demand so it cannot compete with the first frame.
    fun preparePlayerActions(info: ViewInfo) {
        if (state.value.route.screen != TvScreen.Player) return
        val same = state.value.detail?.aid == info.aid
        mutableState.update { it.copy(detail = info, liked = if (same) it.liked else null) }
        if (state.value.liked != null || TokenManager.sessDataCache.isNullOrBlank()) return
        val ticket = revision
        viewModelScope.launch { loadDetailActions(info, ticket) }
    }

    internal fun playerAction(snapshot: SharedPlaybackState, choice: TvInteraction) {
        val info = snapshot.info ?: return
        val route = state.value.route
        if (route.screen != TvScreen.Player || state.value.actionBusy || state.value.favoriteLoading) return
        if (state.value.detail?.aid != info.aid) return
        if (choice != TvInteraction.Comments && TokenManager.sessDataCache.isNullOrBlank()) {
            requestLogin("player", snapshot)
            return
        }
        when (choice) {
            TvInteraction.Like -> toggleLike()
            TvInteraction.Coin -> coin(1, false)
            TvInteraction.CoinWithLike -> coin(2, true)
            TvInteraction.Favorite -> chooseFavorites()
            TvInteraction.Later -> addWatchLater()
            TvInteraction.Comments -> {
                checkpointPlayback(snapshot)
                stack[stack.lastIndex] = route.withPlayerPosition(snapshot)
                openComments()
            }
        }
    }

    fun finishPlayback(snapshot: SharedPlaybackState) { checkpointPlayback(snapshot); back() }

    fun focusItem(id: String, routeKey: String = mutableState.value.route.key) {
        val page = state.value
        if (page.route.key != routeKey) return
        val catalog = page.catalog
        val items = if (catalog.homeTab == TV_CONTINUE) page.continuing else catalog.items
        val index = if (id.startsWith("up:")) catalog.users.indexOfFirst { "up:${it.mid}" == id }
            else if (id.startsWith("folder:")) catalog.folders.indexOfFirst { it.tvFolderKey() == id }
            else items.indexOfFirst { it.tvId() == id }
        mutableState.update { it.copy(catalog = catalog.copy(focusedId = id, focusedIndex = index.coerceAtLeast(0)), resumeAction = null) }
        focusWarmup?.cancel()
        focusedVideo = null
        if (page.privacyMode || catalog.managing) return
        val video = items.getOrNull(index)?.takeIf { it.tvId() == id }
        if (video == null || !video.bvid.startsWith("BV", true)) return
        val target = page.videoRoute(video)
        focusedVideo = video.bvid
        focusWarmup = viewModelScope.launch {
            // Fast scrolling must never create a queue of requests. Metadata only, no media bytes.
            delay(400)
            if (state.value.route.key != routeKey || state.value.privacyMode) return@launch
            playbackLoader.resolveDetail(target.bvid, target.aid, target.cid)
        }
    }
    fun saveScroll(index: Int, offset: Int, routeKey: String = mutableState.value.route.key) = mutableState.update {
        if (it.route.key != routeKey) return@update it
        it.copy(catalog = it.catalog.copy(firstVisibleIndex = index, firstVisibleOffset = offset))
    }

    private fun loadRoute() {
        val route = mutableState.value.route
        if (route.bvid != focusedVideo || route.screen !in listOf(TvScreen.Detail, TvScreen.Player)) {
            focusWarmup?.cancel()
            focusedVideo = null
        }
        playerEntryMs = if (route.screen == TvScreen.Player) android.os.SystemClock.elapsedRealtime() else 0L
        if (route.screen != TvScreen.Player || warmPart != (route.bvid to route.cid)) {
            warmup?.cancel()
            warmPart = null
        }
        if (route.screen != TvScreen.Detail) detailExtrasJob?.cancel()
        when (route.screen) {
            TvScreen.Detail -> loadDetail()
            TvScreen.Comments -> if (mutableState.value.comments.items.isEmpty()) loadCommentsList(reset = true)
            TvScreen.Login -> {
                if (pendingAction != null || TokenManager.sessDataCache.isNullOrBlank()) {
                    mutableState.update { it.copy(account = null) }
                    refreshQr()
                }
                else {
                    contentJob = viewModelScope.launch {
                        refreshAccount().join()
                        if (mutableState.value.route.screen == TvScreen.Login && mutableState.value.account == null) refreshQr()
                    }
                }
            }
            TvScreen.Player -> if (warmPart == null) {
                // Start both API calls while Compose creates ExoPlayer. The loader joins in-flight calls.
                val quality = state.value.quality
                warmup = viewModelScope.launch {
                    if (route.cid > 0) launch { playbackLoader.prefetch(route.bvid, route.cid, quality) }
                    val info = playbackLoader.resolveDetail(route.bvid, route.aid, route.cid).getOrNull()
                    if (info != null && (info.cid != route.cid || info.bvid != route.bvid)) {
                        playbackLoader.prefetch(info.bvid, info.cid, quality)
                    }
                }
            }
            TvScreen.Settings -> Unit
            TvScreen.Search -> {
                if (state.value.searchOptions.hot) loadTrending()
                if (mutableState.value.query.isNotBlank() && mutableState.value.catalog.page == 0) loadCatalog()
            }
            else -> if (mutableState.value.catalog.page == 0) loadCatalog()
        }
    }

    fun refresh() {
        if (mutableState.value.route.screen == TvScreen.Detail) loadDetail(force = true)
        else if (mutableState.value.route.screen == TvScreen.Home) { refreshContinueWatching(); loadCatalog(reset = true) }
        else loadCatalog(reset = true)
    }

    fun search(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        if (!state.value.privacyMode) {
            preferences.recordSearch(clean)
            savedState["query"] = clean
        } else savedState.remove<String>("query")
        suggestJob?.cancel()
        mutableState.update { it.copy(query = clean, searchHistory = preferences.searchHistory, suggest = emptyList(),
            catalog = TvCatalogState(searchOrder = it.catalog.searchOrder, searchDuration = it.catalog.searchDuration)) }
        loadCatalog(reset = true)
    }

    fun loadMore() {
        val catalog = mutableState.value.catalog
        if (catalog.canAppend) loadCatalog(reset = false)
    }

    private fun loadCatalog(reset: Boolean = false) {
        val route = mutableState.value.route
        if (!route.screen.isCatalog) return
        if (route.screen == TvScreen.Home && state.value.catalog.homeTab == TV_CONTINUE) return
        if (route.screen in setOf(TvScreen.Following, TvScreen.Followings, TvScreen.History, TvScreen.Folders, TvScreen.Favorites, TvScreen.WatchLater)
            && TokenManager.sessDataCache.isNullOrBlank()) {
            mutableState.update { it.copy(catalog = it.catalog.copy(error = str(R.string.tv_error_qr_login_required), loading = false, hasMore = false)) }
            return
        }
        contentJob?.cancel()
        val ticket = ++revision
        val previous = mutableState.value.catalog
        val page = if (reset) 1 else previous.page + 1
        val query = mutableState.value.query
        mutableState.update { it.copy(catalog = it.catalog.copy(loading = true, error = null)) }
        contentJob = viewModelScope.launch {
            try {
                var hasMore = true
                var cursor = if (reset) null else previous.historyCursor
                var folders = emptyList<FavFolder>()
                var users = if (reset) emptyList() else previous.users
                var space = previous.space
                var periods = previous.periods
                var weekly = previous.weeklyNumber
                var offset = if (reset) "" else previous.offset
                val feed = if (route.screen == TvScreen.Home) homeFeed(previous.homeTab) else route.screen
                val items = when (feed) {
                    TvScreen.Home -> SharedContentRepository.recommendations(page).getOrThrow()
                    TvScreen.Following -> UserContentRepository.followingVideos(offset).getOrThrow().let {
                        hasMore = it.second.has_more && it.second.offset.isNotBlank() && it.second.offset != offset
                        offset = it.second.offset; it.first
                    }
                    TvScreen.Followings -> UserContentRepository.followings(page).getOrThrow().let {
                        users = (users + it.list.orEmpty()).distinctBy { user -> user.mid }
                        hasMore = page * 50 < it.total; emptyList()
                    }
                    TvScreen.Space -> {
                        if (page == 1) space = UserContentRepository.space(route.mid).getOrThrow()
                        UserContentRepository.videos(route.mid, page, order = previous.spaceOrder).getOrThrow().let {
                            hasMore = it.page.pn * it.page.ps < it.page.count
                            it.list.vlist.map { video -> video.asVideoItem(route.mid) }
                        }
                    }
                    TvScreen.Popular -> when (previous.popularFilter) {
                        "ranking" -> VideoCatalogRepository.getRankingVideos().getOrThrow().also { hasMore = false }
                        "weekly" -> {
                            periods = VideoCatalogRepository.getWeeklyPeriods().getOrThrow()
                            weekly = weekly?.takeIf { id -> periods.any { it.number == id } } ?: periods.firstOrNull()?.number
                            hasMore = false
                            VideoCatalogRepository.getWeeklyMustWatchVideos(weekly).getOrThrow()
                        }
                        "precious" -> VideoCatalogRepository.getPreciousVideos().getOrThrow().also { hasMore = false }
                        else -> VideoCatalogRepository.getPopularVideos(page).getOrThrow()
                            .also { hasMore = it.size >= 30 }
                    }
                    TvScreen.Region -> VideoCatalogRepository.getRegionVideos(tid = previous.regionTid, page = page).getOrThrow()
                        .also { hasMore = it.size >= 30 }
                    TvScreen.Search -> if (previous.searchUsers) {
                        val (matches, info) = SearchRepository.searchUp(query, page, order = previous.userOrder,
                            orderSort = previous.userSort, userType = previous.userType).getOrThrow()
                        val creators = matches.filter { it.mid > 0 }.map {
                            FollowingUser(mid = it.mid, uname = it.uname, face = it.upic, sign = it.usign)
                        }
                        val count = users.size
                        users = (users + creators).distinctBy { it.mid }
                        hasMore = info.hasMore && users.size > count
                        emptyList()
                    } else SearchRepository.search(query, order = previous.searchOrder,
                        duration = previous.searchDuration, page = page).getOrThrow().let {
                        hasMore = it.second.hasMore; it.first
                    }
                    TvScreen.History -> {
                        // 类型筛选与移动端 HistoryContentFilter 同值：video/live/article 传 type，
                        // 全部/番剧不传 type（番剧按 business 客户端过滤，与移动端一致）。
                        val filter = previous.historyFilter
                        val type = when (filter) { "video" -> "archive"; "live" -> "live"; "article" -> "article"; else -> null }
                        (if (previous.keyword.isNotBlank()) HistoryRepository.searchHistory(page, previous.keyword)
                         else HistoryRepository.getHistoryList(max = cursor?.max ?: 0,
                            viewAt = cursor?.view_at ?: 0, business = cursor?.business, type = type)).getOrThrow().let {
                            cursor = it.cursor; hasMore = it.list.isNotEmpty() && (previous.keyword.isNotBlank() || reset || cursor != previous.historyCursor)
                            it.list.filter { item ->
                                when (filter) {
                                    "video" -> item.history?.business == "archive"
                                    "pgc" -> item.history?.business == "pgc"
                                    "live" -> item.history?.business == "live"
                                    "article" -> item.history?.business == "article"
                                    else -> true
                                }
                            }.map { item -> item.toVideoItem() }.let { mergeLocalHistoryProgress(it) }
                        }
                    }
                    TvScreen.Folders -> {
                        val mid = TokenManager.midCache ?: SessionRepository.account().getOrThrow()?.mid
                            ?: throw ContentRequestException(-101, "")
                        if (previous.subscribedFolders) {
                            val result = FavoriteRepository.getCollectedFavFolders(mid, pn = page).getOrThrow()
                            val existing = if (reset) emptyList() else previous.folders
                            folders = (existing + result.folders).distinctBy { it.id to it.type }
                            hasMore = folders.size > existing.size && folders.size < result.totalCount
                        } else {
                            folders = FavoriteRepository.getFavFolders(mid).getOrThrow()
                            hasMore = false
                        }
                        emptyList()
                    }
                    TvScreen.Favorites -> (if (route.collection) FavoriteRepository.getFavoriteSeasonList(route.folderId, page)
                        else FavoriteRepository.getFavoriteList(mediaId = route.folderId, pn = page,
                            keyword = previous.keyword.takeIf { it.isNotBlank() }, order = previous.favoriteOrder)).getOrThrow().let {
                        hasMore = it.has_more
                        it.medias.orEmpty().filter { item -> item.type == 2 || (route.collection && item.bvid.isNotBlank()) }
                            .map { item -> item.toVideoItem() }
                    }
                    TvScreen.WatchLater -> WatchLaterRepository.getPage(page, viewed = previous.viewed, keyword = previous.keyword, ascending = previous.oldestFirst).getOrThrow().let {
                        hasMore = it.hasMore; it.items
                    }
                    else -> emptyList()
                }
                if (ticket != revision) return@launch
                val valid = items.filter { it.bvid.isNotBlank() || it.aid > 0 }
                val validItems = if (route.screen in filteredFeeds) mutableState.value.filterVideos(valid) else valid
                val base = if (reset) emptyList() else previous.items
                val merged = (base + validItems).distinctBy { it.tvId() }
                // A short or duplicate recommendation page must not start an infinite fetch loop.
                if (feed == TvScreen.Home) hasMore = merged.size > base.size
                mutableState.update { current -> current.copy(catalog = current.catalog.copy(
                    items = merged,
                    periods = periods, weeklyNumber = weekly,
                    folders = folders, users = users, space = space, offset = offset, loading = false, error = null, page = page,
                    hasMore = hasMore, historyCursor = cursor,
                    focusedId = if (reset) null else current.catalog.focusedId,
                    focusedIndex = if (reset) 0 else current.catalog.focusedIndex,
                    resetVersion = current.catalog.resetVersion + if (reset) 1 else 0,
                    firstVisibleIndex = if (reset) 0 else current.catalog.firstVisibleIndex,
                    firstVisibleOffset = if (reset) 0 else current.catalog.firstVisibleOffset,
                )) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (ticket == revision) {
                    if (isAuthenticationFailure(error)) { requestLogin("catalog"); return@launch }
                    mutableState.update { it.copy(catalog = it.catalog.copy(loading = false, error = error.message ?: str(R.string.tv_error_load_failed))) }
                }
            }
        }
    }

    private fun loadDetail(force: Boolean = false) {
        val route = mutableState.value.route
        contentJob?.cancel()
        val ticket = ++revision
        if (force) {
            focusWarmup?.cancel()
            details.remove(route.key)
        }
        val cached = details[route.key]
        if (cached == null) mutableState.update { it.copy(detail = null, detailLoading = true, detailError = null) }
        contentJob = viewModelScope.launch {
            val result = if (cached != null) Result.success(cached)
                else playbackLoader.resolveDetail(route.bvid, route.aid, route.cid, force)
            if (ticket != revision) return@launch
            result.fold(onSuccess = { info ->
                details[route.key] = info
                val resume = readDetailResumePosition(info)
                mutableState.update { it.copy(detail = info, detailLoading = false, detailResumePositionMs = resume) }
                loadDetailExtras(info, ticket)
                loadDetailActions(info, ticket)
            }, onFailure = { error ->
                if (isAuthenticationFailure(error)) {
                    mutableState.update { it.copy(detailLoading = false) }
                    requestLogin("detail"); return@fold
                }
                mutableState.update { it.copy(detailLoading = false, detailError = error.message ?: str(R.string.tv_error_detail_load)) }
            })
        }
    }

    /** 详情页扩展内容：相关推荐与 UP 主卡片（粉丝/投稿数），与详情并行加载、失败静默。 */
    private var detailExtrasJob: Job? = null
    private fun loadDetailExtras(info: ViewInfo, ticket: Long) {
        detailExtrasJob?.cancel()
        warmup?.cancel()
        if (!state.value.privacyMode) {
            warmPart = info.bvid to info.cid
            val quality = state.value.quality
            warmup = viewModelScope.launch {
                launch { playbackLoader.prefetchHistory(info) }
                playbackLoader.prefetch(info.bvid, info.cid, quality)
            }
        }
        val showRelated = state.value.playback.showRelated
        mutableState.update { it.copy(related = emptyList(), relatedLoading = showRelated, creator = null) }
        detailExtrasJob = viewModelScope.launch {
            launch {
                val stats = VideoCatalogRepository.getCreatorCardStats(info.owner.mid).getOrNull()
                if (ticket == revision && stats != null) mutableState.update { it.copy(creator = stats) }
            }
            if (!showRelated) return@launch
            val related = withContext(Dispatchers.IO) {
                VideoCatalogRepository.getRelatedVideos(info.bvid).map { it.toVideoItem() }
            }
            if (ticket == revision) mutableState.update { it.copy(related = it.filterVideos(related), relatedLoading = false) }
        }
    }

    // The same CID progress and completion policy used by SharedPlaybackSession.
    // Server progress is only known after streams load; unknown progress keeps the label as “播放”.
    private fun readDetailResumePosition(info: ViewInfo): Long =
        resolvePlaybackResumePosition(
            explicitMs = null,
            localMs = state.value.continuing.firstOrNull { it.bvid == info.bvid && it.cid == info.cid }?.progress?.times(1000L) ?: 0,
            serverMs = null,
            durationMs = (info.pages.firstOrNull { it.cid == info.cid }?.duration ?: 0) * 1_000L,
        )

    /**
     * 历史列表加载时合并本地持久化进度：与手机端 enrichHistoryProgress 消费同一共享规则
     * （resolveVideoDisplayProgressState，viewAt=1 表示条目必有观看记录）。
     * 仅合并 bvid + cid 一致的本地检查点，避免多 P 串位；source 为 RecentPlaybackStore，
     * 读取涉及 SharedPreferences，放到 IO 线程。
     */
    private suspend fun mergeLocalHistoryProgress(items: List<VideoItem>): List<VideoItem> {
        if (items.isEmpty()) return items
        val localItems = withContext(Dispatchers.IO) { recent.items(TokenManager.midCache) }
        if (localItems.isEmpty()) return items
        return items.map { video ->
            if (video.bvid.isBlank()) return@map video
            val local = localItems.firstOrNull {
                it.bvid == video.bvid && (video.cid <= 0L || it.cid == video.cid)
            } ?: return@map video
            val merged = resolveVideoDisplayProgressState(
                serverProgressSec = video.progress,
                durationSec = video.duration,
                localPositionMs = local.progress.takeIf { it > 0 }?.times(1000L) ?: 0L,
                viewAt = 1L,
            ).progressSec
            if (merged == video.progress) video else video.copy(progress = merged)
        }
    }

    private fun loadTrending() = viewModelScope.launch {
        val result = SearchRepository.getTrendingKeywords(12)
        result.getOrNull()?.let { bundle -> mutableState.update { it.copy(trending = bundle.allItems.map { item -> item.keyword }) } }
    }

    fun refreshAccount(): Job {
        accountJob?.cancel()
        val ticket = ++accountRevision
        return viewModelScope.launch {
            withContext(Dispatchers.IO) { TokenManager.awaitRestore() }
            val result = SessionRepository.account()
            if (ticket != accountRevision) return@launch
            result.fold(onSuccess = { account ->
                val previousMid = catalogOwner
                if (account != null || pendingAction == null) {
                    if (previousMid != account?.mid) {
                        catalogs.clear()
                        details.clear()
                        commentsStates.clear()
                        playbackLoader.clear()
                        val screen = state.value.route.screen
                        if (screen.isCatalog) loadCatalog(reset = true)
                        if (screen == TvScreen.Detail) loadDetail(force = true)
                    }
                    catalogOwner = account?.mid
                }
                mutableState.update { it.copy(account = account, accountError = null) }
            }, onFailure = { error -> mutableState.update { it.copy(accountError = error.message) } })
        }.also { accountJob = it }
    }

    fun refreshQr() {
        qrJob?.cancel()
        mutableState.update { it.copy(qr = TvQrState()) }
        qrJob = viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { QrLoginRepository.generate() }
                check(response.code == 0) { response.message.ifBlank { str(R.string.tv_error_qr_request_failed) } }
                val data = response.data ?: error(str(R.string.tv_error_qr_data_empty))
                val code = data.authCode?.takeIf { it.isNotBlank() } ?: error(str(R.string.tv_error_qr_token_empty))
                val bitmap = withContext(Dispatchers.Default) {
                    val matrix = QRCodeWriter().encode(data.url ?: error(str(R.string.tv_error_qr_url_empty)), BarcodeFormat.QR_CODE, 360, 360)
                    val pixels = IntArray(360 * 360) { index -> if (matrix[index % 360, index / 360]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
                    Bitmap.createBitmap(pixels, 360, 360, Bitmap.Config.ARGB_8888)
                }
                mutableState.update { it.copy(qr = TvQrState(QrPhase.Waiting, bitmap)) }
                val expiresAt = android.os.SystemClock.elapsedRealtime() + 180_000L
                var networkFailures = 0
                while (android.os.SystemClock.elapsedRealtime() < expiresAt) {
                    delay(2_000)
                    val poll = try {
                        withContext(Dispatchers.IO) { QrLoginRepository.poll(code) }
                    } catch (e: java.io.IOException) {
                        if (++networkFailures >= 3) throw e
                        continue
                    }
                    networkFailures = 0
                    when (poll.code) {
                        0 -> {
                            SessionRepository.completeQrLogin(getApplication(), poll)
                            commentsStates.clear()
                            mutableState.update { it.copy(qr = TvQrState(QrPhase.Success)) }
                            refreshAccount().join()
                            val action = pendingAction
                            val sameAccount = pendingOwner == null || pendingOwner == mutableState.value.account?.mid
                            pendingAction = null; pendingOwner = null
                            savedState["pendingAction"] = null; savedState["pendingOwner"] = null
                            if (action != null && mutableState.value.route.screen == TvScreen.Login) {
                                back()
                                if (!sameAccount && mutableState.value.route.screen == TvScreen.Player) back()
                                if (action == "catalog" && mutableState.value.catalog.page > 0) loadCatalog()
                                // 登录成功回到原页面后立即重载触发登录时失败的内容，不要求用户再按一次重试。
                                if (action == "comments") refreshComments()
                                if (action == "detail") loadDetail(force = true)
                                mutableState.update { it.copy(resumeAction = action.takeIf { sameAccount },
                                    notice = if (sameAccount && action !in setOf("catalog", "player", "comments", "detail")) str(R.string.tv_notice_login_success_confirm) else if (!sameAccount) str(R.string.tv_notice_account_switched) else null) }
                            }
                            refreshContinueWatching()
                            return@launch
                        }
                        86039 -> Unit
                        86090 -> mutableState.update { it.copy(qr = it.qr.copy(phase = QrPhase.Scanned)) }
                        86038 -> break
                        else -> error(poll.message.ifBlank { str(R.string.tv_error_qr_login_code, poll.code) })
                    }
                }
                mutableState.update { it.copy(qr = TvQrState(QrPhase.Expired)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) { mutableState.update { it.copy(qr = TvQrState(QrPhase.Failed, error = error.message ?: str(R.string.tv_error_login_failed))) } }
        }
    }

    fun signOut() = viewModelScope.launch {
        warmup?.cancel()
        playbackLoader.clear()
        accountJob?.cancel(); accountRevision++
        qrJob?.cancel()
        SessionRepository.signOut(getApplication()); catalogOwner = null; catalogs.clear(); details.clear(); commentsStates.clear(); continueJob?.cancel(); actionJob?.cancel(); pendingAction = null; savedState["pendingAction"] = null; savedState["pendingOwner"] = null
        mutableState.update { it.copy(account = null, accountError = null, qr = TvQrState(), continuing = recent.items(null), favoriteFolders = null, actionBusy = false, liked = null, following = null) }
        navigate(TvRoute(), root = true)
        if (mutableState.value.route.screen == TvScreen.Home) loadCatalog(reset = true)
    }

    fun requestLogin(action: String = "catalog", snapshot: SharedPlaybackState? = null) {
        if (mutableState.value.route.screen == TvScreen.Login) return
        pendingAction = action; pendingOwner = TokenManager.midCache
        savedState["pendingAction"] = action; savedState["pendingOwner"] = pendingOwner
        if (snapshot?.info != null) {
            checkpointPlayback(snapshot)
            stack[stack.lastIndex] = state.value.route.withPlayerPosition(snapshot)
        }
        navigate(TvRoute(TvScreen.Login))
    }
    private fun isAuthenticationFailure(error: Throwable): Boolean =
        (error as? ContentRequestException)?.code == -101 ||
            (error as? com.android.purebilibili.data.repository.FavoriteRequestException)?.apiCode == -101

    private suspend fun loadDetailActions(info: ViewInfo, ticket: Long) {
        if (TokenManager.sessDataCache.isNullOrBlank()) return
        val liked = UserActionRepository.liked(info.aid).getOrNull()
        if (ticket == revision && state.value.detail?.aid == info.aid && state.value.liked == null) {
            mutableState.update { it.copy(liked = liked) }
        }
    }
    fun refreshContinueWatching() {
        continueJob?.cancel()
        val mid = TokenManager.midCache
        mutableState.update { it.copy(continuing = recent.items(mid)) }
        if (mid == null) return
        continueJob = viewModelScope.launch {
            val history = HistoryRepository.getHistoryList(type = "archive").getOrNull()?.list.orEmpty()
                .filter { it.history?.business == "archive" }.map { it.toVideoItem() }
            if (mid != TokenManager.midCache) return@launch
            recent.mergeHistory(mid, history)
            mutableState.update { it.copy(continuing = recent.items(mid)) }
        }
    }
    private fun action(identity: String, operation: suspend () -> Result<*>, success: () -> Unit) {
        if (mutableState.value.actionBusy) return
        if (TokenManager.sessDataCache.isNullOrBlank()) { requestLogin(identity); return }
        val mid = TokenManager.midCache
        val routeKey = mutableState.value.route.key
        mutableState.update { it.copy(actionBusy = true, notice = null) }
        actionJob = viewModelScope.launch {
            try {
                val result = operation()
                if (mid != TokenManager.midCache) return@launch
                result.fold(onSuccess = {
                    if (identity == "manage") {
                        catalogs.entries.removeAll { it.key.startsWith("WatchLater:") || it.key.startsWith("Favorites:") ||
                            it.key.startsWith("Folders:") || it.key.startsWith("History:") }
                    }
                    if (mutableState.value.route.key == routeKey) success()
                }, onFailure = { error ->
                    if (mutableState.value.route.key != routeKey) return@fold
                    if (isAuthenticationFailure(error)) requestLogin(identity)
                    else mutableState.update { it.copy(notice = error.message ?: str(R.string.tv_error_action_failed)) }
                })
            } finally { mutableState.update { it.copy(actionBusy = false) } }
        }
    }
    private fun feedback(message: String) = mutableState.update {
        it.copy(notice = message, feedbackId = it.feedbackId + 1)
    }
    fun consumeRestoredAction() = mutableState.update { it.copy(resumeAction = null) }
    fun clearNotice(message: String) = mutableState.update { if (it.notice == message) it.copy(notice = null) else it }
    fun addWatchLater() {
        val info = mutableState.value.detail ?: return
        action("later", { WatchLaterRepository.add(info.aid) }) {
            catalogs.entries.removeAll { it.key.startsWith("WatchLater:") }; feedback(str(R.string.tv_feedback_added_watch_later))
        }
    }
    fun toggleLike() {
        val info = mutableState.value.detail ?: return
        val known = mutableState.value.liked
        if (known == null && !TokenManager.sessDataCache.isNullOrBlank()) {
            action("like", { UserActionRepository.liked(info.aid).onSuccess { liked -> mutableState.update { it.copy(liked = liked) } } }) {
                feedback(str(R.string.tv_feedback_like_refreshed_confirm))
            }
            return
        }
        val next = !(known ?: false)
        action("like", { UserActionRepository.like(info.aid, next) }) {
            mutableState.update { it.copy(liked = next) }; feedback(str(if (next) R.string.tv_feedback_liked else R.string.tv_feedback_unliked))
        }
    }
    fun openSpace(mid: Long, name: String = "") = navigate(TvRoute(TvScreen.Space, mid = mid, label = name))
    fun toggleFollow() {
        val profile = mutableState.value.catalog.space ?: return
        val next = !profile.isFollowed
        action("follow", { UserActionRepository.follow(profile.mid, next) }) {
            catalogs.entries.removeAll { it.key.startsWith("Following:") || it.key.startsWith("Followings:") }
            mutableState.update { it.copy(catalog = it.catalog.copy(space = profile.copy(isFollowed = next))) }
            feedback(str(if (next) R.string.tv_feedback_followed else R.string.tv_feedback_unfollowed))
        }
    }
    fun chooseFavorites() {
        if (mutableState.value.favoriteLoading || mutableState.value.actionBusy) return
        val info = mutableState.value.detail ?: return
        if (TokenManager.sessDataCache.isNullOrBlank()) { requestLogin("favorite"); return }
        val mid = TokenManager.midCache
        val routeKey = mutableState.value.route.key
        mutableState.update { it.copy(favoriteLoading = true, favoriteError = null) }
        viewModelScope.launch {
            val result = UserActionRepository.folders(info.aid)
            if (mid != TokenManager.midCache || mutableState.value.route.key != routeKey) return@launch
            result.fold(onSuccess = { folders -> mutableState.update { it.copy(favoriteLoading = false, favoriteFolders = folders) } },
                onFailure = { error ->
                    mutableState.update { it.copy(favoriteLoading = false, favoriteError = error.message, notice = error.message) }
                    if (isAuthenticationFailure(error)) requestLogin("favorite")
                })
        }
    }
    fun dismissFavorites() = mutableState.update { it.copy(favoriteFolders = null, favoriteSaved = false) }
    fun saveFavorites(selected: Set<Long>) {
        val info = mutableState.value.detail ?: return
        val before = mutableState.value.favoriteFolders.orEmpty().filter { it.fav_state == 1 }.map { it.id }.toSet()
        val add = selected - before; val remove = before - selected
        if (add.isEmpty() && remove.isEmpty()) { mutableState.update { it.copy(favoriteSaved = true) }; return }
        action("favorite", { UserActionRepository.favorite(info.aid, add, remove) }) {
            catalogs.entries.removeAll { it.key.startsWith("Favorites:") || it.key.startsWith("Folders:") }
            mutableState.update { it.copy(favoriteSaved = true) }; feedback(str(R.string.tv_feedback_favorites_updated))
        }
    }
    fun switchFolders(subscribed: Boolean) {
        if (state.value.route.screen != TvScreen.Folders || state.value.catalog.subscribedFolders == subscribed) return
        mutableState.update { it.copy(catalog = TvCatalogState(subscribedFolders = subscribed)) }
        loadCatalog(reset = true)
    }

    fun toggleManagement() = mutableState.update {
        if (it.route.screen == TvScreen.Favorites && !it.route.editableFolder) it
        else it.copy(catalog = it.catalog.copy(managing = !it.catalog.managing))
    }
    fun filterList(keyword: String = mutableState.value.catalog.keyword, viewed: Int = mutableState.value.catalog.viewed) {
        mutableState.update { it.copy(catalog = it.catalog.copy(keyword = keyword.trim(), viewed = viewed)) }; loadCatalog(reset = true)
    }
    fun removeItem(video: VideoItem) {
        val route = mutableState.value.route
        if (route.screen == TvScreen.Favorites && !route.editableFolder) return
        action("manage", { when (route.screen) {
            TvScreen.History -> HistoryRepository.deleteHistoryItem("archive_${video.aid.takeIf { it > 0 } ?: video.id}", TokenManager.csrfCache.orEmpty())
            TvScreen.WatchLater -> WatchLaterRepository.remove(video.aid.takeIf { it > 0 } ?: video.id)
            TvScreen.Favorites -> FavoriteRepository.removeResource(route.folderId, video.aid.takeIf { it > 0 } ?: video.id)
            else -> Result.failure<Unit>(IllegalStateException(str(R.string.tv_error_list_remove_unsupported)))
        } }) {
            if (route.screen == TvScreen.History) recent.remove(TokenManager.midCache, video.bvid)
            removeFromCatalogAndFocus(video)
            feedback(str(R.string.tv_feedback_removed))
        }
    }

    /** 移除或移动成功后的本地收敛：从当前目录移除条目，焦点按相邻条目规则恢复。 */
    private fun removeFromCatalogAndFocus(video: VideoItem) {
        val catalog = mutableState.value.catalog
        val index = catalog.items.indexOfFirst { it.tvId() == video.tvId() }.coerceAtLeast(0)
        val remaining = catalog.items.filterNot { it.tvId() == video.tvId() }
        val next = index.coerceAtMost((remaining.size - 1).coerceAtLeast(0))
        mutableState.update { it.copy(catalog = catalog.copy(items = remaining, focusedId = remaining.getOrNull(next)?.tvId(),
            focusedIndex = next, resetVersion = catalog.resetVersion + 1), continuing = recent.items(TokenManager.midCache)) }
    }

    /** Only own folders and Watch Later can be sources for a move. */
    fun requestMoveToFavorite(video: VideoItem, copy: Boolean) {
        val route = state.value.route
        if ((route.screen != TvScreen.WatchLater && !route.editableFolder) || state.value.favoriteLoading) return
        val aid = video.aid.takeIf { it > 0 } ?: video.id
        if (aid <= 0) { feedback(str(R.string.tv_feedback_favorite_unsupported)); return }
        if (TokenManager.sessDataCache.isNullOrBlank()) { requestLogin("manage"); return }
        val mid = TokenManager.midCache
        if (mid == null) { feedback(str(R.string.tv_feedback_please_sign_in)); return }
        mutableState.update { it.copy(moveCopy = copy, moveAids = setOf(aid), moveTargets = null, favoriteLoading = true, notice = null) }
        viewModelScope.launch {
            val result = FavoriteRepository.getFavFolders(mid)
            if (mid != TokenManager.midCache || route.key != state.value.route.key || aid !in state.value.moveAids) return@launch
            result.fold(onSuccess = { all ->
                val folders = all.filter { it.id > 0 && it.id != route.folderId }
                if (folders.isEmpty()) {
                    mutableState.update { it.copy(favoriteLoading = false, moveAids = emptySet(), notice = str(R.string.tv_notice_no_favorite_folders)) }
                } else {
                    mutableState.update { it.copy(favoriteLoading = false, moveTargets = folders) }
                }
            }, onFailure = { error ->
                mutableState.update { it.copy(favoriteLoading = false, moveTargets = null, moveAids = emptySet(), notice = error.message ?: str(R.string.tv_error_favorite_folders_load)) }
                if (isAuthenticationFailure(error)) requestLogin("manage")
            })
        }
    }

    fun dismissMoveTargets() = mutableState.update { it.copy(moveTargets = null, moveAids = emptySet(), favoriteLoading = false) }

    fun chooseMoveTarget(mediaId: Long) {
        val pending = mutableState.value
        val aids = pending.moveAids
        val copy = pending.moveCopy
        val route = pending.route
        val mid = TokenManager.midCache ?: return
        if (aids.isEmpty() || pending.moveTargets?.none { it.id == mediaId } != false || mediaId == route.folderId) return
        if (route.screen != TvScreen.WatchLater && !route.editableFolder) return
        dismissMoveTargets()
        action("manage", {
            if (route.editableFolder) FavoriteRepository.copyOrMoveResources(route.folderId, mediaId, mid, aids, copy)
            else WatchLaterRepository.copyOrMoveToFavorite(mediaId, aids, copy)
        }) {
            if (copy) {
                feedback(str(R.string.tv_feedback_copied_to_favorites))
            } else {
                // Restore focus on the nearest remaining video after a successful move.
                mutableState.value.catalog.items.firstOrNull { (it.aid.takeIf { a -> a > 0 } ?: it.id) in aids }
                    ?.let { removeFromCatalogAndFocus(it) }
                feedback(str(R.string.tv_feedback_moved_to_favorites))
            }
        }
    }
    fun clearHistory() = action("manage", { HistoryRepository.clearHistory(TokenManager.csrfCache.orEmpty()) }) {
        recent.clear(TokenManager.midCache)
        mutableState.update { it.copy(catalog = it.catalog.copy(items = emptyList(), page = 1, hasMore = false), continuing = emptyList()) }
        feedback(str(R.string.tv_feedback_history_cleared))
    }
    fun toggleReduceMotion() { preferences.reduceMotion = !preferences.reduceMotion; mutableState.update { it.copy(reduceMotion = preferences.reduceMotion) } }
    fun toggleSimpleEffects() { preferences.simpleEffects = !preferences.simpleEffects; mutableState.update { it.copy(simpleEffects = preferences.simpleEffects) } }

    /** 动态取色：跟随系统壁纸与当前封面提取强调色；关闭回品牌粉。 */
    fun toggleDynamicColor() {
        preferences.dynamicColor = !preferences.dynamicColor
        mutableState.update { it.copy(dynamicColor = preferences.dynamicColor) }
    }
    private fun invalidateHomeTabs() {
        catalogs.keys.removeAll { it.startsWith("Home:") }
    }

    private val filteredFeeds = setOf(TvScreen.Home, TvScreen.Popular, TvScreen.Region)
    fun updateFilters(filters: TvContentFilters) {
        preferences.filters = filters
        invalidateHomeTabs()
        mutableState.update { it.copy(filters = filters) }
    }

    fun updateRegions(ids: List<Int>) {
        val regions = com.android.bilipai.tv.ui.normalizedRegions(ids)
        preferences.regions = regions
        invalidateHomeTabs()
        mutableState.update { it.copy(regions = regions) }
    }

    fun updatePlayback(options: TvPlaybackOptions) {
        preferences.playback = options
        mutableState.update { it.copy(playback = options) }
    }

    fun updateQuality(value: Int) { preferences.quality = value; mutableState.update { it.copy(quality = value) } }
    fun toggleAutoContinue() { preferences.autoContinue = !preferences.autoContinue; mutableState.update { it.copy(autoContinue = preferences.autoContinue) } }
    fun toggleDanmaku() { preferences.danmakuEnabled = !preferences.danmakuEnabled; mutableState.update { it.copy(danmakuEnabled = preferences.danmakuEnabled) } }
    fun togglePrivacy() {
        preferences.privacyMode = !preferences.privacyMode
        if (preferences.privacyMode) savedState.remove<String>("query")
        mutableState.update { it.copy(privacyMode = preferences.privacyMode) }
    }
    fun updateAppLanguage(tag: String) {
        preferences.appLanguage = tag
        mutableState.update { it.copy(appLanguage = tag) }
    }

    /** 弹幕档位更新：落偏好并热更新，播放中的覆盖层经 LaunchedEffect(settings) 立即生效。 */
    fun updateDanmakuSettings(settings: TvDanmakuSettings) {
        preferences.danmakuArea = settings.displayArea
        preferences.danmakuTextSize = settings.textSizeDp
        preferences.danmakuOpacity = settings.opacity
        preferences.danmakuSpeed = settings.speedScale
        mutableState.update { it.copy(danmakuSettings = settings) }
    }

    /** 详情页投币：走既有 action() 体系（busy/登录失效/路由校验），成功给品牌反馈。 */
    fun coin(count: Int, alsoLike: Boolean) {
        val info = mutableState.value.detail ?: return
        action("coin", { UserActionRepository.coin(info.aid, count, alsoLike) }) {
            if (alsoLike) mutableState.update { it.copy(liked = true) }
            feedback(str(R.string.tv_feedback_coined))
        }
    }

    /** 搜索筛选：仅搜索页生效，变更后重置分页重新搜索。 */
    fun switchSearchType(users: Boolean) {
        val current = mutableState.value
        if (current.route.screen != TvScreen.Search || current.catalog.searchUsers == users) return
        mutableState.update {
            it.copy(catalog = TvCatalogState(searchUsers = users, searchOrder = it.catalog.searchOrder,
                searchDuration = it.catalog.searchDuration, userOrder = it.catalog.userOrder,
                userSort = it.catalog.userSort, userType = it.catalog.userType))
        }
        loadCatalog(reset = true)
    }

    fun updateUserFilter(order: SearchUpOrder? = null, sort: SearchOrderSort? = null, type: SearchUserType? = null) {
        val current = state.value.catalog
        if (state.value.route.screen != TvScreen.Search || !current.searchUsers) return
        mutableState.update { it.copy(catalog = current.copy(userOrder = order ?: current.userOrder,
            userSort = sort ?: current.userSort, userType = type ?: current.userType, users = emptyList())) }
        loadCatalog(reset = true)
    }

    fun updateSearchFilter(order: SearchOrder? = null, duration: SearchDuration? = null) {
        if (mutableState.value.route.screen != TvScreen.Search) return
        mutableState.update {
            val catalog = it.catalog
            it.copy(catalog = catalog.copy(
                searchOrder = order ?: catalog.searchOrder,
                searchDuration = duration ?: catalog.searchDuration,
            ))
        }
        loadCatalog(reset = true)
    }

    /** Cancel pending suggestions as soon as the user edits the text. */
    private var suggestJob: Job? = null
    fun updateSearchOptions(options: TvSearchOptions) {
        preferences.searchOptions = options
        suggestJob?.cancel()
        mutableState.update { it.copy(searchOptions = options, suggest = emptyList(),
            trending = if (options.hot) it.trending else emptyList()) }
    }

    fun querySuggest(keyword: String) {
        suggestJob?.cancel()
        if (!state.value.searchOptions.suggestions) return
        val clean = keyword.trim()
        if (clean.isBlank()) { mutableState.update { it.copy(suggest = emptyList()) }; return }
        mutableState.update { it.copy(suggest = emptyList()) }
        suggestJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            val result = SearchRepository.getSuggest(clean).getOrNull().orEmpty()
                .map { tag -> tag.value.ifBlank { tag.term }.ifBlank { tag.name } }
                .filter { it.isNotBlank() }.distinct().take(8)
            mutableState.update { it.copy(suggest = result) }
        }
    }

    /** 历史类型筛选（与移动端 HistoryContentFilter 同值），变更后重置分页。 */
    fun updateHistoryFilter(filter: String) {
        if (mutableState.value.route.screen != TvScreen.History) return
        mutableState.update { it.copy(catalog = it.catalog.copy(historyFilter = filter)) }
        loadCatalog(reset = true)
    }

    /** 热门子分类（综合热门/排行榜/每周必看/入站必刷）：与移动端 PopularSubCategory 同语义。 */
    fun updatePopularFilter(filter: String) {
        if (state.value.catalog.homeTab != TV_POPULAR && state.value.route.screen != TvScreen.Popular) return
        if (mutableState.value.catalog.popularFilter == filter) return
        mutableState.update { it.copy(catalog = it.catalog.copy(popularFilter = filter, items = emptyList())) }
        loadCatalog(reset = true)
    }

    fun selectPeriod(number: Int) {
        val catalog = state.value.catalog
        if (catalog.popularFilter != "weekly" || catalog.periods.none { it.number == number }) return
        mutableState.update { it.copy(catalog = catalog.copy(weeklyNumber = number, items = emptyList())) }
        loadCatalog(reset = true)
    }

    fun selectSpaceOrder(order: String) {
        if (state.value.route.screen != TvScreen.Space || order !in listOf("pubdate", "click", "stow")) return
        mutableState.update { it.copy(catalog = it.catalog.copy(spaceOrder = order, items = emptyList())) }
        loadCatalog(reset = true)
    }

    fun switchWatchOrder() {
        if (state.value.route.screen != TvScreen.WatchLater) return
        mutableState.update { it.copy(catalog = it.catalog.copy(oldestFirst = !it.catalog.oldestFirst, items = emptyList())) }
        loadCatalog(reset = true)
    }

    fun selectHomeTab(tab: Int) {
        focusWarmup?.cancel()
        if (state.value.route.screen != TvScreen.Home) {
            // Restore the requested feed before loading so a switch never requests the wrong tab.
            val key = TvRoute().key
            val saved = catalogs[key] ?: TvCatalogState(regionTid = state.value.regions.first())
            if (saved.homeTab != tab) catalogs[key] = switchHomeCatalog(catalogs, saved, tab, state.value.regions.first())
            navigate(TvRoute(), root = true)
            if (tab == TV_CONTINUE) refreshContinueWatching()
            return
        }
        val current = state.value
        if (tab !in listOf(TV_RECOMMENDED, TV_POPULAR, TV_CONTINUE) && tab !in current.regions) return
        if (tab == current.catalog.homeTab) {
            refresh()
            return
        }
        contentJob?.cancel()
        revision++
        val next = switchHomeCatalog(catalogs, current.catalog, tab, current.regions.first())
        mutableState.update { it.copy(catalog = next) }
        if (tab == TV_CONTINUE) refreshContinueWatching()
        else if (next.page == 0) loadCatalog()
    }

    /** 收藏夹内排序（mtime/view/pubtime），变更后重置分页。 */
    fun updateFavoriteOrder(order: String) {
        if (mutableState.value.route.screen != TvScreen.Favorites) return
        mutableState.update { it.copy(catalog = it.catalog.copy(favoriteOrder = order)) }
        loadCatalog(reset = true)
    }

    /** 网格密度（乘在最小卡宽上的系数），全局记忆；长按 OK 缩放与设置页档位共用。 */
    fun updateGridDensity(scale: Float) {
        preferences.gridDensity = scale
        mutableState.update { it.copy(gridDensity = scale) }
    }
    fun clearLocalProgress() {
        playbackLoader.clear()
        continueJob?.cancel()
        recent.clear(TokenManager.midCache)
        preferences.clearLastParts()
        details.clear()
        catalogs.keys.removeAll { it.startsWith("History:") || it.startsWith("WatchLater:") }
        mutableState.update { it.copy(continuing = emptyList()) }
        feedback(str(R.string.tv_local_cleared))
    }

    fun clearImages() {
        viewModelScope.launch {
            try {
                val loader = coil3.SingletonImageLoader.get(getApplication<Application>())
                loader.memoryCache?.clear()
                withContext(Dispatchers.IO) { loader.diskCache?.clear() }
                feedback(str(R.string.tv_images_cleared))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                feedback(str(R.string.tv_cache_error))
            }
        }
    }

    fun deleteSearchHistory(word: String) {
        preferences.deleteSearchHistory(word)
        mutableState.update { it.copy(searchHistory = preferences.searchHistory) }
    }

    fun clearSearchHistory() { preferences.clearSearchHistory(); mutableState.update { it.copy(searchHistory = emptyList()) } }

    override fun onCleared() { continueJob?.cancel(); actionJob?.cancel(); qrJob?.cancel(); contentJob?.cancel(); accountJob?.cancel(); commentsJob?.cancel(); super.onCleared() }
}
