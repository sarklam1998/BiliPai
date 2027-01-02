@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.*
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvUiState
import kotlinx.coroutines.delay

internal val remoteKeyRows = "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890".chunked(6)

internal fun removeLastSearchKey(value: String): String =
    if (value.isEmpty()) value else value.substring(0, value.offsetByCodePoints(value.length, -1))

@Composable
internal fun TvSearchInput(
    state: TvUiState, requester: FocusRequester, onSearch: (String) -> Unit,
    onSuggest: (String) -> Unit = {}, navigationFocus: FocusRequester? = null,
    onDelete: (String) -> Unit = {}, onClear: () -> Unit = {},
) {
    val interactive = LocalTvInteractive.current
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(state.query, TextRange(state.query.length)))
    }
    val ime = LocalSoftwareKeyboardController.current
    fun search(value: String) {
        if (interactive && value.isNotBlank()) {
            ime?.hide()
            onSearch(value.trim())
        }
    }
    LaunchedEffect(interactive, requester) { if (interactive) requester.requestFocus() }
    val prefs = state.searchOptions
    LaunchedEffect(draft.text, interactive, prefs.suggestions) {
        if (interactive && prefs.suggestions) onSuggest(draft.text)
    }
    Column(Modifier.fillMaxSize()) {
        TvPageTitle(stringResource(R.string.tv_screen_search))
        Row(Modifier.padding(vertical = 8.dp).padding(start = 24.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            SearchKeyboard(draft, { draft = it }, requester, navigationFocus) { search(draft.text) }
            val hot = draft.text.isBlank()
            if (if (hot) prefs.hot else prefs.suggestions) Column(Modifier.width(250.dp).focusGroup()) {
                Text(stringResource(if (hot) R.string.tv_search_hot else R.string.tv_search_suggest),
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                    (if (hot) state.trending else state.suggest).distinct().forEach { text ->
                        key(text) { SearchTerm(text) { search(text) } }
                    }
                }
            }
            if (prefs.history) SearchHistory(state.searchHistory, ::search, onDelete, onClear)
        }
    }
}

