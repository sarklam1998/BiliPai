@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvPluginState
import com.android.bilipai.tv.tvPluginLabels
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.bilipai.tv.ui.components.TvNavigationItem
import com.android.purebilibili.core.theme.DarkSurfaceElevated
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.data.model.response.SponsorCategory

internal fun sponsorColor(category: String) = when (category) {
    SponsorCategory.SPONSOR -> Color(0xff42df89)
    SponsorCategory.SELFPROMO -> Color(0xffffd45f)
    SponsorCategory.INTRO -> Color(0xff40d9ff)
    SponsorCategory.OUTRO -> Color(0xffae92ff)
    SponsorCategory.INTERACTION -> Color(0xffff81bd)
    SponsorCategory.PREVIEW -> Color(0xff579fff)
    else -> Color(0xffff885c)
}

@Composable
internal fun TvPluginCenter(state: TvPluginState, toggle: (String) -> Unit, edit: (String?) -> Unit) {
    val full = Modifier.fillMaxWidth()
    val on = stringResource(R.string.tv_state_on)
    val off = stringResource(R.string.tv_state_off)
    val sponsor = state.sponsor
    val source = remember { FocusRequester() }
    var choosing by remember { mutableStateOf(false) }
    tvPluginLabels.forEach { (id, label) ->
        val enabled = state.enabled[id] ?: return@forEach
        TvNavigationItem(enabled, { toggle(id) }, full) {
            Text(stringResource(label))
            Spacer(Modifier.weight(1f))
            Text(if (enabled) on else off)
        }
    }
    Text(stringResource(R.string.tv_plugin_hint), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(stringResource(R.string.tv_plugin_sponsor), style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
    TvAppButton({ edit(null) }, full) {
        Text(stringResource(R.string.tv_skip_mode), Modifier.weight(1f))
        Text(stringResource(if (sponsor.automatic) R.string.tv_sponsor_auto else R.string.tv_sponsor_ask))
    }
    TvAppButton({ choosing = true }, full.focusRequester(source)) {
        Text(stringResource(R.string.tv_sponsor_categories, sponsor.categories.size))
    }
    if (choosing) TvDialogFrame({ choosing = false; source.requestFocus() }) { dismiss ->
        val focus = remember { FocusRequester() }
        val interactive = LocalTvInteractive.current
        LaunchedEffect(interactive) { if (interactive) focus.requestFocus() }
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = 460.dp)
            .tvGlass(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated, sampleBackdrop = false)
            .verticalScroll(rememberScrollState()).padding(TvUiTokens.pagePadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.tv_sponsor_hint), style = MaterialTheme.typography.bodyMedium)
            SponsorCategory.ALL_SKIP_CATEGORIES.forEachIndexed { index, category ->
                val selected = category in sponsor.categories
                TvNavigationItem(selected, { edit(category) }, if (index == 0) full.focusRequester(focus) else full) {
                    Box(Modifier.size(12.dp).background(sponsorColor(category), CircleShape))
                    Spacer(Modifier.width(14.dp))
                    Text(SponsorCategory.getCategoryName(category))
                    Spacer(Modifier.weight(1f))
                    Text(if (selected) on else off)
                }
            }
            TvAppButton(dismiss, full) { Text(stringResource(R.string.tv_action_close)) }
        }
    }
}
