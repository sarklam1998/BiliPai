@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvUiState
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.purebilibili.core.ui.ContainerLevel

internal val remoteKeyRows = "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890".chunked(6)

internal fun removeLastSearchKey(value: String): String =
    if (value.isEmpty()) value else value.substring(0, value.offsetByCodePoints(value.length, -1))

@Composable
internal fun TvSearchInput(state: TvUiState, requester: FocusRequester, onSearch: (String) -> Unit,
    onSuggest: (String) -> Unit = {}, navigationFocus: FocusRequester? = null) {
    val interactive = LocalTvInteractive.current
    var draft by rememberSaveable { mutableStateOf(state.query) }
    val submit = remember { FocusRequester() }
    val firstKey = remember { FocusRequester() }
    val ime = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    var inputFocused by remember { mutableStateOf(false) }
    fun search(value: String) {
        if (interactive && value.isNotBlank()) {
            ime?.hide()
            onSearch(value.trim())
        }
    }
    LaunchedEffect(interactive, requester) { if (interactive) requester.requestFocus() }
    LaunchedEffect(draft, interactive) { if (interactive) onSuggest(draft) }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(value = draft, onValueChange = { draft = it }, singleLine = true,
                readOnly = !interactive, textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = false),
                keyboardActions = KeyboardActions(onSearch = { search(draft) }),
                modifier = Modifier.weight(1f).focusRequester(requester).testTag("tv-search-input")
                    .focusProperties { canFocus = interactive }
                    .onFocusChanged { inputFocused = it.isFocused }
                    .border(3.dp, if (inputFocused) colors.primary else colors.surfaceVariant, TvUiTokens.buttonShape)
                    .background(colors.surfaceVariant, TvUiTokens.buttonShape).padding(14.dp)
                    .onPreviewKeyEvent { event ->
                        val key = event.nativeKeyEvent
                        when (key.keyCode) {
                            KeyEvent.KEYCODE_DPAD_CENTER -> if (key.action == KeyEvent.ACTION_UP) ime?.show()
                            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                                if (key.action == KeyEvent.ACTION_UP) search(draft)
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                if (draft.isNotEmpty() || navigationFocus == null) return@onPreviewKeyEvent false
                                if (key.action == KeyEvent.ACTION_DOWN) { ime?.hide(); navigationFocus.requestFocus() }
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> if (key.action == KeyEvent.ACTION_DOWN) {
                                ime?.hide()
                                if (draft.isBlank()) firstKey.requestFocus() else submit.requestFocus()
                            }
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    },
                decorationBox = { field ->
                    if (draft.isEmpty()) Text(stringResource(R.string.tv_search_placeholder), color = colors.onSurfaceVariant)
                    field()
                })
            TvAppButton({ search(draft) }, Modifier.focusRequester(submit), enabled = draft.isNotBlank()) {
                Text(stringResource(R.string.tv_screen_search))
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(.46f).fillMaxHeight().tvGlass(TvUiTokens.shape(ContainerLevel.Card), sampleBackdrop = false)
                .verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(stringResource(R.string.tv_search_keyboard), style = MaterialTheme.typography.titleMedium, color = colors.primary)
                remoteKeyRows.forEachIndexed { row, chars ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        chars.forEachIndexed { column, char ->
                            val first = row == 0 && column == 0
                            RemoteKey(char.toString(), Modifier.weight(1f)
                                .then(if (first) Modifier.focusRequester(firstKey) else Modifier)
                                .focusProperties {
                                    if (column == 0 && navigationFocus != null) left = navigationFocus
                                    if (row == 0) up = requester
                                }) { draft += char }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    RemoteKey(stringResource(R.string.tv_search_delete), Modifier.weight(1f)) { draft = removeLastSearchKey(draft) }
                    RemoteKey(stringResource(R.string.tv_search_space), Modifier.weight(1f)) { draft += " " }
                    RemoteKey(stringResource(R.string.tv_search_reset), Modifier.weight(1f)) { draft = "" }
                }
                Text(stringResource(R.string.tv_search_ime), style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant)
            }
            val related = state.suggest.takeIf { draft.isNotBlank() && it.isNotEmpty() }
            val history = state.searchHistory.take(10)
            if (related != null || history.isNotEmpty()) {
                SearchTerms(stringResource(if (related == null) R.string.tv_search_recent else R.string.tv_search_suggest),
                    related ?: history, Modifier.weight(.27f), ::search)
            }
            SearchTerms(stringResource(R.string.tv_search_hot), state.trending, Modifier.weight(.27f), ::search)
        }
    }
}

@Composable
private fun RemoteKey(label: String, modifier: Modifier, press: () -> Unit) {
    Button(onClick = press, enabled = LocalTvInteractive.current, modifier = modifier.height(39.dp),
        shape = ButtonDefaults.shape(shape = TvUiTokens.buttonShape), contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.primary,
            focusedContentColor = MaterialTheme.colorScheme.onPrimary)) {
        Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
private fun SearchTerms(title: String, words: List<String>, modifier: Modifier, choose: (String) -> Unit) {
    Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        words.distinct().take(12).forEachIndexed { index, text ->
            TvAppButton({ choose(text) }, Modifier.fillMaxWidth()) {
                Text("${index + 1}   $text", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
