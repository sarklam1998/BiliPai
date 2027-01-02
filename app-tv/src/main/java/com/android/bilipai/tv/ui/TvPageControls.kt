@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.android.purebilibili.core.util.FormatUtils
import androidx.compose.ui.focus.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*

@Composable
internal fun TvPageTitle(text: String, modifier: Modifier = Modifier, horizontal: Dp = 48.dp) {
    Text(text, modifier.padding(start = horizontal, end = horizontal, top = 24.dp, bottom = 8.dp),
        fontSize = 48.sp, lineHeight = 56.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Modifier.tvReturnFocus(): Modifier {
    val target = LocalTvReturnTarget.current
    val interactive = LocalTvInteractive.current
    val focus = remember { FocusRequester() }
    DisposableEffect(target, focus) {
        onDispose { if (target?.requester === focus) target.requester = null }
    }
    return focusRequester(focus).onFocusChanged {
        if (it.isFocused && interactive) target?.requester = focus
    }.focusProperties { canFocus = interactive }
}

@Composable
internal fun TvSetting(
    title: Int,
    modifier: Modifier = Modifier,
    hint: Int? = null,
    value: String? = null,
    checked: Boolean? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    ListItem(selected = false, onClick = onClick, enabled = enabled && LocalTvInteractive.current,
        modifier = modifier.fillMaxWidth().tvReturnFocus().tvTouch(enabled, onClick = onClick),
        headlineContent = { Text(androidx.compose.ui.res.stringResource(title)) },
        supportingContent = if (hint == null) null else { { Text(androidx.compose.ui.res.stringResource(hint)) } },
        trailingContent = {
            if (checked != null) Switch(checked, onCheckedChange = null, enabled = enabled)
            else if (!value.isNullOrBlank()) Text(value, Modifier.widthIn(max = 192.dp).padding(start = 4.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        })
}

@Composable
internal fun <T> TvSettingChoice(
    title: String, options: List<Pair<T, String>>, onDismiss: () -> Unit,
    onChoose: (T) -> Unit, selectedValue: T,
) {
    val focus = remember { FocusRequester() }
    val selected = tvPanelIndex(options, selectedValue)
    TvDialogFrame(onDismiss) { dismiss ->
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Column(Modifier.heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp / 2).dp)
                .verticalScroll(rememberScrollState()).padding(6.dp)) {
                options.forEachIndexed { index, (value, label) ->
                    val select = { onChoose(value); dismiss() }
                    ListItem(selected = value == selectedValue, onClick = select,
                        modifier = Modifier.fillMaxWidth().tvTouch(onClick = select)
                            .then(if (selected == index) Modifier.focusRequester(focus) else Modifier),
                        leadingContent = { RadioButton(selected = value == selectedValue, onClick = null) },
                        headlineContent = { Text(label) })
                }
            }
        }
        val interactive = LocalTvInteractive.current
        LaunchedEffect(interactive) { if (interactive && selected != null) focus.requestFocus() }
    }
}

@Composable
internal fun TvAvatar(url: String, modifier: Modifier = Modifier) {
    AsyncImage(FormatUtils.fixImageUrl(url), null, modifier.clip(CircleShape), contentScale = ContentScale.Crop)
}
