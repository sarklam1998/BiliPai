@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import com.android.bilipai.tv.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.android.purebilibili.core.util.FormatUtils
import com.android.bilipai.tv.ui.components.TvAppCard
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import androidx.tv.material3.MaterialTheme
import com.android.bilipai.tv.tvFolderKey
import com.android.bilipai.tv.TvCatalogState
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.bilipai.tv.ui.components.TvNavigationItem
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.core.theme.DarkSurfaceElevated
import com.android.purebilibili.data.model.response.FavFolder
import com.android.purebilibili.data.model.response.FollowingUser
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun TvListToolbar(catalog: TvCatalogState, onFilter: (String, Int) -> Unit, onManage: () -> Unit,
    switchOrder: () -> Unit, onClear: () -> Unit, history: Boolean, watchLater: Boolean, favorites: Boolean = false,
    canManage: Boolean = true, historyFilter: String = "all", onHistoryFilter: (String) -> Unit = {},
    favoriteOrder: String = "mtime", onFavoriteOrder: (String) -> Unit = {}) {
    val interactive = LocalTvInteractive.current
    var query by remember(catalog.keyword) { mutableStateOf(catalog.keyword) }
    var orderDialog by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (history || watchLater || favorites) {
                BasicTextField(query, { query = it }, singleLine = true, readOnly = !interactive,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onFilter(query, catalog.viewed) }),
                    modifier = Modifier.width(194.dp).heightIn(min = 48.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, TvUiTokens.shape(ContainerLevel.Card))
                        .focusProperties { canFocus = interactive }.padding(12.dp), decorationBox = { field ->
                        if (query.isEmpty()) Text(
                            stringResource(when { history -> R.string.tv_search_history_placeholder; watchLater -> R.string.tv_search_watch_later_placeholder; else -> R.string.tv_search_favorites_placeholder }),
                            color = MaterialTheme.colorScheme.secondary)
                        field()
                    })
                TvAppButton({ onFilter(query, catalog.viewed) }) { Text(stringResource(R.string.tv_screen_search)) }
                if (catalog.keyword.isNotEmpty()) TvAppButton({ onFilter("", catalog.viewed) }) { Text(stringResource(R.string.tv_action_clear_search)) }
            }
            // 历史类型筛选：与移动端 HistoryContentFilter 同值同语义。
            if (history) listOf("all" to stringResource(R.string.tv_filter_all), "video" to stringResource(R.string.tv_filter_video), "pgc" to stringResource(R.string.tv_filter_pgc), "live" to stringResource(R.string.tv_filter_live), "article" to stringResource(R.string.tv_filter_article))
                .forEach { (value, label) ->
                    TvTextTab(label, catalog.historyFilter == value) { onHistoryFilter(value) }
                }
            if (watchLater) listOf(0 to stringResource(R.string.tv_filter_all), 2 to stringResource(R.string.tv_watch_later_unwatched), 1 to stringResource(R.string.tv_watch_later_watched)).forEach { (value, label) ->
                TvTextTab(label, catalog.viewed == value) { onFilter(query, value) }
            }
            if (watchLater) TvTextTab(stringResource(if (catalog.oldestFirst) R.string.tv_ascending else R.string.tv_descending), false, onClick = switchOrder)
            if (favorites) TvAppButton({ orderDialog = true }) {
                Text(stringResource(R.string.tv_sort_label_format, stringResource(when (favoriteOrder) {
                    "view" -> R.string.tv_fav_order_view; "pubtime" -> R.string.tv_fav_order_pubtime; else -> R.string.tv_fav_order_mtime
                })))
            }
            if (canManage) TvNavigationItem(catalog.managing, onManage) { Text(stringResource(if (catalog.managing) R.string.tv_action_done_managing else R.string.tv_action_manage)) }
            if (history && catalog.managing) TvAppButton(onClear) { Text(stringResource(R.string.tv_action_clear_history)) }
        }
        if (catalog.managing) Text(stringResource(R.string.tv_manage_mode_hint), style = MaterialTheme.typography.bodyMedium)
    }
    if (orderDialog) TvChoiceDialog(stringResource(R.string.tv_fav_order_dialog_title), listOf("mtime" to stringResource(R.string.tv_fav_order_mtime), "view" to stringResource(R.string.tv_fav_order_view), "pubtime" to stringResource(R.string.tv_fav_order_pubtime)),
        onDismiss = { orderDialog = false }, onChoose = { orderDialog = false; onFavoriteOrder(it) },
        selectedValue = favoriteOrder)
}

