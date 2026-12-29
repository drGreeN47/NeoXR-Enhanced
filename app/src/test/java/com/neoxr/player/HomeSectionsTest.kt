package com.neoxr.player
import org.junit.Assert.*
import org.junit.Test

class HomeSectionsTest {
    @Test fun existingPositionKeysRemainReadable() {
        val url="content://videos/фильм.mp4"
        val old=java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString(""){"%02x".format(it)}
        val store=PlaybackPositionStore({if(it==old) """{"position":12345}""" else null},{_,_->})
        assertEquals(12345L,store.get(url)?.position)
    }
    @Test fun orderIsStableAndRecoversMissingSections() {
        assertEquals(listOf("resume","folders","network","favorites","history"),HomeSections.order(null))
        assertEquals(listOf("history","network","resume","folders","favorites"),HomeSections.order("history,unknown,network,history"))
    }
    @Test fun timeLabelsSupportUnknownDurationAndCompletedVideos() {
        assertEquals("01:02",HomeSections.times(PlaybackPosition(62000)))
        assertEquals("Watched / 1:00:03",HomeSections.times(PlaybackPosition(0,3603000,true)))
        assertEquals("00:12 / 02:00",HomeSections.times(PlaybackPosition(12000,120000)))
    }
}
