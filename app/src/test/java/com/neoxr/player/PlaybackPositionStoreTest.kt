package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test
class PlaybackPositionStoreTest {
    private val disk=mutableMapOf<String,String>()
    private fun store()=PlaybackPositionStore({disk[it]},{key,value->if(value==null)disk.remove(key)else disk[key]=value})
    @Test fun positionsSurviveReopenAndAreIndependentForEveryVideo() {
        for(i in 0..79)store().save("video:$i",10000L+i,60000)
        assertEquals(10000L,store().get("video:0")!!.position)
        assertEquals(10079L,store().get("video:79")!!.position)
        assertNull(store().get("unseen"))
    }
    @Test fun restartAndCompletedMarkersPreventOldResumePointsReturning() {
        val records=store()
        records.save("movie",30000,60000)
        assertTrue(records.get("movie")!!.canResume)
        records.save("movie",0)
        assertFalse(store().get("movie")!!.canResume)
        records.save("movie",60000,60000)
        assertTrue(store().get("movie")!!.completed)
        assertFalse(store().get("movie")!!.canResume)
    }
    @Test fun earlyAndNearEndStopsAreRememberedWithoutOldFifteenSecondCutoff() {
        store().save("short-start",2000,60000)
        store().save("near-end",59000,60000)
        assertTrue(store().get("short-start")!!.canResume)
        assertTrue(store().get("near-end")!!.canResume)
    }
    @Test fun copyingFileIdentityPreservesPositionAndDuration() {
        val records=store();records.save("old-uri",123000,600000)
        records.copy("old-uri","new-uri");records.forget("old-uri")
        assertNull(records.get("old-uri"))
        assertEquals(123000L,store().get("new-uri")!!.position)
        assertEquals(600000L,store().get("new-uri")!!.duration)
        assertTrue(store().get("new-uri")!!.canResume)
    }
}
