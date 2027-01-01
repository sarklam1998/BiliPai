package com.android.bilipai.tv.ui

import com.android.bilipai.tv.TvScreen
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TvSideRailTest {
    @Test fun personalSectionsShareExactlyOneRemoteFocusAnchor() {
        assertEquals(listOf(TvScreen.Following, TvScreen.History, TvScreen.Folders, TvScreen.WatchLater), homeSections.map { it.first })
        for (screen in homeSections.map { it.first } + TvScreen.Favorites) {
            assertEquals(TvScreen.Home, railSection(screen))
            assertEquals(1, railMenu.count { it.first == railSection(screen) })
        }
        assertEquals(TvScreen.Login, railMenu.first().first)
        assertEquals(TvScreen.Settings, railMenu.last().first)
        assertEquals(5, railMenu.size)
        assertEquals(5, railMenu.map { it.first }.distinct().size)
    }
}
