package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test
class CornerRoundingTest {
    @Test fun largeMenusClampLegacyFullAndOutOfRangeValuesToFiftyPixels() {
        assertEquals(50f,CornerRounding.radius(101,500,400),0f)
        assertEquals(50f,CornerRounding.radius(999,400,500),0f)
        assertEquals(50f,CornerRounding.radius(50,120,120),0f)
        assertEquals(0f,CornerRounding.radius(50,0,0),0f)
    }
    @Test fun pixelValuesAreKeptAndClampedToElementSize() {
        assertEquals(30f,CornerRounding.radius(30,200,80),0f)
        assertEquals(20f,CornerRounding.radius(50,200,40),0f)
        assertEquals(0f,CornerRounding.radius(0,200,40),0f)
        assertEquals(0f,CornerRounding.radius(-1,200,40),0f)
    }
}
