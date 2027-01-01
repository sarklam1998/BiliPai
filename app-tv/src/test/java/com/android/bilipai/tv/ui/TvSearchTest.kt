package com.android.bilipai.tv.ui

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvSearchTest {
    @Test fun directionalKeyboardHasSixEvenRowsWithNoMissingKeys() {
        assertEquals(List(6) { 6 }, remoteKeyRows.map { it.length })
        assertEquals(('A'..'Z').toSet() + ('0'..'9'), remoteKeyRows.joinToString("").toSet())
    }

    @Test fun deletingMixedImeAndRemoteInputDoesNotLeaveASurrogate() {
        assertEquals("", removeLastSearchKey(""))
        assertEquals("电视", removeLastSearchKey("电视📺"))
        assertEquals("B站", removeLastSearchKey("B站X"))
    }
}
