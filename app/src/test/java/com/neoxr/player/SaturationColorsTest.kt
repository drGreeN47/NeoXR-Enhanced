package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow
class SaturationColorsTest {
    private fun channels(color:Int)=listOf((color ushr 16)and 255,(color ushr 8)and 255,color and 255)
    private fun luminance(color:Int):Double {
        val rgb=channels(color).map{it/255.0}.map{if(it<=.04045)it/12.92 else ((it+.055)/1.055).pow(2.4)}
        return rgb[0]*.2126+rgb[1]*.7152+rgb[2]*.0722
    }
    @Test fun zeroProducesNeutralGrayWithoutLiftingBrightness() {
        val original=0x44204080
        val gray=SaturationColors.scale(original,0)
        assertEquals(0x44,gray ushr 24)
        assertEquals(1,channels(gray).distinct().size)
        assertEquals(luminance(original),luminance(gray),.003)
        assertTrue(channels(gray)[0]<128)
    }
    @Test fun maximumIsStrongerThanTheOriginalMutedThemeColor() {
        val original=0xFFA789D2.toInt()
        val vivid=SaturationColors.scale(original,100)
        val old=channels(original);val changed=channels(vivid)
        assertTrue(changed.max()-changed.min()>old.max()-old.min())
        assertEquals(luminance(original),luminance(vivid),.005)
    }
    @Test fun wholeRangePreservesLuminanceAndAlphaForLightAndDarkColors() {
        for(original in listOf(0x44204080,0xFF08060C.toInt(),0xFFB0A5C0.toInt(),0xFFD29589.toInt(),0xFFF2EEED.toInt()))for(level in 0..100) {
            val color=SaturationColors.scale(original,level)
            assertEquals(original ushr 24,color ushr 24)
            assertEquals("Color $original at $level",luminance(original),luminance(color),.005)
        }
    }
    @Test fun colorStrengthIncreasesMonotonicallyAcrossTheSlider() {
        val original=0xFFA789D2.toInt()
        var previous=0
        for(level in 0..100) {
            val c=channels(SaturationColors.scale(original,level));val spread=c.max()-c.min()
            assertTrue("Level $level",spread>=previous);previous=spread
        }
    }
    @Test fun neutralColorsStayNeutralAndOutOfRangeValuesClamp() {
        for(color in listOf(0,0xFFFFFFFF.toInt(),0x44808080,0xFF202020.toInt()))for(level in 0..100)
            assertEquals(color,SaturationColors.scale(color,level))
        val color=0xFF204080.toInt()
        assertEquals(SaturationColors.scale(color,0),SaturationColors.scale(color,-100))
        assertEquals(SaturationColors.scale(color,100),SaturationColors.scale(color,200))
    }
}
