@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.tv.material3.Icon
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import com.android.bilipai.tv.R
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.android.purebilibili.core.util.FormatUtils
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.tv.material3.MaterialTheme
import com.android.bilipai.tv.TvScreen
import com.android.purebilibili.core.ui.motion.AppMotionEasing

internal val homeSections = listOf(
    TvScreen.Following to R.string.tv_nav_following,
    TvScreen.History to R.string.tv_nav_history,
    TvScreen.Folders to R.string.tv_action_favorite,
    TvScreen.WatchLater to R.string.tv_screen_watch_later,
)

internal val railMenu = listOf(
    TvScreen.Login to R.string.tv_login_title,
    TvScreen.Search to R.string.tv_screen_search,
    TvScreen.Home to R.string.tv_nav_home,
    TvScreen.Region to R.string.tv_nav_regions,
    TvScreen.Settings to R.string.tv_settings_title,
)

internal fun railSection(screen: TvScreen) = when (screen) {
    TvScreen.Login, TvScreen.Search, TvScreen.Region, TvScreen.Settings -> screen
    else -> TvScreen.Home
}

private fun railIcon(screen: TvScreen) = when (screen) {
    TvScreen.Home -> Icons.Outlined.Home
    TvScreen.Region -> Icons.Outlined.OndemandVideo
    TvScreen.Search -> Icons.Outlined.Search
    TvScreen.Settings -> Icons.Outlined.Settings
    else -> Icons.Outlined.Person
}

internal val compactRailWidth = 72.dp

@Composable
internal fun TvSideRail(
    visible: Boolean,
    pinned: Boolean,
    selectedScreen: TvScreen,
    avatar: String?,
    contentFocus: FocusRequester,
    navigationFocus: FocusRequester,
    onRailFocusChanged: (Boolean) -> Unit,
    onNavigate: (TvScreen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalTvReduceMotion.current
    val colors = MaterialTheme.colorScheme
    val offsetX = animateDpAsState(
        targetValue = if (visible || pinned) 0.dp else -compactRailWidth,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 240, easing = AppMotionEasing.Continuity),
        label = "tv-rail-offset",
    )
    Column(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToPx(), 0) }
            .width(compactRailWidth).fillMaxHeight()
            .background(colors.onSurface.copy(alpha = .14f)).padding(end = 1.dp)
            .background(colors.surface)
            .onFocusChanged { onRailFocusChanged(it.hasFocus) }
            .focusGroup().padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        @Composable
        fun entry(item: Pair<TvScreen, Int>) {
            val (screen, titleRes) = item
            val title = stringResource(titleRes)
            val selected = railSection(selectedScreen) == screen
            Button(
                onClick = { onNavigate(screen) },
                shape = ButtonDefaults.shape(shape = CircleShape),
                scale = ButtonDefaults.scale(focusedScale = 1f),
                colors = ButtonDefaults.colors(
                    containerColor = if (selected) colors.onSurface.copy(alpha = .18f) else androidx.compose.ui.graphics.Color.Transparent,
                    contentColor = colors.onSurface,
                    focusedContainerColor = colors.onSurface,
                    focusedContentColor = colors.surface,
                ),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(52.dp).tvTouch { onNavigate(screen) }.testTag("tv-nav-${screen.name}")
                    .then(if (selected) Modifier.focusRequester(navigationFocus) else Modifier)
                    .focusProperties { right = contentFocus },
            ) {
                if (screen == TvScreen.Login && !avatar.isNullOrBlank()) {
                    AsyncImage(FormatUtils.fixImageUrl(avatar), title, Modifier.size(46.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop)
                } else Icon(railIcon(screen), title, Modifier.size(25.dp))
            }
        }
        entry(railMenu.first())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            railMenu.drop(1).dropLast(1).forEach { entry(it) }
        }
        entry(railMenu.last())
    }
}
