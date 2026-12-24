package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test

class BufferedProgressTest {
    @Test fun indicatorHandlesSeekingUnknownDurationsAndVideoEnd() {
        assertEquals(30,BufferedProgress.progress(10000,30000,60000))
        assertEquals(40,BufferedProgress.progress(40000,10000,60000))
        assertEquals(60,BufferedProgress.progress(10000,90000,60000))
        assertEquals(0,BufferedProgress.progress(10000,30000,-1))
    }
}
