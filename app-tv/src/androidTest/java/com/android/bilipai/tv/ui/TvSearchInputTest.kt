package com.android.bilipai.tv.ui

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.runtime.remember
import com.android.bilipai.tv.TvUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TvSearchInputTest {
    @get:Rule val compose = createComposeRule()

    private fun enterField() {
        compose.onNodeWithTag("tv-key:A").assertIsFocused().performKeyInput {
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionUp)
        }
        compose.mainClock.advanceTimeBy(400)
    }

    @Test fun keyboardEnterSubmitsTheQuery() {
        var submitted = ""
        compose.setContent { TvTheme { TvSearchInput(TvUiState(), remember { FocusRequester() }, onSearch = { submitted = it }) } }
        enterField()
        compose.onNodeWithTag("tv-search-input").assertIsFocused().performTextInput("BiliPai")
        compose.onNodeWithTag("tv-search-input").performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals("BiliPai", submitted) }
    }

    @Test fun downMovesToSearchAndConfirmationSubmits() {
        var submitted = ""
        compose.setContent { TvTheme { TvSearchInput(TvUiState(), remember { FocusRequester() }, onSearch = { submitted = it }) } }
        enterField()
        compose.onNodeWithTag("tv-search-input").performTextInput("BiliPai")
        compose.onNodeWithTag("tv-search-input").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("tv-key:搜索").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals("BiliPai", submitted) }
    }
}
