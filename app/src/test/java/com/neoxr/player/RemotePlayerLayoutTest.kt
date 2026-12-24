package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test

class RemotePlayerLayoutTest {
    private fun assertFits(width:Float,height:Float,density:Float=1f,cutout:Float=0f) {
        val layout=RemotePlayerLayout.calculate(width*density,height*density,density,cutout*density)
        assertTrue(layout.centerY-layout.half>=(layout.secondHintY?:layout.hintY)+15.9f*density)
        assertTrue(layout.readoutY>layout.centerY+layout.half)
        assertTrue(layout.transportTop>=layout.readoutY+11.9f*density)
        assertTrue(layout.transportTop+layout.transportHeight<=height*density-19.9f*density)
        assertTrue(layout.half>0)
    }
    @Test fun portraitControlsStayBelowGyroAndReadoutOnSmallAndLargePhones() {
        for((w,h)in listOf(320f to 568f,360f to 800f,390f to 844f,430f to 932f))assertFits(w,h)
    }
    @Test fun landscapeControlsFitWithoutCoveringTheGyro() {
        for((w,h)in listOf(568f to 320f,844f to 390f,640f to 240f,1024f to 600f))assertFits(w,h)
    }
    @Test fun displayCutoutLeavesHintsAndTransportSeparated() {
        assertFits(390f,844f,3f,32f)
        assertFits(844f,390f,2.5f,24f)
        val layout=RemotePlayerLayout.calculate(390f,844f,1f,32f)
        assertEquals(128f,layout.hintY,0.001f)
    }
    @Test fun densityChangesDoNotChangeTheLogicalLayout() {
        val a=RemotePlayerLayout.calculate(390f,844f,1f,28f)
        val b=RemotePlayerLayout.calculate(1170f,2532f,3f,84f)
        assertEquals(a.centerY,b.centerY/3,0.001f)
        assertEquals(a.half,b.half/3,0.001f)
        assertEquals(a.transportTop,b.transportTop/3,0.001f)
        assertEquals(a.readoutY,b.readoutY/3,0.001f)
    }
}