@Composable
private fun SearchKeyboard(
    draft: TextFieldValue, edit: (TextFieldValue) -> Unit, first: FocusRequester,
    navigation: FocusRequester?, submit: () -> Unit,
) {
    val ime = LocalSoftwareKeyboardController.current
    val interactive = LocalTvInteractive.current
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val touch = usingTvTouch()
    val search = remember { FocusRequester() }
    fun write(text: String) = edit(TextFieldValue(text, TextRange(text.length)))
    LaunchedEffect(focused, interactive, touch) {
        if (focused && interactive && !touch) {
            // Pass through the field without summoning the system keyboard during D-pad travel.
            delay(300)
            ime?.show()
        }
    }
    Column(Modifier.width(280.dp).focusGroup().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BasicTextField(value = draft, onValueChange = edit, singleLine = true, readOnly = !interactive,
            textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = touch),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            modifier = Modifier.width(258.dp).height(56.dp).testTag("tv-search-input")
                .focusProperties { canFocus = interactive }
                .onFocusChanged {
                    focused = it.isFocused
                    if (!touch && focused && draft.selection.end != draft.text.length) write(draft.text)
                }
                .border(if (focused) 2.dp else 1.dp, if (focused) colors.primary else colors.border,
                    RoundedCornerShape(4.dp)).padding(horizontal = 16.dp)
                .onPreviewKeyEvent {
                    val key = it.nativeKeyEvent
                    when (key.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER -> if (key.action == KeyEvent.ACTION_UP) ime?.show()
                        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (key.action == KeyEvent.ACTION_UP) submit()
                        KeyEvent.KEYCODE_DPAD_DOWN -> if (key.action == KeyEvent.ACTION_DOWN) {
                            ime?.hide()
                            search.requestFocus()
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (navigation == null || draft.selection.start > 0) return@onPreviewKeyEvent false
                            if (key.action == KeyEvent.ACTION_DOWN) { ime?.hide(); navigation.requestFocus() }
                        }
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }, decorationBox = { field -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { field() } })
        Column(Modifier.width(258.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RemoteKey(stringResource(R.string.tv_search_reset), Modifier.weight(1f)) { write("") }
                RemoteKey(stringResource(R.string.tv_search_delete), Modifier.weight(1f)) { write(removeLastSearchKey(draft.text)) }
                RemoteKey(stringResource(R.string.tv_screen_search), Modifier.weight(1f).focusRequester(search), submit)
            }
            remoteKeyRows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { i, char ->
                        RemoteKey(char.toString(), Modifier.width(38.dp)
                            .then(if (char == 'A') Modifier.focusRequester(first) else Modifier)
                            .focusProperties { if (i == 0 && navigation != null) left = navigation }) {
                            write(draft.text + char)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteKey(label: String, modifier: Modifier, press: () -> Unit) {
    val ime = LocalSoftwareKeyboardController.current
    Surface(onClick = press, enabled = LocalTvInteractive.current,
        modifier = modifier.height(38.dp).testTag("tv-key:$label").tvReturnFocus().tvTouch { ime?.hide(); press() }) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(label, maxLines = 1) }
    }
}

@Composable
private fun SearchTerm(text: String, modifier: Modifier = Modifier, deleting: Boolean = false, action: () -> Unit) {
    DenseListItem(selected = false, onClick = action, enabled = LocalTvInteractive.current,
        modifier = modifier.fillMaxWidth().tvReturnFocus().tvTouch(onClick = action),
        headlineContent = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = if (!deleting) null else { { Icon(Icons.Default.Delete, null, Modifier.size(16.dp)) } })
}

@Composable
private fun SearchHistory(words: List<String>, search: (String) -> Unit, delete: (String) -> Unit, clear: () -> Unit) {
    val mode = remember { FocusRequester() }
    var deleting by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var removedIndex by remember { mutableIntStateOf(-1) }
    val targets = remember(words) { List(words.size) { FocusRequester() } }
    val interactive = LocalTvInteractive.current
    LaunchedEffect(words, confirm, interactive) {
        if (!interactive || confirm || removedIndex < 0) return@LaunchedEffect
        if (words.isEmpty()) deleting = false
        val next = resolveTvFocusIndex(words, null, removedIndex)
        (next?.let { targets[it] } ?: mode).requestFocus()
        removedIndex = -1
    }
    Column(Modifier.width(250.dp).focusGroup()) {
        Row(Modifier.fillMaxWidth().padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tv_search_recent), Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (deleting) IconButton({ confirm = true }, Modifier.tvTouch { confirm = true }, enabled = interactive) {
                Icon(Icons.Outlined.DeleteSweep, stringResource(R.string.tv_action_clear_search_history))
            }
            val toggleDelete = { if (words.isNotEmpty()) deleting = !deleting }
            IconButton(toggleDelete, Modifier.focusRequester(mode).tvReturnFocus().tvTouch(onClick = toggleDelete),
                enabled = interactive) {
                Icon(if (deleting) Icons.Default.Close else Icons.Default.Delete,
                    stringResource(if (deleting) R.string.tv_action_cancel else R.string.tv_search_delete))
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            words.forEachIndexed { index, text ->
                key(text) {
                    SearchTerm(text, Modifier.focusRequester(targets[index]), deleting) {
                        if (deleting) { removedIndex = index; delete(text) } else search(text)
                    }
                }
            }
        }
    }
    if (confirm) TvChoiceDialog(stringResource(R.string.tv_action_clear_search_history),
        listOf(false to stringResource(R.string.tv_action_cancel), true to stringResource(R.string.tv_action_confirm_clear)),
        { confirm = false; removedIndex = if (deleting) -1 else 0; mode.requestFocus() },
        { if (it) { deleting = false; clear() } })
}
