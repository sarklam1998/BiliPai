package com.android.bilipai.tv

import com.android.bilipai.tv.ui.HomeEntry
import com.android.bilipai.tv.ui.normalizedRegions
import com.android.bilipai.tv.ui.homeEntry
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

    @Test fun `home restores the right section even if continue watching changed`() {
        assertEquals(HomeEntry.Hero, homeEntry(null, false, true, false))
        assertEquals(HomeEntry.Continue, homeEntry(null, true, true, true))
        assertEquals(HomeEntry.Hero, homeEntry("hero:details:BV1", true, true, true))
        assertEquals(HomeEntry.Hero, homeEntry("continue:BV1", false, true, true))
        assertEquals(HomeEntry.Grid, homeEntry("BV1", true, true, true))
    }
}
