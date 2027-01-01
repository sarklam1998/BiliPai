@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvUiState
import com.android.bilipai.tv.tvId
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.bilipai.tv.ui.components.TvNavigationItem
import com.android.bilipai.tv.ui.components.TvStateFeedback
import com.android.bilipai.tv.ui.components.TvVideoCard
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.core.util.FormatUtils
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.data.model.response.ViewInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun TvDetailContent(
    state: TvUiState,
    requester: FocusRequester,
    onPlay: (Long) -> Unit,
    onWatchLater: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onRestoredAction: () -> Unit = {}, onLike: () -> Unit = {}, onFavorite: () -> Unit = {}, onSpace: () -> Unit = {}, onCoin: (Int, Boolean) -> Unit = { _, _ -> },
    onComments: () -> Unit = {},
    onOpenVideo: (VideoItem) -> Unit = {},
    onStartOver: (Long) -> Unit = onPlay,
    onPlayEpisode: (String, Long, Long, String) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    if (state.detailLoading) {
        TvStateFeedback(stringResource(R.string.tv_detail_loading), stringResource(R.string.tv_action_back_list), onBack, requester, modifier)
        return
    }
    val info = state.detail
    if (info == null) {
        TvStateFeedback(state.detailError ?: stringResource(R.string.tv_detail_not_found), stringResource(R.string.tv_action_retry), onRetry, requester, modifier)
        return
    }
    val interactive = LocalTvInteractive.current
    var expanded by rememberSaveable(info.bvid) { mutableStateOf(state.playback.expandDescription) }
    var focusedAction by rememberSaveable(info.bvid) { mutableStateOf("play") }
    var coinDialog by rememberSaveable(info.bvid) { mutableStateOf(false) }
    var seasonDialog by rememberSaveable(info.bvid) { mutableStateOf(false) }
    val parts = remember(info.pages) { info.pages.filter { it.cid > 0 }.distinctBy { it.cid } }
    val episodes = remember(info.ugc_season) {
        info.ugc_season?.sections.orEmpty().flatMap { it.episodes }.filter { it.cid > 0 }
    }
    val related = remember(state.related) {
        state.related.filter { it.bvid.isNotBlank() || it.aid > 0 || it.id > 0 }
            .distinctBy { it.tvId() }.take(12)
    }
    val resume = state.detailResumePositionMs > 0
    val mainActions = if (resume) listOf("play", "restart", "later") else listOf("play", "later")
    val moreActions = listOf("like", "coin", "favorite", "comments", "space", "expand") +
        if (episodes.isNotEmpty()) listOf("season") else emptyList()
    val partIds = remember(parts) { if (parts.size > 1) parts.map { "part:${it.cid}" } else emptyList() }
    val relatedIds = remember(related) { related.map { "related:${it.tvId()}" } }
    val partState = rememberLazyListState(initialFirstVisibleItemIndex = partIds.indexOf("part:${info.cid}").coerceAtLeast(0))
    val relatedState = rememberLazyListState()
    val targets = remember(info.bvid) { mutableMapOf<String, FocusRequester>() }
    fun target(id: String) = targets.getOrPut(id) { FocusRequester() }

    // Keep the main action reachable even while a previously focused recommendation is loading.
    var pendingRelated by remember(info.bvid) {
        mutableStateOf(focusedAction.takeIf { it.startsWith("related:") && state.relatedLoading })
    }
    fun action(id: String): Modifier = Modifier
        .then(if (id == "play") Modifier.focusRequester(requester) else Modifier)
        .focusRequester(target(id))
        .focusProperties {
            when (id) {
                in mainActions -> down = target("like")
                in moreActions -> up = target("play")
                "description" -> up = target("expand")
            }
        }
        .onFocusChanged { if (it.isFocused) focusedAction = id }

    val dialogOpen = coinDialog || seasonDialog || state.favoriteFolders != null
    val awaitingRelated = pendingRelated != null && state.relatedLoading
    LaunchedEffect(requester, info.bvid, interactive, dialogOpen, state.resumeAction, awaitingRelated, expanded) {
        if (!interactive || dialogOpen) return@LaunchedEffect
        val restored = state.resumeAction ?: pendingRelated ?: focusedAction
        val id = tvDetailTarget(restored, expanded, mainActions, moreActions, partIds, relatedIds)
        if (id in partIds) partState.reveal(partIds.indexOf(id))
        if (id in relatedIds) relatedState.reveal(relatedIds.indexOf(id))
        if (!awaitingRelated) pendingRelated = null
        target(id).requestFocus()
        if (state.resumeAction != null) onRestoredAction()
    }
    BackHandler(enabled = expanded && interactive) {
        target("expand").requestFocus()
        expanded = false
    }
    if (coinDialog) TvChoiceDialog(
        stringResource(R.string.tv_action_coin),
        listOf(1 to stringResource(R.string.tv_coin_one), 2 to stringResource(R.string.tv_coin_two_with_like)),
        onDismiss = { coinDialog = false },
        onChoose = { count -> coinDialog = false; onCoin(count, count == 2) },
    )
    val seasonTitle = info.ugc_season?.title.orEmpty().ifBlank { stringResource(R.string.tv_season_fallback) }
    if (seasonDialog) TvChoiceDialog(
        seasonTitle,
        episodes.mapIndexed { index, episode ->
            episode to episode.title.ifBlank { stringResource(R.string.tv_episode_number_format, index + 1) }
        },
        onDismiss = { seasonDialog = false },
        onChoose = { episode ->
            seasonDialog = false
            onPlayEpisode(episode.bvid, episode.aid, episode.cid, episode.title)
        },
        selectedValue = episodes.firstOrNull { it.bvid == info.bvid || (it.bvid.isBlank() && it.aid == info.aid) },
    )

    val context = LocalContext.current
    val description = info.desc.ifBlank { stringResource(R.string.tv_detail_no_desc) }
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val rowPadding = PaddingValues(8.dp)
    val spacing = Arrangement.spacedBy(TvUiTokens.cardGap)
    Column(modifier.onPreviewKeyEvent {
        if (it.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) pendingRelated = null
        false
    }.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 600.dp
            val coverWidth = if (wide) 260.dp else maxWidth.coerceAtMost(360.dp)
            val summary: @Composable () -> Unit = {
                Text(info.title, style = typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                val creator = state.creator
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(info.owner.name.ifBlank { stringResource(R.string.tv_unknown_creator) },
                        style = typography.titleMedium, color = colors.primary, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (creator != null) Text(stringResource(R.string.tv_creator_stats_format,
                        tvFormatStat(context, creator.followerCount.toLong()), tvFormatStat(context, creator.videoCount.toLong())),
                        style = typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1)
                }
                Text(listOf(
                    stringResource(R.string.tv_stat_likes_format, tvFormatStat(context, info.stat.like.toLong())),
                    stringResource(R.string.tv_stat_coins_format, tvFormatStat(context, info.stat.coin.toLong())),
                    stringResource(R.string.tv_stat_favorites_format, tvFormatStat(context, info.stat.favorite.toLong())),
                ).joinToString("   ·   "), style = typography.bodyMedium, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                DetailActionRow {
                    TvAppButton({ onPlay(info.cid) }, action("play").testTag("tv-play")) {
                        Icon(Icons.Filled.PlayArrow, null)
                        Text(stringResource(if (resume) R.string.tv_continue_watching else R.string.tv_action_play))
                    }
                    if (resume) TvAppButton({ onStartOver(info.cid) }, action("restart")) {
                        Text(stringResource(R.string.tv_start_over))
                    }
                    TvAppButton(onWatchLater, action("later"), isLoading = state.actionBusy) {
                        Text(stringResource(R.string.tv_action_watch_later))
                    }
                }
                DetailActionRow {
                    TvAppButton(onLike, action("like"), isLoading = state.actionBusy) {
                        Text(stringResource(if (state.liked == true) R.string.tv_action_liked_cancel else R.string.tv_action_like))
                    }
                    TvAppButton({ coinDialog = true }, action("coin"), isLoading = state.actionBusy) {
                        Text(stringResource(R.string.tv_action_coin))
                    }
                    TvAppButton(onFavorite, action("favorite"), isLoading = state.favoriteLoading || state.actionBusy) {
                        Text(stringResource(R.string.tv_action_favorite))
                    }
                    TvAppButton(onComments, action("comments").testTag("tv-comments-entry")) {
                        Text(stringResource(R.string.tv_comments_title) +
                            if (state.playback.showCommentCount && info.stat.reply > 0) " · ${tvFormatStat(context, info.stat.reply.toLong())}" else "")
                    }
                    TvAppButton(onSpace, action("space")) { Text(stringResource(R.string.tv_action_up_space)) }
                    TvAppButton({ expanded = !expanded }, action("expand").testTag("tv-detail-expand")) {
                        Text(stringResource(if (expanded) R.string.tv_action_collapse_detail else R.string.tv_action_expand_detail))
                    }
                    if (episodes.isNotEmpty()) TvAppButton({ seasonDialog = true },
                        action("season").widthIn(max = 380.dp).testTag("tv-season-entry")) {
                        Text(stringResource(R.string.tv_season_count_format, seasonTitle, episodes.size),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    DetailCover(info, state.detailResumePositionMs, Modifier.width(coverWidth))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { summary() }
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DetailCover(info, state.detailResumePositionMs, Modifier.width(coverWidth))
                summary()
            }
        }
        if (expanded) DetailDescription(description, action("description"))
        else Text(description, style = typography.bodyMedium, maxLines = 2,
            color = colors.secondary, overflow = TextOverflow.Ellipsis)
        if (partIds.isNotEmpty()) {
            Text(stringResource(R.string.tv_section_episodes) + "   ·   ${parts.size}", style = typography.titleLarge)
            LazyRow(state = partState, contentPadding = rowPadding, horizontalArrangement = spacing) {
                items(parts, key = { it.cid }) { page ->
                    val current = page.cid == info.cid
                    TvNavigationItem(current, { onPlay(page.cid) },
                        action("part:${page.cid}").width(200.dp).heightIn(min = 72.dp).testTag("tv-part:${page.cid}")) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val duration = if (page.duration > 0) "   ·   " + FormatUtils.formatDuration(page.duration.toInt()) else ""
                            Text((if (current) stringResource(R.string.tv_current_prefix) else "") + "P${page.page}" + duration,
                                style = typography.labelMedium, maxLines = 1)
                            Text(page.part.ifBlank { info.title }, style = typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (info.staff.size > 1) {
            Text(stringResource(R.string.tv_section_staff) + "   " + info.staff.joinToString("    ") {
                it.name + it.title.takeIf(String::isNotBlank)?.let { title -> " · $title" }.orEmpty()
            }, style = typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (related.isNotEmpty()) {
            Text(stringResource(R.string.tv_section_related), style = typography.titleLarge)
            LazyRow(state = relatedState, contentPadding = rowPadding, horizontalArrangement = spacing) {
                items(related, key = { it.tvId() }) { video ->
                    TvVideoCard(video, { onOpenVideo(video) },
                        action("related:${video.tvId()}").width(204.dp).testTag("tv-related:${video.tvId()}"))
                }
            }
        } else if (state.relatedLoading) {
            Text(stringResource(R.string.tv_loading_related), style = typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun DetailActionRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup().padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

internal suspend fun LazyListState.reveal(index: Int) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
    snapshotFlow { layoutInfo.visibleItemsInfo.any { it.index == index } }.first { it }
}

@Composable
private fun DetailCover(info: ViewInfo, resumeMs: Long, modifier: Modifier) {
    val duration = info.pages.firstOrNull { it.cid == info.cid }?.duration ?: 0L
    val context = LocalContext.current
    val date = remember(info.pubdate) {
        if (info.pubdate > 0) java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
            .format(java.util.Date(info.pubdate * 1000)) else ""
    }
    Box(modifier.aspectRatio(1.6f).clip(RoundedCornerShape(12.dp)).background(TvMediaColors.Panel)) {
        AsyncImage(FormatUtils.fixImageUrl(info.pic), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .88f))))
            .padding(start = 16.dp, end = 16.dp, top = 36.dp, bottom = 14.dp)) {
            if (resumeMs > 0) Text(stringResource(R.string.tv_detail_last_watched_format, FormatUtils.formatDuration(resumeMs)),
                style = MaterialTheme.typography.titleMedium, color = Color.White)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val views = stringResource(R.string.tv_hero_views_format, tvFormatStat(context, info.stat.view.toLong()))
                Text(listOf(views, date).filter { it.isNotBlank() }.joinToString("   ·   "),
                    style = MaterialTheme.typography.bodyMedium, color = Color.White,
                    maxLines = 1, modifier = Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
                if (duration > 0) Text(FormatUtils.formatDuration(duration.toInt()),
                    style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
            }
        }
        if (duration > 0 && resumeMs > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth((resumeMs / (duration * 1000f)).coerceIn(0f, 1f))
                .height(5.dp).background(MaterialTheme.colorScheme.primary))
        }
    }
}

@Composable
private fun DetailDescription(text: String, modifier: Modifier) {
    val interactive = LocalTvInteractive.current
    var descriptionFocused by remember { mutableStateOf(false) }
    val descriptionScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val descriptionStep = with(LocalDensity.current) { 64.dp.roundToPx() }
    Text(text, style = MaterialTheme.typography.bodyLarge,
        color = if (descriptionFocused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .heightIn(max = 240.dp)
            .onFocusChanged { descriptionFocused = it.isFocused }
            .border(TvUiTokens.focusBorderWidth,
                if (descriptionFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                TvUiTokens.shape(ContainerLevel.Card))
            .padding(TvUiTokens.cardPadding)
            .verticalScroll(descriptionScroll)
            .onPreviewKeyEvent { event ->
                val delta = when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN -> descriptionStep
                    KeyEvent.KEYCODE_DPAD_UP -> -descriptionStep
                    else -> 0
                }
                val canScroll = if (delta > 0) descriptionScroll.canScrollForward else descriptionScroll.canScrollBackward
                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && delta != 0 && canScroll) {
                    scope.launch { descriptionScroll.scrollTo((descriptionScroll.value + delta).coerceIn(0, descriptionScroll.maxValue)) }
                    true
                } else false
            }
            .focusProperties { canFocus = interactive }
            .focusable()
            .testTag("tv-detail-description")
    )
}
