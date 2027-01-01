package com.android.bilipai.tv

import com.android.bilipai.tv.ui.normalizedRegions
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvCatalogTest {
    @Test fun `region preferences preserve order and always leave a usable catalog`() {
        assertEquals(listOf(211, 4), normalizedRegions(listOf(211, 0, 4, 211)))
        assertEquals(16, normalizedRegions(emptyList()).size)
    }

    @Test fun `filters support exact and partial matches without empty entries`() {
        val blocked = keywordMatcher("，trailer,=One, = ,")
        assertTrue(blocked("New TRAILER"))
        assertTrue(blocked("one"))
        assertFalse(blocked("Someone"))
        assertFalse(blocked(""))
        assertFalse(keywordMatcher("")("normal"))
    }

    @Test fun `popular and regions reach the catalog loader`() {
        assertTrue(TvScreen.Popular.isCatalog)
        assertTrue(TvScreen.Region.isCatalog)
        assertFalse(TvScreen.Player.isCatalog)
        assertFalse(TvScreen.Login.isCatalog)
    }

    @Test fun `one failed page does not block other catalogs`() {
        val home = TvCatalogState(page = 1)
        assertFalse(home.copy(error = "offline").canAppend)
        assertFalse(home.copy(loading = true).canAppend)
        assertFalse(home.copy(hasMore = false).canAppend)
        assertTrue(home.canAppend)
    }

    @Test fun homeTabSelectsFeedWithoutChangingTheRoute() {
        val state = TvUiState()
        val tab = state.copy(catalog = state.catalog.copy(homeTab = 211))
        assertEquals(TvScreen.Home, homeFeed(state.catalog.homeTab))
        assertEquals(TvScreen.Popular, homeFeed(TV_POPULAR))
        assertEquals(TvScreen.Region, homeFeed(tab.catalog.homeTab))
        assertEquals(state.route.key, tab.route.key)
    }

    @Test fun switchingRegionsRestoresIndependentPositionsAndLimitsStoredLists() {
        val cache = mutableMapOf<String, TvCatalogState>()
        var current = TvCatalogState(firstVisibleIndex = 14)
        fun select(tab: Int) {
            current = switchHomeCatalog(cache, current, tab, 4)
        }
        select(TV_POPULAR)
        current = current.copy(popularFilter = "weekly")
        select(4)
        current = current.copy(firstVisibleIndex = 36, focusedId = "BV123", loading = true)
        select(211)
        select(17)
        select(4)
        assertEquals(36, current.firstVisibleIndex)
        assertEquals("BV123", current.focusedId)
        assertFalse(current.loading)
        for (id in 20..35) select(id)
        assertEquals(5, cache.size)
        select(TV_POPULAR)
        assertEquals("weekly", current.popularFilter)
        select(TV_RECOMMENDED)
        assertEquals(14, current.firstVisibleIndex)
    }
}
