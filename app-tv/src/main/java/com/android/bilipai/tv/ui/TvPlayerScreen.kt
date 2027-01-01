@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import com.android.bilipai.tv.R
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.Size
import com.android.bilipai.tv.TvPlaybackOptions
import com.android.bilipai.tv.tvMediaTransport
import com.android.bilipai.tv.TvBufferWatch
import kotlinx.coroutines.launch
import com.android.bilipai.tv.TvStartupTiming
import com.android.bilipai.tv.tvLoadControl
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.focusGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.Icon
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.ui.PlayerView
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.bilipai.tv.ui.components.TvPlaybackProgress
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.data.model.response.Page
import com.android.bilipai.tv.TvRoute
import com.android.purebilibili.core.player.PlaybackFailureReason
import com.android.purebilibili.core.player.PlaybackStatus
import com.android.purebilibili.core.player.SharedPlaybackRequest
import com.android.purebilibili.core.player.SharedPlaybackSession
import com.android.purebilibili.core.player.SharedPlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChangedBy

internal enum class PlayerDialog { Settings, Quality, Speed, Episodes, Audio, Language, Subtitles, Danmaku, DanmakuSize, DanmakuArea, DanmakuOpacity, DanmakuSpeed }

@Composable
internal fun TvPlayerRoute(route: TvRoute, defaultQuality: Int, autoContinue: Boolean, danmakuEnabled: Boolean,
    loader: com.android.bilipai.tv.TvPlaybackLoader, privacyMode: Boolean, enteredMs: Long,
    nextRelated: suspend (String) -> VideoItem?, onPlayRelated: (SharedPlaybackState, VideoItem) -> Unit,
    sponsorOptions: com.android.bilipai.tv.TvSponsorOptions? = null,
    blockedDanmaku: String, playback: TvPlaybackOptions, onPlayback: (TvPlaybackOptions) -> Unit, onToggleDanmaku: () -> Unit,
    danmakuSettings: TvDanmakuSettings = TvDanmakuSettings(), onUpdateDanmakuSettings: (TvDanmakuSettings) -> Unit = {},
    onCheckpoint: (SharedPlaybackState) -> Unit, onBack: (SharedPlaybackState) -> Unit, onLogin: (SharedPlaybackState) -> Unit = {}) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val timing = remember { if (privacyMode) null else TvStartupTiming(enteredMs, android.os.SystemClock::elapsedRealtime) }
    val session = remember {
        SharedPlaybackSession(context, preferredVideoCodec = playback.codec.ifEmpty { "avc1" },
            mediaFactory = ::tvMediaTransport,
            loadControl = tvLoadControl(context),
            loadPlayback = { request, refresh ->
                timing?.requestStarted()
                loader.load(request, refresh).also { if (it.isSuccess) timing?.dataReady() }
            })
    }
    val playbackState = session.state.collectAsStateWithLifecycle()
    val state by playbackState
    var cid by remember { mutableLongStateOf(route.cid) }
    var quality by remember { mutableIntStateOf(defaultQuality) }
    var retry by remember { mutableIntStateOf(0) }
    var appliedRetry by remember { mutableIntStateOf(0) }
    var startPosition by remember { mutableStateOf(route.startPositionMs) }
    var audioQuality by remember { mutableIntStateOf(-1) }
    var audioLanguage by remember { mutableStateOf<String?>(null) }
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val subtitleHolder = remember(appContext) { TvSubtitleStateHolder(appContext) }
    val subtitles by subtitleHolder.state.collectAsStateWithLifecycle()
    var subtitleRetry by remember { mutableIntStateOf(0) }
    var subtitleInfoRetry by remember { mutableIntStateOf(0) }
    var playOnLoad by remember { mutableStateOf(!route.paused) }
    var controls by remember { mutableStateOf(route.paused || playback.showControls) }
    var pendingSeek by remember { mutableStateOf<Long?>(null) }
    var seekFocused by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<PlayerDialog?>(null) }
    var danmakuEntry by remember { mutableStateOf("toggle") }
    var lastInteraction by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    val danmakuFocus = remember { FocusRequester() }
    val speedFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    var menuEntry by remember { mutableStateOf("danmaku") }
    val episodesFocus = remember { FocusRequester() }
    var restoreFocus by remember { mutableStateOf<FocusRequester?>(null) }

    val latestCheckpoint by rememberUpdatedState(onCheckpoint)
    DisposableEffect(session, owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) {
            session.pause(); session.tick(); latestCheckpoint(session.state.value)
        } }
        val frames = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() {
                timing?.rendered()?.let { android.util.Log.i("BiliPaiTV.Startup", it) }
            }
        }
        owner.lifecycle.addObserver(observer)
        session.player.addListener(frames)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            session.player.removeListener(frames)
            session.close()
        }
    }
    LaunchedEffect(session) { session.setSpeed(route.speed) }
    LaunchedEffect(session, cid, quality, retry, audioQuality, audioLanguage) {
        val manualRetry = appliedRetry != retry
        appliedRetry = retry
        session.load(SharedPlaybackRequest(route.bvid, route.aid, cid, quality, startPosition, audioQuality, audioLanguage),
            playOnLoad && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), refresh = manualRetry)
        if (session.state.value.status == PlaybackStatus.Ready) timing?.prepared()
    }
    LaunchedEffect(session, cid, quality, retry, audioQuality, audioLanguage) {
        session.state.map { it.failure }.filterNotNull().distinctUntilChangedBy { it.episode }.collect { session.recover() }
    }
    // Keep auxiliary requests and the danmaku renderer out of the first frame's CPU/network budget.
    val showExtras = state.firstFrameRendered && state.status != PlaybackStatus.Failed && state.info != null
    LaunchedEffect(state.info?.bvid, state.info?.cid, subtitleInfoRetry, showExtras) {
        if (showExtras && (subtitles.cid != state.info?.cid || subtitleInfoRetry > 0)) {
            state.info?.let { subtitleHolder.loadMetadata(it.bvid, it.cid) }
        }
    }
    LaunchedEffect(subtitles.cid, subtitles.selected?.trackKey, subtitleRetry) { subtitleHolder.loadCues() }
    LaunchedEffect(session, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val watch = TvBufferWatch()
            launch {
                while (isActive) {
                    delay(30_000)
                    if (!privacyMode) session.reportProgress()
                }
            }
            var ticks = 0
            while (isActive) {
                session.tick()
                if (++ticks % 10 == 0) session.persistPosition()
                val snapshot = session.state.value
                val waiting = snapshot.status == PlaybackStatus.Ready && snapshot.buffering && session.player.playWhenReady
                if (watch.stalled(android.os.SystemClock.elapsedRealtime(), waiting, snapshot.positionMs, snapshot.bufferedPositionMs)) {
                    if (!privacyMode) android.util.Log.w("BiliPaiTV.Playback",
                        "buffer timeout, aheadMs=${snapshot.bufferedPositionMs - snapshot.positionMs}, quality=${snapshot.actualQuality}")
                    session.onBufferTimeout()
                }
                delay(500)
            }
        }
    }
    var upcoming by remember(cid, state.status) { mutableStateOf<VideoItem?>(null) }
    var countdown by remember { mutableIntStateOf(8) }
    var cancelled by remember(cid, state.status) { mutableStateOf(false) }
    LaunchedEffect(state.status, autoContinue, cancelled) {
        if (state.status != PlaybackStatus.Ended || cancelled || dialog != null) return@LaunchedEffect
        val pages = state.info?.pages.orEmpty()
        val currentIndex = pages.indexOfFirst { it.cid == state.info?.cid }
        val next = if (currentIndex >= 0) pages.getOrNull(currentIndex + 1) else null
        if (autoContinue && next != null) {
            latestCheckpoint(state)
            startPosition = 0; cid = next.cid; playOnLoad = true
        } else {
            controls = true
            if (next != null || !playback.autoRelated || cancelled) return@LaunchedEffect
            val bvid = state.info?.bvid?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
            val candidate = nextRelated(bvid) ?: return@LaunchedEffect
            if (cancelled || dialog != null) return@LaunchedEffect
            upcoming = candidate
            for (seconds in 8 downTo 1) {
                countdown = seconds
                delay(1_000)
                if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                    session.state.value.status != PlaybackStatus.Ended) {
                    upcoming = null
                    return@LaunchedEffect
                }
            }
            onPlayRelated(session.state.value, candidate)
        }
    }
    val activeCid = state.info?.cid ?: cid
    // SharedPlaybackSession temporarily clears info when switching parts. Keep the
    // episode button mounted while the new part loads so it can retain D-pad focus.
    var lastPages by remember(route.bvid, route.aid) { mutableStateOf(emptyList<Page>()) }
    val currentPages = state.info?.pages
    if (currentPages != null) SideEffect { lastPages = currentPages }
    val pages = currentPages ?: lastPages
    val seekEnabled = state.canSeek && state.durationMs > 0
    LaunchedEffect(cid, seekEnabled) {
        if (!seekEnabled && pendingSeek != null) {
            pendingSeek = null
            restoreFocus = playFocus
        }
    }
    LaunchedEffect(state.status) {
        if (state.status == PlaybackStatus.Failed) { controls = false; pendingSeek = null; dialog = null }
    }
    LaunchedEffect(controls, pendingSeek != null, dialog, state.status == PlaybackStatus.Failed) {
        if (dialog != null || state.status == PlaybackStatus.Failed) return@LaunchedEffect
        if (controls) {
            val target = restoreFocus
            when {
                pendingSeek != null && seekEnabled -> seekFocus.requestFocus()
                target === episodesFocus && pages.size <= 1 -> playFocus.requestFocus()
                else -> if (target?.requestFocus() != true) playFocus.requestFocus()
            }
            restoreFocus = null
        } else rootFocus.requestFocus()
    }
    LaunchedEffect(controls, lastInteraction, dialog, pendingSeek, state.playing) {
        if (controls && dialog == null && pendingSeek == null && state.playing) {
            delay(8_000); controls = false
        }
    }

    val sponsor = rememberTvSponsor(sponsorOptions, state, session, activeCid, dialog != null || pendingSeek != null)
    val skipPrompt = sponsor.prompt?.takeIf { !controls }
    fun leavePlayer() { session.pause(); session.tick(); onBack(session.state.value) }
    fun interact() { lastInteraction = android.os.SystemClock.elapsedRealtime() }
    fun closePanel() { interact(); dialog = null }
    fun previousPanel() {
        interact()
        dialog = playerPanelParent(dialog, restoreFocus === settingsFocus)
    }
    fun openPanel(panel: PlayerDialog, focus: FocusRequester) {
        if (state.status == PlaybackStatus.Ended) { cancelled = true; upcoming = null }
        interact()
        controls = true
        restoreFocus = focus
        dialog = panel
    }
    fun back() {
        if (skipPrompt != null) { sponsor.dismiss(); return }
        if (upcoming != null) { cancelled = true; upcoming = null; return }
        if (state.status == PlaybackStatus.Ended) cancelled = true
        when (resolveTvPlayerBack(dialog != null, pendingSeek != null, controls)) {
            TvPlayerBackAction.CloseDialog -> previousPanel()
            TvPlayerBackAction.CancelSeek -> { restoreFocus = seekFocus; pendingSeek = null; interact() }
            TvPlayerBackAction.HideControls -> controls = false
            TvPlayerBackAction.LeavePlayer -> leavePlayer()
        }
    }
    BackHandler(onBack = { back() })

    Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(rootFocus)
        .onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            val code = key.keyCode
            if (key.action == KeyEvent.ACTION_DOWN) {
                interact()
                if (state.status == PlaybackStatus.Ended && code != KeyEvent.KEYCODE_BACK) {
                    cancelled = true
                    upcoming = null
                }
            }
            if (state.status == PlaybackStatus.Failed) return@onPreviewKeyEvent false
            when {
                code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (key.action == KeyEvent.ACTION_UP) when (code) {
                        KeyEvent.KEYCODE_MEDIA_PLAY -> if (state.status == PlaybackStatus.Ended) session.replay() else session.player.play()
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> session.pause()
                        else -> if (state.status == PlaybackStatus.Ended) session.replay() else session.togglePlayPause()
                    }
                    true
                }
                code == KeyEvent.KEYCODE_MENU -> {
                    if (key.action == KeyEvent.ACTION_UP && pendingSeek == null) {
                        openPanel(PlayerDialog.Settings, settingsFocus)
                    }
                    true
                }
                code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == KeyEvent.KEYCODE_MEDIA_REWIND ||
                    code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val mediaKey = code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == KeyEvent.KEYCODE_MEDIA_REWIND
                    if (dialog != null || !seekEnabled || !mediaKey && controls && !seekFocused && pendingSeek == null) false
                    else {
                        if (key.action == KeyEvent.ACTION_DOWN) {
                            pendingSeek = tvSeekTarget(pendingSeek ?: state.positionMs,
                                if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MEDIA_REWIND) -10_000 else 10_000, state.durationMs)
                            controls = true
                        }
                        true
                    }
                }
                isTvConfirmKey(code) -> {
                    when {
                        dialog != null -> false
                        pendingSeek != null -> {
                            if (key.action == KeyEvent.ACTION_UP) {
                                pendingSeek?.let { sponsor.onUserSeek(it); session.seekTo(it); session.tick() }
                                restoreFocus = seekFocus; pendingSeek = null; interact()
                            }
                            true
                        }
                        skipPrompt != null -> {
                            if (key.action == KeyEvent.ACTION_UP) sponsor.skip()
                            true
                        }
                        !controls -> { if (key.action == KeyEvent.ACTION_UP) { session.togglePlayPause(); controls = true }; true }
                        else -> false
                    }
                }
                code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN -> {
                    when {
                        pendingSeek != null && dialog == null -> true
                        !controls && dialog == null -> { if (key.action == KeyEvent.ACTION_DOWN) controls = true; true }
                        else -> false
                    }
                }
                else -> false
            }
        }.focusable().testTag("tv-player")) {
        AndroidView(factory = { viewContext -> PlayerView(viewContext).apply {
            player = session.player; useController = false; isFocusable = false
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            keepScreenOn = true
        } }, update = { it.player = session.player; it.keepScreenOn = state.playing }, modifier = Modifier.fillMaxSize())
        if (danmakuEnabled && showExtras) {
            TvDanmakuOverlay(blocked = blockedDanmaku, options = playback, session = session, state = state, cid = activeCid, settings = danmakuSettings.copy(spacing = playback.dmSpacing), modifier = Modifier.fillMaxSize())
        }
        val sponsorMessage = skipPrompt?.let { stringResource(R.string.tv_sponsor_prompt, it.categoryName) }
            ?: sponsor.notice
        if (sponsorMessage != null && upcoming == null && pendingSeek == null) {
            Text(sponsorMessage, modifier = Modifier.align(Alignment.TopStart).padding(24.dp)
                .background(TvMediaColors.PanelStrong, TvUiTokens.shape(ContainerLevel.Card)).padding(16.dp),
                color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
        upcoming?.let { candidate ->
            Text(stringResource(R.string.tv_next_related, countdown, candidate.title),
                modifier = Modifier.align(Alignment.TopCenter).padding(24.dp)
                    .background(TvMediaColors.PanelStrong, TvUiTokens.shape(ContainerLevel.Card)).padding(16.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (playback.miniProgress && !controls && state.durationMs > 0 && state.status != PlaybackStatus.Failed) {
            val color = MaterialTheme.colorScheme.primary
            Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)) {
                val fraction = (playbackState.value.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
                drawRect(Color.White.copy(alpha = 0.2f))
                drawRect(color, size = Size(size.width * fraction, size.height))
                drawSponsorMarkers(sponsor.markers, state.durationMs, size.height)
            }
        }
        if (controls && dialog == null && pendingSeek == null && state.status != PlaybackStatus.Failed &&
            sponsorMessage == null && upcoming == null) {
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(TvMediaColors.Deep.copy(alpha = .92f), Color.Transparent)))
                .padding(start = 32.dp, end = if (playback.clock) 144.dp else 32.dp, top = 20.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.info?.title ?: route.label, color = Color.White,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                val part = if (pages.size > 1) pages.firstOrNull { it.cid == activeCid } else null
                val byline = listOfNotNull(state.info?.owner?.name?.takeIf { it.isNotBlank() },
                    part?.let { "P${it.page}   ${it.part}" }).joinToString("    ·    ")
                if (byline.isNotEmpty()) Text(byline, style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = .85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (playback.clock) {
            AndroidView(factory = { ctx -> android.widget.TextClock(ctx).apply {
                format12Hour = "h:mm a"
                format24Hour = "HH:mm"
                setTextColor(android.graphics.Color.WHITE)
                setShadowLayer(5f, 0f, 2f, android.graphics.Color.BLACK)
            } }, modifier = Modifier.align(Alignment.TopEnd).padding(20.dp))
        }
        if (playback.seekPreview) {
            TvSeekPreview(state.info?.bvid.orEmpty(), activeCid, pendingSeek, state.durationMs,
                Modifier.align(Alignment.TopCenter).padding(top = 16.dp))
        }
        // A pointer has its own activation surface; the native video view never owns D-pad focus.
        if (!controls && state.status != PlaybackStatus.Failed) Box(Modifier.fillMaxSize().clickable { interact(); controls = true })
        if (showExtras && subtitles.cid == activeCid) TvSubtitleOverlay(session, subtitles.cues, controls && dialog == null)
        if (state.status == PlaybackStatus.Loading || state.status == PlaybackStatus.Recovering || state.buffering) {
            Text(state.recoveryStage ?: stringResource(if (state.status == PlaybackStatus.Recovering) R.string.tv_player_recovering else R.string.tv_loading), modifier = Modifier.align(Alignment.Center).background(TvMediaColors.Panel, TvUiTokens.shape(ContainerLevel.Card)).padding(20.dp))
        }
        if (state.status == PlaybackStatus.Failed) {
            val retryFocus = remember { FocusRequester() }
            LaunchedEffect(retryFocus, state.error) { retryFocus.requestFocus() }
            Column(Modifier.align(Alignment.Center).background(TvMediaColors.PanelStrong, TvUiTokens.shape(ContainerLevel.Card)).padding(28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(state.error ?: stringResource(R.string.tv_player_failed))
                if (state.failure?.reason == PlaybackFailureReason.Authentication) TvAppButton({
                    val checkpoint = session.state.value.copy(playing = session.requestedPlaying, speed = session.player.playbackParameters.speed)
                    session.pause(); onLogin(checkpoint)
                }) { Text(stringResource(R.string.tv_action_rescan_login)) }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvAppButton(onClick = { startPosition = state.positionMs.takeIf { state.durationMs > 0 }; retry++ }, modifier = Modifier.focusRequester(retryFocus)) { Text(stringResource(R.string.tv_action_retry)) }
                    TvAppButton(onClick = { startPosition = state.positionMs.takeIf { state.durationMs > 0 }; quality = 32; retry++ }) { Text(stringResource(R.string.tv_action_retry_480p)) }
                    TvAppButton(onClick = { leavePlayer() }) { Text(stringResource(R.string.tv_action_back_detail)) }
                }
            }
        }
        TvVisibility(controls && state.status != PlaybackStatus.Failed, Modifier.align(Alignment.BottomCenter)) {
            Column(Modifier.fillMaxWidth().alpha(if (dialog == null) 1f else 0f)
                .background(Brush.verticalGradient(0f to Color.Transparent, .22f to Color.Black.copy(alpha = .72f),
                    1f to TvMediaColors.Deep.copy(alpha = .98f)))
                .verticalScroll(rememberScrollState()).padding(start = 28.dp, end = 28.dp, top = 44.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                subtitles.error?.let {
                    Text(stringResource(R.string.tv_subtitle_error_video_ok_format, it),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TvPlaybackProgress(
                    positionMsProvider = { playbackState.value.positionMs },
                    bufferedPositionMsProvider = { playbackState.value.bufferedPositionMs },
                    durationMs = state.durationMs,
                    previewPositionMs = pendingSeek,
                    markers = sponsor.markers,
                    canSeek = seekEnabled,
                    onStartPreview = { pendingSeek = state.positionMs; interact() },
                    modifier = Modifier.fillMaxWidth().focusRequester(seekFocus)
                        .focusProperties { canFocus = controls && seekEnabled; down = playFocus }
                        .onFocusChanged { seekFocused = it.isFocused },
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup().padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvAppButton(onClick = {
                        interact()
                        if (state.status == PlaybackStatus.Ended) session.replay() else session.togglePlayPause()
                    }, modifier = Modifier.focusRequester(playFocus).testTag("tv-play-pause")) {
                        Icon(if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
                        Text(stringResource(when {
                            state.status == PlaybackStatus.Ended -> R.string.tv_action_replay
                            state.playing -> R.string.tv_action_pause
                            else -> R.string.tv_action_play
                        }))
                    }
                    sponsor.prompt?.let { segment ->
                        TvAppButton({ sponsor.skip(); playFocus.requestFocus() }) {
                            Text(stringResource(R.string.tv_sponsor_button, segment.categoryName))
                        }
                    }
                    if (pages.size > 1) TvAppButton({ openPanel(PlayerDialog.Episodes, episodesFocus) },
                        Modifier.focusRequester(episodesFocus).testTag("tv-player-episodes")) {
                        Text(stringResource(R.string.tv_section_episodes))
                    }
                    TvAppButton({ openPanel(PlayerDialog.Quality, qualityFocus) },
                        Modifier.focusRequester(qualityFocus).testTag("tv-player-quality"), enabled = state.qualities.isNotEmpty()) {
                        Text(stringResource(R.string.tv_quality_button_format,
                            state.qualities.firstOrNull { it.first == state.actualQuality }?.second ?: stringResource(R.string.tv_quality_auto)))
                    }
                    TvAppButton({ openPanel(PlayerDialog.Speed, speedFocus) },
                        Modifier.focusRequester(speedFocus).testTag("tv-player-speed")) {
                        Text(stringResource(R.string.tv_speed_button_format, session.player.playbackParameters.speed.toString()))
                    }
                    TvAppButton({ openPanel(PlayerDialog.Danmaku, danmakuFocus) }, Modifier.focusRequester(danmakuFocus)) {
                        Text(stringResource(R.string.tv_danmaku_settings_title))
                    }
                    TvAppButton({ openPanel(PlayerDialog.Settings, settingsFocus) },
                        Modifier.focusRequester(settingsFocus).testTag("tv-player-settings")) {
                        Text(stringResource(R.string.tv_player_settings))
                    }
                }
            }
        }
    }
    when (dialog) {
        PlayerDialog.Settings -> {
            val on = stringResource(R.string.tv_state_on)
            val off = stringResource(R.string.tv_state_off)
            val items = listOfNotNull(
                "danmaku" to stringResource(R.string.tv_settings_danmaku_format, if (danmakuEnabled) on else off),
                "subtitles" to stringResource(R.string.tv_subtitles_button_format, subtitles.selected?.lanDoc ?: off),
                if (state.audioOptions.isEmpty()) null else "audio" to stringResource(R.string.tv_audio_button_format,
                    state.audioOptions.firstOrNull { it.id == state.audioQuality }?.label ?: stringResource(R.string.tv_audio_default)),
                if (state.audioLanguages.isEmpty()) null else "language" to stringResource(R.string.tv_language_button_format,
                    state.audioLanguages.firstOrNull { it.first == state.audioLanguage }?.second ?: stringResource(R.string.tv_language_original)),
                "preview" to (stringResource(R.string.tv_seek_preview) + "   " + if (playback.seekPreview) on else off),
                "mini" to (stringResource(R.string.tv_mini_progress) + "   " + if (playback.miniProgress) on else off),
                "clock" to (stringResource(R.string.tv_clock) + "   " + if (playback.clock) on else off),
                "related" to (stringResource(R.string.tv_auto_related) + "   " + if (playback.autoRelated) on else off),
                "leave" to stringResource(R.string.tv_action_back_detail),
            )
            TvPlayerPanel(stringResource(R.string.tv_player_settings), items, onDismiss = ::closePanel,
                initialValue = menuEntry, onChoose = { id ->
                    menuEntry = id
                    when (id) {
                        "danmaku" -> dialog = PlayerDialog.Danmaku
                        "subtitles" -> dialog = PlayerDialog.Subtitles
                        "audio" -> dialog = PlayerDialog.Audio
                        "language" -> dialog = PlayerDialog.Language
                        "preview" -> onPlayback(playback.copy(seekPreview = !playback.seekPreview))
                        "mini" -> onPlayback(playback.copy(miniProgress = !playback.miniProgress))
                        "clock" -> onPlayback(playback.copy(clock = !playback.clock))
                        "related" -> onPlayback(playback.copy(autoRelated = !playback.autoRelated))
                        "leave" -> leavePlayer()
                    }
                })
        }
        PlayerDialog.Quality -> TvPlayerPanel(stringResource(R.string.tv_dialog_quality), state.qualities, onDismiss = ::previousPanel, onChoose = {
            closePanel()
            latestCheckpoint(state)
            startPosition = state.positionMs; playOnLoad = session.requestedPlaying; quality = it
        }, selectedValue = state.actualQuality)
        PlayerDialog.Speed -> TvPlayerPanel(stringResource(R.string.tv_dialog_speed), TvPlaybackOptions.speeds.map { it to "${it}x" },
            onDismiss = ::previousPanel, onChoose = { closePanel(); session.setSpeed(it) },
            selectedValue = session.player.playbackParameters.speed)
        PlayerDialog.Episodes -> TvPlayerPanel(stringResource(R.string.tv_section_episodes), pages.map { it.cid to "P${it.page} · ${it.part}" },
            onDismiss = ::previousPanel, onChoose = {
                closePanel()
                latestCheckpoint(state)
                cid = it; startPosition = null; playOnLoad = true
            }, selectedValue = state.info?.cid)
        PlayerDialog.Audio -> TvPlayerPanel(stringResource(R.string.tv_dialog_audio_format), state.audioOptions.map { it.id to it.label },
            onDismiss = ::previousPanel, onChoose = {
                closePanel()
                latestCheckpoint(state); startPosition = state.positionMs; playOnLoad = session.requestedPlaying; audioQuality = it
            }, selectedValue = state.audioQuality)
        PlayerDialog.Language -> TvPlayerPanel(stringResource(R.string.tv_dialog_audio_language), listOf("" to stringResource(R.string.tv_language_original)) + state.audioLanguages,
            onDismiss = ::previousPanel, onChoose = {
                closePanel()
                latestCheckpoint(state); startPosition = state.positionMs; playOnLoad = session.requestedPlaying; audioLanguage = it.takeIf { it.isNotBlank() }
            }, selectedValue = state.audioLanguage.orEmpty())
        PlayerDialog.Subtitles -> TvPlayerPanel(stringResource(R.string.tv_dialog_subtitles), listOf("" to stringResource(R.string.tv_state_off)) + subtitles.tracks.map { it.trackKey to it.lanDoc } +
            (if (subtitles.error != null) listOf("retry" to stringResource(R.string.tv_action_retry_subtitles)) else emptyList()),
            onDismiss = ::previousPanel, onChoose = {
                closePanel()
                if (it == "retry") { if (subtitles.selected == null) subtitleInfoRetry++ else subtitleRetry++ }
                else subtitleHolder.select(it)
            }, selectedValue = subtitles.selected?.trackKey.orEmpty())
        // 弹幕设置：父弹窗列四个维度，子弹窗选档后回到父弹窗（BV 式父子衔接，关闭恢复触发按钮）。
        PlayerDialog.Danmaku -> TvPlayerPanel(stringResource(R.string.tv_danmaku_settings_title), listOf(
            "toggle" to stringResource(R.string.tv_settings_danmaku_format,
                stringResource(if (danmakuEnabled) R.string.tv_state_on else R.string.tv_state_off)),
            "size" to stringResource(R.string.tv_danmaku_size_option_format, tvDanmakuSizeLabel(danmakuSettings.textSizeDp)),
            "area" to stringResource(R.string.tv_danmaku_area_option_format, tvDanmakuAreaLabel(danmakuSettings.displayArea)),
            "opacity" to stringResource(R.string.tv_danmaku_opacity_option_format, tvDanmakuOpacityLabel(danmakuSettings.opacity)),
            "speed" to stringResource(R.string.tv_danmaku_speed_option_format, tvDanmakuSpeedLabel(danmakuSettings.speedScale)),
        ), onDismiss = ::previousPanel, initialValue = danmakuEntry, onChoose = { key ->
            danmakuEntry = key
            dialog = when (key) {
                "toggle" -> { onToggleDanmaku(); PlayerDialog.Danmaku }
                "size" -> PlayerDialog.DanmakuSize
                "area" -> PlayerDialog.DanmakuArea
                "opacity" -> PlayerDialog.DanmakuOpacity
                else -> PlayerDialog.DanmakuSpeed
            }
        })
        PlayerDialog.DanmakuSize -> TvPlayerPanel(stringResource(R.string.tv_dialog_danmaku_size), TvDanmakuSettings.TEXT_SIZE_OPTIONS.map { it to tvDanmakuSizeLabel(it) },
            onDismiss = ::previousPanel, onChoose = {
                onUpdateDanmakuSettings(danmakuSettings.copy(textSizeDp = it)); dialog = PlayerDialog.Danmaku
            }, selectedValue = danmakuSettings.textSizeDp)
        PlayerDialog.DanmakuArea -> TvPlayerPanel(stringResource(R.string.tv_dialog_danmaku_area), TvDanmakuSettings.AREA_OPTIONS.map { it to tvDanmakuAreaLabel(it) },
            onDismiss = ::previousPanel, onChoose = {
                onUpdateDanmakuSettings(danmakuSettings.copy(displayArea = it)); dialog = PlayerDialog.Danmaku
            }, selectedValue = danmakuSettings.displayArea)
        PlayerDialog.DanmakuOpacity -> TvPlayerPanel(stringResource(R.string.tv_dialog_danmaku_opacity), TvDanmakuSettings.OPACITY_OPTIONS.map { it to tvDanmakuOpacityLabel(it) },
            onDismiss = ::previousPanel, onChoose = {
                onUpdateDanmakuSettings(danmakuSettings.copy(opacity = it)); dialog = PlayerDialog.Danmaku
            }, selectedValue = danmakuSettings.opacity)
        PlayerDialog.DanmakuSpeed -> TvPlayerPanel(stringResource(R.string.tv_dialog_danmaku_speed), TvDanmakuSettings.SPEED_OPTIONS.map { it to tvDanmakuSpeedLabel(it) },
            onDismiss = ::previousPanel, onChoose = {
                onUpdateDanmakuSettings(danmakuSettings.copy(speedScale = it)); dialog = PlayerDialog.Danmaku
            }, selectedValue = danmakuSettings.speedScale)
        null -> Unit
    }
}
