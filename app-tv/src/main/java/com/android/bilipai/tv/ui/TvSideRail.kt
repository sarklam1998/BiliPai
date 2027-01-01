@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.TvScreen
import com.android.purebilibili.core.ui.AppSpacingTokens
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.core.theme.DarkSurfaceElevated
import com.android.purebilibili.core.ui.motion.AppMotionEasing

private val railMenu = listOf(
    TvScreen.Home to R.string.tv_nav_home,
    TvScreen.Popular to R.string.tv_screen_popular,
    TvScreen.Region to R.string.tv_nav_region,
    TvScreen.Following to R.string.tv_nav_following,
    TvScreen.Search to R.string.tv_screen_search,
    TvScreen.History to R.string.tv_nav_history,
    TvScreen.Folders to R.string.tv_action_favorite,
    TvScreen.WatchLater to R.string.tv_screen_watch_later,
    TvScreen.Settings to R.string.tv_settings_title,
    TvScreen.Login to R.string.tv_login_title,
)

private fun railIcon(screen: TvScreen) = when (screen) {
    TvScreen.Home -> Icons.Outlined.Home
    TvScreen.Popular -> Icons.Rounded.Whatshot
    TvScreen.Region -> Icons.Outlined.GridView
    TvScreen.Following -> Icons.Outlined.VideoLibrary
    TvScreen.Search -> Icons.Outlined.Search
    TvScreen.History -> Icons.Outlined.History
    TvScreen.Folders -> Icons.Outlined.Favorite
    TvScreen.WatchLater -> Icons.Outlined.WatchLater
    TvScreen.Settings -> Icons.Outlined.Settings
    else -> Icons.Outlined.Person
}

internal val compactRailWidth = 76.dp
private val railWidth = 224.dp

@Composable
internal fun TvSideRail(
    visible: Boolean,
    pinned: Boolean,
    account: String?,
    selectedScreen: TvScreen,
    contentFocus: FocusRequester,
    navigationFocus: FocusRequester,
    onRailFocusChanged: (Boolean) -> Unit,
    onNavigate: (TvScreen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalTvReduceMotion.current
    val railShape = TvUiTokens.shape(ContainerLevel.Floating)
    val compact = pinned && !visible
    val colors = MaterialTheme.colorScheme
    val offsetX = animateDpAsState(
        targetValue = if (visible || pinned) 0.dp else -(railWidth + 64.dp),
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 240, easing = AppMotionEasing.Continuity),
        label = "tv-rail-offset",
    )
    Column(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToPx(), 0) }
            .padding(start = 8.dp, top = 12.dp, bottom = 12.dp)
            .width(if (compact) compactRailWidth - 8.dp else railWidth)
            .shadow(24.dp, railShape)
            .tvGlass(railShape, DarkSurfaceElevated)
            .onFocusChanged { onRailFocusChanged(it.hasFocus) }
            .focusGroup()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacingTokens.Small),
    ) {
        if (!compact) Text("BiliPai TV", style = MaterialTheme.typography.titleLarge,
            color = colors.primary, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp))
        railMenu.forEach { (screen, titleRes) ->
            val title = stringResource(titleRes)
            val selected = selectedScreen == screen ||
                screen == TvScreen.Folders && selectedScreen == TvScreen.Favorites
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
                Icon(railIcon(screen), if (compact) title else null, Modifier.size(25.dp))
                if (!compact) {
                    Spacer(Modifier.width(14.dp))
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!compact) Text(account ?: stringResource(R.string.tv_nav_guest), style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