@Composable
internal fun TvFolderGrid(
    catalog: TvCatalogState, navigation: FocusRequester, onMore: () -> Unit,
    onOpen: (FavFolder) -> Unit, onFocused: (String) -> Unit, modifier: Modifier,
) {
    val interactive = LocalTvInteractive.current
    val entry = remember { resolveTvFocusIndex(catalog.folders.map { it.tvFolderKey() },
        catalog.focusedId, catalog.focusedIndex) ?: 0 }
    val scroll = rememberLazyGridState(initialFirstVisibleItemIndex = entry)
    val focus = remember { FocusRequester() }
    val restore = remember { catalog.focusedId != null }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = (maxWidth.value / 190f).toInt().coerceIn(1, 4)
        LazyVerticalGrid(GridCells.Fixed(columns), state = scroll, contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            itemsIndexed(catalog.folders, key = { _, folder -> folder.tvFolderKey() }) { index, folder ->
                TvAppCard({ onFocused(folder.tvFolderKey()); onOpen(folder) }, Modifier.fillMaxWidth()
                    .then(if (index == entry) Modifier.focusRequester(focus) else Modifier)
                    .focusProperties { if (index % columns == 0) left = navigation }
                    .onFocusChanged { if (it.isFocused) onFocused(folder.tvFolderKey()) }) {
                    AsyncImage(FormatUtils.fixImageUrl(folder.cover), null, Modifier.fillMaxWidth().aspectRatio(1.6f),
                        contentScale = ContentScale.Crop)
                    Text(stringResource(R.string.tv_folder_count_format, folder.title, folder.media_count),
                        Modifier.padding(8.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (catalog.hasMore) item(span = { GridItemSpan(maxLineSpan) }) {
                TvAppButton(onMore, isLoading = catalog.loading) { Text(stringResource(R.string.tv_action_load_next_page)) }
            }
        }
        LaunchedEffect(scroll, interactive) {
            if (interactive && restore) focus.requestFocus()
        }
    }
}

@Composable
internal fun TvFollowingList(catalog: TvCatalogState, requester: FocusRequester, navigationFocus: FocusRequester,
    onOpen: (FollowingUser) -> Unit, onFocused: (String) -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val interactive = LocalTvInteractive.current
    val entry = resolveTvFocusIndex(catalog.users.map { "up:${it.mid}" }, catalog.focusedId, catalog.focusedIndex) ?: 0
    val scroll = rememberLazyGridState(initialFirstVisibleItemIndex = entry)
    LaunchedEffect(requester, interactive) { if (interactive) requester.requestFocus() }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = (maxWidth.value / 248f).toInt().coerceIn(1, 3)
        LazyVerticalGrid(GridCells.Fixed(columns), state = scroll, contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            itemsIndexed(catalog.users, key = { _, user -> user.mid }) { index, user ->
                TvAppCard({ onFocused("up:${user.mid}"); onOpen(user) }, Modifier.fillMaxWidth()
                    .then(if (index == entry) Modifier.focusRequester(requester) else Modifier)
                    .focusProperties { if (index % columns == 0) left = navigationFocus }
                    .onFocusChanged { if (it.isFocused) onFocused("up:${user.mid}") }) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 100.dp).padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvAvatar(user.face, Modifier.size(52.dp))
                        Column(Modifier.weight(1f)) {
                            Text(user.uname, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(user.sign, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (catalog.hasMore) item(span = { GridItemSpan(maxLineSpan) }) {
                TvAppButton(onMore, isLoading = catalog.loading) {
                    Text(stringResource(if (catalog.searchUsers) R.string.tv_action_load_next_page else R.string.tv_action_load_more_following))
                }
            }
        }
    }
}

@Composable
internal fun TvFavoriteDialog(folders: List<FavFolder>, busy: Boolean, saved: Boolean,
    onSave: (Set<Long>) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf(folders.filter { it.fav_state == 1 }.map { it.id }.toSet()) }
    val requester = remember { FocusRequester() }
    TvDialogFrame(onDismiss) { dismiss ->
        val interactive = LocalTvInteractive.current
        LaunchedEffect(saved) { if (saved) dismiss() }
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = 440.dp)
            .tvPanel(TvUiTokens.shape(com.android.purebilibili.core.ui.ContainerLevel.Dialog), DarkSurfaceElevated)
            .verticalScroll(rememberScrollState()).padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.tv_choose_folders_title), style = MaterialTheme.typography.titleLarge)
            if (folders.isEmpty()) Text(stringResource(R.string.tv_choose_folders_empty))
            folders.forEachIndexed { index, folder ->
                TvNavigationItem(folder.id in selected, {
                    if (!busy) selected = if (folder.id in selected) selected - folder.id else selected + folder.id
                }, Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(requester) else Modifier)) {
                    Text((if (folder.id in selected) "✓ " else "") + folder.title)
                }
            }
            TvAppButton({ onSave(selected) }, isLoading = busy,
                modifier = if (folders.isEmpty()) Modifier.focusRequester(requester) else Modifier) { Text(stringResource(R.string.tv_action_save)) }
            TvAppButton({ if (!busy) dismiss() }, enabled = !busy) { Text(stringResource(R.string.tv_action_cancel)) }
        }
        LaunchedEffect(requester, interactive) { if (interactive) requester.requestFocus() }
    }
}

@Composable
internal fun TvLinkQr(url: String, label: String) {
    var bitmap by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) {
        bitmap = withContext(Dispatchers.Default) {
            val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 300, 300)
            val pixels = IntArray(90_000) { index -> if (matrix[index % 300, index / 300]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
            android.graphics.Bitmap.createBitmap(pixels, 300, 300, android.graphics.Bitmap.Config.ARGB_8888)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        bitmap?.let { Image(it.asImageBitmap(), label, Modifier.size(200.dp).background(Color.White).padding(8.dp)) }
    }
}
