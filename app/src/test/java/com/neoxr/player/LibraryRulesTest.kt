package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test

class LibraryRulesTest {
    @Test fun playerAndBrowserRecognizeSameVideoDespiteDifferentKeys() {
        val browser=LibraryItem("content://media/1|bucket","content://media/1","Movie","localVideo")
        val player=browser.copy(key=browser.url,kind="video")
        assertTrue(LibraryRules.sameFavorite(browser,player))
        assertTrue(LibraryRules.favoritesAfterToggle(listOf(browser),player).isEmpty())
    }
    @Test fun removingFromPlayerRemovesDuplicateVideoRecordsOnly() {
        val saved=video("movie","Movies/")
        val duplicate=saved.copy(key="movie|bucket")
        val other=video("other","Movies/")
        assertEquals(listOf(other),LibraryRules.favoritesAfterToggle(listOf(saved,duplicate,other),saved))
    }
    @Test fun favoritesKeepFoldersAndDifferentVideosSeparate() {
        val folder=LibraryRules.folder("Movies/")
        val video=video(folder.url,"",folder.name).copy(key=folder.key)
        assertFalse(LibraryRules.sameFavorite(folder,video))
        val other=video.copy(key="other",url="other")
        assertFalse(LibraryRules.sameFavorite(other,video))
        assertEquals(listOf(folder,other,video),LibraryRules.favoritesAfterToggle(listOf(folder,other),video))
    }
    @Test fun feedIdentitySurvivesQualityChangesAndPreservesReopenData() {
        val source=LibraryItem("https://feed/video.json","https://cdn/a.mp4","Title","video",launch="safe-launch")
        val differentQuality=source.copy(url="https://cdn/b.mp4")
        assertTrue(LibraryRules.sameFavorite(source,differentQuality))
        val stored=LibraryItem.from(LibraryRules.favoritesAfterToggle(emptyList(),source).single().json())
        assertEquals("safe-launch",stored.launch)
        assertEquals(source,stored)
    }
    private fun video(url:String,path:String,name:String=url,time:Long=0) = LibraryItem(url,url,name,"localVideo",path,time)
    @Test fun nestedFoldersExposeOnlyImmediateChildrenWithoutMergingEqualNames() {
        val videos=listOf(video("one","Movies/VR/"),video("two","Movies/VR/"),
            video("three","Downloads/VR/"),video("four","Movies/","At root"))
        val root=LibraryRules.localChildren(videos,"")
        assertEquals(listOf("Downloads/","Movies/"),root.map{it.url})
        val movies=LibraryRules.localChildren(videos,"Movies/")
        assertEquals(listOf("Movies/VR/","four"),movies.map{it.url})
        assertEquals(listOf("one","two"),LibraryRules.localChildren(videos,"Movies/VR/").map{it.url})
    }
    @Test fun revisitingVideoMovesOnlyItToTopAndKeepsLatestTimestamp() {
        val first=video("a","",time=100);val other=video("b","",time=200)
        val recent=LibraryRules.historyAfterVisit(listOf(other,first),first.copy(time=300))
        assertEquals(listOf("a","b"),recent.map{it.key})
        assertEquals(300L,recent.first().time)
    }
    @Test fun clearingTimeRangesRemovesBoundaryAndNewerOnly() {
        val records=listOf(video("old","",time=99),video("boundary","",time=100),video("recent","",time=101))
        assertEquals(listOf("old"),LibraryRules.historyBefore(records,100).map{it.key})
        assertTrue(LibraryRules.historyBefore(records,0).isEmpty())
    }
    @Test fun libraryRecordRoundTripPreservesTargetAndLaunchData() {
        val item=video("content://media/1","Movies/", "Video").copy(launch="intent:#Intent;end",time=123)
        assertEquals(item,LibraryItem.from(item.json()))
    }
}
