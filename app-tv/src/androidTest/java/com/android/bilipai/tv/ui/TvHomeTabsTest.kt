package com.android.bilipai.tv.ui

import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class TvHomeTabsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun remoteSwitchPreservesFocusedTab() {
        compose.setContent {
            var selected by remember { mutableIntStateOf(0) }
            TvTheme {
                val entry = remember { FocusRequester() }
                TvHomeTabs(listOf(4, 36), selected, remember { FocusRequester() }, entry) { selected = it }
                LaunchedEffect(Unit) { entry.requestFocus() }
            }
        }
        compose.onNodeWithTag("tv-home-tab:0").assertIsSelected().performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionCenter)
        }
        compose.onNodeWithTag("tv-home-tab:-1").assertIsSelected().assertIsFocused()
        compose.onNodeWithTag("tv-home-tab:0").assertIsNotSelected()
    }
}
