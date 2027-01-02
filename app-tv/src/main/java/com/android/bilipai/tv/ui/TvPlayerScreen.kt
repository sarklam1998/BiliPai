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
import com.android.bilipai.tv.TvLoadStage
import com.android.bilipai.tv.TvInteraction
import com.android.purebilibili.data.model.response.ViewInfo
import kotlinx.coroutines.flow.MutableStateFlow
import com.android.bilipai.tv.TvMediaMeter
import com.android.bilipai.tv.tvMediaTransport
import com.android.bilipai.tv.TvBufferWatch
import com.android.bilipai.tv.TvRebufferWindow
import kotlinx.coroutines.launch
import com.android.bilipai.tv.TvStartupTiming
import com.android.bilipai.tv.tvLoadControl
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.Icon
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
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

@Composable
internal fun TvPlayerRoute(route: TvRoute, defaultQuality: Int, autoContinue: Boolean, danmakuEnabled: Boolean,
    loader: com.android.bilipai.tv.TvPlaybackLoader, toggleAutoContinue: () -> Unit, privacyMode: Boolean, enteredMs: Long,
    nextRelated: suspend (String) -> VideoItem?, onPlayRelated: (SharedPlaybackState, VideoItem) -> Unit,
    sponsorOptions: com.android.bilipai.tv.TvSponsorOptions? = null,
    blockedDanmaku: String, playback: TvPlaybackOptions, onPlayback: (TvPlaybackOptions) -> Unit, onToggleDanmaku: () -> Unit,
    danmakuSettings: TvDanmakuSettings = TvDanmakuSettings(), onUpdateDanmakuSettings: (TvDanmakuSettings) -> Unit = {},
    liked: Boolean?, prepareActions: (ViewInfo) -> Unit,
    onAction: (SharedPlaybackState, TvInteraction) -> Unit,
    onDetail: (SharedPlaybackState) -> Unit,
    onCheckpoint: (SharedPlaybackState) -> Unit, onBack: (SharedPlaybackState) -> Unit, onLogin: (SharedPlaybackState) -> Unit = {}) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val timing = remember { if (privacyMode) null else TvStartupTiming(enteredMs, android.os.SystemClock::elapsedRealtime) }
    val stage = remember { MutableStateFlow(TvLoadStage.Detail) }
    val meter = remember { TvMediaMeter() }
    val session = remember {
        SharedPlaybackSession(context, preferHardware = true, preferredVideoCodec = "hev1",
            mediaFactory = { tvMediaTransport(it, meter) },
            loadControl = tvLoadControl(context),
            // BiliPai mobile defaults to continuous progressive audio + video, even with a SegmentBase.
            useDashSegments = false,
            loadPlayback = { request, refresh ->
                timing?.requestStarted()
                loader.load(request, refresh) { stage.value = it }.also { if (it.isSuccess) timing?.dataReady() }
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
    var controls by remember { mutableStateOf(route.paused) }
    var pendingSeek by remember { mutableStateOf<Long?>(null) }
    var seekFocused by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<PlayerDialog?>(null) }
    var loop by remember { mutableStateOf(false) }
    var lastInteraction by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    val danmakuFocus = remember { FocusRequester() }
    val speedFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val interactionFocus = remember { FocusRequester() }
    val episodesFocus = remember { FocusRequester() }
    var restoreFocus by remember { mutableStateOf<FocusRequester?>(null) }

    val latestCheckpoint by rememberUpdatedState(onCheckpoint)
    val rebuffer = remember(session) { TvRebufferWindow() }
    DisposableEffect(session, owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) {
            session.pause(); session.tick(); latestCheckpoint(session.state.value)
        } }
        val frames = object : androidx.media3.common.Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int,
            ) {
                rebuffer.reset()
            }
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
    LaunchedEffect(session, cid, quality, retry, audioQuality, audioLanguage, playback.codec) {
        val manualRetry = appliedRetry != retry
        appliedRetry = retry
        if (manualRetry && session.state.value.info == null) loader.invalidateDetail(route.bvid, route.aid, cid)
        session.load(SharedPlaybackRequest(route.bvid, route.aid, cid, quality, startPosition, audioQuality, audioLanguage, playback.codec.takeIf { it.isNotBlank() }),
            playOnLoad && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), refresh = manualRetry)
        if (session.state.value.status == PlaybackStatus.Ready) timing?.prepared()
    }
    LaunchedEffect(session, cid, quality, retry, audioQuality, audioLanguage, playback.codec) {
        session.state.map { it.failure }.filterNotNull().distinctUntilChangedBy { it.episode }.collect {
            // Metadata has its own retry budget. CDN and decoder recovery require a resolved video.
            if (session.state.value.info != null) session.recover()
        }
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
            rebuffer.reset()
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
                val now = android.os.SystemClock.elapsedRealtime()
                meter.sample(now, session.player.isLoading)
                val repeated = rebuffer.sample(now, snapshot.playing, waiting,
                    snapshot.status == PlaybackStatus.Ready && snapshot.firstFrameRendered && session.player.playWhenReady)
                if (watch.stalled(now, waiting, snapshot.positionMs, snapshot.bufferedPositionMs)) {
                    if (!privacyMode) android.util.Log.w("BiliPaiTV.Playback",
                        "buffer timeout, aheadMs=${snapshot.bufferedPositionMs - snapshot.positionMs}, quality=${snapshot.actualQuality}")
                    session.onBufferTimeout()
                } else if (repeated) {
                    session.onBufferTimeout(onlySwitchCdn = true)
                }
                delay(500)
            }
        }
    }
    var upcoming by remember(cid, state.status) { mutableStateOf<VideoItem?>(null) }
    var countdown by remember { mutableIntStateOf(8) }
    var cancelled by remember(cid, state.status) { mutableStateOf(false) }
    LaunchedEffect(loop) {
        session.player.repeatMode = if (loop) androidx.media3.common.Player.REPEAT_MODE_ONE else androidx.media3.common.Player.REPEAT_MODE_OFF
    }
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
    var touchSeek by remember(activeCid) { mutableStateOf<Long?>(null) }
    val previewMs = touchSeek ?: pendingSeek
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
    LaunchedEffect(controls, lastInteraction, dialog, previewMs != null, state.playing) {
        if (controls && dialog == null && previewMs == null && state.playing) {
            delay(8_000); controls = false
        }
    }

    val sponsor = rememberTvSponsor(sponsorOptions, state, session, activeCid, dialog != null || previewMs != null)
    val skipPrompt = sponsor.prompt?.takeIf { !controls }
    fun showDetail() { session.pause(); session.tick(); onDetail(session.state.value) }
    fun leavePlayer() { session.pause(); session.tick(); onBack(session.state.value) }
    fun interact() { lastInteraction = android.os.SystemClock.elapsedRealtime() }
    fun touchInteraction() {
        interact()
        if (state.status == PlaybackStatus.Ended) { cancelled = true; upcoming = null }
    }
    fun commitSeek(position: Long) {
        val current = session.state.value
        if (!current.canSeek || current.durationMs <= 0 || (current.status != PlaybackStatus.Ready && current.status != PlaybackStatus.Ended)) return
        val target = position.coerceIn(0, current.durationMs)
        sponsor.onUserSeek(target)
        session.seekTo(target)
        session.tick()
        pendingSeek = null
        touchSeek = null
        touchInteraction()
    }
    fun closePanel() { interact(); dialog = null }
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
            TvPlayerBackAction.CloseDialog -> closePanel()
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
                                playback.seekStepMs(code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD), state.durationMs)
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
                                restoreFocus = seekFocus
                                pendingSeek?.let(::commitSeek)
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
        } }, update = {
            it.player = session.player
            it.keepScreenOn = state.playing || (session.player.playWhenReady && state.buffering)
            it.resizeMode = when (playback.aspect) {
                1 -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                2 -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        }, modifier = Modifier.fillMaxSize())
        if (danmakuEnabled && showExtras) {
            TvDanmakuOverlay(blocked = blockedDanmaku, options = playback, session = session, state = state, cid = activeCid, settings = danmakuSettings.copy(spacing = playback.dmSpacing), modifier = Modifier.fillMaxSize())
        }
        TvVideoTouchLayer(
            enabled = state.status != PlaybackStatus.Failed && dialog == null,
            mediaKey = activeCid, seekable = seekEnabled, durationMs = state.durationMs,
            position = { session.player.currentPosition }, previewMs = touchSeek,
            preview = { touchSeek = it }, commit = ::commitSeek, interact = ::touchInteraction,
            tap = {
                touchInteraction()
                if (pendingSeek != null) pendingSeek = null else controls = !controls
            },
            doubleTap = {
                touchInteraction()
                pendingSeek = null
                if (state.status == PlaybackStatus.Ready || state.status == PlaybackStatus.Ended) {
                    session.togglePlayPause()
                    controls = !session.requestedPlaying
                }
            },
        )
        val sponsorMessage = skipPrompt?.let { stringResource(R.string.tv_sponsor_prompt, it.categoryName) }
            ?: sponsor.notice
        if (sponsorMessage != null && upcoming == null && previewMs == null) {
            Text(sponsorMessage, modifier = Modifier.align(Alignment.TopStart).padding(24.dp)
                .tvTouch(enabled = skipPrompt != null) { sponsor.skip() }
                .background(TvMediaColors.PanelStrong, TvUiTokens.shape(ContainerLevel.Card)).padding(16.dp),
                color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
        upcoming?.let { candidate ->
            Text(stringResource(R.string.tv_next_related, countdown, candidate.title),
                modifier = Modifier.align(Alignment.TopCenter).padding(24.dp)
                    .tvTouch { cancelled = true; upcoming = null }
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
        val touchBack = usingTvTouch() && dialog == null && previewMs == null &&
            (controls || state.status == PlaybackStatus.Failed) && upcoming == null && sponsorMessage == null
        if (controls && dialog == null && previewMs == null && state.status != PlaybackStatus.Failed &&
            sponsorMessage == null && upcoming == null) {
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(TvMediaColors.Deep.copy(alpha = .92f), Color.Transparent)))
                .padding(start = if (touchBack) 64.dp else 32.dp, end = if (playback.clock) 144.dp else 32.dp, top = 20.dp, bottom = 36.dp),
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
        if (touchBack) {
            TvTouchBack(Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 12.dp), Color.White, ::leavePlayer)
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
            TvSeekPreview(state.info?.bvid.orEmpty(), activeCid, previewMs, state.durationMs,
                Modifier.align(Alignment.TopCenter).padding(top = 16.dp))
        }
        if (showExtras && subtitles.cid == activeCid) TvSubtitleOverlay(session, subtitles.cues, controls && dialog == null, playback)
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
                    TvAppButton(onClick = ::showDetail) { Text(stringResource(R.string.tv_video_details)) }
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
                    previewPositionMs = previewMs,
                    onTouchPreview = { touchSeek = it; interact() },
                    onTouchSeek = ::commitSeek,
                    markers = sponsor.markers,
                    canSeek = seekEnabled,
                    onStartPreview = { pendingSeek = state.positionMs; interact() },
                    modifier = Modifier.fillMaxWidth().focusRequester(seekFocus)
                        .focusProperties { canFocus = controls && seekEnabled; down = playFocus }
                        .onFocusChanged { seekFocused = it.isFocused },
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup().padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val action = stringResource(when {
                        state.status == PlaybackStatus.Ended -> R.string.tv_action_replay
                        state.playing -> R.string.tv_action_pause
                        else -> R.string.tv_action_play
                    })
                    PlaybackAction(action, Modifier.focusRequester(playFocus).testTag("tv-play-pause"),
                        icon = if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, iconOnly = true) {
                        interact()
                        if (state.status == PlaybackStatus.Ended) session.replay() else session.togglePlayPause()
                    }
                    sponsor.prompt?.let { segment ->
                        PlaybackAction(stringResource(R.string.tv_sponsor_button, segment.categoryName)) {
                            sponsor.skip()
                            playFocus.requestFocus()
                        }
                    }
                    if (pages.size > 1) PlaybackAction(stringResource(R.string.tv_section_episodes),
                        Modifier.focusRequester(episodesFocus).testTag("tv-player-episodes"), Icons.AutoMirrored.Filled.PlaylistPlay) {
                        openPanel(PlayerDialog.Episodes, episodesFocus)
                    }
                    PlaybackAction(stringResource(R.string.tv_video_details), Modifier.testTag("tv-player-detail"),
                        Icons.Outlined.Info, onClick = ::showDetail)
                    if (playback.showActions) PlaybackAction(stringResource(R.string.tv_player_interact),
                        Modifier.focusRequester(interactionFocus).testTag("tv-player-actions"), enabled = state.info != null) {
                        state.info?.let {
                            prepareActions(it)
                            openPanel(PlayerDialog.Actions, interactionFocus)
                        }
                    }
                    val qualityLabel = state.qualities.firstOrNull { it.first == state.actualQuality }?.second
                        ?: stringResource(R.string.tv_quality_auto)
                    PlaybackAction(qualityLabel, Modifier.focusRequester(qualityFocus).testTag("tv-player-quality"),
                        description = stringResource(R.string.tv_quality_button_format, qualityLabel),
                        enabled = state.qualities.isNotEmpty()) { openPanel(PlayerDialog.Quality, qualityFocus) }
                    PlaybackAction("${state.speed}×", Modifier.focusRequester(speedFocus).testTag("tv-player-speed"),
                        description = stringResource(R.string.tv_speed_button_format, state.speed.toString())) {
                        openPanel(PlayerDialog.Speed, speedFocus)
                    }
                    PlaybackAction(stringResource(R.string.tv_setting_dm), Modifier.focusRequester(danmakuFocus),
                        icon = Icons.Filled.ChatBubble) { openPanel(PlayerDialog.Danmaku, danmakuFocus) }
                    PlaybackAction(stringResource(R.string.tv_player_settings),
                        Modifier.focusRequester(settingsFocus).testTag("tv-player-settings"), Icons.Outlined.Settings) {
                        openPanel(PlayerDialog.Settings, settingsFocus)
                    }
                }
            }
        }
        if (dialog == null && previewMs == null) {
            TvPlayerDiagnostics(session, state, stage, playback.insight, controls, meter.bitsPerSecond,
                Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = if (controls) 202.dp else 18.dp))
        }
    }
    fun reloadFromHere() {
        session.tick()
        val current = session.state.value
        latestCheckpoint(current)
        startPosition = current.positionMs
        playOnLoad = session.requestedPlaying
        closePanel()
    }
    val panel = dialog ?: return
    if (panel == PlayerDialog.Actions) {
        var confirmingCoin by remember { mutableStateOf(false) }
        val actions = if (confirmingCoin) listOf(
            TvInteraction.Coin to stringResource(R.string.tv_coin_one),
            TvInteraction.CoinWithLike to stringResource(R.string.tv_coin_two_with_like),
        ) else listOf(
            TvInteraction.Comments to stringResource(R.string.tv_comments_title),
            TvInteraction.Like to stringResource(if (liked == true) R.string.tv_unlike else R.string.tv_action_like),
            TvInteraction.Coin to stringResource(R.string.tv_action_coin),
            TvInteraction.Favorite to stringResource(R.string.tv_action_favorite),
            TvInteraction.Later to stringResource(R.string.tv_action_watch_later),
        )
        key(confirmingCoin) {
            TvPlayerPanel(stringResource(if (confirmingCoin) R.string.tv_action_coin else R.string.tv_player_interact),
                actions, onDismiss = { if (confirmingCoin) confirmingCoin = false else closePanel() }, onChoose = { choice ->
                    if (choice == TvInteraction.Coin && !confirmingCoin) confirmingCoin = true
                    else {
                        session.tick()
                        val snapshot = session.state.value.copy(playing = session.requestedPlaying,
                            speed = session.player.playbackParameters.speed)
                        closePanel()
                        onAction(snapshot, choice)
                    }
                })
        }
        return
    }
    if (panel == PlayerDialog.Episodes) {
        TvPlayerPanel(stringResource(R.string.tv_section_episodes), pages.map { it.cid to "P${it.page} · ${it.part}" },
            onDismiss = ::closePanel, onChoose = {
                closePanel()
                latestCheckpoint(state)
                cid = it; startPosition = null; playOnLoad = true
            }, selectedValue = state.info?.cid)
        return
    }
    TvPlayerMenu(panel, ::closePanel) { category ->
        val onOff = listOf(stringResource(R.string.tv_state_on), stringResource(R.string.tv_state_off))
        fun toggle(title: Int, value: Boolean, set: (Boolean) -> Unit) =
            TvMenuEntry(title, onOff, if (value) 0 else 1) { set(it == 0) }
        when (category) {
            TvMenuCategory.Picture -> {
                val codecs = listOf("" to stringResource(R.string.tv_quality_auto)) +
                    TvPlaybackOptions.codecs.map { it.codecs to it.description }
                val ratios = listOf(R.string.tv_menu_fit, R.string.tv_menu_crop, R.string.tv_menu_stretch)
                    .map { stringResource(it) }
                val original = stringResource(R.string.tv_language_original)
                buildList {
                    add(menuSteps(R.string.tv_dialog_speed, 1..12, (state.speed * 4).toInt(),
                        { "${it / 4f}x" }) {
                        val chosen = it / 4f
                        session.setSpeed(chosen)
                        if (playback.rememberSpeed) onPlayback(playback.copy(lastSpeed = chosen))
                    })
                    add(menuChoice(R.string.tv_dialog_quality, state.qualities, state.actualQuality) {
                        reloadFromHere()
                        if (quality == it && state.actualQuality != it) retry++
                        quality = it
                    })
                    add(menuChoice(R.string.tv_menu_codec, codecs, playback.codec) {
                        reloadFromHere()
                        onPlayback(playback.copy(codec = it))
                    })
                    add(menuChoice(R.string.tv_menu_audio, state.audioOptions.map { it.id to it.label }, state.audioQuality) {
                        reloadFromHere(); audioQuality = it
                    })
                    if (state.audioLanguages.isNotEmpty()) {
                        add(menuChoice(R.string.tv_dialog_audio_language, listOf("" to original) + state.audioLanguages,
                            state.audioLanguage.orEmpty()) {
                            reloadFromHere(); audioLanguage = it.ifBlank { null }
                        })
                    }
                    add(TvMenuEntry(R.string.tv_menu_ratio, ratios, playback.aspect) { onPlayback(playback.copy(aspect = it)) })
                }
            }
            TvMenuCategory.Danmaku -> danmakuMenu(onOff, danmakuEnabled, onToggleDanmaku,
                playback, onPlayback, danmakuSettings, onUpdateDanmakuSettings)
            TvMenuCategory.Subtitles -> {
                val tracks = listOf("" to onOff.last()) + subtitles.tracks.map { it.trackKey to it.lanDoc } +
                    (if (subtitles.error != null) listOf("retry" to stringResource(R.string.tv_action_retry_subtitles)) else emptyList())
                listOf(
                    menuChoice(R.string.tv_menu_language, tracks, subtitles.selected?.trackKey.orEmpty()) {
                        if (it == "retry") { if (subtitles.selected == null) subtitleInfoRetry++ else subtitleRetry++ }
                        else subtitleHolder.select(it)
                    },
                    menuSteps(R.string.tv_menu_size, 12..48, playback.subtitleSize) { onPlayback(playback.copy(subtitleSize = it)) },
                    menuSteps(R.string.tv_menu_bg, 0..100, playback.subtitleOpacity,
                        { "$it%" }) { onPlayback(playback.copy(subtitleOpacity = it)) },
                    menuSteps(R.string.tv_menu_position, 0..48, playback.subtitleBottom) { onPlayback(playback.copy(subtitleBottom = it)) },
                )
            }
            TvMenuCategory.Other -> {
                val modes = listOf(R.string.tv_menu_single, R.string.tv_menu_next, R.string.tv_menu_loop)
                    .map { stringResource(it) }
                listOf(
                    TvMenuEntry(R.string.tv_menu_mode, modes, if (loop) 2 else if (autoContinue) 1 else 0) {
                        loop = it == 2
                        if (!loop && autoContinue != (it == 1)) toggleAutoContinue()
                    },
                    menuChoice(R.string.tv_menu_debug, insightChoices(), playback.insight) {
                        onPlayback(playback.copy(insight = it))
                    },
                    menuChoice(R.string.tv_seek_forward, seekChoices(), playback.forwardSeconds) {
                        onPlayback(playback.copy(forwardSeconds = it))
                    },
                    menuChoice(R.string.tv_seek_back, seekChoices(), playback.backwardSeconds) {
                        onPlayback(playback.copy(backwardSeconds = it))
                    },
                    toggle(R.string.tv_seek_preview, playback.seekPreview) { onPlayback(playback.copy(seekPreview = it)) },
                    toggle(R.string.tv_menu_mini, playback.miniProgress) { onPlayback(playback.copy(miniProgress = it)) },
                    toggle(R.string.tv_menu_clock, playback.clock) { onPlayback(playback.copy(clock = it)) },
                    toggle(R.string.tv_menu_related, playback.autoRelated) { onPlayback(playback.copy(autoRelated = it)) },
                    TvMenuEntry(R.string.tv_video_details, listOf(stringResource(R.string.tv_video_details)), 0) { showDetail() },
                )
            }
        }
    }
}

@Composable
private fun PlaybackAction(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconOnly: Boolean = false,
    description: String = label,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(onClick, modifier.height(46.dp).tvTouch(enabled, onClick = onClick)
        .semantics { contentDescription = description }, enabled = enabled && LocalTvInteractive.current,
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
        colors = ButtonDefaults.colors(containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = MaterialTheme.colorScheme.primary, focusedContentColor = MaterialTheme.colorScheme.onPrimary),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
        icon?.let { Icon(it, null, Modifier.size(if (iconOnly) 30.dp else 23.dp)) }
        if (!iconOnly) Text(label, Modifier.padding(start = if (icon == null) 0.dp else 7.dp).widthIn(max = 176.dp),
            style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
