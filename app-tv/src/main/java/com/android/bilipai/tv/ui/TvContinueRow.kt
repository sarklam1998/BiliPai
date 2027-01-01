package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import com.android.bilipai.tv.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import androidx.tv.material3.MaterialTheme
import com.android.bilipai.tv.tvId
import com.android.bilipai.tv.ui.components.TvAppButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import com.android.purebilibili.data.model.response.VideoItem

@Composable
internal fun TvContinueRow(items: List<VideoItem>, entryId: String?, requester: FocusRequester,
    navigationFocus: FocusRequester, onOpen: (VideoItem) -> Unit, onFocused: (String) -> Unit) {
    if (items.isEmpty()) return
    val entry = items.indexOfFirst { "continue:${it.tvId()}" == entryId }.coerceAtLeast(0)
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = entry)
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.tv_continue_watching), style = MaterialTheme.typography.titleSmall)
        LazyRow(state = rowState, contentPadding = PaddingValues(6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(items, key = { _, item -> item.tvId() }) { index, item ->
                TvAppButton({ onOpen(item) }, Modifier.widthIn(max = 212.dp)
                    .then(if (index == entry) Modifier.focusRequester(requester) else Modifier)
                    .focusProperties { if (index == 0) left = navigationFocus }
                    .onFocusChanged { if (it.isFocused) onFocused("continue:${item.tvId()}") }) {
                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
