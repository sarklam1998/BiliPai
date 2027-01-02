package com.android.bilipai.tv.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvUiState
import com.android.bilipai.tv.ui.components.TvAppCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TvTouchTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cardSeparatesTapsHoldsAndListScroll() {
        var taps = 0
        var holds = 0
        compose.setContent {
            TvTheme {
                Column(Modifier.height(200.dp).verticalScroll(rememberScrollState())) {
                    repeat(6) { index ->
                        TvAppCard({ taps++ }, Modifier.size(160.dp).testTag("item-$index"),
                            onLongClick = { holds++ }) { Text(index.toString()) }
                    }
                }
            }
        }
        val first = compose.onNodeWithTag("item-0")
        first.performTouchInput { click() }
        first.performTouchInput { longClick() }
        first.performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(1, taps); assertEquals(1, holds) }
    }

    @Test fun disabledAndOutgoingSettingsDoNotActivate() {
        var actions = 0
        compose.setContent {
            TvTheme {
                Column {
                    TvSetting(R.string.tv_auto_play, Modifier.testTag("disabled"), enabled = false) { actions++ }
                    CompositionLocalProvider(LocalTvInteractive provides false) {
                        TvSetting(R.string.tv_auto_play, Modifier.testTag("leaving")) { actions++ }
                    }
                    TvSetting(R.string.tv_auto_play, Modifier.testTag("ready")) { actions++ }
                }
            }
        }
        for (tag in listOf("disabled", "leaving", "ready")) compose.onNodeWithTag(tag).performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, actions) }
    }

    @Test fun keyTouchesSubmitOnce() {
        val queries = mutableListOf<String>()
        compose.setContent {
            TvTheme { TvSearchInput(TvUiState(), remember { FocusRequester() }, onSearch = { queries += it }) }
        }
        for (key in listOf("B", "A", "删除", "V", "搜索")) compose.onNodeWithTag("tv-key:$key").performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf("BV"), queries) }
    }
}
