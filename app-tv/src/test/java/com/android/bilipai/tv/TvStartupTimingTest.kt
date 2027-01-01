package com.android.bilipai.tv

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvStartupTimingTest {
    @Test fun `timing is recorded only for the first successful frame`() {
        var clock = 110L
        val trace = TvStartupTiming(100) { clock }
        trace.requestStarted()
        assertNull(trace.rendered())
        clock = 180
        trace.dataReady()
        clock = 200
        trace.prepared()
        clock = 350
        assertEquals("entryMs=10 loadMs=70 prepareMs=20 renderMs=150 totalMs=250", trace.rendered())
        assertNull(trace.rendered())
    }
}
