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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.tv.material3.MaterialTheme
import com.android.bilipai.tv.TvScreen
import com.android.purebilibili.core.ui.AppSpacingTokens
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.core.theme.DarkSurfaceElevated
import com.android.purebilibili.core.ui.motion.AppMotionEasing

internal val libraryTabs = listOf(
    TvScreen.History to R.string.tv_nav_history,
    TvScreen.Folders to R.string.tv_action_favorite,
    TvScreen.WatchLater to R.string.tv_screen_watch_later,
)

internal val railMenu = listOf(
    TvScreen.Search to R.string.tv_screen_search,
    TvScreen.Home to R.string.tv_nav_home,
    TvScreen.Following to R.string.tv_nav_following,
    TvScreen.History to R.string.tv_library,
    TvScreen.Settings to R.string.tv_settings_title,
    TvScreen.Login to R.string.tv_login_title,
)

internal fun railSection(screen: TvScreen) = when (screen) {
    TvScreen.Folders, TvScreen.Favorites, TvScreen.WatchLater -> TvScreen.History
    TvScreen.Popular, TvScreen.Region -> TvScreen.Home
    TvScreen.Followings, TvScreen.Space -> TvScreen.Following
    else -> screen
}

private fun railIcon(screen: TvScreen) = when (screen) {
    TvScreen.Home -> Icons.Outlined.Home
    TvScreen.Following -> Icons.Outlined.VideoLibrary
    TvScreen.Search -> Icons.Outlined.Search
    TvScreen.History -> Icons.Outlined.History
    TvScreen.Settings -> Icons.Outlined.Settings
    else -> Icons.Outlined.Person
}

internal val compactRailWidth = 68.dp

@Composable
internal fun TvSideRail(
    visible: Boolean,
    pinned: Boolean,
    selectedScreen: TvScreen,
    contentFocus: FocusRequester,
    navigationFocus: FocusRequester,
    onRailFocusChanged: (Boolean) -> Unit,
    onNavigate: (TvScreen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalTvReduceMotion.current
    val railShape = TvUiTokens.shape(ContainerLevel.Floating)
    val colors = MaterialTheme.colorScheme
    val offsetX = animateDpAsState(
        targetValue = if (visible || pinned) 0.dp else -compactRailWidth,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 240, easing = AppMotionEasing.Continuity),
        label = "tv-rail-offset",
    )
    Column(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToPx(), 0) }
            .padding(start = 8.dp, top = 12.dp, bottom = 12.dp)
            .width(compactRailWidth - 8.dp)
            .tvPanel(railShape, DarkSurfaceElevated)
            .onFocusChanged { onRailFocusChanged(it.hasFocus) }
            .focusGroup()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacingTokens.Small),
    ) {
        railMenu.forEach { (screen, titleRes) ->
            val title = stringResource(titleRes)
            val selected = railSection(selectedScreen) == screen
            Button(
                onClick = { onNavigate(screen) },
                shape = ButtonDefaults.shape(shape = TvUiTokens.buttonShape),
                scale = ButtonDefaults.scale(focusedScale = 1f),
                colors = ButtonDefaults.colors(
                    containerColor = if (selected) colors.primary.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent,
                    contentColor = if (selected) colors.primary else colors.onSurface,
                    focusedContainerColor = colors.primary,
                    focusedContentColor = colors.onPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("tv-nav-${screen.name}")
                    .then(if (selected) Modifier.focusRequester(navigationFocus) else Modifier)
                    .focusProperties { right = contentFocus },
            ) {
                Icon(railIcon(screen), title, Modifier.size(25.dp))
            }
        }
    }
}
