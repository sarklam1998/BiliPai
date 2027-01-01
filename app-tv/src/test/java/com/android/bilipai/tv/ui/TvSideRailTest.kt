package com.android.bilipai.tv.ui

import com.android.bilipai.tv.TvScreen
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TvSideRailTest {
    @Test fun personalSectionsShareExactlyOneRemoteFocusAnchor() {
        assertEquals(listOf(TvScreen.History, TvScreen.Folders, TvScreen.WatchLater), libraryTabs.map { it.first })
        for (screen in libraryTabs.map { it.first } + TvScreen.Favorites) {
            assertEquals(TvScreen.History, railSection(screen))
            assertEquals(1, railMenu.count { it.first == railSection(screen) })
        }
        assertEquals(6, railMenu.size)
        assertEquals(6, railMenu.map { it.first }.distinct().size)
    }
}
